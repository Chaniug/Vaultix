#!/usr/bin/env node
/**
 * V3《折纸的光》原创配乐 — 48s / 120BPM / 48kHz 立体声
 * 结构：Intro(暗,riser) → A(律动建立) → B(加密) → Break(外观,抽气) → C(全要素顶点) → Outro(收束)
 * 签名音 fold：带通噪声扫频 + 纸咔（与折页转场一一对应，foldCue 帧）。
 * 和声：A 小调 Am–F–C–G（Break 段 F–G–Am–Am），Outro Am(add9)。
 * 声画同步：读 src/v3/timeline.json，冲击点全部为 30 帧倍数。
 */
import fs from 'node:fs';
import path from 'node:path';

const SR = 48000;
const FPS = 30;
const SPF = SR / FPS; // 1600，整除零漂移
const BPM = 120;
const BEAT = 60 / BPM; // 0.5s（15 帧）
const DURATION = 48.0;
const N = Math.round(SR * DURATION);

const L = new Float32Array(N);
const R = new Float32Array(N);

function rand() {
  let s = 20270102;
  return () => {
    s |= 0; s = (s + 0x6d2b79f5) | 0;
    let t = Math.imul(s ^ (s >>> 15), 1 | s);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}
const rnd = rand();
const midiHz = (m) => 440 * Math.pow(2, (m - 69) / 12);

const tl = JSON.parse(fs.readFileSync(path.resolve('src/v3/timeline.json'), 'utf8'));
const frameToSample = (f) => Math.round(f * SPF);

function mixAt(startSample, left, right, pan = 0) {
  const gl = Math.min(1, 1 - Math.max(0, pan));
  const gr = Math.min(1, 1 + Math.min(0, pan));
  const a = Math.max(0, Math.min(startSample, N - 1));
  const len = Math.min(left.length, N - a);
  for (let i = 0; i < len; i++) {
    L[a + i] += left[i] * gl;
    R[a + i] += right[i] * gr;
  }
}

/** 单振荡器渲染进缓冲（可带 pitch/env 回调） */
function render(durSec, fn) {
  const n = Math.round(durSec * SR);
  const l = new Float32Array(n), r = new Float32Array(n);
  for (let i = 0; i < n; i++) {
    const t = i / SR;
    const [lv, rv] = fn(t, i / n);
    l[i] = lv; r[i] = rv;
  }
  return [l, r];
}
const envAD = (t, a, d, curve = 2.2) => (t < a ? t / a : Math.pow(Math.max(0, 1 - (t - a) / d), curve));
const onePole = (cut) => { let y = 0; return (x) => { const k = 1 - Math.exp(-2 * Math.PI * cut / SR); y += k * (x - y); return y; }; };

/* ---------------- 音色 ---------------- */

function kick(time, gain = 0.6) {
  const [l, r] = render(0.42, (t) => {
    const f = 52 * Math.exp(-t * 11) + 40;
    const e = Math.exp(-t * 7.5);
    const click = t < 0.008 ? (1 - t / 0.008) * 0.5 : 0;
    const v = Math.sin(2 * Math.PI * (f * t - 6 * Math.exp(-t * 12))) * e + click;
    return [v * gain, v * gain];
  });
  mixAt(frameToSample(time * FPS), l, r);
}

function clap(time, gain = 0.22) {
  const r_ = rand();
  const [l, r] = render(0.30, (t) => {
    let e = 0;
    for (const o of [0, 0.012, 0.024]) e += t > o ? Math.exp(-(t - o) * 42) * 0.5 : 0;
    const n = (r_() * 2 - 1);
    const bp = 0.5 + 0.5 * Math.sin(t * 2 * Math.PI * 1500);
    return [(n * e * bp) * gain, (n * e * (0.6 + 0.4 * bp)) * gain];
  });
  mixAt(frameToSample(time * FPS), l, r);
}

function hat(time, open = false, gain = 0.075, pan = 0.2) {
  const dur = open ? 0.22 : 0.05;
  const r_ = rand();
  const [l, r] = render(dur + 0.02, (t) => {
    const n = r_() * 2 - 1;
    const hp = n - 0.6 * (r_() * 2 - 1); // 粗糙高频
    return [hp * Math.exp(-t * (open ? 18 : 90)) * gain, hp * Math.exp(-t * (open ? 18 : 90)) * gain];
  });
  mixAt(frameToSample(time * FPS), l, r, pan);
}

function bass(time, midi, durSec, gain = 0.3, duck = true) {
  const f = midiHz(midi);
  const [l, r] = render(durSec + 0.05, (t, pn) => {
    const dip = duck ? 0.35 + 0.65 * Math.min(1, t / 0.09) : 1; // 让位 kick
    const e = Math.min(1, t / 0.004) * Math.exp(-t * 1.6) * dip;
    const saw = 2 * (((f * t) % 1)) - 1;
    const saw2 = 2 * (((f * 1.007 * t + 0.3) % 1)) - 1;
    return [(saw + saw2) * 0.5 * e * gain, (saw + saw2) * 0.5 * e * gain];
  });
  const lpL = onePole(320), lpR = onePole(320);
  mixAt(frameToSample(time * FPS), l.map(lpL), r.map(lpR));
}

function pluck(time, midi, gain = 0.14, pan = 0) {
  const f = midiHz(midi);
  const [l, r] = render(0.5, (t) => {
    const e = envAD(t, 0.004, 0.34);
    const tri = 2 * Math.abs(2 * (((f * t) % 1))) - 1;
    const si = Math.sin(2 * Math.PI * f * t * 2) * 0.3;
    const v = (tri * 0.7 + si) * e * gain;
    return [v * (1 - Math.max(0, pan)), v * (1 + Math.min(0, pan))];
  });
  mixAt(frameToSample(time * FPS), l, r, pan);
}

function chordPad(time, midis, durSec, gain = 0.05, cutoff = 900) {
  const lpL = onePole(cutoff), lpR = onePole(cutoff * 1.2);
  const [l, r] = render(durSec + 0.3, (t, pn) => {
    const e = Math.min(1, t / 0.6) * Math.min(1, (durSec + 0.3 - t) / 0.5);
    const lfo = 1 + 0.01 * Math.sin(2 * Math.PI * 0.7 * t);
    let lv = 0, rv = 0;
    for (let k = 0; k < midis.length; k++) {
      const f = midiHz(midis[k]);
      for (const d of [-0.004, 0.005]) {
        const saw = 2 * (((f * (1 + d) * lfo * t + k * 0.21) % 1)) - 1;
        if (k % 2 === 0) { lv += saw / (midis.length); rv += (2 * (((f * (1 + d * 1.3) * t + k * 0.33) % 1)) - 1) / midis.length; }
        else { rv += saw / midis.length; lv += (2 * (((f * (1 + d * 1.3) * t + k * 0.27) % 1)) - 1) / midis.length; }
      }
    }
    return [lv * e * gain, rv * e * gain];
  });
  mixAt(frameToSample(time * FPS), l.map(lpL), r.map(lpR));
}

function sfxImpact(frame, gain = 0.6, hero = false) {
  const [l, r] = render(hero ? 2.2 : 1.4, (t) => {
    const e = Math.exp(-t * (hero ? 2.2 : 3.4));
    const boom = Math.sin(2 * Math.PI * (60 * Math.exp(-t * 3) + 28) * t) * e;
    const n = (rnd() * 2 - 1) * Math.exp(-t * 20) * 0.5;
    const g = gain * (hero ? 1.25 : 1);
    return [(boom + n) * g, (boom + n * 0.9) * g];
  });
  mixAt(frameToSample(frame * SPF), l, r);
}

/** 签名音：折纸（带通噪声上扫 + 末端纸咔） */
function sfxFold(frame, gain = 0.24) {
  const r_ = rand();
  const [l, r] = render(0.4, (t, pn) => {
    const sweep = 500 + 2600 * Math.pow(pn, 1.4);
    const bp = Math.sin(2 * Math.PI * sweep * t) * (rnd() * 2 - 1);
    const e = Math.sin(pn * Math.PI) * 0.8 + (pn > 0.82 ? (rnd() * 2 - 1) * 0.7 * (1 - (pn - 0.82) / 0.18) : 0);
    const v = (bp * 0.4 + e * 0.6) * Math.min(1, pn / 0.06) * Math.exp(-pn * 1.4) * gain;
    return [v, v * 0.9];
  });
  mixAt(frameToSample(frame * SPF), l, r);
}

function sfxWhoosh(frame, durFrames = 16, gain = 0.2) {
  const dur = durFrames / FPS;
  const r_ = rand();
  const [l, r] = render(dur + 0.1, (t, pn) => {
    const n = r_() * 2 - 1;
    const bp = 0.4 + 0.6 * Math.sin(pn * Math.PI);
    const v = n * bp * Math.sin(pn * Math.PI) * gain;
    return [v, v * 0.85];
  });
  mixAt(frameToSample(frame * SPF), l, r);
}

function sfxPop(frame, gain = 0.18, pitch = 1) {
  const [l, r] = render(0.16, (t) => {
    const f = 620 * pitch * Math.exp(-t * 4) + 200;
    const e = Math.exp(-t * 26);
    const v = Math.sin(2 * Math.PI * f * t) * e * gain;
    return [v, v * 0.9];
  });
  mixAt(frameToSample(frame * SPF), l, r);
}

function sfxTick(frame, gain = 0.16) {
  const [l, r] = render(0.05, (t) => {
    const v = (rnd() * 2 - 1) * Math.exp(-t * 130) * gain;
    return [v, v];
  });
  mixAt(frameToSample(frame * SPF), l, r, 0.35);
}

function sfxType(frame, gain = 0.09) {
  const [l, r] = render(0.04, (t) => {
    const v = (rnd() * 2 - 1) * Math.exp(-t * 160) * gain;
    return [v, v * 0.8];
  });
  mixAt(frameToSample(frame * SPF), l, r, -0.3);
}

function sfxChime(frame, gain = 0.12, midi = 81) {
  const f = midiHz(midi);
  const [l, r] = render(2.2, (t) => {
    const e = Math.exp(-t * 1.8);
    const mod = Math.sin(2 * Math.PI * f * 3.01 * t) * 1.8;
    const v = Math.sin(2 * Math.PI * f * t + mod) * e * gain;
    return [v, v * 0.92];
  });
  mixAt(frameToSample(frame * SPF), l, r);
}

function sfxRiser(fromFrame, toFrame, gain = 0.15) {
  const dur = (toFrame - fromFrame) / FPS;
  const [l, r] = render(dur, (t, pn) => {
    const f0 = 180, f1 = 1400;
    const f = f0 + (f1 - f0) * Math.pow(pn, 1.6);
    const ph = f0 * t + ((f1 - f0) / (1.6 * dur)) * Math.pow(t, 1.6);
    const saw = 2 * (((ph) % 1)) - 1;
    const n = (rnd() * 2 - 1) * 0.5;
    const v = (saw * 0.4 + n * 0.6) * Math.pow(pn, 1.3) * gain;
    return [v, v * 0.9];
  });
  mixAt(frameToSample(fromFrame * SPF), l, r);
}

function subDrop(frame, gain = 0.4) {
  const [l, r] = render(1.6, (t) => {
    const f = 70 * Math.exp(-t * 1.8) + 24;
    const e = Math.min(1, t / 0.02) * Math.exp(-t * 1.6);
    return [Math.sin(2 * Math.PI * f * t) * e * gain, Math.sin(2 * Math.PI * f * t) * e * gain];
  });
  mixAt(frameToSample(frame * SPF), l, r);
}

/* ---------------- 编曲 ---------------- */
// 小节（2s / 60帧）网格；Am F C G 循环
const PROG = [
  { root: 45, chord: [57, 60, 64] }, // Am
  { root: 41, chord: [53, 57, 60] }, // F
  { root: 48, chord: [55, 60, 64] }, // C
  { root: 43, chord: [55, 59, 62] }, // G
];
const barAt = (sec) => Math.floor(sec / 2);
const progAt = (sec) => PROG[barAt(sec) % 4];

const sec = (f) => f / FPS;
const S = Object.fromEntries(tl.scenes.map((s) => [s.id, s]));
const introEnd = sec(S.list.start);      // 5
const breakStart = sec(S.appearance.start); // 27
const cStart = sec(S.honor.start);          // 31
const outroStart = sec(S.outro.start);      // 43

// —— Intro 0–5s：sub drone + 暗 pad + 心跳 + riser
chordPad(0, [45, 48, 52], introEnd, 0.062, 420);
bass(0, 33, introEnd - 0.1, 0.22, false); // A1 drone
for (let b = 0; b < introEnd / BEAT; b += 2) kick(b * BEAT + 0.02, 0.34);
hat(introEnd - BEAT, true, 0.06);
tl.sfx.risers.forEach((r) => sfxRiser(r.from, r.to, 0.16));

// —— A/B/C 段律动（5 → 43s）
for (let t = introEnd; t < outroStart; t += BEAT) {
  const bar = barAt(t);
  const inBreak = t >= breakStart && t < cStart;
  const beatIdx = Math.round((t / BEAT) % 4);
  if (!inBreak && !(beatIdx === 0 && t >= cStart && bar % 4 === 3)) kick(t, t < breakStart ? 0.5 : 0.58);
  if (inBreak) { if (beatIdx === 0) kick(t, 0.3); }
  if (beatIdx === 1 || beatIdx === 3) clap(t, inBreak ? 0 : 0.2);
  hat(t + BEAT / 2, false, inBreak ? 0.045 : 0.07, 0.2);
  if (!inBreak) hat(t + BEAT / 4, false, 0.03, -0.25);
}
// bass：每半拍，根音/五度律动
for (let t = introEnd; t < outroStart; t += BEAT / 2) {
  const inBreak = t >= breakStart && t < cStart;
  if (inBreak) continue;
  const p = progAt(t);
  const oct = Math.round(t / BEAT) % 2 === 0 ? 0 : 12;
  bass(t, p.root - 12 + oct, BEAT / 2 - 0.02, t >= cStart ? 0.3 : 0.26);
}
// pad：每小节
for (let bar = barAt(introEnd); bar < barAt(outroStart) + 1; bar++) {
  const t = bar * 2;
  if (t >= outroStart) break;
  const p = PROG[bar % 4];
  const inBreak = t >= breakStart && t < cStart;
  chordPad(t, p.chord.map((m) => m + 12), 2.1, inBreak ? 0.075 : 0.05, inBreak ? 1400 : 900);
}
// pluck 琶音：A 小调五声，16 分；Break 段上移八度稀疏
const PENTA = [69, 72, 74, 76, 79, 81, 84];
let pi = 0;
for (let t = introEnd + 0.25; t < outroStart; t += BEAT / 4) {
  const inBreak = t >= breakStart && t < cStart;
  if (inBreak && Math.round(t / (BEAT / 4)) % 2 === 0) { pi++; continue; }
  if (t >= sec(S.story.start) && Math.round(t / (BEAT / 4)) % 4 !== 0) { pi++; continue; } // story 段留白给台词感
  pluck(t, PENTA[pi % PENTA.length], inBreak ? 0.1 : 0.13, (pi % 2 === 0 ? 0.3 : -0.3));
  pi++;
}
// C 段加花：snare roll 在每 4 小节末（security 前）
for (let f = sec(S.security.start) * FPS - 8; f < sec(S.security.start) * FPS; f += 2) sfxTick(f, 0.1 + (f % 16) * 0.008);

// —— Outro 43–48s：收束
chordPad(outroStart, [57, 60, 64, 71], DURATION - outroStart - 0.4, 0.085, 700); // Am add9
bass(outroStart, 33, DURATION - outroStart - 0.5, 0.2, false);
kick(outroStart + 0.02, 0.5);
kick(outroStart + 1.0, 0.4);
tl.sfx.subDrop.forEach((f) => subDrop(f));

// ---------------- SFX（全部对齐 timeline.json） ----------------
tl.sfx.foldCue.forEach((f) => sfxFold(f, 0.26));
tl.sfx.impacts.forEach((f) => sfxImpact(f, f === 1290 ? 0.5 : 0.62));
tl.sfx.heroImpact.forEach((f) => sfxImpact(f, 0.7, true));
tl.sfx.softImpacts.forEach((f) => sfxImpact(f, 0.4));
tl.sfx.whooshes.forEach((f) => sfxWhoosh(f, 16, 0.2));
tl.sfx.pops.forEach((f, i) => sfxPop(f, 0.16, 1 + (i % 3) * 0.14));
tl.sfx.ticks.forEach((f) => sfxTick(f, 0.15));
tl.sfx.chimes.forEach((f, i) => sfxChime(f, 0.12, [81, 76, 79, 84][i % 4]));
(tl.sfx.typeRange || []).forEach((r) => { for (let f = r.from; f <= r.to; f += r.step) sfxType(f); });
if (tl.sfx.silenceGap) {
  const [g0, g1] = tl.sfx.silenceGap;
  const s0 = frameToSample(g0), s1 = frameToSample(g1);
  for (let i = s0; i < s1 && i < N; i++) { L[i] *= Math.max(0, 1 - (i - s0) / Math.max(1, (s1 - s0) * 0.4)); R[i] = L[i]; }
}

/* ---------------- 输出 ---------------- */
for (let i = 0; i < N; i++) { L[i] = Math.max(-1, Math.min(1, L[i])); R[i] = Math.max(-1, Math.min(1, R[i])); }
let peak = 0;
for (let i = 0; i < N; i++) peak = Math.max(peak, Math.abs(L[i]), Math.abs(R[i]));
const norm = (peak > 0 ? Math.pow(10, -1.2 / 20) : 1) / (peak || 1);
const fadeLen = Math.round(0.8 * SR);
for (let i = 0; i < N; i++) {
  const fade = i > N - fadeLen ? (N - i) / fadeLen : 1;
  L[i] *= norm * fade; R[i] *= norm * fade;
}

const outDir = path.resolve('public/audio');
fs.mkdirSync(outDir, { recursive: true });
const outFile = path.join(outDir, 'bgm-v3-48s.wav');
const dataBytes = N * 4;
const buf = Buffer.alloc(44 + dataBytes);
buf.write('RIFF', 0); buf.writeUInt32LE(36 + dataBytes, 4); buf.write('WAVE', 8);
buf.write('fmt ', 12); buf.writeUInt32LE(16, 16); buf.writeUInt16LE(1, 20); buf.writeUInt16LE(2, 22);
buf.writeUInt32LE(SR, 24); buf.writeUInt32LE(SR * 4, 28); buf.writeUInt16LE(4, 32); buf.writeUInt16LE(16, 34);
buf.write('data', 36); buf.writeUInt32LE(dataBytes, 40);
for (let i = 0; i < N; i++) {
  const lv = Math.max(-32768, Math.min(32767, Math.round(L[i] * 32767)));
  const rv = Math.max(-32768, Math.min(32767, Math.round(R[i] * 32767)));
  buf.writeInt16LE(lv, 44 + i * 4);
  buf.writeInt16LE(rv, 44 + i * 4 + 2);
}
fs.writeFileSync(outFile, buf);
console.log('WROTE', outFile, (44 + dataBytes / 2), 'bytes ~', DURATION, 's peak', (peak * norm).toFixed(3));
