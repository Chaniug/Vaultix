import React from 'react';
import { Composition, registerRoot } from 'remotion';
import { PromoMain } from './Root';

type PromoProps = { isVertical: boolean };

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
    </>
  );
};

registerRoot(Root);
