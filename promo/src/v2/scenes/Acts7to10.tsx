import React from 'react';
import { spring, useCurrentFrame, useVideoConfig } from 'remotion';
import { EN, FoldedV, GradientText, Icon, MaskUp, P, SANS, ScrambleText, TagPill, TitaniumPhone, WhiteCard, clamp, easeOut } from '../ui';
import QR_MATRIX from '../../qr-matrix.json';

const QR_SIZE = QR_MATRIX.length;

/** 07 · 26–30s：验证码倒计时环 + 白色双机 + 金属银行卡破屏悬起 */
export const OtpWalletAct: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  // 对齐 foley pops: local 20 (global 800) 与 local 32 (global 812)
  const t1 = spring({ frame: frame - 20, fps, config: { damping: 13, stiffness: 165 } });
  const t2 = spring({ frame: frame - 32, fps, config: { damping: 12, stiffness: 155 } });
  const p1 = spring({ frame: frame - 2, fps, config: { damping: 16, stiffness: 120 } });
  const p2 = spring({ frame: frame - 8, fps, config: { damping: 16, stiffness: 120 } });

  const ringP = 0.78 - easeOut(frame / 115, 1) * 0.52;
  const r = 33;
  const circ = 2 * Math.PI * r;
  const flip = clamp((frame - 52) / 10);
  const digitsA = '522 439';
  const digitsB = '522 913';
  const shownDigits = flip >= 0.5 ? digitsB : digitsA;

  // 金属卡表面流光位置
  const sheenPos = ((frame * 3.2) % 160) - 30;

  const totpFloat = (
    <WhiteCard
      accentGlow="rgba(37,99,235,0.2)"
      style={{
        width: isVertical ? 952 : 640,
        padding: '20px 28px',
        display: 'flex',
        alignItems: 'center',
        gap: 24,
        opacity: clamp(t1 * 2),
        transform: `translateY(${(1 - t1) * 50}px) scale(${0.9 + 0.1 * t1})`,
      }}
    >
      <div style={{ position: 'relative', width: 86, height: 86, flexShrink: 0 }}>
        <svg width={86} height={86} style={{ transform: 'rotate(-90deg)' }}>
          <circle cx={43} cy={43} r={r} stroke="rgba(37,99,235,0.12)" strokeWidth={7} fill="none" />
          <circle cx={43} cy={43} r={r} stroke={ringP < 0.3 ? P.coral : P.cobalt} strokeWidth={7} strokeLinecap="round" strokeDasharray={circ} strokeDashoffset={circ * (1 - ringP)} fill="none" />
        </svg>
        <div style={{ position: 'absolute', inset: 0, display: 'flex', alignItems: 'center', justifyContent: 'center', fontFamily: EN, fontWeight: 800, fontSize: 22, color: ringP < 0.3 ? P.coral : P.cobalt }}>
          {Math.max(1, Math.round(ringP * 30))}
        </div>
      </div>
      <div style={{ flex: 1 }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <span style={{ fontSize: 21, fontWeight: 700, color: P.muted }}>GitHub · 动态验证码</span>
          <span style={{ fontSize: 17, fontWeight: 800, color: ringP < 0.3 ? P.coral : P.cobalt, background: ringP < 0.3 ? 'rgba(255,90,31,0.1)' : 'rgba(37,99,235,0.09)', padding: '4px 12px', borderRadius: 99 }}>临期给新码</span>
        </div>
        <div
          style={{
            fontFamily: EN,
            fontSize: isVertical ? 58 : 50,
            fontWeight: 800,
            letterSpacing: 5,
            color: P.ink,
            marginTop: 2,
            transform: `translateY(${flip > 0 && flip < 1 ? (0.5 - flip) * 60 : 0}px)`,
          }}
        >
          {shownDigits}
        </div>
      </div>
    </WhiteCard>
  );

  const bankCard = (
    <div
      style={{
        width: isVertical ? 560 : 490,
        height: isVertical ? 338 : 296,
        borderRadius: 30,
        padding: '30px 34px',
        boxSizing: 'border-box',
        background: 'linear-gradient(135deg, #be123c 0%, #881337 52%, #4c0519 100%)',
        boxShadow: '0 46px 90px -18px rgba(136,19,55,0.48), 0 20px 40px -18px rgba(15,23,42,0.35), inset 0 2px 1px rgba(255,255,255,0.28)',
        position: 'relative',
        overflow: 'hidden',
        color: '#fff',
        fontFamily: SANS,
        opacity: clamp(t2 * 2),
        transform: `perspective(1100px) rotateX(${(1 - t2) * 22 + 6}deg) rotateZ(${(1 - t2) * 10 - 5}deg) translateY(${(1 - t2) * 120}px) scale(${0.86 + 0.14 * t2})`,
      }}
    >
      {/* 斜向金属流光 */}
      <div
        style={{
          position: 'absolute',
          top: -80,
          bottom: -80,
          width: 140,
          left: `${sheenPos}%`,
          background: 'linear-gradient(90deg, transparent, rgba(255,255,255,0.22), transparent)',
          transform: 'rotate(25deg)',
        }}
      />
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', position: 'relative' }}>
        <div>
          <div style={{ fontSize: 22, fontWeight: 800, color: '#fff' }}>演示银行卡</div>
          <div style={{ fontSize: 16, color: 'rgba(255,255,255,0.72)', marginTop: 2 }}>Demo Bank · Platinum</div>
        </div>
        <div style={{ fontFamily: EN, fontWeight: 900, fontStyle: 'italic', fontSize: 28, letterSpacing: 1 }}>VISA</div>
      </div>
      {/* 芯片 */}
      <div style={{ marginTop: 24, width: 54, height: 40, borderRadius: 9, background: 'linear-gradient(135deg, #fde68a, #d97706)', position: 'relative' }} />
      <div style={{ marginTop: 18, fontFamily: EN, fontSize: isVertical ? 34 : 30, fontWeight: 700, letterSpacing: 6 }}>••••  ••••  ••••  1111</div>
      <div style={{ marginTop: 14, display: 'flex', justifyContent: 'space-between', fontSize: 15, color: 'rgba(255,255,255,0.8)', fontFamily: EN, letterSpacing: 1.5 }}>
        <span>DEMO USER</span>
        <span>12/29</span>
      </div>
    </div>
  );

  if (isVertical) {
    return (
      <div style={{ position: 'absolute', inset: 0, background: P.bg, overflow: 'hidden' }}>
        <div style={{ position: 'absolute', inset: 0, background: 'radial-gradient(circle at 85% 35%, rgba(236,72,153,0.1), transparent 55%), radial-gradient(circle at 10% 70%, rgba(37,99,235,0.12), transparent 58%)' }} />
        <div style={{ position: 'absolute', left: 64, right: 64, top: 126 }}>
          <TagPill color={P.rose} bg="rgba(236,72,153,0.08)">TOTP & WALLET · 验证器与卡包</TagPill>
          <MaskUp frame={frame} delay={2} dur={18} style={{ marginTop: 18 }}>
            <div style={{ fontSize: 68, fontWeight: 900, letterSpacing: -2.5, lineHeight: 1.16, color: P.ink }}>
              验证码倒计时，<GradientText grad={P.prism}>卡包随身带。</GradientText>
            </div>
          </MaskUp>
        </div>
        <div style={{ position: 'absolute', left: 64, top: 416 }}>{totpFloat}</div>

        <div style={{ position: 'absolute', left: 0, right: 0, top: 630, height: 1160 }}>
          <TitaniumPhone
            src="shots/white-04-wallet.webp"
            width={384}
            style={{
              position: 'absolute',
              right: 50,
              top: 70,
              transform: `perspective(1200px) rotateY(-9deg) translateY(${(1 - p2) * 110}px)`,
              opacity: p2,
            }}
            glowColor="rgba(236,72,153,0.16)"
          />
          <TitaniumPhone
            src="shots/white-03-totp.webp"
            width={404}
            style={{
              position: 'absolute',
              left: 44,
              top: 0,
              zIndex: 2,
              transform: `perspective(1200px) rotateY(9deg) translateY(${(1 - p1) * 110}px)`,
              opacity: p1,
            }}
            glowColor="rgba(37,99,235,0.2)"
          />
          <div style={{ position: 'absolute', left: 260, top: 780, zIndex: 12 }}>{bankCard}</div>
        </div>
      </div>
    );
  }

  return (
    <div style={{ position: 'absolute', inset: 0, background: P.bg, overflow: 'hidden' }}>
      <div style={{ position: 'absolute', inset: 0, background: 'radial-gradient(circle at 80% 35%, rgba(236,72,153,0.11), transparent 55%)' }} />
      <div style={{ position: 'absolute', left: 96, top: 140 }}>
        <TagPill color={P.rose} bg="rgba(236,72,153,0.08)">TOTP & WALLET · 验证器与卡包</TagPill>
        <MaskUp frame={frame} delay={2} dur={18} style={{ marginTop: 20 }}>
          <div style={{ fontSize: 64, fontWeight: 900, letterSpacing: -2.5, lineHeight: 1.16, color: P.ink }}>
            验证码倒计时，<br /><GradientText grad={P.prism}>卡包随身带。</GradientText>
          </div>
        </MaskUp>
      </div>
      <div style={{ position: 'absolute', left: 96, top: 470 }}>{totpFloat}</div>
      <div style={{ position: 'absolute', left: 96, top: 680, display: 'flex', gap: 12, fontSize: 22, color: P.ink2, fontWeight: 700 }}>
        <TagPill color={P.ink2} bg={P.white}>TOTP / HOTP</TagPill>
        <TagPill color={P.ink2} bg={P.white}>支付卡模板</TagPill>
      </div>

      <div style={{ position: 'absolute', right: 90, top: 100, width: 1020, height: 900 }}>
        <TitaniumPhone
          src="shots/white-04-wallet.webp"
          width={324}
          style={{ position: 'absolute', right: 20, top: 60, transform: `perspective(1200px) rotateY(-12deg) rotateZ(4deg) translateY(${(1 - p2) * 100}px)`, opacity: p2 }}
          glowColor="rgba(236,72,153,0.16)"
        />
        <TitaniumPhone
          src="shots/white-03-totp.webp"
          width={344}
          style={{ position: 'absolute', left: 80, top: 0, zIndex: 2, transform: `perspective(1200px) rotateY(10deg) rotateZ(-3deg) translateY(${(1 - p1) * 100}px)`, opacity: p1 }}
          glowColor="rgba(37,99,235,0.2)"
        />
        <div style={{ position: 'absolute', left: 270, top: 600, zIndex: 12 }}>{bankCard}</div>
      </div>
    </div>
  );
};

/** 08 · 30–34s：隐私体检逐条打勾（卡点 tick）+ 密文乱码解锁 */
export const SecurityAct: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  const p1 = spring({ frame: frame - 2, fps, config: { damping: 16, stiffness: 115 } });
  // 对齐 foley ticks 924/942/960/978（local 24 / 42 / 60 / 78）
  const items = [
    { title: '本地密码体检', sub: '弱密码与复用检测 · 不上传任何密码', delay: 24, color: P.cobalt },
    { title: 'HIBP 泄露排查', sub: '只发送哈希前 5 位 · 保护隐私', delay: 42, color: P.cyan },
    { title: '防截屏与定时清剪贴板', sub: '敏感信息不过夜', delay: 60, color: P.rose },
    { title: '生物识别与独立门禁', sub: '锁界面不锁填充 · 安心又顺手', delay: 78, color: P.green },
  ];

  const listBlock = (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 14, width: isVertical ? 568 : 600 }}>
      {items.map((it) => {
        const s = spring({ frame: frame - it.delay, fps, config: { damping: 13, stiffness: 180 } });
        const on = frame >= it.delay;
        return (
          <WhiteCard
            key={it.title}
            style={{
              padding: '18px 22px',
              display: 'flex',
              alignItems: 'center',
              gap: 16,
              borderColor: on ? `${it.color}40` : P.line,
              transform: `translateX(${(1 - s) * 40}px)`,
              opacity: on ? 1 : 0.35,
            }}
          >
            <div
              style={{
                width: 46,
                height: 46,
                borderRadius: '50%',
                background: on ? it.color : '#E5E7EB',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                flexShrink: 0,
                transform: `scale(${on ? 0.6 + 0.4 * s : 0.8})`,
              }}
            >
              <Icon name="check" size={26} color="#fff" strokeWidth={3} />
            </div>
            <div>
              <div style={{ fontSize: 23, fontWeight: 900, color: P.ink }}>{it.title}</div>
              <div style={{ fontSize: 16, color: P.muted, marginTop: 2 }}>{it.sub}</div>
            </div>
          </WhiteCard>
        );
      })}
    </div>
  );

  const hexText = 'AES-256-GCM · 密钥只在你的设备上';

  if (isVertical) {
    return (
      <div style={{ position: 'absolute', inset: 0, background: P.bg, overflow: 'hidden' }}>
        <div style={{ position: 'absolute', inset: 0, background: 'radial-gradient(circle at 15% 30%, rgba(37,99,235,0.1), transparent 58%)' }} />
        <div style={{ position: 'absolute', left: 64, right: 64, top: 126 }}>
          <TagPill color={P.green} bg="rgba(16,185,129,0.09)">PRIVACY FIRST · 隐私安全</TagPill>
          <MaskUp frame={frame} delay={2} dur={18} style={{ marginTop: 18 }}>
            <div style={{ fontSize: 72, fontWeight: 900, letterSpacing: -3, lineHeight: 1.16, color: P.ink }}>
              你的数据，<GradientText grad={P.blueGrad}>不经过我们。</GradientText>
            </div>
          </MaskUp>
          <div style={{ marginTop: 16, fontSize: 25, color: P.ink2, opacity: clamp((frame - 14) / 16) }}>
            没有账号体系，也没有我们的服务器。
          </div>
        </div>

        <div style={{ position: 'absolute', left: 36, top: 520 }}>
          <TitaniumPhone
            src="shots/white-07-security.webp"
            width={352}
            style={{ transform: `perspective(1200px) rotateY(10deg) translateY(${(1 - p1) * 80}px)`, opacity: p1 }}
          />
        </div>
        <div style={{ position: 'absolute', left: 446, top: 530 }}>{listBlock}</div>

        {/* 「0 台属于我们的服务器」大数字统计卡 */}
        <WhiteCard
          style={{
            position: 'absolute',
            left: 446,
            top: 1010,
            width: 568,
            padding: '24px 28px',
            display: 'flex',
            alignItems: 'center',
            gap: 22,
            opacity: clamp((frame - 82) / 14),
            transform: `translateY(${(1 - easeOut((frame - 82) / 18, 3)) * 30}px)`,
          }}
        >
          <div style={{ fontSize: 104, fontWeight: 900, lineHeight: 1, fontFamily: EN, color: P.cobalt, letterSpacing: -4 }}>0</div>
          <div>
            <div style={{ fontSize: 25, fontWeight: 900, color: P.ink }}>台属于我们的服务器</div>
            <div style={{ fontSize: 18, color: P.muted, marginTop: 6, fontWeight: 500 }}>不托管 · 不备份 · 不追踪</div>
          </div>
        </WhiteCard>

        {/* 密文乱码解锁条 */}
        <WhiteCard style={{ position: 'absolute', left: 64, right: 64, top: 1390, padding: '22px 28px', display: 'flex', alignItems: 'center', gap: 16 }}>
          <Icon name="lock" size={26} color={P.cobalt} />
          <div style={{ fontSize: 25, fontWeight: 800, color: P.ink, letterSpacing: 1 }}>
            <ScrambleText text={hexText} frame={frame} startFrame={34} durFrames={44} />
          </div>
        </WhiteCard>
      </div>
    );
  }

  return (
    <div style={{ position: 'absolute', inset: 0, background: P.bg, overflow: 'hidden' }}>
      <div style={{ position: 'absolute', left: 96, top: 130 }}>
        <TagPill color={P.green} bg="rgba(16,185,129,0.09)">PRIVACY FIRST · 隐私安全</TagPill>
        <MaskUp frame={frame} delay={2} dur={18} style={{ marginTop: 20 }}>
          <div style={{ fontSize: 66, fontWeight: 900, letterSpacing: -3, lineHeight: 1.15, color: P.ink }}>
            你的数据，<br /><GradientText grad={P.blueGrad}>不经过我们。</GradientText>
          </div>
        </MaskUp>
      </div>
      <div style={{ position: 'absolute', left: 96, top: 470 }}>{listBlock}</div>
      <WhiteCard style={{ position: 'absolute', left: 96, top: 860, width: 600, padding: '18px 24px', display: 'flex', alignItems: 'center', gap: 12 }}>
        <Icon name="lock" size={22} color={P.cobalt} />
        <div style={{ fontSize: 20, fontWeight: 800, color: P.ink }}>
          <ScrambleText text={hexText} frame={frame} startFrame={34} durFrames={44} />
        </div>
      </WhiteCard>

      <div style={{ position: 'absolute', right: 160, top: 120 }}>
        <TitaniumPhone
          src="shots/white-07-security.webp"
          width={372}
          style={{ transform: `perspective(1200px) rotateY(-10deg) translateY(${(1 - p1) * 80}px)`, opacity: p1 }}
        />
      </div>
    </div>
  );
};

/** 09 · 34–37s：五色点光标实点（卡点 tick），右侧实时 UI 预览与背景光晕同步换色 */
export const PaletteAct: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  // 切换帧对齐 foley ticks 1035/1050/1065/1080（local 15 / 30 / 45 / 60）
  const switchFrames = [0, 15, 30, 45, 60];
  let active = 0;
  switchFrames.forEach((sf, i) => {
    if (frame >= sf) active = i;
  });
  const lastSwitch = switchFrames[active];
  const s = spring({ frame: frame - lastSwitch, fps, config: { damping: 12, stiffness: 210 } });

  const palettes = [
    { name: '品牌蓝', c: '#2563EB', soft: 'rgba(37,99,235,0.14)' },
    { name: '松石青', c: '#0D9488', soft: 'rgba(13,148,136,0.14)' },
    { name: '石墨灰', c: '#475569', soft: 'rgba(71,85,105,0.14)' },
    { name: '靛蓝', c: '#4F46E5', soft: 'rgba(79,70,229,0.14)' },
    { name: '紫罗兰', c: '#7C3AED', soft: 'rgba(124,58,237,0.14)' },
  ];
  const cur = palettes[active];

  const livePreview = (
    <WhiteCard accentGlow={`${cur.c}26`} style={{ width: isVertical ? 556 : 600, padding: '28px 28px' }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <div style={{ fontSize: 24, fontWeight: 900, color: P.ink }}>实时主题预览</div>
        <div style={{ fontSize: 19, fontWeight: 800, color: cur.c, transform: `scale(${0.9 + 0.1 * s})` }}>{cur.name}</div>
      </div>
      <div style={{ marginTop: 22, padding: '18px 20px', borderRadius: 20, background: cur.soft, display: 'flex', alignItems: 'center', gap: 14 }}>
        <div style={{ width: 44, height: 44, borderRadius: 13, background: cur.c, display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
          <Icon name="shield" size={24} color="#fff" />
        </div>
        <div style={{ flex: 1 }}>
          <div style={{ height: 13, width: '62%', borderRadius: 8, background: P.ink, opacity: 0.85 }} />
          <div style={{ marginTop: 8, height: 9, width: '42%', borderRadius: 8, background: P.muted, opacity: 0.5 }} />
        </div>
        {/* 开关 */}
        <div style={{ width: 62, height: 34, borderRadius: 99, background: cur.c, padding: 4, boxSizing: 'border-box', display: 'flex', justifyContent: 'flex-end' }}>
          <div style={{ width: 26, height: 26, borderRadius: '50%', background: '#fff' }} />
        </div>
      </div>
      <div style={{ marginTop: 22, display: 'flex', gap: 12, alignItems: 'center' }}>
        <div style={{ flex: 1, padding: '14px 0', borderRadius: 99, background: cur.c, color: '#fff', textAlign: 'center', fontSize: 21, fontWeight: 800, transform: `scale(${0.94 + 0.06 * s})` }}>
          主按钮胶囊
        </div>
        <div style={{ padding: '14px 22px', borderRadius: 99, border: `2px solid ${cur.c}`, color: cur.c, fontSize: 20, fontWeight: 800 }}>
          次按钮
        </div>
      </div>
    </WhiteCard>
  );

  const swatchDock = (
    <WhiteCard style={{ width: isVertical ? 952 : 560, padding: isVertical ? '26px 34px' : '22px 26px' }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start' }}>
        {palettes.map((p, i) => {
          const on = i === active;
          const sz = isVertical ? 82 : 54;
          return (
            <div key={p.name} style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 12, position: 'relative' }}>
              <div
                style={{
                  width: sz,
                  height: sz,
                  borderRadius: '50%',
                  background: p.c,
                  transform: `scale(${on ? 1 + 0.14 * s : 0.86})`,
                  boxShadow: on ? `0 14px 30px -8px ${p.c}66, 0 0 0 4px #fff, 0 0 0 6px ${p.c}` : 'none',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                }}
              >
                {on ? <Icon name="check" size={isVertical ? 34 : 24} color="#fff" strokeWidth={3} /> : null}
              </div>
              <div style={{ fontSize: isVertical ? 21 : 16, fontWeight: on ? 900 : 600, color: on ? P.ink : P.muted }}>{p.name}</div>
            </div>
          );
        })}
      </div>
    </WhiteCard>
  );

  if (isVertical) {
    return (
      <div style={{ position: 'absolute', inset: 0, background: P.bg, overflow: 'hidden' }}>
        <div style={{ position: 'absolute', inset: 0, background: `radial-gradient(circle at 70% 35%, ${cur.soft}, transparent 62%)` }} />
        <div style={{ position: 'absolute', left: 64, right: 64, top: 132 }}>
          <TagPill color={cur.c} bg={P.white}>APPEARANCE · 主题个性化</TagPill>
          <MaskUp frame={frame} delay={2} dur={18} style={{ marginTop: 18 }}>
            <div style={{ fontSize: 74, fontWeight: 900, letterSpacing: -3, color: P.ink }}>
              五种性格，<span style={{ color: cur.c }}>一点即换。</span>
            </div>
          </MaskUp>
          <div style={{ marginTop: 14, fontSize: 25, color: P.ink2 }}>点一下色点直接换色，无需进弹窗、无需关动态取色。</div>
        </div>

        <div style={{ position: 'absolute', left: 44, top: 530 }}>
          <TitaniumPhone src="shots/white-09-appearance.webp" width={344} glowColor={`${cur.c}30`} />
        </div>
        <div style={{ position: 'absolute', left: 456, top: 590 }}>{livePreview}</div>
        <div style={{ position: 'absolute', left: 64, top: 1380 }}>{swatchDock}</div>
      </div>
    );
  }

  return (
    <div style={{ position: 'absolute', inset: 0, background: P.bg, overflow: 'hidden' }}>
      <div style={{ position: 'absolute', inset: 0, background: `radial-gradient(circle at 70% 35%, ${cur.soft}, transparent 62%)` }} />
      <div style={{ position: 'absolute', left: 96, top: 124, width: 560 }}>
        <TagPill color={cur.c} bg={P.white}>APPEARANCE · 主题个性化</TagPill>
        <MaskUp frame={frame} delay={2} dur={18} style={{ marginTop: 20 }}>
          <div style={{ fontSize: 66, fontWeight: 900, letterSpacing: -3, lineHeight: 1.16, color: P.ink }}>
            五种性格，<br /><span style={{ color: cur.c }}>一点即换。</span>
          </div>
        </MaskUp>
        <div style={{ marginTop: 22, fontSize: 22, color: P.ink2, lineHeight: 1.7 }}>
          五款精选预设色板，色点直选，立即生效。
        </div>
      </div>
      <div style={{ position: 'absolute', left: 96, top: 560 }}>{swatchDock}</div>

      <div style={{ position: 'absolute', left: 760, top: 110 }}>
        <TitaniumPhone src="shots/white-09-appearance.webp" width={344} glowColor={`${cur.c}30`} />
      </div>
      <div style={{ position: 'absolute', left: 1150, top: 290 }}>{livePreview}</div>
    </div>
  );
};

/** 10 · 37–40s：白昼棱镜收束 + 真二维码 CTA */
export const OutroAct: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  const logoS = spring({ frame, fps, config: { damping: 12, stiffness: 150 } });
  const ctaS = spring({ frame: frame - 30, fps, config: { damping: 14, stiffness: 160 } });
  const footS = clamp((frame - 44) / 18);

  return (
    <div style={{ position: 'absolute', inset: 0, background: '#FFFFFF', fontFamily: SANS, color: P.ink, overflow: 'hidden' }}>
      <div
        style={{
          position: 'absolute',
          left: '50%',
          top: '38%',
          width: isVertical ? 1150 : 1050,
          height: isVertical ? 1150 : 1050,
          transform: 'translate(-50%, -50%)',
          background: 'radial-gradient(circle, rgba(37,99,235,0.12) 0%, rgba(6,182,212,0.08) 35%, rgba(236,72,153,0.06) 55%, transparent 74%)',
          borderRadius: '50%',
        }}
      />
      <div style={{ position: 'absolute', inset: 0, display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', textAlign: 'center', paddingBottom: isVertical ? 20 : 8 }}>
        <div style={{ transform: `scale(${logoS})`, marginBottom: isVertical ? 16 : 8 }}>
          <FoldedV size={isVertical ? 142 : 104} light="#2563EB" shade="#06B6D4" glow={8} />
        </div>

        <MaskUp frame={frame} delay={4} dur={18}>
          <div style={{ fontFamily: EN, fontSize: isVertical ? 128 : 100, fontWeight: 800, letterSpacing: -5, lineHeight: 1.1, color: P.ink }}>Vaultix</div>
        </MaskUp>

        <MaskUp frame={frame} delay={14} dur={18} style={{ marginTop: isVertical ? 20 : 12 }}>
          <div style={{ fontSize: isVertical ? 40 : 34, fontWeight: 800, color: P.ink2, letterSpacing: 1 }}>把密码，<GradientText grad={P.blueGrad}>放回自己手里。</GradientText></div>
        </MaskUp>

        <WhiteCard
          style={{
            marginTop: isVertical ? 54 : 32,
            width: isVertical ? 880 : 920,
            padding: isVertical ? '28px 34px' : '22px 32px',
            display: 'flex',
            alignItems: 'center',
            gap: 30,
            textAlign: 'left',
            opacity: clamp(ctaS * 2),
            transform: `translateY(${(1 - ctaS) * 46}px) scale(${0.92 + 0.08 * ctaS})`,
            borderColor: 'rgba(37,99,235,0.2)',
          }}
        >
          {/* 真二维码（H 级纠错，中心嵌折纸 V） */}
          <div style={{ width: isVertical ? 158 : 124, height: isVertical ? 158 : 124, background: '#fff', padding: 4, flexShrink: 0, position: 'relative' }}>
            <svg viewBox={`-1 -1 ${QR_SIZE + 2} ${QR_SIZE + 2}`} width="100%" height="100%" shapeRendering="crispEdges">
              {QR_MATRIX.map((row, y) =>
                row.split('').map((cell, x) => {
                  const mid = Math.floor(QR_SIZE / 2);
                  const centerClear = Math.abs(x - mid) <= 3 && Math.abs(y - mid) <= 3;
                  return cell === '1' && !centerClear ? <rect key={`${x}-${y}`} x={x} y={y} width={1} height={1} fill="#0B1220" /> : null;
                }),
              )}
            </svg>
            <div style={{ position: 'absolute', inset: 0, display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
              <FoldedV size={isVertical ? 32 : 25} light="#2563EB" shade="#06B6D4" glow={0} />
            </div>
          </div>

          <div style={{ flex: 1, display: 'flex', flexDirection: 'column', gap: isVertical ? 10 : 7 }}>
            <div style={{ fontSize: isVertical ? 32 : 28, fontWeight: 900, color: P.ink }}>扫码或搜索 <span style={{ fontFamily: EN }}>Vaultix</span></div>
            <div style={{ fontFamily: EN, fontSize: isVertical ? 24 : 22, fontWeight: 700, color: P.cobalt }}>github.com/Chaniug/Vaultix</div>
            <div style={{ fontFamily: EN, fontSize: isVertical ? 21 : 19, fontWeight: 600, color: P.muted }}>vaultix.valkjin.top</div>
          </div>
        </WhiteCard>

        <div style={{ marginTop: isVertical ? 34 : 22, fontSize: 21, fontWeight: 700, color: P.green, opacity: footS, letterSpacing: 1 }}>
          ✓ GPL-3.0 开源 · 无广告 · 你的数据只属于你
        </div>
      </div>
    </div>
  );
};
