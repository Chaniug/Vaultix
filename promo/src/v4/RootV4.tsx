import React from 'react';
import '@fontsource/noto-sans-sc/chinese-simplified-400.css';
import '@fontsource/noto-sans-sc/chinese-simplified-500.css';
import '@fontsource/noto-sans-sc/chinese-simplified-700.css';
import '@fontsource/noto-sans-sc/chinese-simplified-800.css';
import '@fontsource/noto-sans-sc/chinese-simplified-900.css';
import '@fontsource/inter/latin-400.css';
import '@fontsource/inter/latin-600.css';
import '@fontsource/inter/latin-700.css';
import '@fontsource/inter/latin-800.css';
import { AbsoluteFill, Audio, Sequence, staticFile, useCurrentFrame } from 'remotion';
import TL from './timeline.json';
import { ActScene } from './Acts';
import { ActWipe, FilmProgress } from './ui';

const ACTS = TL.acts as Array<{ id: string; start: number; dur: number }>;

export const PromoV4Main: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const frame = useCurrentFrame();
  return (
    <AbsoluteFill style={{ background: '#0A0B0F' }}>
      <Audio src={staticFile('audio/bgm-v4-52s.wav')} />
      {ACTS.map((a) => (
        <Sequence key={a.id} from={a.start} durationInFrames={a.dur}>
          <ActScene id={a.id} isVertical={isVertical} />
        </Sequence>
      ))}
      <ActWipe globalFrame={frame} />
      <FilmProgress />
    </AbsoluteFill>
  );
};
