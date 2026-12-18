// Renders a composition with the preinstalled Chromium and software GL.
// node render.mjs <compositionId> <out.mp4> [gl] [frames e.g. 0-59]
import { bundle } from '@remotion/bundler';
import { renderMedia, selectComposition } from '@remotion/renderer';
import path from 'node:path';
import fs from 'node:fs';

const [id = 'AcePromo', out = 'out/promo.mp4', gl = 'swangle', range] = process.argv.slice(2);
// The cloud machine's preinstalled Chrome Headless Shell; set BROWSER to use another, or leave it unset
// on a machine without it and Remotion downloads its own.
const SHELL = '/opt/pw-browsers/chromium_headless_shell-1243/chrome-headless-shell-linux64/chrome-headless-shell';
const browserExecutable = process.env.BROWSER ?? (fs.existsSync(SHELL) ? SHELL : null);
const chromiumOptions = { gl };
const t0 = Date.now();
const serveUrl = await bundle({ entryPoint: path.resolve('src/index.ts') });
const t1 = Date.now();
const composition = await selectComposition({ serveUrl, id, browserExecutable, chromiumOptions });
let frames = 0;
await renderMedia({
  composition, serveUrl, codec: 'h264', outputLocation: out, browserExecutable, chromiumOptions,
  concurrency: Number(process.env.CONC ?? 1), crf: 18, pixelFormat: 'yuv420p',
  frameRange: range ? range.split('-').map(Number) : undefined,
  onProgress: ({ renderedFrames }) => { frames = renderedFrames; },
});
const t2 = Date.now();
console.log(JSON.stringify({ id, gl, bundleSec: (t1 - t0) / 1000, renderSec: (t2 - t1) / 1000, frames, fps: +(frames / ((t2 - t1) / 1000)).toFixed(2) }));
