"""
능력자 대전 sounds, worker D's share (the mind-game abilities), synthesized like sounds.py (numpy, original, nothing
sampled) and written by `python3 -I sounds.py --ability-only` as stsv:ability.<id>.<kind> (Fx.sound(at, "<id>.<kind>")).
Each clip is short (<= 1.5 s), mono, deterministic (fixed seeds).

  gambler.roll       the die tumbling: a dry wooden clatter, quick knocks thinning out like a die losing speed
  gambler.land       the die stops: a hollow knock, then a bright little bell (the face is up)
  gambler.jackpot    대박 / 6: a sparkling major arpeggio up, coins shimmering over it
  gambler.bust       쪽박 / 1: a sour two-note buzzer sagging down
  gambler.wheel      올인's wheel: a ratchet ticking round, slowing down as it goes
  disguise.poof      the prop appears / vanishes: a soft smoke puff with a cartoon "pop" in it
  disguise.ambush    out of the disguise: a sharp rising stab, a jester's bell jingle on top
  disguise.steal     능력 복사: a swirl sucked inward (noise sweeping up), a hollow two-tone chime as the mask lands
  curse.hex          the curse cast: a whispering breath through a low dissonant drone (a tritone)
  curse.pierce       the needle's prick: a thin metallic tick with a ringing tail
  curse.ban          금제: a heavy seal stamp, a rattle of chain, a dark cluster chord that hangs
  curse.breach       a ban broken: a snap and a short dissonant sting
  mirror.chime       a glint: a glassy inharmonic ping
  mirror.wall        반사막 rising: a shimmering glass swell, bright partials climbing
  mirror.shatter     glass breaking: a cracking burst and tinkling shards falling
  mirror.payback     되갚음: a reversed swell sucking in, then a hard glass crack
  vampire.swarm      박쥐 떼: a flurry of leathery wing beats sweeping past
  vampire.drain      a sip: a soft low throb gliding down (a heartbeat felt, not heard)
  vampire.night      피의 밤: two deep heartbeats under a dark swelling choir-like drone
  clone.split        a clone steps out: a doubled shimmer (two tones beating against each other)
  clone.shatter      a clone bursts: a cyan glass pop, lower and rounder than the mirror's
  clone.maze         거울 미궁: a whoosh folding into a flanged chord (many of the same note slightly apart)
"""

import numpy as np

import sounds as S

SR = S.SR

NAMES = [("gambler", "roll"), ("gambler", "land"), ("gambler", "jackpot"), ("gambler", "bust"), ("gambler", "wheel"),
         ("disguise", "poof"), ("disguise", "ambush"), ("disguise", "steal"),
         ("curse", "hex"), ("curse", "pierce"), ("curse", "ban"), ("curse", "breach"),
         ("mirror", "chime"), ("mirror", "wall"), ("mirror", "shatter"), ("mirror", "payback"),
         ("vampire", "swarm"), ("vampire", "drain"), ("vampire", "night"),
         ("clone", "split"), ("clone", "shatter"), ("clone", "maze")]


# ----------------------------------------------------------------------------------------------
# Helpers
# ----------------------------------------------------------------------------------------------

def _rms(x):
    return np.sqrt(np.mean(x ** 2)) + 1e-12


def _unit(x):
    return x / _rms(x)


def _env(t, attack, release, length):
    up = np.clip(t / max(attack, 1e-6), 0, 1)
    down = np.clip((length - t) / max(release, 1e-6), 0, 1)
    return up * down


def _tone(freq, harmonics):
    """A tone following freq (Hz, array or number), harmonic weights [1st, 2nd, ...]."""
    freq = np.asarray(freq, dtype=float)
    ph = 2 * np.pi * np.cumsum(freq) / SR
    out = np.zeros_like(ph)
    for k, w in enumerate(harmonics, start=1):
        out += w * np.sin(k * ph)
    return out


def _bell(t, f0, partials, decay):
    """A struck bell / glass: inharmonic partials (ratio, weight, decay factor) dying away."""
    out = np.zeros_like(t)
    for ratio, w, d in partials:
        f = f0 * ratio
        if f > SR / 2 * 0.95:
            continue
        out += w * np.sin(2 * np.pi * f * t) * np.exp(-t / (decay * d))
    return out


def _band(rng, n, lo, hi):
    """Noise band-limited to lo..hi Hz, unit RMS."""
    x = rng.standard_normal(n)
    return _unit(S.eq(x, lambda f: S.highpass(f, lo, 2) * S.lowpass(f, hi, 2)))


def _knock(rng, length, f, decay, bright=0.5):
    """A short hollow knock: a damped low tone and a click of noise."""
    t = S.t_axis(length)
    body = np.sin(2 * np.pi * f * t) * np.exp(-t / decay) + 0.4 * np.sin(2 * np.pi * f * 2.3 * t) * np.exp(-t / (decay * 0.5))
    click = _band(rng, len(t), 1200, 6000) * np.exp(-t / 0.004)
    return body + bright * click


def _place(out, clip, at):
    i = int(at * SR)
    if i >= len(out):
        return
    n = min(len(clip), len(out) - i)
    out[i:i + n] += clip[:n]


def _fade(x, ms=8):
    """A 1 ms fade-in (keeps the transients), an ms fade-out: no click at either end."""
    a, n = int(SR * 0.001), int(SR * ms / 1000)
    if len(x) > a + n:
        x[:a] *= np.linspace(0, 1, a)
        x[-n:] *= np.linspace(1, 0, n)
    return x


def _done(x, level):
    return S.normalize(_fade(np.array(x, dtype=float)), level)


# ----------------------------------------------------------------------------------------------
# 도박사
# ----------------------------------------------------------------------------------------------

def gambler_roll():
    length = 0.7
    out = np.zeros(int(length * SR))
    rng = np.random.default_rng(501)
    at, gap = 0.0, 0.035
    while at < length - 0.08:
        f = rng.uniform(380, 620)
        _place(out, _knock(rng, 0.07, f, 0.012, 0.8) * rng.uniform(0.5, 1.0) * (1 - at / length * 0.6), at)
        at += gap * rng.uniform(0.7, 1.3)
        gap *= 1.18
    return _done(out, 0.85)


def gambler_land():
    length = 0.9
    t = S.t_axis(length)
    rng = np.random.default_rng(502)
    out = np.zeros_like(t)
    _place(out, _knock(rng, 0.15, 260, 0.03, 0.9) * 1.4, 0.0)
    ding = _bell(S.t_axis(0.8), 1568, [(1, 1.0, 1.0), (2.01, 0.35, 0.5), (3.0, 0.2, 0.3), (4.2, 0.1, 0.2)], 0.35)
    _place(out, ding * 0.55, 0.07)
    return _done(out, 0.85)


def gambler_jackpot():
    length = 1.3
    t = S.t_axis(length)
    rng = np.random.default_rng(503)
    out = np.zeros_like(t)
    notes = [523.25, 659.25, 783.99, 1046.5, 1318.5, 1568.0]
    for i, f in enumerate(notes):
        tt = S.t_axis(0.9)
        s = _bell(tt, f, [(1, 1.0, 1.0), (2, 0.4, 0.6), (3, 0.15, 0.4)], 0.28)
        _place(out, s * (0.7 + 0.06 * i), i * 0.07)
    # the last chord, held a little, and a shimmer of coins over everything
    chord = sum(_bell(S.t_axis(0.8), f, [(1, 1.0, 1.0), (2, 0.3, 0.6)], 0.4) for f in (1046.5, 1318.5, 1568.0))
    _place(out, chord * 0.5, 0.45)
    coins = _band(rng, len(t), 4000, 9000) * (rng.random(len(t)) > 0.996) * 6
    coins = S.eq(coins, lambda f: S.peak(f, 6500, 1500, 1.5))
    out += 0.25 * coins * np.exp(-t / 0.6)
    return _done(out * _env(t, 0.002, 0.2, length), 0.85)


def gambler_bust():
    length = 1.0
    t = S.t_axis(length)
    k = t / length
    f = np.where(t < 0.35, 233.0, 207.6) * (1 - 0.06 * np.clip((t - 0.5) / 0.5, 0, 1))
    x = _tone(f, [1.0, 0.8, 0.6, 0.45, 0.35, 0.25, 0.15])
    gate = np.clip(np.sin(np.pi * np.clip(t / 0.33, 0, 1)) * 4, 0, 1) * (t < 0.33) + np.clip(np.sin(np.pi * np.clip((t - 0.38) / 0.6, 0, 1)) * 4, 0, 1) * (t >= 0.38)
    x = np.tanh(1.8 * _unit(x)) * gate * (1 - 0.3 * k)
    return _done(x, 0.55)


def gambler_wheel():
    length = 1.1
    out = np.zeros(int(length * SR))
    rng = np.random.default_rng(505)
    at, gap = 0.0, 0.03
    while at < length - 0.05:
        tick = _bell(S.t_axis(0.05), 2600 + rng.uniform(-80, 80), [(1, 1.0, 1.0), (1.7, 0.5, 0.6)], 0.008)
        tick += 0.6 * _band(rng, len(tick), 2000, 8000) * np.exp(-S.t_axis(0.05) / 0.002)
        _place(out, tick, at)
        at += gap
        gap *= 1.09
    return _done(out, 0.8)


# ----------------------------------------------------------------------------------------------
# 변장술사
# ----------------------------------------------------------------------------------------------

def disguise_poof():
    length = 0.55
    t = S.t_axis(length)
    rng = np.random.default_rng(511)
    puff = _band(rng, len(t), 200, 3000) * np.exp(-t / 0.12) * _env(t, 0.01, 0.1, length)
    pop_f = 900 * np.exp(-t / 0.03) + 180
    pop = np.sin(2 * np.pi * np.cumsum(pop_f) / SR) * np.exp(-t / 0.04)
    return _done(puff * 0.8 + pop * 1.2, 0.8)


def disguise_ambush():
    length = 0.7
    t = S.t_axis(length)
    rng = np.random.default_rng(512)
    f = 300 + 900 * np.clip(t / 0.08, 0, 1)
    stab = np.tanh(2.2 * _unit(_tone(f, [1, 0.7, 0.5, 0.3]))) * np.exp(-np.clip(t - 0.08, 0, None) / 0.12) * _env(t, 0.004, 0.1, length)
    bells = np.zeros_like(t)
    for i in range(5):
        b = _bell(S.t_axis(0.4), rng.uniform(2800, 3600), [(1, 1, 1), (2.4, 0.4, 0.5), (3.9, 0.2, 0.3)], 0.06)
        _place(bells, b, 0.06 + i * 0.045)
    return _done(stab * 0.9 + bells * 0.35, 0.85)


def disguise_steal():
    length = 1.1
    t = S.t_axis(length)
    rng = np.random.default_rng(513)
    k = np.clip(t / 0.7, 0, 1)
    # the swirl: noise through a resonance sweeping up, louder as it closes in
    n = rng.standard_normal(len(t))
    swirl = np.zeros_like(t)
    seg = int(0.05 * SR)
    for i in range(0, len(t), seg):
        c = 400 + 3200 * k[i] ** 1.5
        part = S.eq(n[i:i + seg], lambda f: S.peak(f, c, 250, 6) * S.lowpass(f, c * 1.5, 2))
        swirl[i:i + seg] = part
    swirl = _unit(swirl) * k ** 2 * (t < 0.72)
    chime = _bell(S.t_axis(0.5), 880, [(1, 1, 1), (1.5, 0.7, 0.8), (2.76, 0.3, 0.4)], 0.18)
    out = swirl * 0.5
    _place(out, chime, 0.68)
    return _done(out, 0.8)


# ----------------------------------------------------------------------------------------------
# 저주술사
# ----------------------------------------------------------------------------------------------

def curse_hex():
    length = 1.1
    t = S.t_axis(length)
    rng = np.random.default_rng(521)
    drone = _tone(110 * (1 + 0.004 * np.sin(2 * np.pi * 5 * t)), [1, 0.5, 0.3]) + _tone(155.6, [1, 0.4, 0.2])
    whisper = _band(rng, len(t), 1500, 5000) * (0.5 + 0.5 * S.smooth_noise(rng, len(t), 9))
    whisper = S.eq(whisper, lambda f: S.peak(f, 2400, 400, 3) * S.peak(f, 3600, 300, 2))
    x = 0.6 * _unit(drone) + 0.5 * _unit(whisper)
    return _done(x * _env(t, 0.12, 0.4, length), 0.75)


def curse_pierce():
    length = 0.5
    t = S.t_axis(length)
    rng = np.random.default_rng(522)
    tick = _band(rng, len(t), 3000, 9000) * np.exp(-t / 0.003)
    ring = _bell(t, 3100, [(1, 1, 1), (2.17, 0.5, 0.6), (3.4, 0.3, 0.4)], 0.12)
    low = np.sin(2 * np.pi * 220 * t) * np.exp(-t / 0.05) * 0.5
    return _done(tick * 1.2 + ring * 0.5 + low, 0.8)


def curse_ban():
    length = 1.4
    t = S.t_axis(length)
    rng = np.random.default_rng(523)
    out = np.zeros_like(t)
    stamp = _knock(rng, 0.4, 70, 0.09, 0.6) + 0.6 * _band(rng, int(0.4 * SR), 80, 600) * np.exp(-S.t_axis(0.4) / 0.04)
    _place(out, stamp * 1.6, 0.0)
    for i in range(7):
        link = _bell(S.t_axis(0.12), rng.uniform(1700, 2600), [(1, 1, 1), (1.6, 0.6, 0.5), (2.9, 0.3, 0.3)], 0.02)
        _place(out, link * 0.35, 0.05 + i * 0.03 + rng.uniform(0, 0.015))
    chord = sum(_tone(f * (1 + 0.003 * np.sin(2 * np.pi * (4 + j) * t)), [1, 0.4, 0.2]) for j, f in enumerate((98.0, 103.8, 138.6, 146.8)))
    out += 0.35 * _unit(chord) * _env(t, 0.15, 0.6, length)
    return _done(out, 0.85)


def curse_breach():
    length = 0.6
    t = S.t_axis(length)
    rng = np.random.default_rng(524)
    snap = _band(rng, len(t), 800, 7000) * np.exp(-t / 0.01)
    sting = _tone(np.full_like(t, 466.2), [1, 0.6, 0.4, 0.3]) + _tone(np.full_like(t, 493.9), [1, 0.6, 0.4, 0.3])
    sting = np.tanh(1.5 * _unit(sting)) * np.exp(-t / 0.18)
    return _done(snap * 1.2 + sting * 0.6, 0.85)


# ----------------------------------------------------------------------------------------------
# 거울술사
# ----------------------------------------------------------------------------------------------

GLASS = [(1, 1.0, 1.0), (2.32, 0.6, 0.7), (4.25, 0.35, 0.5), (6.63, 0.2, 0.35)]


def mirror_chime():
    length = 0.8
    t = S.t_axis(length)
    x = _bell(t, 1760, GLASS, 0.25) + 0.5 * _bell(t, 2349, GLASS, 0.2)
    return _done(x * _env(t, 0.001, 0.1, length), 0.75)


def mirror_wall():
    length = 1.0
    t = S.t_axis(length)
    rng = np.random.default_rng(532)
    out = np.zeros_like(t)
    for i, f in enumerate((880, 1174.7, 1318.5, 1760, 2349.3, 2637)):
        s = _bell(S.t_axis(0.7), f, GLASS, 0.3)
        _place(out, s * 0.5, i * 0.05)
    air = _band(rng, len(t), 3000, 9000) * np.clip(t / 0.3, 0, 1) * np.exp(-t / 0.5)
    return _done(out + 0.15 * air, 0.8)


def mirror_shatter():
    length = 1.0
    t = S.t_axis(length)
    rng = np.random.default_rng(533)
    crack = _band(rng, len(t), 1500, 10000) * np.exp(-t / 0.03)
    out = crack * 1.4
    for i in range(18):
        at = 0.02 + rng.exponential(0.15)
        if at > length - 0.1:
            continue
        s = _bell(S.t_axis(0.2), rng.uniform(2500, 6500), GLASS, 0.03) * rng.uniform(0.2, 0.7)
        _place(out, s, at)
    return _done(out, 0.85)


def mirror_payback():
    length = 1.0
    t = S.t_axis(length)
    rng = np.random.default_rng(534)
    swell_len = 0.55
    ts = S.t_axis(swell_len)
    swell = (_bell(ts, 1318.5, GLASS, 0.4) + _band(rng, len(ts), 2000, 8000) * 0.3)[::-1] * np.clip(ts / swell_len, 0, 1)[::-1] ** 0
    swell = swell * (np.linspace(0, 1, len(ts)) ** 2)
    out = np.zeros_like(t)
    _place(out, swell, 0.0)
    hit = _band(rng, int(0.45 * SR), 600, 10000) * np.exp(-S.t_axis(0.45) / 0.04) + _knock(rng, 0.45, 90, 0.08, 0.3)
    _place(out, hit * 1.5, swell_len)
    return _done(out, 0.9)


# ----------------------------------------------------------------------------------------------
# 흡혈귀
# ----------------------------------------------------------------------------------------------

def vampire_swarm():
    length = 0.9
    t = S.t_axis(length)
    rng = np.random.default_rng(541)
    out = np.zeros_like(t)
    for i in range(26):
        at = rng.uniform(0, length - 0.1)
        n = int(0.06 * SR)
        beat = _band(rng, n, 300, 2500) * np.sin(np.pi * np.linspace(0, 1, n)) ** 2
        _place(out, beat * rng.uniform(0.3, 1.0), at)
    sweep = np.sin(np.pi * np.clip(t / length, 0, 1))
    return _done(out * sweep, 0.8)


def vampire_drain():
    length = 0.6
    t = S.t_axis(length)
    f = 90 * np.exp(-t / 0.4) + 45
    x = _tone(f, [1, 0.5, 0.2]) * _env(t, 0.03, 0.25, length)
    rng = np.random.default_rng(542)
    wet = S.eq(rng.standard_normal(len(t)), lambda fr: S.peak(fr, 500, 200, 4) * S.lowpass(fr, 1200, 2)) * np.exp(-t / 0.15)
    return _done(_unit(x) + 0.25 * _unit(wet), 0.8)


def vampire_night():
    length = 1.5
    t = S.t_axis(length)
    rng = np.random.default_rng(543)
    out = np.zeros_like(t)
    for at in (0.0, 0.28):
        beat_t = S.t_axis(0.3)
        beat = np.sin(2 * np.pi * (55 * np.exp(-beat_t / 0.1) + 35) * beat_t) * np.exp(-beat_t / 0.08)
        _place(out, beat * (1.4 if at == 0 else 1.0), at)
    voices = sum(_tone(f * (1 + 0.006 * np.sin(2 * np.pi * (3 + i * 0.7) * t)), [1, 0.6, 0.4, 0.25, 0.15])
                 for i, f in enumerate((73.4, 87.3, 110.0, 146.8)))
    voices = S.eq(voices, lambda f: S.peak(f, 600, 200, 2) * S.lowpass(f, 1500, 2))
    out += 0.5 * _unit(voices) * np.clip((t - 0.2) / 0.9, 0, 1) * _env(t, 0.01, 0.3, length)
    out += 0.1 * _band(rng, len(t), 100, 800) * np.clip(t / length, 0, 1)
    return _done(out, 0.9)


# ----------------------------------------------------------------------------------------------
# 분신술사
# ----------------------------------------------------------------------------------------------

def clone_split():
    length = 0.7
    t = S.t_axis(length)
    x = _bell(t, 1046.5, GLASS, 0.3) + _bell(t, 1052.5, GLASS, 0.3) + 0.6 * _bell(t, 1567, GLASS, 0.2)
    rise = _tone(400 + 1200 * np.clip(t / 0.12, 0, 1), [1, 0.3]) * np.exp(-t / 0.06) * 0.4
    return _done(x + rise, 0.75)


def clone_shatter():
    length = 0.8
    t = S.t_axis(length)
    rng = np.random.default_rng(552)
    thump = _knock(rng, length, 140, 0.06, 0.4)
    crack = _band(rng, len(t), 1000, 7000) * np.exp(-t / 0.025)
    out = thump + crack
    for i in range(10):
        s = _bell(S.t_axis(0.25), rng.uniform(1800, 4200), GLASS, 0.05) * rng.uniform(0.2, 0.5)
        _place(out, s, 0.03 + rng.exponential(0.1))
    return _done(out, 0.85)


def clone_maze():
    length = 1.3
    t = S.t_axis(length)
    rng = np.random.default_rng(553)
    whoosh = _band(rng, len(t), 300, 5000) * np.sin(np.pi * np.clip(t / 0.5, 0, 1)) ** 2 * (t < 0.5)
    chord = np.zeros_like(t)
    for f in (523.25, 659.25, 783.99):
        for d in (-0.012, -0.004, 0.004, 0.012):
            chord += _tone(np.full_like(t, f * (1 + d)), [1, 0.3, 0.1])
    chord = _unit(chord) * np.clip((t - 0.3) / 0.15, 0, 1) * np.exp(-np.clip(t - 0.45, 0, None) / 0.35)
    return _done(0.6 * whoosh + 0.6 * chord, 0.8)


def clips():
    fns = {
        ("gambler", "roll"): gambler_roll, ("gambler", "land"): gambler_land, ("gambler", "jackpot"): gambler_jackpot,
        ("gambler", "bust"): gambler_bust, ("gambler", "wheel"): gambler_wheel,
        ("disguise", "poof"): disguise_poof, ("disguise", "ambush"): disguise_ambush, ("disguise", "steal"): disguise_steal,
        ("curse", "hex"): curse_hex, ("curse", "pierce"): curse_pierce, ("curse", "ban"): curse_ban, ("curse", "breach"): curse_breach,
        ("mirror", "chime"): mirror_chime, ("mirror", "wall"): mirror_wall, ("mirror", "shatter"): mirror_shatter,
        ("mirror", "payback"): mirror_payback,
        ("vampire", "swarm"): vampire_swarm, ("vampire", "drain"): vampire_drain, ("vampire", "night"): vampire_night,
        ("clone", "split"): clone_split, ("clone", "shatter"): clone_shatter, ("clone", "maze"): clone_maze,
    }
    assert set(fns) == set(NAMES)
    return {k: (fn(), 0) for k, fn in fns.items()}
