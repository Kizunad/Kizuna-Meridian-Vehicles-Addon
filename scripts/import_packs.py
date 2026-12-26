#!/usr/bin/env python3
"""把模型数据包收进资源目录：import_packs.py <数据包目录> <名字>…"""
import json
import pathlib
import shutil
import sys

source, names = pathlib.Path(sys.argv[1]), sys.argv[2:]
assets = pathlib.Path(__file__).resolve().parent.parent / "src/main/resources/assets/meridian_vehicles"
for name in names:
    for suffix in ("json", "geo.json"):
        data = json.loads((source / name / f"{name}.{suffix}").read_text(encoding="utf-8"))
        target = assets / "vehicle" / f"{name}.{suffix}"
        target.write_text(json.dumps(data, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")
    clips = source / name / f"{name}.clips.json"
    if clips.exists():
        data = json.loads(clips.read_text(encoding="utf-8"))
        for clip in data["clips"].values():
            # 握手位置只给做人物动作的人看；船身轻晃不用，免得人和船错开。
            clip.pop("hands_blocks", None)
            clip.pop("sway", None)
        target = assets / "vehicle" / clips.name
        target.write_text(json.dumps(data, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")
    shutil.copyfile(source / name / f"{name}.png", assets / "textures/entity" / f"{name}.png")
