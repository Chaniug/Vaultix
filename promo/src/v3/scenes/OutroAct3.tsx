import React from 'react';
import { AbsoluteFill, useCurrentFrame, useVideoConfig, spring, interpolate } from 'remotion';
import QR_MATRIX from '../../qr-matrix.json';
import { P3, SANS, EN, NoirStage, LightStream, FoldRing, BrandV, BigWords, clamp, easeOut } from '../ui';

const QR_SIZE = 33;

/* ============ Act 12 · 收·合（150） ============ */
export const OutroAct: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();
  const wing = spring({ frame: frame - 6, fps, config: { damping: 12, stiffness: 110 } });
  const leftA = interpolate(wing, [0, 1], [-30, 0]);
  const rightA = interpolate(wing, [0, 1], [30, 0]);
  const name = clamp((frame - 30) / 10);
  const card = spring({ frame: frame - 44, fps, config: { damping: 15, stiffness: 150 } });
  const foot = clamp((frame - 66) / 12);
  const qrMid = Math.floor(QR_SIZE / 2);

  return (
    <NoirStage>
      {/* 粒子回流（速度为负 = 向下汇入 logo） */}
      <LightStream count={34} seed={99} speed={-2.2} hue="#9FB6FF" />
      <div style={{ position: 'absolute', left: '50%', top: '30%', transform: 'translate(-50%,-50%)' }}>
        <BrandV size={isVertical ? 250 : 200} leftAngle={leftA} rightAngle={rightA} />
      </div>
      <FoldRing frame={frame} delay={20} size={1000} />
      <div style={{ position: 'absolute', left: 0, right: 0, top: '47%', textAlign: 'center' }}>
        <div style={{ fontFamily: EN, fontSize: isVertical ? 120 : 96, fontWeight: 800, letterSpacing: -5, color: P3.ink, opacity: name, transform: `translateY(${(1 - easeOut(name, 4)) * 40}px)` }}>
          Vaultix
        </div>
        <div style={{ marginTop: 12, fontSize: 30, fontWeight: 800, color: P3.muted, letterSpacing: 9, opacity: clamp((frame - 38) / 10) }}>
          把密码，放回自己手里
        </div>
      </div>
      {/* QR 玻璃卡 */}
      <div style={{
        position: 'absolute', left: '50%', top: isVertical ? '68%' : '70%', width: isVertical ? 760 : 860,
        transform: `translateX(-50%) translateY(${(1 - card) * 60}px) scale(${0.94 + card * 0.06})`, opacity: clamp(card * 1.4),
      }}>
        <div style={{
          display: 'flex', alignItems: 'center', gap: 28, padding: '26px 34px', borderRadius: 26,
          background: 'linear-gradient(130deg, rgba(18,26,54,0.9), rgba(10,15,34,0.86))',
          border: '1px solid rgba(190,206,255,0.3)', backdropFilter: 'blur(10px)',
          boxShadow: '0 24px 70px rgba(2,4,12,0.7), inset 0 1px 0 rgba(255,255,255,0.2)',
        }}>
          <div style={{ width: 150, height: 150, background: '#F4F6FF', borderRadius: 14, padding: 8, position: 'relative', flexShrink: 0 }}>
            <svg viewBox={`-1 -1 ${QR_SIZE + 2} ${QR_SIZE + 2}`} width="100%" height="100%" shapeRendering="crispEdges">
              {QR_MATRIX.map((row: string, y: number) =>
                row.split('').map((cell: string, x: number) => {
                  const centerClear = Math.abs(x - qrMid) <= 3 && Math.abs(y - qrMid) <= 3;
                  return cell === '1' && !centerClear ? <rect key={`${x}-${y}`} x={x} y={y} width={1} height={1} fill="#0B1220" /> : null;
                }),
              )}
            </svg>
            <div style={{ position: 'absolute', inset: 0, display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
              <BrandV size={34} glowColor="transparent" />
            </div>
          </div>
          <div>
            <div style={{ fontSize: 30, fontWeight: 900, color: P3.ink }}>扫码或搜索 <span style={{ fontFamily: EN }}>Vaultix</span></div>
            <div style={{ fontFamily: EN, fontSize: 22, fontWeight: 700, color: '#9FB6FF', marginTop: 8 }}>github.com/Chaniug/Vaultix</div>
            <div style={{ fontFamily: EN, fontSize: 19, fontWeight: 600, color: P3.dim, marginTop: 5 }}>vaultix.valkjin.top</div>
          </div>
        </div>
      </div>
      <div style={{ position: 'absolute', left: 0, right: 0, bottom: isVertical ? '7%' : '8%', textAlign: 'center', opacity: foot }}>
        <span style={{ fontSize: 22, fontWeight: 700, color: P3.green, letterSpacing: 2 }}>✓ GPL-3.0 开源 · 无广告 · 你的数据只属于你</span>
      </div>
    </NoirStage>
  );
};
