import React, { useId } from 'react';

export const C = {
  bg0: '#070913',
  bg1: '#0d1122',
  bg2: '#151233',
  white: '#ffffff',
  text: '#f2effc',
  muted: '#b6b0d4',
  dim: '#7e78a3',
  primary: '#8b5cf6',
  primaryLight: '#c4b5fd',
  primaryDeep: '#5b3ed6',
  blue: '#4f7cff',
  cyan: '#3ddad7',
  green: '#34d399',
  amber: '#fbbf24',
  card: 'rgba(255,255,255,0.065)',
  cardStrong: 'rgba(255,255,255,0.1)',
  border: 'rgba(255,255,255,0.14)',
};

export const FONT_SANS = "'Noto Sans SC', 'Microsoft YaHei', sans-serif";
export const FONT_EN = "'Inter', 'Noto Sans SC', sans-serif";

export const FoldedV: React.FC<{
  size: number;
  light?: string;
  shade?: string;
  leftAngle?: number;
  rightAngle?: number;
  glow?: number;
}> = ({
  size,
  light = '#FFFFFF',
  shade = '#C2A9DA',
  leftAngle = 0,
  rightAngle = 0,
  glow = 18,
}) => {
  const rawId = useId().replace(/[^a-zA-Z0-9]/g, '');
  const maskId = `vxmask${rawId}`;
  const filterId = `vxglow${rawId}`;
  return (
    <svg
      width={size}
      height={size}
      viewBox="35 38 38 38"
      style={{
        display: 'block',
        overflow: 'visible',
        filter: glow > 0 ? `url(#${filterId})` : undefined,
      }}
    >
      <defs>
        <filter id={filterId} x="-50%" y="-50%" width="200%" height="200%">
          <feDropShadow dx="0" dy={glow * 0.3} stdDeviation={glow * 0.45} floodColor="#8b5cf6" floodOpacity={0.55} />
        </filter>
        <mask id={maskId} maskUnits="userSpaceOnUse" x="35" y="38" width="38" height="38">
          <rect x="35" y="38" width="38" height="38" fill="#fff" />
          <polygon points="50.8,55 57.2,55 54,66" fill="#000" />
        </mask>
      </defs>
      <g mask={`url(#${maskId})`}>
        <g transform={`rotate(${leftAngle}, 54, 57)`}>
          <polygon points="37,40 47.5,40 55,61 55,74 51.5,74" fill={light} />
        </g>
        <g transform={`rotate(${rightAngle}, 54, 57)`}>
          <polygon points="56.5,74 53,74 53,61 60.5,40 71,40" fill={shade} />
        </g>
      </g>
    </svg>
  );
};
