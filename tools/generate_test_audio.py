"""Genera los audios sintéticos de las pruebas. No contienen música ni grabaciones de terceros.

Uso: python tools/generate_test_audio.py testing/assets/audio [segundos]
Requiere: av, numpy, mutagen, soundfile
"""
import os
import shutil
import sys

import av
import numpy as np
import soundfile
from mutagen.flac import FLAC, Picture
from mutagen.id3 import APIC, ID3, TALB, TCON, TDRC, TIT2, TPE1, TPE2, TRCK, USLT
from mutagen.mp4 import MP4, MP4Cover
from mutagen.oggopus import OggOpus
from mutagen.oggvorbis import OggVorbis

OUT = sys.argv[1]
SECONDS = float(sys.argv[2]) if len(sys.argv) > 2 else 3.0
LRC = "[00:00.20]Primera línea de prueba\n[00:01.00]Segunda línea de prueba\n[00:02.00]Tercera línea de prueba"
os.makedirs(OUT, exist_ok=True)


def path(name):
    return os.path.join(OUT, name)


def tone(rate, hz, seconds, channels=2, level=0.25):
    """Seno puro de amplitud conocida: las pruebas miden su frecuencia y su nivel."""
    t = np.arange(int(rate * seconds)) / rate
    return np.stack([level * np.sin(2 * np.pi * hz * t)] * channels)


def encode(name, codec, rate, fmt, hz, bitrate=None, seconds=SECONDS, channels=2):
    c = av.open(path(name), "w")
    s = c.add_stream(codec, rate=rate)
    layout = "stereo" if channels == 2 else "mono"
    s.layout, s.format = layout, fmt
    if bitrate:
        s.bit_rate = bitrate
    frame = av.AudioFrame.from_ndarray(tone(rate, hz, seconds, channels).astype(np.float32), format="fltp", layout=layout)
    frame.sample_rate = rate
    fifo = av.AudioFifo()
    for f in av.AudioResampler(format=fmt, layout=layout, rate=rate).resample(frame):
        f.pts = None
        fifo.write(f)
    size, pts = s.codec_context.frame_size or 4096, 0
    while (f := fifo.read(size) or fifo.read(size, partial=True)) is not None:
        f.pts, f.sample_rate = pts, rate
        pts += f.samples
        for p in s.encode(f):
            c.mux(p)
    for p in s.encode(None):
        c.mux(p)
    c.close()
    return path(name)


def cover(rgb):
    n = 300
    y, x = np.mgrid[:n, :n]
    r = np.hypot(x - n / 2, y - n / 2)
    a = np.zeros((n, n, 3), np.uint8)
    a[:] = np.array(rgb) * 0.25
    disc = r < n * 0.42
    a[disc] = (np.array(rgb) * (0.55 + 0.45 * np.sin(r[disc] / 3))[:, None]).clip(0, 255)
    tmp = path("_cover.png")
    c = av.open(tmp, "w", format="image2")
    s = c.add_stream("png", rate=1)
    s.width = s.height = n
    s.pix_fmt = "rgb24"
    for p in s.encode(av.VideoFrame.from_ndarray(a, format="rgb24")):
        c.mux(p)
    for p in s.encode(None):
        c.mux(p)
    c.close()
    with open(tmp, "rb") as f:
        data = f.read()
    os.remove(tmp)
    return data


def id3(p, title, number, lyrics=None):
    t = ID3()
    for f in (TIT2(3, title), TPE1(3, "Laboratorio Uno"), TALB(3, "Señales de prueba"), TPE2(3, "Laboratorio Uno"),
              TCON(3, "Test"), TDRC(3, "2024"), TRCK(3, f"{number}/8"), APIC(3, "image/png", 3, "c", BRASS)):
        t.add(f)
    if lyrics:
        t.add(USLT(3, "spa", "", lyrics))
    t.save(p)


def vorbis_comment(tags, title, number, artist, album, lyrics=None):
    tags.update({"title": title, "artist": artist, "album": album, "albumartist": artist, "genre": "Test",
                 "date": "2024", "tracknumber": str(number)})
    if lyrics:
        tags["lyrics"] = lyrics


def flac(name, rate, fmt, hz, title, number, lyrics=None):
    t = FLAC(encode(name, "flac", rate, fmt, hz))
    vorbis_comment(t, title, number, "Laboratorio Uno", "Señales de prueba", lyrics)
    pic = Picture()
    pic.data, pic.type, pic.mime = BRASS, 3, "image/png"
    t.add_picture(pic)
    t.save()


def m4a(p, title, number):
    t = MP4(p)
    t.update({"\xa9nam": title, "\xa9ART": "Laboratorio Dos", "\xa9alb": "Contenedores", "aART": "Laboratorio Dos",
              "\xa9gen": "Test", "\xa9day": "2023", "trkn": [(number, 4)], "covr": [MP4Cover(BLUE, MP4Cover.FORMAT_PNG)]})
    t.save()


BRASS, BLUE = cover((200, 169, 106)), cover((90, 130, 170))

id3(encode("mp3.mp3", "libmp3lame", 44100, "s16p", 440, 320_000), "Tono MP3", 1, LRC)
flac("flac_16_44.flac", 44100, "s16", 330, "Tono FLAC 16/44", 2, LRC)
flac("flac_24_96.flac", 96000, "s32", 495, "Tono FLAC 24/96", 3)
flac("flac_24_192.flac", 192000, "s32", 660, "Tono FLAC 24/192", 4)
m4a(encode("aac.m4a", "aac", 48000, "fltp", 523, 192_000), "Tono AAC", 1)
m4a(encode("alac.m4a", "alac", 44100, "s16p", 587), "Tono ALAC", 2)
encode("adts.aac", "aac", 44100, "fltp", 600, 160_000)
samples = tone(44100, 659, SECONDS).T
with soundfile.SoundFile(path("vorbis.ogg"), "w", 44100, 2, format="OGG", subtype="VORBIS") as f:
    for i in range(0, len(samples), 4096):  # libsndfile falla con bloques grandes
        f.write(samples[i:i + 4096])
for name, cls, title, n in (("vorbis.ogg", OggVorbis, "Tono Vorbis", 3), ("opus.opus", OggOpus, "Tono Opus", 4)):
    if cls is OggOpus:
        encode(name, "libopus", 48000, "s16", 698, 128_000)
    t = cls(path(name))
    vorbis_comment(t, title, n, "Laboratorio Dos", "Contenedores")
    t.save()
encode("wav_16_44.wav", "pcm_s16le", 44100, "s16", 784)
encode("wav_24_48.wav", "pcm_s24le", 48000, "s32", 880)
id3(encode("largo.mp3", "libmp3lame", 44100, "s16p", 220, 32_000, seconds=90, channels=1), "Tono largo", 5, LRC)
shutil.copy(path("flac_16_44.flac"), path("duplicado.flac"))
rng = np.random.default_rng(1)
with open(path("corrupto.mp3"), "wb") as f:
    f.write(b"\xff\xfb\x90\x00" + rng.bytes(3000))
with open(path("corrupto.flac"), "wb") as f:
    f.write(b"fLaC" + rng.bytes(5000))
for name in sorted(os.listdir(OUT)):
    print(f"{os.path.getsize(path(name)):>9} {name}")
