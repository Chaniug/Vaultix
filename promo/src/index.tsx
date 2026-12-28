import React from 'react';
import { Composition, registerRoot } from 'remotion';
import { PromoMain } from './Root';
import { PromoV2Main } from './v2/RootV2';
import TL from './v2/timeline.json';

const Root: React.FC = () => {
  return (
    <>
      <Composition
        id="PromoVertical"
        component={PromoMain}
        durationInFrames={1080}
        fps={30}
        width={1080}
        height={1920}
        defaultProps={{ isVertical: true }}
      />
      <Composition
        id="PromoWide"
        component={PromoMain}
        durationInFrames={1080}
        fps={30}
        width={1920}
        height={1080}
        defaultProps={{ isVertical: false }}
      />
      <Composition
        id="PromoV2Vertical"
        component={PromoV2Main}
        durationInFrames={TL.durationInFrames}
        fps={TL.fps}
        width={1080}
        height={1920}
        defaultProps={{ isVertical: true }}
      />
      <Composition
        id="PromoV2Wide"
        component={PromoV2Main}
        durationInFrames={TL.durationInFrames}
        fps={TL.fps}
        width={1920}
        height={1080}
        defaultProps={{ isVertical: false }}
      />
    </>
  );
};

registerRoot(Root);
