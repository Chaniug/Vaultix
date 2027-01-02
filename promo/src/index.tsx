import React from 'react';
import { Composition, registerRoot } from 'remotion';
import { PromoMain } from './Root';
import { PromoV2Main } from './v2/RootV2';
import TL from './v2/timeline.json';
import { PromoV3Main } from './v3/RootV3';
import TL3 from './v3/timeline.json';
import { PromoV4Main } from './v4/RootV4';
import TL4 from './v4/timeline.json';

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
        id="PromoV3Vertical"
        component={PromoV3Main}
        durationInFrames={TL3.durationInFrames}
        fps={TL3.fps}
        width={1080}
        height={1920}
        defaultProps={{ isVertical: true }}
      />
      <Composition
        id="PromoV3Wide"
        component={PromoV3Main}
        durationInFrames={TL3.durationInFrames}
        fps={TL3.fps}
        width={1920}
        height={1080}
        defaultProps={{ isVertical: false }}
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
      <Composition
        id="PromoV4Vertical"
        component={PromoV4Main}
        durationInFrames={TL4.durationInFrames}
        fps={TL4.fps}
        width={1080}
        height={1920}
        defaultProps={{ isVertical: true }}
      />
      <Composition
        id="PromoV4Wide"
        component={PromoV4Main}
        durationInFrames={TL4.durationInFrames}
        fps={TL4.fps}
        width={1920}
        height={1080}
        defaultProps={{ isVertical: false }}
      />
    </>
  );
};

registerRoot(Root);
