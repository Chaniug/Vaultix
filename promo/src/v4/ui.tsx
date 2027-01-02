import React from 'react';
import { AbsoluteFill, Img, interpolate, spring, staticFile, useCurrentFrame, useVideoConfig } from 'remotion';
import { FoldedV } from '../theme';
import QR_MATRIX from '../qr-matrix.json';
import TL from './timeline.json';

export const SANS = "'Noto Sans SC', 'Noto Sans CJK SC', sans-serif";
export const EN = "'Inter', 'Noto Sans SC', sans-serif";

export const clamp = (v: number, a = 0, b = 1) => Math.min(b, Math.max(a, v));
export const easeOut = (t: number, p = 3) => 1 - Math.pow(1 - clamp(t), p);
export const easeIn = (t: number, p = 3) => Math.pow(clamp(t), p);
export const easeInOut = (t: number) => {
  const x = clamp(t);
  return x < 0.5 ? 4 * x * x * x : 1 - Math.pow(-2 * x + 2, 3) / 2;
};

/** 章节舞台：纯色 + 大尺度柔光（不用网格渐变/玻璃模板五件套） */
export const Stage: React.FC<{
  bg: string; bg2: string; mode: 'light' | 'dark'; children?: React.ReactNode;
  glowColor?: string; isVertical: boolean;
}> = ({ bg, bg2, mode, children, glowColor, isVertical }) => {
  const frame = useCurrentFrame();
  const drift = Math.sin(frame / 95) * 60;
  return (
    <AbsoluteFill style={{
      background: `linear-gradient(${isVertical ? 165 : 128}deg, ${bg} 0%, ${bg2} 100%)`,
      fontFamily: SANS, overflow: 'hidden', color: mode === 'dark' ? '#fff' : '#15171D',
    }}>
      {/* 单束柔光，缓慢漂移，周期远大于 5s，不做高频振荡 */}
      <div style={{
        position: 'absolute',
        left: isVertical ? -180 + drift : '56%',
        top: isVertical ? '38%' : -260 + drift * 0.4,
        width: isVertical ? 1100 : 1050,
        height: isVertical ? 1100 : 1050,
        borderRadius: '50%',
        background: `radial-gradient(circle, ${glowColor ?? (mode === 'dark' ? 'rgba(255,255,255,0.085)' : 'rgba(255,255,255,0.65)')} 0%, transparent 66%)`,
        filter: 'blur(28px)',
        pointerEvents: 'none',
      }} />
      {children}
      {/* 极轻静态颗粒，防大面积纯色发灰 */}
      <div style={{
        position: 'absolute', inset: 0, pointerEvents: 'none', opacity: mode === 'dark' ? 0.035 : 0.025,
        backgroundImage: 'url("data:image/svg+xml,%3Csvg xmlns=\'http://www.w3.org/2000/svg\' width=\'160\' height=\'160\'%3E%3Cfilter id=\'n\'%3E%3CfeTurbulence type=\'fractalNoise\' baseFrequency=\'0.9\' numOctaves=\'2\'/%3E%3C/filter%3E%3Crect width=\'100%25\' height=\'100%25\' filter=\'url(%23n)\'/%3E%3C/svg%3E")',
      }} />
    </AbsoluteFill>
  );
};

/** 眉题：章节色条 + 编号英文，全片统一锚点 */
export const Eyebrow: React.FC<{
  text: string; accent: string; mode: 'light' | 'dark'; delay?: number; isVertical?: boolean;
}> = ({ text, accent, mode, delay = 4, isVertical = false }) => {
  const frame = useCurrentFrame();
  const p = easeOut((frame - delay) / 14);
  return (
    <div style={{
      display: 'flex', alignItems: 'center', gap: isVertical ? 14 : 18,
      opacity: p, transform: `translateY(${(1 - p) * 10}px)`,
    }}>
      <div style={{ width: isVertical ? 40 : 56, height: 5, borderRadius: 3, background: accent }} />
      <span style={{
        fontFamily: EN, fontSize: isVertical ? 20 : 19, fontWeight: 700,
        letterSpacing: 5.2, color: mode === 'dark' ? 'rgba(255,255,255,0.72)' : 'rgba(21,23,29,0.62)',
      }}>{text}</span>
    </div>
  );
};

/** 大标题：克制上浮、紧字距、关键词以章节色点亮（一屏一念） */
export const Headline: React.FC<{
  lines: string[]; highlight: number; accent: string; mode: 'light' | 'dark';
  size: number; delay?: number; align?: 'left' | 'center'; maxWidth?: number;
}> = ({ lines, highlight, accent, mode, size, delay = 8, align = 'left', maxWidth }) => {
  const frame = useCurrentFrame();
  const ink = mode === 'dark' ? '#FFFFFF' : '#14161C';
  return (
    <div style={{ display: 'flex', flexDirection: 'column', alignItems: align === 'center' ? 'center' : 'flex-start', maxWidth }}>
      {lines.map((line, i) => {
        const p = easeOut((frame - delay - i * 5) / 16);
        return (
          <div key={i} style={{
            fontFamily: SANS, fontSize: size, fontWeight: 700, lineHeight: 1.16,
            letterSpacing: '-0.028em', whiteSpace: 'nowrap',
            color: i === highlight ? accent : ink,
            opacity: p,
            transform: `translateY(${(1 - p) * 16}px)`,
            textShadow: mode === 'dark' && i === highlight && accent === '#FFFFFF'
              ? '0 8px 30px rgba(0,0,0,0.35)' : undefined,
          }}>{line}</div>
        );
      })}
    </div>
  );
};

export const Subline: React.FC<{
  text: string; mode: 'light' | 'dark'; size?: number; delay?: number; align?: 'left' | 'center';
}> = ({ text, mode, size = 25, delay = 24, align = 'left' }) => {
  const frame = useCurrentFrame();
  const p = easeOut((frame - delay) / 16);
  if (!text) return null;
  return (
    <div style={{
      fontFamily: SANS, fontSize: size, fontWeight: 400, letterSpacing: '0.04em',
      color: mode === 'dark' ? 'rgba(255,255,255,0.62)' : 'rgba(21,23,29,0.58)',
      opacity: p, transform: `translateY(${(1 - p) * 10}px)`, textAlign: align,
    }}>{text}</div>
  );
};

/** 真实设备展示台：金属边框 + 刘海 + 按焦点裁切放大的真机截图（不做全屏缩略图） */
export const Device: React.FC<{
  src: string; width: number; zoom?: number; focusY?: number; ken?: number;
  accent?: string; style?: React.CSSProperties; delay?: number;
  progress?: number; children?: React.ReactNode;
}> = ({ src, width, zoom = 1.06, focusY = 0.2, ken = 0.06, accent = '#8FA8FF', style, delay = 6, progress = 1, children }) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();
  const enter = spring({ frame: Math.max(0, frame - delay), fps, config: { damping: 26, stiffness: 120, mass: 0.9 } });
  const aspect = 1708 / 820;
  const pad = width * 0.018;
  const screenW = width - pad * 2;
  const screenH = screenW * aspect;
  const totalH = screenH + pad * 2;
  const k = easeOut(clamp(frame / 150));
  const z = zoom + ken * k;
  const fy = clamp(focusY + ken * 0.18 * k);
  const imgW = screenW * z;
  const imgH = imgW * aspect;
  const cropTop = 58 * (screenW / 820) * z;
  const top = -(imgH - screenH) * fy - cropTop;
  const shiftX = (screenW - imgW) / 2;
  return (
    <div style={{
      position: 'relative', width, height: totalH,
      opacity: clamp((frame - delay) / 10),
      transform: `translateY(${(1 - enter) * 44}px) scale(${0.965 + enter * 0.035})`,
      transformStyle: 'preserve-3d',
      ...style,
    }}>
      {/* 章节色的环境光晕（只做背光，不喧宾夺主） */}
      <div style={{
        position: 'absolute', left: -width * 0.35, top: totalH * 0.12,
        width: width * 1.7, height: totalH * 0.76, borderRadius: '50%',
        background: `radial-gradient(ellipse, ${accent}44 0%, transparent 68%)`,
        filter: `blur(${width * 0.14}px)`, pointerEvents: 'none',
      }} />
      <div style={{
        position: 'relative', width, height: totalH, borderRadius: width * 0.068, padding: pad,
        background: 'linear-gradient(148deg, #3A3D46 0%, #15171C 24%, #22252D 72%, #4A4E59 100%)',
        boxShadow: '0 42px 96px rgba(6,8,16,0.36), 0 10px 26px rgba(6,8,16,0.22), inset 0 0 0 1.5px rgba(255,255,255,0.18)',
      }}>
        <div style={{
          position: 'relative', width: screenW, height: screenH, borderRadius: width * 0.052,
          overflow: 'hidden', background: '#0C0D11',
          boxShadow: 'inset 0 0 0 1px rgba(255,255,255,0.06)',
        }}>
          <Img src={staticFile(src)} style={{
            position: 'absolute', left: shiftX, top, width: imgW, height: imgH,
            objectFit: 'fill', display: 'block',
          }} />
          {/* 顶部灵动岛 / 刘海 */}
          <div style={{
            position: 'absolute', left: '50%', top: screenW * 0.022, transform: 'translateX(-50%)',
            width: screenW * 0.26, height: screenW * 0.052, borderRadius: 99,
            background: '#08090C', opacity: 0.92,
          }} />
          {/* 极轻斜向反光 */}
          <div style={{
            position: 'absolute', inset: 0, pointerEvents: 'none',
            background: 'linear-gradient(115deg, rgba(255,255,255,0.08) 0%, rgba(255,255,255,0.015) 22%, transparent 38%)',
          }} />
          {children}
        </div>
      </div>
      {progress > 0 && (
        <div style={{
          position: 'absolute', left: 0, bottom: -12, width: '100%', height: 3,
          background: 'rgba(128,128,128,0.18)', borderRadius: 2, overflow: 'hidden',
        }}>
          <div style={{ width: `${clamp(progress) * 100}%`, height: '100%', background: accent }} />
        </div>
      )}
    </div>
  );
};

/** 全片底部进度条：章节色随幕推进，一条线串起七色 */
export const FilmProgress: React.FC = () => {
  const frame = useCurrentFrame();
  const { durationInFrames } = useVideoConfig();
  const actIdx = Math.min(TL.acts.length - 1, Math.floor(frame / TL.actFrames));
  const act = TL.acts[actIdx] as (typeof TL.acts)[number];
  const accent = 'palette' in act && act.palette
    ? (act.palette as Array<{ t: number; bg: string }>).find((p) => frame - act.start >= p.t)?.bg ?? act.accent
    : act.accent;
  return (
    <div style={{
      position: 'absolute', left: 0, right: 0, bottom: 0, height: 4,
      background: 'rgba(128,128,128,0.16)', zIndex: 60,
    }}>
      <div style={{
        width: `${(frame / durationInFrames) * 100}%`, height: '100%',
        background: accent, boxShadow: `0 0 12px ${accent}`,
      }} />
    </div>
  );
};

/** 幕间转场：色带横扫 / 光门 / 黑幕推入 —— 踩在 5s 拍点，克制但有冲击 */
export const ActWipe: React.FC<{ globalFrame: number }> = ({ globalFrame }) => {
  const cuts = [150, 300, 450, 600, 750, 900, 1050, 1200, 1350];
  const half = 9; // 共 18 帧 = 0.6s
  for (const cut of cuts) {
    const d = globalFrame - cut;
    if (d < -half || d > half) continue;
    const p = easeInOut((d + half) / (half * 2));
    const idx = cuts.indexOf(cut);
    const next = (TL.acts as readonly unknown[])[idx + 1] as { bg: string; bg2: string; mode: string };
    const lightFlash = idx === 3 || idx === 7;      // 进入 bloom / promises：白光开门
    const darkPush = idx === 6;                      // 进入 security：黑幕推入
    const color = lightFlash ? '#FFFFFF' : darkPush ? '#08090C' : next.bg2;
    if (lightFlash) {
      const alpha = (1 - Math.abs(d) / half) * 0.78;
      return <AbsoluteFill style={{ background: color, opacity: alpha, zIndex: 50, pointerEvents: 'none' }} />;
    }
    if (darkPush) {
      // 连续推入：d=-half → 100%，d=0 → 0%，d=+half → -100%
      return (
        <AbsoluteFill style={{ zIndex: 50, pointerEvents: 'none' }}>
          <div style={{
            position: 'absolute', left: 0, right: 0,
            top: d < 0 ? `${(1 - 2 * p) * 100}%` : `${-(2 * p - 1) * 100}%`,
            height: '100%', background: color,
          }} />
        </AbsoluteFill>
      );
    }
    // 带软边的一束章节色光匀速掠过，避免整屏纯色空帧与中点跳变
    return (
      <AbsoluteFill style={{ zIndex: 50, pointerEvents: 'none', overflow: 'hidden' }}>
        <div style={{
          position: 'absolute', top: -40, bottom: -40,
          left: `${-80 + p * 200}%`, width: '72%',
          background: `linear-gradient(90deg, transparent 0%, ${next.bg} 24%, ${color} 56%, transparent 100%)`,
          opacity: 0.95,
        }} />
      </AbsoluteFill>
    );
  }
  return null;
};

/** 品牌折纸 V（沿用项目 φ 几何，配色随章节可定制） */
export const BrandV: React.FC<{ size: number; light?: string; shade?: string; glow?: number }> = ({
  size, light = '#FFFFFF', shade = '#6B88D0', glow = 16,
}) => (
  <div style={{ filter: `drop-shadow(0 ${size * 0.04}px ${size * 0.12}px rgba(107,136,208,0.55))` }}>
    <FoldedV size={size} light={light} shade={shade} glow={glow} />
  </div>
);

/** 落版二维码（真实指向仓库，H 级纠错中心嵌 V） */
export const QR: React.FC<{ size: number; dark?: string; accent?: string }> = ({
  size, dark = '#101522', accent = '#2A4BD7',
}) => {
  const n = QR_MATRIX.length;
  const mid = Math.floor(n / 2);
  return (
    <div style={{ width: size, height: size, borderRadius: 18, background: '#FFFFFF', padding: size * 0.07, boxShadow: '0 18px 48px rgba(0,0,0,0.35)' }}>
      <svg viewBox={`-1 -1 ${n + 2} ${n + 2}`} width="100%" height="100%" shapeRendering="crispEdges">
        {QR_MATRIX.map((row: string, y: number) =>
          [...row].map((cell, x) => {
            const center = x >= mid - 3 && x <= mid + 3 && y >= mid - 3 && y <= mid + 3;
            if (cell === '1' && !center) return <rect key={`${x}-${y}`} x={x} y={y} width={1} height={1} fill={dark} />;
            return null;
          })
        )}
        <rect x={mid - 3.1} y={mid - 3.1} width={6.2} height={6.2} rx={1.2} fill="#FFFFFF" />
        <rect x={mid - 2.4} y={mid - 2.4} width={4.8} height={4.8} rx={0.9} fill={accent} />
        <polygon points={`${mid - 1.3},${mid - 1.3} ${mid - 0.3},${mid - 1.3} ${mid + 0.5},${mid + 1.1} ${mid + 0.1},${mid + 1.1}`} fill="#FFFFFF" />
        <polygon points={`${mid + 1.5},${mid + 1.1} ${mid + 0.6},${mid + 1.1} ${mid + 1.2},${mid - 1.3} ${mid + 2.0},${mid - 1.3}`} fill="#C9D6FF" />
      </svg>
    </div>
  );
};

/** TOTP 30 秒矢量进度环（只在结果点给一次反馈，不抢画面） */
export const TotpRing: React.FC<{ size: number; color: string; delay?: number }> = ({ size, color, delay = 40 }) => {
  const frame = useCurrentFrame();
  const p = easeOut((frame - delay) / 20);
  if (p <= 0) return null;
  const r = size / 2 - 5;
  const c = 2 * Math.PI * r;
  const sweep = clamp((frame - delay) / 150) * 0.78;
  return (
    <svg width={size} height={size} style={{ opacity: p * 0.9 }}>
      <circle cx={size / 2} cy={size / 2} r={r} fill="none" stroke={color} strokeOpacity={0.22} strokeWidth={4} />
      <circle cx={size / 2} cy={size / 2} r={r} fill="none" stroke={color} strokeWidth={5}
        strokeLinecap="round" strokeDasharray={`${c * sweep} ${c}`}
        transform={`rotate(-90 ${size / 2} ${size / 2})`} />
      <circle cx={size / 2 + r * Math.cos(-Math.PI / 2 + sweep * 2 * Math.PI)}
        cy={size / 2 + r * Math.sin(-Math.PI / 2 + sweep * 2 * Math.PI)} r={6} fill={color} />
    </svg>
  );
};

/** 合规角标：dev 专属画面与荣耀原生材质提示，克制到不破坏发布会版面 */
export const DevBadge: React.FC<{
  text?: string; mode: 'light' | 'dark'; isVertical: boolean;
}> = ({ text = '开发预览 · DEV', mode, isVertical }) => {
  const frame = useCurrentFrame();
  const col = mode === 'dark' ? 'rgba(255,255,255,0.62)' : 'rgba(21,23,29,0.55)';
  return (
    <div style={{
      position: 'absolute', right: isVertical ? 44 : 42, top: isVertical ? 42 : 28,
      fontFamily: SANS, fontSize: 13, fontWeight: 600, letterSpacing: 2,
      color: col, border: `1px solid ${mode === 'dark' ? 'rgba(255,255,255,0.22)' : 'rgba(21,23,29,0.20)'}`,
      borderRadius: 99, padding: '5px 13px', opacity: easeOut(frame / 18) * 0.85,
      zIndex: 40,
    }}>{text}</div>
  );
};

/** 复制成功胶囊 + 单次涟漪 */
export const CopyBadge: React.FC<{ color: string; delay?: number }> = ({ color, delay = 58 }) => {
  const frame = useCurrentFrame();
  const p = clamp((frame - delay) / 26);
  if (p <= 0 || p >= 1) return null;
  const a = easeOut(clamp(p / 0.22)) * (1 - easeIn(clamp((p - 0.72) / 0.28)));
  return (
    <div style={{
      position: 'absolute', right: -36, top: '42%', transform: `translateY(${12 * (1 - a)}px)`,
      display: 'flex', alignItems: 'center', gap: 10,
      background: color, color: '#0A1628', borderRadius: 999, padding: '12px 24px',
      fontFamily: SANS, fontSize: 22, fontWeight: 700, boxShadow: `0 12px 34px ${color}66`,
      opacity: a, whiteSpace: 'nowrap',
    }}>
      <span style={{ fontSize: 22 }}>✓</span> 已复制
    </div>
  );
};
