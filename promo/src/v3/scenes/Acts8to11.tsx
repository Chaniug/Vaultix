import React from 'react';
import { AbsoluteFill, useCurrentFrame, useVideoConfig, interpolate, spring } from 'remotion';
import { P3, SANS, EN, NoirStage, GlassShot, BigWords, SideNote, LightStream, TrueGlass, FoldEnter, FoldOutTail, BrandV, clamp, easeOut, easeIn } from '../ui';

const D = (n: string) => `shots/promo012/dark/${n}.webp`;
const L = (n: string) => `shots/promo012/light/${n}.webp`;

/* ============ Act 8 · 外观（120，07 亮暗分屏擦除 + 动态取色） ============ */
export const AppearanceAct: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const frame = useCurrentFrame();
  const phoneW = isVertical ? 590 : 600;
  // 分屏分界：亮↔暗来回摆两次，最后归于全暗
  const sw = Math.sin((frame - 14) / 15) * clamp((frame - 14) / 40);
  const split = 50 + sw * 42;
  const settle = clamp((frame - 92) / 16);
  const darkPct = split + (100 - split) * easeIn(settle);
  const halo = 0.5 + 0.5 * Math.sin(frame / 13);
  return (
<FoldOutTail tail={15}>
        <NoirStage tint="#1A2248">
      <div style={{ position: 'absolute', inset: 0, display: 'flex', alignItems: 'center', justifyContent: 'center', paddingTop: isVertical ? '15%' : 0 }}>
        <div style={{ position: 'relative' }}>
          {/* 暗底（全暗层） */}
          <GlassShot src={D('07-appearance')} width={phoneW} tilt={-1.5} />
          {/* 亮色层：clip-path 从右往左随 split 收放 */}
          <div style={{ position: 'absolute', inset: 0, clipPath: `inset(0 0 0 ${darkPct}%)` }}>
            <GlassShot src={L('07-appearance')} width={phoneW} tilt={-1.5} />
          </div>
          {/* 分界光刃 */}
          <div style={{
            position: 'absolute', top: 0, bottom: 0, left: `${darkPct}%`, width: 3,
            transform: 'translateX(-50%)',
            background: 'linear-gradient(to bottom, transparent, rgba(220,230,255,0.95), transparent)',
            filter: 'drop-shadow(0 0 10px rgba(220,230,255,0.9))',
          }} />
          {/* 动态取色徽章 */}
          <div style={{
            position: 'absolute', right: '-6%', top: '12%', transform: `scale(${1 + halo * 0.05})`,
            display: 'flex', alignItems: 'center', gap: 12, padding: '14px 22px', borderRadius: 999,
            background: 'rgba(10,16,36,0.78)', border: '1px solid rgba(159,182,255,0.4)', backdropFilter: 'blur(10px)',
          }}>
            <div style={{ width: 30, height: 30, borderRadius: '50%', background: '#4162C9', boxShadow: `0 0 ${14 + halo * 14}px #4162C9` }} />
            <div style={{ fontSize: 22, fontWeight: 900, color: P3.ink }}>随你的壁纸而变</div>
          </div>
        </div>
      </div>
      <div style={{ position: 'absolute', left: isVertical ? '7%' : '6%', top: isVertical ? '10.5%' : '16%' }}>
        <BigWords text="它随你的壁纸而变" frame={frame} delay={10} size={isVertical ? 64 : 62} />
        <div style={{ marginTop: 16, fontSize: 25, fontWeight: 700, color: P3.muted, letterSpacing: 4, opacity: clamp((frame - 48) / 12) }}>
          动态取色 · 纯黑背景 · 顶栏模糊 · 玻璃底栏
        </div>
      </div>
      <SideNote text="MATERIAL YOU" delay={36} />
    </NoirStage>
    </FoldOutTail>
  );
};

/* ============ Act 9 · 荣耀玻璃（120，dark/12 → 13） ============ */
export const HonorAct: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const frame = useCurrentFrame();
  const phoneW = isVertical ? 590 : 600;
  const p2 = clamp((frame - 58) / 10);
  const pan = interpolate(frame, [8, 56], [0, -46], { extrapolateRight: 'clamp' });
  const pop = spring({ frame: frame - 62, fps: 30, config: { damping: 14, stiffness: 160 } });
  return (
<FoldOutTail tail={15}>
        <NoirStage tint="#101A3E">
      <LightStream count={12} seed={77} speed={0.7} hue="#CFE0FF" />
      <div style={{ position: 'absolute', inset: 0, display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
        <div style={{ position: 'relative' }}>
          <GlassShot src={D('12-honor-glass-preview')} width={phoneW} tilt={-1.5} scrollY={p2 > 0 ? 0 : pan} ken={p2 > 0 ? 0 : 0.1} style={{ opacity: 1 - p2 * 0 }} />
          {/* 跨窗通透弹窗浮层（TrueGlass 用真实 backdrop-filter） */}
          <div style={{
            position: 'absolute', left: '50%', top: '52%', width: '82%',
            transform: `translate(-50%,-50%) scale(${0.8 + pop * 0.2})`, opacity: p2,
          }}>
            <TrueGlass style={{ padding: '22px 26px' }}>
              <div style={{ fontSize: 26, fontWeight: 900, color: '#F4F6FF' }}>独立 Window · 无压暗遮罩</div>
              <div style={{ marginTop: 8, fontSize: 20, fontWeight: 600, color: 'rgba(233,240,255,0.8)', fontFamily: EN }}>
                Real cross-window glass — not a mock-up.
              </div>
              <div style={{ marginTop: 12, height: 1, background: 'rgba(255,255,255,0.25)' }} />
              <div style={{ marginTop: 12, display: 'flex', gap: 10 }}>
                {['#7C86F2', '#5AD8C8', '#F29B7C', '#F2D47C'].map((c) => (
                  <div key={c} style={{ width: 34, height: 34, borderRadius: 10, background: c, boxShadow: `0 4px 16px ${c}88` }} />
                ))}
              </div>
            </TrueGlass>
          </div>
          {/* DEV 预览角标 */}
          <div style={{
            position: 'absolute', left: '6%', top: '6%', padding: '6px 14px', borderRadius: 8,
            background: 'rgba(255,183,77,0.16)', border: '1px solid rgba(255,183,77,0.55)',
            fontSize: 17, fontWeight: 900, color: '#FFB74D', letterSpacing: 3, opacity: p2,
          }}>开发预览</div>
        </div>
      </div>
      <div style={{ position: 'absolute', left: isVertical ? '7%' : '6%', bottom: isVertical ? '10.5%' : '9%' }}>
        <BigWords text="真·跨窗通透" frame={frame} delay={64} size={isVertical ? 74 : 66} color="#DCE6FF" />
        <BigWords text="不是贴图" frame={frame} delay={78} size={isVertical ? 74 : 66} color={P3.gold} />
      </div>
      <SideNote text="HONOR LIQUID GLASS KIT" delay={30} />
    </NoirStage>
    </FoldOutTail>
  );
};

/* ============ Act 10 · 安全自检（90，dark/19） ============ */
export const SecurityAct: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const frame = useCurrentFrame();
  const phoneW = isVertical ? 540 : 540;
  const zero = spring({ frame: frame - 14, fps: 30, config: { damping: 11, stiffness: 90 } });
  const ringP = easeOut(clamp((frame - 8) / 30), 3);
  return (
<FoldOutTail tail={14}>
        <NoirStage tint="#0F1736">
      <div style={{ position: 'absolute', inset: 0, display: 'flex', alignItems: 'center', justifyContent: isVertical ? 'center' : 'space-evenly', paddingTop: isVertical ? '17%' : 0 }}>
        <GlassShot src={D('19-security-self-check')} width={phoneW} tilt={-2} style={{ opacity: isVertical ? clamp((frame - 34) / 14) : 1, transform: `translateX(${isVertical ? (1 - clamp((frame - 34) / 14)) * 40 : 0}px)` }} />
        <div style={{ position: 'relative', width: isVertical ? '100%' : 460, height: isVertical ? '100%' : 620, display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
          <svg width={isVertical ? 520 : 440} height={isVertical ? 520 : 440} viewBox="0 0 100 100" style={{ position: 'absolute', opacity: 0.9 }}>
            <circle cx={50} cy={50} r={44} fill="none" stroke="rgba(159,182,255,0.18)" strokeWidth={2.4} />
            <circle cx={50} cy={50} r={44} fill="none" stroke="#5AD8A6" strokeWidth={2.4} strokeLinecap="round"
              strokeDasharray={`${ringP * 276} 276`} transform="rotate(-90 50 50)" style={{ filter: 'drop-shadow(0 0 8px #5AD8A6)' }} />
          </svg>
          <div style={{ textAlign: 'center' }}>
            <div style={{ fontFamily: EN, fontSize: isVertical ? 300 : 230, fontWeight: 800, lineHeight: 1, color: P3.ink, transform: `scale(${0.7 + zero * 0.3})`, textShadow: '0 0 80px rgba(90,216,166,0.55)' }}>
              0
            </div>
            <div style={{ marginTop: 10, fontSize: 30, fontWeight: 900, color: P3.green, letterSpacing: 8, opacity: clamp((frame - 26) / 10) }}>
              自检通过
            </div>
            <div style={{ marginTop: 8, fontSize: 19, fontWeight: 600, color: P3.dim, fontFamily: EN, opacity: clamp((frame - 34) / 10) }}>
              exit code 0 · device &amp; touch integrity
            </div>
          </div>
        </div>
      </div>
      <div style={{ position: 'absolute', left: isVertical ? '7%' : '6%', top: isVertical ? '10%' : '15%' }}>
        <BigWords text="每一台设备，都被认真对待" frame={frame} delay={6} size={isVertical ? 56 : 54} />
      </div>
    </NoirStage>
    </FoldOutTail>
  );
};

/* ============ Act 11 · 三句话（150，dark/09 → 10 → 11） ============ */
const StoryPage: React.FC<{ shot: string; title: string; sub: string; localFrame: number; isVertical: boolean; hue: string }> = ({ shot, title, sub, localFrame, isVertical, hue }) => (
  <NoirStage tint="#131B40">
    <div style={{ position: 'absolute', inset: 0, display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
      <div style={{ transform: `scale(${0.94 + easeOut(clamp(localFrame / 24)) * 0.06})` }}>
        <GlassShot src={shot} width={isVertical ? 600 : 540} tilt={-1.5} />
      </div>
    </div>
    <div style={{ position: 'absolute', left: 0, right: 0, bottom: isVertical ? '12%' : '10%', textAlign: 'center' }}>
      <BigWords text={title} frame={localFrame} delay={6} size={isVertical ? 76 : 66} align="center" color="#DCE6FF" />
      <div style={{ marginTop: 14, fontSize: 24, fontWeight: 700, color: hue, letterSpacing: 5, opacity: clamp((localFrame - 20) / 10) }}>{sub}</div>
    </div>
  </NoirStage>
);

export const StoryAct: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const frame = useCurrentFrame();
  const seg = frame < 50 ? 0 : frame < 100 ? 1 : 2;
  const local = frame - seg * 50;
  const page = (n: number) => (
    <AbsoluteFill style={{ opacity: seg === n ? 1 : 0, pointerEvents: seg === n ? 'auto' : 'none' }}>
      <StoryPage
        isVertical={isVertical}
        localFrame={local}
        shot={D(n === 0 ? '09-onboarding-1' : n === 1 ? '10-onboarding-2' : '11-onboarding-3')}
        title={n === 0 ? '只有你打得开' : n === 1 ? '云端 + 本地' : '替你填好每一步'}
        sub={n === 0 ? '主密码不离身 · 零云端明文' : n === 1 ? 'Bitwarden 与 KDBX，一个密码库' : '浏览器自动填充 · 一触即达'}
        hue={['#5AD8A6', '#7C86F2', '#F2D47C'][n]}
      />
    </AbsoluteFill>
  );
  return (
<FoldOutTail tail={15}>
        <NoirStage>
      {page(0)}{page(1)}{page(2)}
      <SideNote text="OUR PROMISES" delay={8} right />
    </NoirStage>
    </FoldOutTail>
  );
};
