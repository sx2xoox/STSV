"""
능력자 대전's sounds, worker B's share (낚시꾼 · 택배 기사 · 바람술사 · 그림자 · 건축가, and 순간이동술사), synthesized like
sounds.py (numpy, original, nothing sampled, fixed seeds) and written by `python3 -I sounds.py --ability-only` to
sounds/ability/<id>_<kind>.ogg, events stsv:ability.<id>.<kind> (played by Fx.sound(at, "<id>.<kind>", ...), always
layered over a vanilla sound so players without the pack still hear the hit).

  angler.cast       the rod whipped forward: a rising whoosh and the reel's ratchet spinning out
  angler.hook       the barb biting: a dull thump, a steel clank, a slap of water
  angler.reel       the reel wound hard: a ratchet clicking faster and faster
  angler.net        the weighted net landing: a heavy splash, the sinkers' thud, bubbles
  courier.dash      the shoulder charge: a low rev and a rush of air
  courier.crash     the parcel landing on someone: a heavy thump inside a crunch of cardboard
  courier.horn      same-day delivery: two quick honks of a scooter horn and a bell
  wind.gust         one sweep of the fan: a broad whoosh swirling past
  wind.jump         the second jump: a short puff underfoot
  wind.inhale       the tornado gathering: the air drawn in, rising, cut off
  wind.tornado      the tornado: a deep howl with a whistle wandering over it (played again every second)
  shadow.hide       sinking into the shadow: a reversed swell into a muffled thud
  shadow.cut        a cut from behind: a thin slice, a low thump, a dissonant ring
  shadow.mark       the execution's mark: a dark drone and a double heartbeat
  shadow.execute    the execution: a swell, a great slice and a sub boom
  builder.knock     the mallet on wood: a hollow knock
  builder.wall      the wall going up: four quick knocks climbing, a creak
  builder.slam      the stone cell slamming shut: a heavy thud and gravel
  builder.collapse  the roof caving in: a rumble full of crumbling stone
  blink.tear        space torn open: a zip up through a glassy shimmer
  blink.ambush      the ambush: a crystal cracking
  blink.swap        the swap: a whine winding up and a snap
"""

import numpy as np

import sounds as S

SR = S.SR

NAMES = [("angler", "cast"), ("angler", "hook"), ("angler", "reel"), ("angler", "net"),
         ("courier", "dash"), ("courier", "crash"), ("courier", "horn"),
         ("wind", "gust"), ("wind", "jump"), ("wind", "inhale"), ("wind", "tornado"),
         ("shadow", "hide"), ("shadow", "cut"), ("shadow", "mark"), ("shadow", "execute"),
         ("builder", "knock"), ("builder", "wall"), ("builder", "slam"), ("builder", "collapse"),
         ("blink", "tear"), ("blink", "ambush"), ("blink", "swap")]


# ------------------------------------------------------------------------------------------------
# Little helpers
# ------------------------------------------------------------------------------------------------

def _rms(x):
    return np.sqrt(np.mean(x ** 2)) + 1e-12


def _u(x):
    """Unit RMS."""
    return x / _rms(x)


def _fade(t, attack, release, length):
    return np.clip(t / max(attack, 1e-6), 0, 1) * np.clip((length - t) / max(release, 1e-6), 0, 1)


def _tone(freq, harmonics):
    ph = 2 * np.pi * np.cumsum(freq) / SR
    out = np.zeros_like(freq)
    for k, w in enumerate(harmonics, start=1):
        out += w * np.sin(k * ph)
    return out


def _band(x, fc, q):
    """A band-pass whose centre follows fc (Hz, a number or an array): a state-variable filter, sample by sample."""
    fc = np.broadcast_to(np.asarray(fc, dtype=float), x.shape)
    f = 2 * np.sin(np.pi * np.clip(fc, 20, SR * 0.22) / SR)
    damp = 1.0 / q
    lo = bp = 0.0
    out = np.empty_like(x)
    for i in range(len(x)):
        hi = x[i] - lo - damp * bp
        bp += f[i] * hi
        lo += f[i] * bp
        out[i] = bp
    return out


def _noise(seed, t):
    return np.random.default_rng(seed).standard_normal(len(t))


def _thump(t, f0, f1, decay, at=0.0):
    """A low drum-like thud: a sine falling from f0 to f1, dying away (starting at `at` seconds)."""
    tt = np.clip(t - at, 0, None)
    f = f1 + (f0 - f1) * np.exp(-tt / 0.04)
    ph = 2 * np.pi * np.cumsum(np.where(t >= at, f, 0)) / SR
    return np.where(t >= at, np.sin(ph) * np.exp(-tt / decay), 0)


def _ring(t, partials, decay, at=0.0):
    """Inharmonic partials (Hz, weight), struck at `at`: metal or crystal."""
    tt = t - at
    out = np.zeros_like(t)
    for k, (f, w) in enumerate(partials):
        out += w * np.sin(2 * np.pi * f * tt) * np.exp(-np.clip(tt, 0, None) / (decay / (1 + 0.35 * k)))
    return np.where(tt >= 0, out, 0)


def _clicks(t, times, seed, width=0.004, centre=2600, q=3.0):
    """Short filtered clicks at the given times (a ratchet, a crackle)."""
    rng = np.random.default_rng(seed)
    x = np.zeros_like(t)
    for c in times:
        i = int(c * SR)
        n = int(width * SR)
        if i + n >= len(t):
            break
        x[i:i + n] += rng.standard_normal(n) * np.exp(-np.arange(n) / (n / 3)) * rng.uniform(0.6, 1.0)
    return _band(x, centre, q)


def _done(x, level=0.85, fade_out=0.04):
    t = S.t_axis(len(x) / SR)
    return S.normalize(x * np.clip((len(x) / SR - t) / fade_out, 0, 1), level)


# ------------------------------------------------------------------------------------------------
# 낚시꾼
# ------------------------------------------------------------------------------------------------

def angler_cast():
    length = 0.55
    t = S.t_axis(length)
    k = t / length
    whoosh = _band(_noise(101, t), 500 + 2600 * np.sin(np.pi * np.clip(k * 1.3, 0, 1)) ** 2, 2.2)
    whoosh *= np.sin(np.pi * np.clip(k * 1.6, 0, 1)) ** 1.5
    times = []
    c, gap = 0.05, 0.012
    while c < length - 0.05:
        times.append(c)
        c += gap
        gap *= 1.09
    ratchet = _clicks(t, times, 102, centre=3200, q=4) * np.exp(-t / 0.35)
    return _done(_u(whoosh) + 0.6 * _u(ratchet))


def angler_hook():
    length = 0.6
    t = S.t_axis(length)
    thump = _thump(t, 160, 55, 0.12)
    clank = _ring(t, [(1870, 1.0), (2710, 0.7), (3950, 0.45), (5230, 0.25)], 0.12, at=0.004)
    splash = _band(_noise(111, t), 3000, 0.9) * np.exp(-np.clip(t - 0.02, 0, None) / 0.12) * (t > 0.02)
    return _done(1.0 * _u(thump) + 0.45 * _u(clank) + 0.55 * _u(splash))


def angler_reel():
    length = 0.6
    t = S.t_axis(length)
    times = []
    c, gap = 0.0, 0.045
    while c < length - 0.01:
        times.append(c)
        c += gap
        gap = max(0.011, gap * 0.86)
    ratchet = _clicks(t, times, 121, centre=2400, q=5)
    whir = _band(_noise(122, t), 900 + 1400 * t / length, 6) * (t / length)
    return _done(_u(ratchet) + 0.3 * _u(whir), fade_out=0.06)


def angler_net():
    length = 1.2
    t = S.t_axis(length)
    rng = np.random.default_rng(131)
    splash = _band(_noise(132, t), 900 + 1600 * np.exp(-t / 0.15), 0.7) * np.exp(-t / 0.28)
    thud = _thump(t, 120, 45, 0.18) + 0.6 * _thump(t, 140, 60, 0.1, at=0.09) + 0.5 * _thump(t, 130, 55, 0.1, at=0.16)
    bubbles = np.zeros_like(t)
    for _ in range(14):
        at = rng.uniform(0.15, 1.0)
        f0 = rng.uniform(450, 1100)
        tt = t - at
        on = (tt >= 0) & (tt < 0.06)
        bubbles += np.where(on, np.sin(2 * np.pi * (f0 * tt + 4000 * tt ** 2)) * np.exp(-np.clip(tt, 0, None) / 0.02), 0)
    return _done(_u(splash) + 1.1 * _u(thud) + 0.35 * _u(bubbles) * np.exp(-t / 0.6))


# ------------------------------------------------------------------------------------------------
# 택배 기사
# ------------------------------------------------------------------------------------------------

def courier_dash():
    length = 0.6
    t = S.t_axis(length)
    k = t / length
    f = 55 + 95 * np.sin(np.pi * np.clip(k * 1.2, 0, 1))
    rev = _tone(f, [1.0, 0.7, 0.5, 0.4, 0.3, 0.2])
    rev = S.eq(rev, lambda fr: S.lowpass(fr, 900, 2)) * (0.6 + 0.4 * np.sign(np.sin(2 * np.pi * 28 * t)))
    rush = _band(_noise(141, t), 300 + 1100 * k, 1.2)
    env = _fade(t, 0.03, 0.2, length)
    return _done((_u(rev) + 0.8 * _u(rush)) * env)


def courier_crash():
    length = 0.7
    t = S.t_axis(length)
    rng = np.random.default_rng(151)
    thump = _thump(t, 140, 42, 0.16)
    times = np.sort(rng.uniform(0.0, 0.28, 40) ** 1.6)
    crunch = _clicks(t, times, 152, width=0.006, centre=1500, q=1.2) * np.exp(-t / 0.2)
    body = _band(_noise(153, t), 380, 1.5) * np.exp(-t / 0.09)
    return _done(1.2 * _u(thump) + 0.7 * _u(crunch) + 0.5 * _u(body))


def courier_horn():
    length = 1.15
    t = S.t_axis(length)
    out = np.zeros_like(t)
    for start, dur in ((0.0, 0.16), (0.22, 0.26)):
        tt = t - start
        on = (tt >= 0) & (tt < dur)
        tone = _tone(np.full_like(t, 440.0), [1, 0.8, 0.6, 0.5, 0.35, 0.25]) + _tone(np.full_like(t, 554.0), [1, 0.8, 0.6, 0.5, 0.35])
        out += np.where(on, tone * np.clip(tt / 0.01, 0, 1) * np.clip((dur - tt) / 0.02, 0, 1), 0)
    out = S.eq(out, lambda fr: S.peak(fr, 1800, 700, 1.4) * S.lowpass(fr, 5000, 2))
    bell = _ring(t, [(2350, 1.0), (3920, 0.5), (5480, 0.3)], 0.5, at=0.55)
    return _done(_u(out) + 0.55 * _u(bell))


# ------------------------------------------------------------------------------------------------
# 바람술사
# ------------------------------------------------------------------------------------------------

def wind_gust():
    length = 0.8
    t = S.t_axis(length)
    k = t / length
    fc = 300 + 2600 * np.sin(np.pi * np.clip(k * 1.15, 0, 1)) ** 1.5
    x = _band(_noise(161, t), fc, 1.6) * (0.7 + 0.3 * np.sin(2 * np.pi * 9 * t))
    swirl = _band(_noise(162, t), 1200 + 600 * np.sin(2 * np.pi * 3 * t), 8)
    env = np.sin(np.pi * np.clip(k * 1.1, 0, 1)) ** 1.2
    return _done((_u(x) + 0.35 * _u(swirl)) * env)


def wind_jump():
    length = 0.28
    t = S.t_axis(length)
    x = _band(_noise(171, t), 700 + 1500 * np.exp(-t / 0.06), 1.0) * np.exp(-t / 0.07)
    return _done(_u(x) * _fade(t, 0.005, 0.05, length) + 0.4 * _u(_thump(t, 110, 60, 0.05)))


def wind_inhale():
    length = 1.0
    t = S.t_axis(length)
    k = t / length
    x = _band(_noise(181, t), 250 + 2400 * k ** 2, 2.5) * k ** 2.2
    whistle = _tone(500 + 1200 * k ** 2, [1, 0.2]) * k ** 3
    return _done((_u(x) + 0.18 * _u(whistle)) * np.clip((length - t) / 0.015, 0, 1), fade_out=0.015)


def wind_tornado():
    length = 1.4
    t = S.t_axis(length)
    howl = _band(_noise(191, t), 330 + 160 * np.sin(2 * np.pi * 1.3 * t), 2.0)
    rumble = S.eq(_noise(192, t), lambda fr: S.lowpass(fr, 140, 3))
    whistle = _tone(900 + 350 * np.sin(2 * np.pi * 0.8 * t + 1) + 120 * np.sin(2 * np.pi * 5 * t), [1, 0.15])
    env = _fade(t, 0.18, 0.3, length) * (0.8 + 0.2 * np.sin(2 * np.pi * 2.2 * t))
    return _done((_u(howl) + 0.8 * _u(rumble) + 0.12 * _u(whistle)) * env, level=0.8)


# ------------------------------------------------------------------------------------------------
# 그림자
# ------------------------------------------------------------------------------------------------

def shadow_hide():
    length = 0.8
    t = S.t_axis(length)
    k = t / 0.55
    swell = _band(_noise(201, t), 2500 - 2100 * np.clip(k, 0, 1), 1.4) * np.where(t < 0.55, np.clip(k, 0, 1) ** 2.5, np.exp(-(t - 0.55) / 0.03))
    thud = _thump(t, 90, 38, 0.18, at=0.55)
    muffled = S.eq(thud + 0.3 * swell, lambda fr: S.lowpass(fr, 1800, 2))
    return _done(_u(muffled) + 0.4 * _u(swell))


def shadow_cut():
    length = 0.6
    t = S.t_axis(length)
    slice_ = _band(_noise(211, t), 6500 - 3500 * np.clip(t / 0.08, 0, 1), 3) * np.exp(-t / 0.05)
    thump = _thump(t, 110, 40, 0.14, at=0.01)
    ring = _ring(t, [(613, 1.0), (869, 0.8), (1297, 0.5), (1777, 0.3)], 0.35, at=0.01)
    return _done(_u(slice_) + 0.9 * _u(thump) + 0.3 * _u(ring))


def shadow_mark():
    length = 1.4
    t = S.t_axis(length)
    drone = _tone(np.full_like(t, 55.0) * (1 + 0.01 * np.sin(2 * np.pi * 0.7 * t)), [1, 0.6, 0.4, 0.25, 0.2]) \
        + 0.6 * _tone(np.full_like(t, 58.3), [1, 0.5, 0.3])
    drone = S.eq(drone, lambda fr: S.lowpass(fr, 400, 2)) * _fade(t, 0.3, 0.3, length)
    beat = _thump(t, 80, 40, 0.09, at=0.25) + 0.8 * _thump(t, 75, 38, 0.1, at=0.43) \
        + _thump(t, 80, 40, 0.09, at=0.95) + 0.8 * _thump(t, 75, 38, 0.1, at=1.13)
    whisper = _band(_noise(221, t), 3800 + 800 * np.sin(2 * np.pi * 1.7 * t), 5) * _fade(t, 0.4, 0.4, length) * 0.5
    return _done(0.8 * _u(drone) + 1.0 * _u(beat) + 0.25 * _u(whisper))


def shadow_execute():
    length = 1.4
    t = S.t_axis(length)
    k = np.clip(t / 0.4, 0, 1)
    swell = _band(_noise(231, t), 400 + 3500 * k ** 2, 2) * np.where(t < 0.4, k ** 3, 0)
    tt = t - 0.4
    slice_ = np.where(tt >= 0, _band(_noise(232, t), 7000 - 4500 * np.clip(tt / 0.12, 0, 1), 2.5) * np.exp(-np.clip(tt, 0, None) / 0.08), 0)
    boom = _thump(t, 90, 30, 0.45, at=0.4)
    ring = _ring(t, [(311, 1.0), (467, 0.8), (733, 0.6), (1093, 0.4)], 0.7, at=0.4)
    return _done(0.5 * _u(swell) + _u(slice_) + 1.3 * _u(boom) + 0.35 * _u(ring))


# ------------------------------------------------------------------------------------------------
# 건축가
# ------------------------------------------------------------------------------------------------

def _knock(t, at, pitch=1.0, seed=241):
    tt = t - at
    on = tt >= 0
    wood = _ring(t, [(620 * pitch, 1.0), (1410 * pitch, 0.6), (2230 * pitch, 0.3)], 0.06, at=at)
    tap = np.where(on, _band(_noise(seed, t), 2600, 2) * np.exp(-np.clip(tt, 0, None) / 0.008), 0)
    return wood + 0.5 * tap / (_rms(tap) + 1e-9) * _rms(wood)


def builder_knock():
    length = 0.3
    t = S.t_axis(length)
    return _done(_knock(t, 0.0) + 0.6 * _thump(t, 180, 90, 0.04))


def builder_wall():
    length = 0.85
    t = S.t_axis(length)
    x = sum(_knock(t, 0.1 * i, 0.9 + 0.12 * i, 251 + i) for i in range(4))
    creak = _tone(220 + 60 * np.sin(2 * np.pi * 1.5 * t), [1, 0.6, 0.5, 0.4]) * (np.sin(2 * np.pi * 34 * t) > 0.3)
    creak = S.eq(creak, lambda fr: S.peak(fr, 900, 400, 1.0)) * np.where(t > 0.42, _fade(t - 0.42, 0.05, 0.15, 0.43), 0)
    return _done(_u(x) + 0.25 * _u(creak))


def builder_slam():
    length = 0.9
    t = S.t_axis(length)
    rng = np.random.default_rng(261)
    thud = _thump(t, 100, 34, 0.28)
    crack = _band(_noise(262, t), 1600, 1.0) * np.exp(-t / 0.03)
    gravel = _clicks(t, np.sort(rng.uniform(0.02, 0.6, 70)), 263, width=0.003, centre=2200, q=1.5) * np.exp(-t / 0.25)
    return _done(1.3 * _u(thud) + 0.6 * _u(crack) + 0.5 * _u(gravel))


def builder_collapse():
    length = 1.4
    t = S.t_axis(length)
    rng = np.random.default_rng(271)
    rumble = S.eq(_noise(272, t), lambda fr: S.lowpass(fr, 160, 3)) * _fade(t, 0.02, 0.6, length)
    thuds = sum(_thump(t, rng.uniform(90, 140), rng.uniform(35, 50), 0.15, at=a) for a in (0.0, 0.18, 0.31, 0.5, 0.72))
    crumble = _clicks(t, np.sort(rng.uniform(0.0, 1.1, 140)), 273, width=0.004, centre=1800, q=1.2) * _fade(t, 0.01, 0.5, length)
    return _done(_u(rumble) + 1.1 * _u(thuds) + 0.5 * _u(crumble))


# ------------------------------------------------------------------------------------------------
# 순간이동술사
# ------------------------------------------------------------------------------------------------

def blink_tear():
    length = 0.42
    t = S.t_axis(length)
    k = t / length
    zip_ = _band(_noise(281, t), 600 + 5000 * k ** 1.5, 4) * np.sin(np.pi * np.clip(k * 1.2, 0, 1))
    glide = _tone(400 + 2200 * k ** 1.3, [1, 0.3, 0.15]) * np.sin(np.pi * k) ** 2
    shimmer = _ring(t, [(3100, 1.0), (4470, 0.7), (6020, 0.4)], 0.15, at=0.25)
    return _done(_u(zip_) + 0.35 * _u(glide) + 0.3 * _u(shimmer))


def blink_ambush():
    length = 0.6
    t = S.t_axis(length)
    crack = _band(_noise(291, t), 4200, 1.2) * np.exp(-t / 0.012)
    crystal = _ring(t, [(1530, 1.0), (2380, 0.8), (3340, 0.6), (4910, 0.4), (6100, 0.25)], 0.25, at=0.003)
    low = _thump(t, 220, 80, 0.07)
    return _done(_u(crack) + 0.6 * _u(crystal) + 0.6 * _u(low))


def blink_swap():
    length = 1.0
    t = S.t_axis(length)
    k = np.clip(t / 0.75, 0, 1)
    whine = _tone(300 + 1500 * k ** 2 + 30 * np.sin(2 * np.pi * 11 * t), [1, 0.5, 0.25]) * np.where(t < 0.75, k ** 2, 0)
    wind = _band(_noise(301, t), 500 + 3000 * k ** 2, 3) * np.where(t < 0.75, k ** 2.5, 0)
    snap = np.where(t >= 0.75, _band(_noise(302, t), 3000, 1) * np.exp(-np.clip(t - 0.75, 0, None) / 0.02), 0)
    boom = _thump(t, 160, 50, 0.12, at=0.75)
    return _done(0.5 * _u(whine) + 0.5 * _u(wind) + _u(snap) + 0.8 * _u(boom))


def clips():
    q = 0
    return {
        ("angler", "cast"): (angler_cast(), q), ("angler", "hook"): (angler_hook(), q), ("angler", "reel"): (angler_reel(), q),
        ("angler", "net"): (angler_net(), q),
        ("courier", "dash"): (courier_dash(), q), ("courier", "crash"): (courier_crash(), q), ("courier", "horn"): (courier_horn(), q),
        ("wind", "gust"): (wind_gust(), q), ("wind", "jump"): (wind_jump(), q), ("wind", "inhale"): (wind_inhale(), q),
        ("wind", "tornado"): (wind_tornado(), q),
        ("shadow", "hide"): (shadow_hide(), q), ("shadow", "cut"): (shadow_cut(), q), ("shadow", "mark"): (shadow_mark(), q),
        ("shadow", "execute"): (shadow_execute(), q),
        ("builder", "knock"): (builder_knock(), q), ("builder", "wall"): (builder_wall(), q), ("builder", "slam"): (builder_slam(), q),
        ("builder", "collapse"): (builder_collapse(), q),
        ("blink", "tear"): (blink_tear(), q), ("blink", "ambush"): (blink_ambush(), q), ("blink", "swap"): (blink_swap(), q),
    }
