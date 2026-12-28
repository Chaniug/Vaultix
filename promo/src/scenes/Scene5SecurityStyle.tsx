import React from 'react';
import { spring, useCurrentFrame, useVideoConfig } from 'remotion';
import { Backdrop, BadgePill, Icon, Phone, RevealLines } from '../components';
import { C, FONT_SANS } from '../theme';

export const Scene5SecurityStyle: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  const p1 = spring({ frame: frame - 3, fps, config: { damping: 15, stiffness: 105 } });
  const p2 = spring({ frame: frame - 11, fps, config: { damping: 15, stiffness: 105 } });
  const p3 = spring({ frame: frame - 19, fps, config: { damping: 15, stiffness: 105 } });
  const midSwitch = frame >= 96;
  const activeLock = frame < 96 ? 1 : 0;

  const textCol = (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 18, maxWidth: isVertical ? 952 : 680 }}>
      <div>
        <BadgePill accent={C.cyan} style={{ background: 'rgba(61,218,215,0.12)', borderColor: 'rgba(61,218,215,0.32)' }}>
          SECURITY & STYLE · 安全与个性
        </BadgePill>
      </div>
      <RevealLines
        delay={4}
        fontSize={isVertical ? 62 : 56}
        lines={[
          <span>安全有底气，</span>,
          <span style={{ color: C.primaryLight }}>颜值不妥协。</span>,
        ]}
      />
      <div style={{ fontSize: 24, lineHeight: 1.6, color: C.muted, fontWeight: 500 }}>
        密码体检、弱密码与复用检测、泄露排查一目了然；五档主题色随心换，指纹一点即开。
      </div>
    </div>
  );

  const pills = (
    <div style={{ display: 'flex', flexWrap: 'wrap', gap: 14, maxWidth: isVertical ? 952 : 740 }}>
      {[
        { icon: 'shield', title: '密码安全中心' },
        { icon: 'timer', title: '灵活自动锁定' },
        { icon: 'palette', title: '五档主题色' },
      ].map((p, i) => {
        const s = spring({ frame: frame - (12 + i * 8), fps, config: { damping: 15, stiffness: 135 } });
        return (
          <div
            key={p.title}
            style={{
              display: 'flex',
              alignItems: 'center',
              gap: 12,
              padding: '14px 22px',
              borderRadius: 99,
              whiteSpace: 'nowrap',
              background: 'rgba(255,255,255,0.07)',
              border: '1.5px solid rgba(196,181,253,0.28)',
              boxShadow: '0 12px 30px rgba(4,5,12,0.35)',
              fontSize: 23,
              fontWeight: 700,
              color: C.text,
              opacity: s,
              transform: `translateY(${(1 - s) * 24}px)`,
            }}
          >
            <Icon name={p.icon} size={24} color={C.primaryLight} />
            <span>{p.title}</span>
          </div>
        );
      })}
    </div>
  );

  if (isVertical) {
    // 竖屏：文案在上，三机错落扇形排布在下（中间主机显示安全中心，右侧显示外观换色）
    return (
      <Backdrop accent={C.cyan} sceneIndex={4} totalScenes={6} isVertical label="05 · SECURITY & PERSONALIZATION">
        <div style={{ position: 'absolute', left: 64, right: 64, top: 164 }}>{textCol}</div>
        <div style={{ position: 'absolute', left: 64, top: 510 }}>{pills}</div>

        <div style={{ position: 'absolute', left: 0, right: 0, top: 760, height: 1040 }}>
          {/* 左：自动锁定 C1 摘要卡页 */}
          <Phone
            src="shots/violet-08-autolock.webp"
            width={340}
            style={{
              position: 'absolute',
              left: 22,
              top: 110,
              zIndex: 1,
              transform: `perspective(1200px) rotateY(12deg) rotateZ(-7deg) translateY(${(1 - p1) * 100}px)`,
              opacity: p1,
            }}
            glowColor={C.blue}
          />
          {/* 右：外观五档色点页 */}
          <Phone
            src="shots/violet-09-appearance.webp"
            width={340}
            style={{
              position: 'absolute',
              left: 718,
              top: 110,
              zIndex: 1,
              transform: `perspective(1200px) rotateY(-12deg) rotateZ(7deg) translateY(${(1 - p3) * 100}px)`,
              opacity: p3,
            }}
            glowColor={C.primary}
          />
          {/* 中：密码安全中心（主角） */}
          <Phone
            src="shots/violet-07-security.webp"
            width={384}
            style={{
              position: 'absolute',
              left: 330,
              top: 18,
              zIndex: 3,
              transform: `translateY(${(1 - p2) * 110 + Math.sin(frame * 0.05) * 5}px)`,
              opacity: p2,
            }}
            glowColor={C.cyan}
          />
          {/* 顶部浮动提示胶囊 */}
          <div
            style={{
              position: 'absolute',
              left: 340,
              top: -26,
              zIndex: 5,
              display: 'flex',
              alignItems: 'center',
              gap: 8,
              padding: '10px 20px',
              borderRadius: 99,
              background: midSwitch ? 'rgba(52,211,153,0.92)' : 'rgba(139,92,246,0.92)',
              color: C.white,
              fontSize: 18,
              fontWeight: 800,
              boxShadow: '0 14px 32px rgba(0,0,0,0.45)',
            }}
          >
            <Icon name={midSwitch ? 'check' : 'spark'} size={20} color="#fff" />
            <span>{midSwitch ? '本地体检完成 · 隐私零上传' : '密码体检 · 风险一目了然'}</span>
          </div>
        </div>
      </Backdrop>
    );
  }

  // 横屏：左文案 + 右三机扇形
  return (
    <Backdrop accent={C.cyan} sceneIndex={4} totalScenes={6} isVertical={false} label="05 · SECURITY & PERSONALIZATION">
      <div style={{ position: 'absolute', left: 96, top: 150 }}>{textCol}</div>
      <div style={{ position: 'absolute', left: 96, top: 548 }}>{pills}</div>
      <div
        style={{
          position: 'absolute',
          left: 96,
          top: 680,
          display: 'flex',
          alignItems: 'center',
          gap: 10,
          padding: '12px 22px',
          borderRadius: 99,
          background: activeLock === 0 ? 'rgba(52,211,153,0.18)' : 'rgba(139,92,246,0.2)',
          border: `1px solid ${activeLock === 0 ? 'rgba(52,211,153,0.45)' : 'rgba(196,181,253,0.4)'}`,
          fontSize: 20,
          fontWeight: 700,
          color: activeLock === 0 ? C.green : C.primaryLight,
          fontFamily: FONT_SANS,
        }}
      >
        <Icon name="fingerprint" size={24} color={activeLock === 0 ? C.green : C.primaryLight} />
        <span>生物识别解锁 · 永不档也能只锁界面不锁填充</span>
      </div>

      <div style={{ position: 'absolute', right: 60, top: 132, width: 1040, height: 860 }}>
        <Phone
          src="shots/violet-08-autolock.webp"
          width={314}
          style={{
            position: 'absolute',
            left: 0,
            top: 74,
            zIndex: 1,
            transform: `perspective(1200px) rotateY(14deg) rotateZ(-6deg) translateY(${(1 - p1) * 90}px)`,
            opacity: p1,
          }}
          glowColor={C.blue}
        />
        <Phone
          src="shots/violet-09-appearance.webp"
          width={314}
          style={{
            position: 'absolute',
            right: 0,
            top: 74,
            zIndex: 1,
            transform: `perspective(1200px) rotateY(-14deg) rotateZ(6deg) translateY(${(1 - p3) * 90}px)`,
            opacity: p3,
          }}
          glowColor={C.primary}
        />
        <Phone
          src="shots/violet-07-security.webp"
          width={346}
          style={{
            position: 'absolute',
            left: 345,
            top: 0,
            zIndex: 3,
            transform: `translateY(${(1 - p2) * 100 + Math.sin(frame * 0.05) * 5}px)`,
            opacity: p2,
          }}
          glowColor={C.cyan}
        />
      </div>
    </Backdrop>
  );
};
