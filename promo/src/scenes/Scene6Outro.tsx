import React from 'react';
import { interpolate, spring, useCurrentFrame, useVideoConfig } from 'remotion';
import { Backdrop, BadgePill, Icon, RevealLines } from '../components';
import { C, FONT_EN, FONT_SANS, FoldedV } from '../theme';
import QR_MATRIX from '../qr-matrix.json';

const QR_SIZE = QR_MATRIX.length;

export const Scene6Outro: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  const logoS = spring({ frame: frame - 2, fps, config: { damping: 13, stiffness: 115 } });
  const ctaS = spring({ frame: frame - 46, fps, config: { damping: 14, stiffness: 120 } });
  const qrS = spring({ frame: frame - 62, fps, config: { damping: 15, stiffness: 120 } });
  const footS = interpolate(frame, [76, 96], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });
  const ringRotate = frame * 0.45;

  return (
    <Backdrop accent={C.primary} sceneIndex={5} totalScenes={6} isVertical={isVertical} label="06 · VAULTIX FOR ANDROID">
      {/* 背景旋转极细光环 */}
      <div
        style={{
          position: 'absolute',
          left: '50%',
          top: '44%',
          width: isVertical ? 920 : 820,
          height: isVertical ? 920 : 820,
          transform: `translate(-50%, -50%) rotate(${ringRotate}deg)`,
          borderRadius: '50%',
          border: '1.5px dashed rgba(196,181,253,0.16)',
        }}
      />

      <div
        style={{
          position: 'absolute',
          inset: 0,
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          justifyContent: 'center',
          textAlign: 'center',
          fontFamily: FONT_SANS,
          paddingBottom: isVertical ? 20 : 10,
        }}
      >
        <div style={{ transform: `scale(${logoS})`, marginBottom: isVertical ? 22 : 12 }}>
          <FoldedV size={isVertical ? 152 : 118} glow={22} />
        </div>

        <RevealLines
          delay={8}
          fontSize={isVertical ? 66 : 64}
          lines={[
            <span>把密码，</span>,
            <span style={{ color: C.primaryLight }}>放回自己手里。</span>,
          ]}
        />

        <div
          style={{
            marginTop: isVertical ? 26 : 18,
            fontSize: isVertical ? 27 : 26,
            color: C.muted,
            fontWeight: 500,
            maxWidth: isVertical ? 860 : 900,
            lineHeight: 1.6,
            opacity: logoS,
          }}
        >
          Bitwarden 与 KeePass 双生态 · 开源免费 · 本地优先
        </div>

        {/* CTA 下载引导卡 */}
        <div
          style={{
            marginTop: isVertical ? 64 : 40,
            width: isVertical ? 860 : 960,
            borderRadius: 36,
            padding: isVertical ? '34px 40px' : '26px 38px',
            background: 'linear-gradient(135deg, rgba(139,92,246,0.3), rgba(79,124,255,0.16))',
            border: '1.5px solid rgba(196,181,253,0.45)',
            boxShadow: '0 30px 80px rgba(5,6,16,0.6), 0 0 60px rgba(139,92,246,0.25)',
            display: 'flex',
            alignItems: 'center',
            gap: 28,
            textAlign: 'left',
            opacity: ctaS,
            transform: `translateY(${(1 - ctaS) * 40}px) scale(${0.94 + 0.06 * ctaS})`,
          }}
        >
          {/* 纯几何矩阵码（装饰二维码纹理，中心嵌折纸 V） */}
          <div
            style={{
              width: isVertical ? 152 : 124,
              height: isVertical ? 152 : 124,
              borderRadius: 24,
              background: '#fff',
              padding: 14,
              flexShrink: 0,
              position: 'relative',
              opacity: qrS,
              transform: `scale(${0.7 + 0.3 * qrS})`,
            }}
          >
            <svg viewBox={`0 0 ${QR_SIZE} ${QR_SIZE}`} width="100%" height="100%" shapeRendering="crispEdges">
              {QR_MATRIX.map((row, y) =>
                row.split('').map((cell, x) => {
                  // 中心 7×7 留给徽标（H 级 30% 纠错余量足够覆盖）
                  const mid = Math.floor(QR_SIZE / 2);
                  const centerClear = Math.abs(x - mid) <= 3 && Math.abs(y - mid) <= 3;
                  return cell === '1' && !centerClear ? <rect key={`${x}-${y}`} x={x} y={y} width={1} height={1} fill="#1e1640" /> : null;
                }),
              )}
            </svg>
            <div style={{ position: 'absolute', inset: 0, display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
              <FoldedV size={isVertical ? 32 : 26} light="#5b3ed6" shade="#8b5cf6" glow={0} />
            </div>
          </div>

          <div style={{ flex: 1, display: 'flex', flexDirection: 'column', gap: isVertical ? 12 : 8 }}>
            <div style={{ fontSize: isVertical ? 34 : 30, fontWeight: 900, color: C.white, letterSpacing: -0.5 }}>
              GitHub 搜索 <span style={{ color: C.primaryLight, fontFamily: FONT_EN }}>Vaultix</span>
            </div>
            <div style={{ fontSize: isVertical ? 25 : 23, color: C.text, fontWeight: 600, fontFamily: FONT_EN }}>
              github.com/Chaniug/Vaultix
            </div>
            <div style={{ display: 'flex', alignItems: 'center', gap: 10, fontSize: isVertical ? 21 : 19, color: C.primaryLight, fontWeight: 700 }}>
              <span>官网 vaultix.valkjin.top</span>
              <Icon name="arrow" size={22} color={C.primaryLight} />
            </div>
          </div>
        </div>

        <div style={{ marginTop: isVertical ? 44 : 28, opacity: footS, display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 16 }}>
          <BadgePill accent={C.green} style={{ background: 'rgba(52,211,153,0.12)', borderColor: 'rgba(52,211,153,0.3)' }}>
            ✓ GPL-3.0 开源 · 无广告 · 你的数据只属于你
          </BadgePill>
        </div>
      </div>
    </Backdrop>
  );
};
