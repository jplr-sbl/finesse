"""Generate copyright-free audio fixtures for the Android folder picker and scanner."""
import argparse
import io
from pathlib import Path
import shutil
import wave

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("destination", type=Path)
args = parser.parse_args()
root = args.destination / "Player fixtures"
root.mkdir(parents=True, exist_ok=True)
buffer = io.BytesIO()
with wave.open(buffer, "wb") as stream:
    stream.setnchannels(1)
    stream.setsampwidth(2)
    stream.setframerate(8000)
    stream.writeframes(bytes(1600))
wav = buffer.getvalue()
for disc in range(1, 25):
    folder = root / f"Disc {disc:02d}"
    folder.mkdir(exist_ok=True)
    for track in range(1, 51):
        (folder / f"{track:02d} - Untagged.wav").write_bytes(wav)
fixture = Path(__file__).resolve().parents[1] / "app/src/androidTest/assets/station.mp3"
shutil.copyfile(fixture, root / "07 station.mp3")
(root / "07 station.lrc").write_text("[00:00.00]Intro\n[00:05.00]Second line\n", encoding="utf-8")
print(f"Created 1,201 playable fixtures under {root}")
