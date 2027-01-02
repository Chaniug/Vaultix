import React from 'react';
import { AbsoluteFill, useCurrentFrame, useVideoConfig, interpolate, spring } from 'remotion';
import { P3, SANS, EN, NoirStage, GlassShot, BigWords, SideNote, LightStream, LightWedge, FoldRing, FoldEnter, FoldOutTail, ZoomThroughTail, CopyRipple, BrandV, clamp, easeOut, easeIn } from '../ui';

const SHOTS = (name: string) => `shots/promo012/dark/${name}.webp`;
const LSHOTS = (name: string) => `shots/promo012/light/${name}.webp`;

/* ============ Act 1 · 折·启（150） ============ */
export const FoldAct: React.FC<{ isVertical: boolean }> = () => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();
  const wing = spring({ frame: frame - 26, fps, config: { damping: 13, stiffness: 120 } });
  const leftA = interpolate(wing, [0, 1], [-34, 0]);
  const rightA = interpolate(wing, [0, 1], [34, 0]);
  const phi = clamp((frame - 58) / 16);
  const title = clamp((frame - 76) / 10);
  const tag = clamp((frame - 98) / 12);
  const vSize = 340;

  return (
<FoldOutTail tail={16}>
        <NoirStage>
      <LightStream count={30} seed={11} speed={2.4} />
      <LightWedge frame={frame} delay={6} dur={26} />
      {/* 折痕引导线 */}
      <div style={{ position: 'absolute', inset: 0, opacity: clamp(frame / 14) * (1 - clamp((frame - 60) / 14)) }}>
        <div style={{ position: 'absolute', left: '50%', top: '18%', bottom: '30%', width: 1, transform: 'translateX(-50%)', background: 'linear-gradient(to bottom, transparent, rgba(159,182,255,0.8), transparent)' }} />
        <div style={{ position: 'absolute', left: '18%', right: '18%', top: '44%', height: 1, background: 'linear-gradient(to right, transparent, rgba(159,182,255,0.6), transparent)' }} />
      </div>
      {/* φ 黄金三角标注一闪（工艺感） */}
      <div style={{ position: 'absolute', left: '50%', top: '46%', transform: 'translate(-50%,-50%)', opacity: phi * (1 - clamp((frame - 92) / 12)) }}>
        <svg width={420} height={340} viewBox="0 0 108 88" style={{ overflow: 'visible' }}>
          <polygon points="52.125,14 65.125,14 54,79.55" fill="none" stroke="rgba(159,182,255,0.85)" strokeWidth={0.7} strokeDasharray="3 2.4" />
          <text x={70} y={22} fill="#9FB6FF" fontSize={7} fontFamily={EN} fontStyle="italic">φ = 1.618</text>
        </svg>
      </div>
      {/* 折纸 V 成形 */}
      <div style={{ position: 'absolute', left: '50%', top: '40%', transform: 'translate(-50%,-50%)' }}>
        <BrandV size={vSize} leftAngle={leftA} rightAngle={rightA} />
      </div>
      <FoldRing frame={frame} delay={68} size={900} />
      <FoldRing frame={frame} delay={72} size={1300} color="rgba(220,230,255,0.8)" />
      {/* 标题与宣言 */}
      <div style={{ position: 'absolute', left: 0, right: 0, top: '62%', textAlign: 'center' }}>
        <div style={{ fontFamily: EN, fontSize: 148, fontWeight: 800, letterSpacing: -6, color: P3.ink, opacity: title, transform: `translateY(${(1 - easeOut(title, 4)) * 60}px)`, textShadow: '0 12px 60px rgba(107,136,208,0.5)' }}>
          Vaultix
        </div>
        <div style={{ marginTop: 18, fontSize: 40, fontWeight: 800, color: P3.muted, letterSpacing: 10, opacity: tag }}>
          把密码，放回自己手里
        </div>
      </div>
      <SideNote text="FOLD OF LIGHT · 2027" delay={100} right />
    </NoirStage>
    </FoldOutTail>
  );
};

/* ============ Act 2 · 主界·序（150，dark/01） ============ */
const CardGhost: React.FC<{ frame: number; delay: number; top: string; w: number; h: number; label: string; sub: string; hue: string }> = ({ frame, delay, top, w, h, label, sub, hue }) => {
  const s = spring({ frame: frame - delay, fps: 30, config: { damping: 14, stiffness: 200 } });
  return (
    <div style={{
      position: 'absolute', left: '50%', top, width: w, height: h, transform: `translateX(-50%) translateY(${(1 - s) * 70}px) scale(${0.9 + s * 0.1})`,
      opacity: s, borderRadius: 18, border: '1px solid rgba(190,206,255,0.32)',
      background: 'linear-gradient(130deg, rgba(18,26,54,0.88), rgba(10,15,34,0.82))',
      backdropFilter: 'blur(8px)', boxShadow: `0 18px 46px rgba(2,4,12,0.6), 0 0 0 1px ${hue}22, inset 0 1px 0 rgba(255,255,255,0.22)`,
      display: 'flex', alignItems: 'center', gap: 16, padding: '0 22px',
    }}>
      <div style={{ width: 44, height: 44, borderRadius: 12, background: hue, display: 'flex', alignItems: 'center', justifyContent: 'center', fontSize: 22, fontWeight: 900, color: '#0A0F22' }}>{label[0]}</div>
      <div>
        <div style={{ fontSize: 24, fontWeight: 900, color: P3.ink }}>{label}</div>
        <div style={{ fontFamily: EN, fontSize: 15, fontWeight: 600, color: P3.dim, marginTop: 2 }}>{sub}</div>
      </div>
      <div style={{ marginLeft: 'auto', width: 10, height: 10, borderRadius: '50%', background: hue, boxShadow: `0 0 12px ${hue}` }} />
    </div>
  );
};

export const ListAct: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const frame = useCurrentFrame();
  const phoneW = isVertical ? 560 : 560;
  const cursorX = isVertical ? '50%' : '50%';
  const cursorY = interpolate(frame, [96, 110], ['64%', '60%']);
  const tap = clamp((frame - 112) / 8);
  return (
<ZoomThroughTail tail={20}>
        <NoirStage>
      <LightStream count={14} seed={23} speed={0.9} />
      <div style={{ position: 'absolute', inset: 0, display: 'flex', alignItems: 'center', justifyContent: isVertical ? 'center' : 'flex-end', paddingTop: isVertical ? '16%' : 0, paddingRight: isVertical ? 0 : '7%' }}>
        <GlassShot src={SHOTS('01-items-list')} width={phoneW} tilt={-2.5} ry={isVertical ? 0 : -6} ken={0.06} scrollY={interpolate(frame, [20, 130], [0, 34], { extrapolateRight: 'clamp' })} />
      </div>
      {/* 列表卡片落位（画在手机屏内坐标之外，用玻璃浮层表达「整理」） */}
      <div style={{ position: 'absolute', inset: 0, pointerEvents: 'none' }}>
        {isVertical ? (
          <>
            <CardGhost frame={frame} delay={30} top="19.5%" w={620} h={86} label="GitHub" sub="github.com · 2FA" hue="#7C86F2" />
            <CardGhost frame={frame} delay={42} top="30%" w={620} h={86} label="Google" sub="accounts.google.com" hue="#5AD8C8" />
            <CardGhost frame={frame} delay={54} top="40.5%" w={620} h={86} label="银行" sub="•••• 1111 · 12/29" hue="#F29B7C" />
          </>
        ) : (
          <>
            <CardGhost frame={frame} delay={30} top="22%" w={560} h={84} label="GitHub" sub="github.com · 2FA" hue="#7C86F2" />
            <CardGhost frame={frame} delay={44} top="34%" w={560} h={84} label="Google" sub="accounts.google.com" hue="#5AD8C8" />
          </>
        )}
      </div>
      {/* 光标点卡 */}
      <div style={{ position: 'absolute', left: cursorX, top: cursorY, transform: 'translate(-50%,-50%)', opacity: clamp((frame - 92) / 10) }}>
        <div style={{ width: 30, height: 30, borderRadius: '50%', border: `3px solid ${P3.gold}`, boxShadow: `0 0 22px ${P3.gold}, inset 0 0 10px ${P3.gold}`, transform: `scale(${1 - tap * 0.28})` }} />
      </div>
      {tap > 0 ? <FoldRing frame={frame - 112} delay={2} size={340} /> : null}
      <div style={{ position: 'absolute', left: isVertical ? '7%' : '6%', top: isVertical ? '7%' : '20%' }}>
        <BigWords text="一切密码" frame={frame} delay={18} size={isVertical ? 88 : 84} />
        <BigWords text="尽收眼底" frame={frame} delay={34} size={isVertical ? 88 : 84} color={P3.gold} />
        <div style={{ marginTop: 22, fontSize: 26, fontWeight: 700, color: P3.muted, letterSpacing: 4, opacity: clamp((frame - 58) / 12) }}>
          不分组散卡 · 彩色站点图标 · 玻璃底栏
        </div>
      </div>
      <SideNote text="KDBX + BITWARDEN 双引擎" delay={60} />
    </NoirStage>
    </ZoomThroughTail>
  );
};

/* ============ Act 3 · 一镜到底：详情票券（150，light/14 → 15） ============ */
export const DetailAct: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const frame = useCurrentFrame();
  const phoneW = isVertical ? 640 : 580;
  const phase2 = clamp((frame - 88) / 10); // 14 → 15 切换
  const scrollY = interpolate(frame, [100, 148], [0, 420], { extrapolateRight: 'clamp' });
  const tear = clamp((frame - 26) / 14);
  return (
<FoldOutTail tail={15}>
        <NoirStage tint="#1B2447">
      <div style={{ position: 'absolute', inset: 0, display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
        <div style={{ position: 'relative' }}>
          <GlassShot src={LSHOTS('14-detail')} width={phoneW} tilt={2} ry={isVertical ? 0 : 5} style={{ opacity: 1 - phase2 }} />
          <GlassShot src={LSHOTS('15-detail-lower')} width={phoneW} tilt={2} ry={isVertical ? 0 : 5} scrollY={scrollY} style={{ position: 'absolute', inset: 0, opacity: phase2 }} />
          {/* 撕口亮光 */}
          <div style={{
            position: 'absolute', left: 0, right: 0, top: '34%', height: 3, opacity: tear * (1 - clamp((frame - 60) / 16)),
            background: 'linear-gradient(to right, transparent, #FFD98A, transparent)', filter: 'drop-shadow(0 0 14px #FFD98A)',
          }} />
          <CopyRipple frame={frame} delay={44} x="72%" y="27%" label="已复制账号" />
          <CopyRipple frame={frame} delay={66} x="28%" y="30.5%" label="已复制密码" />
        </div>
      </div>
      <div style={{ position: 'absolute', left: isVertical ? '7%' : '6%', bottom: isVertical ? '11%' : '9%' }}>
        <BigWords text="一键复制，零打扰" frame={frame} delay={14} size={isVertical ? 78 : 70} />
        <div style={{ marginTop: 18, fontSize: 25, fontWeight: 700, color: P3.muted, letterSpacing: 4, opacity: clamp((frame - 52) / 12) }}>
          月台票券设计 · 撕口即撕即用 · 密码永不明文
        </div>
      </div>
      <SideNote text="TICKET-STYLE DETAIL" delay={40} right />
    </NoirStage>
    </FoldOutTail>
  );
};
