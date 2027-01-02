import React from 'react';
import { AbsoluteFill, Img, staticFile, useCurrentFrame } from 'remotion';
import TL from './timeline.json';
import {
  BrandV, CopyBadge, Device, DevBadge, Eyebrow, Headline, QR, Stage, Subline, TotpRing,
  clamp, easeIn, easeOut, easeInOut,
} from './ui';

type Shot = { src: string; zoom: number; focusY: number; ken: number };
type PaletteStop = { t: number; bg: string; bg2: string; tag: string; focusY?: number; src?: string };
type Card = { tag: string; src: string; color: string; focusY: number };
type Act = {
  id: string; start: number; dur: number; eyebrow: string; title: string[]; highlight: number;
  sub: string; bg: string; bg2: string; accent: string; ink: string; mode: 'light' | 'dark';
  shots?: Shot[]; palette?: PaletteStop[]; cards?: Card[];
};

const ACTS = TL.acts as Act[];
const byId = (id: string) => ACTS.find((a) => a.id === id)!;

/** 通用「左文右机」横版骨架：严格分区，文字与截图绝不重叠 */
const SplitWide: React.FC<{
  act: Act; shots: Shot[]; children?: React.ReactNode;
  textWidth?: number; deviceX?: number; deviceW?: number; deviceY?: number;
}> = ({ act, shots, children, textWidth = 880, deviceX = 1105, deviceW = 440, deviceY = 90 }) => (
  <AbsoluteFill>
    <div style={{ position: 'absolute', left: 124, top: 132, width: textWidth, display: 'flex', flexDirection: 'column', gap: 34 }}>
      <Eyebrow text={act.eyebrow} accent={act.accent} mode={act.mode} isVertical={false} />
      <Headline lines={act.title} highlight={act.highlight} accent={act.accent} mode={act.mode} size={112} />
      <div style={{ height: 3, width: 72, background: act.accent, opacity: 0.85 }} />
      <Subline text={act.sub} mode={act.mode} size={28} />
      {children}
    </div>
    {shots.map((s, i) => (
      <Device key={i} src={s.src} width={deviceW} zoom={s.zoom} focusY={s.focusY} ken={s.ken}
        accent={act.accent} delay={6 + i * 7}
        style={{ position: 'absolute', left: deviceX + i * 305, top: deviceY + i * 56, zIndex: 10 - i }} />
    ))}
  </AbsoluteFill>
);

/** 竖版骨架：标题在上、设备在下，重排而非裁切 */
const SplitVertical: React.FC<{
  act: Act; shots: Shot[]; children?: React.ReactNode; deviceW?: number; deviceTop?: number;
}> = ({ act, shots, children, deviceW = 560, deviceTop = 660 }) => (
  <AbsoluteFill>
    <div style={{ position: 'absolute', left: 84, top: 220, right: 84, display: 'flex', flexDirection: 'column', gap: 30 }}>
      <Eyebrow text={act.eyebrow} accent={act.accent} mode={act.mode} isVertical />
      <Headline lines={act.title} highlight={act.highlight} accent={act.accent} mode={act.mode} size={96} />
      <div style={{ height: 3, width: 60, background: act.accent, opacity: 0.85 }} />
      <Subline text={act.sub} mode={act.mode} size={32} />
      {children}
    </div>
    {shots.map((s, i) => (
      <Device key={i} src={s.src} width={deviceW} zoom={s.zoom} focusY={s.focusY} ken={s.ken}
        accent={act.accent} delay={8 + i * 8} progress={0}
        style={{ position: 'absolute', left: (1080 - deviceW) / 2 + i * 90, top: deviceTop + i * 72, zIndex: 10 - i, opacity: i === 0 ? 1 : 0.9 }} />
    ))}
  </AbsoluteFill>
);

// ---------- 0 序章：黑场银光，折纸 V 缓缓立起 ----------
const Opening: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const act = byId('opening');
  const frame = useCurrentFrame();
  const p = easeOut(frame / 46);
  const beam = clamp((frame - 56) / 34);
  return (
    <Stage bg={act.bg} bg2={act.bg2} mode="dark" isVertical={isVertical}
      glowColor="rgba(122,152,235,0.20)">
      <AbsoluteFill style={{ alignItems: 'center', justifyContent: 'center', flexDirection: 'column' }}>
        <div style={{
          opacity: p, transform: `translateY(${(1 - p) * 26}px) scale(${0.88 + p * 0.12})`,
          marginTop: isVertical ? -180 : -110,
        }}>
          <BrandV size={isVertical ? 220 : 236} />
        </div>
        <div style={{
          marginTop: isVertical ? 54 : 44,
          fontFamily: "'Inter', sans-serif", fontSize: isVertical ? 96 : 88,
          fontWeight: 700, letterSpacing: '-0.045em', color: '#FFFFFF',
          opacity: easeOut((frame - 24) / 24),
        }}>Vaultix</div>
        <div style={{
          marginTop: isVertical ? 34 : 26,
          fontFamily: "'Noto Sans SC', sans-serif", fontSize: isVertical ? 52 : 48,
          fontWeight: 600, letterSpacing: '0.06em', color: 'rgba(255,255,255,0.84)',
          opacity: easeOut((frame - 42) / 22), transform: `translateY(${(1 - easeOut((frame - 42) / 22)) * 14}px)`,
        }}>把秘密，交还给自己</div>
        <div style={{
          marginTop: 26, fontFamily: "'Inter', sans-serif", fontSize: 19, letterSpacing: 6,
          color: 'rgba(201,214,255,0.55)', opacity: easeOut((frame - 66) / 20),
        }}>OPEN SOURCE · FREE · LOCAL FIRST</div>
      </AbsoluteFill>
      {/* 56 帧一道细光横扫，预告「色彩」主题 */}
      {beam > 0 && beam < 1 && (
        <div style={{
          position: 'absolute', top: '50%', left: `${-20 + beam * 130}%`, width: 260, height: 2,
          background: 'linear-gradient(90deg, transparent, #9EC0FF, #FF9C75, #7CE8CF, transparent)',
          opacity: Math.sin(beam * Math.PI) * 0.9, filter: 'blur(0.5px)',
        }} />
      )}
    </Stage>
  );
};

// ---------- 4 形态：四机并列陈列 × 四色卡点（全片最灵动、最具冲击的一幕） ----------
const Forms: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const act = byId('forms');
  const frame = useCurrentFrame();
  const stops = act.palette!;
  let idx = 0;
  for (let i = 0; i < stops.length; i++) if (frame >= stops[i].t) idx = i;
  const cur = stops[idx];
  const beat = frame - cur.t;
  const pop = beat < 9 ? 1 + (1 - easeOut(beat / 9)) * 0.04 : 1;
  const w = isVertical ? 232 : 252;
  const gap = isVertical ? 20 : 34;
  const total = w * 4 + gap * 3;
  const left = ((isVertical ? 1080 : 1920) - total) / 2;
  const top = isVertical ? 980 : 458;
  return (
    <Stage bg={cur.bg} bg2={cur.bg2} mode="dark" isVertical={isVertical}
      glowColor="rgba(255,255,255,0.14)">
      <div style={{
        position: 'absolute', left: isVertical ? 84 : 124,
        top: isVertical ? 230 : 82, right: isVertical ? 84 : 124,
        display: 'flex', flexDirection: 'column', alignItems: 'center', gap: isVertical ? 26 : 20,
      }}>
        <Eyebrow text={act.eyebrow} accent="#FFFFFF" mode="dark" isVertical={isVertical} />
        <Headline lines={act.title} highlight={1} accent="#FFFFFF" mode="dark"
          size={isVertical ? 100 : 112} align="center" />
        <div style={{ display: 'flex', alignItems: 'center', gap: 14, marginTop: 4 }}>
          {stops.map((s, i) => (
            <div key={s.tag} style={{
              width: i === idx ? 58 : 16, height: 16, borderRadius: 99,
              background: '#FFFFFF', opacity: i === idx ? 1 : 0.38,
              transition: 'none',
            }} />
          ))}
          <span style={{
            fontFamily: "'Noto Sans SC', sans-serif", fontSize: isVertical ? 34 : 34,
            fontWeight: 700, color: '#FFFFFF', marginLeft: 14, opacity: easeOut(beat / 8),
          }}>{cur.tag}</span>
        </div>
      </div>
      {/* 四台真机：当前色主角推近提亮，其余退后，一帧呈现「十二种形态」 */}
      {stops.map((s, i) => {
        const active = i === idx;
        return (
          <React.Fragment key={s.tag}>
            <Device src={s.src!} width={w} zoom={1.02} focusY={0.12} ken={0}
              accent="#FFFFFF" delay={0} progress={0}
              style={{
                position: 'absolute', left: left + i * (w + gap), top, zIndex: active ? 20 : 10,
                opacity: active ? 1 : 0.66,
                transform: `scale(${active ? 1.04 * pop : 0.955}) translateY(${active ? -8 : 10}px)`,
              }} />
          </React.Fragment>
        );
      })}
    </Stage>
  );
};

// ---------- 5 随色而变：粉→黄→薄荷三色呼吸，明暗双机 ----------
const LivingColor: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const act = byId('color');
  const frame = useCurrentFrame();
  const t = clamp(frame / 145);
  const a = 1 - clamp(t / 0.5);
  const b = clamp((t - 0.35) / 0.4) * (1 - clamp((t - 0.75) / 0.25));
  const c = clamp((t - 0.6) / 0.4);
  return (
    <Stage bg={act.bg} bg2={act.bg2} mode="light" isVertical={isVertical}
      glowColor="rgba(255,255,255,0.72)">
      {/* 三色柔光依次呼吸，呼应壁纸取色（在浅底上足够可见但不脏） */}
      <div style={{ position: 'absolute', inset: 0, background: 'radial-gradient(78% 82% at 62% 42%, #F7A4CF 0%, transparent 72%)', opacity: a * 0.85 }} />
      <div style={{ position: 'absolute', inset: 0, background: 'radial-gradient(78% 82% at 62% 42%, #FFD472 0%, transparent 72%)', opacity: b * 0.85 }} />
      <div style={{ position: 'absolute', inset: 0, background: 'radial-gradient(78% 82% at 62% 42%, #8FE3B8 0%, transparent 72%)', opacity: c * 0.85 }} />
      {isVertical ? (
        <SplitVertical act={act} shots={[act.shots![0]]} deviceW={560} deviceTop={660} />
      ) : (
        <SplitWide act={act} shots={[act.shots![0], act.shots![1]]} deviceX={1020} deviceW={390} deviceY={98} textWidth={840}>
          <div style={{ display: 'flex', gap: 14, marginTop: 6 }}>
            {['#F2A6D0', '#F8D98B', '#A9E5C4', '#8F86F2'].map((col, i) => (
              <div key={col} style={{
                width: i === Math.min(3, Math.floor(t * 4)) ? 46 : 30, height: 30, borderRadius: 99,
                background: col, opacity: easeOut((frame - 30 - i * 7) / 14),
                boxShadow: i === Math.min(3, Math.floor(t * 4)) ? `0 8px 20px ${col}88` : undefined,
              }} />
            ))}
          </div>
        </SplitWide>
      )}
    </Stage>
  );
};

// ---------- 6 通透：背后放真实饱和色块，两机并置呈现跨窗材质 ----------
const TrueGlassAct: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const act = byId('glass');
  const frame = useCurrentFrame();
  return (
    <Stage bg={act.bg} bg2={act.bg2} mode="light" isVertical={isVertical}
      glowColor="rgba(255,255,255,0.80)">
      <DevBadge text="荣耀设备 · 开发预览" mode="light" isVertical={isVertical} />
      {[
        { x: '49%', y: '4%', s: 360, c: '#FF7B4A', d: 0 },
        { x: '69%', y: '58%', s: 320, c: '#7E63FF', d: 18 },
        { x: '84%', y: '8%', s: 260, c: '#22C2D4', d: 36 },
      ].map((b, i) => (
        <div key={i} style={{
          position: 'absolute', left: b.x, top: b.y, width: b.s, height: b.s, borderRadius: '50%',
          background: `radial-gradient(circle at 35% 30%, ${b.c}, ${b.c}BB 58%, transparent 76%)`,
          filter: 'blur(10px)', opacity: easeOut((frame - b.d) / 30) * 0.88,
          transform: `translate(${Math.sin(frame / 70 + i) * 18}px, ${Math.cos(frame / 80 + i) * 14}px)`,
        }} />
      ))}
      {isVertical ? (
        <SplitVertical act={act} shots={[act.shots![0]]} deviceW={560} deviceTop={660} />
      ) : (
        <SplitWide act={act} shots={[act.shots![0], act.shots![1]]} deviceX={880} deviceW={390} deviceY={100} textWidth={740} />
      )}
    </Stage>
  );
};

// ---------- 7 安全：巨字「0」与真机返回码形成呼应 ----------
const SecurityAct: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const act = byId('security');
  const frame = useCurrentFrame();
  const p = easeOut((frame - 12) / 26);
  const zero = (
    <div style={{
      fontFamily: "'Inter', sans-serif", fontSize: isVertical ? 300 : 350, fontWeight: 800,
      lineHeight: 0.86, letterSpacing: '-0.06em',
      background: 'linear-gradient(165deg, #FFFFFF 0%, #C7E9FF 42%, #4E739C 100%)',
      WebkitBackgroundClip: 'text', WebkitTextFillColor: 'transparent',
      opacity: p, transform: `translateY(${(1 - p) * 24}px)`,
      filter: 'drop-shadow(0 18px 40px rgba(158,232,255,0.18))',
    }}>0</div>
  );
  return (
    <Stage bg={act.bg} bg2={act.bg2} mode="dark" isVertical={isVertical}
      glowColor="rgba(120,200,255,0.14)">
      <DevBadge mode="dark" isVertical={isVertical} />
      {isVertical ? (
        <AbsoluteFill>
          <div style={{ position: 'absolute', left: 84, top: 210, right: 84 }}>
            <Eyebrow text={act.eyebrow} accent={act.accent} mode="dark" isVertical />
            <div style={{ marginTop: 24, display: 'flex', alignItems: 'baseline', gap: 24 }}>
              {zero}
              <div style={{ fontFamily: "'Noto Sans SC', sans-serif", fontSize: 34, fontWeight: 600, color: 'rgba(255,255,255,0.6)' }}>
                返回码
              </div>
            </div>
            <div style={{ marginTop: 24, display: 'flex', flexDirection: 'column', gap: 26 }}>
              <Headline lines={['自检通过']} highlight={0} accent={act.accent} mode="dark" size={82} />
              <Subline text={act.sub} mode="dark" size={29} />
            </div>
          </div>
          <Device src={act.shots![0].src} width={480} zoom={1.06} focusY={0.48} ken={0.03}
            accent={act.accent} delay={16} progress={0}
            style={{ position: 'absolute', left: 300, top: 870 }} />
        </AbsoluteFill>
      ) : (
        <AbsoluteFill>
          <div style={{ position: 'absolute', left: 124, top: 120, width: 860, display: 'flex', flexDirection: 'column' }}>
            <Eyebrow text={act.eyebrow} accent={act.accent} mode="dark" />
            <div style={{ marginTop: 36 }}>{zero}</div>
            <div style={{ marginTop: 22, display: 'flex', flexDirection: 'column', gap: 24 }}>
              <Headline lines={act.title} highlight={1} accent={act.accent} mode="dark" size={80} />
              <div style={{ height: 2, width: 64, background: act.accent, opacity: 0.8 }} />
              <Subline text={act.sub} mode="dark" size={25} />
            </div>
          </div>
          <Device src={act.shots![0].src} width={440} zoom={1.06} focusY={0.48} ken={0.03}
            accent={act.accent} delay={10}
            style={{ position: 'absolute', left: 1105, top: 90 }} />
        </AbsoluteFill>
      )}
    </Stage>
  );
};

// ---------- 8 三个承诺：三张陈列卡依次升起（引导页素材聚焦处理） ----------
const Promises: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const act = byId('promises');
  const frame = useCurrentFrame();
  const cards = act.cards!;
  if (isVertical) {
    return (
      <Stage bg={act.bg} bg2={act.bg2} mode="light" isVertical>
        <DevBadge mode="light" isVertical />
        <AbsoluteFill style={{ alignItems: 'center' }}>
          <div style={{ position: 'absolute', top: 190, left: 84, right: 84, display: 'flex', flexDirection: 'column', gap: 22 }}>
            <Eyebrow text={act.eyebrow} accent="#15171D" mode="light" isVertical />
            <Headline lines={act.title} highlight={0} accent="#15171D" mode="light" size={86} align="center" />
          </div>
          <div style={{ position: 'absolute', top: 460, left: 70, right: 70, display: 'flex', gap: 20 }}>
            {cards.map((c, i) => {
              const p = easeOut((frame - 8 - i * 10) / 22);
              return (
                <div key={c.tag} style={{
                  flex: 1, borderRadius: 26, background: '#FFFFFF', overflow: 'hidden',
                  boxShadow: '0 24px 56px rgba(20,22,29,0.12)',
                  opacity: p, transform: `translateY(${(1 - p) * 40}px)`,
                }}>
                  <div style={{ height: 10, background: c.color }} />
                  <div style={{ height: 560, overflow: 'hidden', position: 'relative', background: '#12131A' }}>
                    <Img src={staticFile(c.src)} alt="" style={{
                      position: 'absolute', inset: 0, width: '100%', height: '100%',
                      objectFit: 'cover', objectPosition: `center ${Math.round(c.focusY * 100)}%`,
                      display: 'block',
                    }} />
                  </div>
                  <div style={{ padding: '24px 16px', fontFamily: "'Noto Sans SC', sans-serif", fontSize: 27, fontWeight: 700, color: '#15171D', textAlign: 'center' }}>
                    {c.tag}
                  </div>
                </div>
              );
            })}
          </div>
        </AbsoluteFill>
      </Stage>
    );
  }
  return (
    <Stage bg={act.bg} bg2={act.bg2} mode="light" isVertical={false} glowColor="rgba(255,255,255,0.75)">
      <DevBadge mode="light" isVertical={false} />
      <AbsoluteFill style={{ alignItems: 'center' }}>
        <div style={{ position: 'absolute', top: 88, left: 124, display: 'flex', flexDirection: 'column', gap: 18 }}>
          <Eyebrow text={act.eyebrow} accent="#15171D" mode="light" />
          <Headline lines={act.title} highlight={0} accent="#15171D" mode="light" size={86} />
        </div>
        <div style={{ position: 'absolute', top: 300, display: 'flex', gap: 44 }}>
          {cards.map((c, i) => {
            const p = easeOut((frame - 6 - i * 11) / 24);
            return (
              <div key={c.tag} style={{
                width: 404, height: 690, borderRadius: 32, background: '#FFFFFF', overflow: 'hidden',
                boxShadow: '0 34px 76px rgba(20,22,29,0.15)',
                opacity: p, transform: `translateY(${(1 - p) * 58}px)`,
                display: 'flex', flexDirection: 'column',
              }}>
                <div style={{ height: 12, background: c.color }} />
                <div style={{ flex: 1, overflow: 'hidden', position: 'relative', background: '#11121A' }}>
                  <Img src={staticFile(c.src)} alt="" style={{
                    position: 'absolute', inset: 0, width: '100%', height: '100%',
                    objectFit: 'cover', objectPosition: `center ${Math.round(c.focusY * 100)}%`,
                    display: 'block',
                  }} />
                </div>
                <div style={{
                  padding: '22px 26px', fontFamily: "'Noto Sans SC', sans-serif",
                  fontSize: 32, fontWeight: 700, color: '#15171D', letterSpacing: '-0.01em',
                }}>
                  <span style={{ display: 'inline-block', width: 12, height: 12, borderRadius: 99, background: c.color, marginRight: 14 }} />
                  {c.tag}
                </div>
              </div>
            );
          })}
        </div>
      </AbsoluteFill>
    </Stage>
  );
};

// ---------- 9 落版：四色光带汇聚折纸 V + QR ----------
const Outro: React.FC<{ isVertical: boolean }> = ({ isVertical }) => {
  const act = byId('outro');
  const frame = useCurrentFrame();
  const p = easeOut(frame / 36);
  const gather = easeInOut(clamp((frame - 6) / 62));
  const colors = ['#7A5CFF', '#FF7847', '#13B7C6', '#49C47D'];
  return (
    <Stage bg={act.bg} bg2={act.bg2} mode="dark" isVertical={isVertical}
      glowColor="rgba(122,152,235,0.16)">
      {/* 四色光带自四边向 V 汇聚，收束全片色彩主题 */}
      {colors.map((col, i) => {
        const ang = (i * Math.PI) / 2 + Math.PI / 4;
        const dist = (1 - gather) * (isVertical ? 760 : 900);
        return (
          <div key={col} style={{
            position: 'absolute', left: '50%', top: isVertical ? '33%' : '28%',
            width: 6, height: 220,
            background: `linear-gradient(to top, transparent, ${col}, transparent)`,
            opacity: (1 - gather * 0.82) * 0.85,
            transform: `translate(-50%, -50%) translate(${Math.cos(ang) * dist}px, ${Math.sin(ang) * dist}px) rotate(${ang * 180 / Math.PI + 90}deg)`,
            filter: 'blur(1px)',
          }} />
        );
      })}
      {/* 收束后四色凝成四颗小点，成为落版的色彩签名 */}
      {colors.map((col, i) => {
        const ang = (i * Math.PI) / 2 + Math.PI / 4;
        const r = isVertical ? 175 : 180;
        return (
          <div key={`dot-${col}`} style={{
            position: 'absolute', left: '50%', top: isVertical ? '33%' : '28%',
            width: 10, height: 10, borderRadius: 99, background: col,
            opacity: gather * 0.95,
            transform: `translate(-50%, -50%) translate(${Math.cos(ang) * r}px, ${Math.sin(ang) * r}px)`,
            boxShadow: `0 0 18px ${col}`,
          }} />
        );
      })}
      <AbsoluteFill style={{ alignItems: 'center', justifyContent: 'center', flexDirection: 'column' }}>
        <div style={{ opacity: p, transform: `scale(${0.9 + p * 0.1})`, marginTop: isVertical ? -150 : -260 }}>
          <BrandV size={isVertical ? 190 : 190} />
        </div>
        <div style={{
          marginTop: 30, fontFamily: "'Inter', sans-serif", fontSize: isVertical ? 100 : 96,
          fontWeight: 700, letterSpacing: '-0.045em', color: '#FFFFFF',
          opacity: easeOut((frame - 14) / 24),
        }}>Vaultix</div>
        <div style={{
          marginTop: 20, fontFamily: "'Noto Sans SC', sans-serif", fontSize: isVertical ? 36 : 32,
          fontWeight: 500, letterSpacing: '0.08em', color: 'rgba(255,255,255,0.70)',
          opacity: easeOut((frame - 26) / 22),
        }}>{act.sub}</div>
        <div style={{
          marginTop: 30, width: 260, height: 3, borderRadius: 3,
          background: 'linear-gradient(90deg, #7A5CFF, #FF7847, #13B7C6, #49C47D)',
          opacity: easeOut((frame - 36) / 22) * 0.9,
        }} />
        <div style={{ marginTop: isVertical ? 40 : 34, opacity: easeOut((frame - 44) / 24) }}>
          <QR size={isVertical ? 250 : 224} />
        </div>
        <div style={{
          marginTop: 24, fontFamily: "'Inter', sans-serif", fontSize: 19, letterSpacing: 2.5,
          color: 'rgba(201,214,255,0.62)', opacity: easeOut((frame - 56) / 22),
        }}>github.com/Chaniug/Vaultix · OPEN SOURCE · FREE</div>
      </AbsoluteFill>
    </Stage>
  );
};

/** 单幕分发：frame 为幕内相对帧 */
export const ActScene: React.FC<{ id: string; isVertical: boolean }> = ({ id, isVertical }) => {
  const act = ACTS.find((a) => a.id === id)!;
  switch (id) {
    case 'opening':   return <Opening isVertical={isVertical} />;
    case 'vault':     return isVertical
      ? <Stage bg={act.bg} bg2={act.bg2} mode={act.mode} isVertical><SplitVertical act={act} shots={act.shots!} /></Stage>
      : <Stage bg={act.bg} bg2={act.bg2} mode={act.mode} isVertical={false}><SplitWide act={act} shots={act.shots!} /></Stage>;
    case 'onetap': {
      const body = (v: boolean) => v
        ? <Stage bg={act.bg} bg2={act.bg2} mode={act.mode} isVertical><SplitVertical act={act} shots={act.shots!} deviceW={560} deviceTop={660} /></Stage>
        : <Stage bg={act.bg} bg2={act.bg2} mode={act.mode} isVertical={false}><SplitWide act={act} shots={act.shots!}>
            <div style={{ position: 'relative', width: 420, height: 60 }}><CopyBadge color={act.accent} /></div>
          </SplitWide></Stage>;
      return body(isVertical);
    }
    case 'totp': {
      const body = (v: boolean) => (
        <Stage bg={act.bg} bg2={act.bg2} mode={act.mode} isVertical={v}>
          {v ? <SplitVertical act={act} shots={act.shots!} deviceW={560} deviceTop={660} />
             : <SplitWide act={act} shots={act.shots!} />}
          <div style={{ position: 'absolute', right: v ? 140 : 1020, top: v ? 620 : 72, zIndex: 20 }}>
            <TotpRing size={v ? 92 : 84} color={act.accent} />
          </div>
        </Stage>
      );
      return body(isVertical);
    }
    case 'forms':      return <Forms isVertical={isVertical} />;
    case 'color':      return <LivingColor isVertical={isVertical} />;
    case 'glass':      return <TrueGlassAct isVertical={isVertical} />;
    case 'security':   return <SecurityAct isVertical={isVertical} />;
    case 'promises':   return <Promises isVertical={isVertical} />;
    case 'outro':      return <Outro isVertical={isVertical} />;
    default:           return null;
  }
};
