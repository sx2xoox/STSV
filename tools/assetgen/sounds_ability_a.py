"""
능력자 대전 sounds, roster A (pyro frost thunder smith archer venom bomber), synthesized like sounds.py (numpy, original,
nothing sampled) and written by it (python3 -I sounds.py --ability-only): sounds/ability/<id>_<kind>.ogg, events
stsv:ability.<id>.<kind> (Fx.sound(at, "<id>.<kind>", volume, pitch) in the game; each is layered there with a vanilla
sound so a player without the pack still hears something). Short (<= 1.5 s), deterministic (fixed seeds).

  pyro     cast     the staff's flare: a breathy roar swelling and torn off, a crackle on top
           burst    the fireball bursting: a soft deep thump, a roar of flame rushing out, crackles flying
           ring     the ring of fire rising: a low whoosh round and up, a roar with a slow flutter
  frost    charge   frost gathering: crystal tones rising in a shimmer, a cold hiss under them
           cast     the lance leaving: a glassy whistle falling, an icy rush
           shatter  ice breaking: a crack, a spray of high glass chimes, little shards rattling down
           prison   the prison closing: a deep frozen boom, a groan of ice, a high ringing shimmer over it
  thunder  zap      a spark leaping: a buzzing snap, gone fast
           chain    the chain: three crackling snaps one after another, each higher
           charge   the storm gathering: static fizzing up into a rising hum
           strike   the bolt: a whip-crack, then thunder rolling down
  smith    clang    the hammer on a body: an inharmonic iron clang, short
           lift     the hammer raised: a heavy whoosh up and a creak
           slam     the ground broken: a deep thud, rubble rumbling, a ring of iron
           anvil    the anvil landing: a huge boom, the anvil ringing long and low
  archer   draw     the string drawn: a creaking stretch rising
           loose    the string loosed: a taut twang and a whoosh
           headshot the head hit: a bright double bell "ting", a tick
           volley   the volley: many arrows whistling down at once
  venom    splash   the flask shattering: a glass crack and a wet splash
           bubble   the pool: one fat bubble's "blop"
           swell    the poison swelling: a wet throbbing rising (two beats)
           burst    the poison bursting: a wet heavy pop and a hiss
  bomber   fuse     the fuse lit: a sizzling hiss with spitting sparks
           boom     a charge going off: a sharp bang, a short rumble
           big      the big one: a huge bang, a long low rumble, debris
           primed   the self-destruct primed: a rising whine with a ticking pulse
"""

import numpy as np

import sounds as S

SR = S.SR

NAMES = [("pyro", "cast"), ("pyro", "burst"), ("pyro", "ring"),
         ("frost", "charge"), ("frost", "cast"), ("frost", "shatter"), ("frost", "prison"),
         ("thunder", "zap"), ("thunder", "chain"), ("thunder", "charge"), ("thunder", "strike"),
         ("smith", "clang"), ("smith", "lift"), ("smith", "slam"), ("smith", "anvil"),
         ("archer", "draw"), ("archer", "loose"), ("archer", "headshot"), ("archer", "volley"),
         ("venom", "splash"), ("venom", "bubble"), ("venom", "swell"), ("venom", "burst"),
         ("bomber", "fuse"), ("bomber", "boom"), ("bomber", "big"), ("bomber", "primed")]


# ----------------------------------------------------------------------------------------------
# Pieces
# ----------------------------------------------------------------------------------------------

def _rms(x):
    return np.sqrt(np.mean(x ** 2)) + 1e-12


def _unit(x):
    return x / _rms(x)


def _noise(seed, n):
    return np.random.default_rng(seed).standard_normal(n)


def _band(x, lo, hi, order=2):
    return S.eq(x, lambda f: S.highpass(f, lo, order) * S.lowpass(f, hi, order))


def _tone(freq, harmonics=(1.0,)):
    """A tone following freq (Hz: a number or an array as long as the clip)."""
    ph = 2 * np.pi * np.cumsum(freq) / SR
    out = np.zeros_like(ph)
    for k, w in enumerate(harmonics, start=1):
        out += w * np.sin(k * ph)
    return out


def _env(t, attack, release, length):
    return np.clip(t / max(attack, 1e-6), 0, 1) * np.clip((length - t) / max(release, 1e-6), 0, 1)


def _decay(t, tau, at=0.0):
    """0 before at, then 1 falling away with time constant tau."""
    tt = t - at
    return np.where(tt >= 0, np.exp(-np.clip(tt, 0, None) / tau), 0)


def _bell(t, partials, at=0.0):
    """Struck metal: [(freq, amp, decay s)], each a sine struck at at."""
    tt = np.clip(t - at, 0, None)
    out = np.zeros_like(t)
    for f, a, d in partials:
        out += a * np.sin(2 * np.pi * f * tt) * np.exp(-tt / d)
    return np.where(t >= at, out, 0) * np.clip((t - at) / 0.002, 0, 1)


def _crackle(seed, t, rate, length_tau=0.004, bright=3000):
    """Random little clicks (rate a second), each a short burst of bright noise."""
    rng = np.random.default_rng(seed)
    n = len(t)
    out = np.zeros(n)
    hits = rng.random(n) < rate / SR
    idx = np.nonzero(hits)[0]
    k = int(length_tau * SR * 5)
    shape = np.exp(-np.arange(k) / (length_tau * SR))
    for i in idx:
        e = min(n, i + k)
        out[i:e] += shape[:e - i] * rng.uniform(0.3, 1.0) * rng.choice((-1, 1))
    return S.eq(out, lambda f: S.highpass(f, bright * 0.4, 1))


def _boom(t, f0, f1, tau, at=0.0):
    """A deep thump: a sine sweeping down from f0 to f1, dying with tau."""
    tt = np.clip(t - at, 0, None)
    f = f1 + (f0 - f1) * np.exp(-tt / (tau * 0.5))
    ph = 2 * np.pi * np.cumsum(np.where(t >= at, f, 0)) / SR
    return np.sin(ph) * _decay(t, tau, at) * np.clip((t - at) / 0.003, 0, 1)


def _mix(*parts):
    return sum(w * _unit(x) for w, x in parts)


def _done(x, t, length, level=0.85, attack=0.002, release=0.06, drive=2.2):
    """Enveloped, softly saturated (tanh: the peaks rounded, the body louder, punchier), normalized to level."""
    x = x * _env(t, attack, release, length)
    x = np.tanh(drive * x / (np.max(np.abs(x)) + 1e-12))
    return S.normalize(x, level)


# ----------------------------------------------------------------------------------------------
# 화염술사
# ----------------------------------------------------------------------------------------------

def pyro_cast():
    length = 0.55
    t = S.t_axis(length)
    k = t / length
    roar = _band(_noise(101, len(t)), 180, 1800) * (k ** 0.6) * np.exp(-np.clip(k - 0.65, 0, None) * 12)
    breath = _band(_noise(102, len(t)), 900, 5000) * np.sin(np.pi * np.clip(k * 1.4, 0, 1))
    crackle = _crackle(103, t, 90) * np.clip(k * 2, 0, 1)
    return _done(_mix((1.0, roar), (0.4, breath), (0.5, crackle)), t, length)


def pyro_burst():
    length = 0.9
    t = S.t_axis(length)
    thump = _boom(t, 120, 42, 0.18)
    rush = _band(_noise(111, len(t)), 150, 2600) * _decay(t, 0.22) * np.clip(t / 0.015, 0, 1)
    crackle = _crackle(112, t, 160) * _decay(t, 0.35, 0.03)
    return _done(_mix((1.0, thump), (0.9, rush), (0.45, crackle)), t, length, attack=0.001, release=0.2)


def pyro_ring():
    length = 1.3
    t = S.t_axis(length)
    k = t / length
    sweep = _band(_noise(121, len(t)), 120, 900) * (0.5 + 0.5 * np.sin(2 * np.pi * (3 + 4 * k) * t))
    sweep *= np.clip(k * 3, 0, 1) * np.exp(-np.clip(k - 0.6, 0, None) * 5)
    roar = _band(_noise(122, len(t)), 250, 3000) * np.clip(k * 2, 0, 1) * np.exp(-np.clip(k - 0.7, 0, None) * 6)
    rise = _tone(70 + 60 * k, (1.0, 0.5, 0.25)) * np.sin(np.pi * k)
    crackle = _crackle(123, t, 120) * np.clip(k * 1.5, 0, 1)
    return _done(_mix((1.0, sweep), (0.7, roar), (0.4, rise), (0.4, crackle)), t, length, attack=0.03, release=0.25)


# ----------------------------------------------------------------------------------------------
# 빙결술사
# ----------------------------------------------------------------------------------------------

def frost_charge():
    length = 0.7
    t = S.t_axis(length)
    k = t / length
    rng = np.random.default_rng(131)
    shimmer = np.zeros_like(t)
    for i in range(9):
        at = i * length / 11
        f = 1800 * 2 ** ((i * 2 + rng.uniform(0, 1)) / 12)
        shimmer += _bell(t, [(f, 1.0, 0.18), (f * 2.76, 0.35, 0.08)], at)
    hiss = _band(_noise(132, len(t)), 3000, 9000) * k ** 1.5
    return _done(_mix((1.0, shimmer), (0.35, hiss)), t, length, attack=0.01, release=0.08, level=0.75)


def frost_cast():
    length = 0.5
    t = S.t_axis(length)
    k = t / length
    whistle = _tone(2600 - 1500 * k ** 0.7, (1.0, 0.25)) * np.exp(-k * 3)
    rush = _band(_noise(141, len(t)), 1200, 7000) * np.sin(np.pi * np.clip(k * 1.3, 0, 1))
    tink = _bell(t, [(3520, 1.0, 0.05), (5300, 0.5, 0.03)], 0.01)
    return _done(_mix((0.6, whistle), (1.0, rush), (0.5, tink)), t, length, release=0.1)


def frost_shatter():
    length = 0.8
    t = S.t_axis(length)
    rng = np.random.default_rng(151)
    crack = _band(_noise(152, len(t)), 1500, 9000) * _decay(t, 0.025)
    chimes = np.zeros_like(t)
    for i in range(14):
        at = rng.uniform(0.0, 0.35) ** 1.5
        f = rng.uniform(2200, 6500)
        chimes += rng.uniform(0.4, 1) * _bell(t, [(f, 1.0, rng.uniform(0.05, 0.16)), (f * 1.53, 0.4, 0.04)], at)
    rattle = _crackle(153, t, 220, 0.002, 5000) * _decay(t, 0.25, 0.05)
    body = _boom(t, 300, 160, 0.06)
    return _done(_mix((1.0, crack), (0.9, chimes), (0.4, rattle), (0.35, body)), t, length, attack=0.0005, release=0.15)


def frost_prison():
    length = 1.4
    t = S.t_axis(length)
    k = t / length
    boom = _boom(t, 95, 38, 0.45)
    groan = _band(_noise(161, len(t)), 90, 700) * (0.6 + 0.4 * np.sin(2 * np.pi * 9 * t)) * _decay(t, 0.5, 0.05)
    ring = _bell(t, [(1568, 1.0, 0.9), (2349, 0.6, 0.7), (3136, 0.45, 0.5), (4699, 0.3, 0.35)], 0.04)
    ring *= 1 + 0.08 * np.sin(2 * np.pi * 6 * t)
    crack = _band(_noise(162, len(t)), 2000, 9000) * _decay(t, 0.03)
    return _done(_mix((1.0, boom), (0.5, groan), (0.55, ring), (0.6, crack)) * (1 - 0.2 * k), t, length, attack=0.001, release=0.3)


# ----------------------------------------------------------------------------------------------
# 뇌전술사
# ----------------------------------------------------------------------------------------------

def _buzz(t, f, seed):
    """An electric buzz: a square-ish tone chopped by noise."""
    sq = np.sign(np.sin(2 * np.pi * np.cumsum(np.full_like(t, f) if np.isscalar(f) else f) / SR))
    chop = (np.random.default_rng(seed).random(len(t)) < 0.55).astype(float)
    chop = S.eq(chop, lambda fr: S.lowpass(fr, 900, 1))
    return _band(sq * (0.4 + chop), 300, 8000)


def thunder_zap():
    length = 0.28
    t = S.t_axis(length)
    snap = _band(_noise(171, len(t)), 2500, 10000) * _decay(t, 0.012)
    buzz = _buzz(t, 110, 172) * _decay(t, 0.08)
    crack = _crackle(173, t, 500, 0.0015, 6000) * _decay(t, 0.1)
    return _done(_mix((1.0, snap), (0.8, buzz), (0.6, crack)), t, length, attack=0.0005, release=0.05)


def thunder_chain():
    length = 0.6
    t = S.t_axis(length)
    out = np.zeros_like(t)
    for i, at in enumerate((0.0, 0.15, 0.3)):
        snap = _band(_noise(181 + i, len(t)), 2500, 10000) * _decay(t, 0.012, at)
        buzz = _buzz(t, 100 * 1.25 ** i, 185 + i) * _decay(t, 0.07, at)
        out += _unit(snap) + 0.8 * _unit(buzz)
    out += 0.5 * _unit(_crackle(188, t, 400, 0.0015, 6000) * _decay(t, 0.3))
    return _done(out, t, length, attack=0.0005, release=0.08)


def thunder_charge():
    length = 1.0
    t = S.t_axis(length)
    k = t / length
    fizz = _crackle(191, t, 200 + 1200 * k, 0.0015, 5000) * (0.3 + 0.7 * k)
    hum = _buzz(t, 60 + 140 * k ** 1.5, 192) * k ** 1.2
    rise = _tone(400 + 1400 * k ** 2, (1.0, 0.3)) * k ** 2
    return _done(_mix((0.8, fizz), (0.7, hum), (0.35, rise)), t, length, attack=0.05, release=0.04)


def thunder_strike():
    length = 1.5
    t = S.t_axis(length)
    whip = _band(_noise(201, len(t)), 1800, 10000) * _decay(t, 0.02)
    crack = _crackle(202, t, 900, 0.002, 4000) * _decay(t, 0.09)
    # the roll: low noise swelling a little after the crack, wobbling, dying slowly
    roll = _band(_noise(203, len(t)), 30, 260, 3) * (np.clip((t - 0.04) / 0.12, 0, 1)) * np.exp(-np.clip(t - 0.16, 0, None) / 0.45)
    roll *= 0.7 + 0.3 * S.smooth_noise(np.random.default_rng(204), len(t), 6)
    boom = _boom(t, 80, 30, 0.35, 0.02)
    return _done(_mix((1.0, whip), (0.6, crack), (1.1, roll), (0.6, boom)), t, length, attack=0.0005, release=0.3, level=0.9)


# ----------------------------------------------------------------------------------------------
# 대장장이
# ----------------------------------------------------------------------------------------------

IRON = [(523, 1.0, 0.22), (1371, 0.7, 0.14), (2263, 0.5, 0.09), (3190, 0.3, 0.06), (4410, 0.2, 0.04)]


def smith_clang():
    length = 0.6
    t = S.t_axis(length)
    clang = _bell(t, IRON)
    hit = _band(_noise(211, len(t)), 800, 7000) * _decay(t, 0.01)
    thud = _boom(t, 180, 90, 0.05)
    return _done(_mix((1.0, clang), (0.7, hit), (0.6, thud)), t, length, attack=0.0005, release=0.12)


def smith_lift():
    length = 0.6
    t = S.t_axis(length)
    k = t / length
    n = _noise(221, len(t))
    whoosh = (_band(n, 150, 900) * (1 - k) + _band(n, 700, 2400) * k) * np.sin(np.pi * k) ** 1.5
    creak = _tone(95 + 30 * k, (1.0, 0.8, 0.6, 0.5, 0.4)) * (0.5 + 0.5 * np.sign(np.sin(2 * np.pi * 24 * t))) * np.sin(np.pi * k)
    return _done(_mix((1.0, whoosh), (0.35, _band(creak, 200, 3000))), t, length, attack=0.02, release=0.1, level=0.7)


def smith_slam():
    length = 1.2
    t = S.t_axis(length)
    thud = _boom(t, 110, 35, 0.3)
    rubble = _band(_noise(231, len(t)), 80, 1500) * _decay(t, 0.4, 0.02) * (0.6 + 0.4 * S.smooth_noise(np.random.default_rng(232), len(t), 20))
    bits = _crackle(233, t, 140, 0.004, 1800) * _decay(t, 0.5, 0.05)
    ring = _bell(t, [(f * 0.75, a, d * 1.5) for f, a, d in IRON], 0.0)
    return _done(_mix((1.2, thud), (0.8, rubble), (0.4, bits), (0.4, ring)), t, length, attack=0.0008, release=0.3, level=0.9)


def smith_anvil():
    length = 1.5
    t = S.t_axis(length)
    boom = _boom(t, 90, 28, 0.5)
    crash = _band(_noise(241, len(t)), 200, 6000) * _decay(t, 0.08)
    ring = _bell(t, [(196, 1.0, 1.1), (513, 0.8, 0.8), (849, 0.55, 0.6), (1198, 0.4, 0.45), (1688, 0.25, 0.3)], 0.005)
    ring *= 1 + 0.12 * np.sin(2 * np.pi * 4.5 * t)
    rubble = _band(_noise(242, len(t)), 60, 900) * _decay(t, 0.45, 0.03)
    return _done(_mix((1.3, boom), (0.7, crash), (0.7, ring), (0.6, rubble)), t, length, attack=0.0005, release=0.3, level=0.92)


# ----------------------------------------------------------------------------------------------
# 궁수
# ----------------------------------------------------------------------------------------------

def archer_draw():
    length = 0.45
    t = S.t_axis(length)
    k = t / length
    creak = _tone(180 + 120 * k, (1.0, 0.7, 0.5, 0.35, 0.2)) * (0.4 + 0.6 * (np.sin(2 * np.pi * 38 * t) > 0.3))
    stretch = _band(_noise(251, len(t)), 1500, 5000) * k
    return _done(_mix((0.8, _band(creak, 300, 4000)), (0.5, stretch)), t, length, attack=0.03, release=0.06, level=0.55)


def archer_loose():
    length = 0.45
    t = S.t_axis(length)
    k = t / length
    twang = _tone(np.full_like(t, 165) * (1 + 0.08 * np.exp(-t / 0.02)), (1.0, 0.6, 0.4, 0.25)) * _decay(t, 0.09)
    whoosh = _band(_noise(261, len(t)), 700, 4500) * np.sin(np.pi * np.clip(k * 1.6, 0, 1))
    snap = _band(_noise(262, len(t)), 2000, 8000) * _decay(t, 0.006)
    return _done(_mix((1.0, twang), (0.8, whoosh), (0.6, snap)), t, length, attack=0.0005, release=0.08)


def archer_headshot():
    length = 0.7
    t = S.t_axis(length)
    ding = _bell(t, [(2093, 1.0, 0.35), (4186, 0.35, 0.2), (6280, 0.15, 0.1)]) + _bell(t, [(3136, 1.0, 0.4), (6272, 0.3, 0.2)], 0.07)
    tick = _band(_noise(271, len(t)), 3000, 10000) * _decay(t, 0.004)
    return _done(_mix((1.0, ding), (0.5, tick)), t, length, attack=0.0005, release=0.12, level=0.8)


def archer_volley():
    length = 1.2
    t = S.t_axis(length)
    rng = np.random.default_rng(281)
    out = np.zeros_like(t)
    for i in range(9):
        at = rng.uniform(0, 0.6)
        dur = rng.uniform(0.25, 0.45)
        tt = t - at
        on = np.clip(tt / dur, 0, 1)
        f0 = rng.uniform(2200, 3400)
        whistle = _tone(np.where(tt >= 0, f0 * (1 - 0.35 * on), f0), (1.0,)) * np.sin(np.pi * on) * (tt >= 0) * (tt < dur)
        out += rng.uniform(0.4, 1.0) * whistle
    air = _band(_noise(282, len(t)), 1000, 6000) * np.sin(np.pi * np.clip(t / length, 0, 1))
    thunks = sum(_band(_noise(283 + j, len(t)), 200, 2500) * _decay(t, 0.02, 0.45 + 0.12 * j) for j in range(5))
    return _done(_mix((0.5, out), (0.8, air), (0.7, thunks)), t, length, attack=0.02, release=0.15, level=0.8)


# ----------------------------------------------------------------------------------------------
# 독술사
# ----------------------------------------------------------------------------------------------

def _blop(t, at, f0, f1, tau):
    tt = np.clip(t - at, 0, None)
    f = f0 + (f1 - f0) * (1 - np.exp(-tt / tau))
    ph = 2 * np.pi * np.cumsum(np.where(t >= at, f, 0)) / SR
    return np.sin(ph) * np.where(t >= at, np.sin(np.pi * np.clip(tt / (tau * 4), 0, 1)), 0)


def venom_splash():
    length = 0.8
    t = S.t_axis(length)
    glass = _band(_noise(291, len(t)), 2500, 9000) * _decay(t, 0.03)
    tinks = sum(_bell(t, [(f, 1.0, 0.05)], at) for f, at in ((3400, 0.01), (4700, 0.04), (2900, 0.07), (5600, 0.1)))
    splash = _band(_noise(292, len(t)), 300, 3500) * _decay(t, 0.2, 0.02) * (0.6 + 0.4 * S.smooth_noise(np.random.default_rng(293), len(t), 30))
    blops = sum(_blop(t, at, f, f * 1.8, 0.02) for f, at in ((220, 0.05), (300, 0.14), (180, 0.25)))
    return _done(_mix((0.8, glass), (0.5, tinks), (1.0, splash), (0.6, blops)), t, length, attack=0.0005, release=0.15)


def venom_bubble():
    length = 0.3
    t = S.t_axis(length)
    blop = _blop(t, 0.0, 260, 620, 0.025)
    pop = _band(_noise(301, len(t)), 1000, 5000) * _decay(t, 0.005, 0.1)
    return _done(_mix((1.0, blop), (0.3, pop)), t, length, attack=0.003, release=0.05, level=0.7)


def venom_swell():
    length = 1.0
    t = S.t_axis(length)
    k = t / length
    throb = np.zeros_like(t)
    for at in (0.0, 0.42):
        throb += _boom(t, 75, 50, 0.12, at) + 0.6 * _boom(t, 70, 48, 0.1, at + 0.13)
    gurgle = _band(_noise(311, len(t)), 150, 900) * (0.5 + 0.5 * np.sin(2 * np.pi * (6 + 14 * k) * t)) * k
    blops = sum(_blop(t, at, 200 + 300 * at, 500 + 400 * at, 0.02) for at in (0.2, 0.35, 0.55, 0.7, 0.8, 0.88))
    return _done(_mix((1.0, throb), (0.6, gurgle), (0.4, blops)), t, length, attack=0.005, release=0.06)


def venom_burst():
    length = 0.9
    t = S.t_axis(length)
    pop = _boom(t, 160, 55, 0.12)
    wet = _band(_noise(321, len(t)), 250, 4000) * _decay(t, 0.15) * (0.6 + 0.4 * S.smooth_noise(np.random.default_rng(322), len(t), 40))
    hiss = _band(_noise(323, len(t)), 3000, 9000) * _decay(t, 0.35, 0.05)
    blops = sum(_blop(t, at, 160 + 600 * at, 400 + 800 * at, 0.018) for at in (0.08, 0.16, 0.22, 0.33, 0.45))
    return _done(_mix((1.1, pop), (0.9, wet), (0.35, hiss), (0.45, blops)), t, length, attack=0.0005, release=0.2)


# ----------------------------------------------------------------------------------------------
# 폭탄마
# ----------------------------------------------------------------------------------------------

def bomber_fuse():
    length = 0.8
    t = S.t_axis(length)
    sizzle = _band(_noise(331, len(t)), 2500, 9000) * (0.7 + 0.3 * S.smooth_noise(np.random.default_rng(332), len(t), 25))
    spits = _crackle(333, t, 70, 0.003, 4000)
    return _done(_mix((1.0, sizzle), (0.7, spits)), t, length, attack=0.02, release=0.1, level=0.6)


def bomber_boom():
    length = 1.0
    t = S.t_axis(length)
    bang = _band(_noise(341, len(t)), 100, 7000) * _decay(t, 0.05)
    thump = _boom(t, 140, 40, 0.2)
    rumble = _band(_noise(342, len(t)), 40, 400, 3) * _decay(t, 0.3, 0.02)
    return _done(_mix((1.0, bang), (1.1, thump), (0.8, rumble)), t, length, attack=0.0005, release=0.25, level=0.92)


def bomber_big():
    length = 1.5
    t = S.t_axis(length)
    bang = _band(_noise(351, len(t)), 80, 7000) * _decay(t, 0.08)
    thump = _boom(t, 100, 26, 0.45)
    rumble = _band(_noise(352, len(t)), 25, 300, 3) * np.exp(-np.clip(t - 0.05, 0, None) / 0.55) * np.clip(t / 0.03, 0, 1)
    rumble *= 0.7 + 0.3 * S.smooth_noise(np.random.default_rng(353), len(t), 8)
    debris = _crackle(354, t, 110, 0.004, 1500) * _decay(t, 0.6, 0.15)
    return _done(_mix((1.0, bang), (1.3, thump), (1.0, rumble), (0.4, debris)), t, length, attack=0.0005, release=0.35, level=0.95)


def bomber_primed():
    length = 1.2
    t = S.t_axis(length)
    k = t / length
    whine = _tone(300 + 1100 * k ** 1.6, (1.0, 0.45, 0.2))
    rate = 4 + 18 * k ** 1.5
    pulse = 0.35 + 0.65 * (np.sin(2 * np.pi * np.cumsum(rate) / SR) > 0)
    sizzle = _band(_noise(361, len(t)), 3000, 9000) * k
    return _done(_mix((1.0, whine * pulse), (0.4, sizzle)), t, length, attack=0.02, release=0.05, level=0.7)


def clips():
    q = 0
    fns = {("pyro", "cast"): pyro_cast, ("pyro", "burst"): pyro_burst, ("pyro", "ring"): pyro_ring,
           ("frost", "charge"): frost_charge, ("frost", "cast"): frost_cast, ("frost", "shatter"): frost_shatter, ("frost", "prison"): frost_prison,
           ("thunder", "zap"): thunder_zap, ("thunder", "chain"): thunder_chain, ("thunder", "charge"): thunder_charge,
           ("thunder", "strike"): thunder_strike,
           ("smith", "clang"): smith_clang, ("smith", "lift"): smith_lift, ("smith", "slam"): smith_slam, ("smith", "anvil"): smith_anvil,
           ("archer", "draw"): archer_draw, ("archer", "loose"): archer_loose, ("archer", "headshot"): archer_headshot,
           ("archer", "volley"): archer_volley,
           ("venom", "splash"): venom_splash, ("venom", "bubble"): venom_bubble, ("venom", "swell"): venom_swell, ("venom", "burst"): venom_burst,
           ("bomber", "fuse"): bomber_fuse, ("bomber", "boom"): bomber_boom, ("bomber", "big"): bomber_big, ("bomber", "primed"): bomber_primed}
    assert list(fns) == NAMES
    return {key: (fn(), q) for key, fn in fns.items()}
