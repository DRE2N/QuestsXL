"""
Turns waystone.bbmodel and waystone_dark.bbmodel into the item models of the waypoints. Run it after a change to one of them:

    python plugin/tools/waystone_pack.py

Both models have the same cubes. What differs between their textures is what glows, and becomes a thin layer in front of the stone.
The light in that layer runs from the tips of the compass rose up the stone. It is an animated texture, so it costs the server nothing.
WaypointDisplays.java puts the parts together and has to know SCALE and the centres.
"""
import base64
import io
import json
import math
from pathlib import Path

from PIL import Image

HERE = Path(__file__).parent
ASSETS = HERE.parent / "src/main/sidebar-pack/assets/questsxl"
SCALE = 0.5  # Item models may only be 48 units large
STONE_CENTRE = (0, 44, 0)
RING_CENTRE = (0, 79, 0)
GAP = 0.04  # Between the stone and its light
FRAMES, FRAME_TICKS = 12, 4
FACES = ("north", "east", "south", "west", "up", "down")
AXES = "xyz"


class Model:
    def __init__(self, name):
        data = json.loads((HERE / "waystone" / f"{name}.bbmodel").read_text("utf-8"))
        texture = data["textures"][0]
        self.image = Image.open(io.BytesIO(base64.b64decode(texture["source"].split(",")[1]))).convert("RGBA")
        self.factor = self.image.width / texture["uv_width"]
        elements = {e["uuid"]: e for e in data["elements"]}
        names = {g["uuid"]: g["name"] for g in data["groups"]}
        self.bones = {names[g["uuid"]]: [elements[c] for c in g["children"] if c in elements] for g in data["outliner"]}

    def crop(self, face):
        """The pixels as they lie in the texture, and the uv of the face relative to them."""
        uv = [v * self.factor for v in face["uv"]]
        x, y = min(uv[0], uv[2]), min(uv[1], uv[3])
        box = [round(v) for v in (x, y, max(uv[0], uv[2]), max(uv[1], uv[3]))]
        return self.image.crop(box), [uv[0] - box[0], uv[1] - box[1], uv[2] - box[0], uv[3] - box[1]]


class Atlas:
    """Rows of pieces with a border of a pixel, so that no colour leaks from one into the next."""

    def __init__(self, width):
        self.width, self.pieces, self.x, self.y, self.row = width, [], 0, 0, 0

    def add(self, image, waves=None):
        w, h = image.width + 2, image.height + 2
        if self.x + w > self.width:
            self.x, self.y, self.row = 0, self.y + self.row, 0
        at = (self.x + 1, self.y + 1)
        self.pieces.append((image, waves, at))
        self.x += w
        self.row = max(self.row, h)
        return at

    @property
    def height(self):
        return 2 ** math.ceil(math.log2(self.y + self.row))

    def save(self, path, frames=1, light=None):
        sheet = Image.new("RGBA", (self.width, self.height * frames))
        for frame in range(frames):
            for image, waves, (x, y) in self.pieces:
                piece = image.copy()
                if light:
                    for px in range(piece.width):
                        for py in range(piece.height):
                            r, g, b, a = piece.getpixel((px, py))
                            if a:
                                k = light(waves[py][px], frame / frames)
                                piece.putpixel((px, py), (round(r * k), round(g * k), round(b * k), a))
                for dx, dy in ((-1, 0), (1, 0), (0, -1), (0, 1), (0, 0)):
                    sheet.paste(piece, (x + dx, y + dy + frame * self.height))
        path.parent.mkdir(parents=True, exist_ok=True)
        sheet.save(path, optimize=True)
        if frames > 1:
            animation = {"animation": {"width": self.width, "height": self.height, "frametime": FRAME_TICKS, "interpolate": True}}
            path.with_suffix(".png.mcmeta").write_text(json.dumps(animation), "utf-8")

    def uv(self, at, uv):
        return [n(v) for v in ((at[0] + uv[0]) * 16 / self.width, (at[1] + uv[1]) * 16 / self.height,
                               (at[0] + uv[2]) * 16 / self.width, (at[1] + uv[3]) * 16 / self.height)]


def n(value):
    value = round(value, 4)
    return int(value) if value == int(value) else value


def place(point, centre):
    return [n(8 + (p - c) * SCALE) for p, c in zip(point, centre)]


def rotation(element, centre):
    turned = [i for i, angle in enumerate(element.get("rotation", [0, 0, 0])) if angle]
    if not turned:
        return {}
    axis = turned[0]
    return {"rotation": {"origin": place(element["origin"], centre), "axis": AXES[axis], "angle": n(element["rotation"][axis])}}


def solid(model, elements, centre, atlas):
    """Cubes as they are. Their uv is only known once everything is in the atlas."""
    result = []
    for element in elements:
        faces = {}
        for name in FACES:
            face = element["faces"].get(name)
            if not face or face.get("texture") is None or name == "down" and element["from"][1] < 1:
                continue
            image, uv = model.crop(face)
            faces[name] = (atlas.add(image), uv, face.get("rotation", 0))
        glow = element.get("light_emission")
        result.append(({"from": place(element["from"], centre), "to": place(element["to"], centre), **rotation(element, centre),
                        **({"light_emission": glow, "shade": False} if glow else {})}, faces))
    return result


def spot(element, face, u, v):
    """Where a part of a face is. u and v run from 0 to 1 along its uv."""
    f, t = element["from"], element["to"]
    x, y, z = f[0] + (t[0] - f[0]) * u, t[1] + (f[1] - t[1]) * v, f[2] + (t[2] - f[2]) * v
    return {"north": (t[0] + (f[0] - t[0]) * u, y, f[2]), "south": (x, y, t[2]),
            "west": (f[0], y, f[2] + (t[2] - f[2]) * u), "east": (t[0], y, t[2] + (f[2] - t[2]) * u),
            "up": (x, t[1], z), "down": (x, f[1], t[2] + (f[2] - t[2]) * v)}[face]


def glowing(lit, dark, atlas, wanted, colour=None):
    """Thin layers in front of every face of which wanted(position) glows."""
    result = []
    for bright, dull in zip(lit.bones["base"], dark.bones["base"]):
        assert bright["from"] == dull["from"] and bright["to"] == dull["to"], "The two models do not have the same cubes"
        for name in FACES:
            if not bright["faces"].get(name) or name == "down":
                continue
            image, uv = lit.crop(bright["faces"][name])
            other, _ = dark.crop(dull["faces"][name])
            w, h = image.size
            turn = bright["faces"][name].get("rotation", 0)
            pixels = {}
            for px in range(w):
                for py in range(h):
                    a, b = image.getpixel((px, py)), other.getpixel((px, py))
                    if sum(a[:3]) - sum(b[:3]) < 90:
                        continue
                    u = (px + .5) / w if uv[0] < uv[2] else 1 - (px + .5) / w
                    v = (py + .5) / h if uv[1] < uv[3] else 1 - (py + .5) / h
                    at = spot(bright, name, u, v)
                    if wanted(at):
                        pixels[px, py] = (colour or a[:3], at, u, v)
            if not pixels:
                continue
            assert not turn and not any(bright.get("rotation", [0, 0, 0])), "Only straight cubes and faces can glow"
            left, right = min(p[0] for p in pixels), max(p[0] for p in pixels) + 1
            top, bottom = min(p[1] for p in pixels), max(p[1] for p in pixels) + 1
            layer = Image.new("RGBA", (right - left, bottom - top))
            waves = [[0.0] * layer.width for _ in range(layer.height)]
            for (px, py), (rgb, (x, y, z), _, _) in pixels.items():
                layer.putpixel((px - left, py - top), (*rgb, 255))
                waves[py - top][px - left] = 27 - math.hypot(x, z) if y < 16 else 17 + y - 16
            us = [left / w, right / w] if uv[0] < uv[2] else [1 - left / w, 1 - right / w]
            vs = [top / h, bottom / h] if uv[1] < uv[3] else [1 - top / h, 1 - bottom / h]
            one, two = spot(bright, name, us[0], vs[0]), spot(bright, name, us[1], vs[1])
            axis, side = {"north": (2, -1), "south": (2, 1), "west": (0, -1), "east": (0, 1), "up": (1, 1)}[name]
            low, high = [min(p) for p in zip(one, two)], [max(p) for p in zip(one, two)]
            low[axis] = high[axis] = low[axis] + side * GAP
            # one is where the pixel at the left and the top is, which is the start of the uv unless the face mirrors its texture
            start_u, start_v = uv[0] < uv[2], uv[1] < uv[3]
            part = [0 if start_u else layer.width, 0 if start_v else layer.height, layer.width if start_u else 0, layer.height if start_v else 0]
            result.append(({"from": place(low, STONE_CENTRE), "to": place(high, STONE_CENTRE), "shade": False, "light_emission": 15},
                           {name: (atlas.add(layer, waves), part, 0)}))
    return result


def write(name, texture, atlas, elements):
    parts = []
    for element, faces in elements:
        parts.append({**element, "faces": {face: {"uv": atlas.uv(at, uv), "texture": "#0", **({"rotation": int(turn)} if turn else {})}
                                           for face, (at, uv, turn) in faces.items()}})
        for value in element["from"] + element["to"]:
            assert -16 <= value <= 32, f"{name} is too large: {value}"
    path = f"questsxl:item/waypoint/{texture}"
    save(ASSETS / f"models/item/waypoint/{name}.json", {"textures": {"0": path, "particle": path}, "elements": parts})
    save(ASSETS / f"items/waypoint/{name}.json", {"model": {"type": "minecraft:model", "model": f"questsxl:item/waypoint/{name}"}})
    print(f"{name}: {len(parts)} parts")


def save(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, separators=(",", ":")), "utf-8")


def running(way, time):
    return .8 + .2 * math.cos(2 * math.pi * (way / 40 - time))


def breathing(_, time):
    return .55 + .3 * math.cos(2 * math.pi * time)


def main():
    lit, dark = Model("waystone"), Model("waystone_dark")
    textures = ASSETS / "textures/item/waypoint"

    atlas = Atlas(512)
    stone = solid(dark, dark.bones["base"], STONE_CENTRE, atlas)
    atlas.save(textures / "stone.png")
    write("stone", "stone", atlas, stone)

    atlas = Atlas(128)
    rose = glowing(lit, dark, atlas, lambda at: at[1] < 16)
    runes = glowing(lit, dark, atlas, lambda at: at[1] >= 16)
    atlas.save(textures / "glow.png", FRAMES, running)
    write("rose", "glow", atlas, rose)
    write("runes", "glow", atlas, runes)

    # All that is left of the light before a player has found the stone: the heart of the star
    atlas = Atlas(32)
    ember = glowing(lit, dark, atlas, lambda at: abs(at[2]) > 6 and math.hypot(at[0], at[1] - 48.75) < 2.6, (255, 150, 48))
    atlas.save(textures / "ember.png", FRAMES, breathing)
    write("ember", "ember", atlas, ember)

    atlas = Atlas(64)
    ring = solid(lit, lit.bones["ring"], RING_CENTRE, atlas)
    atlas.save(textures / "ring.png")
    write("ring", "ring", atlas, ring)


if __name__ == "__main__":
    main()
