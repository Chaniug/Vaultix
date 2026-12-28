import React from 'react';
import { AbsoluteFill, Img, interpolate, spring, staticFile, useCurrentFrame, useVideoConfig } from 'remotion';
import { C, FONT_EN, FONT_SANS, FoldedV } from './theme';

export const Icon: React.FC<{ name: string; size?: number; color?: string; strokeWidth?: number }> = ({
  name,
  size = 24,
  color = '#fff',
  strokeWidth = 2,
}) => {
  const common = {
    fill: 'none',
    stroke: color,
    strokeWidth,
    strokeLinecap: 'round' as const,
    strokeLinejoin: 'round' as const,
  };
  const paths: Record<string, React.ReactNode> = {
    cloud: <path d="M17.5 19H7a5 5 0 1 1 1.2-9.87A6 6 0 0 1 20 11.5 3.75 3.75 0 0 1 17.5 19Z" {...common} />,
    folder: <path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2Z" {...common} />,
    key: <><circle cx="8" cy="15" r="4" {...common} /><path d="m11 12 9-9m-3 3 3 3m-6 0 3 3" {...common} /></>,
    shield: <path d="M12 3 4 6v6c0 5 3.5 8 8 9 4.5-1 8-4 8-9V6Z" {...common} />,
    lock: <><rect x="5" y="11" width="14" height="10" rx="2.5" {...common} /><path d="M8 11V7a4 4 0 0 1 8 0v4" {...common} /></>,
    check: <path d="M5 12.5l4.5 4.5L19 7" {...common} />,
    fingerprint: <><path d="M7 19c3.5-3 4.5-6.5 4.5-9a3.5 3.5 0 0 1 7 0c0 3-1 7-2.5 10" {...common} /><path d="M4.5 16C6 13.5 6 11.5 6 10a6 6 0 0 1 12 0" {...common} /><path d="M11.5 15c-.5 2-1.5 4-2.5 5.5" {...common} /></>,
    palette: <><path d="M12 3a9 9 0 1 0 0 18c1.5 0 2-1 2-2s-.5-2 1-2h3a3 3 0 0 0 3-3c0-6-4-11-9-11Z" {...common} /><circle cx="7.5" cy="10.5" r="1" fill={color} /><circle cx="10" cy="7" r="1" fill={color} /><circle cx="14.5" cy="7.5" r="1" fill={color} /></>,
    timer: <><circle cx="12" cy="13" r="8" {...common} /><path d="M12 9v4l2.5 2M9 2h6" {...common} /></>,
    card: <><rect x="3" y="5" width="18" height="14" rx="3" {...common} /><path d="M3 10h18" {...common} /></>,
    bolt: <path d="M13 2 4 14h7l-1 8 10-12h-7Z" {...common} />,
    eye: <><path d="M2 12s3.5-6 10-6 10 6 10 6-3.5 6-10 6S2 12 2 12Z" {...common} /><circle cx="12" cy="12" r="3" {...common} /></>,
    spark: <path d="M12 3l2.2 6.8L21 12l-6.8 2.2L12 21l-2.2-6.8L3 12l6.8-2.2Z" {...common} />,
    globe: <><circle cx="12" cy="12" r="9" {...common} /><path d="M3 12h18M12 3c2.5 2.5 3.5 5.5 3.5 9s-1 6.5-3.5 9c-2.5-2.5-3.5-5.5-3.5-9s1-6.5 3.5-9Z" {...common} /></>,
    star: <path d="m12 3 2.8 5.7 6.2.9-4.5 4.4 1.1 6.2L12 17.3 6.4 20.2l1.1-6.2L3 9.6l6.2-.9Z" {...common} />,
    arrow: <path d="M5 12h14m-6-6 6 6-6 6" {...common} />,
  };
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" style={{ display: 'block', flexShrink: 0 }}>
      {paths[name] ?? paths.shield}
    </svg>
  );
};

export const Backdrop: React.FC<{
  accent?: string;
  sceneIndex: number;
  totalScenes: number;
  isVertical: boolean;
  label: string;
  children: React.ReactNode;
}> = ({ accent = C.primary, sceneIndex, totalScenes, isVertical, label, children }) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();
  const t = frame / fps;
  const driftX = Math.sin(t * 0.55) * 60;
  const driftY = Math.cos(t * 0.42) * 50;
  return (
    <AbsoluteFill
      style={{
        background: `radial-gradient(120% 90% at 50% 0%, ${C.bg2} 0%, ${C.bg1} 48%, ${C.bg0} 100%)`,
        fontFamily: FONT_SANS,
        color: C.text,
        overflow: 'hidden',
      }}
    >
      {/* 柔光球（纯径向渐变无滤镜开销） */}
      <div
        style={{
          position: 'absolute',
          width: isVertical ? 900 : 1100,
          height: isVertical ? 900 : 1100,
          borderRadius: '50%',
          left: isVertical ? -220 + driftX : -180 + driftX,
          top: isVertical ? 120 + driftY : -320 + driftY,
          background: `radial-gradient(circle, ${accent}44 0%, ${accent}16 42%, transparent 70%)`,
        }}
      />
      <div
        style={{
          position: 'absolute',
          width: isVertical ? 820 : 1000,
          height: isVertical ? 820 : 1000,
          borderRadius: '50%',
          right: -200 - driftX,
          bottom: isVertical ? -180 - driftY : -380 - driftY,
          background: `radial-gradient(circle, ${C.blue}38 0%, ${C.primary}18 40%, transparent 70%)`,
        }}
      />
      {/* 细点阵纹理 */}
      <div
        style={{
          position: 'absolute',
          inset: 0,
          backgroundImage: 'radial-gradient(rgba(255,255,255,0.055) 1.2px, transparent 1.2px)',
          backgroundSize: '34px 34px',
          opacity: 0.65,
        }}
      />
      {/* 顶部品牌与分镜进度 */}
      <div
        style={{
          position: 'absolute',
          top: isVertical ? 74 : 42,
          left: isVertical ? 64 : 80,
          right: isVertical ? 64 : 80,
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'space-between',
          opacity: interpolate(frame, [0, 14], [0, 1], { extrapolateRight: 'clamp', extrapolateLeft: 'clamp' }),
        }}
      >
        <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
          <FoldedV size={34} glow={8} />
          <span style={{ fontFamily: FONT_EN, fontWeight: 800, fontSize: isVertical ? 25 : 22, letterSpacing: -0.5 }}>Vaultix</span>
        </div>
        <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
          {Array.from({ length: totalScenes }).map((_, i) => {
            const active = i === sceneIndex;
            const done = i < sceneIndex;
            return (
              <div
                key={i}
                style={{
                  height: 5,
                  width: active ? 42 : 18,
                  borderRadius: 99,
                  background: active ? C.primaryLight : done ? C.primary : 'rgba(255,255,255,0.2)',
                }}
              />
            );
          })}
        </div>
      </div>
      {/* 底部场景小标签 */}
      <div
        style={{
          position: 'absolute',
          bottom: isVertical ? 64 : 30,
          left: isVertical ? 64 : 80,
          fontFamily: FONT_EN,
          fontSize: isVertical ? 18 : 14,
          letterSpacing: 2.4,
          color: C.dim,
          fontWeight: 600,
        }}
      >
        {label}
      </div>
      {children}
    </AbsoluteFill>
  );
};

/** 高保真手机样机（边缘金属渐变 + 立体倒角阴影 + 灵动岛遮罩 + 可选屏内浮层） */
export const Phone: React.FC<{
  src?: string;
  width: number;
  style?: React.CSSProperties;
  glowColor?: string;
  children?: React.ReactNode;
}> = ({ src, width, style, glowColor = '#8b5cf6', children }) => {
  const pad = width * 0.025;
  const outerRadius = width * 0.16;
  const innerWidth = width - pad * 2;
  const innerHeight = (innerWidth * 2760) / 1256;
  const outerHeight = innerHeight + pad * 2;
  return (
    <div style={{ position: 'relative', width, height: outerHeight, ...style }}>
      {/* 底部环境光晕 */}
      <div
        style={{
          position: 'absolute',
          inset: -width * 0.12,
          borderRadius: '50%',
          background: `radial-gradient(closest-side, ${glowColor}33, transparent 78%)`,
          pointerEvents: 'none',
        }}
      />
      <div
        style={{
          position: 'relative',
          width,
          height: outerHeight,
          borderRadius: outerRadius,
          padding: pad,
          background: 'linear-gradient(150deg, #5c6482 0%, #22273a 22%, #0d101a 62%, #2d334b 100%)',
          boxShadow: `0 ${width * 0.16}px ${width * 0.24}px rgba(3,4,10,0.72), 0 0 0 1px rgba(255,255,255,0.12), inset 0 0 0 1.5px rgba(255,255,255,0.14)`,
        }}
      >
        <div
          style={{
            position: 'relative',
            width: innerWidth,
            height: innerHeight,
            borderRadius: outerRadius - pad,
            overflow: 'hidden',
            background: '#000',
          }}
        >
          {src ? (
            <Img
              src={staticFile(src)}
              style={{ width: innerWidth, height: innerHeight, objectFit: 'cover', display: 'block' }}
            />
          ) : null}
          {children}
          {/* 灵动岛胶囊（居中遮住原生挖孔，时间电量保留真实感） */}
          <div
            style={{
              position: 'absolute',
              top: innerWidth * 0.025,
              left: '50%',
              transform: 'translateX(-50%)',
              width: innerWidth * 0.24,
              height: innerWidth * 0.062,
              borderRadius: 99,
              background: '#000',
            }}
          />
        </div>
      </div>
    </div>
  );
};

export const GlassPill: React.FC<{
  icon: string;
  title: string;
  sub?: string;
  delay?: number;
  accent?: string;
  width?: number;
  active?: boolean;
}> = ({ icon, title, sub, delay = 0, accent = C.primaryLight, width, active }) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();
  const s = spring({
    frame: frame - delay,
    fps,
    config: { damping: 14, stiffness: 140, mass: 0.8 },
  });
  return (
    <div
      style={{
        display: 'flex',
        alignItems: 'center',
        gap: 18,
        padding: sub ? '20px 26px' : '16px 24px',
        borderRadius: 24,
        width,
        background: active ? 'rgba(139,92,246,0.26)' : C.card,
        border: `1.5px solid ${active ? 'rgba(196,181,253,0.55)' : C.border}`,
        boxShadow: '0 16px 40px rgba(5,6,15,0.4)',
        opacity: interpolate(s, [0, 1], [0, 1]),
        transform: `translateY(${(1 - s) * 36}px) scale(${0.92 + 0.08 * s})`,
      }}
    >
      <div
        style={{
          width: 50,
          height: 50,
          borderRadius: 15,
          background: 'rgba(139,92,246,0.22)',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
          flexShrink: 0,
        }}
      >
        <Icon name={icon} size={28} color={accent} />
      </div>
      <div style={{ display: 'flex', flexDirection: 'column', gap: 4 }}>
        <div style={{ fontSize: 26, fontWeight: 700, color: C.text, letterSpacing: -0.3 }}>{title}</div>
        {sub ? <div style={{ fontSize: 19, color: C.muted, fontWeight: 500 }}>{sub}</div> : null}
      </div>
    </div>
  );
};

/** 逐行弹簧上滑的标题 */
export const RevealLines: React.FC<{
  lines: React.ReactNode[];
  fontSize: number;
  delay?: number;
  lineHeight?: number;
  style?: React.CSSProperties;
}> = ({ lines, fontSize, delay = 0, lineHeight = 1.18, style }) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();
  return (
    <div style={{ fontFamily: FONT_SANS, fontWeight: 900, fontSize, lineHeight, letterSpacing: -1.5, ...style }}>
      {lines.map((line, i) => {
        const s = spring({
          frame: frame - (delay + i * 6),
          fps,
          config: { damping: 16, stiffness: 135, mass: 0.8 },
        });
        return (
          <div key={i} style={{ overflow: 'hidden', paddingBottom: 6 }}>
            <div
              style={{
                transform: `translateY(${(1 - s) * 105}%)`,
                opacity: interpolate(s, [0, 0.4], [0, 1], { extrapolateRight: 'clamp' }),
              }}
            >
              {line}
            </div>
          </div>
        );
      })}
    </div>
  );
};

export const BadgePill: React.FC<{ children: React.ReactNode; accent?: string; style?: React.CSSProperties }> = ({
  children,
  accent = C.primaryLight,
  style,
}) => (
  <div
    style={{
      display: 'inline-flex',
      alignItems: 'center',
      gap: 10,
      padding: '9px 20px',
      borderRadius: 99,
      background: 'rgba(139,92,246,0.16)',
      border: '1px solid rgba(196,181,253,0.3)',
      color: accent,
      fontSize: 20,
      fontWeight: 700,
      letterSpacing: 0.5,
      fontFamily: FONT_EN,
      ...style,
    }}
  >
    {children}
  </div>
);
