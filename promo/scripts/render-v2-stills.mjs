import { bundle } from '@remotion/bundler';
import { renderStill, selectComposition } from '@remotion/renderer';
import path from 'node:path';
import fs from 'node:fs';

const browserExecutable = 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe';
const outDir = path.resolve('out/stills-v2');
fs.mkdirSync(outDir, { recursive: true });

const serveUrl = await bundle({
  entryPoint: path.resolve('src/index.tsx'),
  publicDir: path.resolve('public'),
});

const samples = [
  { tag: '01-hook-duo', frame: 48 },
  { tag: '02-hook-all', frame: 82 },
  { tag: '03-hook-line', frame: 113 },
  { tag: '04-brand', frame: 210 },
  { tag: '05-eco-fly', frame: 262 },
  { tag: '06-eco-breakout', frame: 348 },
  { tag: '07-verbs', frame: 414 },
  { tag: '08-autofill-drop', frame: 525 },
  { tag: '09-autofill-done', frame: 625 },
  { tag: '10-passkey-scan', frame: 700 },
  { tag: '11-passkey-open', frame: 765 },
  { tag: '12-wallet-card', frame: 860 },
  { tag: '13-security', frame: 1005 },
  { tag: '14-palette', frame: 1092 },
  { tag: '15-outro', frame: 1182 },
];

for (const [compId, isVertical, prefix] of [
  ['PromoV2Vertical', true, 'v'],
  ['PromoV2Wide', false, 'w'],
]) {
  const composition = await selectComposition({
    serveUrl,
    id: compId,
    browserExecutable,
    inputProps: { isVertical },
  });
  for (const s of samples) {
    const output = path.join(outDir, `${prefix}-${s.tag}.png`);
    await renderStill({
      composition,
      serveUrl,
      browserExecutable,
      output,
      frame: s.frame,
      imageFormat: 'png',
    });
  }
  console.log(compId, 'stills done:', samples.length);
}
