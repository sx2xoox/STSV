"""
능력자 대전's own sounds, worker C's share (농부 farmer, 대지술사 earth, 중력술사 gravity, 수호자 guardian, 광부 miner,
시간술사 chrono), synthesized like sounds.py (numpy, original, nothing sampled; fixed seeds) and written by
`python3 -I sounds.py --ability-only` to sounds/ability/<id>_<kind>.ogg, played as stsv:ability.<id>.<kind>
(kit Fx.sound(at, "<id>.<kind>", volume, pitch), always layered over a vanilla sound).

  farmer.reap      the scythe's swing: a long airy whoosh sweeping down, a dry rustle of stalks at its end
  farmer.sprout    a seed patch planted: a soft earthy thud and a quick rising green "pip" glide
  farmer.snap      the vine snare: a woody crack, a whip of tendrils, a creak of fibres tightening
  farmer.ult       the giant vines: a deep groan of roots under the ground, creaking wood rising, leaves rushing
  earth.punch      the gauntlet landing: a low stony thud with a crunch of grit on top
  earth.rise       a spike breaking out: a grinding crack rising in pitch, a stony knock
  earth.quake      one heave of the quake: a sub boom dropping, a long gritty rumble tail
  earth.charge     the quake gathering: a rumble swelling from nothing, pebbles chattering faster
  gravity.cast     the sphere let go: a warbling low hum gliding down, a hollow "woomp"
  gravity.collapse the sphere imploding: a reversed swell sucked into one dull thump
  gravity.lift     gravity letting go: a slow upward glide of a hollow tone, a shimmer on top
  gravity.slam     slammed down: a falling whistle into a heavy boom
  guardian.clang   the mace on armour: a struck steel bell (inharmonic partials), a short ring
  guardian.ward    the barrier up: a bright crystalline chord swelling in, a soft shimmer
  guardian.shatter the barrier broken: a burst of glassy shards, high partials scattering
  guardian.sanctum the shield planted: a deep bell strike under a warm swelling chord
  miner.pick       the pick on stone: a sharp metallic tick, crumbling rock after it
  miner.cart       the cart off: a clank and a rattling roll speeding up
  miner.crash      the cart breaking: splintering planks, a metal clatter, a thud
  miner.rockfall   a boulder landing: a crunching impact, rubble raining after it
  chrono.tick      the clock blade: a crisp tick-tock
  chrono.rewind    time running backwards: a reversed swell with ticks speeding up under it
  chrono.stop      time stopped: a deep bell strike that sags in pitch as if the tape stopped
  chrono.resume    time running again: a glassy crack and a quick rising sweep
"""

import numpy as np

import sounds as S

SR = S.SR

NAMES = [("farmer", "reap"), ("farmer", "sprout"), ("farmer", "snap"), ("farmer", "ult"),
         ("earth", "punch"), ("earth", "rise"), ("earth", "quake"), ("earth", "charge"),
         ("gravity", "cast"), ("gravity", "collapse"), ("gravity", "lift"), ("gravity", "slam"),
         ("guardian", "clang"), ("guardian", "ward"), ("guardian", "shatter"), ("guardian", "sanctum"),
         ("miner", "pick"), ("miner", "cart"), ("miner", "crash"), ("miner", "rockfall"),
         ("chrono", "tick"), ("chrono", "rewind"), ("chrono", "stop"), ("chrono", "resume")]


# ----------------------------------------------------------------------------------------------
# Building blocks
# ----------------------------------------------------------------------------------------------

def _rms(x):
    return np.sqrt(np.mean(x ** 2)) + 1e-12


def _unit(x):
    return x / _rms(x)


def _env(t, attack, release, length):
    up = np.clip(t / max(attack, 1e-6), 0, 1)
    down = np.clip((length - t) / max(release, 1e-6), 0, 1)
    return up * down


def _decay(t, tau, start=0.0):
    """An exponential decay starting at start (silent before)."""
    tt = t - start
    return np.where(tt >= 0, np.exp(-np.clip(tt, 0, None) / tau), 0.0)


def _tone(freq, harmonics):
    """A tone following freq (Hz, an array), harmonic weights [1st, 2nd, ...]."""
    ph = 2 * np.pi * np.cumsum(freq) / SR
    out = np.zeros_like(freq)
    for k, w in enumerate(harmonics, start=1):
        out += w * np.sin(k * ph)
    return out


def _band(x, centre, width):
    return S.eq(x, lambda f: np.exp(-((f - centre) / width) ** 2))


def _sweep_lp(x, cutoff):
    """A one-pole low-pass whose cutoff (Hz, an array) moves over time."""
    a = 1 - np.exp(-2 * np.pi * np.clip(cutoff, 20, SR * 0.45) / SR)
    y = np.empty_like(x)
    s = 0.0
    for i in range(len(x)):
        s += a[i] * (x[i] - s)
        y[i] = s
    return y


def _sweep_bp(x, centre):
    """A moving band: low-pass at centre*1.6 minus low-pass at centre*0.6 (a soft band that glides)."""
    return _sweep_lp(x, centre * 1.6) - _sweep_lp(x, centre * 0.6)


def _bell(t, f0, ratios, amps, taus, start=0.0):
    """Inharmonic partials of a struck bell / bar, each with its own decay."""
    out = np.zeros_like(t)
    tt = t - start
    on = tt >= 0
    for r, a, tau in zip(ratios, amps, taus):
        out += np.where(on, a * np.sin(2 * np.pi * f0 * r * tt) * np.exp(-np.clip(tt, 0, None) / tau), 0)
    return out


def _clicks(t, rng, times, width, centre, spread):
    """Short filtered noise ticks at the given times (s): grit, pebbles, crackle."""
    out = np.zeros_like(t)
    n = len(t)
    for at in times:
        i = int(at * SR)
        if i >= n:
            continue
        k = min(n - i, int(width * SR))
        burst = rng.standard_normal(k) * np.exp(-np.arange(k) / (k / 4 + 1))
        out[i:i + k] += burst * rng.uniform(0.5, 1.0)
    return _band(out, centre, spread)


def _boom(t, f_from, f_to, tau, start=0.0):
    """A sub drop: a sine gliding from f_from to f_to, dying away."""
    tt = np.clip(t - start, 0, None)
    f = f_to + (f_from - f_to) * np.exp(-tt / (tau * 0.6))
    x = _tone(f, [1.0, 0.35, 0.12])
    return np.where(t >= start, x, 0) * _decay(t, tau, start)


def _finish(x, t, length, level=0.85, attack=0.003, release=0.05, drive=1.0):
    """Enveloped, softly saturated by drive (louder transients' tails, a little grit), normalized to level."""
    x = S.normalize(x * _env(t, attack, release, length), 1.0)
    if drive > 1:
        x = np.tanh(drive * x)
    return S.normalize(x, level)


# ----------------------------------------------------------------------------------------------
# 농부
# ----------------------------------------------------------------------------------------------

def farmer_reap():
    length = 0.55
    t = S.t_axis(length)
    rng = np.random.default_rng(301)
    k = t / length
    air = _sweep_bp(rng.standard_normal(len(t)), 2600 - 1900 * k)
    swell = np.sin(np.pi * np.clip(k * 1.15, 0, 1)) ** 1.5
    rustle = _clicks(t, rng, np.sort(rng.uniform(0.28, 0.5, 26)), 0.006, 3800, 1600)
    x = _unit(air) * swell + 0.45 * _unit(rustle) * np.clip((k - 0.45) / 0.2, 0, 1)
    return _finish(x, t, length, 0.8, 0.02, 0.08, drive=1.8)


def farmer_sprout():
    length = 0.45
    t = S.t_axis(length)
    rng = np.random.default_rng(302)
    thud = _boom(t, 150, 70, 0.07) + 0.4 * _band(rng.standard_normal(len(t)), 400, 250) * _decay(t, 0.04)
    f = 380 * np.exp(np.clip(t - 0.06, 0, None) * 4.2)
    pip = _tone(f, [1.0, 0.3, 0.1]) * _decay(t, 0.12, 0.06) * np.clip((t - 0.06) / 0.01, 0, 1)
    x = _unit(thud) + 0.55 * _unit(pip)
    return _finish(x, t, length, 0.8)


def farmer_snap():
    length = 0.6
    t = S.t_axis(length)
    rng = np.random.default_rng(303)
    crack = _band(rng.standard_normal(len(t)), 1800, 1400) * _decay(t, 0.012)
    knock = _bell(t, 420, [1, 2.3, 3.9], [1, 0.5, 0.25], [0.05, 0.03, 0.02])
    k = np.clip((t - 0.03) / 0.25, 0, 1)
    whip = _sweep_bp(rng.standard_normal(len(t)), 900 + 3200 * k) * np.sin(np.pi * k) ** 2
    creak = _tone(110 + 30 * np.sin(2 * np.pi * 3 * t), [1, 0.8, 0.6, 0.5, 0.4]) * (np.sin(2 * np.pi * 37 * t) > 0.3)
    creak = creak * np.clip((t - 0.25) / 0.05, 0, 1) * _decay(t, 0.15, 0.25)
    x = 1.2 * _unit(crack) + 0.7 * _unit(knock) + 0.6 * _unit(whip) + 0.3 * _unit(creak + 1e-9)
    return _finish(x, t, length, 0.85, 0.001, drive=3)


def farmer_ult():
    length = 1.4
    t = S.t_axis(length)
    rng = np.random.default_rng(304)
    k = t / length
    groan = _sweep_lp(rng.standard_normal(len(t)), 120 + 180 * k) * (0.4 + 0.6 * np.sin(np.pi * np.clip(k * 1.2, 0, 1)))
    root = _tone(45 + 25 * k + 4 * np.sin(2 * np.pi * 1.5 * t), [1, 0.6, 0.4, 0.2]) * np.sin(np.pi * np.clip(k * 1.1, 0, 1))
    creak_f = 90 + 160 * k
    creak = _tone(creak_f, [1, 0.9, 0.8, 0.6, 0.5, 0.4]) * (np.sin(2 * np.pi * (18 + 30 * k) * t) > 0.5) * np.clip((k - 0.2) / 0.3, 0, 1)
    leaves = _sweep_bp(rng.standard_normal(len(t)), 1500 + 2500 * k) * np.clip((k - 0.45) / 0.25, 0, 1)
    burst = _band(rng.standard_normal(len(t)), 700, 600) * _decay(t, 0.2, 0.7)
    x = _unit(groan) + 0.8 * _unit(root) + 0.35 * _unit(creak + 1e-9) + 0.5 * _unit(leaves + 1e-9) + 0.9 * _unit(burst + 1e-9)
    return _finish(x, t, length, 0.85, 0.05, 0.25)


# ----------------------------------------------------------------------------------------------
# 대지술사
# ----------------------------------------------------------------------------------------------

def earth_punch():
    length = 0.5
    t = S.t_axis(length)
    rng = np.random.default_rng(311)
    thud = _boom(t, 120, 45, 0.12)
    body = _band(rng.standard_normal(len(t)), 300, 200) * _decay(t, 0.05)
    grit = _clicks(t, rng, np.sort(rng.uniform(0.01, 0.25, 30)), 0.004, 2600, 1500)
    x = 1.3 * _unit(thud) + 0.8 * _unit(body) + 0.35 * _unit(grit) * _decay(t, 0.12)
    return _finish(x, t, length, 0.9, 0.001)


def earth_rise():
    length = 0.6
    t = S.t_axis(length)
    rng = np.random.default_rng(312)
    k = t / length
    grind = _sweep_bp(rng.standard_normal(len(t)), 250 + 1100 * k ** 0.7) * np.clip(k / 0.08, 0, 1) * (1 - k) ** 0.8
    crunch = _clicks(t, rng, np.sort(rng.uniform(0.0, 0.35, 40)), 0.005, 1500, 900)
    knock = _boom(t, 180, 80, 0.06, 0.02) + 0.6 * _bell(t, 260, [1, 2.7, 4.1], [1, 0.4, 0.2], [0.04, 0.025, 0.015], 0.02)
    x = _unit(grind) + 0.5 * _unit(crunch) + 0.9 * _unit(knock)
    return _finish(x, t, length, 0.85, 0.002, 0.1, drive=1.8)


def earth_quake():
    length = 1.3
    t = S.t_axis(length)
    rng = np.random.default_rng(313)
    boom = _boom(t, 90, 28, 0.45)
    rumble = _sweep_lp(rng.standard_normal(len(t)), 260 * np.exp(-t / 0.6) + 60) * _decay(t, 0.5)
    grit = _clicks(t, rng, np.sort(rng.uniform(0.02, 1.0, 70)), 0.005, 1800, 1200) * _decay(t, 0.4)
    crack = _band(rng.standard_normal(len(t)), 900, 700) * _decay(t, 0.03)
    x = 1.4 * _unit(boom) + _unit(rumble) + 0.35 * _unit(grit) + 0.7 * _unit(crack)
    return _finish(x, t, length, 0.92, 0.002, 0.2, drive=1.8)


def earth_charge():
    length = 1.2
    t = S.t_axis(length)
    rng = np.random.default_rng(314)
    k = t / length
    rumble = _sweep_lp(rng.standard_normal(len(t)), 80 + 220 * k) * k ** 1.5
    sub = _tone(35 + 20 * k, [1, 0.5, 0.25]) * k ** 2
    times = []
    at = 0.1
    while at < length - 0.05:
        times.append(at)
        at += 0.12 * (1 - 0.8 * at / length)
    pebbles = _clicks(t, rng, times, 0.008, 2200, 1200) * (0.3 + 0.7 * k)
    x = _unit(rumble) + 0.7 * _unit(sub) + 0.4 * _unit(pebbles)
    return _finish(x, t, length, 0.85, 0.05, 0.04)


# ----------------------------------------------------------------------------------------------
# 중력술사
# ----------------------------------------------------------------------------------------------

def gravity_cast():
    length = 0.9
    t = S.t_axis(length)
    k = t / length
    f = 210 * np.exp(-k * 1.2) * (1 + 0.06 * np.sin(2 * np.pi * (9 - 4 * k) * t))
    hum = _tone(f, [1.0, 0.0, 0.45, 0.0, 0.2])
    woomp = _boom(t, 160, 50, 0.18)
    x = _unit(hum) * np.sin(np.pi * np.clip(k * 1.05, 0, 1)) + 0.9 * _unit(woomp)
    return _finish(x, t, length, 0.8, 0.005, 0.15)


def gravity_collapse():
    length = 0.8
    t = S.t_axis(length)
    rng = np.random.default_rng(321)
    hit = 0.55
    pre = np.clip(t / hit, 0, 1) ** 3 * (t < hit)
    suck = _sweep_bp(rng.standard_normal(len(t)), 300 + 2500 * np.clip(t / hit, 0, 1) ** 2) * pre
    tone = _tone(90 + 400 * np.clip(t / hit, 0, 1) ** 2, [1, 0.5, 0.3]) * pre
    thump = _boom(t, 110, 35, 0.12, hit) + 0.5 * _band(rng.standard_normal(len(t)), 250, 180) * _decay(t, 0.05, hit)
    x = 0.7 * _unit(suck) + 0.5 * _unit(tone) + 1.4 * _unit(thump)
    return _finish(x, t, length, 0.9, 0.01, 0.05)


def gravity_lift():
    length = 1.1
    t = S.t_axis(length)
    rng = np.random.default_rng(322)
    k = t / length
    f = 120 * np.exp(k * 1.6)
    glide = _tone(f, [1.0, 0.0, 0.5, 0.0, 0.25])
    shimmer = _sweep_bp(rng.standard_normal(len(t)), 3000 + 2000 * k) * (0.5 + 0.5 * np.sin(2 * np.pi * 14 * t))
    x = _unit(glide) + 0.25 * _unit(shimmer)
    return _finish(x * np.sin(np.pi * np.clip(k, 0, 1)) ** 0.6, t, length, 0.8, 0.05, 0.2)


def gravity_slam():
    length = 1.0
    t = S.t_axis(length)
    rng = np.random.default_rng(323)
    hit = 0.22
    k = np.clip(t / hit, 0, 1)
    whistle = _tone(1400 - 1000 * k, [1, 0.2]) * k ** 2 * (t < hit)
    boom = _boom(t, 140, 30, 0.35, hit)
    crack = _band(rng.standard_normal(len(t)), 1100, 900) * _decay(t, 0.025, hit)
    debris = _clicks(t, rng, np.sort(rng.uniform(hit, 0.8, 30)), 0.004, 1600, 900) * _decay(t, 0.25, hit)
    x = 0.4 * _unit(whistle) + 1.5 * _unit(boom) + 0.8 * _unit(crack) + 0.3 * _unit(debris)
    return _finish(x, t, length, 0.92, 0.01, 0.15, drive=2)


# ----------------------------------------------------------------------------------------------
# 수호자
# ----------------------------------------------------------------------------------------------

def guardian_clang():
    length = 0.8
    t = S.t_axis(length)
    rng = np.random.default_rng(331)
    bell = _bell(t, 520, [1, 2.76, 5.4, 8.93, 1.5], [1, 0.6, 0.35, 0.2, 0.3], [0.35, 0.18, 0.09, 0.05, 0.25])
    strike = _band(rng.standard_normal(len(t)), 3000, 2000) * _decay(t, 0.008)
    thud = _boom(t, 160, 80, 0.05)
    x = _unit(bell) + 0.6 * _unit(strike) + 0.7 * _unit(thud)
    return _finish(x, t, length, 0.85, 0.001, 0.1, drive=2.5)


def guardian_ward():
    length = 1.0
    t = S.t_axis(length)
    rng = np.random.default_rng(332)
    k = t / length
    chord = np.zeros_like(t)
    for f0, d in ((660, 0.0), (830, 0.04), (990, 0.08), (1320, 0.12)):
        chord += np.sin(2 * np.pi * f0 * t * (1 + 0.002 * np.sin(2 * np.pi * 5 * t))) * np.clip((t - d) / 0.25, 0, 1)
    chord *= np.exp(-np.clip(t - 0.35, 0, None) / 0.35)
    sparkle = _clicks(t, rng, np.sort(rng.uniform(0.05, 0.8, 24)), 0.003, 6000, 1500)
    x = _unit(chord) + 0.25 * _unit(sparkle) * (1 - k)
    return _finish(x, t, length, 0.75, 0.02, 0.15)


def guardian_shatter():
    length = 0.8
    t = S.t_axis(length)
    rng = np.random.default_rng(333)
    crack = _band(rng.standard_normal(len(t)), 4000, 2500) * _decay(t, 0.03)
    shards = np.zeros_like(t)
    for i in range(14):
        st = rng.uniform(0.0, 0.45)
        f = rng.uniform(2500, 6500)
        shards += _bell(t, f, [1, 1.53], [1, 0.4], [rng.uniform(0.04, 0.12), 0.03], st) * rng.uniform(0.4, 1)
    thump = _boom(t, 200, 90, 0.06)
    x = 1.2 * _unit(crack) + 0.8 * _unit(shards) + 0.5 * _unit(thump)
    return _finish(x, t, length, 0.85, 0.001, 0.15, drive=3)


def guardian_sanctum():
    length = 1.5
    t = S.t_axis(length)
    bell = _bell(t, 196, [1, 2.0, 2.4, 3.0, 4.2, 5.4], [1, 0.6, 0.5, 0.35, 0.25, 0.12], [0.9, 0.7, 0.6, 0.4, 0.25, 0.15])
    k = t / length
    pad = np.zeros_like(t)
    for f0 in (294, 370, 440, 587):
        pad += _tone(np.full_like(t, f0) * (1 + 0.003 * np.sin(2 * np.pi * 4.5 * t)), [1, 0.3, 0.12])
    pad *= np.sin(np.pi * np.clip(k, 0, 1)) ** 1.2
    thud = _boom(t, 120, 50, 0.2)
    x = _unit(bell) + 0.55 * _unit(pad) + 0.8 * _unit(thud)
    return _finish(x, t, length, 0.85, 0.002, 0.3)


# ----------------------------------------------------------------------------------------------
# 광부
# ----------------------------------------------------------------------------------------------

def miner_pick():
    length = 0.5
    t = S.t_axis(length)
    rng = np.random.default_rng(341)
    tick = _bell(t, 2100, [1, 2.3, 3.7], [1, 0.5, 0.3], [0.03, 0.02, 0.012])
    hit = _band(rng.standard_normal(len(t)), 2500, 1500) * _decay(t, 0.01)
    crumble = _clicks(t, rng, np.sort(rng.uniform(0.02, 0.35, 36)), 0.006, 1200, 800) * _decay(t, 0.15)
    x = _unit(tick) + 0.9 * _unit(hit) + 0.6 * _unit(crumble)
    return _finish(x, t, length, 0.85, 0.001, 0.1, drive=3)


def miner_cart():
    length = 1.0
    t = S.t_axis(length)
    rng = np.random.default_rng(342)
    clank = _bell(t, 340, [1, 2.6, 4.3], [1, 0.6, 0.3], [0.12, 0.07, 0.04]) + 0.6 * _band(rng.standard_normal(len(t)), 1500, 900) * _decay(t, 0.02)
    times, at = [], 0.12
    while at < length - 0.02:
        times.append(at)
        at += 0.11 * np.exp(-at * 1.4) + 0.03
    rattle = _clicks(t, rng, times, 0.012, 900, 500)
    roll = _sweep_lp(rng.standard_normal(len(t)), 200 + 300 * t / length) * np.clip((t - 0.1) / 0.3, 0, 1)
    x = _unit(clank) + 0.7 * _unit(rattle) + 0.5 * _unit(roll)
    return _finish(x, t, length, 0.85, 0.001, 0.15, drive=2)


def miner_crash():
    length = 0.9
    t = S.t_axis(length)
    rng = np.random.default_rng(343)
    thud = _boom(t, 130, 50, 0.15)
    splinter = _clicks(t, rng, np.sort(rng.uniform(0.0, 0.3, 50)), 0.01, 1300, 1000) * _decay(t, 0.2)
    metal = np.zeros_like(t)
    for i in range(5):
        metal += _bell(t, rng.uniform(500, 1400), [1, 2.4, 3.9], [1, 0.5, 0.3], [0.1, 0.06, 0.03], rng.uniform(0.02, 0.4))
    x = 1.2 * _unit(thud) + 0.9 * _unit(splinter) + 0.5 * _unit(metal)
    return _finish(x, t, length, 0.9, 0.001, 0.15, drive=2)


def miner_rockfall():
    length = 1.1
    t = S.t_axis(length)
    rng = np.random.default_rng(344)
    boom = _boom(t, 100, 35, 0.3)
    crunch = _band(rng.standard_normal(len(t)), 700, 500) * _decay(t, 0.08)
    rubble = _clicks(t, rng, np.sort(rng.uniform(0.05, 0.95, 60)), 0.008, 1400, 900) * _decay(t, 0.4, 0.05)
    x = 1.3 * _unit(boom) + 0.9 * _unit(crunch) + 0.45 * _unit(rubble)
    return _finish(x, t, length, 0.9, 0.001, 0.2, drive=2)


# ----------------------------------------------------------------------------------------------
# 시간술사
# ----------------------------------------------------------------------------------------------

def chrono_tick():
    length = 0.4
    t = S.t_axis(length)
    rng = np.random.default_rng(351)
    tick = _bell(t, 3200, [1, 1.7], [1, 0.5], [0.015, 0.01]) + 0.5 * _band(rng.standard_normal(len(t)), 5000, 2000) * _decay(t, 0.004)
    tock = _bell(t, 2100, [1, 1.6], [1, 0.4], [0.02, 0.012], 0.18) + 0.4 * _band(rng.standard_normal(len(t)), 3000, 1500) * _decay(t, 0.005, 0.18)
    x = _unit(tick) + 0.8 * _unit(tock)
    return _finish(x, t, length, 0.8, 0.0005, 0.05, drive=2.5)


def chrono_rewind():
    length = 1.2
    t = S.t_axis(length)
    rng = np.random.default_rng(352)
    k = t / length
    # a struck chime played backwards: it swells in and cuts off
    chime = _bell(t[::-1], 880, [1, 2.0, 3.01, 4.2], [1, 0.5, 0.3, 0.15], [0.35, 0.25, 0.15, 0.1])
    whoosh = _sweep_bp(rng.standard_normal(len(t)), 600 + 3000 * k ** 2) * k ** 2
    times, at, gap = [], 0.05, 0.16
    while at < length - 0.05:
        times.append(at)
        gap = max(0.025, gap * 0.85)
        at += gap
    ticks = _clicks(t, rng, times, 0.003, 4000, 1500)
    x = _unit(chime) + 0.5 * _unit(whoosh) + 0.4 * _unit(ticks)
    return _finish(x, t, length, 0.8, 0.01, 0.02)


def chrono_stop():
    length = 1.5
    t = S.t_axis(length)
    # a deep bell whose pitch sags to a halt (the tape stopping)
    sag = np.clip(1 - 0.55 * (t / length) ** 1.8, 0.3, 1)
    ph = 2 * np.pi * np.cumsum(220 * sag) / SR
    bell = np.zeros_like(t)
    for r, a, tau in ((1, 1, 0.9), (2.0, 0.55, 0.6), (2.76, 0.4, 0.45), (5.4, 0.2, 0.2), (0.5, 0.6, 1.0)):
        bell += a * np.sin(r * ph) * np.exp(-t / tau)
    thud = _boom(t, 90, 40, 0.3)
    x = _unit(bell) + 0.7 * _unit(thud)
    return _finish(x, t, length, 0.85, 0.002, 0.25)


def chrono_resume():
    length = 0.8
    t = S.t_axis(length)
    rng = np.random.default_rng(354)
    k = t / length
    crack = _band(rng.standard_normal(len(t)), 4500, 2500) * _decay(t, 0.02)
    shards = np.zeros_like(t)
    for i in range(8):
        shards += _bell(t, rng.uniform(3000, 7000), [1], [1], [rng.uniform(0.03, 0.1)], rng.uniform(0, 0.2))
    rise = _tone(300 * np.exp(k * 2.2), [1, 0.4, 0.15]) * np.sin(np.pi * np.clip(k, 0, 1)) ** 1.5
    x = _unit(crack) + 0.6 * _unit(shards) + 0.6 * _unit(rise)
    return _finish(x, t, length, 0.85, 0.001, 0.1, drive=3)


FUNCS = {
    ("farmer", "reap"): farmer_reap, ("farmer", "sprout"): farmer_sprout, ("farmer", "snap"): farmer_snap, ("farmer", "ult"): farmer_ult,
    ("earth", "punch"): earth_punch, ("earth", "rise"): earth_rise, ("earth", "quake"): earth_quake, ("earth", "charge"): earth_charge,
    ("gravity", "cast"): gravity_cast, ("gravity", "collapse"): gravity_collapse, ("gravity", "lift"): gravity_lift,
    ("gravity", "slam"): gravity_slam,
    ("guardian", "clang"): guardian_clang, ("guardian", "ward"): guardian_ward, ("guardian", "shatter"): guardian_shatter,
    ("guardian", "sanctum"): guardian_sanctum,
    ("miner", "pick"): miner_pick, ("miner", "cart"): miner_cart, ("miner", "crash"): miner_crash, ("miner", "rockfall"): miner_rockfall,
    ("chrono", "tick"): chrono_tick, ("chrono", "rewind"): chrono_rewind, ("chrono", "stop"): chrono_stop, ("chrono", "resume"): chrono_resume,
}


def clips():
    return {key: (FUNCS[key](), 0) for key in NAMES}
