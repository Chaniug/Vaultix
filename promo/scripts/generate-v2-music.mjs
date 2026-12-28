import fs from 'node:fs';
import path from 'node:path';

/**
 * Vaultix V2「棱镜白昼」配乐 + Foley 音效合成器
 * - 120 BPM（每拍 0.5s = 24000 采样，每小节 2s = 48000 采样；30fps 下每帧精确 1600 采样）
 * - 明亮 C 大调大九和弦进行 + 未来流行 pluck/马林巴 + 明亮 supersaw + 弹性贝斯 + 紧致鼓组
 * - Foley 按 timeline.json 的全局帧号逐采样放置：click / bubble pop / impact / whoosh / chime / type / riser
 */

const SR = 48000;
const FPS = 30;
const SAMPLES_PER_FRAME = SR / FPS; // 1600 整除，零漂移
const BPM = 120;
const BEAT = 60 / BPM; // 0.5s
const BAR = BEAT * 4; // 2.0s
const DURATION = 40.0;
const N = Math.round(SR * DURATION);

const L = new Float32Array(N);
const R = new Float32Array(N);

// 确定性伪随机（避免每次生成噪声不同）
let seed = 20261228 >>> 0;
function rand() {
  seed = (seed + 0x6d2b79f5) >>> 0;
  let t = seed;
  t = Math.imul(t ^ (t >>> 15), t | 1);
  t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
  return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
}

function midiHz(m) {
  return 440 * Math.pow(2, (m - 69) / 12);
}

const tl = JSON.parse(fs.readFileSync(path.resolve('src/v2/timeline.json'), 'utf8'));

function mixAt(startSample, left, right, pan = 0) {
  const idx0 = Math.floor(startSample);
  if (idx0 < 0 || idx0 >= N) return;
  const gl = Math.cos(((pan + 1) * Math.PI) / 4);
  const gr = Math.sin(((pan + 1) * Math.PI) / 4);
  L[idx0] += left * gl;
  R[idx0] += right * gr;
}

// ---- 乐器：FM 马林巴/玻璃拨弦 ----
function pluck(time, midi, gain = 0.16, decay = 0.42, pan = 0, brightness = 1.6) {
  const s0 = Math.round(time * SR);
  const len = Math.round(decay * 3.2 * SR);
  const f = midiHz(midi);
  for (let i = 0; i < len; i++) {
    const t = i / SR;
    const env = (1 - Math.exp(-t * 700)) * Math.exp(-t / decay);
    const modEnv = Math.exp(-t / (decay * 0.35)) * brightness;
    const sig = Math.sin(2 * Math.PI * f * t + modEnv * Math.sin(2 * Math.PI * f * 2 * t));
    const attackTick = Math.exp(-t * 420) * (rand() * 2 - 1) * 0.18;
    const v = (sig * env + attackTick) * gain;
    mixAt(s0 + i, v, v, pan);
  }
}

// ---- 乐器：明亮 Supersaw 和弦（带低通包络近似） ----
function chordPad(time, midis, durSec, gain = 0.05, cutoffSweep = 1, panSpread = 0.55) {
  const s0 = Math.round(time * SR);
  const len = Math.round(durSec * SR);
  const detunes = [-0.011, -0.005, 0, 0.005, 0.011];
  // 简单单极状态可变低通
  let lpL = 0;
  let lpR = 0;
  for (let i = 0; i < len; i++) {
    const t = i / SR;
    const attack = Math.min(1, t / 0.08);
    const release = Math.min(1, (durSec - t) / 0.25);
    const env = Math.max(0, attack * release);
    const cutoffNorm = 0.05 + 0.35 * cutoffSweep * Math.min(1, 0.3 + t * 1.8);
    const alpha = Math.min(0.85, cutoffNorm * 0.35);
    let sumL = 0;
    let sumR = 0;
    for (let m = 0; m < midis.length; m++) {
      const baseF = midiHz(midis[m]);
      let waveL = 0;
      let waveR = 0;
      for (let d = 0; d < detunes.length; d++) {
        const phL = (t * baseF * (1 + detunes[d]) + m * 0.13) % 1;
        const phR = (t * baseF * (1 - detunes[d] * 0.9) + m * 0.29) % 1;
        // 柔和锯齿（前几阶谐波，减少刺耳）
        waveL += Math.sin(2 * Math.PI * phL) + 0.45 * Math.sin(4 * Math.PI * phL) + 0.2 * Math.sin(6 * Math.PI * phL);
        waveR += Math.sin(2 * Math.PI * phR) + 0.45 * Math.sin(4 * Math.PI * phR) + 0.2 * Math.sin(6 * Math.PI * phR);
      }
      sumL += waveL / detunes.length;
      sumR += waveR / detunes.length;
    }
    lpL += alpha * (sumL - lpL);
    lpR += alpha * (sumR - lpR);
    const vL = lpL * env * gain;
    const vR = lpR * env * gain;
    const idx = s0 + i;
    if (idx >= 0 && idx < N) {
      L[idx] += vL * (1 - panSpread * 0.3);
      R[idx] += vR;
    }
  }
}

// ---- 乐器：底鼓（有力弹性 kick） ----
function kick(time, gain = 0.55) {
  const s0 = Math.round(time * SR);
  const len = Math.round(0.36 * SR);
  let phase = 0;
  for (let i = 0; i < len; i++) {
    const t = i / SR;
    const freq = 45 + 115 * Math.exp(-t * 55);
    phase += (2 * Math.PI * freq) / SR;
    const env = Math.exp(-t / 0.16) * Math.min(1, t * 1200);
    const body = Math.sin(phase) * env;
    const click = Math.exp(-t * 900) * (rand() * 2 - 1) * 0.35;
    const v = Math.tanh((body + click) * 1.8) * gain;
    mixAt(s0 + i, v, v, 0);
  }
}

// ---- 乐器：拍手/军鼓 ----
function clap(time, gain = 0.26) {
  const s0 = Math.round(time * SR);
  const len = Math.round(0.24 * SR);
  let bp = 0;
  let prev = 0;
  for (let i = 0; i < len; i++) {
    const t = i / SR;
    const bursts = Math.exp(-t * 90) + 0.7 * Math.exp(-Math.max(0, t - 0.011) * 95) + 0.5 * Math.exp(-Math.max(0, t - 0.022) * 110);
    const n = rand() * 2 - 1;
    prev = prev * 0.72 + n * 0.28;
    bp += 0.28 * (n - bp);
    const band = (bp - prev * 0.65) * bursts;
    const tail = (bp - prev * 0.3) * Math.exp(-t / 0.11);
    const tone = Math.sin(2 * Math.PI * 195 * t) * Math.exp(-t * 40) * 0.35;
    const v = (band * 0.7 + tail * 0.6 + tone) * gain;
    mixAt(s0 + i, v, v, (rand() - 0.5) * 0.15);
  }
}

// ---- 乐器：踩镲 ----
function hat(time, open = false, gain = 0.085, pan = 0.12) {
  const s0 = Math.round(time * SR);
  const dur = open ? 0.22 : 0.055;
  const len = Math.round(dur * SR);
  let hpPrev = 0;
  for (let i = 0; i < len; i++) {
    const t = i / SR;
    const n = rand() * 2 - 1;
    const hp = n - hpPrev;
    hpPrev = n * 0.78;
    const env = Math.exp(-t / (open ? 0.075 : 0.016));
    const metal = Math.sin(2 * Math.PI * 8200 * t) * 0.3 + Math.sin(2 * Math.PI * 11300 * t) * 0.2;
    const v = (hp * 0.6 + metal) * env * gain;
    mixAt(s0 + i, v, v, pan);
  }
}

// ---- 乐器：贝斯（干净弹性正弦+三角） ----
function bass(time, midi, durSec, gain = 0.26) {
  const s0 = Math.round(time * SR);
  const len = Math.round(durSec * SR);
  const f = midiHz(midi);
  for (let i = 0; i < len; i++) {
    const t = i / SR;
    const env = Math.min(1, t / 0.012) * Math.min(1, (durSec - t) / 0.06) * (0.75 + 0.25 * Math.exp(-t * 12));
    const v = (Math.sin(2 * Math.PI * f * t) * 0.85 + Math.sin(4 * Math.PI * f * t) * 0.18) * env * gain;
    mixAt(s0 + i, v, v, 0);
  }
}

// ---- Foley：木质 tick ----
function sfxTick(frame, gain = 0.22, pan = 0) {
  const s0 = Math.round(frame * SAMPLES_PER_FRAME);
  const len = Math.round(0.045 * SR);
  for (let i = 0; i < len; i++) {
    const t = i / SR;
    const env = Math.exp(-t * 95);
    const v = (Math.sin(2 * Math.PI * 1850 * t) * 0.7 + Math.sin(2 * Math.PI * 2900 * t) * 0.3) * env * gain;
    mixAt(s0 + i, v, v, pan);
  }
}

// ---- Foley：气泡 pop ----
function sfxPop(frame, gain = 0.2, pitch = 1, pan = 0) {
  const s0 = Math.round(frame * SAMPLES_PER_FRAME);
  const len = Math.round(0.085 * SR);
  let ph = 0;
  for (let i = 0; i < len; i++) {
    const t = i / SR;
    const f = (380 + 720 * Math.min(1, t / 0.045)) * pitch;
    ph += (2 * Math.PI * f) / SR;
    const env = Math.min(1, t / 0.004) * Math.exp(-t * 42);
    const v = Math.sin(ph) * env * gain;
    mixAt(s0 + i, v, v, pan);
  }
}

// ---- Foley：电影级低音冲击 Impact ----
function sfxImpact(frame, gain = 0.62, hero = false) {
  const s0 = Math.round(frame * SAMPLES_PER_FRAME);
  const len = Math.round((hero ? 1.5 : 1.0) * SR);
  let ph = 0;
  let lp = 0;
  for (let i = 0; i < len; i++) {
    const t = i / SR;
    const f = 34 + 105 * Math.exp(-t * 22);
    ph += (2 * Math.PI * f) / SR;
    const sub = Math.sin(ph) * Math.exp(-t / (hero ? 0.55 : 0.34)) * 1.2;
    const n = rand() * 2 - 1;
    lp += 0.06 * (n - lp);
    const punch = lp * Math.exp(-t / 0.09) * 2.2;
    const air = n * Math.exp(-t * 28) * 0.16;
    const v = Math.tanh((sub + punch + air) * 1.25) * gain;
    mixAt(s0 + i, v, v, 0);
  }
}

// ---- Foley：方向性 Whoosh（声像左->右扫动） ----
function sfxWhoosh(frameStart, durFrames = 16, gain = 0.2) {
  const s0 = Math.round(frameStart * SAMPLES_PER_FRAME);
  const dur = (durFrames * SAMPLES_PER_FRAME) / SR;
  const len = Math.round(dur * SR);
  let lp = 0;
  for (let i = 0; i < len; i++) {
    const t = i / SR;
    const u = t / dur;
    const env = Math.sin(Math.PI * Math.pow(u, 0.7)) ** 2;
    const n = rand() * 2 - 1;
    const alpha = 0.03 + 0.32 * Math.sin(Math.PI * u);
    lp += alpha * (n - lp);
    const v = lp * env * gain * 2.4;
    const pan = u * 1.4 - 0.7;
    mixAt(s0 + i, v, v, pan);
  }
}

// ---- Foley：水晶钟琴上行琶音 ----
function sfxChime(frame, gain = 0.11) {
  const notes = [84, 88, 91, 95, 96]; // C6 E6 G6 B6 C7
  notes.forEach((m, i) => {
    const t0 = (frame * SAMPLES_PER_FRAME) / SR + i * 0.048;
    pluck(t0, m, gain, 0.65, (i - 2) * 0.28, 2.4);
  });
}

// ---- Foley：机械键盘微点击 ----
function sfxType(frame, gain = 0.1) {
  const s0 = Math.round(frame * SAMPLES_PER_FRAME);
  const len = Math.round(0.018 * SR);
  for (let i = 0; i < len; i++) {
    const t = i / SR;
    const v = (rand() * 2 - 1) * 0.5 + Math.sin(2 * Math.PI * 3400 * t) * 0.5;
    mixAt(s0 + i, v * Math.exp(-t * 260) * gain, v * Math.exp(-t * 260) * gain, (rand() - 0.5) * 0.4);
  }
}

// ---- Foley：上升 Riser（带截止提升与声像展开） ----
function sfxRiser(fromFrame, toFrame, gain = 0.16) {
  const s0 = Math.round(fromFrame * SAMPLES_PER_FRAME);
  const e0 = Math.round(toFrame * SAMPLES_PER_FRAME);
  const dur = (e0 - s0) / SR;
  let ph = 0;
  let bp = 0;
  for (let i = 0; i < e0 - s0; i++) {
    const t = i / SR;
    const u = t / dur;
    const f = 180 + 1200 * Math.pow(u, 2.2);
    ph += (2 * Math.PI * f) / SR;
    const n = rand() * 2 - 1;
    bp += (0.04 + u * 0.3) * (n - bp);
    const env = Math.pow(u, 2.4);
    const sig = (Math.sin(ph) * 0.35 + (bp * 2.2)) * env * gain;
    mixAt(s0 + i, sig * (1 - u * 0.3), sig * (1 + u * 0.1), Math.sin(u * 8) * 0.25);
  }
}

// ================= 编曲：和声进行（明亮 C 大调大九） =================
// Fmaj9: F2(41) C3(48) E3(52) G3(55) A3(57)
// G13 : G2(43) D3(50) F3(53) B3(59) E4(64)
// Cmaj9: C3(48) G3(55) B3(59) D4(62) E4(64)
// Am9 : A2(45) E3(52) G3(55) B3(59) C4(60)
const PROG = [
  { root: 41, chord: [53, 57, 60, 64], arp: [65, 69, 72, 76, 72, 69] }, // Fmaj9
  { root: 43, chord: [55, 59, 62, 64], arp: [67, 71, 74, 76, 74, 71] }, // G6/9
  { root: 48, chord: [55, 59, 62, 64], arp: [72, 76, 79, 83, 79, 76] }, // Cmaj9
  { root: 45, chord: [55, 59, 60, 64], arp: [69, 72, 76, 79, 76, 72] }, // Am7add11
];

// 前奏 Bars 1–2（0–4s）：滤镜缓开的和弦 + 反向张力 + riser（104–120 帧抽真空）
chordPad(0.0, [48, 55, 60, 64], 1.95, 0.065, 0.25);
chordPad(2.0, [50, 57, 62, 67], 1.45, 0.075, 0.4); // 缩短到 3.45s 制造蓄力静默
sfxRiser(tl.sfx.riser.from, tl.sfx.riser.to, 0.15);
// 前奏心跳底鼓（第 3 拍起渐强，到 3.4s 停止）
[2.0, 2.5, 2.75, 3.0, 3.25, 3.4].forEach((t, i) => kick(t, 0.22 + i * 0.035));

// 主体鼓组编排（4s – 37s）
const drops = [
  { from: 4, to: 8, mode: 'intro' },      // brand
  { from: 8, to: 12, mode: 'groove' },    // ecosystem
  { from: 12, to: 16, mode: 'halftime' }, // verbs 半速 trap 段落
  { from: 16, to: 22, mode: 'peak' },     // autofill 主旋律 drop
  { from: 22, to: 26, mode: 'groove' },   // passkey
  { from: 26, to: 30, mode: 'peak' },     // otpWallet 高潮
  { from: 30, to: 34, mode: 'groove' },   // security
  { from: 34, to: 37, mode: 'build' },    // palette 蓄力推进
];

let barIndex = 0;
for (const seg of drops) {
  for (let t = seg.from; t < seg.to - 0.001; t += BAR) {
    const p = PROG[barIndex % PROG.length];
    barIndex++;
    const isPeak = seg.mode === 'peak';
    const isHalf = seg.mode === 'halftime';

    if (isHalf) {
      // 半速 Trap：重 kick 在 0 与 1.5 拍，snare 在 2 拍，16 分 hi-hat 滚奏
      bass(t, p.root, 0.95, 0.3);
      bass(t + 1.0, p.root + 7, 0.8, 0.26);
      kick(t, 0.6);
      kick(t + 0.75, 0.42);
      clap(t + 1.0, 0.3);
      for (let h = 0; h < 16; h++) {
        if (h % 2 === 0 || (h >= 12 && h % 1 === 0)) {
          hat(t + h * 0.125, false, h >= 12 ? 0.07 + (h - 12) * 0.006 : 0.06, (h % 4 - 1.5) * 0.1);
        }
      }
      // 短促明亮 synth stab 跟词切
      p.arp.slice(0, 4).forEach((m, k) => pluck(t + k * 0.5, m + 12, 0.085, 0.16, (k % 2 ? 0.4 : -0.4), 2.2));
      chordPad(t, p.chord.map((m) => m + 12), 1.9, 0.028, 0.8);
      continue;
    }

    // 四四拍律动
    for (let b = 0; b < 4; b++) {
      const bt = t + b * BEAT;
      kick(bt, seg.mode === 'build' ? 0.46 : 0.54);
      if (b === 1 || b === 3) clap(bt, isPeak ? 0.28 : 0.23);
      hat(bt + BEAT * 0.5, isPeak && b === 3, isPeak ? 0.085 : 0.07, b % 2 ? -0.18 : 0.18);
      if (isPeak) hat(bt + BEAT * 0.25, false, 0.04, -0.1);
    }

    // 贝斯律动（8 分跳音）
    const bassPat = [0, 0, 12, 0, 0, 7, 0, 12];
    for (let e = 0; e < 8; e++) {
      if (e % 2 === 1 && seg.mode === 'intro') continue;
      const off = bassPat[e] % 12 === 0 ? p.root - 12 + (bassPat[e] === 12 ? 12 : 0) : p.root + bassPat[e] - 12 + 12;
      const note = bassPat[e] === 12 ? p.root + 12 - 12 : bassPat[e] === 7 ? p.root + 7 : p.root;
      bass(t + e * 0.25, note, 0.2, 0.22);
      void off;
    }

    // 和弦垫底 + 马林巴/pluck 琶音（主旋律）
    chordPad(t, p.chord, BAR, seg.mode === 'intro' ? 0.03 : 0.045, seg.mode === 'build' ? 0.4 + (t - seg.from) * 0.25 : 0.75);
    p.arp.forEach((m, k) => {
      const offset = k * (BEAT / 3); // 三连音 pluck 律动，更有大厂感
      pluck(t + offset, m + (isPeak ? 12 : 0), isPeak ? 0.085 : 0.065, 0.3, Math.sin(k * 1.7) * 0.45, isPeak ? 2.1 : 1.6);
    });

    // build 段后半小节加军鼓滚奏蓄力到 37s
    if (seg.mode === 'build' && t >= seg.to - BAR - 0.001) {
      for (let s = 0; s < 12; s++) {
        clap(t + BAR + s * 0.08, 0.05 + s * 0.008);
      }
    }
  }
}

// ================= 把共享时间轴上的 Foley 精确烤入 =================
const sfx = tl.sfx;
sfx.impacts.forEach((f) => {
  const isHero = sfx.heroImpacts.includes(f);
  sfxImpact(f, isHero ? 0.72 : 0.5, isHero);
});
sfx.ticks.forEach((f, i) => sfxTick(f, 0.22, ((i % 3) - 1) * 0.35));
sfx.pops.forEach((f, i) => sfxPop(f, 0.19, 0.9 + (i % 4) * 0.09, ((i % 5) - 2) * 0.18));
sfx.whooshes.forEach((f) => sfxWhoosh(f, 14, 0.2));
sfx.chimes.forEach((f) => sfxChime(f, 0.1));
sfx.typeRange.forEach((r) => {
  for (let f = r.from; f <= r.to; f += r.step) sfxType(f, 0.11);
});

// 高潮前真空静默（silenceGap）：整体压低到极微弱房间底噪，强化反差
const [g0, g1] = sfx.silenceGap;
const s0 = Math.round(g0 * SAMPLES_PER_FRAME);
const s1 = Math.round(g1 * SAMPLES_PER_FRAME);
for (let i = s0; i < s1 && i < N; i++) {
  const edge = Math.min(1, (i - s0) / 200, (s1 - i) / 200);
  L[i] *= 0.05 * edge;
  R[i] *= 0.05 * edge;
}

// 结尾和弦（37s 落下 Cmaj9 大九和弦，温暖延音到 40s 自然淡出）
sfxImpact(sfx.finalChordFrame, 0.55, true);
chordPad(sfx.finalChordFrame * SAMPLES_PER_FRAME / SR, [48, 55, 59, 62, 64, 67], 2.95, 0.085, 0.6);
[72, 76, 79, 83, 86].forEach((m, i) => pluck(37.05 + i * 0.12, m, 0.09, 0.85, (i - 2) * 0.25, 1.4));

// 末尾 0.6s 余弦淡出防咔哒声
const fadeLen = Math.round(0.6 * SR);
for (let i = 0; i < fadeLen; i++) {
  const w = 0.5 + 0.5 * Math.cos((Math.PI * i) / fadeLen);
  const idx = N - fadeLen + i;
  L[idx] *= w;
  R[idx] *= w;
}

// 主总线软限幅 + 峰值归一化到 -1.2 dBFS
let peak = 0;
for (let i = 0; i < N; i++) {
  L[i] = Math.tanh(L[i] * 1.15);
  R[i] = Math.tanh(R[i] * 1.15);
  peak = Math.max(peak, Math.abs(L[i]), Math.abs(R[i]));
}
const targetPeak = Math.pow(10, -1.2 / 20);
const norm = peak > 0 ? targetPeak / peak : 1;

// 写 16-bit PCM WAV
const dataBytes = N * 4;
const buf = Buffer.alloc(44 + dataBytes);
buf.write('RIFF', 0);
buf.writeUInt32LE(36 + dataBytes, 4);
buf.write('WAVE', 8);
buf.write('fmt ', 12);
buf.writeUInt32LE(16, 16);
buf.writeUInt16LE(1, 20);
buf.writeUInt16LE(2, 22);
buf.writeUInt32LE(SR, 24);
buf.writeUInt32LE(SR * 4, 28);
buf.writeUInt16LE(4, 32);
buf.writeUInt16LE(16, 34);
buf.write('data', 36);
buf.writeUInt32LE(dataBytes, 40);
for (let i = 0; i < N; i++) {
  buf.writeInt16LE(Math.max(-32767, Math.min(32767, Math.round(L[i] * norm * 32767))), 44 + i * 4);
  buf.writeInt16LE(Math.max(-32767, Math.min(32767, Math.round(R[i] * norm * 32767))), 44 + i * 4 + 2);
}

const outDir = path.resolve('public/audio');
fs.mkdirSync(outDir, { recursive: true });
const outFile = path.join(outDir, 'bgm-v2-40s.wav');
fs.writeFileSync(outFile, buf);
console.log('Wrote', outFile, 'bytes=', buf.length, 'seconds=', DURATION, 'normGain=', norm.toFixed(3));
