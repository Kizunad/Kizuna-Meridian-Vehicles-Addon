#!/usr/bin/env python3
"""给渔船加一口素木货箱（骨名 load，平时不画，装了箱子才画）。重收渔船数据包以后要再跑一遍。"""
import json
import pathlib
import random

from PIL import Image

ASSETS = pathlib.Path(__file__).resolve().parent.parent / "src/main/resources/assets/meridian_vehicles"
SHEET = ASSETS / "textures/entity/fishing_boat.png"
TOP_ROW = 160
PIVOT = [0.0, 7.4, -13.0]
WOOD = [(139, 112, 76), (131, 104, 70), (146, 119, 83), (124, 98, 65)]
SEAM = (74, 56, 37)
POST = [(108, 83, 54), (101, 77, 50), (114, 89, 59)]
ROPE = [(168, 148, 104), (143, 122, 82)]
# 名字、起点、大小、木板走向（h 横、v 竖、post 立柱、rope 绳）
CUBES = [
    ("body", (-5, 7.4, -16.6), (10, 5.6, 7.2), "h"),
    ("lid", (-5.5, 13, -17), (11, 1.2, 8), "h"),
    ("cleat", (-4.2, 14.2, -16.6), (1.4, 0.7, 7.2), "post"),
    ("cleat", (2.8, 14.2, -16.6), (1.4, 0.7, 7.2), "post"),
    *[("post", (x, 7.4, z), (1.4, 5.6, 1.4), "post") for x in (-5.3, 3.9) for z in (-16.9, -10.5)],
    ("grip", (-5.7, 10.6, -14.6), (0.7, 0.9, 3.2), "rope"),
    ("grip", (5.0, 10.6, -14.6), (0.7, 0.9, 3.2), "rope"),
]


def paint(image, box, grain, dice):
    left, top, width, height = box
    for y in range(height):
        plank = dice.choice(WOOD)
        for x in range(width):
            if grain == "h":
                seam = y % 3 == 2 and height > 3
                colour = SEAM if seam else plank if dice.random() < 0.75 else dice.choice(WOOD)
            else:
                colour = dice.choice(ROPE if grain == "rope" else POST)
            image.putpixel((left + x, top + y), (*colour, 255))


def main():
    dice = random.Random(7)
    image = Image.open(SHEET).convert("RGBA")
    image.paste((0, 0, 0, 0), (0, TOP_ROW, image.width, image.height))
    cursor = [0, TOP_ROW, 0]

    def place(width, height, grain):
        width, height = max(1, round(width)), max(1, round(height))
        if cursor[0] + width > image.width:
            cursor[:] = [0, cursor[1] + cursor[2], 0]
        spot = (cursor[0], cursor[1], width, height)
        cursor[0] += width
        cursor[2] = max(cursor[2], height)
        paint(image, spot, grain, dice)
        return spot

    cubes = []
    for _, origin, size, grain in CUBES:
        faces = {}
        for side in ("north", "south", "west", "east", "up", "down"):
            across = size[2] if side in ("west", "east") else size[0]
            down = size[2] if side in ("up", "down") else size[1]
            x, y, width, height = place(across, down, grain)
            flat = side in ("up", "down")
            faces[side] = {"uv": [x + width, y + height] if flat else [x, y],
                           "uv_size": [-width, -height] if flat else [width, height]}
        cubes.append({"origin": list(origin), "size": list(size), "uv": faces})
    image.save(SHEET)

    def rewrite(name, change):
        path = ASSETS / "vehicle" / name
        data = json.loads(path.read_text(encoding="utf-8"))
        change(data)
        path.write_text(json.dumps(data, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")

    def geometry(data):
        bones = data["minecraft:geometry"][0]["bones"]
        bones[:] = [bone for bone in bones if bone["name"] != "load"]
        bones.append({"name": "load", "parent": "root", "pivot": PIVOT, "cubes": cubes})

    def pack(data):
        data["bones"] = [bone for bone in data["bones"] if bone[0] != "load"] + [["load", "root"]]
        data["pivots_blocks"]["load"] = [0.0, PIVOT[1] / 16, -PIVOT[2] / 16]
        data["hitboxes"] = [box for box in data["hitboxes"] if box["bone"] != "load"]
        data["hitboxes"].append({"part": "load", "bone": "load", "center": [0.0, 0.6969, 0.8125],
                                 "half": [0.3438, 0.2344, 0.25]})

    rewrite("fishing_boat.geo.json", geometry)
    rewrite("fishing_boat.json", pack)


if __name__ == "__main__":
    main()
