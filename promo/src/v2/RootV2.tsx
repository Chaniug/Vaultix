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
import { SceneSnap } from './ui';
import { BrandAct, EcosystemAct, HookAct } from './scenes/Acts1to3';
import { AutofillAct, PasskeyAct, VerbsAct } from './scenes/Acts4to6';
import { OtpWalletAct, OutroAct, PaletteAct, SecurityAct } from './scenes/Acts7to10';

const FontGate: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [handle] = useState(() => delayRender('Loading V2 fonts'));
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
  return <AbsoluteFill style={{ background: '#FFFFFF', visibility: ready ? 'visible' : 'hidden' }}>{children}</AbsoluteFill>;
};

/**
 * V2「棱镜白昼」：10 个段落全部按 60 帧小节线排布，零 crossfade 硬切 + 镜头物理定格冲击。
 * 画面与配乐 Foley 共享同一份 timeline.json，每帧精确 1600 采样，声画误差为 0 帧。
 */
export const PromoV2Main: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const [sHook, sBrand, sEco, sVerb, sAuto, sPass, sOtp, sSec, sPal, sOut] = TL.scenes;
  return (
    <FontGate>
      <Audio src={staticFile('audio/bgm-v2-40s.wav')} volume={1} />
      <Sequence from={sHook.start} durationInFrames={sHook.dur}>
        <SceneSnap><HookAct isVertical={isVertical} /></SceneSnap>
      </Sequence>
      <Sequence from={sBrand.start} durationInFrames={sBrand.dur}>
        <SceneSnap><BrandAct isVertical={isVertical} /></SceneSnap>
      </Sequence>
      <Sequence from={sEco.start} durationInFrames={sEco.dur}>
        <SceneSnap><EcosystemAct isVertical={isVertical} /></SceneSnap>
      </Sequence>
      <Sequence from={sVerb.start} durationInFrames={sVerb.dur}>
        <SceneSnap><VerbsAct isVertical={isVertical} /></SceneSnap>
      </Sequence>
      <Sequence from={sAuto.start} durationInFrames={sAuto.dur}>
        <SceneSnap><AutofillAct isVertical={isVertical} /></SceneSnap>
      </Sequence>
      <Sequence from={sPass.start} durationInFrames={sPass.dur}>
        <SceneSnap><PasskeyAct isVertical={isVertical} /></SceneSnap>
      </Sequence>
      <Sequence from={sOtp.start} durationInFrames={sOtp.dur}>
        <SceneSnap><OtpWalletAct isVertical={isVertical} /></SceneSnap>
      </Sequence>
      <Sequence from={sSec.start} durationInFrames={sSec.dur}>
        <SceneSnap><SecurityAct isVertical={isVertical} /></SceneSnap>
      </Sequence>
      <Sequence from={sPal.start} durationInFrames={sPal.dur}>
        <SceneSnap><PaletteAct isVertical={isVertical} /></SceneSnap>
      </Sequence>
      <Sequence from={sOut.start} durationInFrames={sOut.dur}>
        <SceneSnap><OutroAct isVertical={isVertical} /></SceneSnap>
      </Sequence>
    </FontGate>
  );
};
