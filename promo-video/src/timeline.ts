// Every object's state as a pure function of the frame. All timings come from cues.json (tip 7).
import cues from './cues.json';
import {E, Key, V3, deg, mix, mix3, prog, settle, sweepAt, track} from './anim';

// ---- Sizes (world units) ----
export const SCREEN_W = 0.923;
export const SCREEN_H = 2.0; // 1080 x 2340 screenshots: 0.4615 aspect
export const SCREEN_R = 0.085;
export const BODY_W = 0.99;
export const BODY_H = 2.07;
export const BODY_D = 0.085;
export const BODY_BEVEL = 0.012;
export const BODY_R = 0.13;
export const SCREEN_Z = BODY_D / 2 + BODY_BEVEL + 0.0015;
export const TILE = 1.5;
export const TILE_D = 0.26;
export const TILE_CORNER = 0.653; // where the superellipse (n = 5) crosses its diagonal

export type ScreenId = 'qualities' | 'video-found' | 'downloads' | 'audio-only' | 'library' | 'dark-library';

const shot = (id: number) => cues.shots[id - 1];
const H = (id: number) => shot(id).hero;
const mv = (name: string) => {
  const m = cues.moves.find((x) => x.name === name);
  if (!m) throw new Error(`move ${name} missing from cues.json`);
  return m;
};

// ---- UI rectangles from the real 1080 x 2340 screenshots, in phone-local units ----
const ux = (x: number) => (x / 1080 - 0.5) * SCREEN_W;
const uy = (y: number) => (0.5 - y / 2340) * SCREEN_H;
const uw = (w: number) => (w / 1080) * SCREEN_W;
const uh = (h: number) => (h / 2340) * SCREEN_H;
export interface Rect { x: number; y: number; w: number; h: number }
const rect = (x0: number, y0: number, x1: number, y1: number): Rect => ({
  x: ux((x0 + x1) / 2), y: uy((y0 + y1) / 2), w: uw(x1 - x0), h: uh(y1 - y0),
});
export const RECTS = {
  rows: [rect(44, 1365, 1036, 1521), rect(44, 1522, 1036, 1678), rect(44, 1679, 1036, 1835)],
  card: rect(33, 1637, 1047, 2021),
  bar: rect(77, 810, 1003, 826),
  thumb1: rect(44, 711, 524, 981),
  thumb2: rect(557, 711, 1036, 981),
};

// ---- Camera ----
export interface Cam { target: V3; d: number; yaw: number; pitch: number; shiftY: number; roll: number }
const blendCam = (a: Cam, b: Cam, t: number): Cam => ({
  target: mix3(a.target, b.target, t), d: mix(a.d, b.d, t), yaw: mix(a.yaw, b.yaw, t),
  pitch: mix(a.pitch, b.pitch, t), shiftY: mix(a.shiftY, b.shiftY, t), roll: mix(a.roll, b.roll, t),
});
export const camPosition = (c: Cam): V3 => {
  const y = deg(c.yaw);
  const p = deg(c.pitch);
  return [c.target[0] + c.d * Math.sin(y) * Math.cos(p), c.target[1] + c.d * Math.sin(p), c.target[2] + c.d * Math.cos(y) * Math.cos(p)];
};

// Rotate a local point by rotZ then rotY (three.js Euler order XYZ with x = 0).
const rotZY = (p: V3, rz: number, ry: number): V3 => {
  const cz = Math.cos(rz), sz = Math.sin(rz);
  const x1 = p[0] * cz - p[1] * sz, y1 = p[0] * sz + p[1] * cz, z1 = p[2];
  const cy = Math.cos(ry), sy = Math.sin(ry);
  return [x1 * cy + z1 * sy, y1, -x1 * sy + z1 * cy];
};

// ---- State ----
export interface State {
  f: number;
  cam: Cam;
  glow: number;
  glowTint: number; // 0 = Ace colours, 1 = violet night (shot 8)
  tile: {
    visible: boolean; pos: V3; rotY: number; rotZ: number; scale: number;
    body: V3; // non-uniform morph of the body (x, y, depth)
    uiBack: number; // 0 = hidden, else uniform scale of the UI plane on the back
    sweep: number; ring: {head: number; tail: number}; glint: number;
  };
  phone: {
    visible: boolean; pos: V3; rotY: number; scale: number;
    screenA: ScreenId; screenB: ScreenId; push: number; sweep: number; sweepStrength: number;
    screenOn: boolean; // off (black glass) until the icon lands in it and becomes the screen
  };
  rows: {lift: number[]; sweep: number[]};
  card: {lift: number; sweep: number};
  bar: {visible: boolean; merge: number; z: number; round: number; bars: number[][]; flips: number[]; sweep: number; slot: number};
  thumb: {lift: number; player: boolean; sweep: number};
}

const N_BARS = 36;
export const BAR_COUNT = N_BARS;
const WAVE_W = 4.8;
const PITCH = WAVE_W / N_BARS;
const WAVE_Y = -0.3;

const waveHeight = (i: number, f: number) => {
  const env = 0.3 + 0.7 * Math.exp(-Math.pow((i - 17.5) / 10, 2));
  const beatT = ((f % 15) + 15) % 15;
  const pulse = 0.5 + 0.5 * Math.exp(-beatT / 5);
  const n = 0.5 + 0.5 * Math.sin(i * 1.37 + f * 0.31) * Math.sin(i * 0.53 - f * 0.17 + 1.3);
  const hero = 1 + 0.55 * Math.exp(-Math.pow((f - (H(6) + 2)) / 5, 2));
  return Math.min(0.8, 0.06 + 0.74 * env * pulse * (0.35 + 0.65 * n) * hero);
};

export const getState = (f: number): State => {
  // ---------- Tile (shots 1-2 and 9) ----------
  const turn = mv('tile-turn');
  const tts = mv('tile-to-screen');
  const spinIcon = mv('spin-to-icon');
  const inShot9 = f >= 866;
  let tileRotY: number, tileRotZ: number, tilePos: V3, tileScale: number, body: V3, uiBack = 0;
  if (!inShot9) {
    tileRotY = track(f, [[0, -82, E.linear], [turn.start, -79, E.inOutStrong], [turn.end, 0, E.linear], [186, 0, E.inOut], [tts.end, 180]]);
    tileRotZ = track(f, [[0, 11, E.linear], [turn.start, 9, E.inOutStrong], [turn.end, 0]]);
    const z = track(f, [[tts.start, 0, E.inOut], [186, 0.75, E.inOut], [tts.end, SCREEN_Z + 0.004]]);
    tilePos = [0, 0, z];
    tileScale = track(f, [[tts.start, 1, E.inOut], [186, 1.06, E.inOut], [tts.end, 1]]) * settle(f, H(2));
    const m = prog(f, 186, tts.end, E.inOut);
    body = [mix(1, SCREEN_W / TILE, m), mix(1, SCREEN_H / TILE, m), mix(1, 0.04, m)];
    uiBack = f >= 186 ? mix(0.82, 1, m) : 0;
  } else {
    tileRotY = track(f, [[866, 90, E.out], [spinIcon.end, 360]]);
    tileRotZ = 0;
    tilePos = [0, 0, 0];
    tileScale = track(f, [[866, 0.92, E.out], [spinIcon.end, 1]]) * settle(f, H(9));
    body = [1, 1, track(f, [[866, 0.3, E.out], [882, 1]])];
  }
  // The comet of light that runs around the tile's edge.
  let head = 0, tail = 0;
  if (f < 160) {
    head = track(f, [[0, -40, E.inOut], [H(1), 45, E.inOut], [140, 405]]);
    const len = track(f, [[0, 10, E.inOut], [20, 70, E.linear], [130, 70, E.inOut], [152, 0]]);
    tail = head - len;
  } else if (f >= 894) {
    head = track(f, [[894, 45, E.inOut], [950, 405]]);
    const len = track(f, [[894, 0, E.out], [908, 90, E.linear], [938, 90, E.inOut], [958, 0]]);
    tail = head - len;
  }
  const glint = Math.exp(-Math.pow((f - (H(1) + 1)) / 4, 2)) + 0.8 * Math.exp(-Math.pow((f - (H(9) + 2)) / 5, 2));
  const tileSweep = Math.max(sweepAt(f, H(2) - 4, 18), sweepAt(f, H(9) - 4, 20));

  // ---------- Phone ----------
  const rise = mv('phone-rise');
  const spin = mv('spin-to-browse');
  const turnD = mv('turn-to-downloads');
  const turnK = mv('turn-to-dark');
  const phoneKeys: Key[] = [
    [rise.start, 14, E.out], [rise.end, 0, E.inOut],
    [294, -12, E.linear], [spin.start, -12, E.inOutStrong], [spin.end, 354, E.inOut],
    [turnD.start, 366, E.in], [442, 450, E.outSoft], [turnD.end, 360, E.inOut],
    [596, 366, E.inOut], [626, 360, E.inOut],
    [turnK.start, 352, E.in], [750, 270, E.outSoft], [turnK.end, 354, E.inOut],
    [spinIcon.start, 364, E.in], [866, 810],
  ];
  const phoneRotY = track(f, phoneKeys);
  const phoneY = track(f, [[rise.start, -3.6, E.out], [rise.end, 0]]);
  const phoneScale = track(f, [[spinIcon.start, 1, E.in], [866, 0.66]]);

  // Which real screen is on the glass. Swaps happen edge-on (hidden) or as the app's own push.
  let screenA: ScreenId = 'qualities';
  let screenB: ScreenId = 'qualities';
  let push = 0;
  if (f >= spin.start && phoneRotY >= 170) screenA = 'video-found';
  if (f >= 442) screenA = 'downloads';
  const pa = mv('push-audio');
  if (f >= pa.start) { screenA = 'downloads'; screenB = 'audio-only'; push = prog(f, pa.start, pa.end, E.inOut); }
  if (f >= pa.end) { screenA = 'audio-only'; push = 0; }
  const pl = mv('push-library');
  if (f >= pl.start) { screenA = 'audio-only'; screenB = 'library'; push = prog(f, pl.start, pl.end, E.inOut); }
  if (f >= pl.end) { screenA = 'library'; push = 0; }
  if (f >= 750) { screenA = 'dark-library'; push = 0; }
  if (push === 0) screenB = screenA;
  const phoneSweep = sweepAt(f, H(8) - 4, 20);

  // ---------- Quality rows (shot 3) ----------
  const rl = mv('rows-lift');
  const rd = mv('rows-drop');
  const rowLift = [0, 1, 2].map((i) => prog(f, rl.start + i * 1.5, rl.end + i * 1.5, E.out) * (1 - prog(f, rd.start, rd.end, E.in)));
  const rowSweep = [0, 1, 2].map((i) => sweepAt(f, H(3) + 2 + i * 2, 18));

  // ---------- "Video found" card (shot 4) ----------
  const cl = mv('card-lift');
  const cd = mv('card-drop');
  const cardLift = prog(f, cl.start, cl.end, E.out) * (1 - prog(f, cd.start, cd.end, E.in));

  // ---------- Light bar -> waveform -> library tiles (shots 5-7) ----------
  const bs = mv('bar-stretch');
  const bb = mv('bar-break');
  const fold = mv('fold-to-library');
  const S = prog(f, bs.start, bs.end, E.out);
  const merge = 1 - prog(f, bb.start, bb.start + 18, E.inOut);
  const amp = prog(f, bb.start + 16, bb.end, E.out);
  const barW = mix(RECTS.bar.w, WAVE_W, S);
  const barCy = track(f, [[bs.end, RECTS.bar.y, E.inOut], [540, WAVE_Y]]);
  const bars: number[][] = [];
  const flips: number[] = [];
  for (let i = 0; i < N_BARS; i++) {
    // wave layout
    const xw = (i - (N_BARS - 1) / 2) * (barW / N_BARS);
    const segW = mix(barW / N_BARS, 0.07, 1 - merge);
    const hW = mix(mix(RECTS.bar.h, 0.11, S), waveHeight(i, f), amp);
    // folded layout: two groups of 18 that tile the two library thumbnails exactly
    const g = i < 18 ? RECTS.thumb1 : RECTS.thumb2;
    const j = i % 18;
    const xf = g.x + (j - 8.5) * (g.w / 18);
    const k = prog(f, fold.start + j * 0.35, fold.start + 16 + j * 0.35, E.inOut);
    bars.push([mix(xw, xf, k), mix(barCy, g.y, k), mix(segW, g.w / 18 + 0.0004, k), mix(hW, g.h, k)]);
    flips.push(prog(f, fold.start + 15 + j * 0.35, fold.start + 21 + j * 0.35, E.inOut));
  }
  const barZ = mix(mix(SCREEN_Z + 0.003, SCREEN_Z + 0.34, S), SCREEN_Z + 0.003, prog(f, fold.start, fold.start + 16, E.inOut));
  const barVisible = f >= bs.start - 6 && f < fold.end + 1;
  const barRound = mix(1, 0.12, prog(f, fold.start, fold.start + 16, E.inOut));
  const barSweep = sweepAt(f, H(5) + 3, 22);

  // ---------- Library thumbnail -> player (shot 7) ----------
  const po = mv('player-open');
  const pc = mv('player-close');
  const thumbLift = prog(f, po.start, po.end, E.out) * (1 - prog(f, pc.start, pc.end, E.inOut));

  // ---------- Camera ----------
  const tr = (p: V3) => rotZY(p, deg(tileRotZ), deg(tileRotY));
  const edgeY = track(f, [[0, -0.3, E.inOut], [H(1) + 4, 0.56, E.inOut], [90, 0.6]]);
  const edgeX = (TILE / 2) * Math.pow(1 - Math.pow(Math.abs(edgeY) / (TILE / 2), 5), 1 / 5); // on the squircle
  const camA: Cam = {
    target: tr([edgeX, edgeY, 0]),
    d: track(f, [[0, 1.15, E.inOut], [H(1), 0.95, E.inOut], [86, 1.3]]),
    yaw: tileRotY + 90 - 28, pitch: 3, shiftY: 0, roll: 0,
  };
  const camB: Cam = {target: [0, 0, 0], d: tw2(f, 90, 170, 6.4, 5.9), yaw: tw2(f, 90, 200, -6, 4), pitch: 0, shiftY: -130, roll: 0};
  const camC: Cam = {target: [0, 0, 0], d: tw2(f, 176, 329, 5.75, 5.3), yaw: tw2(f, 176, 329, 6, -5), pitch: 1, shiftY: 345, roll: 0};
  const camD: Cam = {target: [0, 0, 0], d: tw2(f, 300, 445, 6.05, 5.65), yaw: tw2(f, 300, 445, -5, 4), pitch: 1, shiftY: 265, roll: 0};
  const camE: Cam = {target: [0, 0, 0], d: tw2(f, 436, 540, 6.5, 6.0), yaw: tw2(f, 436, 540, 8, -2), pitch: 2, shiftY: 260, roll: 0};
  const camF: Cam = {target: [0, -0.05, 0], d: tw2(f, 494, 560, 6.7, 6.45), yaw: tw2(f, 494, 560, 1, -2), pitch: 0, shiftY: 250, roll: 0};
  const camG: Cam = {target: [0, -0.1, 0], d: tw2(f, 536, 640, 6.4, 5.9), yaw: tw2(f, 536, 640, -1, -6), pitch: 0, shiftY: 250, roll: 0};
  const camH: Cam = {target: [0, 0.05, 0], d: tw2(f, 598, 760, 5.8, 5.4), yaw: tw2(f, 598, 760, -5, 4), pitch: 1, shiftY: 295, roll: 0};
  const camI: Cam = {target: [0, 0.05, 0], d: tw2(f, 730, 880, 5.85, 5.5), yaw: tw2(f, 730, 880, 4, -3), pitch: 1, shiftY: 330, roll: 0};
  const camJ: Cam = {target: [0, 0, 0], d: tw2(f, 836, 1079, 7.0, 5.85), yaw: tw2(f, 836, 1079, 4, -2), pitch: 0, shiftY: -125, roll: 0};
  const chain: [Cam, number, number][] = [
    [camB, 78, 130], [camC, 176, 209], [camD, 300, 345], [camE, 436, 476], [camF, 494, 536],
    [camG, 536, 562], [camH, 598, 640], [camI, 730, 775], [camJ, 836, 880],
  ];
  let cam = camA;
  for (const [next, a, b] of chain) cam = blendCam(cam, next, prog(f, a, b, E.inOut));

  // ---------- Background glow ----------
  const glow = track(f, [[0, 0, E.inOut], [40, 0.12, E.inOut], [130, 0.42, E.linear], [740, 0.42, E.inOut], [775, 0.26, E.linear], [850, 0.26, E.inOut], [905, 0.5, E.linear], [1079, 0.56]]);
  const glowTint = track(f, [[735, 0, E.inOut], [775, 1, E.linear], [850, 1, E.inOut], [895, 0]]);

  return {
    f, cam, glow, glowTint,
    tile: {
      visible: f < tts.end + 1 || inShot9, pos: tilePos, rotY: tileRotY, rotZ: tileRotZ, scale: tileScale, body, uiBack,
      sweep: tileSweep, ring: {head, tail}, glint,
    },
    phone: {
      visible: f >= rise.start && f < 866, pos: [0, phoneY, 0], rotY: phoneRotY, scale: phoneScale,
      screenA, screenB, push, sweep: phoneSweep, sweepStrength: 0.55, screenOn: f >= tts.end,
    },
    rows: {lift: rowLift, sweep: rowSweep},
    card: {lift: cardLift, sweep: sweepAt(f, H(4) + 2, 18)},
    bar: {visible: barVisible, merge, z: barZ, round: barRound, bars, flips, sweep: barSweep, slot: S * (f < 540 ? 1 : 0)},
    thumb: {lift: thumbLift, player: thumbLift > 0.45, sweep: sweepAt(f, H(7) + 8, 18)},
  };
};

// Linear drift that keeps moving (the camera never stops).
function tw2(f: number, a: number, b: number, from: number, to: number) {
  const t = (f - a) / (b - a);
  return from + (to - from) * t;
}
