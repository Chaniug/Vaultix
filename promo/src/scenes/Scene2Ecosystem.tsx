import React from 'react';
import { interpolate, spring, useCurrentFrame, useVideoConfig } from 'remotion';
import { Backdrop, BadgePill, Icon, Phone, RevealLines } from '../components';
import { C, FONT_EN, FONT_SANS } from '../theme';

export const Scene2Ecosystem: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  const phoneS = spring({ frame: frame - 4, fps, config: { damping: 15, stiffness: 105 } });
  const sheetS = spring({ frame: frame - 16, fps, config: { damping: 15, stiffness: 110 } });
  const floatY = Math.sin((frame / fps) * 2.1) * 7;

  // 模拟抽屉中选中态切换（第一行 -> 第二行 -> 第三行）
  const activeIdx = frame < 62 ? 0 : frame < 114 ? 1 : 2;
  const pulseScale = 1 + Math.sin(frame * 0.22) * 0.008;

  const pw = isVertical ? 390 : 336;
  const rows = [
    { name: 'Bitwarden 云端', sub: '已解锁 · 实时同步', icon: 'cloud' },
    { name: '演示库 Vaultix-Demo', sub: 'KDBX 本地文件 · 秒开', icon: 'folder' },
    { name: '本地 KeePass 文件', sub: '离线安全存储', icon: 'lock' },
  ];

  const textCol = (
    <div style={{ display: 'flex', flexDirection: 'column', gap: isVertical ? 20 : 20, maxWidth: isVertical ? 952 : 660 }}>
      <div>
        <BadgePill>DUAL ECOSYSTEM · 双生态</BadgePill>
      </div>
      <RevealLines
        delay={4}
        fontSize={isVertical ? 64 : 58}
        lines={[
          <span>云端与本地，</span>,
          <span style={{ color: C.primaryLight }}>不必二选一。</span>,
        ]}
      />
      <div style={{ fontSize: 25, lineHeight: 1.65, color: C.muted, fontWeight: 500, maxWidth: isVertical ? 880 : 600 }}>
        Bitwarden / Vaultwarden 与 KeePass KDBX 4 共用同一套界面与自动填充引擎。
        原地切库，不跳页、不清栈；设默认也不会切乱当前浏览。
      </div>
      <div style={{ display: 'flex', flexDirection: 'column', gap: 14, marginTop: 4 }}>
        {[
          { icon: 'cloud', t: 'Bitwarden / Vaultwarden', s: '官方新版 API · 自建服务器友好' },
          { icon: 'bolt', t: 'KDBX 本地优先写回', s: '加密 WAL 秒回列表 · 后台合并上传' },
          { icon: 'folder', t: 'OneDrive / WebDAV 原生网盘源', s: '条件写保护 · 防覆盖冲突' },
        ].map((it, i) => {
          const s = spring({ frame: frame - (22 + i * 10), fps, config: { damping: 15, stiffness: 130 } });
          return (
            <div
              key={it.t}
              style={{
                display: 'flex',
                alignItems: 'center',
                gap: 16,
                opacity: s,
                transform: `translateX(${(1 - s) * -28}px)`,
              }}
            >
              <div style={{ width: 42, height: 42, borderRadius: 12, background: 'rgba(139,92,246,0.2)', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
                <Icon name={it.icon} size={24} color={C.primaryLight} />
              </div>
              <div>
                <div style={{ fontSize: 23, fontWeight: 700 }}>{it.t}</div>
                <div style={{ fontSize: 19, color: C.muted }}>{it.s}</div>
              </div>
            </div>
          );
        })}
      </div>
    </div>
  );

  // 矢量「切换密码库」浮层卡片（干净演示数据，无私有库名）
  const switchCardW = isVertical ? 520 : 500;
  const switchCard = (
    <div
      style={{
        width: switchCardW,
        borderRadius: 30,
        padding: '26px 24px 22px',
        background: 'linear-gradient(165deg, rgba(38,34,66,0.96), rgba(19,20,36,0.97))',
        border: '1.5px solid rgba(196,181,253,0.32)',
        boxShadow: '0 34px 80px rgba(4,5,14,0.72), 0 0 50px rgba(139,92,246,0.24)',
        fontFamily: FONT_SANS,
      }}
    >
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 18 }}>
        <div style={{ fontSize: 25, fontWeight: 800, letterSpacing: -0.4 }}>切换密码库</div>
        <div style={{ fontSize: 16, fontWeight: 700, color: C.primaryLight, background: 'rgba(139,92,246,0.2)', padding: '6px 12px', borderRadius: 99 }}>
          原地抽屉
        </div>
      </div>
      <div style={{ display: 'flex', flexDirection: 'column', gap: 11 }}>
        {rows.map((r, i) => {
          const isOn = i === activeIdx;
          return (
            <div
              key={r.name}
              style={{
                display: 'flex',
                alignItems: 'center',
                gap: 14,
                padding: '14px 16px',
                borderRadius: 20,
                background: isOn ? 'rgba(139,92,246,0.28)' : 'rgba(255,255,255,0.05)',
                border: `1.5px solid ${isOn ? 'rgba(196,181,253,0.55)' : 'transparent'}`,
                transition: 'none',
              }}
            >
              <Icon name={r.icon} size={26} color={isOn ? C.primaryLight : C.muted} />
              <div style={{ flex: 1 }}>
                <div style={{ fontSize: 21, fontWeight: 700, color: isOn ? C.white : C.text }}>{r.name}</div>
                <div style={{ fontSize: 15, color: isOn ? C.primaryLight : C.muted }}>{r.sub}</div>
              </div>
              {i === 1 ? (
                <div style={{ fontSize: 14, fontWeight: 700, color: C.amber }}>★ 默认</div>
              ) : isOn ? (
                <Icon name="check" size={22} color={C.green} />
              ) : null}
            </div>
          );
        })}
      </div>
      <div style={{ marginTop: 14, fontSize: 15, color: C.muted, lineHeight: 1.5 }}>
        点行立即切换 · 只改默认不会切走当前库
      </div>
    </div>
  );

  if (isVertical) {
    return (
      <Backdrop accent={C.blue} sceneIndex={1} totalScenes={6} isVertical label="02 · DUAL VAULTS & SYNC">
        <div style={{ position: 'absolute', left: 64, right: 64, top: 168 }}>{textCol}</div>
        <div
          style={{
            position: 'absolute',
            left: 64,
            right: 64,
            top: 810,
            height: 960,
            transform: `translateY(${(1 - phoneS) * 90}px)`,
            opacity: phoneS,
          }}
        >
          <Phone
            src="shots/violet-01-list.webp"
            width={pw}
            style={{
              position: 'absolute',
              left: 8,
              top: 24 + floatY,
              transform: 'perspective(1200px) rotateY(8deg) rotateX(3deg)',
            }}
            glowColor={C.blue}
          />
          <div
            style={{
              position: 'absolute',
              right: -6,
              top: 330,
              transform: `translateY(${floatY * 0.6}px) scale(${pulseScale})`,
              opacity: sheetS,
            }}
          >
            {switchCard}
          </div>
        </div>
      </Backdrop>
    );
  }

  return (
    <Backdrop accent={C.blue} sceneIndex={1} totalScenes={6} isVertical={false} label="02 · DUAL VAULTS & SYNC">
      <div style={{ position: 'absolute', left: 96, top: 130, width: 660 }}>{textCol}</div>
      <div
        style={{
          position: 'absolute',
          right: 70,
          top: 115,
          width: 960,
          height: 850,
          opacity: phoneS,
          transform: `translateY(${(1 - phoneS) * 70}px)`,
        }}
      >
        <Phone
          src="shots/violet-01-list.webp"
          width={pw}
          style={{
            position: 'absolute',
            left: 40,
            top: 14 + floatY,
            transform: 'perspective(1200px) rotateY(12deg)',
          }}
          glowColor={C.blue}
        />
        <div
          style={{
            position: 'absolute',
            right: 10,
            top: 230,
            opacity: sheetS,
            transform: `translateY(${(1 - sheetS) * 40 + floatY * 0.6}px)`,
          }}
        >
          {switchCard}
        </div>
      </div>
    </Backdrop>
  );
};
