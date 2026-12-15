#!/usr/bin/env python3
"""Genera un loop jazz lounge di 120 secondi, sintetico e senza licenza altrui.

Scrive frontend/src/assets/audio/jazz-lounge.m4a (AAC, mono, 32 kbps).
Pianoforte sintetico semplice: accordi maj7 in progressione lenta, basso
morbido, spazzole leggere. Volume pensato per stare molto sotto alle voci
della chat: il player frontend lo tiene a 0.12.
Pattern di 30 secondi ripetuto 4 volte con piccole variazioni: il loop
si chiude senza salti perche' inizia e finisce sullo stesso accordo.
"""
import math
import os
import random
import struct
import subprocess
import wave

OUT_WAV = "/tmp/jazz-lounge.wav"
OUT_M4A = os.path.join(os.path.dirname(__file__), "..", "frontend", "src", "assets", "audio", "jazz-lounge.m4a")
SR = 22050
DURATA = 120.0
N_CAMPIONI = int(SR * DURATA)
rng = random.Random(20261214)

ACCORDI = [
    # (basso, [note ci], durata in battiti) - progressione lounge in Fa maggiore
    (43.65, [174.61, 220.00, 261.63, 329.63]),   # Fmaj7
    (55.00, [164.81, 220.00, 261.63, 349.23]),   # C7
    (49.00, [146.83, 196.00, 246.94, 293.66]),   # Gmin7
    (53.07, [174.61, 233.08, 293.66, 349.23]),   # C7alt
    (43.65, [174.61, 220.00, 261.63, 329.63]),   # Fmaj7
    (57.41, [185.0, 246.94, 311.13, 392.00]),    # Bbmaj7
    (45.00, [146.83, 220.00, 293.66, 349.23]),   # Amin7
    (49.00, [146.83, 196.00, 246.94, 293.66]),   # Gmin7
]
BPM = 72.0
BATTITO = 60.0 / BPM  # ~0.833 s: 8 accordi * 4 battiti = 26.7 s per giro

campioni = [0.0] * N_CAMPIONI


def aggiungi(tempo_inizio, frequenza, durata, ampiezza, attacca=0.01, tipo="piano"):
    i0 = int(tempo_inizio * SR)
    i1 = min(N_CAMPIONI, int((tempo_inizio + durata) * SR))
    for i in range(max(0, i0), i1):
        t = (i / SR) - tempo_inizio
        inviluppo = min(t / attacca, 1.0) * math.exp(-t * (2.2 if tipo == "piano" else 1.2))
        onda = 0.0
        if tipo == "piano":
            onda = math.sin(2 * math.pi * frequenza * t) + 0.35 * math.sin(4 * math.pi * frequenza * t)
            onda += 0.12 * math.sin(6 * math.pi * frequenza * t)
            onda *= inviluppo * ampiezza
        elif tipo == "basso":
            onda = math.sin(2 * math.pi * frequenza * t) * inviluppo * ampiezza
        for k in range(1, 4):
            pass
        campioni[i] += onda


def spazzola(tempo_inizio, durata=0.18, ampiezza=0.018):
    i0 = int(tempo_inizio * SR)
    i1 = min(N_CAMPIONI, int((tempo_inizio + durata) * SR))
    ultimo = 0.0
    for i in range(max(0, i0), i1):
        t = (i / SR) - tempo_inizio
        bianco = rng.uniform(-1, 1)
        passa = 0.7 * ultimo + 0.3 * bianco
        ultimo = passa
        inviluppo = math.sin(math.pi * t / durata)
        campioni[i] += passa * inviluppo * ampiezza


def progressione(inizio, ripeti):
    for giro in range(ripeti):
        base = inizio + giro * len(ACCORDI) * 4 * BATTITO
        for j, (basso, note) in enumerate(ACCORDI):
            t0 = base + j * 4 * BATTITO
            # basso morbido all'inizio dell'accordo
            aggiungi(t0, basso, 3.2 * BATTITO, 0.30, attacca=0.08, tipo="basso")
            aggiungi(t0 + 2 * BATTITO, basso * 1.5, 1.4 * BATTITO, 0.16, attacca=0.06, tipo="basso")
            # tappeto di pianoforte: note dolci, non tutte insieme
            for n, freq in enumerate(note):
                ritardo = (n % 2) * BATTITO * 0.5 + (0.12 if giro % 2 else 0.0)
                aggiungi(t0 + ritardo, freq, 3.6 * BATTITO, 0.16, attacca=0.02, tipo="piano")
                if giro % 2 == 1 and n == 3:
                    aggiungi(t0 + 2.5 * BATTITO, freq * 2, 1.2 * BATTITO, 0.05, attacca=0.02, tipo="piano")
            # spazzole leggere sui tempi
            for b in range(4):
                spazzola(t0 + b * BATTITO, ampiezza=0.010 if b % 2 else 0.006)


# 4 giri da ~26.7 s = ~107 s, poi chiudo con un giro morbido fino a 120 s.
progressione(0.0, 4)
extra_inizio = 4 * len(ACCORDI) * 4 * BATTITO
durata_extra = DURATA - extra_inizio
if durata_extra > 1:
    passo = 4 * BATTITO
    j = 0
    t = extra_inizio
    while t < DURATA - passo:
        basso, note = ACCORDI[j % len(ACCORDI)]
        aggiungi(t, basso, 3.0 * BATTITO, 0.24, attacca=0.08, tipo="basso")
        for n, freq in enumerate(note):
            aggiungi(t + (n % 2) * BATTITO * 0.5, freq, 3.2 * BATTITO, 0.13, attacca=0.02, tipo="piano")
        j += 1
        t += passo

# Normalizza morbido + fade circolare di 2 s per un loop senza salti.
picco = max(abs(x) for x in campioni) or 1.0
scala = 0.55 / picco
fade = int(2.0 * SR)
for i in range(N_CAMPIONI):
    campioni[i] *= scala
for i in range(fade):
    f = i / fade
    campioni[i] = campioni[i] * (0.15 + 0.85 * f) + 0.0
    campioni[N_CAMPIONI - 1 - i] = campioni[N_CAMPIONI - 1 - i] * (0.15 + 0.85 * f)

with wave.open(OUT_WAV, "wb") as wav:
    wav.setnchannels(1)
    wav.setsampwidth(2)
    wav.setframerate(SR)
    dati = bytearray()
    for x in campioni:
        v = int(max(-1.0, min(1.0, x)) * 32767)
        dati += struct.pack("<h", v)
    wav.writeframes(bytes(dati))

os.makedirs(os.path.dirname(OUT_M4A), exist_ok=True)
FFMPEG = os.environ.get("FFMPEG", "ffmpeg")
subprocess.run(
    [FFMPEG, "-y", "-i", OUT_WAV, "-c:a", "aac", "-b:a", "32k", "-ac", "1", "-ar", "22050", OUT_M4A],
    check=True,
    capture_output=True,
)
print(f"scritto {OUT_M4A} ({os.path.getsize(OUT_M4A)} byte)")
