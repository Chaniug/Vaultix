import React from 'react';
import { interpolate, spring, useCurrentFrame, useVideoConfig } from 'remotion';
import { DaylightStage, EN, FoldedV, GradientText, Icon, MaskUp, P, SANS, TagPill, TitaniumPhone, WhiteCard, clamp, easeOut } from '../ui';

/** 01 · 0–4s：大字快词（云端 / 本地 / 一个 App 全装下）→ 3.5s 收束成光线蓄力 */
export const HookAct: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  // 最后 0.53 秒真空静默段：所有字坍缩成一道棱镜光线
  if (frame >= 104) {
    const p = easeOut((frame - 104) / 14, 3);
    const w = interpolate(p, [0, 1], [isVertical ? 720 : 900, isVertical ? 150 : 220]);
    return (
      <DaylightStage bg={P.white} tintA="rgba(37,99,235,0.06)" tintB="rgba(236,72,153,0.06)">
        <div style={{ position: 'absolute', inset: 0, display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
          <div
            style={{
              width: w,
              height: 6,
              borderRadius: 99,
              background: P.prism,
              boxShadow: '0 0 60px rgba(6,182,212,0.7), 0 0 120px rgba(37,99,235,0.45)',
              transform: `scaleX(${0.6 + 0.4 * p})`,
            }}
          />
        </div>
      </DaylightStage>
    );
  }

  if (frame >= 60) {
    const s = spring({ frame: frame - 60, fps, config: { damping: 15, stiffness: 160 } });
    const subP = easeOut((frame - 68) / 18, 3);
    return (
      <DaylightStage bg={P.bgWarm} ghostWord="ONE APP" tintA="rgba(37,99,235,0.14)" tintB="rgba(236,72,153,0.12)">
        <div style={{ position: 'absolute', inset: 0, display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', fontFamily: SANS, textAlign: 'center' }}>
          <div style={{ transform: `scale(${0.82 + 0.18 * s}) translateY(${(1 - s) * 40}px)`, opacity: clamp((frame - 60) / 5) }}>
            <div style={{ fontSize: isVertical ? 118 : 100, fontWeight: 900, letterSpacing: -5, lineHeight: 1.14, color: P.ink }}>一个 App，</div>
            <div style={{ fontSize: isVertical ? 132 : 112, fontWeight: 900, letterSpacing: -5, lineHeight: 1.14, marginTop: 8 }}>
              <GradientText grad={P.prism}>全装下。</GradientText>
            </div>
          </div>
          <div style={{ marginTop: isVertical ? 48 : 34, fontSize: 28, fontWeight: 700, color: P.muted, opacity: subP, transform: `translateY(${(1 - subP) * 20}px)`, letterSpacing: 2 }}>
            Bitwarden <span style={{ color: P.cobalt }}>×</span> KeePass <span style={{ color: P.cyan }}>×</span> 你所有密码
          </div>
        </div>
      </DaylightStage>
    );
  }

  return (
    <DaylightStage bg={P.bgWarm} ghostWord="VAULTS" tintA="rgba(37,99,235,0.09)" tintB="rgba(6,182,212,0.10)">
      <div style={{ position: 'absolute', left: isVertical ? 90 : 200, right: isVertical ? 90 : 200, top: isVertical ? 600 : 290 }}>
        <MaskUp frame={frame} delay={0} dur={13}>
          <div style={{ fontSize: isVertical ? 196 : 164, fontWeight: 900, letterSpacing: -8, lineHeight: 1.12, color: P.ink }}>云端。</div>
        </MaskUp>
        <div style={{ height: isVertical ? 26 : 18 }} />
        {frame >= 30 ? (
          <MaskUp frame={frame} delay={30} dur={13}>
            <div style={{ fontSize: isVertical ? 196 : 164, fontWeight: 900, letterSpacing: -8, lineHeight: 1.12 }}>
              <GradientText grad={P.blueGrad}>本地。</GradientText>
            </div>
          </MaskUp>
        ) : null}
      </div>
      {/* 底部进度刻度条（随节拍推进） */}
      <div style={{ position: 'absolute', left: isVertical ? 90 : 200, bottom: isVertical ? 180 : 120, display: 'flex', gap: 12 }}>
        {[0, 1, 2].map((i) => {
          const on = (i === 0) || (i === 1 && frame >= 30);
          return <div key={i} style={{ width: i === 2 && frame >= 60 ? 120 : on ? 90 : 32, height: 6, borderRadius: 99, background: on ? P.cobalt : 'rgba(15,23,42,0.12)' }} />;
        })}
      </div>
    </DaylightStage>
  );
};

/** 02 · 4–8s：DROP！折纸 V 展开 + 字母 3D 翻牌 + 三生态来源胶囊 */
export const BrandAct: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  const vS = spring({ frame, fps, config: { damping: 11, stiffness: 115, mass: 0.9 } });
  const haloScale = interpolate(frame, [0, 50], [0.2, 1.9], { extrapolateRight: 'clamp' });
  const haloOpacity = interpolate(frame, [0, 45], [0.75, 0], { extrapolateRight: 'clamp' });
  const word = 'Vaultix'.split('');
  const sheenX = interpolate(frame, [30, 85], [-120, 130], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });

  return (
    <DaylightStage bg={P.white} tintA="rgba(37,99,235,0.13)" tintB="rgba(236,72,153,0.11)">
      {/* 扩散冲击光环 */}
      <div
        style={{
          position: 'absolute',
          left: '50%',
          top: '44%',
          width: isVertical ? 780 : 680,
          height: isVertical ? 780 : 680,
          transform: `translate(-50%, -50%) scale(${haloScale})`,
          borderRadius: '50%',
          border: '4px solid rgba(37,99,235,0.32)',
          opacity: haloOpacity,
          pointerEvents: 'none',
        }}
      />
      <div style={{ position: 'absolute', inset: 0, display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', textAlign: 'center', fontFamily: SANS, paddingBottom: isVertical ? 30 : 10 }}>
        <div style={{ transform: `scale(${vS})`, marginBottom: isVertical ? 20 : 12 }}>
          <FoldedV size={isVertical ? 224 : 164} light="#2563EB" shade="#06B6D4" glow={14} />
        </div>

        {/* 字母 3D 翻转 + 光泽扫过 */}
        <div style={{ perspective: 1200, position: 'relative' }}>
          <div
            style={{
              fontFamily: EN,
              fontWeight: 800,
              fontSize: isVertical ? 160 : 122,
              letterSpacing: -7,
              lineHeight: 1.12,
              backgroundImage: `linear-gradient(110deg, #0B1220 0%, #0B1220 ${sheenX - 18}%, #2563EB ${sheenX}%, #06B6D4 ${sheenX + 8}%, #0B1220 ${sheenX + 22}%)`,
              WebkitBackgroundClip: 'text',
              backgroundClip: 'text',
              WebkitTextFillColor: 'transparent',
              color: P.ink,
              display: 'flex',
            }}
          >
            {word.map((ch, i) => {
              const s = spring({ frame: frame - (8 + i * 4), fps, config: { damping: 13, stiffness: 150 } });
              return (
                <span key={i} style={{ display: 'inline-block', transform: `rotateX(${(1 - s) * -95}deg) translateY(${(1 - s) * 40}px)`, opacity: clamp(s * 1.4), transformOrigin: '50% 100%' }}>
                  {ch}
                </span>
              );
            })}
          </div>
        </div>

        <MaskUp frame={frame} delay={32} dur={20} style={{ marginTop: isVertical ? 26 : 16 }}>
          <div style={{ fontSize: isVertical ? 46 : 38, fontWeight: 700, color: P.ink2, letterSpacing: 0.5 }}>
            把密码，<span style={{ color: P.cobalt }}>放回自己手里。</span>
          </div>
        </MaskUp>

        <div style={{ marginTop: isVertical ? 56 : 38, display: 'flex', gap: 18, flexWrap: 'wrap', justifyContent: 'center', maxWidth: isVertical ? 920 : 1200 }}>
          {[
            { icon: 'cloud', label: 'Bitwarden / Vaultwarden', color: P.cobalt, delay: 46 },
            { icon: 'folder', label: 'KeePass KDBX 4', color: P.cyan, delay: 58 },
            { icon: 'globe', label: 'OneDrive · WebDAV', color: P.rose, delay: 70 },
          ].map((b) => {
            const s = spring({ frame: frame - b.delay, fps, config: { damping: 12, stiffness: 180, mass: 0.7 } });
            return (
              <div
                key={b.label}
                style={{
                  display: 'flex',
                  alignItems: 'center',
                  gap: 12,
                  padding: '16px 26px',
                  borderRadius: 99,
                  background: P.white,
                  border: '1.5px solid rgba(15,23,42,0.08)',
                  boxShadow: '0 18px 36px -18px rgba(15,23,42,0.18), inset 0 1.5px 0 #fff',
                  fontSize: isVertical ? 24 : 22,
                  fontWeight: 700,
                  color: P.ink,
                  opacity: clamp(s * 1.5),
                  transform: `scale(${0.75 + 0.25 * s}) translateY(${(1 - s) * 26}px)`,
                }}
              >
                <Icon name={b.icon} size={26} color={b.color} />
                <span>{b.label}</span>
              </div>
            );
          })}
        </div>

        <div style={{ marginTop: isVertical ? 42 : 28, opacity: clamp((frame - 78) / 18), fontSize: 18, fontWeight: 700, letterSpacing: 3, color: P.muted, fontFamily: EN }}>
          OPEN SOURCE · GPL-3.0 · ANDROID
        </div>
      </div>
    </DaylightStage>
  );
};

/** 03 · 8–12s：双源磁吸碰撞 → 合进手机 → 四张能力卡破屏浮出 */
export const EcosystemAct: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  const collideL = easeOut(frame / 42, 3);
  const collideR = easeOut(frame / 42, 3);
  const absorb = clamp((frame - 40) / 10);
  const phonePop = spring({ frame: frame - 43, fps, config: { damping: 11, stiffness: 160, mass: 0.8 } });
  const ringP = clamp((frame - 44) / 32);
  const scrollY = 0;

  const sourceCards = (
    <>
      {/* 左源卡：Bitwarden */}
      {absorb < 1 ? (
        <WhiteCard
          style={{
            position: 'absolute',
            width: isVertical ? 360 : 340,
            padding: '22px 24px',
            zIndex: 3,
            left: isVertical ? 30 : 50,
            top: isVertical ? 760 : 150,
            transform: `translateX(${(1 - collideL) * -360}px) translateY(${absorb * (isVertical ? 170 : 240)}px) scale(${1 - absorb * 0.45})`,
            opacity: 1 - absorb,
            borderColor: 'rgba(37,99,235,0.28)',
          }}
        >
          <div style={{ display: 'flex', alignItems: 'center', gap: 14 }}>
            <div style={{ width: 52, height: 52, borderRadius: 16, background: 'rgba(37,99,235,0.12)', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
              <Icon name="cloud" size={28} color={P.cobalt} />
            </div>
            <div>
              <div style={{ fontSize: 24, fontWeight: 800, color: P.ink }}>Bitwarden</div>
              <div style={{ fontSize: 17, color: P.muted }}>云端 · Vaultwarden</div>
            </div>
          </div>
        </WhiteCard>
      ) : null}

      {/* 右源卡：KDBX */}
      {absorb < 1 ? (
        <WhiteCard
          style={{
            position: 'absolute',
            width: isVertical ? 360 : 340,
            padding: '22px 24px',
            zIndex: 3,
            right: isVertical ? 30 : undefined,
            left: isVertical ? undefined : 410,
            top: isVertical ? 1180 : 610,
            transform: `translateX(${(1 - collideR) * 360}px) translateY(${absorb * (isVertical ? -300 : -260)}px) scale(${1 - absorb * 0.45})`,
            opacity: 1 - absorb,
            borderColor: 'rgba(6,182,212,0.32)',
          }}
        >
          <div style={{ display: 'flex', alignItems: 'center', gap: 14 }}>
            <div style={{ width: 52, height: 52, borderRadius: 16, background: 'rgba(6,182,212,0.12)', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
              <Icon name="folder" size={28} color={P.cyan} />
            </div>
            <div>
              <div style={{ fontSize: 24, fontWeight: 800, color: P.ink }}>KeePass KDBX</div>
              <div style={{ fontSize: 17, color: P.muted }}>本地文件 · 网盘同步</div>
            </div>
          </div>
        </WhiteCard>
      ) : null}
    </>
  );

  const breakoutItems = isVertical
    ? [
        { title: '本地优先秒存', sub: '加密 WAL · 列表不等网', icon: 'bolt', color: P.cyan, x: 20, y: 170, delay: 54 },
        { title: '原生网盘源', sub: 'OneDrive · WebDAV', icon: 'cloud', color: P.cobalt, x: 712, y: 260, delay: 66 },
        { title: '智能防覆盖', sub: '条件写保护 · 不假冲突', icon: 'shield', color: P.green, x: 20, y: 760, delay: 78 },
        { title: '原地切库', sub: '不跳页 · 一秒切换', icon: 'folder', color: P.coral, x: 712, y: 850, delay: 90 },
      ]
    : [
        { title: '本地优先秒存', sub: '加密 WAL · 列表不等网', icon: 'bolt', color: P.cyan, x: 0, y: 100, delay: 54 },
        { title: '原生网盘源', sub: 'OneDrive · WebDAV', icon: 'cloud', color: P.cobalt, x: 670, y: 200, delay: 66 },
        { title: '智能防覆盖', sub: '条件写保护 · 不假冲突', icon: 'shield', color: P.green, x: 0, y: 560, delay: 78 },
        { title: '原地切库', sub: '不跳页 · 一秒切换', icon: 'folder', color: P.coral, x: 670, y: 660, delay: 90 },
      ];

  const phoneStage = (
    <div style={{ position: isVertical ? 'absolute' : 'relative', left: isVertical ? 0 : undefined, right: isVertical ? 0 : undefined, top: isVertical ? 590 : undefined, height: isVertical ? 1100 : 860 }}>
      {/* 碰撞冲击波 */}
      {ringP > 0 && ringP < 1 ? (
        <div
          style={{
            position: 'absolute',
            left: isVertical ? 540 : 300,
            top: isVertical ? 510 : 400,
            width: 460,
            height: 460,
            borderRadius: '50%',
            border: `5px solid rgba(6,182,212,${(1 - ringP) * 0.6})`,
            transform: `translate(-50%, -50%) scale(${0.4 + ringP * 1.6})`,
            pointerEvents: 'none',
          }}
        />
      ) : null}

      <TitaniumPhone
        src="shots/white-01-list.webp"
        width={isVertical ? 396 : 356}
        scrollY={scrollY}
        glowColor="rgba(6,182,212,0.22)"
        style={{
          position: 'absolute',
          left: isVertical ? 342 : 122,
          top: isVertical ? 30 : 10,
          zIndex: 2,
          transform: `scale(${0.88 + 0.12 * phonePop})`,
        }}
      />

      {/* 破屏浮出卡（在镜头推近中错落弹出，不原地呆住） */}
      <div style={{ position: 'absolute', inset: 0, pointerEvents: 'none', zIndex: 6 }}>
        {isVertical
          ? breakoutItems.map((b) => {
              const s = spring({ frame: frame - b.delay, fps, config: { damping: 13, stiffness: 170, mass: 0.75 } });
              const slideIn = easeOut((frame - b.delay) / 22, 3);
              return (
                <WhiteCard
                  key={b.title}
                  accentGlow={`${b.color}22`}
                  style={{
                    position: 'absolute',
                    left: b.x,
                    top: b.y + (1 - slideIn) * 36,
                    width: 348,
                    padding: '18px 20px',
                    opacity: clamp(s * 1.8),
                    transform: `scale(${0.82 + 0.18 * s})`,
                  }}
                >
                  <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
                    <div style={{ width: 46, height: 46, borderRadius: 14, background: `${b.color}16`, display: 'flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                      <Icon name={b.icon} size={24} color={b.color} />
                    </div>
                    <div>
                      <div style={{ fontSize: 23, fontWeight: 900, color: P.ink }}>{b.title}</div>
                      <div style={{ fontSize: 17, color: P.muted, marginTop: 3, fontWeight: 500 }}>{b.sub}</div>
                    </div>
                  </div>
                </WhiteCard>
              );
            })
          : null}
      </div>

      {/* 宽屏用独立排布避免内部宽 430 越界 */}
      {!isVertical
        ? breakoutItems.map((b) => {
            const s = spring({ frame: frame - b.delay, fps, config: { damping: 13, stiffness: 170, mass: 0.75 } });
            return (
              <WhiteCard
                key={b.title}
                accentGlow={`${b.color}22`}
                style={{
                  position: 'absolute',
                  left: b.x,
                  top: b.y,
                  width: 368,
                  padding: '18px 20px',
                  zIndex: 6,
                  opacity: clamp(s * 1.8),
                  transform: `scale(${0.82 + 0.18 * s})`,
                }}
              >
                <div style={{ display: 'flex', alignItems: 'center', gap: 14 }}>
                  <div style={{ width: 48, height: 48, borderRadius: 14, background: `${b.color}16`, display: 'flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                    <Icon name={b.icon} size={25} color={b.color} />
                  </div>
                  <div>
                    <div style={{ fontSize: 22, fontWeight: 900, color: P.ink }}>{b.title}</div>
                    <div style={{ fontSize: 16, color: P.muted, marginTop: 2 }}>{b.sub}</div>
                  </div>
                </div>
              </WhiteCard>
            );
          })
        : null}
      {sourceCards}
    </div>
  );

  if (isVertical) {
    return (
      <DaylightStage bg={P.bg} tintA="rgba(37,99,235,0.11)" tintB="rgba(6,182,212,0.11)">
        <div style={{ position: 'absolute', left: 64, right: 64, top: 128 }}>
          <TagPill color={P.cobalt}>DUAL ECOSYSTEM · 双生态</TagPill>
          <MaskUp frame={frame} delay={2} dur={18} style={{ marginTop: 20 }}>
            <div style={{ fontSize: 74, fontWeight: 900, letterSpacing: -3, lineHeight: 1.15, color: P.ink }}>
              云端与本地，<GradientText grad={P.blueGrad}>不分家。</GradientText>
            </div>
          </MaskUp>
          <div style={{ marginTop: 16, fontSize: 26, color: P.ink2, lineHeight: 1.6, opacity: clamp((frame - 14) / 16) }}>
            Bitwarden 云端库与 KeePass 本地库，共用同一套界面与填充引擎。
          </div>
        </div>
        {phoneStage}
      </DaylightStage>
    );
  }

  return (
    <DaylightStage bg={P.bg} tintA="rgba(37,99,235,0.11)" tintB="rgba(6,182,212,0.11)">
      <div style={{ position: 'absolute', left: 96, top: 190, width: 680 }}>
        <TagPill color={P.cobalt}>DUAL ECOSYSTEM · 双生态</TagPill>
        <MaskUp frame={frame} delay={2} dur={18} style={{ marginTop: 22 }}>
          <div style={{ fontSize: 70, fontWeight: 900, letterSpacing: -3, lineHeight: 1.16, color: P.ink }}>
            云端与本地，<br /><GradientText grad={P.blueGrad}>从此不分家。</GradientText>
          </div>
        </MaskUp>
        <div style={{ marginTop: 24, fontSize: 26, color: P.ink2, lineHeight: 1.7, opacity: clamp((frame - 14) / 16) }}>
          不是「兼容模式」，而是两套完整写路径在同一界面里协作。<br />
          列表、搜索、文件夹与自动填充，两边完全一致。
        </div>
      </div>
      <div style={{ position: 'absolute', right: 48, top: 130, width: 1000, height: 860 }}>
        <div style={{ position: 'relative', width: 1000, height: 860 }}>
          {frame < 52 ? sourceCards : null}
          <TitaniumPhone
            src="shots/white-01-list.webp"
            width={360}
            scrollY={scrollY}
            glowColor="rgba(6,182,212,0.22)"
            style={{
              position: 'absolute',
              left: 320,
              top: 10,
              zIndex: 2,
              transform: `scale(${0.88 + 0.12 * phonePop})`,
            }}
          />
          {breakoutItems.map((b) => {
            const s = spring({ frame: frame - b.delay, fps, config: { damping: 13, stiffness: 170, mass: 0.75 } });
            return (
              <WhiteCard
                key={b.title}
                accentGlow={`${b.color}22`}
                style={{
                  position: 'absolute',
                  left: b.x,
                  top: b.y,
                  width: 330,
                  padding: '18px 20px',
                  zIndex: 6,
                  opacity: clamp(s * 1.8),
                  transform: `scale(${0.82 + 0.18 * s})`,
                }}
              >
                <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
                  <div style={{ width: 44, height: 44, borderRadius: 13, background: `${b.color}16`, display: 'flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                    <Icon name={b.icon} size={23} color={b.color} />
                  </div>
                  <div>
                    <div style={{ fontSize: 21, fontWeight: 900, color: P.ink }}>{b.title}</div>
                    <div style={{ fontSize: 15, color: P.muted, marginTop: 2 }}>{b.sub}</div>
                  </div>
                </div>
              </WhiteCard>
            );
          })}
        </div>
      </div>
    </DaylightStage>
  );
};
