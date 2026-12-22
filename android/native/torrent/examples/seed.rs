//! Test helper: shares two made-up files from this computer and runs a tiny tracker for them.
//! `cargo run --example seed -- <folder>` writes <folder>/test.torrent, then runs until stopped.
use librqbit::{create_torrent, spawn_utils::BlockingSpawner, AddTorrent, AddTorrentOptions, CreateTorrentOptions, ListenerMode, ListenerOptions, Session, SessionOptions};
use std::io::{Read, Write};
use std::net::{Ipv4Addr, TcpListener};

#[tokio::main]
async fn main() -> anyhow::Result<()> {
    let dir = std::path::PathBuf::from(std::env::args().nth(1).expect("folder"));
    let src = dir.join("src");
    std::fs::create_dir_all(src.join("extras"))?;
    std::fs::write(src.join("film.mp4"), (0..9_000_000u32).map(|i| (i.wrapping_mul(2654435761) >> 13) as u8).collect::<Vec<_>>())?;
    std::fs::write(src.join("extras/notes.txt"), "hello ".repeat(5000))?;
    std::fs::write(src.join("extras/skip.bin"), vec![9u8; 2_000_000])?;
    let tracker = TcpListener::bind((Ipv4Addr::LOCALHOST, 0))?;
    let made = create_torrent(&src, CreateTorrentOptions {
        piece_length: Some(65536),
        trackers: vec![format!("http://127.0.0.1:{}/announce", tracker.local_addr()?.port())],
        ..Default::default()
    }, &BlockingSpawner::new(1)).await?;
    let session = Session::new_with_opts(src.clone(), SessionOptions {
        dht: None, ipv4_only: true, disable_local_service_discovery: true, disable_trackers: true,
        listen: Some(ListenerOptions { mode: ListenerMode::TcpOnly, listen_addr: (Ipv4Addr::LOCALHOST, 0).into(), ..Default::default() }),
        ..Default::default()
    }).await?;
    let h = session.add_torrent(AddTorrent::from_bytes(made.as_bytes()?), Some(AddTorrentOptions {
        overwrite: true, output_folder: Some(src.to_string_lossy().into()), ..Default::default()
    })).await?.into_handle().unwrap();
    h.wait_until_completed().await?;
    let port = session.listen_addr().unwrap().port();
    std::thread::spawn(move || for c in tracker.incoming().flatten() {
        let mut c = c;
        let _ = c.read(&mut [0u8; 4096]);
        let mut body = b"d8:intervali60e5:peers6:".to_vec();
        body.extend([127, 0, 0, 1]);
        body.extend(port.to_be_bytes());
        body.push(b'e');
        let _ = write!(c, "HTTP/1.1 200 OK\r\nContent-Length: {}\r\nConnection: close\r\n\r\n", body.len());
        let _ = c.write_all(&body);
    });
    std::fs::write(dir.join("test.torrent"), made.as_bytes()?)?;
    println!("ready");
    std::future::pending::<()>().await;
    Ok(())
}
