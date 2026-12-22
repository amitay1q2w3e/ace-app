//! Ace's torrent engine: magnet links and .torrent files, through librqbit.
//!
//! Every exported function takes and returns strings; results are JSON, and an error is
//! `{"error": "..."}`. A session (DHT, peers) only exists while something is running.

use std::collections::HashSet;
use std::net::SocketAddr;
use std::path::Path;
use std::sync::{Arc, OnceLock};
use std::time::Duration;

use anyhow::{bail, Context, Result};
use librqbit::api::TorrentIdOrHash;
use librqbit::{
    AddTorrent, AddTorrentOptions, AddTorrentResponse, DhtSessionConfig, Session, SessionOptions,
    TorrentStatsState,
};
use serde_json::{json, Value};
use tokio::runtime::Runtime;
use tokio::sync::Mutex;

const MAX_TORRENT_FILE: u64 = 20 * 1024 * 1024;
const PEER_LIMIT: usize = 60;

struct Shared {
    session: Arc<Session>,
    users: usize,
}

fn runtime() -> &'static Runtime {
    static RT: OnceLock<Runtime> = OnceLock::new();
    RT.get_or_init(|| {
        tokio::runtime::Builder::new_multi_thread()
            .worker_threads(2)
            .max_blocking_threads(8)
            .thread_name("ace-torrent")
            .enable_all()
            .build()
            .expect("torrent runtime")
    })
}

fn shared() -> &'static Mutex<Option<Shared>> {
    static S: OnceLock<Mutex<Option<Shared>>> = OnceLock::new();
    S.get_or_init(|| Mutex::new(None))
}

async fn open(dir: &Path, ipv4_only: bool) -> Result<Arc<Session>> {
    let dht = DhtSessionConfig { persistence: None, ..Default::default() };
    Session::new_with_opts(
        dir.to_path_buf(),
        SessionOptions {
            // Nothing is written outside the app's own download folders.
            dht: if cfg!(test) { None } else { Some(dht) },
            persistence: None,
            fastresume: false,
            // Outgoing connections only: no open port and no announcements on the local network.
            listen: None,
            disable_local_service_discovery: true,
            peer_limit: Some(PEER_LIMIT),
            runtime_worker_threads: Some(2),
            ipv4_only,
            ..Default::default()
        },
    )
    .await
}

/// The running session, started if needed. Each call must be paired with [`release`].
async fn acquire(dir: &Path) -> Result<Arc<Session>> {
    let mut guard = shared().lock().await;
    if let Some(s) = guard.as_mut() {
        s.users += 1;
        return Ok(s.session.clone());
    }
    // Networks (and phones) without IPv6 can't open an IPv6 socket: use IPv4 alone there.
    let session = match open(dir, false).await {
        Ok(s) => s,
        Err(_) => open(dir, true).await.context("couldn't start the torrent engine")?,
    };
    *guard = Some(Shared { session: session.clone(), users: 1 });
    Ok(session)
}

/// Wakes a link that is being read, so closing its window stops it at once.
fn cancelled() -> &'static tokio::sync::Notify {
    static N: OnceLock<tokio::sync::Notify> = OnceLock::new();
    N.get_or_init(tokio::sync::Notify::new)
}

/// Stops the session when nobody uses it any more, so nothing runs in the background.
async fn release() {
    let mut guard = shared().lock().await;
    if let Some(s) = guard.as_mut() {
        s.users -= 1;
        if s.users == 0 {
            let s = guard.take().expect("session");
            s.session.stop().await;
        }
    }
}

/// `source`: a magnet link, or the path of a .torrent file.
fn source_of(source: &str) -> Result<AddTorrent<'static>> {
    if source.starts_with("magnet:") {
        return Ok(AddTorrent::from_url(source.to_owned()));
    }
    let size = std::fs::metadata(source).context("can't read the .torrent file")?.len();
    if size > MAX_TORRENT_FILE {
        bail!("the .torrent file is too large");
    }
    Ok(AddTorrent::from_bytes(std::fs::read(source)?))
}

/// Reads what is inside a torrent, without downloading it, and keeps its .torrent file at `save_to`.
pub async fn inspect(source: &str, dir: &Path, save_to: &Path, timeout: Duration, peers: Vec<SocketAddr>) -> Result<Value> {
    let add = source_of(source)?;
    let session = acquire(dir).await?;
    let read = tokio::time::timeout(
        timeout,
        session.add_torrent(
            add,
            Some(AddTorrentOptions { list_only: true, initial_peers: Some(peers), ..Default::default() }),
        ),
    );
    let found = tokio::select! {
        r = read => Some(r),
        _ = cancelled().notified() => None,
    };
    release().await;
    let Some(found) = found else { bail!("cancelled") };
    let list = match found {
        Err(_) => bail!("timeout"),
        Ok(r) => match r? {
            AddTorrentResponse::ListOnly(l) => l,
            _ => bail!("unexpected answer from the torrent engine"),
        },
    };
    let files: Vec<Value> = list
        .info
        .iter_file_details()
        .enumerate()
        .filter(|(_, f)| !f.attrs().padding && !f.attrs().symlink)
        .map(|(i, f)| json!({ "index": i, "path": f.filename.to_pathbuf().to_string_lossy(), "size": f.len }))
        .collect();
    let trackers: HashSet<String> = librqbit::torrent_from_bytes(&list.torrent_bytes)
        .map(|t| t.iter_announce().filter_map(|a| std::str::from_utf8(a.as_ref()).ok().map(str::to_owned)).collect())
        .unwrap_or_default();
    std::fs::write(save_to, &list.torrent_bytes).context("can't save the .torrent file")?;
    Ok(json!({
        "hash": list.info_hash.as_string(),
        "name": list.info.name_or_else(|| "Torrent".to_owned()),
        "files": files,
        "trackers": trackers,
    }))
}

/// Starts (or continues) downloading the chosen files into `out`. Parts already on disk are checked and kept.
pub async fn start(torrent: &str, dir: &Path, out: &Path, files: Vec<usize>, peers: Vec<SocketAddr>) -> Result<Value> {
    let add = source_of(torrent)?;
    let session = acquire(dir).await?;
    let added = session
        .add_torrent(
            add,
            Some(AddTorrentOptions {
                only_files: Some(files),
                overwrite: true,
                output_folder: Some(out.to_string_lossy().into_owned()),
                initial_peers: Some(peers),
                ..Default::default()
            }),
        )
        .await;
    match added {
        Ok(AddTorrentResponse::Added(id, _)) => Ok(json!({ "id": id })),
        Ok(AddTorrentResponse::AlreadyManaged(..)) => {
            release().await;
            bail!("already")
        }
        Ok(AddTorrentResponse::ListOnly(_)) => {
            release().await;
            bail!("unexpected answer from the torrent engine")
        }
        Err(e) => {
            release().await;
            Err(e)
        }
    }
}

pub async fn stats(id: usize) -> Result<Value> {
    let session = shared().lock().await.as_ref().map(|s| s.session.clone()).context("not running")?;
    let t = session.get(TorrentIdOrHash::Id(id)).context("not running")?;
    let s = t.stats();
    let (speed, peers) = s
        .live
        .as_ref()
        .map(|l| ((l.download_speed.mbps * 1024.0 * 1024.0) as u64, l.snapshot.peer_stats.live))
        .unwrap_or((0, 0));
    Ok(json!({
        "checking": matches!(s.state, TorrentStatsState::Initializing { .. }),
        "failed": s.error,
        "done": s.progress_bytes,
        "total": s.total_bytes,
        "finished": s.finished,
        "speed": speed,
        "peers": peers,
    }))
}

/// Stops a download. Its files stay on disk, so [`start`] continues where it was.
pub async fn stop(id: usize) -> Result<Value> {
    let session = shared().lock().await.as_ref().map(|s| s.session.clone()).context("not running")?;
    let r = session.delete(TorrentIdOrHash::Id(id), false).await;
    release().await;
    r?;
    Ok(json!({}))
}

mod android {
    use super::*;
    use jni::objects::{JClass, JString};
    use jni::sys::{jint, jstring};
    use jni::JNIEnv;
    use std::panic::{catch_unwind, AssertUnwindSafe};

    fn text(env: &mut JNIEnv, s: &JString) -> Result<String> {
        Ok(env.get_string(s)?.into())
    }

    /// Runs `f` and hands its JSON to Java; an error or a panic becomes `{"error": ...}`.
    fn answer(mut env: JNIEnv, f: impl FnOnce(&mut JNIEnv) -> Result<Value>) -> jstring {
        let v = match catch_unwind(AssertUnwindSafe(|| f(&mut env))) {
            Ok(Ok(v)) => v,
            Ok(Err(e)) => json!({ "error": format!("{e:#}") }),
            Err(_) => json!({ "error": "the torrent engine stopped" }),
        };
        env.new_string(v.to_string()).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut())
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_prism_android_torrent_TorrentNative_inspect(
        env: JNIEnv, _: JClass, source: JString, dir: JString, save_to: JString, timeout_sec: jint,
    ) -> jstring {
        answer(env, |env| {
            let (s, d, t) = (text(env, &source)?, text(env, &dir)?, text(env, &save_to)?);
            runtime().block_on(inspect(&s, Path::new(&d), Path::new(&t), Duration::from_secs(timeout_sec.max(1) as u64), vec![]))
        })
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_prism_android_torrent_TorrentNative_start(
        env: JNIEnv, _: JClass, torrent: JString, dir: JString, out: JString, files: JString,
    ) -> jstring {
        answer(env, |env| {
            let (t, d, o, f) = (text(env, &torrent)?, text(env, &dir)?, text(env, &out)?, text(env, &files)?);
            let files = f.split(',').filter(|x| !x.is_empty()).map(|x| x.parse::<usize>()).collect::<Result<Vec<_>, _>>()?;
            runtime().block_on(start(&t, Path::new(&d), Path::new(&o), files, vec![]))
        })
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_prism_android_torrent_TorrentNative_cancelInspect(_: JNIEnv, _: JClass) {
        cancelled().notify_waiters();
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_prism_android_torrent_TorrentNative_stats(env: JNIEnv, _: JClass, id: jint) -> jstring {
        answer(env, |_| runtime().block_on(stats(id as usize)))
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_prism_android_torrent_TorrentNative_stop(env: JNIEnv, _: JClass, id: jint) -> jstring {
        answer(env, |_| runtime().block_on(stop(id as usize)))
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use librqbit::{create_torrent, spawn_utils::BlockingSpawner, CreateTorrentOptions, ListenerMode, ListenerOptions};
    use std::net::Ipv4Addr;

    /// A real download between two peers on this computer: read a magnet link, take one of two
    /// files, stop half-way, continue, and compare every byte.
    #[test]
    fn magnet_pick_pause_resume_download() {
        runtime().block_on(async {
            let tmp = tempfile::tempdir().unwrap();
            let src = tmp.path().join("src");
            std::fs::create_dir_all(src.join("sub")).unwrap();
            let big: Vec<u8> = (0..24_000_000u32).map(|i| (i.wrapping_mul(2654435761) >> 13) as u8).collect();
            std::fs::write(src.join("a-big.bin"), &big).unwrap();
            std::fs::write(src.join("sub/other.bin"), vec![7u8; 3_000_000]).unwrap();
            let made = create_torrent(&src, CreateTorrentOptions { piece_length: Some(65536), ..Default::default() }, &BlockingSpawner::new(1)).await.unwrap();

            let seeder = Session::new_with_opts(src.clone(), SessionOptions {
                dht: None,
                ipv4_only: true,
                disable_local_service_discovery: true,
                listen: Some(ListenerOptions { mode: ListenerMode::TcpOnly, listen_addr: (Ipv4Addr::LOCALHOST, 0).into(), ..Default::default() }),
                // Slow enough that the download can be stopped half-way.
                ratelimits: librqbit::limits::LimitsConfig { upload_bps: std::num::NonZeroU32::new(8_000_000), download_bps: None },
                ..Default::default()
            }).await.unwrap();
            let h = seeder.add_torrent(AddTorrent::from_bytes(made.as_bytes().unwrap()), Some(AddTorrentOptions {
                overwrite: true, output_folder: Some(src.to_string_lossy().into()), ..Default::default()
            })).await.unwrap().into_handle().unwrap();
            h.wait_until_completed().await.unwrap();
            let peer: SocketAddr = (Ipv4Addr::LOCALHOST, seeder.listen_addr().unwrap().port()).into();

            let work = tmp.path().join("work");
            let out = work.join("files");
            std::fs::create_dir_all(&out).unwrap();
            let meta = work.join("meta.torrent");
            let magnet = format!("magnet:?xt=urn:btih:{}", made.info_hash().as_string());
            let info = inspect(&magnet, &work, &meta, Duration::from_secs(20), vec![peer]).await.unwrap();
            let files = info["files"].as_array().unwrap();
            assert_eq!(files.len(), 2);
            assert!(shared().lock().await.is_none(), "no session left after reading a link");
            let pick = files.iter().find(|f| f["path"] == "a-big.bin").unwrap();
            assert_eq!(pick["size"], big.len());
            let index = pick["index"].as_u64().unwrap() as usize;

            let run = |until: u64| {
                let (meta, work, out) = (meta.clone(), work.clone(), out.clone());
                async move {
                    let id = start(meta.to_str().unwrap(), &work, &out, vec![index], vec![peer]).await.unwrap()["id"].as_u64().unwrap() as usize;
                    let (mut first, mut last) = (None, 0);
                    for _ in 0..600 {
                        let s = stats(id).await.unwrap();
                        assert!(s["failed"].is_null(), "{s}");
                        if !s["checking"].as_bool().unwrap() {
                            last = s["done"].as_u64().unwrap();
                            first.get_or_insert(last);
                            if s["finished"].as_bool().unwrap() || last >= until { break; }
                        }
                        tokio::time::sleep(Duration::from_millis(50)).await;
                    }
                    let finished = stats(id).await.unwrap()["finished"].as_bool().unwrap();
                    stop(id).await.unwrap();
                    (first.unwrap(), last, finished)
                }
            };
            let (_, half, finished) = run(6_000_000).await;
            assert!(!finished && half >= 6_000_000);
            assert!(shared().lock().await.is_none(), "nothing runs while paused");
            let (resumed_at, _, finished) = run(u64::MAX).await;
            assert!(resumed_at >= 5_000_000, "continued from {resumed_at}, not from zero");
            assert!(finished);
            assert!(std::fs::read(out.join("a-big.bin")).unwrap() == big, "same bytes");
            let other = std::fs::read(out.join("sub/other.bin")).unwrap_or_default();
            assert!(other != vec![7u8; 3_000_000], "the file left out was not downloaded");
        });
    }

    #[test]
    fn reading_a_link_can_be_stopped() {
        runtime().block_on(async {
            let tmp = tempfile::tempdir().unwrap();
            let magnet = "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567";
            // A peer that never answers: only the timeout (30 s) or stopping ends this.
            let listener = std::net::TcpListener::bind("127.0.0.1:0").unwrap();
            let quiet = listener.local_addr().unwrap();
            let started = std::time::Instant::now();
            let stop = async {
                tokio::time::sleep(Duration::from_millis(500)).await;
                cancelled().notify_waiters();
            };
            let to = tmp.path().join("m");
            let (r, _) = tokio::join!(inspect(magnet, tmp.path(), &to, Duration::from_secs(30), vec![quiet]), stop);
            assert_eq!(r.unwrap_err().to_string(), "cancelled");
            assert!(started.elapsed() < Duration::from_secs(5));
        });
    }

    #[test]
    fn bad_input_is_an_error() {
        runtime().block_on(async {
            let tmp = tempfile::tempdir().unwrap();
            let bad = tmp.path().join("bad.torrent");
            std::fs::write(&bad, b"<html>not a torrent</html>").unwrap();
            for s in [bad.to_str().unwrap(), "magnet:?xt=urn:btih:zz", "/nope.torrent"] {
                assert!(inspect(s, tmp.path(), &tmp.path().join("m"), Duration::from_secs(5), vec![]).await.is_err());
            }
        });
    }
}
