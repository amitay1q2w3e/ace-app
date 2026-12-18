import {Easing, interpolate} from 'remotion';

export type V3 = [number, number, number];
export type Ease = (t: number) => number;

export const E = {
  linear: ((t: number) => t) as Ease,
  inOut: Easing.bezier(0.65, 0, 0.35, 1) as Ease,
  inOutStrong: Easing.bezier(0.75, 0, 0.25, 1) as Ease,
  out: Easing.bezier(0.16, 1, 0.3, 1) as Ease,
  outSoft: Easing.bezier(0.33, 1, 0.68, 1) as Ease,
  in: Easing.bezier(0.5, 0, 0.75, 0) as Ease,
};

const CLAMP = {extrapolateLeft: 'clamp', extrapolateRight: 'clamp'} as const;

export const tw = (f: number, a: number, b: number, from: number, to: number, e: Ease = E.inOut) =>
  interpolate(f, [a, b], [from, to], {...CLAMP, easing: e});

export const prog = (f: number, a: number, b: number, e: Ease = E.inOut) => tw(f, a, b, 0, 1, e);

export const mix = (a: number, b: number, t: number) => a + (b - a) * t;
export const mix3 = (a: V3, b: V3, t: number): V3 => [mix(a[0], b[0], t), mix(a[1], b[1], t), mix(a[2], b[2], t)];
export const deg = (d: number) => (d * Math.PI) / 180;

/** Piecewise keyframes: [frame, value, easing of the segment that starts here]. */
export type Key = [number, number, Ease?];
export const track = (f: number, keys: Key[]): number => {
  if (f <= keys[0][0]) return keys[0][1];
  for (let i = 0; i < keys.length - 1; i++) {
    const [fa, va, ea] = keys[i];
    const [fb, vb] = keys[i + 1];
    if (f <= fb) {
      if (fb === fa) return vb;
      const t = (f - fa) / (fb - fa);
      return va + (vb - va) * (ea ?? E.inOut)(t);
    }
  }
  return keys[keys.length - 1][1];
};

/** The hero settle: 1.00 -> 1.04 -> 1.00 over `len` frames, no second wobble. */
export const settle = (f: number, hero: number, amp = 0.04, len = 10) => {
  const t = (f - hero) / len;
  return t <= 0 || t >= 1 ? 1 : 1 + amp * Math.sin(Math.PI * t);
};

/** Progress of a light sweep that starts at `start` and lasts `len` frames; -1 when off. */
export const sweepAt = (f: number, start: number, len = 18) => {
  const t = (f - start) / len;
  return t < 0 || t > 1 ? -1 : t;
};

/** Deterministic hash noise in [0, 1). */
export const hash = (n: number) => {
  const s = Math.sin(n * 127.1 + 311.7) * 43758.5453;
  return s - Math.floor(s);
};
