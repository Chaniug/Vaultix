import React from 'react';
import { spring, useCurrentFrame, useVideoConfig } from 'remotion';
import { EN, GradientText, Icon, MaskUp, P, SANS, TagPill, WhiteCard, clamp, easeOut } from '../ui';
import { AbsoluteFill } from 'remotion';

/** 04 · 12–16s：纯墨黑快剪（每 0.5s 一拍一切，动词 + UI 碎片同步砸入） */
export const VerbsAct: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  const items = [
    { word: '秒切。', icon: 'folder', accent: '#22D3EE', sub: '原地抽屉 · 零跳页' },
    { word: '秒填。', icon: 'key', accent: '#60A5FA', sub: '域名匹配 · 即点即填' },
    { word: '秒开。', icon: 'bolt', accent: '#FF5A1F', sub: '326 ms 冷切实测' },
    { word: '不跳页。', icon: 'arrow', accent: '#22D3EE', sub: '不再清栈回列表' },
    { word: '零弹窗。', icon: 'check', accent: '#60A5FA', sub: '设置内嵌一次到位' },
    { word: '不等待。', icon: 'timer', accent: '#FF5A1F', sub: 'WAL 写入 103 ms 秒回' },
    { word: '零追踪。', icon: 'shield', accent: '#22D3EE', sub: '没有账号 · 没有后端' },
    { word: '不设限。', icon: 'globe', accent: '#60A5FA', sub: 'Bitwarden × KeePass' },
  ];
  const slot = Math.min(7, Math.floor(frame / 15));
  const sub = frame % 15;
  const it = items[slot];
  const s = spring({ frame: sub, fps, config: { damping: 16, stiffness: 230, mass: 0.6 } });

  return (
    <AbsoluteFill style={{ background: '#0B0E17', fontFamily: SANS, overflow: 'hidden' }}>
      {/* 低亮度强调色呼吸光（黑色舞台，绝不紫） */}
      <div
        style={{
          position: 'absolute',
          left: isVertical ? -120 : 100,
          top: isVertical ? 300 : 120,
          width: 900,
          height: 900,
          borderRadius: '50%',
          background: `radial-gradient(circle, ${it.accent}2E 0%, transparent 65%)`,
        }}
      />
      {/* 超大描边序号 */}
      <div
        style={{
          position: 'absolute',
          right: isVertical ? 36 : 90,
          top: isVertical ? 180 : 70,
          fontFamily: EN,
          fontWeight: 800,
          fontSize: isVertical ? 320 : 260,
          lineHeight: 1,
          color: 'transparent',
          WebkitTextStroke: '2px rgba(255,255,255,0.09)',
          letterSpacing: -12,
        }}
      >
        0{slot + 1}
      </div>

      {isVertical ? (
        <div style={{ position: 'absolute', left: 72, right: 72, top: 560 }}>
          <div
            style={{
              width: 104,
              height: 104,
              borderRadius: 28,
              background: `${it.accent}20`,
              border: `2px solid ${it.accent}66`,
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              marginBottom: 38,
              transform: `scale(${0.6 + 0.4 * s})`,
              boxShadow: `0 0 50px ${it.accent}30`,
            }}
          >
            <Icon name={it.icon} size={54} color={it.accent} />
          </div>
          <div style={{ transform: `translateX(${(1 - s) * 60}px) scale(${0.88 + 0.12 * s})`, opacity: clamp(s * 1.5), transformOrigin: '0% 50%' }}>
            <div style={{ fontSize: it.word.length >= 4 ? 138 : 174, fontWeight: 900, letterSpacing: -6, color: P.white, lineHeight: 1.12 }}>{it.word}</div>
          </div>
          <div style={{ marginTop: 40, display: 'flex', alignItems: 'center', gap: 16, opacity: clamp(sub / 4) }}>
            <div style={{ width: 16, height: 16, borderRadius: 4, background: it.accent }} />
            <div style={{ fontSize: 34, fontWeight: 700, color: it.accent, letterSpacing: 0.5 }}>{it.sub}</div>
          </div>
        </div>
      ) : (
        <div style={{ position: 'absolute', left: 120, top: 250, width: 1200 }}>
          <div
            style={{
              width: 86,
              height: 86,
              borderRadius: 24,
              background: `${it.accent}20`,
              border: `2px solid ${it.accent}66`,
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              marginBottom: 32,
              transform: `scale(${0.6 + 0.4 * s})`,
            }}
          >
            <Icon name={it.icon} size={44} color={it.accent} />
          </div>
          <div style={{ transform: `translateX(${(1 - s) * 60}px) scale(${0.9 + 0.1 * s})`, opacity: clamp(s * 1.5), transformOrigin: '0% 50%' }}>
            <div style={{ fontSize: it.word.length >= 4 ? 150 : 188, fontWeight: 900, letterSpacing: -6, color: P.white, lineHeight: 1.1 }}>{it.word}</div>
          </div>
          <div style={{ marginTop: 32, display: 'flex', alignItems: 'center', gap: 16, opacity: clamp(sub / 4) }}>
            <div style={{ width: 16, height: 16, borderRadius: 4, background: it.accent }} />
            <div style={{ fontSize: 32, fontWeight: 700, color: it.accent }}>{it.sub}</div>
          </div>
        </div>
      )}

      {/* 底部节拍刻度（8 格随切分点亮） */}
      <div style={{ position: 'absolute', left: isVertical ? 72 : 120, right: isVertical ? 72 : 120, bottom: isVertical ? 170 : 110, display: 'flex', gap: 14 }}>
        {items.map((x, i) => (
          <div key={i} style={{ flex: 1, height: 7, borderRadius: 99, background: i <= slot ? (i === slot ? x.accent : 'rgba(255,255,255,0.45)') : 'rgba(255,255,255,0.12)' }} />
        ))}
      </div>
      <div style={{ position: 'absolute', left: isVertical ? 72 : 120, top: isVertical ? 170 : 96, fontFamily: EN, fontSize: 20, letterSpacing: 4, color: 'rgba(255,255,255,0.42)', fontWeight: 700 }}>
        VAULTIX PERFORMANCE
      </div>
    </AbsoluteFill>
  );
};

/** 05 · 16–22s：浏览器窗口 3D 转正 + 自动填充破屏 + 打字机卡点 + TOTP 弹出 */
export const AutofillAct: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  // 关键帧对齐 timeline.json 的全局音效（local = global - 480）：
  // local 30 = pop 弹出候选；36..56 用户名打字；60 = 用户名绿勾；62..74 密码打字；72 = 密码绿勾；102 = TOTP pop
  const winIn = spring({ frame: frame - 2, fps, config: { damping: 17, stiffness: 130 } });
  const cardS = spring({ frame: frame - 30, fps, config: { damping: 14, stiffness: 175, mass: 0.75 } });
  const cardExit = clamp((frame - 56) / 14);
  const userCheck = spring({ frame: frame - 60, fps, config: { damping: 10, stiffness: 200 } });
  const passCheck = spring({ frame: frame - 72, fps, config: { damping: 10, stiffness: 200 } });
  const totpS = spring({ frame: frame - 102, fps, config: { damping: 13, stiffness: 160 } });
  const ringP = 1 - easeOut((frame - 110) / 70, 1) * 0.45;

  const userChars = 'demo@valkjin.top'.length;
  const userTyped = frame < 36 ? '' : frame >= 56 ? 'demo@valkjin.top' : 'demo@valkjin.top'.slice(0, Math.round(((frame - 36) / 20) * userChars));
  const passDotsCount = frame < 62 ? 0 : frame >= 74 ? 8 : Math.max(1, Math.round(((frame - 62) / 12) * 8));

  const browserW = isVertical ? 952 : 1100;
  const browserH = 610;

  const browserWindow = (
    <div
      style={{
        width: browserW,
        height: browserH,
        borderRadius: 32,
        background: P.white,
        border: '1.5px solid rgba(15,23,42,0.09)',
        boxShadow: '0 44px 90px -26px rgba(15,23,42,0.24), 0 18px 38px -20px rgba(37,99,235,0.16)',
        overflow: 'hidden',
        fontFamily: SANS,
        opacity: clamp(winIn * 1.4),
        transform: `perspective(1500px) rotateX(${(1 - winIn) * 16}deg) rotateY(${(1 - winIn) * -14}deg) translateY(${(1 - winIn) * 70}px)`,
        position: 'relative',
      }}
    >
      {/* 窗口标题栏 */}
      <div style={{ height: 74, background: '#F4F5F9', borderBottom: '1px solid rgba(15,23,42,0.06)', display: 'flex', alignItems: 'center', padding: '0 26px', gap: 20 }}>
        <div style={{ display: 'flex', gap: 8 }}>
          <div style={{ width: 14, height: 14, borderRadius: '50%', background: '#FB7185' }} />
          <div style={{ width: 14, height: 14, borderRadius: '50%', background: '#FBBF24' }} />
          <div style={{ width: 14, height: 14, borderRadius: '50%', background: '#34D399' }} />
        </div>
        <div
          style={{
            flex: 1,
            height: 44,
            borderRadius: 99,
            background: P.white,
            border: '1px solid rgba(15,23,42,0.07)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            gap: 8,
            fontFamily: EN,
            fontSize: 19,
            fontWeight: 600,
            color: P.ink2,
          }}
        >
          <Icon name="lock" size={17} color={P.green} />
          <span>github.com/login</span>
        </div>
      </div>

      {/* 表单主体 */}
      <div style={{ position: 'absolute', left: 0, right: 0, top: 104, display: 'flex', flexDirection: 'column', alignItems: 'center' }}>
        <div style={{ width: 56, height: 56, borderRadius: '50%', background: P.ink, color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center', fontFamily: EN, fontWeight: 800, fontSize: 30 }}>G</div>
        <div style={{ marginTop: 16, fontSize: 30, fontWeight: 900, color: P.ink }}>登录演示账号</div>

        {/* 用户名框 */}
        <div
          style={{
            marginTop: 28,
            width: browserW - (isVertical ? 120 : 220),
            height: 82,
            borderRadius: 18,
            background: '#F7F8FC',
            border: `2px solid ${userTyped ? P.cobalt : 'rgba(15,23,42,0.1)'}`,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            padding: '0 24px',
            boxSizing: 'border-box',
            boxShadow: userTyped && frame < 64 ? '0 0 0 6px rgba(37,99,235,0.1)' : 'none',
          }}
        >
          <span style={{ fontFamily: EN, fontSize: 25, fontWeight: 600, color: P.ink }}>
            {userTyped}
            {frame >= 36 && frame < 58 && frame % 10 < 6 ? <span style={{ color: P.cobalt }}>|</span> : null}
          </span>
          {userCheck > 0.01 ? <Icon name="check" size={30} color={P.green} strokeWidth={3} /> : null}
        </div>

        {/* 密码框 */}
        <div
          style={{
            marginTop: 18,
            width: browserW - (isVertical ? 120 : 220),
            height: 82,
            borderRadius: 18,
            background: '#F7F8FC',
            border: `2px solid ${passDotsCount ? P.cobalt : 'rgba(15,23,42,0.1)'}`,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            padding: '0 24px',
            boxSizing: 'border-box',
            boxShadow: passDotsCount && frame < 78 ? '0 0 0 6px rgba(37,99,235,0.1)' : 'none',
          }}
        >
          <span style={{ fontSize: passDotsCount ? 28 : 22, letterSpacing: passDotsCount ? 4 : 0, color: passDotsCount ? P.ink : '#9AA3B2', fontWeight: passDotsCount ? 400 : 600 }}>
            {passDotsCount ? '●'.repeat(passDotsCount) : '密码'}
          </span>
          {passCheck > 0.01 ? <Icon name="check" size={30} color={P.green} strokeWidth={3} /> : null}
        </div>

        {/* 次级「使用通行密钥登录」按钮：填满窗口节奏并引出下一段 Passkey */}
        <div
          style={{
            marginTop: 24,
            width: browserW - (isVertical ? 120 : 220),
            height: 70,
            borderRadius: 18,
            border: '2px solid rgba(15,23,42,0.11)',
            background: P.white,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            gap: 10,
            fontSize: 22,
            fontWeight: 800,
            color: P.ink2,
            boxSizing: 'border-box',
          }}
        >
          <Icon name="key" size={22} color={P.cobalt} />
          <span>使用通行密钥登录</span>
        </div>
      </div>

      {/* 自动填充下拉破屏卡（在输入框上方弹起，填完后向上缩小飞走） */}
      {frame >= 30 && cardExit < 1 ? (
        <WhiteCard
          accentGlow="rgba(37,99,235,0.25)"
          style={{
            position: 'absolute',
            left: 56,
            width: browserW - 112,
            top: 434,
            padding: '20px 26px',
            zIndex: 10,
            borderColor: `rgba(37,99,235,${0.5 * (1 - cardExit) + 0.2})`,
            opacity: (1 - cardExit) * clamp(cardS * 2),
            transform: `translateY(${(1 - cardS) * 50 - cardExit * 300}px) scale(${0.9 + 0.1 * cardS - cardExit * 0.35})`,
          }}
        >
          <div style={{ display: 'flex', alignItems: 'center', gap: 20 }}>
            <div style={{ width: 62, height: 62, borderRadius: '50%', background: P.ink, color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center', fontSize: 30, fontWeight: 800, fontFamily: EN }}>G</div>
            <div style={{ flex: 1 }}>
              <div style={{ fontFamily: EN, fontSize: 27, fontWeight: 800, color: P.ink }}>demo@valkjin.top</div>
              <div style={{ fontSize: 19, color: P.cobalt, fontWeight: 700, marginTop: 3 }}>Vaultix · 点击填充账号与密码</div>
            </div>
            <div style={{ width: 48, height: 48, borderRadius: 14, background: P.blueGrad, display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
              <Icon name="key" size={26} color="#fff" />
            </div>
          </div>
        </WhiteCard>
      ) : null}
    </div>
  );

  // TOTP 倒计时复制卡
  const totpW = isVertical ? 880 : 760;
  const r = 32;
  const circ = 2 * Math.PI * r;
  const totpCard = frame >= 102 ? (
    <WhiteCard
      accentGlow="rgba(6,182,212,0.24)"
      style={{
        width: totpW,
        padding: '24px 30px',
        display: 'flex',
        alignItems: 'center',
        gap: 24,
        opacity: clamp(totpS * 2),
        transform: `translateY(${(1 - totpS) * 70}px) scale(${0.88 + 0.12 * totpS})`,
      }}
    >
      <div style={{ position: 'relative', width: 84, height: 84, flexShrink: 0 }}>
        <svg width={84} height={84} style={{ transform: 'rotate(-90deg)' }}>
          <circle cx={42} cy={42} r={r} stroke="rgba(37,99,235,0.12)" strokeWidth={8} fill="none" />
          <circle cx={42} cy={42} r={r} stroke={P.cobalt} strokeWidth={8} strokeLinecap="round" strokeDasharray={circ} strokeDashoffset={circ * (1 - ringP)} fill="none" />
        </svg>
        <div style={{ position: 'absolute', inset: 0, display: 'flex', alignItems: 'center', justifyContent: 'center', fontFamily: EN, fontWeight: 800, fontSize: 22, color: P.cobalt }}>
          {Math.round(ringP * 30)}
        </div>
      </div>
      <div style={{ flex: 1 }}>
        <div style={{ fontSize: 20, fontWeight: 700, color: P.ink2, display: 'flex', alignItems: 'center', gap: 8 }}>
          <Icon name="copy" size={20} color={P.cobalt} />
          <span>已自动复制当前验证码</span>
        </div>
        <div style={{ fontFamily: EN, fontSize: isVertical ? 62 : 54, fontWeight: 800, letterSpacing: 6, color: P.ink, marginTop: 4 }}>482 913</div>
      </div>
      <div style={{ padding: '10px 18px', borderRadius: 99, background: 'rgba(16,185,129,0.12)', color: P.green, fontSize: 20, fontWeight: 800, flexShrink: 0 }}>✓ 已复制</div>
    </WhiteCard>
  ) : null;

  const featurePills = (
    <div style={{ display: 'flex', flexWrap: 'wrap', gap: 14, opacity: clamp((frame - 118) / 16) }}>
      {['域名智能匹配', '锁态引导解锁', '临期自动给新码'].map((t, i) => (
        <TagPill key={t} color={i === 1 ? P.cyan : P.cobalt} bg={P.white} style={{ fontSize: 20 }}>
          {t}
        </TagPill>
      ))}
    </div>
  );

  if (isVertical) {
    return (
      <div style={{ position: 'absolute', inset: 0, background: P.bg }}>
        <div style={{ position: 'absolute', inset: 0, background: 'radial-gradient(circle at 80% 20%, rgba(37,99,235,0.12), transparent 60%)' }} />
        <div style={{ position: 'absolute', left: 64, right: 64, top: 170 }}>
          <TagPill color={P.cobalt}>AUTOFILL · 自动填充</TagPill>
          <MaskUp frame={frame} delay={2} dur={18} style={{ marginTop: 20 }}>
            <div style={{ fontSize: 78, fontWeight: 900, letterSpacing: -3, color: P.ink }}>
              点一下，<GradientText grad={P.blueGrad}>全填好。</GradientText>
            </div>
          </MaskUp>
        </div>
        <div style={{ position: 'absolute', left: 64, top: 490 }}>{browserWindow}</div>
        <div style={{ position: 'absolute', left: 100, top: 1135, zIndex: 12 }}>{totpCard}</div>
        <div style={{ position: 'absolute', left: 64, top: 1370 }}>{featurePills}</div>
      </div>
    );
  }

  return (
    <div style={{ position: 'absolute', inset: 0, background: P.bg }}>
      <div style={{ position: 'absolute', inset: 0, background: 'radial-gradient(circle at 80% 30%, rgba(37,99,235,0.13), transparent 58%)' }} />
      <div style={{ position: 'absolute', left: 96, top: 180, width: 560 }}>
        <TagPill color={P.cobalt}>AUTOFILL · 自动填充</TagPill>
        <MaskUp frame={frame} delay={2} dur={18} style={{ marginTop: 22 }}>
          <div style={{ fontSize: 78, fontWeight: 900, letterSpacing: -3, lineHeight: 1.15, color: P.ink }}>
            点一下，<br /><GradientText grad={P.blueGrad}>全填好。</GradientText>
          </div>
        </MaskUp>
        <div style={{ marginTop: 26, fontSize: 25, color: P.ink2, lineHeight: 1.75 }}>
          App 与 Chrome / Edge 浏览器通吃。<br />
          填完密码，顺手帮你把验证码复制好。
        </div>
        <div style={{ marginTop: 36 }}>{featurePills}</div>
      </div>
      <div style={{ position: 'absolute', left: 700, top: 110 }}>{browserWindow}</div>
      <div style={{ position: 'absolute', left: 900, top: 680, zIndex: 12 }}>{totpCard}</div>
    </div>
  );
};

/** 06 · 22–26s：匹配剪辑（绿勾锚点原地变成指纹环）+ 描边生长 + 激光扫描 + 解锁冲击 */
export const PasskeyAct: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  const ringScale = spring({ frame, fps, config: { damping: 15, stiffness: 130 } });
  const morphP = easeOut(frame / 16, 3);
  const drawP = easeOut((frame - 8) / 42, 2);
  const unlockS = spring({ frame: frame - 75, fps, config: { damping: 12, stiffness: 175 } });
  const unlocked = frame >= 75;

  // 指纹线条 path 列表（SVG stroke-dashoffset 生长）
  const fpPaths = [
    'M -48 70 C -60 10, -45 -85, 0 -85 C 45 -85, 60 10, 48 70',
    'M -30 85 C -36 30, -36 -62, 0 -62 C 36 -62, 36 30, 30 85',
    'M -12 88 C -14 45, -14 -38, 0 -38 C 14 -38, 14 45, 12 88',
    'M -66 40 C -76 -40, -50 -108, 0 -108 C 50 -108, 76 -40, 66 40',
  ];

  return (
    <div style={{ position: 'absolute', inset: 0, background: P.white, fontFamily: SANS, overflow: 'hidden' }}>
      <div style={{ position: 'absolute', inset: 0, background: 'radial-gradient(circle at 50% 40%, rgba(6,182,212,0.16) 0%, rgba(37,99,235,0.07) 34%, rgba(255,255,255,0) 68%)' }} />

      {/* 顶部小胶囊 */}
      <div style={{ position: 'absolute', top: isVertical ? 150 : 84, left: 0, right: 0, display: 'flex', justifyContent: 'center', opacity: clamp(frame / 15) }}>
        <TagPill color={P.cobalt} bg="rgba(37,99,235,0.06)">PASSKEY · 通行密钥</TagPill>
      </div>

      {/* 中心匹配锚点圆环 */}
      <div
        style={{
          position: 'absolute',
          left: '50%',
          top: isVertical ? '42%' : '43%',
          transform: `translate(-50%, -50%) scale(${0.8 + 0.2 * ringScale + (unlocked ? unlockS * 0.05 : 0)})`,
          width: isVertical ? 420 : 340,
          height: isVertical ? 420 : 340,
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
        }}
      >
        {/* 同心扩散波纹 */}
        {[0, 1, 2].map((i) => {
          const local = (frame - i * 12 - 10) % 40;
          const p = local < 0 ? 0 : local / 40;
          return (
            <div
              key={i}
              style={{
                position: 'absolute',
                inset: -20,
                borderRadius: '50%',
                border: `2px solid ${unlocked ? 'rgba(16,185,129,' : 'rgba(37,99,235,'}${(1 - p) * 0.35})`,
                transform: `scale(${0.85 + p * 0.75})`,
              }}
            />
          );
        })}

        <div
          style={{
            width: '100%',
            height: '100%',
            borderRadius: '50%',
            background: P.white,
            border: `4px solid ${unlocked ? P.green : P.cobalt}`,
            boxShadow: `0 40px 90px -25px ${unlocked ? 'rgba(16,185,129,0.35)' : 'rgba(37,99,235,0.28)'}, inset 0 0 40px ${unlocked ? 'rgba(16,185,129,0.08)' : 'rgba(6,182,212,0.1)'}`,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            position: 'relative',
            overflow: 'hidden',
          }}
        >
          {/* 前 16 帧保留上个场景绿勾过渡，实现锚点匹配 */}
          <div style={{ position: 'absolute', opacity: 1 - morphP, transform: `scale(${1 - morphP * 0.25})` }}>
            <Icon name="check" size={130} color={P.green} strokeWidth={2.4} />
          </div>

          {/* 指纹 SVG（解锁后淡出，避免与对勾重叠） */}
          <svg width={220} height={220} viewBox="-120 -120 240 240" style={{ opacity: unlocked ? 0 : morphP, transform: `scale(${unlocked ? 1.15 : 1})` }}>
            {fpPaths.map((d, i) => (
              <path
                key={i}
                d={d}
                fill="none"
                stroke={unlocked ? P.green : P.ink}
                strokeWidth={7}
                strokeLinecap="round"
                strokeDasharray={320}
                strokeDashoffset={320 * (1 - drawP)}
              />
            ))}
          </svg>

          {/* 激光扫描光条 */}
          {!unlocked && frame >= 8 ? (
            <div
              style={{
                position: 'absolute',
                left: '8%',
                right: '8%',
                top: `${24 + ((Math.sin((frame - 8) * 0.16) + 1) / 2) * 52}%`,
                height: 4,
                borderRadius: 99,
                background: P.cyan,
                boxShadow: '0 0 24px #06B6D4, 0 0 48px #2563EB',
              }}
            />
          ) : null}

          {/* 解锁绿勾覆盖 */}
          {unlocked ? (
            <div style={{ position: 'absolute', transform: `scale(${unlockS})`, display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
              <Icon name="check" size={130} color={P.green} strokeWidth={3} />
            </div>
          ) : null}
        </div>
      </div>

      {/* 底部大字 */}
      <div style={{ position: 'absolute', left: 64, right: 64, top: isVertical ? '64%' : '73%', textAlign: 'center' }}>
        {unlocked ? (
          <MaskUp frame={frame} delay={75} dur={16}>
            <div style={{ fontSize: isVertical ? 66 : 56, fontWeight: 900, letterSpacing: -2.5, color: P.ink }}>
              轻触指纹，<GradientText grad={P.blueGrad}>无需密码。</GradientText>
            </div>
          </MaskUp>
        ) : (
          <div style={{ fontSize: isVertical ? 42 : 36, fontWeight: 700, color: P.ink2 }}>正在验证通行密钥…</div>
        )}
        <div style={{ marginTop: 24, fontSize: 23, color: P.muted, fontWeight: 600, letterSpacing: 2, opacity: clamp((frame - 78) / 16) }}>
          FIDO2 · WebAuthn · 支持跨设备通行
        </div>
      </div>
    </div>
  );
};
