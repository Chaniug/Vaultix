import React from 'react';
import { interpolate, spring, useCurrentFrame, useVideoConfig } from 'remotion';
import { Backdrop, BadgePill, Icon, Phone, RevealLines } from '../components';
import { C, FONT_EN, FONT_SANS } from '../theme';

/** 密码自动填充 + TOTP 复制 + 通行密钥 Passkey 全矢量动画样机（零真实账号/密钥上屏） */
export const Scene3Autofill: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  const pw = isVertical ? 430 : 362;
  const sw = pw * 0.95; // 屏内可用宽度
  const u = sw / 360; // 以 360 设计宽度为基准的缩放因子

  const phoneS = spring({ frame: frame - 3, fps, config: { damping: 15, stiffness: 110 } });
  const dropS = spring({ frame: frame - 12, fps, config: { damping: 14, stiffness: 150 } });
  const dropOpacity = interpolate(frame, [42, 50], [1, 0], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });
  const filledUser = spring({ frame: frame - 32, fps, config: { damping: 15, stiffness: 160 } });
  const filledPass = spring({ frame: frame - 40, fps, config: { damping: 15, stiffness: 160 } });
  const okS = spring({ frame: frame - 50, fps, config: { damping: 13, stiffness: 150 } });
  const toastS = spring({ frame: frame - 64, fps, config: { damping: 14, stiffness: 130 } });
  const toastOpacity = interpolate(frame, [96, 106], [1, 0], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });

  // Passkey 段（f >= 104）在屏内交叉淡入
  const pkS = spring({ frame: frame - 104, fps, config: { damping: 16, stiffness: 120 } });
  const passStageOpacity = interpolate(frame, [104, 118], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });
  const doneS = spring({ frame: frame - 146, fps, config: { damping: 13, stiffness: 150 } });

  const activeChip = frame < 62 ? 0 : frame < 104 ? 1 : 2;

  const textCol = (
    <div style={{ display: 'flex', flexDirection: 'column', gap: isVertical ? 13 : 20, maxWidth: isVertical ? 952 : 680 }}>
      <div>
        <BadgePill>AUTOFILL & PASSKEY · 自动填充</BadgePill>
      </div>
      <RevealLines
        delay={3}
        fontSize={isVertical ? 58 : 58}
        lines={[
          <span>点一下输入框，</span>,
          <span style={{ color: C.primaryLight }}>剩下交给它。</span>,
        ]}
      />
      <div style={{ fontSize: isVertical ? 22 : 25, lineHeight: 1.55, color: C.muted, fontWeight: 500 }}>
        密码填充、TOTP 验证码自动复制与通行密钥 Passkey，覆盖 App 与浏览器。
      </div>
      <div style={{ display: 'flex', flexDirection: 'column', gap: isVertical ? 10 : 13, marginTop: 2 }}>
        {[
          { icon: 'key', title: '系统自动填充', sub: '域名智能匹配 · 锁态引导解锁' },
          { icon: 'timer', title: 'TOTP 自动复制与临期新码', sub: '填完顺手复制 · 快过期自动给下一串' },
          { icon: 'fingerprint', title: '通行密钥 Passkey', sub: '指纹轻触即登录 · 无需记密码' },
        ].map((it, i) => {
          const on = activeChip === i;
          const s = spring({ frame: frame - (14 + i * 8), fps, config: { damping: 15, stiffness: 130 } });
          return (
            <div
              key={it.title}
              style={{
                display: 'flex',
                alignItems: 'center',
                gap: 16,
                padding: isVertical ? '11px 18px' : '14px 20px',
                borderRadius: 22,
                background: on ? 'rgba(139,92,246,0.28)' : 'rgba(255,255,255,0.045)',
                border: `1.5px solid ${on ? 'rgba(196,181,253,0.55)' : 'rgba(255,255,255,0.08)'}`,
                opacity: s,
                transform: `translateX(${(1 - s) * -30}px)`,
              }}
            >
              <Icon name={it.icon} size={isVertical ? 26 : 30} color={on ? C.primaryLight : C.muted} />
              <div>
                <div style={{ fontSize: isVertical ? 22 : 24, fontWeight: 700, color: on ? C.white : C.text }}>{it.title}</div>
                <div style={{ fontSize: isVertical ? 17 : 19, color: C.muted }}>{it.sub}</div>
              </div>
            </div>
          );
        })}
      </div>
    </div>
  );

  const phoneVisual = (
    <Phone
      width={pw}
      glowColor={activeChip === 2 ? C.cyan : C.primary}
      style={{
        opacity: phoneS,
        transform: `translateY(${(1 - phoneS) * 80 + Math.sin(frame * 0.045) * 6}px)`,
      }}
    >
      {/* 屏幕内模拟网页登录界面 */}
      <div style={{ position: 'absolute', inset: 0, background: '#0d101a', fontFamily: FONT_SANS, overflow: 'hidden' }}>
        {/* 浏览器地址栏 */}
        <div
          style={{
            position: 'absolute',
            top: 58 * u,
            left: 22 * u,
            right: 22 * u,
            height: 40 * u,
            borderRadius: 20 * u,
            background: 'rgba(255,255,255,0.08)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            gap: 8 * u,
            fontSize: 16 * u,
            color: C.muted,
          }}
        >
          <Icon name="lock" size={15 * u} color={C.green} />
          <span style={{ fontFamily: FONT_EN }}>github.com</span>
        </div>

        {/* 阶段一/二：自动填充表单 */}
        <div style={{ position: 'absolute', inset: 0, opacity: 1 - passStageOpacity }}>
          <div style={{ marginTop: 140 * u, textAlign: 'center', fontSize: 30 * u, fontWeight: 800, color: C.white }}>登录账号</div>
          <div style={{ marginTop: 10 * u, textAlign: 'center', fontSize: 17 * u, color: C.muted }}>欢迎使用演示登录页</div>

          {/* 账号输入框 */}
          <div
            style={{
              margin: `${44 * u}px ${26 * u}px 0`,
              height: 62 * u,
              borderRadius: 16 * u,
              border: `2px solid ${frame < 42 ? C.primaryLight : 'rgba(196,181,253,0.4)'}`,
              background: 'rgba(255,255,255,0.06)',
              display: 'flex',
              alignItems: 'center',
              padding: `0 ${20 * u}px`,
              fontSize: 19 * u,
              color: C.white,
              fontFamily: FONT_EN,
              justifyContent: 'space-between',
            }}
          >
            <span>{filledUser > 0.05 ? 'demo@valkjin.top' : ''}</span>
            {filledUser > 0.5 ? <Icon name="check" size={20 * u} color={C.green} /> : null}
          </div>

          {/* 密码输入框 */}
          <div
            style={{
              margin: `${18 * u}px ${26 * u}px 0`,
              height: 62 * u,
              borderRadius: 16 * u,
              border: `1.5px solid ${filledPass > 0.3 ? 'rgba(196,181,253,0.45)' : 'rgba(255,255,255,0.14)'}`,
              background: 'rgba(255,255,255,0.05)',
              display: 'flex',
              alignItems: 'center',
              padding: `0 ${20 * u}px`,
              fontSize: 22 * u,
              letterSpacing: 2 * u,
              color: C.white,
              justifyContent: 'space-between',
            }}
          >
            <span>{filledPass > 0.05 ? '●●●●●●●●' : ''}</span>
            {filledPass > 0.5 ? <Icon name="check" size={20 * u} color={C.green} /> : null}
          </div>

          {/* 模拟系统填充下拉卡片 */}
          {frame >= 12 && dropOpacity > 0 ? (
            <div
              style={{
                position: 'absolute',
                left: 26 * u,
                right: 26 * u,
                top: 272 * u,
                borderRadius: 22 * u,
                padding: `${18 * u}px ${20 * u}px`,
                background: 'linear-gradient(160deg, #f6f2ff, #e4dcff)',
                color: '#211942',
                boxShadow: '0 24px 60px rgba(0,0,0,0.55), 0 0 0 2px rgba(196,181,253,0.6)',
                opacity: dropOpacity * dropS,
                transform: `translateY(${(1 - dropS) * -22}px) scale(${0.94 + 0.06 * dropS + (frame > 24 && frame < 34 ? 0.025 : 0)})`,
              }}
            >
              <div style={{ display: 'flex', alignItems: 'center', gap: 14 * u }}>
                <div
                  style={{
                    width: 48 * u,
                    height: 48 * u,
                    borderRadius: '50%',
                    background: '#231942',
                    color: '#fff',
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    fontSize: 25 * u,
                    fontWeight: 800,
                  }}
                >
                  G
                </div>
                <div style={{ flex: 1 }}>
                  <div style={{ fontSize: 20 * u, fontWeight: 800, fontFamily: FONT_EN }}>demo@valkjin.top</div>
                  <div style={{ fontSize: 14 * u, color: '#5e4ba8', fontWeight: 600, marginTop: 2 * u }}>Vaultix · GitHub</div>
                </div>
                <Icon name="key" size={24 * u} color="#5b3ed6" />
              </div>
            </div>
          ) : null}

          {/* 已填充绿勾胶囊 */}
          {okS > 0.01 ? (
            <div
              style={{
                position: 'absolute',
                left: 26 * u,
                top: 392 * u,
                display: 'flex',
                alignItems: 'center',
                gap: 8 * u,
                background: 'rgba(52,211,153,0.18)',
                border: '1.5px solid rgba(52,211,153,0.45)',
                color: C.green,
                borderRadius: 99,
                padding: `${8 * u}px ${16 * u}px`,
                fontSize: 16 * u,
                fontWeight: 700,
                opacity: okS,
                transform: `scale(${0.8 + 0.2 * okS})`,
              }}
            >
              <Icon name="check" size={18 * u} color={C.green} />
              <span>已安全填充账号与密码</span>
            </div>
          ) : null}

          {/* TOTP 复制提示 */}
          {toastS > 0.01 && toastOpacity > 0 ? (
            <div
              style={{
                position: 'absolute',
                left: 26 * u,
                right: 26 * u,
                top: 480 * u,
                borderRadius: 22 * u,
                padding: `${18 * u}px ${20 * u}px`,
                background: 'rgba(139,92,246,0.26)',
                border: '1.5px solid rgba(196,181,253,0.45)',
                backdropFilter: 'blur(10px)',
                opacity: toastOpacity * toastS,
                transform: `translateY(${(1 - toastS) * 40}px)`,
              }}
            >
              <div style={{ display: 'flex', alignItems: 'center', gap: 10 * u, color: C.primaryLight, fontSize: 16 * u, fontWeight: 700 }}>
                <Icon name="timer" size={20 * u} color={C.primaryLight} />
                <span>已自动复制当前验证码</span>
              </div>
              <div
                style={{
                  marginTop: 10 * u,
                  fontSize: 36 * u,
                  fontWeight: 800,
                  fontFamily: FONT_EN,
                  letterSpacing: 4 * u,
                  color: C.white,
                }}
              >
                482 913
              </div>
            </div>
          ) : null}
        </div>

        {/* 阶段三：Passkey 通行密钥面板 */}
        <div style={{ position: 'absolute', inset: 0, opacity: passStageOpacity, background: '#101424' }}>
          <div style={{ position: 'absolute', top: 126 * u, left: 0, right: 0, textAlign: 'center', fontSize: 27 * u, fontWeight: 800 }}>
            使用通行密钥登录
          </div>
          <div style={{ position: 'absolute', top: 168 * u, left: 0, right: 0, textAlign: 'center', fontSize: 17 * u, color: C.muted }}>
            github.com · 已安全匹配
          </div>

          {/* 发光指纹环 */}
          <div
            style={{
              position: 'absolute',
              top: 240 * u,
              left: '50%',
              transform: `translateX(-50%) scale(${0.85 + 0.15 * pkS})`,
              width: 190 * u,
              height: 190 * u,
              borderRadius: '50%',
              background: `radial-gradient(circle, rgba(61,218,215,${0.2 + doneS * 0.2}) 0%, rgba(139,92,246,0.14) 55%, transparent 75%)`,
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
            }}
          >
            <div
              style={{
                width: 144 * u,
                height: 144 * u,
                borderRadius: '50%',
                border: `2.5px solid ${doneS > 0.5 ? C.green : C.primaryLight}`,
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                background: doneS > 0.5 ? 'rgba(52,211,153,0.14)' : 'rgba(139,92,246,0.12)',
              }}
            >
              <Icon name={doneS > 0.5 ? 'check' : 'fingerprint'} size={78 * u} color={doneS > 0.5 ? C.green : C.primaryLight} strokeWidth={1.8} />
            </div>
          </div>

          {/* 扫描光线（完成前循环上下扫动） */}
          {doneS < 0.5 && pkS > 0.5 ? (
            <div
              style={{
                position: 'absolute',
                left: '50%',
                transform: 'translateX(-50%)',
                top: (285 + ((Math.sin(frame * 0.14) + 1) / 2) * 98) * u,
                width: 120 * u,
                height: 3 * u,
                borderRadius: 3,
                background: C.cyan,
                boxShadow: '0 0 16px #3ddad7',
              }}
            />
          ) : null}

          <div style={{ position: 'absolute', top: 466 * u, left: 26 * u, right: 26 * u, textAlign: 'center', fontSize: 19 * u, fontWeight: 700, color: doneS > 0.5 ? C.green : C.text }}>
            {doneS > 0.5 ? '已通过指纹验证 · 登录成功' : '轻触指纹，瞬间通行'}
          </div>
          <div
            style={{
              position: 'absolute',
              bottom: 52 * u,
              left: 26 * u,
              right: 26 * u,
              height: 58 * u,
              borderRadius: 29 * u,
              background: doneS > 0.5 ? 'rgba(52,211,153,0.25)' : C.primaryDeep,
              color: C.white,
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              fontSize: 19 * u,
              fontWeight: 700,
            }}
          >
            {doneS > 0.5 ? '✓ 通行密钥已验证' : '使用指纹继续'}
          </div>
        </div>
      </div>
    </Phone>
  );

  if (isVertical) {
    return (
      <Backdrop accent={C.primary} sceneIndex={2} totalScenes={6} isVertical label="03 · AUTOFILL, TOTP & PASSKEY">
        <div style={{ position: 'absolute', left: 64, right: 64, top: 164 }}>{textCol}</div>
        <div style={{ position: 'absolute', left: 0, right: 0, top: 792, display: 'flex', justifyContent: 'center' }}>
          {phoneVisual}
        </div>
      </Backdrop>
    );
  }

  return (
    <Backdrop accent={C.primary} sceneIndex={2} totalScenes={6} isVertical={false} label="03 · AUTOFILL, TOTP & PASSKEY">
      <div style={{ position: 'absolute', left: 110, top: 132 }}>{textCol}</div>
      <div style={{ position: 'absolute', right: 160, top: 108 }}>{phoneVisual}</div>
    </Backdrop>
  );
};
