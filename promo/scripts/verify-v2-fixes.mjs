import { bundle } from '@remotion/bundler';
import { renderStill, selectComposition } from '@remotion/renderer';
import path from 'node:path';
import fs from 'node:fs';
import { createRequire } from 'node:module';

const require = createRequire(import.meta.url);
const { PNG } = require('pngjs');
const jsQR = require('jsqr');

const browserExecutable = 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe';
const outDir = path.resolve('out/stills-v2');
const serveUrl = await bundle({ entryPoint: path.resolve('src/index.tsx'), publicDir: path.resolve('public') });

const targets = [
  ['v-06-eco-breakout', 348],
  ['v-07-verbs', 414],
  ['v-08-autofill-drop', 525],
  ['v-09-autofill-done', 625],
  ['v-11-passkey-open', 765],
  ['v-13-security', 1005],
  ['w-06-eco-breakout', 348],
  ['w-09-autofill-done', 625],
  ['w-14-palette', 1092],
];

for (const [name, frame] of targets) {
  const isV = name.startsWith('v-');
  const id = isV ? 'PromoV2Vertical' : 'PromoV2Wide';
  const composition = await selectComposition({ serveUrl, id, browserExecutable, inputProps: { isVertical: isV } });
  const output = path.join(outDir, `${name}.png`);
  await renderStill({ composition, serveUrl, browserExecutable, output, frame, imageFormat: 'png' });
  console.log('ok', name);
}

const png = PNG.sync.read(fs.readFileSync(path.join(outDir, 'v-15-outro.png')));
const code = jsQR(new Uint8ClampedArray(png.data), png.width, png.height);
console.log('V2 QR decode =>', code ? code.data : 'FAILED');
