#!/usr/bin/env node
/**
 * V4「七色一库」渲染：PromoV4Vertical(1080x1920) + PromoV4Wide(1920x1080)。
 * 环境变量：
 *   CHROME  — 覆盖浏览器可执行路径（默认 Remotion 自管 headless shell）
 *   SCALE   — 渲染缩放（默认 1）
 *   ONLY    — vertical|wide 过滤
 *   FRAMES  — 帧范围，如 "600-660"（输出 preview-v4-*.mp4）
 *   STILLS  — 逗号分隔帧号，如 "75,225,375"，输出 out/v4-still-*.png
 */
import { bundle } from '@remotion/bundler';
import { renderMedia, renderStill, selectComposition } from '@remotion/renderer';
import path from 'node:path';
import fs from 'node:fs';

const browserExecutable = process.env.CHROME || undefined;
const scale = Number(process.env.SCALE ?? '1');
const only = process.env.ONLY;
const frames = process.env.FRAMES;
const stills = process.env.STILLS;
const outDir = path.resolve('out');
fs.mkdirSync(outDir, { recursive: true });

console.log('Browser:', browserExecutable ?? '(remotion-managed headless shell)', '| scale', scale);
const serveUrl = await bundle({ entryPoint: path.resolve('src/index.tsx'), publicDir: path.resolve('public') });
console.log('Bundle ready');

const targets = [
  { id: 'PromoV4Vertical', tag: 'vertical', isVertical: true, crf: 20 },
  { id: 'PromoV4Wide', tag: 'wide', isVertical: false, crf: 20 },
].filter((t) => !only || t.tag === only || t.id.toLowerCase().includes(only));

if (stills) {
  const list = stills.split(',').map(Number);
  for (const t of targets) {
    const comp = await selectComposition({ serveUrl, id: t.id, browserExecutable, inputProps: { isVertical: t.isVertical } });
    for (const f of list) {
      const output = path.join(outDir, `v4-${t.tag}-f${String(f).padStart(4, '0')}.png`);
      await renderStill({ composition: comp, serveUrl, browserExecutable, output,
        frame: f, imageFormat: 'png', scale });
      console.log('STILL', output);
    }
  }
  process.exit(0);
}

for (const t of targets) {
  const composition = await selectComposition({ serveUrl, id: t.id, browserExecutable, inputProps: { isVertical: t.isVertical } });
  const outputLocation = path.join(outDir, frames ? `preview-v4-${t.tag}.mp4` : `promo-v4-${t.tag}.mp4`);
  console.log(`\n=== Rendering ${t.id} -> ${outputLocation} ===`);
  const start = Date.now();
  let lastPct = -10;
  await renderMedia({
    composition, serveUrl, browserExecutable,
    inputProps: { isVertical: t.isVertical },
    codec: 'h264', crf: t.crf, pixelFormat: 'yuv420p',
    audioCodec: 'aac', audioBitrate: '256k',
    imageFormat: 'jpeg', jpegQuality: 98,
    concurrency: 8, scale,
    ...(frames ? { frameRange: frames.split('-').map(Number) } : {}),
    outputLocation,
    onProgress: ({ progress }) => {
      const pct = Math.floor(progress * 100);
      if (pct >= lastPct + 10) { lastPct = pct; console.log(`[${t.id}] ${pct}% (${Math.round((Date.now() - start) / 1000)}s)`); }
    },
  });
  console.log(`DONE ${t.id} in ${Math.round((Date.now() - start) / 1000)}s`);
}
