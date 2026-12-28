import { bundle } from '@remotion/bundler';
import { renderStill, selectComposition } from '@remotion/renderer';
import path from 'node:path';
import fs from 'node:fs';

const outDir = path.resolve('out/stills');
fs.mkdirSync(outDir, { recursive: true });
const browserExecutable = 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe';

const serveUrl = await bundle({
  entryPoint: path.resolve('src/index.tsx'),
  publicDir: path.resolve('public'),
});

const samples = [
  { tag: 's1-brand', frame: 85 },
  { tag: 's2-vaults', frame: 205 },
  { tag: 's3-totp', frame: 355 },
  { tag: 's3-passkey', frame: 430 },
  { tag: 's4-wallet', frame: 570 },
  { tag: 's5-security', frame: 770 },
  { tag: 's6-outro', frame: 980 },
];

for (const compId of ['PromoVertical', 'PromoWide']) {
  const prefix = compId === 'PromoVertical' ? 'v' : 'w';
  const composition = await selectComposition({
    serveUrl,
    id: compId,
    browserExecutable,
    inputProps: compId === 'PromoVertical' ? { isVertical: true } : { isVertical: false },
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
    console.log('still ok:', output);
  }
}
