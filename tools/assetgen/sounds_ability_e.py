"""
능력자 대전 sounds, worker E's share (the spectacle abilities), synthesized like sounds.py (numpy, original, nothing
sampled) and written by `python3 -I sounds.py --ability-only` as stsv:ability.<id>.<kind> (Fx.sound(at, "<id>.<kind>")).
Each clip is short (<= 1.5 s), mono, deterministic (fixed seeds).

  meteor.charge      the staff calls a star: a glassy chime arpeggio climbing, a shimmer of high noise rising with it
  meteor.fall        a star streaking down: a whistle diving from high to low over a roar that swells as it comes
  meteor.impact      it lands: a deep thud dropping to a sub boom, a crack, crystal shards ringing out in a hall
  meteor.shower      유성우: a wide bright chord swelling up out of nothing, sparkles falling through it
  skyblade.summon    a light sword appears: a clean metallic "shing" (inharmonic partials) after a soft swipe
  skyblade.launch    a sword thrown: a fast airy whoosh with a glassy tone riding up on it
  skyblade.hit       a sword strikes: a hard click, a short bright ring and a thump
  skyblade.descend   빛의 대검 forming: a choir-like chord rising and brightening, a hum under it
  skyblade.slam      the great sword lands: a sub boom, a huge low bell clang and a long ringing tail
  phoenix.cry        the phoenix's call: a raspy bird screech gliding up and falling away
  phoenix.wings      wings of fire: a roaring whoosh with crackles in it
  phoenix.rebirth    rising from the ashes: a low roar climbing into a bright flare and a ringing major chord
  phoenix.blast      a fireball bursting: a round thump, a crackling blast and a rumble
  dragon.roar        the great dragon's roar: a huge growling vowel, rough and swelling, falling off
  dragon.snarl       the whelp: a small, higher snarl
  dragon.breath      fire pouring: a roaring, fluttering wash of noise
  dragon.flap        a great wing beat: a deep "whomp" of moved air
  illusion.shimmer   a trick: a few detuned voices gliding down against each other, phasing
  illusion.split     환영 분산: a reversed swell sucking in, a doubled pop and its echoes
  illusion.mirage    모두가 나: a warped bell whose pitch wobbles, ringing back as echoes
  illusion.vanish    a fake gone: a soft hollow pop with a breathy tail
"""

import numpy as np

import sounds as S

SR = S.SR

NAMES = [("meteor", "charge"), ("meteor", "fall"), ("meteor", "impact"), ("meteor", "shower"),
         ("skyblade", "summon"), ("skyblade", "launch"), ("skyblade", "hit"), ("skyblade", "descend"), ("skyblade", "slam"),
         ("phoenix", "cry"), ("phoenix", "wings"), ("phoenix", "rebirth"), ("phoenix", "blast"),
         ("dragon", "roar"), ("dragon", "snarl"), ("dragon", "breath"), ("dragon", "flap"),
         ("illusion", "shimmer"), ("illusion", "split"), ("illusion", "mirage"), ("illusion", "vanish")]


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


def _saw(freq, top=6000):
    """A band-limited sawtooth following freq."""
    freq = np.asarray(freq, dtype=float)
    ph = 2 * np.pi * np.cumsum(freq) / SR
    out = np.zeros_like(ph)
    n = 1
    while n * np.max(freq) < min(top, SR / 2 * 0.9):
        out += np.sin(n * ph) / n
        n += 1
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


GLASS = ((1.0, 1.0, 1.0), (2.32, 0.6, 0.7), (4.25, 0.35, 0.5), (6.63, 0.2, 0.35), (9.38, 0.1, 0.25))
METAL = ((1.0, 1.0, 1.0), (2.76, 0.7, 0.8), (5.4, 0.45, 0.6), (8.93, 0.25, 0.45), (13.34, 0.12, 0.3))
BELL = ((0.5, 0.8, 1.6), (1.0, 1.0, 1.0), (1.19, 0.55, 0.9), (1.5, 0.4, 0.7), (2.0, 0.5, 0.6), (2.66, 0.25, 0.4), (3.36, 0.15, 0.3))


def _band(rng, n, lo, hi):
    """Noise band-limited to lo..hi Hz, unit RMS."""
    x = rng.standard_normal(n)
    return _unit(S.eq(x, lambda f: S.highpass(f, lo, 2) * S.lowpass(f, hi, 2)))


def _sweep_noise(rng, t, lo, hi, q=0.35):
    """Noise through a band whose centre glides from lo to hi (Hz) over the clip (done in short overlapping blocks)."""
    n = len(t)
    x = rng.standard_normal(n)
    out = np.zeros(n)
    block = 1024
    win = np.hanning(block)
    for s in range(0, n, block // 2):
        seg = x[s:s + block]
        if len(seg) < block:
            seg = np.pad(seg, (0, block - len(seg)))
        k = min(1.0, s / max(1, n - 1))
        c = lo * (hi / lo) ** k
        f = np.fft.rfftfreq(block, 1 / SR)
        g = np.exp(-((f - c) / (c * q)) ** 2)
        y = np.fft.irfft(np.fft.rfft(seg * win) * g, block)
        m = min(block, n - s)
        out[s:s + m] += y[:m]
    return _unit(out)


def _boom(t, f0, f1, drop, decay):
    """A thud: a sine diving from f0 to f1 (time constant drop), dying over decay."""
    f = f1 + (f0 - f1) * np.exp(-t / drop)
    return np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t / decay)


def _crackle(rng, t, rate, decay=0.004, lo=1500):
    """Random sharp ticks (fire crackle), about rate per second."""
    n = len(t)
    clicks = np.zeros(n)
    count = int(rate * t[-1])
    for i in rng.integers(0, n, count):
        clicks[i] += rng.uniform(0.3, 1.0) * rng.choice((-1, 1))
    ir = np.exp(-np.arange(int(SR * decay * 6)) / (SR * decay))
    y = np.convolve(clicks, ir)[:n]
    return _unit(S.eq(y, lambda f: S.highpass(f, lo, 2)))


def _hall(x, seconds, mix, seed, bright=4000):
    """A simple hall: the clip convolved with a decaying noise tail (FFT), mixed in."""
    rng = np.random.default_rng(seed)
    n = int(seconds * SR)
    ir = rng.standard_normal(n) * np.exp(-np.arange(n) / (SR * seconds / 5))
    ir = S.eq(ir, lambda f: S.lowpass(f, bright, 1))
    ir /= np.sqrt(np.sum(ir ** 2)) + 1e-12
    size = len(x) + n
    wet = np.fft.irfft(np.fft.rfft(x, size) * np.fft.rfft(ir, size), size)[:len(x)]
    return x + mix * wet * _rms(x) / (_rms(wet) + 1e-12)


def _place(out, clip, at, gain=1.0):
    i = int(at * SR)
    if i >= len(out):
        return
    n = min(len(clip), len(out) - i)
    out[i:i + n] += gain * clip[:n]


def _fade(x, ms=10):
    a, n = int(SR * 0.001), int(SR * ms / 1000)
    if len(x) > a + n:
        x[:a] *= np.linspace(0, 1, a)
        x[-n:] *= np.linspace(1, 0, n)
    return x


def _done(x, level):
    return S.normalize(_fade(np.array(x, dtype=float)), level)


def _formant(x, formants):
    """Filters x through vowel resonances [(centre Hz, width Hz, boost)]."""
    def g(f):
        out = np.full_like(f, 0.15)
        for c, w, b in formants:
            out = out + b * np.exp(-((f - c) / w) ** 2)
        return out
    return S.eq(x, g)


# ----------------------------------------------------------------------------------------------
# 유성술사: rose glass and night air
# ----------------------------------------------------------------------------------------------

def meteor_charge():
    length = 0.9
    t = S.t_axis(length)
    rng = np.random.default_rng(601)
    out = np.zeros_like(t)
    # a climbing arpeggio of glass chimes (E major pentatonic, up an octave and a half)
    for i, f in enumerate((1318.5, 1480.0, 1661.2, 1975.5, 2217.5, 2637.0)):
        tt = S.t_axis(length - i * 0.09)
        _place(out, _bell(tt, f, GLASS, 0.22) * (0.6 + 0.08 * i), i * 0.09)
    shimmer = _sweep_noise(rng, t, 2500, 8000, 0.25) * (t / length) ** 1.5 * 0.35
    return _done(_hall(out + shimmer, 0.5, 0.35, 602), 0.8)


def meteor_fall():
    length = 1.0
    t = S.t_axis(length)
    rng = np.random.default_rng(603)
    k = t / length
    whistle = _tone(2600 * (1 - 0.72 * k ** 1.3), [1.0, 0.15]) * (0.3 + 0.7 * k)
    roar = _sweep_noise(rng, t, 500, 1800, 0.6) * k ** 2 * 1.3
    sparkle = _band(rng, len(t), 4000, 9000) * (0.5 + 0.5 * np.sin(2 * np.pi * 23 * t)) * 0.18 * k
    x = whistle / _rms(whistle) * 0.7 + roar + sparkle
    return _done(x * _env(t, 0.15, 0.03, length), 0.8)


def meteor_impact():
    length = 1.3
    t = S.t_axis(length)
    rng = np.random.default_rng(604)
    out = _boom(t, 140, 38, 0.06, 0.35) * 1.6
    out += _band(rng, len(t), 800, 7000) * np.exp(-t / 0.03) * 0.9
    out += _band(rng, len(t), 60, 400) * np.exp(-t / 0.25) * 0.6
    for i in range(7):
        f = rng.uniform(1800, 4200)
        at = 0.02 + rng.uniform(0, 0.25)
        _place(out, _bell(S.t_axis(0.6), f, GLASS, 0.12) * rng.uniform(0.15, 0.35), at)
    return _done(_hall(out, 0.7, 0.4, 605, 3000), 0.95)


def meteor_shower():
    length = 1.5
    t = S.t_axis(length)
    rng = np.random.default_rng(606)
    swell = np.clip(t / 0.9, 0, 1) ** 2 * np.clip((length - t) / 0.4, 0, 1)
    pad = np.zeros_like(t)
    for f in (220.0, 277.2, 329.6, 440.0, 554.4):
        for d in (-0.004, 0.004):
            pad += _saw(f * (1 + d) * (1 + 0.003 * np.sin(2 * np.pi * 5 * t)), 3000)
    pad = S.eq(pad, lambda fr: S.lowpass(fr, 2400, 2) * S.peak(fr, 900, 500, 0.6))
    out = _unit(pad) * swell
    for i in range(16):
        at = rng.uniform(0.2, 1.25)
        _place(out, _bell(S.t_axis(0.4), rng.uniform(2200, 5200), GLASS, 0.08) * rng.uniform(0.2, 0.5), at)
    return _done(_hall(out, 0.6, 0.3, 607), 0.8)


# ----------------------------------------------------------------------------------------------
# 천검: clean metal and light
# ----------------------------------------------------------------------------------------------

def skyblade_summon():
    length = 0.8
    t = S.t_axis(length)
    rng = np.random.default_rng(611)
    swipe = _sweep_noise(rng, t, 1500, 6000, 0.3) * np.exp(-t / 0.05) * 0.5
    ring = np.zeros_like(t)
    _place(ring, _bell(S.t_axis(0.75), 1245.0, METAL, 0.28), 0.03)
    _place(ring, _bell(S.t_axis(0.75), 1245.0 * 1.006, METAL, 0.28) * 0.6, 0.03)
    return _done(_hall(swipe + ring, 0.4, 0.25, 612), 0.75)


def skyblade_launch():
    length = 0.5
    t = S.t_axis(length)
    rng = np.random.default_rng(613)
    k = t / length
    whoosh = _sweep_noise(rng, t, 700, 3500, 0.5) * np.sin(np.pi * k) ** 1.5
    glass = _tone(1600 + 1400 * k, [1.0, 0.3]) * np.sin(np.pi * k) * 0.35
    return _done(whoosh + glass, 0.75)


def skyblade_hit():
    length = 0.6
    t = S.t_axis(length)
    rng = np.random.default_rng(614)
    out = _band(rng, len(t), 2000, 9000) * np.exp(-t / 0.006) * 1.2
    out += _bell(t, 1870.0, METAL, 0.09) * 0.8
    out += _boom(t, 180, 70, 0.02, 0.07) * 1.2
    return _done(out, 0.85)


def skyblade_descend():
    length = 1.4
    t = S.t_axis(length)
    rng = np.random.default_rng(615)
    k = t / length
    rise = 1 + 0.12 * k ** 2
    voices = np.zeros_like(t)
    for f in (293.7, 370.0, 440.0, 587.3):
        for d in (-0.005, 0.0, 0.005):
            voices += _saw(f * rise * (1 + d) * (1 + 0.004 * np.sin(2 * np.pi * (5 + d * 400) * t)), 4000)
    choir = _formant(voices, ((700, 180, 3.0), (1150, 220, 2.0), (2600, 400, 1.0)))
    hum = _tone(73.4 * rise, [1.0, 0.5, 0.25])
    air = _band(rng, len(t), 3000, 8000) * 0.15
    x = (_unit(choir) + 0.5 * _unit(hum) + air) * (k ** 1.4) * _env(t, 0.05, 0.05, length)
    return _done(_hall(x, 0.6, 0.3, 616), 0.8)


def skyblade_slam():
    length = 1.5
    t = S.t_axis(length)
    rng = np.random.default_rng(617)
    out = _boom(t, 120, 32, 0.07, 0.4) * 1.8
    out += _band(rng, len(t), 1000, 8000) * np.exp(-t / 0.02) * 1.0
    out += _bell(t, 98.0, BELL, 0.55) * 1.0
    out += _bell(t, 784.0, METAL, 0.35) * 0.35
    out += _band(rng, len(t), 80, 600) * np.exp(-t / 0.3) * 0.4
    return _done(_hall(out, 0.8, 0.35, 618, 2500), 0.95)


# ----------------------------------------------------------------------------------------------
# 불사조: a bird of fire
# ----------------------------------------------------------------------------------------------

def phoenix_cry():
    length = 0.9
    t = S.t_axis(length)
    rng = np.random.default_rng(621)
    k = t / length
    f = 1500 + 1300 * np.sin(np.pi * np.clip(k * 1.6, 0, 1)) ** 0.7 - 700 * np.clip((k - 0.55) / 0.45, 0, 1)
    f *= 1 + 0.02 * np.sin(2 * np.pi * 31 * t)
    voice = _tone(f, [1.0, 0.6, 0.35, 0.2, 0.1])
    rasp = 0.6 + 0.4 * np.sign(np.sin(2 * np.pi * 95 * t))
    breath = _band(rng, len(t), 1800, 6000) * 0.25
    x = (_unit(voice) * rasp + breath) * _env(t, 0.03, 0.25, length)
    return _done(_hall(x, 0.5, 0.3, 622), 0.75)


def phoenix_wings():
    length = 0.6
    t = S.t_axis(length)
    rng = np.random.default_rng(623)
    k = t / length
    roar = _sweep_noise(rng, t, 300, 1400, 0.7) * np.sin(np.pi * k) ** 1.2
    crack = _crackle(rng, t, 60) * 0.3 * np.sin(np.pi * k)
    thump = _boom(t, 90, 50, 0.05, 0.12) * 0.6
    return _done(roar + crack + thump, 0.8)


def phoenix_rebirth():
    length = 1.5
    t = S.t_axis(length)
    rng = np.random.default_rng(624)
    k = t / length
    roar = _sweep_noise(rng, t, 150, 2500, 0.6) * np.clip(k / 0.6, 0, 1) ** 2 * np.clip((1 - k) / 0.15, 0, 1)
    rise = _saw(110 * 2 ** (2.5 * np.clip(k / 0.6, 0, 1)), 3000) * np.clip(k / 0.6, 0, 1) * (k < 0.62) * 0.4
    out = roar + 0.6 * _unit(rise) * 0.5
    flare = np.zeros_like(t)
    for f in (523.3, 659.3, 784.0, 1046.5):
        flare += _bell(S.t_axis(length), f, GLASS, 0.5)
    chord = np.zeros_like(t)
    _place(chord, flare[: int((length - 0.9) * SR)], 0.9)
    out = out + chord * 0.4
    out += _crackle(rng, t, 40) * 0.25 * k
    return _done(_hall(out, 0.6, 0.3, 625), 0.85)


def phoenix_blast():
    length = 1.0
    t = S.t_axis(length)
    rng = np.random.default_rng(626)
    out = _boom(t, 110, 45, 0.04, 0.2) * 1.4
    out += _sweep_noise(rng, t, 2200, 400, 0.8) * np.exp(-t / 0.15)
    out += _crackle(rng, t, 120) * np.exp(-t / 0.3) * 0.5
    out += _band(rng, len(t), 50, 300) * np.exp(-t / 0.35) * 0.4
    return _done(out, 0.9)


# ----------------------------------------------------------------------------------------------
# 용소환사: a throat of fire
# ----------------------------------------------------------------------------------------------

def _growl(t, f, rng, rough, formants):
    """A growling vowel: a sawtooth voice at f, roughened (fast amplitude jitter), through formants, with breath."""
    jitter = 1 + 0.5 * S.smooth_noise(rng, len(t), rough)
    voice = _saw(f * (1 + 0.02 * S.smooth_noise(rng, len(t), 12)), 5000) * np.clip(jitter, 0.1, None)
    breath = rng.standard_normal(len(t))
    return _formant(_unit(voice) + 0.6 * breath, formants)


def dragon_roar():
    length = 1.5
    t = S.t_axis(length)
    rng = np.random.default_rng(631)
    k = t / length
    f = 62 + 30 * np.sin(np.pi * np.clip(k * 1.3, 0, 1)) - 12 * np.clip((k - 0.6) / 0.4, 0, 1)
    g = _growl(t, f, rng, 35, ((450, 160, 3.0), (900, 250, 2.0), (2300, 500, 0.7)))
    g = S.eq(g, lambda fr: S.lowpass(fr, 3500, 2))
    sub = _tone(f * 0.5, [1.0, 0.3]) * 0.5
    x = (_unit(g) + sub) * _env(t, 0.12, 0.4, length) * (0.7 + 0.3 * np.sin(np.pi * k))
    return _done(_hall(x, 0.7, 0.3, 632, 2500), 0.9)


def dragon_snarl():
    length = 0.55
    t = S.t_axis(length)
    rng = np.random.default_rng(633)
    k = t / length
    f = 190 + 80 * np.sin(np.pi * k)
    g = _growl(t, f, rng, 45, ((750, 200, 3.0), (1300, 300, 2.0), (2900, 500, 0.8)))
    return _done(g * _env(t, 0.03, 0.15, length), 0.8)


def dragon_breath():
    length = 1.2
    t = S.t_axis(length)
    rng = np.random.default_rng(634)
    flutter = 0.65 + 0.35 * S.smooth_noise(rng, len(t), 18) * 0.5
    roar = _band(rng, len(t), 120, 2200) * flutter
    roar = _formant(roar, ((350, 200, 1.5), (900, 400, 1.0)))
    hiss = _band(rng, len(t), 2500, 7000) * 0.25
    x = (_unit(roar) + hiss + _crackle(rng, t, 50) * 0.2) * _env(t, 0.08, 0.3, length)
    return _done(x, 0.85)


def dragon_flap():
    length = 0.6
    t = S.t_axis(length)
    rng = np.random.default_rng(635)
    k = t / length
    air = _band(rng, len(t), 40, 500) * np.sin(np.pi * np.clip(k / 0.6, 0, 1)) ** 2
    thump = _boom(t - 0.08, 70, 40, 0.05, 0.15) * (t > 0.08) * 1.2
    flutter = _band(rng, len(t), 300, 1500) * np.exp(-((t - 0.12) / 0.06) ** 2) * 0.3
    return _done(air + thump + flutter, 0.85)


# ----------------------------------------------------------------------------------------------
# 환영술사: the same sound, several times, not quite the same
# ----------------------------------------------------------------------------------------------

def _echoes(x, delays, gains):
    out = x.copy()
    for d, g in zip(delays, gains):
        _place(out, x, d, g)
    return out


def illusion_shimmer():
    length = 0.8
    t = S.t_axis(length)
    k = t / length
    out = np.zeros_like(t)
    for d in (-0.012, -0.004, 0.005, 0.013):
        out += _tone(1760 * (1 + d) * (1 - 0.35 * k), [1.0, 0.25, 0.1])
    x = out * _env(t, 0.04, 0.3, length)
    return _done(_echoes(x, (0.12, 0.24), (0.4, 0.18)), 0.7)


def illusion_split():
    length = 1.0
    t = S.t_axis(length)
    rng = np.random.default_rng(641)
    swell = _sweep_noise(rng, t, 600, 4000, 0.4) * np.clip(t / 0.35, 0, 1) ** 3 * (t < 0.36)
    pop = np.zeros_like(t)
    _place(pop, _bell(S.t_axis(0.5), 880.0, GLASS, 0.08) + _bell(S.t_axis(0.5), 880.0 * 1.03, GLASS, 0.08), 0.36)
    _place(pop, _boom(S.t_axis(0.2), 400, 150, 0.01, 0.04), 0.36, 0.6)
    x = swell * 0.6 + pop
    return _done(_echoes(x, (0.15, 0.3), (0.45, 0.2)), 0.8)


def illusion_mirage():
    length = 1.5
    t = S.t_axis(length)
    wob = 1 + 0.035 * np.sin(2 * np.pi * 2.2 * t) * np.clip(t / 0.3, 0, 1)
    out = np.zeros_like(t)
    for ratio, w, d in BELL:
        f = 330.0 * ratio * wob
        out += w * np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t / (0.6 * d))
    out += 0.35 * _tone(659.3 * (2 - wob), [1.0, 0.2]) * np.exp(-t / 0.5)
    return _done(_echoes(out, (0.2, 0.4, 0.6), (0.45, 0.25, 0.12)), 0.8)


def illusion_vanish():
    length = 0.5
    t = S.t_axis(length)
    rng = np.random.default_rng(643)
    pop = _boom(t, 600, 220, 0.01, 0.03)
    breath = _sweep_noise(rng, t, 3000, 900, 0.5) * np.exp(-t / 0.12) * 0.4
    return _done(_echoes(pop + breath, (0.09,), (0.35,)), 0.7)


def clips():
    return {
        ("meteor", "charge"): (meteor_charge(), 0),
        ("meteor", "fall"): (meteor_fall(), 0),
        ("meteor", "impact"): (meteor_impact(), 0),
        ("meteor", "shower"): (meteor_shower(), 0),
        ("skyblade", "summon"): (skyblade_summon(), 0),
        ("skyblade", "launch"): (skyblade_launch(), 0),
        ("skyblade", "hit"): (skyblade_hit(), 0),
        ("skyblade", "descend"): (skyblade_descend(), 0),
        ("skyblade", "slam"): (skyblade_slam(), 0),
        ("phoenix", "cry"): (phoenix_cry(), 0),
        ("phoenix", "wings"): (phoenix_wings(), 0),
        ("phoenix", "rebirth"): (phoenix_rebirth(), 0),
        ("phoenix", "blast"): (phoenix_blast(), 0),
        ("dragon", "roar"): (dragon_roar(), 0),
        ("dragon", "snarl"): (dragon_snarl(), 0),
        ("dragon", "breath"): (dragon_breath(), 0),
        ("dragon", "flap"): (dragon_flap(), 0),
        ("illusion", "shimmer"): (illusion_shimmer(), 0),
        ("illusion", "split"): (illusion_split(), 0),
        ("illusion", "mirage"): (illusion_mirage(), 0),
        ("illusion", "vanish"): (illusion_vanish(), 0),
    }
