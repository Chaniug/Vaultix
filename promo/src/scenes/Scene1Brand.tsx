import React from 'react';
import { interpolate, spring, useCurrentFrame, useVideoConfig } from 'remotion';
import { Backdrop, BadgePill, Icon, RevealLines } from '../components';
import { C, FONT_EN, FONT_SANS, FoldedV } from '../theme';

export const Scene1Brand: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  const foldL = spring({ frame: frame - 1, fps, config: { damping: 12, stiffness: 95, mass: 1 } });
  const foldR = spring({ frame: frame - 4, fps, config: { damping: 12, stiffness: 95, mass: 1 } });
  const vScale = spring({ frame, fps, config: { damping: 13, stiffness: 110 } });
  const glow = interpolate(frame, [0, 32], [0, 26], { extrapolateRight: 'clamp', extrapolateLeft: 'clamp' });

  const subS = spring({ frame: frame - 22, fps, config: { damping: 16, stiffness: 120 } });
  const badgeS = spring({ frame: frame - 30, fps, config: { damping: 15, stiffness: 120 } });
  const footOpacity = interpolate(frame, [42, 58], [0, 1], { extrapolateRight: 'clamp', extrapolateLeft: 'clamp' });

  return (
    <Backdrop accent={C.primary} sceneIndex={0} totalScenes={6} isVertical={isVertical} label="01 · INTRODUCING VAULTIX">
      <div
        style={{
          position: 'absolute',
          inset: 0,
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          justifyContent: 'center',
          textAlign: 'center',
          paddingBottom: isVertical ? 30 : 20,
        }}
      >
        <div style={{ transform: `scale(${vScale})`, marginBottom: isVertical ? 30 : 22 }}>
          <FoldedV
            size={isVertical ? 200 : 168}
            light="#FFFFFF"
            shade="#C2A9DA"
            leftAngle={(1 - foldL) * -85}
            rightAngle={(1 - foldR) * 85}
            glow={glow}
          />
        </div>

        <RevealLines
          delay={12}
          fontSize={isVertical ? 156 : 126}
          lines={[
            <span
              style={{
                fontFamily: FONT_EN,
                fontWeight: 800,
                letterSpacing: -6,
                backgroundImage: 'linear-gradient(115deg, #FFFFFF 25%, #DDD6FE 70%, #B79CFF 100%)',
                WebkitBackgroundClip: 'text',
                WebkitTextFillColor: 'transparent',
              }}
            >
              Vaultix
            </span>,
          ]}
        />

        <div
          style={{
            marginTop: isVertical ? 14 : 12,
            fontSize: isVertical ? 44 : 38,
            fontWeight: 700,
            color: C.text,
            letterSpacing: 1,
            opacity: subS,
            transform: `translateY(${(1 - subS) * 30}px)`,
          }}
        >
          一个 App，管好<span style={{ color: C.primaryLight }}>两套密码生态</span>
        </div>

        <div
          style={{
            marginTop: isVertical ? 46 : 34,
            display: 'flex',
            gap: 16,
            flexWrap: 'wrap',
            justifyContent: 'center',
            maxWidth: isVertical ? 900 : 1200,
            opacity: badgeS,
            transform: `translateY(${(1 - badgeS) * 26}px)`,
          }}
        >
          {[
            { icon: 'cloud', label: 'Bitwarden / Vaultwarden' },
            { icon: 'folder', label: 'KeePass KDBX 4' },
            { icon: 'globe', label: 'OneDrive · WebDAV' },
          ].map((item) => (
            <div
              key={item.label}
              style={{
                display: 'flex',
                alignItems: 'center',
                gap: 11,
                padding: '14px 24px',
                borderRadius: 99,
                background: C.card,
                border: `1px solid ${C.border}`,
                fontSize: isVertical ? 23 : 21,
                fontWeight: 600,
                color: C.muted,
              }}
            >
              <Icon name={item.icon} size={24} color={C.primaryLight} />
              <span>{item.label}</span>
            </div>
          ))}
        </div>

        <div style={{ marginTop: isVertical ? 36 : 24, opacity: footOpacity }}>
          <BadgePill accent={C.muted} style={{ background: 'transparent', borderColor: 'rgba(255,255,255,0.12)', fontSize: 17 }}>
            OPEN SOURCE · GPL-3.0 · ANDROID 8.0+
          </BadgePill>
        </div>
      </div>
    </Backdrop>
  );
};
