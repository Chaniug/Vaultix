#!/usr/bin/env python3
"""Vaultix 宣传片 V4 配乐：「Pulse & Light」96 BPM / 52s。

真实音色：FluidSynth + FluidR3_GM.sf2（钢琴 / 弦乐 / 低音 / 钟琴），
叠加 Python 合成的干爽低频 kick、木质 rim、轻 shaker 与转场 impact。
结构：每 5s（2 小节）一幕，与 promo/src/v4/timeline.json 严格对齐。
输出：public/audio/bgm-v4-52s.wav（48kHz 立体声，被 .gitignore 忽略）。
"""
from __future__ import annotations

import math
import os
import struct
import subprocess
import wave
from pathlib import Path

import numpy as np

SR = 48000
DUR = 52.0
BPM = 96.0
BEAT = 60.0 / BPM          # 0.625 s
BAR = BEAT * 4             # 2.5 s
ACT = BAR * 2              # 5.0 s
N = int(SR * DUR)

ROOT = Path(__file__).resolve().parents[1]
TMP_MID = ROOT / "public" / "audio" / "v4-score.mid"
TMP_SF2 = ROOT / "public" / "audio" / "v4-soundfont.wav"
OUT_WAV = ROOT / "public" / "audio" / "bgm-v4-52s.wav"
SF2 = "/usr/share/sounds/sf2/FluidR3_GM.sf2"


# ---------- SMF (MIDI) writer ----------
def vlq(v: int) -> bytes:
    out = [v & 0x7F]
    v >>= 7
    while v:
        out.append((v & 0x7F) | 0x80)
        v >>= 7
    return bytes(reversed(out))


def chunk(kind: bytes, data: bytes) -> bytes:
    return kind + struct.pack(">I", len(data)) + data


class Midi:
    def __init__(self) -> None:
        self.tracks: list[list[tuple[int, bytes]]] = []

    def add(self, ch: int, events: list[tuple[float, bytes]]) -> None:
        # 480 ticks = 1 quarter note；BEAT=0.625s ⇒ 1s = 768 ticks
        self.tracks.append(sorted([(int(round(t * 480 / BEAT)), b) for t, b in events], key=lambda x: x[0]))

    def note(self, ch: int, t: float, dur: float, pitch: int, vel: int) -> list[tuple[float, bytes]]:
        return [
            (t, bytes([0x90 | ch, pitch, vel])),
            (t + dur, bytes([0x80 | ch, pitch, 0])),
        ]

    def program(self, ch: int, prog: int) -> bytes:
        return bytes([0xC0 | ch, prog])

    def write(self, path: Path) -> None:
        head = b"MThd" + struct.pack(">IHHH", 6, 0, len(self.tracks) + 1, 480)
        tempo = chunk(b"MTrk", vlq(0) + bytes([0xFF, 0x51, 0x03]) +
                      int(round(60_000_000 / BPM)).to_bytes(3, "big") +
                      vlq(0) + bytes([0xFF, 0x2F, 0x00]))
        bodies = [tempo]
        for evs in self.tracks:
            data = b""
            last = 0
            for tick, msg in evs:
                data += vlq(tick - last) + msg
                last = tick
            data += vlq(0) + bytes([0xFF, 0x2F, 0x00])
            bodies.append(chunk(b"MTrk", data))
        path.write_bytes(head + b"".join(bodies))


def pcs_to_notes(pcs: list[int], base: int, count: int) -> list[int]:
    return [base + 12 * ((pc - (base % 12) + 12) % 12) // 12 + pc + 12 * k
            for k in range(3) for pc in pcs][:count]


def chord_notes(pcs: list[int], low: int, high: int) -> list[int]:
    out = []
    for octv in range(2, 7):
        for pc in pcs:
            n = 12 * octv + pc
            if low <= n <= high:
                out.append(n)
    return sorted(out)


# 每幕和弦（5s 一幕，与画面配色章节一一对应）
ACTS = [
    # (和弦名, 音级, 低音, 强度 0..1, 旋律音序列)
    ("Cmaj9",  [0, 4, 7, 11, 2], 36, 0.55, [67, 72, 74, 76]),   # 0 序 · 黑银
    ("Fmaj9",  [5, 9, 0, 4, 7],  41, 0.72, [72, 76, 79, 77]),   # 1 收纳 · 暖白靛
    ("Am9",    [9, 0, 4, 7, 11], 45, 0.78, [76, 79, 81, 79]),   # 2 一键 · 靛蓝
    ("G6/9",   [7, 11, 2, 4, 9], 43, 0.82, [74, 79, 81, 83]),   # 3 验证 · 翡翠
    ("Fmaj7",  [5, 9, 0, 4],     41, 0.95, [77, 81, 84, 86]),   # 4 形态 · 四色快切
    ("Cmaj9",  [0, 4, 7, 11, 2], 36, 0.86, [79, 76, 74, 72]),   # 5 随色 · 粉黄薄荷
    ("Em9",    [4, 7, 11, 2, 6], 40, 0.84, [79, 83, 86, 83]),   # 6 通透 · 冰川
    ("Am9",    [9, 0, 4, 7, 11], 45, 0.86, [76, 72, 69, 72]),   # 7 安全 · 纯黑银
    ("Fmaj9",  [5, 9, 0, 4, 7],  41, 0.96, [77, 81, 84, 81]),   # 8 三承诺 · 暖白三色
    ("Cmaj9",  [0, 4, 7, 11, 2], 36, 0.98, [79, 84, 83, 79]),   # 9 落版 · 多色汇聚
]


def build_score() -> Midi:
    m = Midi()
    bass: list[tuple[float, bytes]] = []
    strings: list[tuple[float, bytes]] = []
    piano: list[tuple[float, bytes]] = []
    bells: list[tuple[float, bytes]] = []

    for idx, (_, pcs, root, energy, mel) in enumerate(ACTS):
        t0 = idx * ACT
        pad_pcs = chord_notes(pcs, 48, 76)
        # 弦乐铺底：整幕长音，交叠 0.12s，渐入由 velocities 阶梯模拟
        for i, n in enumerate(pad_pcs[:6]):
            vel = int(52 + 28 * energy) if idx > 0 else int(28 + 22 * energy)
            strings += m.note(1, t0 + (i % 3) * 0.03, ACT - 0.12, n, vel)
        # 低音：每拍稳健脉冲（第 1 拍根音，第 3 拍五度），序章只从 2.5s 进入
        n_beats = 8
        for b in range(n_beats):
            bt = t0 + b * BEAT
            if idx == 0 and b < 4:
                continue
            pitch = root if b % 4 in (0, 2, 3) else root + 7
            if idx == 7 and b == 4:   # 安全幕的「0」落点，降八度加重
                pitch = root - 12
            vel = int((52 + 40 * energy) * (1.0 if b % 4 == 0 else 0.78))
            bass += m.note(0, bt, BEAT * 0.82, pitch, vel)

        # 钢琴：分解和弦（八分音符的呼吸感）+ 每幕旋律动机
        arp = chord_notes(pcs, 60, 84)
        if idx == 0:
            arp_steps = [0, 2, 4, 6, 8, 10, 12, 14]
        else:
            arp_steps = list(range(16))
        for s in arp_steps:
            at = t0 + s * (BEAT / 2)
            if idx == 0 and at < 0.35:
                continue
            if idx == 9 and s >= 12:
                continue  # 落版留白给尾音
            n = arp[s % len(arp)] if arp else 72
            vel = int((40 + 38 * energy) * (1.0 if s % 4 == 0 else 0.68))
            piano += m.note(2, at, BEAT * 0.92, n, vel)
        # 旋律：每幕前半句 + 后半句变奏
        mel_times = [0.0, 1.25, 2.5, 3.75] if idx != 4 else [0.0, 1.25, 2.5, 3.75]
        for j, n in enumerate(mel):
            at = t0 + mel_times[j]
            if idx == 9 and j >= 2:
                at = t0 + mel_times[j]
            piano += m.note(2, at, BEAT * (1.4 if j == 3 else 0.75), n, int(56 + 34 * energy))

        # 形态幕（20–25s）：四色快切，钟琴每 1.25s 一个明亮音
        if idx == 4:
            for k in range(4):
                bells += m.note(3, t0 + k * 1.25, 1.05, [84, 86, 88, 91][k], 74)
        if idx == 8:
            for k, n in enumerate([84, 88, 91]):
                bells += m.note(3, t0 + k * 1.25 + 0.4, 0.8, n, 56)

    # 最后一幕尾音：50s 落一个温暖 Cmaj9 和弦，自然延音到 52s
    for n in [48, 55, 60, 64, 67, 71, 74]:
        strings += m.note(1, 50.0, 1.98, n, 68)
    for n in [72, 76, 79, 83, 86]:
        piano += m.note(2, 50.0, 1.96, n, 78)

    evs_b = [(0.0, m.program(0, 32))] + bass     # Acoustic Bass
    evs_s = [(0.0, m.program(1, 48))] + strings  # String Ensemble 1
    evs_p = [(0.0, m.program(2, 0))] + piano     # Acoustic Grand Piano
    evs_g = [(0.0, m.program(3, 9))] + bells     # Glockenspiel
    m.tracks = []
    m.add(0, evs_b)
    m.add(1, evs_s)
    m.add(2, evs_p)
    m.add(3, evs_g)
    return m


def read_wav_stereo(path: Path) -> np.ndarray:
    with wave.open(str(path), "rb") as w:
        assert w.getnchannels() == 2 and w.getsampwidth() == 2
        raw = w.readframes(w.getnframes())
        arr = np.frombuffer(raw, dtype="<i2").astype(np.float64).reshape(-1, 2) / 32768.0
    if len(arr) < N:
        arr = np.pad(arr, ((0, N - len(arr)), (0, 0)))
    return arr[:N]


def add(buf: np.ndarray, start_s: float, sig: np.ndarray, pan: float = 0.0, gain: float = 1.0) -> None:
    i = int(round(start_s * SR))
    if i >= len(buf):
        return
    j = min(len(buf), i + len(sig))
    seg = sig[: j - i] * gain
    if seg.ndim == 1:
        l = math.cos((pan + 1) * math.pi / 4)
        r = math.sin((pan + 1) * math.pi / 4)
        buf[i:j, 0] += seg * l
        buf[i:j, 1] += seg * r
    else:
        buf[i:j] += seg


def kick() -> np.ndarray:
    t = np.arange(int(0.30 * SR)) / SR
    f = 48 + 105 * np.exp(-t * 28)
    phase = 2 * np.pi * np.cumsum(f) / SR
    env = np.exp(-t * 12) * (1 - np.exp(-t * 350))
    return (np.sin(phase) * env * 0.92).astype(np.float64)


def rim() -> np.ndarray:
    t = np.arange(int(0.085 * SR)) / SR
    noise = np.random.default_rng(17).standard_normal(len(t))
    # 木质短击：带通感的正弦叠加 + 短噪声
    tone = (np.sin(2 * np.pi * 1180 * t) * 0.55 + np.sin(2 * np.pi * 2130 * t) * 0.3)
    env = np.exp(-t * 68) * (1 - np.exp(-t * 900))
    return ((tone + noise * 0.16) * env).astype(np.float64)


def shaker() -> np.ndarray:
    t = np.arange(int(0.075 * SR)) / SR
    noise = np.random.default_rng(29).standard_normal(len(t))
    hp = np.diff(noise, prepend=0)
    env = np.exp(-t * 52) * (1 - np.exp(-t * 700))
    return (hp * env * 0.28).astype(np.float64)


def impact() -> np.ndarray:
    t = np.arange(int(0.75 * SR)) / SR
    f = 58 + 40 * np.exp(-t * 7)
    phase = 2 * np.pi * np.cumsum(f) / SR
    sub = np.sin(phase) * np.exp(-t * 5.2) * (1 - np.exp(-t * 160))
    air = np.random.default_rng(43).standard_normal(len(t))
    air = np.convolve(air, np.ones(24) / 24, mode="same") * np.exp(-t * 9) * 0.11
    return sub * 0.55 + air


def swell(dur_s: float = 0.55) -> np.ndarray:
    t = np.arange(int(dur_s * SR)) / SR
    noise = np.random.default_rng(61).standard_normal(len(t))
    noise = np.convolve(noise, np.ones(8) / 8, mode="same")
    env = (t / dur_s) ** 2.4 * np.exp(-(1 - t / dur_s) * 0.7)
    return noise * env * 0.14


def main() -> None:
    OUT_WAV.parent.mkdir(parents=True, exist_ok=True)
    build_score().write(TMP_MID)
    cmd = [
        "fluidsynth", "-ni", "-l", "-r", str(SR), "-g", "0.85",
        "-o", "synth.reverb.active=yes",
        "-o", "synth.reverb.room-size=0.62",
        "-o", "synth.reverb.damp=0.42",
        "-o", "synth.reverb.width=0.72",
        "-o", "synth.reverb.level=0.38",
        "-o", "synth.chorus.active=yes",
        "-F", str(TMP_SF2), SF2, str(TMP_MID),
    ]
    subprocess.run(cmd, check=True, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE)
    bed = read_wav_stereo(TMP_SF2)
    mix = bed * 0.78

    k, r, s, imp = kick(), rim(), shaker(), impact()
    for act in range(10):
        t0 = act * ACT
        # 幕起点：干净的 impact + 0.5s 前的轻微 swell
        if act > 0:
            add(mix, t0 - 0.55, swell(), pan=-0.15, gain=0.85)
            add(mix, t0, imp, gain=0.42 if act not in (4, 9) else 0.62)
        energy = ACTS[act][3]
        for b in range(8):
            bt = t0 + b * BEAT
            if act == 0 and b < 4:
                continue
            # 每拍轻 kick，1、3 拍更实；形态幕与落版更有推进
            g = 0.34 * energy * (1.0 if b % 2 == 0 else 0.58)
            add(mix, bt, k, gain=g)
            if b % 2 == 1:
                add(mix, bt, r, pan=0.18, gain=0.24 * energy)
            # 反拍 shaker：灵动但不急促，序章/安全幕收着
            if act not in (0, 7):
                add(mix, bt + BEAT / 2, s, pan=-0.3 if b % 2 == 0 else 0.3,
                    gain=0.22 * energy)
        if act == 4:  # 四色快切的小卡点
            for q in range(1, 4):
                add(mix, t0 + q * 1.25, r, pan=(-0.35, 0.35, -0.15)[q - 1], gain=0.30)

    # 首尾淡入淡出 + 温和软限幅 + 响度归一
    fade_in = np.minimum(1.0, np.arange(N) / (0.35 * SR))
    fade_out = np.minimum(1.0, (N - np.arange(N)) / (0.55 * SR))
    mix *= (fade_in * fade_out)[:, None]
    peak = np.max(np.abs(mix))
    if peak > 0:
        mix = mix / peak * 0.94
    mix = np.tanh(mix * 1.06) / np.tanh(1.06) * 0.96

    pcm = np.clip(mix * 32767, -32768, 32767).astype("<i2")
    with wave.open(str(OUT_WAV), "wb") as w:
        w.setnchannels(2)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(pcm.tobytes())
    print(f"OK {OUT_WAV}  {DUR:.1f}s  {BPM:.0f}BPM  peak={np.max(np.abs(mix)):.3f}")


if __name__ == "__main__":
    main()
