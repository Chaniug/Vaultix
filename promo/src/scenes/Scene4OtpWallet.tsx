import React from 'react';
import { interpolate, spring, useCurrentFrame, useVideoConfig } from 'remotion';
import { Backdrop, BadgePill, Icon, Phone, RevealLines } from '../components';
import { C, FONT_EN, FONT_SANS } from '../theme';

export const Scene4OtpWallet: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  const p1 = spring({ frame: frame - 3, fps, config: { damping: 15, stiffness: 105 } });
  const p2 = spring({ frame: frame - 12, fps, config: { damping: 15, stiffness: 105 } });
  const cardS = spring({ frame: frame - 20, fps, config: { damping: 14, stiffness: 120 } });

  // 倒计时环平滑推进（演示用固定码 482 913，非真实密钥）
  const ringP = interpolate(frame, [0, 190], [0.78, 0.24], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });
  const seconds = Math.round(ringP * 30);
  const radius = 34;
  const circumference = 2 * Math.PI * radius;

  const totpCard = (
    <div
      style={{
        width: isVertical ? 952 : 620,
        borderRadius: 30,
        padding: '22px 28px',
        background: 'linear-gradient(145deg, rgba(48,40,86,0.95), rgba(22,20,44,0.97))',
        border: '1.5px solid rgba(196,181,253,0.38)',
        boxShadow: '0 28px 70px rgba(3,4,12,0.72), 0 0 50px rgba(139,92,246,0.24)',
        display: 'flex',
        alignItems: 'center',
        gap: 24,
        opacity: cardS,
        transform: `translateY(${(1 - cardS) * 44}px)`,
        fontFamily: FONT_SANS,
      }}
    >
      <div style={{ position: 'relative', width: 84, height: 84, flexShrink: 0 }}>
        <svg width={84} height={84} style={{ transform: 'rotate(-90deg)' }}>
          <circle cx={42} cy={42} r={radius} stroke="rgba(255,255,255,0.12)" strokeWidth={7} fill="none" />
          <circle
            cx={42}
            cy={42}
            r={radius}
            stroke={ringP < 0.3 ? C.amber : C.primaryLight}
            strokeWidth={7}
            strokeLinecap="round"
            strokeDasharray={circumference}
            strokeDashoffset={circumference * (1 - ringP)}
            fill="none"
          />
        </svg>
        <div style={{ position: 'absolute', inset: 0, display: 'flex', alignItems: 'center', justifyContent: 'center', fontSize: 22, fontWeight: 800, color: ringP < 0.3 ? C.amber : C.primaryLight, fontFamily: FONT_EN }}>
          {seconds}
        </div>
      </div>
      <div style={{ flex: 1 }}>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
          <span style={{ fontSize: 21, fontWeight: 700, color: C.muted }}>GitHub · 两步验证码</span>
          <span style={{ fontSize: 16, fontWeight: 700, color: C.primaryLight, background: 'rgba(139,92,246,0.24)', padding: '5px 12px', borderRadius: 99 }}>临期给新码</span>
        </div>
        <div style={{ fontSize: isVertical ? 58 : 50, fontWeight: 800, fontFamily: FONT_EN, letterSpacing: 5, color: C.white, marginTop: 2 }}>
          482 913
        </div>
      </div>
    </div>
  );

  const textCol = (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 18, maxWidth: isVertical ? 952 : 660 }}>
      <div>
        <BadgePill>TOTP & WALLET · 验证器与卡包</BadgePill>
      </div>
      <RevealLines
        delay={4}
        fontSize={isVertical ? 62 : 56}
        lines={[
          <span>验证码倒计时，</span>,
          <span style={{ color: C.primaryLight }}>卡包随身带。</span>,
        ]}
      />
      <div style={{ fontSize: 24, lineHeight: 1.6, color: C.muted, fontWeight: 500 }}>
        TOTP / HOTP 动态码内置生成；银行卡与身份信息单独成包，付款填卡不再翻箱倒柜。
      </div>
    </div>
  );

  if (isVertical) {
    return (
      <Backdrop accent="#7c4dff" sceneIndex={3} totalScenes={6} isVertical label="04 · ONE-TIME CODES & CARDS">
        <div style={{ position: 'absolute', left: 64, right: 64, top: 164 }}>{textCol}</div>
        <div style={{ position: 'absolute', left: 64, top: 516 }}>{totpCard}</div>
        <div style={{ position: 'absolute', left: 64, top: 742, width: 952, height: 1060 }}>
          <Phone
            src="shots/violet-04-wallet.webp"
            width={382}
            style={{
              position: 'absolute',
              left: 554,
              top: 96,
              transform: `perspective(1200px) rotateY(-8deg) rotateZ(5deg) translateY(${(1 - p2) * 90 + Math.sin(frame * 0.05) * 6}px)`,
              opacity: p2,
            }}
            glowColor="#e11d48"
          />
          <Phone
            src="shots/violet-03-totp.webp"
            width={404}
            style={{
              position: 'absolute',
              left: 6,
              top: 0,
              zIndex: 2,
              transform: `perspective(1200px) rotateY(8deg) rotateZ(-3deg) translateY(${(1 - p1) * 90 + Math.cos(frame * 0.045) * 6}px)`,
              opacity: p1,
            }}
            glowColor={C.primary}
          />
          {/* 卡包标签小浮签 */}
          <div
            style={{
              position: 'absolute',
              left: 610,
              top: 30,
              zIndex: 3,
              display: 'flex',
              alignItems: 'center',
              gap: 8,
              padding: '10px 18px',
              borderRadius: 99,
              background: 'rgba(225,29,72,0.9)',
              boxShadow: '0 12px 30px rgba(225,29,72,0.4)',
              fontSize: 18,
              fontWeight: 700,
              color: C.white,
              opacity: p2,
              transform: `scale(${0.85 + 0.15 * p2})`,
            }}
          >
            <Icon name="card" size={20} color="#fff" />
            <span>银行卡 · 身份信息</span>
          </div>
        </div>
      </Backdrop>
    );
  }

  return (
    <Backdrop accent="#7c4dff" sceneIndex={3} totalScenes={6} isVertical={false} label="04 · ONE-TIME CODES & CARDS">
      <div style={{ position: 'absolute', left: 96, top: 118 }}>{textCol}</div>
      <div style={{ position: 'absolute', left: 96, top: 462 }}>{totpCard}</div>
      <div style={{ position: 'absolute', left: 96, top: 656, display: 'flex', gap: 14, opacity: cardS }}>
        {[
          { icon: 'timer', label: 'TOTP / HOTP' },
          { icon: 'card', label: '支付卡模板' },
          { icon: 'lock', label: '独立分类管理' },
        ].map((b) => (
          <div key={b.label} style={{ display: 'flex', alignItems: 'center', gap: 9, padding: '11px 18px', borderRadius: 99, background: C.card, border: `1px solid ${C.border}`, fontSize: 19, fontWeight: 600, color: C.muted }}>
            <Icon name={b.icon} size={20} color={C.primaryLight} />
            <span>{b.label}</span>
          </div>
        ))}
      </div>
      <div style={{ position: 'absolute', right: 110, top: 126, width: 880, height: 860 }}>
        <Phone
          src="shots/violet-04-wallet.webp"
          width={338}
          style={{
            position: 'absolute',
            right: 10,
            top: 70,
            transform: `perspective(1200px) rotateY(-12deg) rotateZ(4deg) translateY(${(1 - p2) * 80 + Math.sin(frame * 0.05) * 6}px)`,
            opacity: p2,
          }}
          glowColor="#e11d48"
        />
        <Phone
          src="shots/violet-03-totp.webp"
          width={356}
          style={{
            position: 'absolute',
            left: 20,
            top: 0,
            zIndex: 2,
            transform: `perspective(1200px) rotateY(10deg) rotateZ(-3deg) translateY(${(1 - p1) * 80 + Math.cos(frame * 0.045) * 6}px)`,
            opacity: p1,
          }}
          glowColor={C.primary}
        />
      </div>
    </Backdrop>
  );
};
