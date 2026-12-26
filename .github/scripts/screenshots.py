"""Puts the emulator's pictures (a folder of PNGs) where the README and the website look for them."""
import sys
from pathlib import Path

from PIL import Image

TV = {
    "01-welcome": "welcome", "02-tv-guide": "guide", "03-groups": "groups", "04-menu": "menu",
    "05-fullscreen-info": "info", "06-player-options": "options", "07-channel-list": "channels",
    "08-settings-general": "settings-general", "09-settings-playlists": "settings-playlists",
    "10-settings-appearance": "settings-appearance", "11-settings-playback": "settings-playback",
    "12-about": "about",
}
OTHER = ["13-movies-series", "15-film-page", "16-series-page", "17-library-groups", "18-sports", "19-app-icon", "20-settings-sports",
         "21-player-more", "22-game-page", "23-standings"]
# Those of OTHER that the website shows too.
SITE = {"13-movies-series": "movies", "15-film-page": "film", "18-sports": "sports", "21-player-more": "more", "22-game-page": "game", "23-standings": "standings"}
HANDHELD = {
    "phone-home": (449, 1000), "phone-guide": (449, 1000), "phone-programme": (449, 1000),
    "phone-library": (449, 1000), "phone-sports": (449, 1000), "phone-settings": (449, 1000),
    "phone-options": (1202, 540), "tablet-home": (625, 1000),
}

shots = {p.stem: p for p in Path(sys.argv[1]).rglob("*.png")}
missing = [n for n in [*TV, *OTHER, *HANDHELD] if n not in shots]


def webp(name, target, size):
    Image.open(shots[name]).convert("RGB").resize(size, Image.LANCZOS).save(f"docs/img/{target}.webp", quality=85)


for name in [*TV, *OTHER]:
    if name in shots:
        Image.open(shots[name]).convert("RGB").save(f"docs/screenshots/{name}.png", optimize=True)
for name, target in {**TV, **SITE}.items():
    if name in shots:
        webp(name, target, (1280, 720))
for name, size in HANDHELD.items():
    if name in shots:
        webp(name, name, size)

print("Missing:", ", ".join(missing) or "none")
