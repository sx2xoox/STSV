"""
NPC voices (economy factory 수출 바이어, FactoryBuyer): a person talking a few words in no real language, the way a game
character "speaks" under a speech bubble. Synthesized like sounds.py (numpy, original, nothing sampled) and written by it
(sounds.py NPC: content/stsv/assets/stsv/sounds/npc/, events stsv:npc.<voice>.<kind>):

  low_talk_1 .. 4    a man's voice: three to five quick syllables of murmured speech, falling at the end of a phrase
                     or rising like a question (talk_3), a little breath between words
  high_talk_1 .. 4   the same, a woman's voice (higher pitch, brighter vowels)
  low_hmm / high_hmm a thinking "hmm~" with the mouth closed, gliding down then up (looking something over)
  low_laugh / high_laugh  a short warm "ha-ha" (pleased: the thank-you)

A voice is a glottal buzz (harmonics with a little jitter) through the mouth's resonances (formants) of each vowel, with
consonants as short noise bursts or a nasal hum before it; syllables cross-fade, the whole softened as if heard from a
few metres off. The server picks one of the talks at random and nudges the pitch per person.
"""

import numpy as np

import sounds as S

SR = S.SR

VOICES = {
    # f0 (Hz), formant scale, breathiness
    "low": dict(f0=118.0, fs=1.0, breath=0.10, seed=301),
    "high": dict(f0=212.0, fs=1.17, breath=0.16, seed=302),
}

# F1, F2, F3 (Hz, a man's) of the vowels
VOWELS = {
    "a": (730, 1090, 2440), "e": (530, 1840, 2480), "i": (300, 2250, 3000), "o": (570, 840, 2410), "u": (320, 870, 2240),
    "ə": (500, 1500, 2500),
}

# the talks: words of syllables (consonant + vowel), and how the pitch goes (fall | rise | flat)
TALKS = [
    ([["ma", "ne"], ["to", "ri", "ka"]], "fall"),
    ([["o", "ke"], ["si", "na"], ["lu"]], "fall"),
    ([["ha", "mi"], ["no", "sa", "te"]], "rise"),
    ([["we", "la"], ["bo", "ni", "ta", "so"]], "fall"),
]

NAMES = ([(v, f"talk_{i + 1}") for v in VOICES for i in range(len(TALKS))]
         + [(v, "hmm") for v in VOICES] + [(v, "laugh") for v in VOICES])


def _unit(x):
    return x / (np.sqrt(np.mean(x ** 2)) + 1e-12)


def _env(n, attack, release):
    t = np.arange(n) / SR
    length = n / SR
    return np.clip(t / max(attack, 1e-6), 0, 1) * np.clip((length - t) / max(release, 1e-6), 0, 1)


def _buzz(f0, rng, breath):
    """The vocal folds along f0 (an array, Hz): a rich harmonic buzz with a little jitter and shimmer, plus breath."""
    jitter = 1 + 0.012 * S.smooth_noise(rng, len(f0), 30)
    phase = 2 * np.pi * np.cumsum(f0 * jitter) / SR
    src = S.harmonics(phase, float(np.max(f0)) * 1.05, 1.15)
    shimmer = 1 + 0.06 * S.smooth_noise(rng, len(f0), 25)
    air = S.eq(rng.standard_normal(len(f0)), lambda f: S.highpass(f, 1200, 1) * S.lowpass(f, 5000, 2))
    return _unit(src) * shimmer + breath * _unit(air)


def _mouth(x, vowel, fs):
    """x through the vowel's formants (scaled by fs), with the natural tilt of a voice."""
    f1, f2, f3 = (v * fs for v in VOWELS[vowel])
    return S.eq(x, lambda f: (S.peak(f, f1, 90 * fs, 7.0) + S.peak(f, f2, 130 * fs, 4.0) + S.peak(f, f3, 220 * fs, 1.8) - 2.2)
                .clip(0.05, None) * S.lowpass(f, 3800 * fs, 2) * S.highpass(f, 90, 2))


def _consonant(c, n, rng, fs):
    """A consonant before a vowel: a hiss (s), a breath (h), a tap (t, k, b), a nasal hum (m, n), a glide (l, r, w)."""
    noise = rng.standard_normal(n)
    if c == "s":
        return 0.45 * _unit(S.eq(noise, lambda f: S.highpass(f, 4200, 3) * S.lowpass(f, 8000, 2))) * _env(n, 0.01, 0.02)
    if c == "h":
        return 0.35 * _unit(S.eq(noise, lambda f: S.peak(f, 1400 * fs, 900, 2) * S.highpass(f, 500, 2))) * _env(n, 0.01, 0.03)
    if c in "tkb":
        burst = int(0.012 * SR)
        x = np.zeros(n)
        centre = {"t": 3800, "k": 2200, "b": 900}[c]
        x[:burst] = _unit(S.eq(noise[:burst], lambda f: S.peak(f, centre, 900, 3) * S.highpass(f, 400, 2)))[:burst] * np.linspace(1, 0, burst)
        return 0.6 * x
    return None   # m n l r w: voiced, done in the vowel (a darker start)


def _syllable(syl, f0, rng, spec):
    """One syllable on its stretch of pitch f0: the consonant then the vowel."""
    c, vowel = (syl[0], syl[1:]) if syl[0] not in VOWELS else ("", syl)
    vowel = vowel[0]
    n = len(f0)
    lead = int((0.05 if c in ("s", "h") else 0.03 if c in "tkb" else 0) * SR)
    voiced = _mouth(_buzz(f0, rng, spec["breath"]), vowel, spec["fs"])
    if c in ("m", "n", "l", "r", "w"):
        # a darker, quieter start sliding into the vowel
        start = int(0.045 * SR)
        hum = _mouth(_buzz(f0[:start], rng, 0.02), "u", spec["fs"] * (0.8 if c in "mn" else 1.0))
        ramp = np.linspace(0, 1, start)
        voiced[:start] = voiced[:start] * ramp + 0.6 * _unit(hum) * np.sqrt(np.mean(voiced ** 2)) * (1 - ramp)
    v_env = _env(n - lead, 0.02, 0.05)
    out = np.zeros(n)
    out[lead:] = _unit(voiced[lead:]) * v_env
    if c and _consonant(c, max(lead, int(0.03 * SR)), rng, spec["fs"]) is not None:
        cons = _consonant(c, max(lead, int(0.03 * SR)), rng, spec["fs"])
        out[:len(cons)] += cons
    return out


def talk(voice, i):
    spec = VOICES[voice]
    rng = np.random.default_rng(spec["seed"] * 10 + i)
    words, tune = TALKS[i]
    syllables = [(s, w_i, s_i) for w_i, w in enumerate(words) for s_i, s in enumerate(w)]
    durs = [rng.uniform(0.11, 0.17) * (1.35 if (k == len(syllables) - 1) else 1.0) for k in range(len(syllables))]
    gaps = [0.07 if (k + 1 < len(syllables) and syllables[k + 1][2] == 0) else 0.0 for k in range(len(syllables))]
    total = sum(durs) + sum(gaps) + 0.15
    n_all = int(total * SR)
    out = np.zeros(n_all)
    at = 0.02
    for k, (syl, w_i, s_i) in enumerate(syllables):
        n = int(durs[k] * SR)
        frac = (at + np.arange(n) / SR) / total
        # intonation: a gentle declination, a lift on each word's first syllable, the phrase's end falling or rising
        f = spec["f0"] * (1.08 - 0.12 * frac) * (1.07 if s_i == 0 else 1.0)
        if k == len(syllables) - 1:
            k_in = np.arange(n) / n
            f = f * ((1 - 0.16 * k_in) if tune == "fall" else (1 + 0.28 * k_in ** 1.5) if tune == "rise" else 1)
        f = f * (1 + 0.015 * np.sin(2 * np.pi * rng.uniform(4, 6) * np.arange(n) / SR))
        seg = _syllable(syl, f, rng, spec)
        i0 = int(at * SR)
        out[i0:i0 + n] += seg[:max(0, min(n, n_all - i0))]
        at += durs[k] * 0.86 + gaps[k]   # syllables run into each other a little
    return _finish(out)


def hmm(voice):
    spec = VOICES[voice]
    rng = np.random.default_rng(spec["seed"] + 7)
    length = 0.75
    n = int(length * SR)
    k = np.arange(n) / n
    f = spec["f0"] * (1.05 - 0.14 * np.sin(np.pi * np.clip(k * 1.4, 0, 1)) + 0.10 * np.clip((k - 0.6) / 0.4, 0, 1))
    x = _mouth(_buzz(f, rng, 0.04), "u", spec["fs"] * 0.75)
    x = S.eq(x, lambda fr: S.lowpass(fr, 1100, 2))   # the mouth closed: a hum through the nose
    return _finish(_unit(x) * _env(n, 0.06, 0.18) * 0.8)


def laugh(voice):
    spec = VOICES[voice]
    rng = np.random.default_rng(spec["seed"] + 9)
    length = 0.7
    n_all = int(length * SR)
    out = np.zeros(n_all)
    for j, at in enumerate((0.02, 0.2, 0.37)):
        n = int(0.15 * SR)
        f = spec["f0"] * (1.25 - 0.09 * j) * (1 - 0.1 * np.arange(n) / n)
        seg = _syllable("ha", f, rng, dict(spec, breath=spec["breath"] + 0.15))
        i0 = int(at * SR)
        out[i0:i0 + n] += seg * (1 - 0.18 * j)
    return _finish(out)


def _finish(x):
    # heard from a few metres off: the top softened, a touch of room
    x = S.eq(x, lambda f: S.lowpass(f, 4200, 2) * S.highpass(f, 110, 2))
    room = np.zeros_like(x)
    d = int(0.023 * SR)
    room[d:] = 0.18 * x[:-d]
    return S.normalize(x + room, 0.85)


def clips():
    out = {}
    for v in VOICES:
        for i in range(len(TALKS)):
            out[(v, f"talk_{i + 1}")] = (talk(v, i), 3)
        out[(v, "hmm")] = (hmm(v), 3)
        out[(v, "laugh")] = (laugh(v), 3)
    return out
