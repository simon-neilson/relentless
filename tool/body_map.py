#!/usr/bin/env python3
"""Draws the body map's front and back figures (FR-TRN-18) and writes them for the web and the app.

    python3 tool/body_map.py

The figure is designed here, as points: each shape is a closed loop through its points, smoothed
with Catmull-Rom curves, and a point marked "c" is a corner. Shapes are drawn for the figure's
left half (x < 100 on a 200 x 440 canvas) and mirrored, so the two sides always match.

It writes:
  web/src/features/train/body-map.json         the paths the web's BodyMap draws
  mobile/lib/features/train/body_map_paths.g.dart   the same paths for the app's BodyMap

A test on each side reads body-map.json, so the two can't drift. The figure is generic: it names
muscles by the system's muscle keys, and a key the figure doesn't draw is simply not shown.
"""

from __future__ import annotations

import json
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
WEB_JSON = ROOT / "web/src/features/train/body-map.json"
DART = ROOT / "mobile/lib/features/train/body_map_paths.g.dart"

WIDTH, HEIGHT = 200, 440
MID = WIDTH / 2


def _fmt(v: float) -> str:
    s = f"{v:.1f}"
    return s[:-2] if s.endswith(".0") else s


def _loop(points: list[tuple]) -> str:
    """A closed path through the points, smooth except at corners."""
    pts = [(p[0], p[1]) for p in points]
    corner = [len(p) > 2 and p[2] == "c" for p in points]
    n = len(pts)

    def tangent(i: int) -> tuple[float, float]:
        if corner[i]:
            return (0.0, 0.0)
        a, b = pts[(i - 1) % n], pts[(i + 1) % n]
        return ((b[0] - a[0]) / 6, (b[1] - a[1]) / 6)

    out = [f"M{_fmt(pts[0][0])} {_fmt(pts[0][1])}"]
    for i in range(n):
        j = (i + 1) % n
        t0, t1 = tangent(i), tangent(j)
        c1 = (pts[i][0] + t0[0], pts[i][1] + t0[1])
        c2 = (pts[j][0] - t1[0], pts[j][1] - t1[1])
        out.append(
            "C" + " ".join(_fmt(v) for v in (*c1, *c2, *pts[j]))
        )
    out.append("Z")
    return "".join(out)


def _mirror(points: list[tuple]) -> list[tuple]:
    return [(WIDTH - p[0], *p[1:]) for p in reversed(points)]


def _pair(points: list[tuple]) -> list[str]:
    return [_loop(points), _loop(_mirror(points))]


def _silhouette(left: list[tuple]) -> str:
    """The outline from the top of the head down the left side to the crotch, then mirrored."""
    right = [(WIDTH - p[0], *p[1:]) for p in reversed(left[1:-1])]
    return _loop(left + right)


# The outline's left half: head, neck, shoulder, the arm out and back, the side, the leg.
OUTLINE = [
    (100, 6),
    (89, 8.5),
    (81.5, 17),
    (79.5, 30),
    (80.5, 43),
    (84, 53),
    (89.5, 60.5),
    (91.5, 67),
    (90.5, 74),
    (82, 78.5),
    (68, 83),
    (57, 87),
    (50, 92.6),
    (44.4, 101.6),
    (41.2, 113.6),
    (39, 127.6),
    (38, 142),
    (37.4, 157),
    (35, 168),
    (32.6, 184),
    (30, 204),
    (28.2, 220),
    (26.4, 228.6),
    (25, 238.6),
    (25.4, 249),
    (28.4, 256.6),
    (32, 255.6),
    (34, 247),
    (35.8, 236.6),
    (38.4, 223),
    (42.4, 207),
    (48, 188),
    (52.4, 170),
    (53.8, 160),
    (57.2, 148),
    (60.2, 134),
    (62.2, 122),
    (63.6, 114.5, "c"),
    (65.4, 128),
    (66.4, 142),
    (68.6, 157),
    (69.6, 168),
    (68, 180),
    (64.6, 193),
    (61.6, 209),
    (60.4, 228),
    (61, 250),
    (63, 272),
    (66.2, 295),
    (68.8, 313),
    (69.6, 327),
    (68.2, 343),
    (69, 360),
    (72.2, 382),
    (75.8, 404),
    (76.4, 418),
    (73.6, 428),
    (76, 434),
    (86, 435.5),
    (91.8, 432),
    (90.4, 419),
    (89.6, 404),
    (91, 384),
    (92.8, 362),
    (93.6, 344),
    (93.2, 327),
    (94, 307),
    (95.6, 285),
    (97.2, 262),
    (98.2, 246),
    (100, 239, "c"),
]

# ---- Front ---------------------------------------------------------------------------------

FRONT = {
    "upper_traps": [
        [(91.5, 69), (88, 75.5), (80, 79.5), (69, 83.5), (62, 86.2, "c"), (72, 85.6), (84, 82.4), (93.2, 78.2, "c")],
    ],
    "side_delts": [
        [(57, 89.4), (50.6, 94), (45.6, 102.6), (42.8, 112), (42.2, 120), (44.8, 127.4, "c"), (46.8, 117), (49.8, 106), (54.2, 96)],
    ],
    "front_delts": [
        [(60.6, 88.2), (67.5, 88.6), (73.4, 91.6, "c"), (71, 100.6), (64.6, 110), (56.4, 119.4), (48.4, 128, "c"), (49.4, 117), (52.4, 106), (56.4, 97.4)],
    ],
    "upper_chest": [
        [(98.4, 86.6), (87, 86.2), (76.6, 90.4, "c"), (74.4, 97.5), (69.6, 107.4, "c"), (78.4, 101.6), (88, 99.2), (98.4, 99.4)],
    ],
    "mid_chest": [
        [(98.4, 102), (88, 101.8), (78.6, 104.2), (70.4, 110.6, "c"), (77.4, 113.6), (87, 115.6), (98.4, 116.4)],
    ],
    "lower_chest": [
        [(98.4, 119), (87, 118.2), (77.6, 116.2), (70.8, 113.6, "c"), (72.8, 122.4), (79.6, 129.8), (89, 133.2), (98.4, 132.4)],
    ],
    "biceps": [
        [(59.4, 120.6), (58.6, 133), (56, 146.4), (52.4, 157.6, "c"), (46, 155.6), (41.4, 148), (40.6, 139.6), (43, 133.4), (49.4, 129.8), (55.4, 124.2)],
    ],
    "forearms": [
        # Brachioradialis, on the outside.
        [(39.6, 159.6), (43.8, 159.4), (44.4, 168.4), (41.4, 184), (36.4, 202), (31.2, 217.4, "c"), (31.8, 204), (34.4, 186), (36.8, 170.6)],
        # The flexors, inside.
        [(46.4, 160.6), (51.8, 161.8), (50.4, 172), (46.2, 188), (40.8, 206), (35.4, 219.6, "c"), (37.6, 206), (43.6, 188.6), (46.8, 173.4)],
    ],
    "abs": [
        [(98.4, 135.4), (90.4, 135.2, "c"), (89.6, 150.4, "c"), (98.4, 151.6, "c")],
        [(98.4, 154), (89.6, 152.8, "c"), (89.4, 167.4, "c"), (98.4, 168.4, "c")],
        [(98.4, 170.8), (89.4, 169.8, "c"), (89.6, 184.8, "c"), (98.4, 185.6, "c")],
        [(98.4, 188), (89.8, 187.2, "c"), (90.6, 204), (94.2, 218), (98.4, 225, "c")],
    ],
    "obliques": [
        [(76.8, 132.2), (72.6, 133.6), (69.4, 145), (70.6, 160), (70.6, 171), (68.6, 182), (67.8, 191), (74, 196.6), (81.2, 203.6), (87.4, 211, "c"), (87.2, 195), (87, 177), (87.4, 158), (87.4, 142), (84, 135.5)],
    ],
    "abductors": [
        [(66.4, 198.8), (63.4, 206), (62.2, 216), (63.6, 226.4, "c"), (68.4, 218), (71.4, 207), (70.6, 200.4)],
    ],
    "quads": [
        # Vastus lateralis, the outer sweep.
        [(63.4, 227.6), (62.4, 246), (63.6, 266), (66, 286), (69.2, 303), (73.4, 313, "c"), (74.6, 296), (74, 274), (72.4, 252), (69.6, 235), (66.6, 228)],
        # Rectus femoris, down the middle.
        [(73.8, 211.6), (71.6, 226), (73.4, 246), (76.2, 268), (78.6, 290), (81.4, 307.6, "c"), (84, 294), (85.2, 272), (84.2, 249), (80.8, 227), (77.2, 214.6)],
        # Vastus medialis, the teardrop above the knee.
        [(89.6, 277), (86.6, 290), (85.8, 303), (88.6, 313.6), (92.2, 311.4), (93.2, 300), (93.4, 287), (92.6, 279)],
    ],
    "adductors": [
        [(97.6, 241.6, "c"), (96.4, 258), (94.6, 272), (91.2, 280.6, "c"), (88.6, 268), (86.6, 250), (83.6, 230), (82.2, 218, "c"), (89, 226.4), (95, 234)],
    ],
    "calves": [
        # The inner head of the calf, seen from the front.
        [(90, 333.6), (92.6, 342), (92.2, 357), (89.8, 371), (87, 380, "c"), (86.4, 362), (87.6, 345)],
        # Soleus and the outer head, at the edge.
        [(70.8, 336), (69.8, 348), (70.6, 362), (73, 376, "c"), (74, 360), (73.6, 344)],
    ],
}

# Shown as muscle but never shaded: there's no muscle key for them, but a body reads as a body
# with them there.
FRONT_NEUTRAL = [
    # Sternocleidomastoid.
    [(91.8, 61.4), (93.6, 62), (97.6, 79.6, "c"), (95.6, 80.6, "c")],
    # Serratus, the fingers under the chest.
    [(72.6, 124), (76.6, 127.4), (74.6, 130.2, "c"), (71.2, 129.6)],
    [(71.8, 132.6, "c"), (70.6, 137.8), (74, 136.4), (76.6, 133.4, "c")],
    # Tibialis anterior.
    [(76, 331.6), (80.4, 330.6), (84.4, 340), (84.4, 360), (81.6, 384), (79.4, 398, "c"), (77.6, 380), (75.6, 360), (74.6, 344)],
    # Kneecap.
    [(79.6, 315.6), (86, 315), (88.6, 321), (84, 329), (78.8, 324)],
]

# ---- Back ----------------------------------------------------------------------------------

BACK = {
    "upper_traps": [
        [(98.4, 61), (93.2, 67), (89, 75), (78, 80.6), (63.6, 86.8, "c"), (70, 90.2), (80, 93.2), (90.4, 95), (98.4, 96.2, "c")],
    ],
    "mid_back": [
        # Lower trapezius, the kite down the spine.
        [(98.4, 98.8), (89, 97.6), (78.4, 96.4), (69.4, 97.4, "c"), (77.4, 105.4), (85.4, 117), (91.4, 132), (98.4, 148, "c")],
        # Over the shoulder blade: infraspinatus and teres.
        [(68.2, 101), (75.4, 106.6), (81.6, 114.6), (84.4, 123.4, "c"), (77, 126.2), (69.4, 123.4), (65.4, 113)],
    ],
    "side_delts": [
        [(57, 89.4), (50.6, 94), (45.6, 102.6), (42.8, 112), (42.2, 120), (44.8, 127.4, "c"), (46.8, 117), (49.8, 106), (54.2, 96)],
    ],
    "rear_delts": [
        [(60.6, 88.4), (66.4, 92), (67.6, 96.6, "c"), (63.6, 104.6), (56.8, 116), (48.4, 128, "c"), (49.4, 117), (52.4, 106), (56.4, 97.4)],
    ],
    "triceps": [
        # Lateral head, outside.
        [(47.6, 131.6), (42, 134.6), (40.2, 142), (40.8, 149.6), (44, 154.4, "c"), (47.6, 147), (49.8, 138)],
        # Long head, inside.
        [(59.4, 120.6), (58.6, 133), (56, 145), (52.6, 152.4, "c"), (49.4, 151), (50.6, 141), (53, 131.6), (56, 124.4)],
    ],
    "forearms": FRONT["forearms"],
    "lats": [
        [(64.4, 121.4, "c"), (69.6, 125.2), (76.4, 129), (83.4, 130.8), (87.6, 136.4, "c"), (89.2, 147), (89.4, 160), (88.2, 172), (85.6, 184.6, "c"), (78.4, 180.4), (72.8, 172.6), (69.8, 162), (68.2, 149), (66.4, 135)],
    ],
    "lower_back": [
        [(98.4, 151.6), (93.6, 149.6), (91.4, 160), (90.8, 178), (91.4, 194), (94, 206), (98.4, 211, "c")],
    ],
    "abductors": [
        [(67.2, 195.8), (75.4, 193.6), (86.6, 196.4), (81, 202.4), (73.2, 210.8), (67, 218.6, "c"), (64.8, 206.4)],
    ],
    "glutes": [
        [(98.4, 207.6), (88.6, 202.8), (79.6, 206.4), (72.4, 216), (68.4, 230.6), (73.4, 242.6), (85.6, 247.6), (98.4, 244.6, "c")],
    ],
    "hamstrings": [
        # Biceps femoris, outside.
        [(66.4, 249.4), (64.4, 263), (66, 283), (70, 302), (74.6, 314.6, "c"), (77.2, 298), (78.4, 276), (77.4, 257), (73.4, 250.6)],
        # Semitendinosus and semimembranosus, inside.
        [(80.6, 251.4), (88.6, 251.2), (91.2, 262), (91.4, 280), (89.4, 298), (85.6, 313, "c"), (82.6, 296), (81.2, 274)],
    ],
    "adductors": [
        [(97.6, 249.6, "c"), (96.8, 262), (95, 275), (93.6, 285.6, "c"), (92.8, 270), (92.4, 257), (93.6, 250.4)],
    ],
    "calves": [
        # Gastrocnemius, outer head.
        [(71.2, 327.6), (69.4, 341), (70.4, 357), (74.4, 372), (77.6, 377.4, "c"), (79.8, 360), (80.6, 340), (79.4, 328.4)],
        # Gastrocnemius, inner head.
        [(82.8, 325.6), (90.6, 324.6), (93, 338), (92.6, 354), (89.6, 368), (84.4, 380.4, "c"), (82.4, 360), (82, 338)],
        # Soleus, either side below them.
        [(71.4, 370.6), (75.8, 380.4), (79.6, 386), (80.2, 398.4, "c"), (76.6, 392), (73.4, 382)],
        [(91.4, 368.6), (90.4, 382), (87.4, 394), (82.6, 401.6, "c"), (83.2, 390), (86.8, 383.6)],
    ],
}

BACK_NEUTRAL = [
    # The back of the knee, between the hamstrings' tendons.
    [(79.4, 317), (84, 316.6), (84.6, 323.6, "c"), (79.6, 323.8, "c")],
]


def _view(muscles: dict, neutral: list) -> dict:
    return {
        "muscles": {key: [p for shape in shapes for p in _pair(shape)] for key, shapes in muscles.items()},
        "neutral": [p for shape in neutral for p in _pair(shape)],
    }


def build() -> dict:
    return {
        "width": WIDTH,
        "height": HEIGHT,
        "outline": _silhouette(OUTLINE),
        "front": _view(FRONT, FRONT_NEUTRAL),
        "back": _view(BACK, BACK_NEUTRAL),
    }


def _dart(figure: dict) -> str:
    def view(name: str, v: dict) -> str:
        muscles = "\n".join(
            f"    '{key}': [\n" + "".join(f"      '{p}',\n" for p in paths) + "    ],"
            for key, paths in v["muscles"].items()
        )
        neutral = "".join(f"    '{p}',\n" for p in v["neutral"])
        return (
            f"const bodyMap{name} = BodyMapView(\n"
            f"  muscles: {{\n{muscles}\n  }},\n"
            f"  neutral: [\n{neutral}  ],\n"
            ");\n"
        )

    return (
        "// Generated by tool/body_map.py from the figure designed there. Do not edit.\n"
        "// The web draws the same paths, from web/src/features/train/body-map.json.\n\n"
        "/// One side of the figure: SVG paths for each muscle key, and the muscles that\n"
        "/// have no key and are never shaded.\n"
        "class BodyMapView {\n"
        "  const BodyMapView({required this.muscles, required this.neutral});\n\n"
        "  final Map<String, List<String>> muscles;\n"
        "  final List<String> neutral;\n"
        "}\n\n"
        f"const double bodyMapWidth = {figure['width']};\n"
        f"const double bodyMapHeight = {figure['height']};\n\n"
        f"const bodyMapOutline =\n    '{figure['outline']}';\n\n"
        + view("Front", figure["front"])
        + "\n"
        + view("Back", figure["back"])
    )


def main() -> None:
    figure = build()
    WEB_JSON.write_text(json.dumps(figure, indent=2) + "\n")
    DART.write_text(_dart(figure))
    try:
        subprocess.run(["dart", "format", str(DART)], check=True, capture_output=True)
    except (OSError, subprocess.CalledProcessError):
        print("dart format didn't run; run it on", DART.relative_to(ROOT))
    print("Wrote", WEB_JSON.relative_to(ROOT), "and", DART.relative_to(ROOT))


if __name__ == "__main__":
    main()
