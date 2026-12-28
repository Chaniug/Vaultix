import React from 'react';
import { AbsoluteFill, Easing, Img, interpolate, spring, staticFile, useCurrentFrame, useVideoConfig } from 'remotion';
import { FoldedV } from '../theme';

export const P = {
  bg: '#F7F8FC',
  bgWarm: '#FAF9F6',
  white: '#FFFFFF',
  ink: '#0B1220',
  ink2: '#3B4458',
  muted: '#7B8499',
  line: 'rgba(15,23,42,0.08)',
  cobalt: '#2563EB',
  cyan: '#06B6D4',
  iris: '#4F46E5',
  rose: '#EC4899',
  coral: '#FF5A1F',
  green: '#10B981',
  amber: '#F59E0B',
  prism: 'linear-gradient(100deg, #2563EB 0%, #06B6D4 42%, #6366F1 72%, #EC4899 100%)',
  prismWarm: 'linear-gradient(100deg, #2563EB 0%, #06B6D4 45%, #FF5A1F 100%)',
  blueGrad: 'linear-gradient(100deg, #2563EB 0%, #06B6D4 100%)',
};

export const SANS = "'Noto Sans SC', sans-serif";
export const EN = "'Inter', 'Noto Sans SC', sans-serif";

export const clamp = (v: number, min = 0, max = 1) => Math.max(min, Math.min(max, v));

/** 幂次 easeOut（镜头/遮罩利落减速） */
export const easeOut = (t: number, power = 4) => 1 - Math.pow(1 - clamp(t), power);
export const easeIn = (t: number, power = 3) => Math.pow(clamp(t), power);

export const mulberry32 = (seed: number) => {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
};

/** 遮罩上推（无软淡入，利落发布会感） */
export const MaskUp: React.FC<{
  frame: number;
  delay?: number;
  dur?: number;
  children: React.ReactNode;
  style?: React.CSSProperties;
}> = ({ frame, delay = 0, dur = 18, children, style }) => {
  const p = easeOut((frame - delay) / dur, 4);
  return (
    <div style={{ overflow: 'hidden', ...style }}>
      <div style={{ transform: `translateY(${(1 - p) * 112}%)` }}>{children}</div>
    </div>
  );
};

/** 乱码解锁（逐字 lock，种子确定） */
export const ScrambleText: React.FC<{
  text: string;
  frame: number;
  startFrame?: number;
  durFrames?: number;
  style?: React.CSSProperties;
  dimColor?: string;
}> = ({ text, frame, startFrame = 0, durFrames = 28, style, dimColor = P.cobalt }) => {
  const chars = 'ABCDEFGHJKLMNPQRSTUVWXYZ0123456789#%&*+';
  const rng = mulberry32(frame * 991 + 17);
  const progress = clamp((frame - startFrame) / durFrames);
  return (
    <span style={{ ...style, display: 'inline-flex', whiteSpace: 'pre' }}>
      {text.split('').map((c, i) => {
        if (c === ' ') return <span key={i}>&nbsp;</span>;
        const lockAt = (i / Math.max(1, text.length)) * 0.85;
        const locked = progress >= lockAt + 0.15 || frame >= startFrame + durFrames;
        const shown = locked ? c : chars[Math.floor(rng() * chars.length)];
        return <span key={i} style={{ color: locked ? undefined : dimColor }}>{shown}</span>;
      })}
    </span>
  );
};

/** 矢量折线 Icon */
export const Icon: React.FC<{ name: string; size?: number; color?: string; strokeWidth?: number }> = ({
  name,
  size = 24,
  color = P.ink,
  strokeWidth = 2.2,
}) => {
  const common = {
    fill: 'none',
    stroke: color,
    strokeWidth,
    strokeLinecap: 'round' as const,
    strokeLinejoin: 'round' as const,
  };
  const paths: Record<string, React.ReactNode> = {
    check: <path d="M5 12.5l4.5 4.5L19 7" {...common} />,
    lock: <><rect x="5" y="11" width="14" height="10" rx="2.5" {...common} /><path d="M8 11V7a4 4 0 0 1 8 0v4" {...common} /></>,
    shield: <><path d="M12 3 4 6v6c0 5 3.5 8 8 9 4.5-1 8-4 8-9V6Z" {...common} /><path d="m9 12 2 2 4-4" {...common} /></>,
    key: <><circle cx="8" cy="15" r="4" {...common} /><path d="m11 12 9-9m-3 3 3 3m-6 0 3 3" {...common} /></>,
    cloud: <path d="M17.5 19H7a5 5 0 1 1 1.2-9.87A6 6 0 0 1 20 11.5 3.75 3.75 0 0 1 17.5 19Z" {...common} />,
    folder: <path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2Z" {...common} />,
    bolt: <path d="M13 2 4 14h7l-1 8 10-12h-7Z" {...common} fill={color} stroke="none" />,
    timer: <><circle cx="12" cy="13" r="8" {...common} /><path d="M12 9v4l2.5 2M9 2h6" {...common} /></>,
    card: <><rect x="3" y="5" width="18" height="14" rx="3" {...common} /><path d="M3 10h18" {...common} /></>,
    globe: <><circle cx="12" cy="12" r="9" {...common} /><path d="M3 12h18M12 3c2.5 2.5 3.5 5.5 3.5 9s-1 6.5-3.5 9c-2.5-2.5-3.5-5.5-3.5-9s1-6.5 3.5-9Z" {...common} /></>,
    arrow: <path d="M5 12h14m-6-6 6 6-6 6" {...common} />,
    copy: <><rect x="9" y="9" width="11" height="11" rx="2" {...common} /><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1" {...common} /></>,
    spark: <path d="M12 3l2.2 6.8L21 12l-6.8 2.2L12 21l-2.2-6.8L3 12l6.8-2.2Z" {...common} />,
  };
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" style={{ display: 'block', flexShrink: 0 }}>
      {paths[name] ?? paths.check}
    </svg>
  );
};

/** 浅色舞台：不透明瓷白底 + 低饱和棱镜折射光斑 + 极淡建筑网格 */
export const DaylightStage: React.FC<{
  children: React.ReactNode;
  bg?: string;
  tintA?: string;
  tintB?: string;
  ghostWord?: string;
  ghostColor?: string;
}> = ({ children, bg = P.bg, tintA = 'rgba(37,99,235,0.11)', tintB = 'rgba(6,182,212,0.10)', ghostWord, ghostColor }) => {
  const frame = useCurrentFrame();
  const shift = frame * 0.6;
  return (
    <AbsoluteFill style={{ background: bg, fontFamily: SANS, color: P.ink, overflow: 'hidden' }}>
      <div
        style={{
          position: 'absolute',
          width: 1100,
          height: 1100,
          borderRadius: '50%',
          left: -260 + shift * 0.35,
          top: -220 + shift * 0.2,
          background: `radial-gradient(circle, ${tintA} 0%, transparent 68%)`,
        }}
      />
      <div
        style={{
          position: 'absolute',
          width: 1150,
          height: 1150,
          borderRadius: '50%',
          right: -280 - shift * 0.25,
          bottom: -300,
          background: `radial-gradient(circle, ${tintB} 0%, transparent 68%)`,
        }}
      />
      <div
        style={{
          position: 'absolute',
          inset: 0,
          backgroundImage:
            'linear-gradient(rgba(15,23,42,0.032) 1px, transparent 1px), linear-gradient(90deg, rgba(15,23,42,0.032) 1px, transparent 1px)',
          backgroundSize: '72px 72px',
        }}
      />
      {ghostWord ? (
        <div
          style={{
            position: 'absolute',
            left: '50%',
            top: '54%',
            transform: `translateX(-50%) translateX(${Math.sin(frame * 0.02) * 18}px)`,
            fontFamily: EN,
            fontWeight: 800,
            fontSize: 250,
            letterSpacing: -10,
            whiteSpace: 'nowrap',
            color: 'transparent',
            WebkitTextStroke: `2px ${ghostColor ?? 'rgba(15,23,42,0.05)'}`,
            pointerEvents: 'none',
          }}
        >
          {ghostWord}
        </div>
      ) : null}
      {children}
    </AbsoluteFill>
  );
};

/** 镜头硬切微冲击（hard cut 后 0.3s 内镜头物理减速定格，无 crossfade） */
export const SceneSnap: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();
  const s = spring({ frame, fps, config: { damping: 19, stiffness: 230, mass: 0.65 } });
  const scale = interpolate(s, [0, 1], [1.055, 1], { extrapolateRight: 'clamp' });
  const blur = (1 - clamp(frame / 7)) * 6;
  return (
    <AbsoluteFill style={{ transform: `scale(${scale})`, filter: blur > 0.1 ? `blur(${blur.toFixed(2)}px)` : undefined }}>
      {children}
    </AbsoluteFill>
  );
};

/** 钛金属浅色手机样机 */
export const TitaniumPhone: React.FC<{
  src?: string;
  width: number;
  style?: React.CSSProperties;
  scrollY?: number;
  glowColor?: string;
  children?: React.ReactNode;
}> = ({ src, width, style, scrollY = 0, glowColor = 'rgba(37,99,235,0.2)', children }) => {
  const bezel = Math.max(5, width * 0.022);
  const innerW = width - bezel * 2;
  const innerH = (innerW * 2760) / 1256;
  const outerH = innerH + bezel * 2;
  return (
    <div style={{ position: 'relative', width, height: outerH, ...style }}>
      {/* 地面柔和环境阴影 */}
      <div
        style={{
          position: 'absolute',
          left: '4%',
          right: '4%',
          bottom: -width * 0.12,
          height: width * 0.24,
          borderRadius: '50%',
          background: `radial-gradient(closest-side, rgba(15,23,42,0.22), transparent 80%)`,
        }}
      />
      <div
        style={{
          position: 'absolute',
          inset: -width * 0.14,
          borderRadius: '50%',
          background: `radial-gradient(closest-side, ${glowColor}, transparent 72%)`,
          pointerEvents: 'none',
        }}
      />
      <div
        style={{
          position: 'relative',
          width,
          height: outerH,
          borderRadius: width * 0.158,
          padding: bezel,
          background: 'linear-gradient(150deg, #ffffff 0%, #cbd5e1 22%, #94a3b8 55%, #e2e8f0 82%, #ffffff 100%)',
          boxShadow: '0 34px 70px -20px rgba(15,23,42,0.26), 0 12px 24px -10px rgba(15,23,42,0.12), 0 0 0 1px rgba(15,23,42,0.08)',
        }}
      >
        <div
          style={{
            width: innerW,
            height: innerH,
            borderRadius: width * 0.135,
            background: '#000',
            padding: 2,
            overflow: 'hidden',
            position: 'relative',
          }}
        >
          <div style={{ width: '100%', height: '100%', borderRadius: width * 0.128, overflow: 'hidden', position: 'relative', background: '#F8F8FB' }}>
            {src ? (
              <Img
                src={staticFile(src)}
                style={{
                  width: innerW,
                  height: innerH,
                  objectFit: 'cover',
                  transform: `translateY(${-scrollY}px)`,
                  display: 'block',
                }}
              />
            ) : null}
            {children}
          </div>
          {/* 灵动岛 */}
          <div
            style={{
              position: 'absolute',
              top: innerW * 0.026,
              left: '50%',
              transform: 'translateX(-50%)',
              width: innerW * 0.25,
              height: innerW * 0.065,
              borderRadius: 99,
              background: '#07080d',
              zIndex: 6,
            }}
          />
          {/* 屏幕玻璃斜向反光 */}
          <div
            style={{
              position: 'absolute',
              inset: 0,
              borderRadius: width * 0.128,
              background: 'linear-gradient(125deg, rgba(255,255,255,0.13) 0%, rgba(255,255,255,0.04) 22%, transparent 38%)',
              pointerEvents: 'none',
              zIndex: 7,
            }}
          />
        </div>
      </div>
    </div>
  );
};

/** 白色高光浮层卡片（伪 Liquid Glass：顶边镜面高光 + 底部漫射阴影，不靠高开销 blur） */
export const WhiteCard: React.FC<{
  children: React.ReactNode;
  style?: React.CSSProperties;
  accentGlow?: string;
}> = ({ children, style, accentGlow }) => (
  <div
    style={{
      background: 'rgba(255,255,255,0.97)',
      borderRadius: 28,
      border: '1.5px solid rgba(15,23,42,0.07)',
      boxShadow: `0 34px 70px -20px rgba(15,23,42,0.2), 0 12px 28px -14px rgba(15,23,42,0.1), inset 0 2px 0 rgba(255,255,255,1)${accentGlow ? `, 0 0 60px ${accentGlow}` : ''}`,
      fontFamily: SANS,
      ...style,
    }}
  >
    {children}
  </div>
);

export const TagPill: React.FC<{ children: React.ReactNode; color?: string; bg?: string; style?: React.CSSProperties }> = ({
  children,
  color = P.cobalt,
  bg = 'rgba(37,99,235,0.08)',
  style,
}) => (
  <div
    style={{
      display: 'inline-flex',
      alignItems: 'center',
      gap: 8,
      padding: '9px 20px',
      borderRadius: 99,
      background: bg,
      border: `1px solid ${color}26`,
      color,
      fontSize: 21,
      fontWeight: 700,
      letterSpacing: 0.4,
      fontFamily: SANS,
      ...style,
    }}
  >
    {children}
  </div>
);

export const GradientText: React.FC<{ children: React.ReactNode; grad?: string }> = ({ children, grad = P.prism }) => (
  <span
    style={{
      backgroundImage: grad,
      WebkitBackgroundClip: 'text',
      backgroundClip: 'text',
      WebkitTextFillColor: 'transparent',
      color: 'transparent',
    }}
  >
    {children}
  </span>
);

export { FoldedV, Easing };
