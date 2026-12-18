#!/usr/bin/env python3
"""Ace promo soundtrack: an original 120 BPM music bed and sound effects, synthesized here from code.

Tip 7: every sound is placed from src/cues.json, the same file that drives the picture.
Tip 8: no samples or third-party recordings are used, so there is nothing to license
       (see sound/CREDITS.txt); sound/master.py sets the loudness and limits true peaks to -1 dB.

Writes sound/stems/music.wav, sound/stems/sfx.wav and sound/mix.wav (48 kHz, stereo, 32-bit float).
"""
import json
import os

import numpy as np
from scipy import signal
from scipy.io import wavfile

SR = 48000
HERE = os.path.dirname(os.path.abspath(__file__))
cues = json.load(open(os.path.join(HERE, '..', 'src', 'cues.json')))
FPS = cues['fps']
BEAT = 60.0 / cues['bpm']          # 0.5 s: a beat every 15 frames
BAR = 4 * BEAT                      # 2 s
DUR = cues['durationInFrames'] / FPS
N = int(round(DUR * SR))
rng = np.random.default_rng(2024)

shots = {s['id']: s for s in cues['shots']}
moves = {m['name']: m for m in cues['moves']}
sec = lambda frame: frame / FPS


# ---------------------------------------------------------------- basics
def t_axis(n):
    return np.arange(n) / SR


def noise(n):
    return rng.standard_normal(n)


def norm(x, peak=1.0):
    m = np.max(np.abs(x))
    return x * (peak / m) if m > 0 else x


def sos(kind, f, order=2):
    return signal.butter(order, f, btype=kind, fs=SR, output='sos')


def hp(x, f, order=2):
    return signal.sosfilt(sos('highpass', f, order), x, axis=0)


def lp(x, f, order=2):
    return signal.sosfilt(sos('lowpass', f, order), x, axis=0)


def bp(x, lo, hi, order=2):
    return signal.sosfilt(sos('bandpass', [lo, hi], order), x, axis=0)


def to_stereo(x, pan=0.0):
    """Constant-power pan; the centre keeps 0 dB in each channel."""
    if x.ndim == 2:
        return x
    a = (np.clip(pan, -1, 1) + 1) * np.pi / 4
    return np.stack([x * np.cos(a), x * np.sin(a)], axis=1) * np.sqrt(2)


def pan_sweep(x, p0, p1):
    p = np.linspace(p0, p1, len(x))
    a = (p + 1) * np.pi / 4
    return np.stack([x * np.cos(a), x * np.sin(a)], axis=1) * np.sqrt(2)


def place(bus, x, t0, gain=1.0, pan=0.0):
    x = to_stereo(np.asarray(x, dtype=np.float64), pan) * gain
    fi = min(len(x) // 4, int(0.0005 * SR))
    fo = min(len(x) // 4, int(0.012 * SR))
    if fi > 0:
        x[:fi] *= np.linspace(0, 1, fi)[:, None]
    if fo > 0:
        x[-fo:] *= np.linspace(1, 0, fo)[:, None]
    i0 = int(round(t0 * SR))
    if i0 < 0:
        x, i0 = x[-i0:], 0
    n = min(len(x), N - i0)
    if n > 0:
        bus[i0:i0 + n] += x[:n]


def midi_hz(m):
    return 440.0 * 2 ** ((m - 69) / 12)


def sweep_filter(x, centers_at, width_oct=0.9):
    """Band-pass whose centre (Hz) follows centers_at(u), u = 0..1 over the clip (STFT masking)."""
    f, tt, Z = signal.stft(x, fs=SR, nperseg=1024, noverlap=768)
    u = np.clip(tt / (len(x) / SR), 0, 1)
    c = np.log2(np.maximum(centers_at(u), 20))[None, :]
    lf = np.log2(np.maximum(f, 20))[:, None]
    G = np.exp(-0.5 * ((lf - c) / width_oct) ** 2)
    _, y = signal.istft(Z * G, fs=SR, nperseg=1024, noverlap=768)
    y = y[:len(x)]
    return np.pad(y, (0, len(x) - len(y)))


def bell_env(n, peak=0.55, rise=2.0, fall=4.0):
    u = np.linspace(0, 1, n)
    return np.where(u < peak, (u / peak) ** rise, np.exp(-fall * (u - peak) / (1 - peak)))


# ---------------------------------------------------------------- sound effects
def whoosh(dur, peak=0.55, f_lo=260.0, f_hi=2400.0, pan=(0.0, 0.0), width=0.9, air=0.25):
    """Air moving past: filtered noise whose pitch and level rise and fall together."""
    n = int(dur * SR)
    env = bell_env(n, peak, 2.2, 4.5)
    pk = peak

    def centres(u):
        e = np.where(u < pk, (u / pk) ** 2.2, np.exp(-4.5 * (u - pk) / (1 - pk)))
        return f_lo * (f_hi / f_lo) ** e

    left = sweep_filter(noise(n), centres, width) * env
    right = sweep_filter(noise(n), centres, width) * env
    body = lp(noise(n), 320) * env ** 1.5
    st = np.stack([left, right], 1) * 0.6 + np.stack([body, body], 1) * air
    mono = st.mean(1)
    st = st * 0.5 + pan_sweep(mono, *pan) * 0.5
    return norm(st)


def hit(dur=2.0, sub_from=100.0, sub_to=44.0):
    """A deep, clean thump: a falling sine with a short noise body and a little air on top."""
    n = int(dur * SR)
    t = t_axis(n)
    f = sub_to + (sub_from - sub_to) * np.exp(-t / 0.07)
    sub = np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t / 0.38) * (1 - np.exp(-t / 0.003))
    body = norm(lp(noise(n), 700, 4)) * np.exp(-t / 0.09)
    top = norm(hp(noise(n), 3500)) * np.exp(-t / 0.018)
    y = sub + 0.35 * body + 0.12 * top
    return norm(np.tanh(1.6 * y))


def riser(dur):
    """Builds into a hero: noise sweeping up plus a tone gliding up an octave and a half."""
    n = int(dur * SR)
    t = t_axis(n)
    u = t / dur
    nz = np.stack([sweep_filter(noise(n), lambda v: 220 * (7000 / 220) ** (v ** 1.4), 0.7) for _ in range(2)], 1)
    nz *= (u ** 2.4)[:, None]
    f = 220 * 2 ** (1.5 * u ** 1.6)
    tone = np.sin(2 * np.pi * np.cumsum(f) / SR) * u ** 3 * 0.35
    tone += np.sin(2 * np.pi * np.cumsum(f * 2.003) / SR) * u ** 3 * 0.12
    y = norm(nz) + to_stereo(tone)
    y[-int(0.004 * SR):] *= np.linspace(1, 0, int(0.004 * SR))[:, None]   # stops dead on the hit
    return norm(y)


def reverse_swell(dur=1.0):
    """A cymbal-like swell played backwards, ending exactly on a hit."""
    n = int(dur * SR)
    t = t_axis(n)
    y = np.stack([hp(noise(n), 5000) * np.exp(-t / 0.35) for _ in range(2)], 1)
    return norm(y[::-1])


def tick(freq=3400.0, dur=0.035, click=0.35):
    """A small, dry UI tick."""
    n = int(dur * SR)
    t = t_axis(n)
    y = np.sin(2 * np.pi * freq * t) * np.exp(-t / 0.005)
    y += click * norm(hp(noise(n), 6000)) * np.exp(-t / 0.0015)
    return norm(y)


def tock(dur=0.08):
    """A rounder tap for the app's own screen changes."""
    n = int(dur * SR)
    t = t_axis(n)
    y = np.sin(2 * np.pi * 1250 * t) * np.exp(-t / 0.012) + 0.5 * np.sin(2 * np.pi * 2600 * t) * np.exp(-t / 0.006)
    y += 0.25 * norm(bp(noise(n), 1500, 6000)) * np.exp(-t / 0.002)
    return norm(y)


def lift(dur=0.5, peak=0.6):
    """Something rising off the glass: a short upward swish and a soft rising tone."""
    n = int(dur * SR)
    t = t_axis(n)
    sw = sweep_filter(noise(n), lambda u: 600 * (3600 / 600) ** u, 0.6) * bell_env(n, peak, 1.6, 5)
    f = 520 * 2 ** (0.6 * (1 - np.exp(-t / 0.08)))
    tone = np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t / 0.16) * (1 - np.exp(-t / 0.006))
    return norm(norm(sw) * 0.8 + 0.35 * tone)


def drop(move_dur, tail=0.3):
    """Settling back into the glass: a downward swish over the move, then a small, soft thud as it lands."""
    n = int((move_dur + tail) * SR)
    land = int(move_dur * SR)
    t = t_axis(n)
    sw = sweep_filter(noise(n), lambda u: 2800 * (500 / 2800) ** u, 0.6) * bell_env(n, move_dur / (move_dur + tail) * 0.85, 1.5, 6)
    tl = t_axis(n - land)
    f = 70 + 80 * np.exp(-tl / 0.03)
    thud = np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-tl / 0.09) * (1 - np.exp(-tl / 0.002))
    thud = np.concatenate([np.zeros(land), thud])
    return norm(norm(sw) * 0.7 + 0.6 * thud)


def pop(dur=0.25):
    n = int(dur * SR)
    t = t_axis(n)
    f = 380 + 600 * np.exp(-t / 0.018)
    y = np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t / 0.07) * (1 - np.exp(-t / 0.002))
    y += 0.15 * norm(hp(noise(n), 4000)) * np.exp(-t / 0.002)
    return norm(y)


def bell(freqs, dur, decay=1.2, partials=((1.0, 1.0), (2.76, 0.35), (5.40, 0.12), (8.93, 0.05)), strum=0.0):
    """Glassy bell: a few inharmonic partials, each note slightly detuned left and right."""
    n = int(dur * SR)
    out = np.zeros((n, 2))
    for i, f0 in enumerate(freqs):
        off = int(i * strum * SR)
        t = t_axis(n - off)
        for ch, det in ((0, 0.9985), (1, 1.0015)):
            y = np.zeros(n - off)
            for ratio, amp in partials:
                if f0 * ratio > 18000:
                    continue
                y += amp * np.sin(2 * np.pi * f0 * det * ratio * t) * np.exp(-t * ratio ** 0.7 / decay)
            y *= 1 - np.exp(-t / 0.002)
            out[off:, ch] += y
    return norm(out)


# ---------------------------------------------------------------- music
CHORDS = {   # pad voicings (MIDI) and bass roots
    'Am9': ([57, 60, 64, 67, 71], 33),
    'Fmaj9': ([53, 57, 60, 64, 67], 29),
    'Cmaj9': ([55, 60, 64, 67, 71, 74], 36),
    'G6': ([55, 59, 62, 64, 69], 31),
    'Dm9': ([53, 57, 60, 62, 64, 69], 38),
}
# one chord per 2-second bar (18 bars = 36 s); the end card resolves to C major
PROG = ['Am9', 'Am9', 'Fmaj9', 'Cmaj9', 'G6', 'Am9', 'Fmaj9', 'G6',      # intro, shots 2-4, build to 16 s
        'Am9', 'Fmaj9', 'Cmaj9', 'G6', 'Am9', 'Fmaj9', 'Dm9',              # "never quit" to the end card
        'Cmaj9', 'Fmaj9', 'Cmaj9']                                         # end card


def saw_additive(f, t, fmax=6000.0, phase=0.0, corner=2400.0):
    y = np.zeros_like(t)
    for k in range(1, max(1, int(fmax // f)) + 1):
        y += np.sin(2 * np.pi * k * f * t + phase * k) / k / np.sqrt(1 + (k * f / corner) ** 2)
    return y * (2 / np.pi)


def pad_note(m, n, fmax):
    t = t_axis(n)
    out = np.zeros((n, 2))
    for ch, cents in ((0, (-9, 0, 7)), (1, (-6, 3, 10))):
        for c in cents:
            out[:, ch] += saw_additive(midi_hz(m) * 2 ** (c / 1200), t, fmax, rng.uniform(0, 2 * np.pi))
    return out / 3


def build_music():
    bus = np.zeros((N, 2))
    verb_send = np.zeros((N, 2))
    t_all = t_axis(N)

    # kick times: the beat starts on shot 2 (f90 = 3.0 s), drops out for the build before 16 s and 30 s,
    # then half time on the end card and one last stab on the final downbeat (34 s)
    kicks = [3.0, 3.5]
    kicks += [k * BEAT for k in range(8, 30)]            # 4.0 .. 14.5
    kicks += [k * BEAT for k in range(32, 58)]           # 16.0 .. 28.5
    kicks += [30.0, 31.0, 32.0, 33.0, 34.0]
    kicks = sorted(set(round(k, 3) for k in kicks))

    # sidechain: pads and bass duck under each kick (the gentle pump of modern electronic music)
    sc = np.ones(N)
    for k in kicks:
        i = int(k * SR)
        m = min(N - i, int(0.45 * SR))
        sc[i:i + m] = np.minimum(sc[i:i + m], 1 - 0.45 * np.exp(-t_axis(m) / 0.11))

    # --- pads, one chord per bar
    for b, name in enumerate(PROG):
        notes, _ = CHORDS[name]
        start = b * BAR
        if b == 0:                                        # the opening swell: bars 1-2 as one long chord
            n = int(4.4 * SR)
            tt = t_axis(n)
            env = (0.1 + 0.9 * np.minimum(1, tt / 3.0) ** 1.7) * (1 - np.exp(-tt / 0.25))
            env *= np.where(tt > 4.0, np.exp(-(tt - 4.0) / 0.12), 1)
        elif b == 1:
            continue
        else:
            hold = 2.0
            n = int((hold + 0.9) * SR)
            tt = t_axis(n)
            atk = 0.18 if name != 'Dm9' else 0.6
            env = (1 - np.exp(-tt / atk)) * np.where(tt > hold, np.exp(-(tt - hold) / 0.25), 1)
            if b == len(PROG) - 1:                       # last chord rings out to the end
                env = (1 - np.exp(-tt / 0.01)) * np.exp(-tt / 0.9)
        chord = sum(pad_note(m, n, 6000) for m in notes) / len(notes)
        chord *= env[:, None]
        i0 = int(start * SR)
        seg = chord[:max(0, min(n, N - i0))]
        seg = seg * sc[i0:i0 + len(seg), None]
        g = 0.26 if 4.0 <= start < 16.0 else 0.34
        place(bus, seg, start, g)
        place(verb_send, seg, start, g * 0.65)

    # --- a low A under the opening, swelling into the first beat
    n = int(3.3 * SR)
    tt = t_axis(n)
    drone = np.sin(2 * np.pi * 55.0 * tt) + 0.35 * np.sin(2 * np.pi * 110.0 * tt) + 0.12 * np.sin(2 * np.pi * 165.0 * tt)
    drone *= (0.15 + 0.85 * np.minimum(1, tt / 2.8) ** 1.5) * (1 - np.exp(-tt / 0.4)) * np.where(tt > 3.0, np.exp(-(tt - 3.0) / 0.08), 1)
    place(bus, drone, 0.0, 0.16)

    # --- sub bass on the root, ducking with the kick, from 4 s; an octave pulse on the off-beats from 16 s
    for b, name in enumerate(PROG):
        start = b * BAR
        if start < 4.0:
            continue
        root = CHORDS[name][1]
        n = int(BAR * SR) if b < len(PROG) - 1 else int(2.0 * SR)
        tt = t_axis(n)
        f = midi_hz(root + 12)                            # the octave above the root: A2 = 110 Hz etc.
        sub = 0.32 * np.sin(2 * np.pi * f / 2 * tt) + 0.6 * np.sin(2 * np.pi * f * tt) + 0.15 * np.sin(2 * np.pi * 2 * f * tt)
        env = (1 - np.exp(-tt / 0.01)) * np.where(tt > n / SR - 0.05, np.exp(-(tt - (n / SR - 0.05)) / 0.02), 1)
        if start >= 30.0:
            env *= 0.7 if start < 34.0 else np.exp(-tt / 0.8)
        i0 = int(start * SR)
        seg = sub * env * sc[i0:i0 + n]
        place(bus, seg, start, 0.20 if start < 16.0 else 0.25)
        if 16.0 <= start < 30.0:                          # off-beat octave plucks for drive
            for k in range(4):
                tk = start + k * BEAT + BEAT / 2
                m = int(0.22 * SR)
                ttt = t_axis(m)
                pl = (np.sin(2 * np.pi * 2 * f * ttt) + 0.3 * np.sin(2 * np.pi * 4 * f * ttt)) * np.exp(-ttt / 0.09)
                place(bus, pl, tk, 0.10)

    # --- kick
    n = int(0.5 * SR)
    tt = t_axis(n)
    f = 52 + 120 * np.exp(-tt / 0.026)
    kick = np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-tt / 0.13) * (1 - np.exp(-tt / 0.0015))
    kick += 0.35 * norm(bp(noise(n), 1800, 6000)) * np.exp(-tt / 0.004)
    kick = norm(np.tanh(1.8 * kick))
    for k in kicks:
        g = 0.36 if k < 16.0 else (0.42 if k < 30.0 else (0.34 if k < 34.0 else 0.45))
        if k in (3.0, 3.5):
            g = 0.30
        place(bus, kick, k, g)

    # --- clap on beats 2 and 4 (from 8 s), resting through each build
    n = int(0.35 * SR)
    tt = t_axis(n)
    cl = np.zeros(n)
    for d in (0.0, 0.009, 0.018):
        i = int(d * SR)
        cl[i:] += norm(bp(noise(n - i), 900, 3800)) * np.exp(-t_axis(n - i) / (0.012 if d < 0.018 else 0.13))
    cl = norm(cl)
    for b in range(4, 15):
        if b == 7:
            continue
        for beat in (1, 3):
            tk = b * BAR + beat * BEAT
            place(bus, cl, tk, 0.16, pan=0.0)
            place(verb_send, cl, tk, 0.10)

    # --- hats: 8ths until the first build, 16ths in the second half, quiet ticks on the end card
    n = int(0.06 * SR)
    hat = norm(hp(noise(n), 8000, 4)) * np.exp(-t_axis(n) / 0.022)
    n2 = int(0.4 * SR)
    ohat = norm(hp(noise(n2), 7000, 4)) * np.exp(-t_axis(n2) / 0.16)
    for k in range(12, 60 * 2):                         # 8th notes from 3.0 s
        tk = k * BEAT / 2
        if tk >= 36.0:
            break
        if 15.0 <= tk < 16.0 or 29.0 <= tk < 30.0 or tk >= 34.0:
            continue
        g = 0.09 if k % 2 == 0 else 0.14
        if tk >= 30.0:
            g *= 0.6
        place(bus, hat, tk, g, pan=0.25)
        if 16.0 <= tk < 29.0:
            place(bus, hat, tk + BEAT / 4, 0.045, pan=0.3)
            if k % 8 == 7:
                place(bus, ohat, tk, 0.06, pan=-0.2)

    # --- arpeggio from the "never quit" drop to the end card: 8th notes, plucky, with a dotted-8th echo
    pattern = [0, 2, 4, 3, 1, 4, 2, 3]
    n = int(0.45 * SR)
    tt = t_axis(n)
    for b in range(8, 15):
        notes = CHORDS[PROG[b]][0]
        for k in range(8):
            tk = b * BAR + k * BEAT / 2
            m = notes[pattern[k] % len(notes)] + 12
            f0 = midi_hz(m)
            y = np.zeros(n)
            for h in range(1, 12):
                if h * f0 > 9000:
                    break
                y += np.sin(2 * np.pi * h * f0 * tt) / h * np.exp(-tt * (6 + 9 * h))
            y *= 1 - np.exp(-tt / 0.002)
            y = norm(y)
            vel = 0.085 if k % 2 == 0 else 0.065
            pan = -0.35 if k % 2 == 0 else 0.35
            place(bus, y, tk, vel, pan)
            for r, (dt, g, p) in enumerate(((0.375, 0.42, -pan), (0.75, 0.18, pan))):
                place(bus, lp(y, 3000), tk + dt, vel * g, p)
            place(verb_send, y, tk, vel * 0.6)

    # --- swells into the two big moments (reverse cymbal), and an airy rise under the opening
    for hit_t in (16.0, 30.0):
        rs = reverse_swell(1.0)
        place(bus, rs, hit_t - 1.0, 0.10)
    n = int(3.0 * SR)
    air = np.stack([sweep_filter(noise(n), lambda u: 800 * (5000 / 800) ** u, 1.0) for _ in range(2)], 1)
    air = norm(air) * ((t_axis(n) / 3.0) ** 2)[:, None]
    place(bus, air, 0.0, 0.05)

    bus += reverb(verb_send, 2.4, 0.9)
    return bus


def reverb(x, rt60=2.0, mix=1.0):
    """Convolution with a synthetic stereo room: decaying, darkening noise after a short pre-delay."""
    n = int(rt60 * 1.2 * SR)
    t = t_axis(n)
    ir = np.stack([noise(n), noise(n)], 1) * np.exp(-6.9 * t / rt60)[:, None]
    ir = lp(ir, 5000)
    ir = np.concatenate([np.zeros((int(0.022 * SR), 2)), ir])
    ir /= np.sqrt(np.sum(ir ** 2, axis=0))[None, :]
    y = np.stack([signal.fftconvolve(x[:, c], ir[:, c])[:N] for c in range(2)], 1)
    return y * mix


# ---------------------------------------------------------------- sound effects on the cues
def build_sfx():
    bus = np.zeros((N, 2))
    send = np.zeros((N, 2))

    def move_whoosh(name, peak_frame=None, pan=(0.0, 0.0), gain=0.42, f_hi=2400.0, pad_after=0.25):
        m = moves[name]
        a, b = sec(m['start']), sec(m['end']) + pad_after
        pk = 0.55 if peak_frame is None else (sec(peak_frame) - a) / (b - a)
        w = whoosh(b - a, float(np.clip(pk, 0.15, 0.85)), f_hi=f_hi, pan=pan)
        place(bus, w, a, gain * 1.25)
        place(send, w, a, gain * 0.35)

    # shot 1: the glint on the hero frame
    g = bell([midi_hz(96), midi_hz(103)], 1.6, decay=0.5, strum=0.012)
    place(bus, g, sec(shots[1]['hero']) - 0.01, 0.16)
    place(send, g, sec(shots[1]['hero']), 0.18)

    # whooshes for the big moves (peaks where the motion is fastest)
    move_whoosh('tile-turn', 104, pan=(-0.45, 0.05), gain=0.34, f_hi=1800)
    move_whoosh('tile-to-screen', 193, pan=(0.0, 0.0), gain=0.40)
    move_whoosh('spin-to-browse', 324, pan=(-0.6, 0.6), gain=0.40)
    move_whoosh('turn-to-downloads', 444, pan=(0.4, -0.2), gain=0.34)
    move_whoosh('bar-break', 520, pan=(0.0, 0.0), gain=0.30, f_hi=3200)
    move_whoosh('fold-to-library', 605, pan=(0.3, -0.3), gain=0.28)
    move_whoosh('turn-to-dark', 750, pan=(-0.4, 0.2), gain=0.34)
    move_whoosh('spin-to-icon', 861, pan=(0.6, -0.6), gain=0.46, f_hi=3000)

    # the icon lands in the phone and becomes its screen (motion stops on f204)
    place(bus, tock(), sec(204), 0.20)

    # lifts and drops of the floating layers
    # each lift is loudest on the frame where the layer moves fastest (measured: f241, f356, f660)
    for name, fastest in (('rows-lift', 241), ('card-lift', 356), ('player-open', 660)):
        a = moves[name]['start']
        place(bus, lift(0.5, max(0.12, sec(fastest - a) / 0.5)), sec(a), 0.36)
    # each drop lands where the motion stops: rows f306, card f426, player f727
    for name, land in (('rows-drop', 306), ('card-drop', 426), ('player-close', 727)):
        a = moves[name]['start']
        place(bus, drop(sec(land - a)), sec(a), 0.34)

    # the app's own screen pushes
    for name in ('push-audio', 'push-library'):
        place(bus, tock(), sec(moves[name]['start']), 0.16, pan=0.15)

    # bar stretch: the riser lands on the "never quit" hero, then the bar sings outwards to both sides
    h5 = sec(shots[5]['hero'])
    place(bus, riser(1.0), h5 - 1.0, 0.36)
    bs = moves['bar-stretch']
    st = whoosh(sec(bs['end'] - bs['start']) + 0.4, 0.3, 900, 5200)
    place(bus, st[:, 0], sec(bs['start']), 0.22, pan=-0.8)
    place(bus, st[:, 1], sec(bs['start']), 0.22, pan=0.8)

    # the bar breaking into segments: a scatter of tiny glassy ticks
    bb = moves['bar-break']
    for i in range(36):
        tk = sec(bb['start']) + 0.15 + rng.uniform(0, 0.5)
        place(bus, tick(rng.uniform(2600, 5200), 0.03, 0.2), tk, rng.uniform(0.025, 0.05), pan=rng.uniform(-0.8, 0.8))

    # the waveform folding into the library: a riffle of flips, one per bar (two groups of 18, as in the picture)
    fl = moves['fold-to-library']
    for j in range(18):
        for side in (-0.5, 0.5):
            tk = sec(fl['start'] + 15 + j * 0.35) + rng.uniform(0, 0.012)
            place(bus, tick(rng.uniform(1800, 3200), 0.03, 0.5), tk, 0.05, pan=side)

    # hits on the hero frames
    for sid, gain in ((2, 0.30), (4, 0.28), (5, 0.42), (6, 0.28), (8, 0.30), (9, 0.42)):
        h = hit()
        place(bus, h, sec(shots[sid]['hero']), gain)
        place(send, h, sec(shots[sid]['hero']), gain * 0.3)
    place(bus, pop(), sec(shots[7]['hero']), 0.30)

    # the end card chime: a C major add9 bell chord, rolled
    ch = bell([midi_hz(m) for m in (72, 76, 79, 86)], 3.5, decay=1.6, strum=0.035,
              partials=((1.0, 1.0), (2.0, 0.25), (3.0, 0.08), (4.2, 0.05)))
    place(bus, ch, sec(shots[9]['hero']) + 0.02, 0.26)
    place(send, ch, sec(shots[9]['hero']), 0.3)

    # a soft tick for every word that slides up (headlines a little brighter than support lines)
    for block in cues['text']:
        for line in block['lines']:
            if line['size'] != 'headline':
                continue
            for wi, _ in enumerate(line['words']):
                tk = sec(line['in'] + wi * 3)
                f = 3600 if line['size'] == 'headline' else 2700
                place(bus, tick(f * rng.uniform(0.97, 1.03)), tk, 0.035)

    bus += reverb(send, 1.8, 0.8)
    return bus


def write(path, x):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    wavfile.write(path, SR, x.astype(np.float32))


if __name__ == '__main__':
    music = build_music()
    sfx = build_sfx()
    mix = hp(music * 0.9 + sfx, 28)
    fade = int(0.35 * SR)
    mix[-fade:] *= np.linspace(1, 0, fade)[:, None] ** 2
    music[-fade:] *= np.linspace(1, 0, fade)[:, None] ** 2
    sfx[-fade:] *= np.linspace(1, 0, fade)[:, None] ** 2
    write(os.path.join(HERE, 'stems', 'music.wav'), music)
    write(os.path.join(HERE, 'stems', 'sfx.wav'), sfx)
    write(os.path.join(HERE, 'mix.wav'), mix)
    for name, x in (('music', music), ('sfx', sfx), ('mix', mix)):
        rms = np.sqrt(np.mean(x ** 2))
        print(f'{name:6s} peak {20 * np.log10(np.max(np.abs(x)) + 1e-12):6.1f} dBFS   rms {20 * np.log10(rms + 1e-12):6.1f} dBFS')
