"""Paints the dialogue panel and writes its fonts. Run from the plugin folder: python tools/dialogue_art.py

DialogueLayout sets the panel as one line of the action bar. Its baseline is 65 GUI pixels above the bottom of the
screen, so every row has fonts that draw 12 pixels higher than those of the row below. The numbers have to match
DialogueLayout. Uses the brushes of the Rhea menus and is seeded.
"""
import json
import shutil
import sys
from pathlib import Path

import numpy as np
from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "Rhea/theme"))
from brush import noise, stroke  # noqa: E402

ASSETS = Path("src/main/sidebar-pack/assets/questsxl")
FONTS, ART = ASSETS / "font/dialogue", ASSETS / "textures/font/dialogue"
WEB = Path("../hermes/web/src/assets/dialogue")  # the preview in Hermes shows the same panel
WIDTH, PIECES, ROW = 360, 5, 12
MIN_ROWS, MAX_ROWS, MARKED_ROWS = 3, 12, 8
PADDING = 22  # above, below and between the rows together
LIFTS = {"text": 0, "line": 3, "name": 7}  # answers, what is said and the name have a gap between them
HINTS = {"hint": 0, "name_hint": 7}  # smaller
HINT_SIZE = 8  # same as in DialoguePanel
BASE = 65     # baseline of the action bar above the bottom of the screen
LOWEST = 10   # baseline of the lowest row above the bottom of the screen
MARK_WIDTH, MARK_HEIGHT, MARK_BOX = 350, 13, 48
INK, WARM, GOLD = np.array([14, 18, 22]), np.array([34, 30, 26]), np.array([206, 156, 78])


def save(picture, name, piece):
    """Cuts a picture into glyphs. The client drops empty columns at the right of a glyph, so none may be empty."""
    ART.mkdir(parents=True, exist_ok=True)
    picture[0, piece - 1::piece, 3] = np.maximum(picture[0, piece - 1::piece, 3], 1)
    Image.fromarray(picture.round().clip(0, 255).astype(np.uint8), "RGBA").save(ART / f"{name}.png", optimize=True)


def panel(rows):
    height = rows * ROW + PADDING
    scale = 3 if height * 3 <= 256 else 2 if height * 2 <= 256 else 1.5
    w, h = round(WIDTH * scale), round(height * scale)
    rng = np.random.default_rng(400 + rows)
    y = np.linspace(0, 1, h)[:, None]
    # Several broad strokes on top of each other: solid inside, dry at the ends
    cover = np.zeros((h, w), np.float32)
    bands = max(3, rows)
    tall = round(h / bands * 1.9)
    for band in range(bands):
        top = round((h - tall * .8) * band / (bands - 1))
        mask = stroke(rng, w, tall, 2.4 * scale / 2, .3, (.03, .05), .05)
        end = min(h, top + tall)
        cover[top:end] = np.maximum(cover[top:end], mask[:end - top])
    # Hearts and hotbar lie below and must not shine through
    x = np.linspace(0, WIDTH, w)[None, :]
    inside = np.clip((np.minimum(x, WIDTH - x) - 8) / 5, 0, 1) * np.clip(y * height / 4, 0, 1)
    cover = np.maximum(cover, inside)
    grain = (noise(rng, h, w, 2 * scale, w * .3) - .5) * 9 + (noise(rng, h, w, h * .5, w * .25) - .5) * 10
    color = INK + (WARM - INK) * (.65 * (1 - y) ** 1.5)[..., None] + grain[..., None]
    # A thin dry line of gold below the name
    thick = max(3, round(1.6 * scale))
    line = stroke(rng, round((WIDTH - 24) * scale), thick, 1.2, .55, (.01, .3), .12)
    top, left = round(19.4 * scale), round(12 * scale)
    part = (slice(top, top + thick), slice(left, left + line.shape[1]))
    color[part] += (GOLD - color[part]) * (line * .55)[..., None]
    save(np.dstack([color, cover * 255]), f"panel_{rows}", round(WIDTH / PIECES * scale))
    return {"type": "bitmap", "file": f"questsxl:font/dialogue/panel_{rows}.png", "height": height, "ascent": height - BASE,
            "chars": ["".join(chr(0xE700 + (rows - MIN_ROWS) * PIECES + i) for i in range(PIECES))]}


def mark():
    scale = 3
    w, h = MARK_WIDTH * scale, MARK_HEIGHT * scale
    rng = np.random.default_rng(77)
    cover = stroke(rng, w, h, 3, .5, (.01, .12), .08)
    picture = np.zeros((MARK_BOX * scale, w, 4))
    fade = np.linspace(1, .55, w)[None, :]
    picture[:h, :, :3] = np.array([92, 72, 42]) + (noise(rng, h, w, 3, w * .3) - .5)[..., None] * 24
    picture[:h, :, 3] = cover * 190 * fade
    # The end of a brush in gold marks the row even without the difference in color
    tip = round(2.2 * scale)
    picture[4:h - 4, 2:2 + tip, :3], picture[4:h - 4, 2:2 + tip, 3] = GOLD, 235
    save(picture, "mark", w // PIECES)


def write(name, providers):
    FONTS.mkdir(parents=True, exist_ok=True)
    (FONTS / f"{name}.json").write_text(json.dumps({"providers": providers}, indent=2, ensure_ascii=True) + "\n", newline="\n")


advances = {chr(0xE600 + bit): 1 << bit for bit in range(9)} | {chr(0xE610 + bit): -(1 << bit) for bit in range(9)}
advances |= {"\ue620": .25, "\ue621": .5}
write("art", [{"type": "space", "advances": advances}] + [panel(rows) for rows in range(MIN_ROWS, MAX_ROWS + 1)])
mark()
for row in range(MARKED_ROWS):
    # The strip starts 10 pixels above the baseline of its row
    write(f"mark{row}", [{"type": "bitmap", "file": "questsxl:font/dialogue/mark.png", "height": MARK_BOX,
                          "ascent": LOWEST + row * ROW + 10 - BASE, "chars": ["".join(chr(0xE7E0 + i) for i in range(PIECES))]}])
for part, lift in HINTS.items():
    for row in range(MAX_ROWS):
        write(f"{part}{row}", [{"type": "ttf", "file": "questsxl:dialogue_medium.ttf", "size": HINT_SIZE, "oversample": 4,
                                "shift": [0, BASE - LOWEST - row * ROW - lift]}])
for weight, file in ("", "Medium"), ("_bold", "Bold"):
    shutil.copyfile(f"src/main/rhea/assets/AlegreyaSans-{file}.ttf", ASSETS / f"font/dialogue_{file.lower()}.ttf")
    for part, lift in LIFTS.items():
        for row in range(MAX_ROWS):
            write(f"{part}{row}{weight}", [{"type": "ttf", "file": f"questsxl:dialogue_{file.lower()}.ttf", "size": 11,
                                            "oversample": 4, "shift": [0, BASE - LOWEST - row * ROW - lift]}])
WEB.mkdir(parents=True, exist_ok=True)
for file in [*ART.glob("*.png"), *(ASSETS / "font").glob("dialogue_*.ttf")]:
    shutil.copyfile(file, WEB / file.name)
