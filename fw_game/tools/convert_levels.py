#!/usr/bin/env python3
"""
Converts Fire & Water Online XML levels (Level1.xml .. Level50.xml) from the
read-only .apks bundle into a compact, verified JSON format for the LaGram game
client and authoritative server.

Coordinate system conversion:
  Unity:  X in [-16, +16] right, Y in [-16, +16] UP,   Rot.Z counter-clockwise
  Canvas: X in [0, 32]    right, Y in [0, 32]    DOWN, rot clockwise
          gx = x + 16,  gy = 16 - y
"""

from __future__ import annotations

import io
import json
import re
import sys
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

DEFAULT_APKS = Path(
    "/data/user/0/ai.antigem/files/home/.antigem/uploads/694601afbfd64158/F & W_ Online_2.5.7.apks"
)
ROOT = Path(__file__).resolve().parent.parent
CLIENT_OUT = ROOT / "client" / "data" / "levels.json"
SERVER_OUT = ROOT / "server" / "src" / "levels_meta.json"

COLOR_MAP = {
    "B": "blue",
    "G": "green",
    "P": "purple",
    "R": "red",
    "W": "white",
    "Y": "yellow",
}


def to_grid(x: float, y: float) -> tuple[float, float]:
    return (round(x + 16.0, 3), round(16.0 - y, 3))


def norm_deg(deg: float) -> int:
    return int(round(deg)) % 360


def slope_corners(name: str, rz: int) -> list[list[float]] | None:
    """
    Returns triangle vertices in local normalized space [-0.5..+0.5] or
    [-1..+1] x [-0.5..+0.5] (Canvas Y-down) describing the solid right triangle.
    We match Unity's Dec/Inc naming:
      - Dec (decreasing left-to-right): high on left, low on right -> filled bottom-left triangle
        [(-w/2, -h/2), (w/2, h/2), (-w/2, h/2)]
      - Inc (increasing left-to-right): low on left, high on right -> filled bottom-right triangle
        [(w/2, -h/2), (w/2, h/2), (-w/2, h/2)]
    Then rotated counter-clockwise by Unity Rot.Z (clockwise by -rz in Canvas Y-down).
    """
    import math

    if "1x2-Dec" in name:
        w, h = 2.0, 1.0
        pts = [(-w / 2, -h / 2), (w / 2, h / 2), (-w / 2, h / 2)]
    elif "1x2-Inc" in name:
        w, h = 2.0, 1.0
        pts = [(w / 2, -h / 2), (w / 2, h / 2), (-w / 2, h / 2)]
    elif "1x1-Dec2" in name:
        w, h = 1.0, 1.0
        pts = [(-w / 2, -h / 2), (w / 2, h / 2), (-w / 2, h / 2)]
    elif "1x1-Inc2" in name:
        w, h = 1.0, 1.0
        pts = [(w / 2, -h / 2), (w / 2, h / 2), (-w / 2, h / 2)]
    else:
        return None

    # Unity Rot.Z is CCW in Y-up, which corresponds to CW by -rz in Y-down
    rad = math.radians(-rz)
    cos_a = math.cos(rad)
    sin_a = math.sin(rad)
    out = []
    for px, py in pts:
        rx = px * cos_a - py * sin_a
        ry = px * sin_a + py * cos_a
        out.append([round(rx, 3), round(ry, 3)])
    return out


def parse_level(level_num: int, xml_bytes: bytes) -> dict:
    root = ET.fromstring(xml_bytes.decode("utf-8-sig"))
    width = int(root.findtext("./MapInfo/Size/Width") or "32")
    height = int(root.findtext("./MapInfo/Size/Height") or "32")

    blocks: list[list] = []      # [x, y, w, h, variant]
    slopes: list[dict] = []      # {x, y, w, h, pts: [[dx,dy],...], rz}
    fluids: list[dict] = []      # {x, y, type, part}
    diamonds: list[dict] = []    # {id, x, y, type}
    levers: list[dict] = []      # {id, x, y, color}
    plates: list[dict] = []      # {id, x, y, color}
    movables: list[dict] = []    # {id, x, y, kind}
    hangs: list[dict] = []       # {x, y}

    door_passive: dict[str, list[dict]] = {}
    door_active: dict[str, list[dict]] = {}

    spawn_fire = None
    spawn_water = None
    gate_red = None
    gate_blue = None

    for prefab in root.findall("./GameObjects/Prefab"):
        name = (prefab.findtext("Name") or "").strip()
        ux = float(prefab.findtext("Pos/X") or "0")
        uy = float(prefab.findtext("Pos/Y") or "0")
        rz = norm_deg(float(prefab.findtext("Rot/Z") or "0"))
        gx, gy = to_grid(ux, uy)

        # --- Terrain blocks & slopes ---
        if name.startswith("Blocks_Stone"):
            tri = slope_corners(name, rz)
            if tri is not None:
                is_1x2 = "1x2" in name
                w, h = (2, 1) if is_1x2 else (1, 1)
                if rz in (90, 270) and is_1x2:
                    w, h = h, w
                slopes.append({"x": gx, "y": gy, "w": w, "h": h, "pts": tri, "rz": rz})
                continue

            if name == "Blocks_Stone2x2":
                blocks.append([gx, gy, 2, 2, 0])
            elif name == "Blocks_Stone1x2":
                w, h = (1, 2) if rz in (90, 270) else (2, 1)
                blocks.append([gx, gy, w, h, 0])
            else:
                # 1x1 stone or Decor1..4
                m = re.search(r"Decor(\d)", name)
                variant = int(m.group(1)) if m else 0
                blocks.append([gx, gy, 1, 1, variant])
            continue

        # --- Fluids ---
        if name.startswith("Fluids_"):
            if "Red" in name:
                ftype = "fire"
            elif "Blue" in name:
                ftype = "water"
            else:
                ftype = "acid"
            part = "left" if "Left" in name else ("right" if "Right" in name else "mid")
            fluids.append({"x": gx, "y": gy, "t": ftype, "p": part})
            continue

        # --- Spawns & Gates ---
        if name == "Special Blocks_LSFB":
            spawn_fire = [gx, gy]
            continue
        if name == "Special Blocks_LSWG":
            spawn_water = [gx, gy]
            continue
        if name == "Special Blocks_RedGate":
            gate_red = [gx, gy]
            continue
        if name == "Special Blocks_BlueGate":
            gate_blue = [gx, gy]
            continue

        # --- Diamonds ---
        if name == "Special Blocks_RedDiamond":
            diamonds.append({"id": len(diamonds), "x": gx, "y": gy, "t": "fire"})
            continue
        if name == "Special Blocks_BlueDiamond":
            diamonds.append({"id": len(diamonds), "x": gx, "y": gy, "t": "water"})
            continue

        # --- Movables & decor ---
        if name == "Special Blocks_MovableStone1x1":
            movables.append({"id": len(movables), "x": gx, "y": gy, "k": "box"})
            continue
        if name == "Special Blocks_StoneBall":
            movables.append({"id": len(movables), "x": gx, "y": gy, "k": "ball"})
            continue
        if name == "Special Blocks_Hang":
            hangs.append({"x": gx, "y": gy})
            continue

        # --- Levers, pressure plates & moving doors/platforms ---
        m_lev = re.fullmatch(r"Levers And Pushovers_L([BGPRWY])", name)
        if m_lev:
            levers.append({"id": len(levers), "x": gx, "y": gy, "c": COLOR_MAP[m_lev.group(1)]})
            continue

        m_plt = re.fullmatch(r"Levers And Pushovers_P([BGPRWY])", name)
        if m_plt:
            plates.append({"id": len(plates), "x": gx, "y": gy, "c": COLOR_MAP[m_plt.group(1)]})
            continue

        m_door = re.fullmatch(r"Levers And Pushovers_D([BGPRWY])([PA])", name)
        if m_door:
            color = COLOR_MAP[m_door.group(1)]
            state = m_door.group(2)
            # Determine orientation from rotation (verified across all levels):
            # 0/180 -> vertical door (1x2), 90/270 -> horizontal platform (2x1)
            if rz in (90, 270):
                w, h = 2, 1
            else:
                w, h = 1, 2
            entry = {"x": gx, "y": gy, "w": w, "h": h, "rz": rz}
            if state == "P":
                door_passive.setdefault(color, []).append(entry)
            else:
                door_active.setdefault(color, []).append(entry)
            continue

        raise ValueError(f"Level {level_num}: unknown prefab '{name}'")

    # Pair passive (rest) and active (triggered) positions per color by nearest neighbor
    doors: list[dict] = []
    all_colors = sorted(set(door_passive) | set(door_active))
    for color in all_colors:
        ps = door_passive.get(color, [])
        acts = list(door_active.get(color, []))
        for p in ps:
            if not acts:
                raise ValueError(f"Level {level_num}: unmatched passive door for color {color}")
            best_i = min(
                range(len(acts)),
                key=lambda i: (acts[i]["x"] - p["x"]) ** 2 + (acts[i]["y"] - p["y"]) ** 2,
            )
            a = acts.pop(best_i)
            doors.append(
                {
                    "id": len(doors),
                    "c": color,
                    "w": p["w"],
                    "h": p["h"],
                    "px": p["x"],
                    "py": p["y"],
                    "ax": a["x"],
                    "ay": a["y"],
                }
            )
        if acts:
            raise ValueError(f"Level {level_num}: unmatched active door for color {color}")

    if spawn_fire is None or spawn_water is None:
        raise ValueError(f"Level {level_num}: missing spawn point(s)")
    if gate_red is None or gate_blue is None:
        raise ValueError(f"Level {level_num}: missing exit gate(s)")

    return {
        "n": level_num,
        "w": width,
        "h": height,
        "spawn": {"fire": spawn_fire, "water": spawn_water},
        "gates": {"fire": gate_red, "water": gate_blue},
        "blocks": blocks,
        "slopes": slopes,
        "fluids": fluids,
        "diamonds": diamonds,
        "levers": levers,
        "plates": plates,
        "doors": doors,
        "movables": movables,
        "hangs": hangs,
    }


def main() -> int:
    apks_path = Path(sys.argv[1]) if len(sys.argv) > 1 else DEFAULT_APKS
    if not apks_path.exists():
        print(f"ERROR: APKS file not found: {apks_path}", file=sys.stderr)
        return 1

    levels: list[dict] = []
    meta: list[dict] = []

    with zipfile.ZipFile(apks_path, "r") as outer:
        with zipfile.ZipFile(io.BytesIO(outer.read("base.apk")), "r") as base:
            names = sorted(
                (n for n in base.namelist() if re.fullmatch(r"assets/Level\d+\.xml", n)),
                key=lambda s: int(re.findall(r"\d+", s)[0]),
            )
            for name in names:
                num = int(re.findall(r"\d+", name)[0])
                lv = parse_level(num, base.read(name))
                levels.append(lv)
                fire_d = sum(1 for d in lv["diamonds"] if d["t"] == "fire")
                water_d = sum(1 for d in lv["diamonds"] if d["t"] == "water")
                meta.append(
                    {
                        "n": num,
                        "fireDiamonds": fire_d,
                        "waterDiamonds": water_d,
                        "doors": len(lv["doors"]),
                        "levers": len(lv["levers"]),
                        "plates": len(lv["plates"]),
                        "movables": len(lv["movables"]),
                    }
                )

    CLIENT_OUT.parent.mkdir(parents=True, exist_ok=True)
    SERVER_OUT.parent.mkdir(parents=True, exist_ok=True)

    CLIENT_OUT.write_text(
        json.dumps(levels, separators=(",", ":"), ensure_ascii=False), encoding="utf-8"
    )
    SERVER_OUT.write_text(
        json.dumps({"count": len(levels), "levels": meta}, indent=2), encoding="utf-8"
    )

    total_kb = CLIENT_OUT.stat().st_size / 1024
    print(f"Converted {len(levels)} levels successfully!")
    print(f"  Client JSON: {CLIENT_OUT} ({total_kb:.1f} KB)")
    print(f"  Server meta: {SERVER_OUT}")
    print(
        f"  Totals -> blocks={sum(len(l['blocks']) for l in levels)}, "
        f"slopes={sum(len(l['slopes']) for l in levels)}, "
        f"fluids={sum(len(l['fluids']) for l in levels)}, "
        f"diamonds={sum(len(l['diamonds']) for l in levels)}, "
        f"doors={sum(len(l['doors']) for l in levels)}, "
        f"levers={sum(len(l['levers']) for l in levels)}, "
        f"plates={sum(len(l['plates']) for l in levels)}, "
        f"movables={sum(len(l['movables']) for l in levels)}"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
