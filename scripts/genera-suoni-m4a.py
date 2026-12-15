#!/usr/bin/env python3
"""Genera gli effetti sonori m4a del gioco: sintetici, senza licenza altrui.

Scrive in frontend/src/assets/audio/:
- mischia.m4a    ritaglio di carte che si mescolano (serie di swoosh)
- taglio.m4a     il mazzo si divide e si poggia (swoosh + tocco)
- distribuzione.m4a  carte che cadono sul tavolo una dopo l'altra
- swoosh.m4a     una carta che si butta
- fiches.m4a     fiches buttate sul tavolo (clink)
- piatto.m4a     fiches che si spostano nel piatto
Encoder: ffmpeg (env FFMPEG, default: ffmpegStatic npm in /tmp/ffinst).
"""
import math, os, random, struct, subprocess, wave

SR = 22050
OUT_DIR = os.path.join(os.path.dirname(__file__), "..", "frontend", "src", "assets", "audio")
FFMPEG = os.environ.get("FFMPEG", "/tmp/ffinst/node_modules/ffmpeg-static/ffmpeg")
rng = random.Random(20261214)

def nuovo(secondi):
    return [0.0] * int(SR * secondi)

def rumore(buf, t0, durata, freq, ampiezza, q=1.2):
    i0, i1 = int(t0 * SR), min(len(buf), int((t0 + durata) * SR))
    fase = rng.uniform(0, 6.28)
    for i in range(max(0, i0), i1):
        t = i / SR - t0
        inv = abs(math.sin(math.pi * t / durata)) ** 1.5
        val = math.sin(t * freq * 6.283 + fase) * rng.uniform(-1, 1)
        buf[i] += val * inv * ampiezza

def tono(buf, t0, durata, freq, ampiezza, attacca=0.004):
    i0, i1 = int(t0 * SR), min(len(buf), int((t0 + durata) * SR))
    for i in range(max(0, i0), i1):
        t = i / SR - t0
        inv = min(t / attacca, 1.0) * math.exp(-t * 22)
        buf[i] += (math.sin(2 * math.pi * freq * t) + 0.4 * math.sin(2 * math.pi * freq * 2.76 * t)) * inv * ampiezza

def tocco(buf, t0, ampiezza=0.5):
    tono(buf, t0, 0.12, 180, ampiezza * 0.5)
    rumore(buf, t0, 0.06, 800, ampiezza * 0.4)

def salva_aac(buf, nome, bitrate="96k"):
    wav = f"/tmp/{nome}.wav"
    m4a = f"/tmp/{nome}.m4a"
    with wave.open(wav, "wb") as f:
        f.setnchannels(1); f.setsampwidth(2); f.setframerate(SR)
        f.writeframes(b"".join(struct.pack("<h", max(-32767, min(32767, int(c * 32767)))) for c in buf))
    subprocess.run([FFMPEG, "-y", "-v", "error", "-i", wav, "-c:a", "aac", "-b:a", bitrate, "-ar", str(SR), "-ac", "1", m4a], check=True)
    dst = os.path.join(OUT_DIR, nome + ".m4a")
    with open(m4a, "rb") as s, open(dst, "wb") as d:
        d.write(s.read())
    print(dst, os.path.getsize(dst))

# mischia: 2,8 s di ritaglio ravvicinato
b = nuovo(2.8)
t = 0.05
while t < 2.5:
    rumore(b, t, rng.uniform(0.12, 0.22), rng.uniform(1800, 3200), 0.55)
    t += rng.uniform(0.09, 0.16)
tocco(b, 2.55, 0.4)
salva_aac(b, "mischia")

# taglio: swoosh alto poi tocco secco
b = nuovo(0.9)
rumore(b, 0.03, 0.35, 2600, 0.6)
tocco(b, 0.45, 0.55)
rumore(b, 0.5, 0.1, 1500, 0.3)
salva_aac(b, "taglio")

# distribuzione: 9 carte poggiate una dopo l'altra
b = nuovo(2.2)
for i in range(9):
    t0 = 0.08 + i * 0.2
    rumore(b, t0, 0.12, rng.uniform(2000, 3000), 0.4)
    tocco(b, t0 + 0.08, 0.3)
salva_aac(b, "distribuzione")

# swoosh: una carta buttata
b = nuovo(0.55)
rumore(b, 0.02, 0.22, 2400, 0.65)
tocco(b, 0.26, 0.45)
salva_aac(b, "swoosh")

# fiches: 3 clink ravvicinati
b = nuovo(0.9)
for i, f in enumerate([1760, 2210, 2630]):
    tono(b, 0.05 + i * 0.09, 0.25, f, 0.5)
salva_aac(b, "fiches")

# piatto: fiches che scorrono e si assestano
b = nuovo(1.1)
for i in range(6):
    tono(b, 0.05 + i * 0.1, 0.2, 1500 + i * 180, 0.4)
rumore(b, 0.1, 0.5, 4000, 0.25)
salva_aac(b, "piatto")
