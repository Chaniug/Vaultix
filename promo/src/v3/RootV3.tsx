import React, { useEffect, useState } from 'react';
import { AbsoluteFill, Audio, Sequence, continueRender, delayRender, staticFile } from 'remotion';
import '@fontsource/noto-sans-sc/chinese-simplified-400.css';
import '@fontsource/noto-sans-sc/chinese-simplified-500.css';
import '@fontsource/noto-sans-sc/chinese-simplified-700.css';
import '@fontsource/noto-sans-sc/chinese-simplified-800.css';
import '@fontsource/noto-sans-sc/chinese-simplified-900.css';
import '@fontsource/inter/latin-400.css';
import '@fontsource/inter/latin-600.css';
import '@fontsource/inter/latin-700.css';
import '@fontsource/inter/latin-800.css';

import TL from './timeline.json';
import { FoldAct, ListAct, DetailAct } from './scenes/Acts1to3';
import { TotpAct, WalletAct, AddAct, FormAct } from './scenes/Acts4to7';
import { AppearanceAct, HonorAct, SecurityAct, StoryAct } from './scenes/Acts8to11';
import { OutroAct } from './scenes/OutroAct3';

const FontGate: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [handle] = useState(() => delayRender('Loading V3 fonts'));
  const [ready, setReady] = useState(false);
  useEffect(() => {
    Promise.all([
      document.fonts.load("700 40px 'Noto Sans SC'"),
      document.fonts.load("900 40px 'Noto Sans SC'"),
      document.fonts.load("400 40px 'Noto Sans SC'"),
      document.fonts.load("800 40px 'Inter'"),
    ])
      .then(() => document.fonts.ready)
      .then(() => {
        setReady(true);
        continueRender(handle);
      })
      .catch(() => {
        setReady(true);
        continueRender(handle);
      });
  }, [handle]);
  return <AbsoluteFill style={{ background: '#05070F', visibility: ready ? 'visible' : 'hidden' }}>{children}</AbsoluteFill>;
};

const ACTS: React.ComponentType<{ isVertical: boolean }>[] = [
  FoldAct, ListAct, DetailAct, TotpAct, WalletAct, AddAct,
  FormAct, AppearanceAct, HonorAct, SecurityAct, StoryAct, OutroAct,
];

/**
 * V3「折纸的光」：12 段 Sequence 平铺（无 TransitionSeries 帧数学），声画共享 timeline.json。
 * 震撼转场 = 每段开头的 FoldEnter 冲击进入 + 段尾 FoldOutTail 折收 / ZoomThroughTail 穿越，
 * 与配乐 fold 唰声 / impact 一一对应（sfx.foldCue → impacts）。
 */
export const PromoV3Main: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  return (
    <FontGate>
      <Audio src={staticFile('audio/bgm-v3-48s.wav')} volume={1} />
      {TL.scenes.map((sc, i) => {
        const Act = ACTS[i];
        return (
          <Sequence key={sc.id} from={sc.start} durationInFrames={sc.dur}>
            <Act isVertical={isVertical} />
          </Sequence>
        );
      })}
    </FontGate>
  );
};
