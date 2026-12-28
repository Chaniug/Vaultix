import React, { useEffect, useState } from 'react';
import { AbsoluteFill, Audio, continueRender, delayRender, staticFile } from 'remotion';
import { TransitionSeries, linearTiming } from '@remotion/transitions';
import '@fontsource/noto-sans-sc/chinese-simplified-400.css';
import '@fontsource/noto-sans-sc/chinese-simplified-500.css';
import '@fontsource/noto-sans-sc/chinese-simplified-700.css';
import '@fontsource/noto-sans-sc/chinese-simplified-800.css';
import '@fontsource/noto-sans-sc/chinese-simplified-900.css';
import '@fontsource/inter/latin-400.css';
import '@fontsource/inter/latin-600.css';
import '@fontsource/inter/latin-700.css';
import '@fontsource/inter/latin-800.css';

import { depthFade, whipSlide } from './transitions';
import { Scene1Brand } from './scenes/Scene1Brand';
import { Scene2Ecosystem } from './scenes/Scene2Ecosystem';
import { Scene3Autofill } from './scenes/Scene3Autofill';
import { Scene4OtpWallet } from './scenes/Scene4OtpWallet';
import { Scene5SecurityStyle } from './scenes/Scene5SecurityStyle';
import { Scene6Outro } from './scenes/Scene6Outro';

/**
 * 时间轴数学（fps=30，120 BPM 鼓点位于 4 / 10 / 16 / 22 / 28 秒 = 120/300/480/660/840 帧）：
 * TransitionSeries 总帧数 = sum(D) - sum(T)。
 * 第 k 个转场中点（全局帧） = sum_{i<=k} D_i - sum_{j<k} T_j - T_k/2。
 * 取 T 全为 20 帧 => D = [130, 200, 200, 200, 200, 250]，sum(D)-sum(T) = 1080 帧 = 36.00s。
 */
const SEQ = [130, 200, 200, 200, 200, 250];
const TRANS = 20;

const FontGate: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [handle] = useState(() => delayRender('Loading brand fonts'));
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
  return <AbsoluteFill style={{ visibility: ready ? 'visible' : 'hidden' }}>{children}</AbsoluteFill>;
};

export const PromoMain: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const timing = linearTiming({ durationInFrames: TRANS });
  return (
    <FontGate>
      <Audio src={staticFile('audio/bgm-36s.wav')} volume={1} />
      <TransitionSeries>
        <TransitionSeries.Sequence durationInFrames={SEQ[0]}>
          <Scene1Brand isVertical={isVertical} />
        </TransitionSeries.Sequence>
        <TransitionSeries.Transition timing={timing} presentation={depthFade()} />
        <TransitionSeries.Sequence durationInFrames={SEQ[1]}>
          <Scene2Ecosystem isVertical={isVertical} />
        </TransitionSeries.Sequence>
        <TransitionSeries.Transition timing={timing} presentation={whipSlide('x')} />
        <TransitionSeries.Sequence durationInFrames={SEQ[2]}>
          <Scene3Autofill isVertical={isVertical} />
        </TransitionSeries.Sequence>
        <TransitionSeries.Transition timing={timing} presentation={depthFade()} />
        <TransitionSeries.Sequence durationInFrames={SEQ[3]}>
          <Scene4OtpWallet isVertical={isVertical} />
        </TransitionSeries.Sequence>
        <TransitionSeries.Transition timing={timing} presentation={whipSlide('x')} />
        <TransitionSeries.Sequence durationInFrames={SEQ[4]}>
          <Scene5SecurityStyle isVertical={isVertical} />
        </TransitionSeries.Sequence>
        <TransitionSeries.Transition timing={timing} presentation={depthFade()} />
        <TransitionSeries.Sequence durationInFrames={SEQ[5]}>
          <Scene6Outro isVertical={isVertical} />
        </TransitionSeries.Sequence>
      </TransitionSeries>
    </FontGate>
  );
};

export const RemotionRoot: React.FC = () => {
  return (
    <>
      {/* 由 src/index.ts 中的 Composition 注册 */}
    </>
  );
};
