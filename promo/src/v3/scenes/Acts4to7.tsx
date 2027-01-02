import React from 'react';
import { AbsoluteFill, useCurrentFrame, useVideoConfig, interpolate, spring } from 'remotion';
import { P3, SANS, EN, NoirStage, GlassShot, BigWords, SideNote, LightStream, FoldRing, FoldOutTail, clamp, easeOut } from '../ui';

const D = (n: string) => `shots/promo012/dark/${n}.webp`;
const L = (n: string) => `shots/promo012/light/${n}.webp`;

/* ============ Act 4 · 验证码（90，dark/04） ============ */
export const TotpAct: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const frame = useCurrentFrame();
  const phoneW = isVertical ? 590 : 580;
  // 矢量倒计时：23s → 2s 循环两轮
  const secs = 23 - ((frame * 0.62) % 21);
  const frac = secs / 30;
  const dash = interpolate(frac, [0, 1], [0, 264]);
  return (
<FoldOutTail tail={14}>
        <NoirStage tint="#141C3F">
      <div style={{ position: 'absolute', inset: 0, display: 'flex', alignItems: 'center', justifyContent: 'center', paddingTop: isVertical ? '13%' : 0 }}>
        <div style={{ position: 'relative' }}>
          <GlassShot src={D('04-totp-codes')} width={phoneW} tilt={-1.5} />
          {/* 覆盖式进度条（贴在原倒计时条位置） */}
          <div style={{ position: 'absolute', left: '12%', right: '30%', top: '40.5%', height: 7, borderRadius: 4, background: 'rgba(8,12,26,0.55)', overflow: 'hidden' }}>
            <div style={{
              height: '100%', width: `${clamp(frac) * 100}%`, borderRadius: 4,
              background: secs > 6 ? 'linear-gradient(90deg,#5AD8A6,#9FF0CE)' : 'linear-gradient(90deg,#FF6B6B,#FFB199)',
              boxShadow: `0 0 14px ${secs > 6 ? 'rgba(90,216,166,0.8)' : 'rgba(255,107,107,0.85)'}`,
            }} />
          </div>
          {/* 30s 环形表盘浮层 */}
          <div style={{ position: 'absolute', right: '6%', top: '8%', transform: `scale(${0.9 + spring({ frame: frame - 12, fps: 30, config: { damping: 13 } }) * 0.1})` }}>
            <svg width={150} height={150} viewBox="0 0 100 100">
              <circle cx={50} cy={50} r={42} fill="rgba(10,15,34,0.6)" stroke="rgba(159,182,255,0.25)" strokeWidth={5} />
              <circle cx={50} cy={50} r={42} fill="none" stroke={secs > 6 ? '#5AD8A6' : '#FF6B6B'} strokeWidth={5} strokeLinecap="round"
                strokeDasharray={`${dash} 264`} transform="rotate(-90 50 50)" style={{ filter: `drop-shadow(0 0 8px ${secs > 6 ? '#5AD8A6' : '#FF6B6B'})` }} />
              <text x={50} y={57} textAnchor="middle" fill="#F4F6FF" fontSize={26} fontWeight={900} fontFamily={EN}>{Math.max(2, Math.round(secs))}</text>
            </svg>
          </div>
        </div>
      </div>
      <div style={{ position: 'absolute', left: isVertical ? '7%' : '6%', top: isVertical ? '11%' : '18%' }}>
        <BigWords text="两步验证，一眼即读" frame={frame} delay={10} size={isVertical ? 66 : 66} />
        <div style={{ marginTop: 16, fontSize: 25, fontWeight: 700, color: P3.muted, letterSpacing: 4, opacity: clamp((frame - 44) / 12) }}>
          下一组已备好 · 指纹即看
        </div>
      </div>
      <SideNote text="TOTP · RFC 6238" delay={30} right />
    </NoirStage>
    </FoldOutTail>
  );
};

/* ============ Act 5 · 卡包（90，dark/05） ============ */
export const WalletAct: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const frame = useCurrentFrame();
  const phoneW = isVertical ? 590 : 580;
  const lift = spring({ frame: frame - 8, fps: 30, config: { damping: 15, stiffness: 130 } });
  return (
<FoldOutTail tail={14}>
        <NoirStage tint="#182040">
      <LightStream count={16} seed={41} speed={0.8} hue="#FFD9A8" />
      <div style={{ position: 'absolute', inset: 0, display: 'flex', alignItems: 'center', justifyContent: 'center', paddingTop: isVertical ? '13%' : 0 }}>
        <div style={{ transform: `perspective(1500px) rotateX(${interpolate(lift, [0, 1], [14, 4])}deg) translateY(${(1 - lift) * 70}px)` }}>
          <GlassShot src={D('05-card-wallet')} width={phoneW} ken={0.05} />
        </div>
        {/* 磁条扫光 */}
        {[0, 1].map((k) => {
          const p = clamp(((frame - 26 - k * 24) % 40) / 34);
          if (p <= 0) return null;
          return (
            <div key={k} style={{
              position: 'absolute', left: `${8 + p * 84}%`, top: '24%', width: 180, height: 2.5,
              background: 'linear-gradient(90deg, transparent, rgba(255,222,160,0.95), transparent)',
              filter: 'drop-shadow(0 0 12px rgba(255,214,150,0.9))', opacity: Math.sin(p * Math.PI),
            }} />
          );
        })}
      </div>
      <div style={{ position: 'absolute', left: isVertical ? '7%' : '6%', bottom: isVertical ? '11%' : '10%' }}>
        <BigWords text="卡与身份，都在手边" frame={frame} delay={10} size={isVertical ? 66 : 64} />
        <div style={{ marginTop: 16, fontSize: 25, fontWeight: 700, color: P3.muted, letterSpacing: 4, opacity: clamp((frame - 42) / 12) }}>
          银行卡 · 身份卡 · 演示数据
        </div>
      </div>
      <SideNote text="CARD WALLET" delay={28} />
    </NoirStage>
    </FoldOutTail>
  );
};

/* ============ Act 6 · 新建面板爆发（90，light/16） ============ */
export const AddAct: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();
  const phoneW = isVertical ? 660 : 600;
  const bloom = spring({ frame, fps, config: { damping: 16, stiffness: 190 } });
  const petals = ['登录', '笔记', '银行卡', '身份', 'SSH', 'Wi-Fi', '二维码', '生成器'];
  const hues = ['#7C86F2', '#5AD8C8', '#F29B7C', '#F2D47C', '#8FD98A', '#7CC7F2', '#D87CE0', '#F28AB0'];
  return (
<FoldOutTail tail={14}>
        <NoirStage tint="#232C55">
      {/* 琉璃色斑绽放 */}
      {petals.map((p, i) => {
        const ang = (i / petals.length) * Math.PI * 2 - Math.PI / 2;
        const r = easeOut(clamp((frame - 6 - i * 2) / 22)) * (isVertical ? 330 : 380);
        return (
          <div key={i} style={{
            position: 'absolute', left: `calc(50% + ${Math.cos(ang) * r}px)`, top: `calc(46% + ${Math.sin(ang) * r * 0.72}px)`,
            transform: `translate(-50%,-50%) scale(${0.5 + bloom * 0.5})`, opacity: bloom,
            padding: '8px 18px', borderRadius: 999, fontSize: 21, fontWeight: 900, color: '#0A0F22',
            background: hues[i], boxShadow: `0 8px 26px ${hues[i]}66`,
          }}>{p}</div>
        );
      })}
      <div style={{ position: 'absolute', inset: 0, display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
        <div style={{ transform: `scale(${0.86 + bloom * 0.14})` }}>
          <GlassShot src={L('16-add-sheet')} width={phoneW} tilt={-2} glow="rgba(159,182,255,0.55)" />
        </div>
      </div>
      <FoldRing frame={frame} delay={2} size={1000} color="rgba(220,230,255,0.9)" />
      <div style={{ position: 'absolute', left: 0, right: 0, bottom: isVertical ? '10.5%' : '9%', textAlign: 'center' }}>
        <BigWords text="十二种形态，一触即建" frame={frame} delay={12} size={isVertical ? 70 : 62} align="center" />
      </div>
    </NoirStage>
    </FoldOutTail>
  );
};

/* ============ Act 7 · 录入（90，dark/17） ============ */
export const FormAct: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const frame = useCurrentFrame();
  const phoneW = isVertical ? 590 : 580;
  const TEXT = 'demo@valkjin.top';
  const shown = Math.min(TEXT.length, Math.floor(clamp((frame - 22) / 30) * TEXT.length));
  const typing = frame >= 22 && shown < TEXT.length && frame % 2 === 0;
  const pwBar = easeOut(clamp((frame - 52) / 22), 3);
  const pwPop = spring({ frame: frame - 60, fps: 30, config: { damping: 12 } });
  return (
<FoldOutTail tail={14}>
        <NoirStage tint="#151D42">
      <div style={{ position: 'absolute', inset: 0, display: 'flex', alignItems: 'center', justifyContent: 'center', paddingTop: isVertical ? '13%' : 0 }}>
        <div style={{ position: 'relative' }}>
          <GlassShot src={D('17-item-form')} width={phoneW} tilt={1.5} />
          {/* 打字浮层（演示数据，与素材 README 同源虚构账号） */}
          <div style={{ position: 'absolute', left: '10%', top: '26%', width: '56%' }}>
            <div style={{ fontFamily: EN, fontSize: 26, fontWeight: 700, color: '#EAF0FF', background: 'rgba(10,16,36,0.82)', borderRadius: 12, padding: '12px 18px', border: '1px solid rgba(159,182,255,0.4)', boxShadow: '0 14px 40px rgba(2,4,12,0.6)' }}>
              {TEXT.slice(0, shown)}
              <span style={{ opacity: typing || (frame % 16 < 8) ? 1 : 0, color: '#9FB6FF' }}>|</span>
            </div>
            {/* 强密码条 */}
            <div style={{ marginTop: 12, opacity: clamp((frame - 50) / 10) }}>
              <div style={{ height: 9, borderRadius: 5, background: 'rgba(8,12,26,0.6)', overflow: 'hidden' }}>
                <div style={{ width: `${pwBar * 100}%`, height: '100%', background: 'linear-gradient(90deg,#5AD8A6,#9FF0CE)', boxShadow: '0 0 12px rgba(90,216,166,0.8)' }} />
              </div>
              <div style={{ marginTop: 8, fontSize: 19, fontWeight: 900, color: P3.green, opacity: pwPop, transform: `scale(${0.8 + pwPop * 0.2})` }}>
                强度极强 · 已生成 24 位 ✓
              </div>
            </div>
          </div>
        </div>
      </div>
      <div style={{ position: 'absolute', left: isVertical ? '7%' : '6%', top: isVertical ? '11%' : '17%' }}>
        <BigWords text="录入，也可以很轻" frame={frame} delay={8} size={isVertical ? 64 : 62} />
      </div>
      <SideNote text="AUTO-STRONG PASSWORD" delay={26} right />
    </NoirStage>
    </FoldOutTail>
  );
};
