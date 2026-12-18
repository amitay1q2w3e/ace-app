// Renders single frames to PNG for review (tip 6).
// node stills.mjs [frames e.g. 45,135] [outDir] [scale]
import {bundle} from '@remotion/bundler';
import {openBrowser, renderStill, selectComposition} from '@remotion/renderer';
import path from 'node:path';
import fs from 'node:fs';

const frames = (process.argv[2] ?? '45,135,240,360,480,570,660,780,900').split(',').map(Number);
const outDir = process.argv[3] ?? 'out/stills';
const scale = Number(process.argv[4] ?? 1);
fs.mkdirSync(outDir, {recursive: true});
// The cloud machine's preinstalled Chrome Headless Shell; set BROWSER to use another, or leave it unset
// on a machine without it and Remotion downloads its own.
const SHELL = '/opt/pw-browsers/chromium_headless_shell-1243/chrome-headless-shell-linux64/chrome-headless-shell';
const browserExecutable = process.env.BROWSER ?? (fs.existsSync(SHELL) ? SHELL : null);
const chromiumOptions = {gl: 'swangle'};
const t0 = Date.now();
const serveUrl = await bundle({entryPoint: path.resolve('src/index.ts')});
const puppeteerInstance = await openBrowser('chrome', {browserExecutable, chromiumOptions});
const composition = await selectComposition({serveUrl, id: 'AcePromo', puppeteerInstance, browserExecutable, chromiumOptions});
console.log(`bundled + selected in ${(Date.now() - t0) / 1000}s`);
for (const frame of frames) {
  const t = Date.now();
  const output = `${outDir}/f${String(frame).padStart(4, '0')}.png`;
  await renderStill({composition, serveUrl, frame, output, puppeteerInstance, scale, imageFormat: 'png', browserExecutable, chromiumOptions,
    onBrowserLog: (l) => { if (l.type === 'error' || l.type === 'warning') console.log(`[browser ${l.type}] ${l.text.slice(0, 400)}`); }});
  console.log(`frame ${frame} -> ${output} in ${(Date.now() - t) / 1000}s`);
}
await puppeteerInstance.close({silent: true});
