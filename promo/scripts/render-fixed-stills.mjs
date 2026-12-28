import { bundle } from '@remotion/bundler';
import { renderStill, selectComposition } from '@remotion/renderer';
import path from 'node:path';

const browserExecutable = 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe';
const serveUrl = await bundle({ entryPoint: path.resolve('src/index.tsx'), publicDir: path.resolve('public') });

for (const [id, isVertical, prefix] of [['PromoVertical', true, 'v'], ['PromoWide', false, 'w']]) {
  const composition = await selectComposition({ serveUrl, id, browserExecutable, inputProps: { isVertical } });
  for (const [tag, frame] of [['s5-security', 770], ['s6-outro', 980]]) {
    const output = path.resolve('out/stills', `${prefix}-${tag}.png`);
    await renderStill({ composition, serveUrl, browserExecutable, output, frame, imageFormat: 'png' });
    console.log('re-rendered:', output);
  }
}
