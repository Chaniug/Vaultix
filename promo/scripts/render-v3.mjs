#!/usr/bin/env node
/**
 * V3 渲染：PromoV3Vertical(1080x1920) + PromoV3Wide(1920x1080)。
 * 环境变量：
 *   CHROME       — 浏览器可执行文件路径（默认自动探测 chromium/chrome）
 *   SCALE        — 渲染缩放（默认 1）
 *   ONLY         — 只渲染 vertical|wide
 *   FRAMES       — 帧范围，如 "0-150"（小样验证）
 */
import { bundle } from '@remotion/bundler';
import { renderMedia, selectComposition } from '@remotion/renderer';
import path from 'node:path';
import fs from 'node:fs';

// 默认不指定浏览器：Remotion 自管 chrome-headless-shell（首次自动下载，规避新版 Chrome 移除 old headless 的问题）。
// 设 CHROME 环境变量可覆盖。
const browserExecutable = process.env.CHROME || undefined;
const scale = Number(process.env.SCALE ?? '1');
const only = process.env.ONLY;
const frames = process.env.FRAMES;
const outDir = path.resolve('out');
fs.mkdirSync(outDir, { recursive: true });

console.log('Browser:', browserExecutable ?? '(remotion-managed headless shell)', '| scale', scale, frames ? `| frames ${frames}` : '');

console.log('Bundling V3...');
const serveUrl = await bundle({ entryPoint: path.resolve('src/index.tsx'), publicDir: path.resolve('public') });
console.log('Bundle ready:', serveUrl);

const targets = [
  { id: 'PromoV3Vertical', file: frames ? `preview-v3-vertical.mp4` : 'promo-v3-vertical.mp4', isVertical: true, crf: 20 },
  { id: 'PromoV3Wide', file: frames ? `preview-v3-wide.mp4` : 'promo-v3-wide.mp4', isVertical: false, crf: 21 },
].filter((t) => !only || t.id.toLowerCase().includes(only));

for (const t of targets) {
  const composition = await selectComposition({ serveUrl, id: t.id, browserExecutable, inputProps: { isVertical: t.isVertical } });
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
    scale,
    ...(frames ? { frameRange: frames.split('-').map(Number) } : {}),
    outputLocation,
    onProgress: ({ progress }) => {
      const pct = Math.floor(progress * 100);
      if (pct >= lastPct + 10) { lastPct = pct; console.log(`[${t.id}] ${pct}% (${Math.round((Date.now() - start) / 1000)}s)`); }
    },
  });
  console.log(`DONE ${t.id} in ${Math.round((Date.now() - start) / 1000)}s`);
}
