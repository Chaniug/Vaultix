import React from 'react';
import { AbsoluteFill, Img, staticFile, useCurrentFrame, useVideoConfig, interpolate, spring } from 'remotion';
import { clamp, easeOut, easeIn, mulberry32 } from '../v2/ui';
import { FoldedV } from '../theme';

/* ============================================================
 * V3「折纸的光」视觉系统
 * 品牌三色取自 2027-01-02 φ 重制图标：底 #1A295E / 背光 #6B88D0 / 受光 #FFFFFF
 * 基调：暗场（深空蓝黑）+ rim light 玻璃悬浮 + 超大字宣言 + 折页转场
 * ============================================================ */

export const P3 = {
  bg0: '#05070F',
  bg1: '#0A0F22',
  bg2: '#10173A',
  ink: '#F4F6FF',
  muted: '#A9B3D6',
  dim: '#66709B',
  gold: '#6B88D0',
  goldDeep: '#1A295E',
  accent: '#4162C9',
  amber: '#FFB74D',
  green: '#5AD8A6',
  red: '#FF6B6B',
  rim: 'rgba(107,136,208,0.85)',
};

export const SANS = "'Noto Sans SC', sans-serif";
export const EN = "'Inter', 'Noto Sans SC', sans-serif";

/** 场景底：深空渐变 + 微弱星尘（DOM 实现，稳定） */
export const NoirStage: React.FC<{ children?: React.ReactNode; tint?: string }> = ({ children, tint }) => (
  <AbsoluteFill style={{ background: `radial-gradient(120% 90% at 50% 8%, ${tint ?? P3.bg2} 0%, ${P3.bg1} 42%, ${P3.bg0} 100%)`, fontFamily: SANS, overflow: 'hidden' }}>
    <Stars />
    {children}
  </AbsoluteFill>
);

const Stars: React.FC = () => {
  const frame = useCurrentFrame();
  const rnd = mulberry32(20270102);
  const dots = Array.from({ length: 42 }, () => ({
    x: rnd() * 100, y: rnd() * 100, s: 1 + rnd() * 2.2, ph: rnd() * 90, sp: 0.6 + rnd() * 1.2,
  }));
  return (
    <AbsoluteFill style={{ pointerEvents: 'none' }}>
      {dots.map((d, i) => (
        <div key={i} style={{
          position: 'absolute', left: `${d.x}%`, top: `${d.y}%`, width: d.s, height: d.s, borderRadius: '50%',
          background: '#DCE4FF', opacity: 0.14 + 0.16 * (0.5 + 0.5 * Math.sin((frame + d.ph) / 22 * d.sp)),
        }} />
      ))}
    </AbsoluteFill>
  );
};

/** 真机截图玻璃悬浮层：rim light 光边 + 3D 微倾 + 顶部自定义状态条遮罩余韵 */
export const GlassShot: React.FC<{
  src: string; width: number; tilt?: number; ry?: number;
  style?: React.CSSProperties; scrollY?: number; ken?: number;
  children?: React.ReactNode; glow?: string;
}> = ({ src, width, tilt = 0, ry = 0, style, scrollY = 0, ken = 0, children, glow = P3.rim }) => {
  const aspect = 1708 / 820; // 预处理后（已裁状态栏）
  const pad = Math.max(4, width * 0.016);
  const innerW = width - pad * 2;
  const innerH = innerW * aspect;
  return (
    <div style={{
      position: 'relative', width, height: innerH + pad * 2,
      transform: `perspective(1600px) rotateX(${tilt}deg) rotateY(${ry}deg)`,
      transformStyle: 'preserve-3d',
      filter: `drop-shadow(0 ${width * 0.06}px ${width * 0.1}px rgba(2,4,12,0.65))`,
      ...style,
    }}>
      <div style={{
        width, height: innerH + pad * 2, borderRadius: width * 0.055, padding: pad,
        background: 'linear-gradient(155deg, rgba(210,220,255,0.30) 0%, rgba(120,140,200,0.14) 30%, rgba(60,80,140,0.10) 60%, rgba(180,195,240,0.22) 100%)',
        boxShadow: `0 0 0 1px rgba(160,180,255,0.28), 0 0 ${width * 0.12}px ${glow}, inset 0 0 ${width * 0.05}px rgba(255,255,255,0.10)`,
      }}>
        <div style={{ width: innerW, height: innerH, borderRadius: width * 0.042, overflow: 'hidden', position: 'relative', background: '#0B0F1E' }}>
          <Img src={staticFile(src)} style={{
            width: innerW, height: innerH, objectFit: 'cover', display: 'block',
            transform: `translateY(${-scrollY}px) scale(${1 + ken})`,
          }} />
          {children}
          {/* 屏幕斜向流光（玻璃反光） */}
          <div style={{
            position: 'absolute', inset: 0,
            background: 'linear-gradient(118deg, rgba(255,255,255,0.10) 0%, rgba(255,255,255,0.03) 24%, transparent 40%)',
            pointerEvents: 'none',
          }} />
        </div>
      </div>
    </div>
  );
};

/** 大字宣言（中文，超粗，字符级砸落可选） */
export const BigWords: React.FC<{
  text: string; frame: number; delay?: number; size: number;
  color?: string; sub?: string; subColor?: string; align?: 'left' | 'center';
  style?: React.CSSProperties;
}> = ({ text, frame, delay = 0, size, color = P3.ink, sub, subColor = P3.gold, align = 'left', style }) => {
  const chars = [...text];
  return (
    <div style={{ textAlign: align, ...style }}>
      <div style={{ display: 'flex', flexWrap: 'wrap', justifyContent: align === 'center' ? 'center' : 'flex-start', gap: `0 ${size * 0.02}px` }}>
        {chars.map((c, i) => {
          const t = easeOut(clamp((frame - delay - i * 1.6) / 9), 5);
          return (
            <span key={i} style={{
              display: 'inline-block', fontSize: size, fontWeight: 900, color, lineHeight: 1.18,
              letterSpacing: size * 0.02, textShadow: `0 ${size * 0.03}px ${size * 0.1}px rgba(4,8,24,0.8)`,
              opacity: t, transform: `translateY(${(1 - t) * size * 0.42}px)`,
            }}>{c}</span>
          );
        })}
      </div>
      {sub ? (
        <div style={{
          marginTop: size * 0.22, fontSize: size * 0.30, fontWeight: 700, color: subColor,
          letterSpacing: size * 0.05, opacity: clamp((frame - delay - chars.length * 1.6 - 4) / 10),
        }}>{sub}</div>
      ) : null}
    </div>
  );
};

/** 竖排光注脚（画面侧边的细注释，工业感） */
export const SideNote: React.FC<{ text: string; delay?: number; right?: boolean }> = ({ text, delay = 12, right }) => {
  const frame = useCurrentFrame();
  return (
    <div style={{
      position: 'absolute', [right ? 'right' : 'left']: '4.2%', top: '50%',
      transform: `translateY(-50%) rotate(${right ? 90 : -90}deg)`,
      transformOrigin: 'center',
      fontFamily: EN, fontSize: 17, fontWeight: 600, letterSpacing: 7, color: P3.dim,
      opacity: clamp((frame - delay) / 14), whiteSpace: 'nowrap',
    }}>{text}</div>
  );
};

/** 折叠光环：冲击点扩散的圆环 + 折纸折痕光 */
export const FoldRing: React.FC<{ frame: number; delay: number; size: number; color?: string }> = ({ frame, delay, size, color = P3.gold }) => {
  const p = clamp((frame - delay) / 16);
  if (p <= 0 || p >= 1) return null;
  return (
    <div style={{
      position: 'absolute', left: '50%', top: '50%', width: size, height: size,
      transform: `translate(-50%,-50%) scale(${0.2 + p * 1.05})`,
      borderRadius: '50%', border: `${Math.max(1, (1 - p) * size * 0.012)}px solid ${color}`,
      opacity: (1 - p) * 0.8, pointerEvents: 'none',
      boxShadow: `0 0 ${size * 0.06}px ${color}`,
    }} />
  );
};

/** 上升粒子流（光的旅程载体） */
export const LightStream: React.FC<{ count?: number; seed?: number; hue?: string; speed?: number }> = ({ count = 26, seed = 7, hue = '#9FB6FF', speed = 1 }) => {
  const frame = useCurrentFrame();
  const { height } = useVideoConfig();
  const rnd = mulberry32(seed);
  const parts = Array.from({ length: count }, () => ({
    x: rnd(), y0: rnd(), len: 6 + rnd() * 26, w: 1 + rnd() * 2, v: (1.6 + rnd() * 3.4) * speed, a: 0.25 + rnd() * 0.6,
  }));
  return (
    <AbsoluteFill style={{ pointerEvents: 'none', overflow: 'hidden' }}>
      {parts.map((p, i) => {
        const y = ((p.y0 * height + frame * p.v * 9) % (height + 220)) - 110;
        return (
          <div key={i} style={{
            position: 'absolute', left: `${p.x * 100}%`, top: height - y,
            width: p.w, height: p.len, borderRadius: p.w,
            background: `linear-gradient(to top, transparent, ${hue})`,
            opacity: p.a * (0.4 + 0.6 * Math.sin(frame / 9 + i)),
            filter: `drop-shadow(0 0 6px ${hue})`,
          }} />
        );
      })}
    </AbsoluteFill>
  );
};

/** 折痕光楔：45° 亮带扫过（用于场景内揭示） */
export const LightWedge: React.FC<{ frame: number; delay: number; dur?: number }> = ({ frame, delay, dur = 22 }) => {
  const p = clamp((frame - delay) / dur);
  if (p <= 0) return null;
  const x = -40 + p * 180;
  return (
    <AbsoluteFill style={{ pointerEvents: 'none', opacity: 1 - easeIn(clamp((p - 0.55) / 0.45)) }}>
      <div style={{
        position: 'absolute', inset: 0,
        background: `linear-gradient(112deg, transparent ${x - 18}%, rgba(190,206,255,0.16) ${x - 6}%, rgba(238,244,255,0.30) ${x}%, rgba(190,206,255,0.16) ${x + 6}%, transparent ${x + 18}%)`,
        mixBlendMode: 'screen',
      }} />
    </AbsoluteFill>
  );
};

/** 出入场：冲击进入（缩落 + 白闪一瞬）与折收退出（对折合拢） */
export const FoldEnter: React.FC<{ children: React.ReactNode; white?: boolean }> = ({ children, white = false }) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();
  const s = spring({ frame, fps, config: { damping: 17, stiffness: 210, mass: 0.72 } });
  const scale = interpolate(s, [0, 1], [1.30, 1]);
  const flash = frame < 3 ? (3 - frame) / 3 : 0;
  const blur = (1 - clamp(frame / 6)) * 14;
  return (
    <AbsoluteFill style={{ transform: `scale(${scale})`, filter: blur > 0.2 ? `blur(${blur}px)` : undefined }}>
      {children}
      {flash > 0 ? <AbsoluteFill style={{ background: white ? '#DCE6FF' : '#101B3F', opacity: flash * (white ? 0.9 : 0.55) }} /> : null}
    </AbsoluteFill>
  );
};

/** 折收退出：本场景末尾若干帧画面像纸对折合拢（与下一场景 FoldEnter 呼应） */
export const FoldOutTail: React.FC<{ tail: number; children: React.ReactNode }> = ({ tail, children }) => {
  const frame = useCurrentFrame();
  const { durationInFrames } = useVideoConfig();
  const left = durationInFrames - frame;
  const p = left <= tail ? 1 - left / tail : 0;
  if (p <= 0) return <AbsoluteFill>{children}</AbsoluteFill>;
  const ang = easeIn(p) * 90;
  const dark = easeIn(p) * 0.85;
  return (
    <AbsoluteFill style={{ perspective: 1400 }}>
      <AbsoluteFill style={{ overflow: 'hidden' }}>
        <div style={{ position: 'absolute', inset: 0, transformOrigin: 'left center', transform: `rotateY(${-ang}deg) skewY(${ang * 0.06}deg)`, overflow: 'hidden', boxShadow: '30px 0 60px rgba(0,0,0,0.55)' }}>
          {children}
        </div>
        <div style={{ position: 'absolute', inset: 0, transformOrigin: 'right center', transform: `rotateY(${ang}deg) skewY(${-ang * 0.06}deg)`, overflow: 'hidden', boxShadow: '-30px 0 60px rgba(0,0,0,0.55)' }}>
          {children}
        </div>
        <div style={{ position: 'absolute', inset: 0, background: P3.bg0, opacity: dark }} />
        {/* 折缝亮边 */}
        <div style={{ position: 'absolute', left: '50%', top: 0, bottom: 0, width: 2, transform: 'translateX(-50%)', background: 'linear-gradient(to bottom, transparent, rgba(214,226,255,0.9), transparent)', opacity: Math.sin(Math.min(1, p * 1.2) * Math.PI) }} />
      </AbsoluteFill>
    </AbsoluteFill>
  );
};

/** 穿越放大退出：zoom-into-glass（画面中心持续放大 + 径向模糊感） */
export const ZoomThroughTail: React.FC<{ tail: number; children: React.ReactNode }> = ({ tail, children }) => {
  const frame = useCurrentFrame();
  const { durationInFrames } = useVideoConfig();
  const left = durationInFrames - frame;
  const p = left <= tail ? 1 - left / tail : 0;
  const e = easeIn(p, 3);
  return (
    <AbsoluteFill style={{ transform: `scale(${1 + e * e * 5.2})`, filter: `blur(${e * e * 26}px)`, opacity: 1 - clamp((p - 0.75) / 0.25) }}>
      {children}
    </AbsoluteFill>
  );
};

/** 荣耀通透模拟：真实 backdrop-filter 的玻璃弹窗浮层（Chromium 渲染支持） */
export const TrueGlass: React.FC<{ style?: React.CSSProperties; children: React.ReactNode }> = ({ style, children }) => (
  <div style={{
    borderRadius: 28, border: '1px solid rgba(230,238,255,0.35)',
    background: 'rgba(20,28,58,0.30)', backdropFilter: 'blur(22px) saturate(1.5)',
    boxShadow: '0 24px 60px rgba(2,4,12,0.55), inset 0 1px 0 rgba(255,255,255,0.35)',
    ...style,
  }}>{children}</div>
);

/** 品牌折纸 V（φ 三色：底 / 背光 / 受光），覆盖 theme 紫色 glow */
export const BrandV: React.FC<{ size: number; light?: string; shade?: string; leftAngle?: number; rightAngle?: number; glowColor?: string }> = ({
  size, light = '#FFFFFF', shade = '#6B88D0', leftAngle = 0, rightAngle = 0, glowColor = 'rgba(107,136,208,0.6)',
}) => (
  <div style={{ filter: `drop-shadow(0 ${size * 0.05}px ${size * 0.14}px ${glowColor})` }}>
    <FoldedV size={size} light={light} shade={shade} leftAngle={leftAngle} rightAngle={rightAngle} glow={0} />
  </div>
);

/** 复制涟漪 + 已复制浮层 */
export const CopyRipple: React.FC<{ frame: number; delay: number; x: string; y: string; label?: string }> = ({ frame, delay, x, y, label = '已复制' }) => {
  const p = clamp((frame - delay) / 18);
  if (p <= 0) return null;
  return (
    <div style={{ position: 'absolute', left: x, top: y, transform: 'translate(-50%,-50%)' }}>
      {[0, 1].map((k) => (
        <div key={k} style={{
          position: 'absolute', left: '50%', top: '50%', width: 200, height: 200, marginLeft: -100, marginTop: -100,
          borderRadius: '50%', border: `2px solid ${P3.gold}`, opacity: (1 - clamp((p - k * 0.22) / 0.78)) * 0.75,
          transform: `scale(${0.2 + clamp((p - k * 0.22) / 0.78) * 1.15})`,
        }} />
      ))}
      <div style={{
        fontFamily: SANS, fontSize: 24, fontWeight: 900, color: '#0A0F22', background: 'linear-gradient(120deg,#DCE6FF,#9FB6FF)',
        borderRadius: 14, padding: '10px 22px', whiteSpace: 'nowrap',
        opacity: clamp((p - 0.08) / 0.3) * (1 - clamp((p - 0.7) / 0.3)),
        transform: `translateY(${(1 - easeOut(clamp((p - 0.08) / 0.3))) * 16}px)`,
        boxShadow: '0 10px 30px rgba(159,182,255,0.4)',
      }}>{label} ✓</div>
    </div>
  );
};

export { interpolate, spring, easeOut, easeIn, clamp };
