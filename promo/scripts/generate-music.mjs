/**
 * Vaultix 宣传视频 · 程序化动感配乐与音效引擎（零外部音频依赖、精确锁拍）
 *
 * 120 BPM → 1 拍 0.5s，1 小节 2.0s，总长 36s = 18 小节。
 * 场景切点（0 / 4 / 10 / 16 / 22 / 28s）全部落在小节线上。
 * 和声走向：Fm – Db – Ab – Eb（i – VI – III – VII，科技发布会常用的情绪上扬走向）。
 *
 * 合成细节：
 *  - Kick：频率包络正弦 + 瞬态 click + 软饱和，四四拍驱动，同时对 Pad/Bass 做侧链闪避；
 *  - Pad：5 声道失谐 Supersaw（±14 cents）+ 低通滤波；
 *  - Arp：FM 玻璃拨弦 + 附点八分音符乒乓立体声延迟；
 *  - Bass：次低音正弦叠加二次谐波 + 滤波包络锯齿；
 *  - 鼓组与铃声送入 Schroeder 混响（4 并联梳状 + 2 串联全通），消除「干巴巴蜂鸣感」；
 *  - 切点前一小节白噪 Riser 上升音 + 切点 Whoosh 气流声 + 轻 UI 气泡点缀音。
 */
import fs from 'node:fs';
import path from 'node:path';

const SR = 48000;
const BPM = 120;
const BEAT = 60 / BPM; // 0.5s
const BAR = BEAT * 4; // 2.0s
const DURATION = 36.0;
const N = Math.round(DURATION * SR);
const SIXTEENTH = BEAT / 4; // 0.125s

const dryL = new Float32Array(N);
const dryR = new Float32Array(N);
const pluckL = new Float32Array(N);
const pluckR = new Float32Array(N);
const revL = new Float32Array(N);
const revR = new Float32Array(N);
const sidechain = new Float32Array(N);

function midiHz(m) {
  return 440 * Math.pow(2, (m - 69) / 12);
}
function idxAt(sec) {
  return Math.max(0, Math.round(sec * SR));
}
function panGains(pan) {
  const a = ((pan + 1) / 2) * (Math.PI / 2);
  return [Math.cos(a), Math.sin(a)];
}
function triggerSidechain(tSec, depth = 1) {
  const start = idxAt(tSec);
  const len = Math.round(0.28 * SR);
  for (let i = 0; i < len && start + i < N; i++) {
    const t = i / SR;
    const env = Math.exp(-t * 14) * depth;
    if (env > sidechain[start + i]) sidechain[start + i] = env;
  }
}
function mixMono(buf, tSec, mono, gain = 1, pan = 0, sidechainDepth = 0) {
  const start = idxAt(tSec);
  const [gl, gr] = panGains(pan);
  for (let i = 0; i < mono.length && start + i < N; i++) {
    let g = 1;
    if (sidechainDepth > 0) g -= sidechain[start + i] * sidechainDepth;
    const v = mono[i] * gain * g;
    buf[0][start + i] += v * gl;
    buf[1][start + i] += v * gr;
  }
}

// ---------------- 鼓组 ----------------
function addKick(tSec, gain = 1) {
  const dur = 0.32;
  const len = Math.round(dur * SR);
  const out = new Float32Array(len);
  let phase = 0;
  for (let i = 0; i < len; i++) {
    const t = i / SR;
    const f = 45 + 110 * Math.exp(-t * 42);
    phase += (2 * Math.PI * f) / SR;
    const env = Math.exp(-t * 9);
    const click = Math.exp(-t * 900) * Math.sin(2 * Math.PI * 1800 * t) * 0.35;
    const body = Math.sin(phase) * env + click;
    out[i] = Math.tanh(body * 1.6) * 0.85;
  }
  mixMono([dryL, dryR], tSec, out, 0.88 * gain, 0);
  triggerSidechain(tSec, 1);
}

function addClap(tSec, gain = 1) {
  const dur = 0.28;
  const len = Math.round(dur * SR);
  const out = new Float32Array(len);
  let last = 0;
  let bp = 0;
  for (let i = 0; i < len; i++) {
    const t = i / SR;
    const white = Math.random() * 2 - 1;
    // 简单带通：高通 + 低通组合近似
    last = last * 0.65 + white * 0.35;
    bp = last;
    const hp = white - bp;
    const bursts =
      Math.exp(-t * 95) + (t > 0.009 ? 0.85 * Math.exp(-(t - 0.009) * 95) : 0) +
      (t > 0.019 ? 0.7 * Math.exp(-(t - 0.019) * 75) : 0) +
      (t > 0.025 ? 0.55 * Math.exp(-(t - 0.025) * 22) : 0);
    const body = Math.sin(2 * Math.PI * 185 * t) * Math.exp(-t * 45) * 0.35;
    out[i] = (hp * 0.5 * bursts + body) * 0.6;
  }
  mixMono([dryL, dryR], tSec, out, 0.42 * gain, 0.04);
  mixMono([revL, revR], tSec, out, 0.3 * gain, 0.1);
}

function addHat(tSec, open = false, vel = 1, pan = 0.12) {
  const dur = open ? 0.14 : 0.045;
  const len = Math.round(dur * SR);
  const out = new Float32Array(len);
  let prev = 0;
  for (let i = 0; i < len; i++) {
    const t = i / SR;
    const white = Math.random() * 2 - 1;
    const hp = white - prev * 0.82 - (prev * 0.18);
    prev = white;
    // 金属感高频分量
    const metal = Math.sin(2 * Math.PI * 9400 * t) * 0.18 + Math.sin(2 * Math.PI * 12300 * t) * 0.12;
    const env = Math.exp(-t / (open ? 0.045 : 0.012));
    out[i] = (hp * 0.6 + metal * 0.4) * env * 0.4;
  }
  mixMono([dryL, dryR], tSec, out, 0.26 * vel, pan);
}

// ---------------- 合成器 ----------------
const CHORDS = [
  { bass: 41, notes: [53, 56, 60] }, // Fm: F3 Ab3 C4, bass F2
  { bass: 37, notes: [53, 56, 61] }, // Db/F: F3 Ab3 Db4, bass Db2
  { bass: 44, notes: [51, 56, 60] }, // Ab/Eb: Eb3 Ab3 C4, bass Ab2
  { bass: 39, notes: [51, 55, 58] }, // Eb: Eb3 G3 Bb3, bass Eb2
];

function addPadChord(tSec, durSec, notes, brightness = 1, gain = 0.14) {
  const len = Math.round(durSec * SR);
  const attack = Math.round(0.06 * SR);
  const release = Math.round(0.22 * SR);
  const outL = new Float32Array(len);
  const outR = new Float32Array(len);
  const detunes = [-12, -5, 0, 6, 13];
  let lpL = 0;
  let lpR = 0;
  const baseCut = 1600 * brightness + 900;
  for (let i = 0; i < len; i++) {
    let sL = 0;
    let sR = 0;
    for (let n = 0; n < notes.length; n++) {
      const f0 = midiHz(notes[n]);
      for (let d = 0; d < detunes.length; d++) {
        const f = f0 * Math.pow(2, detunes[d] / 1200);
        // 锯齿波（带简单 DC 校正的相位回绕）
        const ph = (((tSec + i / SR) * f + d * 0.17) % 1 + 1) % 1;
        const saw = 2 * ph - 1;
        if (d % 2 === 0) sL += saw * 0.5;
        else sR += saw * 0.5;
        sL += saw * 0.2;
        sR += saw * 0.2;
      }
    }
    // 1-pole 低通
    const alpha = Math.min(0.5, (2 * Math.PI * baseCut) / SR);
    lpL += alpha * (sL * 0.14 - lpL);
    lpR += alpha * (sR * 0.14 - lpR);
    let env = 1;
    if (i < attack) env = i / attack;
    else if (i > len - release) env = Math.max(0, (len - i) / release);
    outL[i] = lpL * env;
    outR[i] = lpR * env;
  }
  const start = idxAt(tSec);
  for (let i = 0; i < len && start + i < N; i++) {
    const g = gain * (1 - sidechain[start + i] * 0.55);
    dryL[start + i] += outL[i] * g;
    dryR[start + i] += outR[i] * g;
  }
}

function addBassNote(tSec, durSec, midi, gain = 0.42) {
  const len = Math.round(durSec * SR);
  const out = new Float32Array(len);
  const f = midiHz(midi);
  let phase = 0;
  let lp = 0;
  for (let i = 0; i < len; i++) {
    const t = i / SR;
    phase += f / SR;
    const saw = 2 * (phase % 1) - 1;
    const sub = Math.sin(2 * Math.PI * phase) + 0.35 * Math.sin(4 * Math.PI * phase);
    const cut = 220 + 1400 * Math.exp(-t * 28);
    lp += ((2 * Math.PI * cut) / SR) * (saw - lp);
    const env = Math.min(1, t / 0.004) * Math.exp(-t * 5) * (t > durSec - 0.03 ? (durSec - t) / 0.03 : 1);
    out[i] = (sub * 0.7 + lp * 0.55) * env;
  }
  const start = idxAt(tSec);
  for (let i = 0; i < len && start + i < N; i++) {
    const g = 1 - sidechain[start + i] * 0.65;
    dryL[start + i] += out[i] * gain * g;
    dryR[start + i] += out[i] * gain * g;
  }
}

function addPluck(tSec, midi, vel = 1, pan = 0) {
  const dur = 0.42;
  const len = Math.round(dur * SR);
  const out = new Float32Array(len);
  const f = midiHz(midi);
  for (let i = 0; i < len; i++) {
    const t = i / SR;
    const modIdx = 2.2 * Math.exp(-t * 28);
    const mod = Math.sin(2 * Math.PI * f * 2 * t);
    const sig = Math.sin(2 * Math.PI * f * t + modIdx * mod);
    const env = Math.min(1, t / 0.002) * Math.exp(-t * 11);
    out[i] = sig * env * 0.24;
  }
  mixMono([pluckL, pluckR], tSec, out, vel, pan);
}

function addChime(tSec, midi, gain = 0.22, pan = 0) {
  const dur = 1.8;
  const len = Math.round(dur * SR);
  const out = new Float32Array(len);
  const f = midiHz(midi);
  for (let i = 0; i < len; i++) {
    const t = i / SR;
    const sig =
      Math.sin(2 * Math.PI * f * t) * 0.65 +
      Math.sin(2 * Math.PI * f * 2.0 * t) * 0.25 * Math.exp(-t * 3) +
      Math.sin(2 * Math.PI * f * 3.01 * t) * 0.1 * Math.exp(-t * 6);
    const env = Math.min(1, t / 0.006) * Math.exp(-t * 2.4);
    out[i] = sig * env;
  }
  mixMono([pluckL, pluckR], tSec, out, gain, pan);
  mixMono([revL, revR], tSec, out, gain * 0.7, pan);
}

// ---------------- FX：Riser / Whoosh / UI Pop ----------------
function addRiser(tSec, durSec, gain = 0.3) {
  const len = Math.round(durSec * SR);
  const outL = new Float32Array(len);
  const outR = new Float32Array(len);
  let lpL = 0, lpR = 0;
  let ph = 0;
  for (let i = 0; i < len; i++) {
    const p = i / len;
    const cutoff = 500 + 6000 * p * p;
    const alpha = (2 * Math.PI * cutoff) / SR;
    const wL = Math.random() * 2 - 1;
    const wR = Math.random() * 2 - 1;
    lpL += Math.min(0.95, alpha) * (wL - lpL);
    lpR += Math.min(0.95, alpha) * (wR - lpR);
    const toneF = 220 * Math.pow(4, p);
    ph += toneF / SR;
    const tone = Math.sin(2 * Math.PI * ph) * 0.25 * p * p;
    const env = Math.pow(p, 1.8) * (1 - Math.pow(p, 40));
    outL[i] = (lpL * 0.8 + tone) * env;
    outR[i] = (lpR * 0.8 + tone) * env;
  }
  const start = idxAt(tSec);
  for (let i = 0; i < len && start + i < N; i++) {
    dryL[start + i] += outL[i] * gain;
    dryR[start + i] += outR[i] * gain;
    revL[start + i] += outL[i] * gain * 0.35;
    revR[start + i] += outR[i] * gain * 0.35;
  }
}

function addWhoosh(tSec, gain = 0.34, dir = 1) {
  const dur = 0.42;
  const len = Math.round(dur * SR);
  const start = idxAt(tSec - dur * 0.65); // 峰值落在切点正拍上
  let lpL = 0, lpR = 0;
  for (let i = 0; i < len && start + i >= 0 && start + i < N; i++) {
    if (start + i < 0) continue;
    const t = i / SR;
    const center = dur * 0.65;
    const dist = Math.abs(t - center);
    const env = Math.exp(-(dist * dist) / 0.011);
    const alpha = (2 * Math.PI * (600 + 3500 * env)) / SR;
    const wL = Math.random() * 2 - 1;
    const wR = Math.random() * 2 - 1;
    lpL += Math.min(0.9, alpha) * (wL - lpL);
    lpR += Math.min(0.9, alpha) * (wR - lpR);
    const pan = Math.max(-1, Math.min(1, dir * (t / dur - 0.5) * 2));
    const [gl, gr] = panGains(pan);
    dryL[start + i] += lpL * env * gain * gl;
    dryR[start + i] += lpR * env * gain * gr;
  }
}

function addUiPop(tSec, high = false) {
  const dur = 0.09;
  const len = Math.round(dur * SR);
  const out = new Float32Array(len);
  const f0 = high ? 1174 : 880;
  for (let i = 0; i < len; i++) {
    const t = i / SR;
    const f = f0 * (t > 0.018 ? 1.25 : 1);
    out[i] = Math.sin(2 * Math.PI * f * t) * Math.exp(-t * 38) * Math.min(1, t / 0.003) * 0.12;
  }
  mixMono([dryL, dryR], tSec, out, 1, 0.15);
}

// ---------------- Schroeder 混响（处理 revL/revR 送回总线） ----------------
function applyReverb(inL, inR) {
  const outL = new Float32Array(N);
  const outR = new Float32Array(N);
  const combsL = [1557, 1617, 1491, 1422].map((ms) => ({
    buf: new Float32Array(Math.round((ms / 1000) * SR)),
    idx: 0,
    fb: 0.82,
    damp: 0,
  }));
  const combsR = [1580, 1640, 1514, 1445].map((ms) => ({
    buf: new Float32Array(Math.round((ms / 1000) * SR)),
    idx: 0,
    fb: 0.82,
    damp: 0,
  }));
  function runCombs(combs, src, dst, gain) {
    for (let i = 0; i < N; i++) {
      const x = src[i];
      let sum = 0;
      for (const c of combs) {
        const y = c.buf[c.idx];
        c.damp = y * 0.72 + c.damp * 0.28;
        c.buf[c.idx] = x + c.damp * c.fb;
        c.idx = (c.idx + 1) % c.buf.length;
        sum += y;
      }
      dst[i] = sum * 0.25 * gain;
    }
  }
  runCombs(combsL, inL, outL, 1);
  runCombs(combsR, inR, outR, 1);
  // 串联全通扩散
  const apMs = [225, 556];
  for (const ms of apMs) {
    for (const [chIdx, arr] of [[0, outL], [1, outR]]) {
      const dlen = Math.round((ms / 1000) * SR) + chIdx * 23;
      const buf = new Float32Array(dlen);
      let idx = 0;
      for (let i = 0; i < N; i++) {
        const b = buf[idx];
        const x = arr[i];
        const y = -x + b;
        buf[idx] = x + b * 0.5;
        idx = (idx + 1) % dlen;
        arr[i] = y;
      }
    }
  }
  return [outL, outR];
}

// ---------------- 编排 ----------------
console.log('Composing 36s soundtrack at 120 BPM...');

// 和弦循环：每小节 1 个和弦（Fm, Db, Ab, Eb 循环）
const numBars = Math.ceil(DURATION / BAR);
for (let bar = 0; bar < numBars; bar++) {
  const t = bar * BAR;
  const ch = CHORDS[bar % CHORDS.length];
  // Pad 全程铺底：前 4s 低频暗一点，4~33s 明亮，33s 后只做尾音和弦
  const bright = t < 4 ? 0.45 + (t / 4) * 0.5 : t >= 33 ? 0.55 : 1.05;
  addPadChord(t, BAR + 0.25, ch.notes, bright, t >= 33 ? 0.18 : 0.16);

  // Bass（t >= 4 且 t < 33）
  if (t >= 4 && t < 33) {
    for (let s = 0; s < 16; s++) {
      const ts = t + s * SIXTEENTH;
      if (ts >= 33) break;
      // 十六分律动：0, 3, 6, 8, 11, 14 步进
      const steps = [0, 3, 6, 8, 11, 14];
      if (steps.includes(s)) {
        const oct = s === 3 || s === 11 ? 12 : 0;
        addBassNote(ts, SIXTEENTH * 1.7, ch.bass + oct, s === 0 || s === 8 ? 0.5 : 0.34);
      }
    }
  }

  // Arp 拨弦：前 4s 稀疏（八分），4~33s 十六分，33s 后回落长音
  if (t >= 2 && t < 33) {
    const pattern = [0, 1, 2, 3, 2, 1];
    const tones = [...ch.notes, ch.notes[0] + 12];
    for (let s = 0; s < 16; s++) {
      const ts = t + s * SIXTEENTH;
      if (ts >= 33) break;
      if (ts < 4 && s % 2 !== 0) continue;
      const note = tones[pattern[s % pattern.length]];
      addPluck(ts, note + 12, (s % 4 === 0 ? 0.85 : 0.55) * (ts < 4 ? 0.65 : 1), ((s % 3) - 1) * 0.35);
    }
  }

  // 鼓组：4s ~ 33s 四四拍完整进入
  if (t >= 4 && t < 33) {
    for (let beatIdx = 0; beatIdx < 4; beatIdx++) {
      const tb = t + beatIdx * BEAT;
      if (tb >= 33) break;
      addKick(tb, 1);
      if (beatIdx === 1 || beatIdx === 3) addClap(tb, 1);
      // 八分反拍开镲
      addHat(tb + BEAT / 2, true, 0.85, 0.22);
      addHat(tb, false, 0.55, -0.14);
      // 十六分碎拍
      addHat(tb + BEAT * 0.25, false, 0.38, -0.1);
      addHat(tb + BEAT * 0.75, false, 0.45, 0.14);
    }
    // 每个乐句最后一拍小军鼓滚奏填充
    if (bar % 4 === 1 || t + BAR === 10 || t + BAR === 16 || t + BAR === 22 || t + BAR === 28) {
      for (let k = 0; k < 8; k++) {
        const ts = t + BAR - BEAT + k * (BEAT / 8);
        if (ts < 32.8) addClap(ts, 0.22 + (k / 8) * 0.55);
      }
    }
  }
}

// Intro 心跳底鼓（0~4s 半拍轻柔铺垫）
for (let b = 0; b < 8; b++) {
  if (b % 2 === 0) addKick(b * BEAT, 0.55);
}

// 33s 收尾终止式和弦（Fm add9 高音点缀）
addPluck(33.0, 65, 1.0, -0.2);
addPluck(33.0, 68, 0.9, 0.2);
addPluck(33.25, 72, 0.85, 0);
addChime(0.85, 72, 0.26, 0);
addChime(0.85, 77, 0.22, 0.2);
addChime(33.0, 72, 0.32, 0);
addChime(33.0, 77, 0.28, -0.2);
addChime(33.0, 80, 0.22, 0.3);

// 场景切点 Riser + Whoosh
const sceneCuts = [4, 10, 16, 22, 28];
for (const cut of sceneCuts) {
  addRiser(cut - 1.0, 1.0, 0.24);
  addWhoosh(cut, 0.36, cut % 2 === 0 ? 1 : -1);
}
// 结尾轻上升过渡
addRiser(32.2, 0.8, 0.16);

// 轻柔 UI 气泡点缀（对齐展示节奏，克制不聒噪）
const uiTicks = [4.5, 5.5, 6.5, 10.5, 11.5, 13.0, 16.5, 18.0, 19.5, 22.5, 24.0, 25.5, 28.5, 29.5];
uiTicks.forEach((t, i) => addUiPop(t, i % 2 === 1));

// 乒乓延迟处理（Arp/铃声总线）：附点八分 0.375s 交错回声
{
  const dL = Math.round(0.375 * SR);
  const dR = Math.round(0.25 * SR);
  const fb = 0.32;
  const outL = new Float32Array(N);
  const outR = new Float32Array(N);
  let fbL = 0, fbR = 0;
  for (let i = 0; i < N; i++) {
    const sL = pluckL[i];
    const sR = pluckR[i];
    const delayL = i >= dL ? fbR : 0;
    const delayR = i >= dR ? fbL : 0;
    // 阻尼低通
    fbL = delayL * 0.7 + fbL * 0.3;
    fbR = delayR * 0.7 + fbR * 0.3;
    outL[i] = sL + delayL * fb * 2.2;
    outR[i] = sR + delayR * fb * 2.2;
  }
  for (let i = 0; i < N; i++) {
    dryL[i] += outL[i] * 0.9;
    dryR[i] += outR[i] * 0.9;
  }
}

// 混响返回
{
  const [wetL, wetR] = applyReverb(revL, revR);
  for (let i = 0; i < N; i++) {
    dryL[i] += wetL[i] * 0.55;
    dryR[i] += wetR[i] * 0.55;
  }
}

// 总线：淡入淡出 + 软限幅 + 峰值归一化到 -1.3 dBFS
let peak = 0;
for (let i = 0; i < N; i++) {
  const t = i / SR;
  const fadeIn = t < 0.12 ? t / 0.12 : 1;
  const fadeOut = t > 33.4 ? Math.max(0, Math.cos(((t - 33.4) / (DURATION - 33.4)) * (Math.PI / 2))) : 1;
  const fade = fadeIn * fadeOut;
  dryL[i] = Math.tanh(dryL[i] * 1.35) * fade;
  dryR[i] = Math.tanh(dryR[i] * 1.35) * fade;
  peak = Math.max(peak, Math.abs(dryL[i]), Math.abs(dryR[i]));
}
const targetPeak = Math.pow(10, -1.3 / 20); // ≈ 0.861
const norm = peak > 0 ? targetPeak / peak : 1;

// 写 16-bit PCM WAV
const outDir = path.resolve(process.cwd(), 'public', 'audio');
fs.mkdirSync(outDir, { recursive: true });
const outFile = path.join(outDir, 'bgm-36s.wav');
const buf = Buffer.alloc(44 + N * 4);
buf.write('RIFF', 0);
buf.writeUInt32LE(36 + N * 4, 4);
buf.write('WAVE', 8);
buf.write('fmt ', 12);
buf.writeUInt32LE(16, 16);
buf.writeUInt16LE(1, 20); // PCM
buf.writeUInt16LE(2, 22); // stereo
buf.writeUInt32LE(SR, 24);
buf.writeUInt32LE(SR * 4, 28);
buf.writeUInt16LE(4, 32);
buf.writeUInt16LE(16, 34);
buf.write('data', 36);
buf.writeUInt32LE(N * 4, 40);
for (let i = 0; i < N; i++) {
  const l = Math.max(-1, Math.min(1, dryL[i] * norm));
  const r = Math.max(-1, Math.min(1, dryR[i] * norm));
  buf.writeInt16LE(Math.round(l * 32767), 44 + i * 4);
  buf.writeInt16LE(Math.round(r * 32767), 44 + i * 4 + 2);
}
fs.writeFileSync(outFile, buf);
console.log(`Wrote ${outFile} (${(buf.length / 1024 / 1024).toFixed(2)} MB), pre-norm peak=${peak.toFixed(3)}`);
