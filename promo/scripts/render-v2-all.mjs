import { bundle } from '@remotion/bundler';
import { renderMedia, selectComposition } from '@remotion/renderer';
import path from 'node:path';
import fs from 'node:fs';

const browserExecutable = 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe';
const outDir = path.resolve('out');
fs.mkdirSync(outDir, { recursive: true });

console.log('Bundling V2 once...');
const serveUrl = await bundle({
  entryPoint: path.resolve('src/index.tsx'),
  publicDir: path.resolve('public'),
});
console.log('Bundle ready:', serveUrl);

const targets = [
  { id: 'PromoV2Vertical', file: 'promo-v2-vertical.mp4', isVertical: true, crf: 20 },
  { id: 'PromoV2Wide', file: 'promo-v2-wide.mp4', isVertical: false, crf: 21 },
];

for (const t of targets) {
  const composition = await selectComposition({
    serveUrl,
    id: t.id,
    browserExecutable,
    inputProps: { isVertical: t.isVertical },
  });
  const outputLocation = path.join(outDir, t.file);
  console.log(`\n=== Rendering ${t.id} -> ${outputLocation} ===`);
  const start = Date.now();
  let lastPct = -10;
  await renderMedia({
    composition,
    serveUrl,
    browserExecutable,
    inputProps: { isVertical: t.isVertical },
    codec: 'h264',
    crf: t.crf,
    pixelFormat: 'yuv420p',
    audioCodec: 'aac',
    audioBitrate: '256k',
    imageFormat: 'jpeg',
    jpegQuality: 98,
    concurrency: 8,
    outputLocation,
    onProgress: ({ progress }) => {
      const pct = Math.floor(progress * 100);
      if (pct >= lastPct + 10) {
        lastPct = pct;
        console.log(`[${t.id}] ${pct}% (${Math.round((Date.now() - start) / 1000)}s elapsed)`);
      }
    },
  });
  console.log(`DONE ${t.id} in ${Math.round((Date.now() - start) / 1000)}s`);
}
