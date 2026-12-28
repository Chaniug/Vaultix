import React from 'react';
import { AbsoluteFill } from 'remotion';
import type { TransitionPresentation, TransitionPresentationComponentProps } from '@remotion/transitions';

/**
 * 纯 CSS/DOM 景深模糊叠化（不走 canvas/WebGL 采样，保证无头浏览器下快速稳定）。
 * 进场：由 0.93 倍 + 模糊轻微上浮推近到清晰；
 * 出场：轻微放大至 1.05 倍 + 渐隐模糊退后。
 */
const DepthView: React.FC<TransitionPresentationComponentProps<Record<string, never>>> = ({
  children,
  presentationDirection,
  presentationProgress: p,
}) => {
  const isIn = presentationDirection === 'entering';
  const inv = 1 - p;
  const style: React.CSSProperties = isIn
    ? {
        opacity: Math.min(1, p * 1.35),
        transform: `scale(${0.92 + 0.08 * p}) translateY(${inv * 34}px)`,
        filter: `blur(${inv * 12}px)`,
      }
    : {
        opacity: Math.pow(inv, 1.5),
        transform: `scale(${1 + p * 0.05}) translateY(${-p * 26}px)`,
        filter: `blur(${p * 12}px)`,
      };
  return (
    <AbsoluteFill showInTimeline={false} style={style}>
      {children}
    </AbsoluteFill>
  );
};

export const depthFade = (): TransitionPresentation<Record<string, never>> => ({
  component: DepthView,
  props: {},
});

/**
 * 方向甩镜（横向或纵向）：带方向性模糊位移与速度残影感。
 */
const WhipView: React.FC<TransitionPresentationComponentProps<{ axis: 'x' | 'y' }>> = ({
  children,
  presentationDirection,
  presentationProgress: p,
  passedProps,
}) => {
  const isIn = presentationDirection === 'entering';
  const inv = 1 - p;
  const prop = passedProps.axis === 'x' ? 'X' : 'Y';
  const style: React.CSSProperties = isIn
    ? {
        opacity: Math.min(1, p * 1.6),
        transform: `translate${prop}(${inv * 26}%) scale(${0.97 + 0.03 * p})`,
        filter: `blur(${inv * 10}px)`,
      }
    : {
        opacity: Math.pow(inv, 1.3),
        transform: `translate${prop}(${-p * 22}%) scale(${1 - p * 0.04})`,
        filter: `blur(${p * 8}px)`,
      };
  return (
    <AbsoluteFill showInTimeline={false} style={style}>
      {children}
    </AbsoluteFill>
  );
};

export const whipSlide = (axis: 'x' | 'y'): TransitionPresentation<{ axis: 'x' | 'y' }> => ({
  component: WhipView,
  props: { axis },
});
