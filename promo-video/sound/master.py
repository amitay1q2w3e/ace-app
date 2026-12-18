#!/usr/bin/env python3
"""Master the promo soundtrack (tip 8): -14 LUFS integrated, true peak at or under -1 dBTP.

Reads sound/mix.wav and writes sound/master.wav (48 kHz, 32-bit float). Loudness is measured as in
ITU-R BS.1770-4 (K-weighting, 400 ms blocks, -70 LUFS and -10 LU gates). Peaks are caught by a
look-ahead limiter that works on the 4x oversampled signal, so the peaks between samples count too.
"""
import os
import sys

import numpy as np
from scipy import ndimage, signal
from scipy.io import wavfile

TARGET_LUFS = -14.0
CEILING_DBTP = -1.2          # 0.2 dB below the -1 dBTP limit, for the AAC encoder's own overshoot
LOOKAHEAD_S = 0.002
RELEASE_S = 0.08

HERE = os.path.dirname(os.path.abspath(__file__))


def kweight(x, sr):
    assert sr == 48000
    b1, a1 = [1.53512485958697, -2.69169618940638, 1.19839281085285], [1.0, -1.69065929318241, 0.73248077421585]
    b2, a2 = [1.0, -2.0, 1.0], [1.0, -1.99004745483398, 0.99007225036621]
    return signal.lfilter(b2, a2, signal.lfilter(b1, a1, x, axis=0), axis=0)


def integrated_lufs(x, sr):
    z = kweight(x, sr) ** 2
    n, hop = int(0.4 * sr), int(0.1 * sr)
    c = np.concatenate([np.zeros((1, z.shape[1])), np.cumsum(z, axis=0)])
    starts = np.arange(0, len(z) - n + 1, hop)
    ms = ((c[starts + n] - c[starts]) / n).sum(1)
    lk = -0.691 + 10 * np.log10(ms + 1e-20)
    ms = ms[lk > -70]
    rel = -0.691 + 10 * np.log10(ms.mean()) - 10
    ms = ms[-0.691 + 10 * np.log10(ms) > rel]
    return -0.691 + 10 * np.log10(ms.mean())


def true_peak_env(x):
    up = signal.resample_poly(x, 4, 1, axis=0)
    p = np.abs(up).max(1)
    p = p[:len(x) * 4].reshape(len(x), 4).max(1)
    return p


def true_peak_db(x):
    return 20 * np.log10(true_peak_env(x).max())


def limit(x, sr, ceiling_db):
    T = 10 ** (ceiling_db / 20)
    need = np.minimum(1.0, T / np.maximum(true_peak_env(x), 1e-12))
    L = int(LOOKAHEAD_S * sr)
    g = ndimage.minimum_filter1d(need, size=2 * L + 1, origin=-L)        # min over the next L samples
    g = np.convolve(np.concatenate([np.ones(L), g]), np.ones(L) / L, mode='valid')[:len(x)]   # ramp down over L
    k = np.exp(-1.0 / (RELEASE_S * sr))
    out = np.empty_like(g)
    cur = 1.0
    for i, v in enumerate(g):                    # recover slowly, never above what the look-ahead allows
        cur = v if v < cur else min(v, 1.0 - (1.0 - cur) * k)
        out[i] = cur
    return x * out[:, None], out


def main(src, dst):
    sr, x = wavfile.read(src)
    x = x.astype(np.float64)
    gain_db = TARGET_LUFS - integrated_lufs(x, sr)
    for _ in range(3):                           # the limiter takes a little loudness; correct for it
        y, g = limit(x * 10 ** (gain_db / 20), sr, CEILING_DBTP)
        err = TARGET_LUFS - integrated_lufs(y, sr)
        if abs(err) < 0.05:
            break
        gain_db += err
    tp = true_peak_db(y)
    red = -20 * np.log10(g.min())
    busy = np.mean(g < 10 ** (-0.5 / 20)) * 100
    print(f'gain {gain_db:+.2f} dB -> {integrated_lufs(y, sr):.2f} LUFS, true peak {tp:.2f} dBTP, '
          f'max gain reduction {red:.1f} dB, more than 0.5 dB of reduction {busy:.1f}% of the time')
    assert tp <= -1.0, 'true peak above -1 dBTP'
    wavfile.write(dst, sr, y.astype(np.float32))
    return g


if __name__ == '__main__':
    src = sys.argv[1] if len(sys.argv) > 1 else os.path.join(HERE, 'mix.wav')
    dst = sys.argv[2] if len(sys.argv) > 2 else os.path.join(HERE, 'master.wav')
    g = main(src, dst)
    sr = 48000
    blocks = np.where(g < 10 ** (-0.5 / 20))[0] / sr
    if len(blocks):
        runs = np.split(blocks, np.where(np.diff(blocks) > 0.05)[0] + 1)
        print('limiting (more than 0.5 dB) at: ' + ', '.join(
            f'{r[0]:.2f}-{r[-1]:.2f} s ({-20 * np.log10(g[int(r[0] * sr):int(r[-1] * sr) + 1].min()):.1f} dB)' for r in runs))
