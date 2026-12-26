"""Regression for Gin z-fighting in static and assembled Minecraft model quads."""
import itertools
import json
import math
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
MODELS = ROOT / "common/src/main/resources/assets/createhorsepower/models/block/horse_gin"
EPS = 1e-7
FACINGS = {"west": (0, 0), "east": (0, 1), "down": (1, 0), "up": (1, 1),
           "north": (2, 0), "south": (2, 1)}


def rotate(point, axis, degrees):
    x, y, z = point
    c, s = math.cos(math.radians(degrees)), math.sin(math.radians(degrees))
    if axis == "x":
        return x, c * y - s * z, s * y + c * z
    if axis == "y":
        return c * x + s * z, y, -s * x + c * z
    return c * x - s * y, s * x + c * y, z


def add(a, b):
    return tuple(x + y for x, y in zip(a, b))


def subtract(a, b):
    return tuple(x - y for x, y in zip(a, b))


def dot(a, b):
    return sum(x * y for x, y in zip(a, b))


def faces(model, offset=(0, 0, 0), angle=0, label="", brace=False, direct=False):
    """Baked element faces, including element rotation and Assembly.part transforms."""
    data = json.loads((MODELS / (model + ".json")).read_text(encoding="utf-8"))
    for index, element in enumerate(data["elements"]):
        lo, hi = element["from"], element["to"]
        for facing in element["faces"]:
            axis, side = FACINGS[facing]
            corners = []
            others = [k for k in range(3) if k != axis]
            for ends in ((0, 0), (1, 0), (1, 1), (0, 1)):
                point = list(lo)
                point[axis] = (lo, hi)[side][axis]
                for k, end in zip(others, ends):
                    point[k] = (lo, hi)[end][k]
                corners.append(tuple(point))
            normal = [0, 0, 0]
            normal[axis] = 2 * side - 1
            normal = tuple(normal)
            if "rotation" in element:
                spec = element["rotation"]
                origin = tuple(spec["origin"])
                # The inventory model uses unscaled rotations.
                assert not spec.get("rescale", False)
                corners = [add(rotate(subtract(p, origin), spec["axis"], spec["angle"]), origin)
                           for p in corners]
                normal = rotate(normal, spec["axis"], spec["angle"])
            if not direct:
                corners = [add(subtract(p, (8, 0, 8)), offset) for p in corners]
                if brace:
                    corners = [add(rotate(p, "z", 45), (4, 28, 0)) for p in corners]
                    normal = rotate(normal, "z", 45)
                corners = [rotate(p, "y", angle) for p in corners]
                normal = rotate(normal, "y", angle)
            yield f"{label or model}/{index + 1}/{facing}", normal, corners


def signed_area(polygon):
    return (sum(a[0] * b[1] - a[1] * b[0]
                for a, b in zip(polygon, polygon[1:] + polygon[:1])) / 2
            if len(polygon) > 2 else 0.0)


def counterclockwise(polygon):
    return polygon if signed_area(polygon) >= 0 else list(reversed(polygon))


def side_of(a, b, c):
    return (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])


def line_intersection(a, b, c, d):
    u, v = side_of(c, d, a), side_of(c, d, b)
    t = u / (u - v)
    return a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t


def overlap_area(subject, clipping):
    """Sutherland-Hodgman convex polygon clipping on the face plane."""
    subject, clipping = counterclockwise(subject), counterclockwise(clipping)
    for c, d in zip(clipping, clipping[1:] + clipping[:1]):
        incoming, subject = subject, []
        if not incoming:
            break
        prev = incoming[-1]
        prev_inside = side_of(c, d, prev) >= -EPS
        for current in incoming:
            inside = side_of(c, d, current) >= -EPS
            if inside != prev_inside:
                subject.append(line_intersection(prev, current, c, d))
            if inside:
                subject.append(current)
            prev, prev_inside = current, inside
    return abs(signed_area(subject))


def overlaps(quads):
    """Same-facing coplanar positive-area intersections, not shared edges or seams."""
    for (a, normal, p), (b, other, q) in itertools.combinations(quads, 2):
        if abs(dot(normal, other) - 1) > EPS or abs(dot(normal, subtract(p[0], q[0]))) > EPS:
            continue
        drop = max(range(3), key=lambda i: abs(normal[i]))
        pp = [tuple(v for i, v in enumerate(k) if i != drop) for k in p]
        qq = [tuple(v for i, v in enumerate(k) if i != drop) for k in q]
        if any(max(v[i] for v in pp) < min(v[i] for v in qq) + EPS
               or max(v[i] for v in qq) < min(v[i] for v in pp) + EPS for i in range(2)):
            continue
        area = overlap_area(pp, qq)
        if area > EPS:
            yield a, b, round(area, 4)


def assembly(radius):
    """Static phase of HorseCrankRender's repeated Gin pieces (excluding moving traces)."""
    yield from faces("block")
    yield from faces("inner")
    yield from faces("drum")
    yield from faces("mast", (0, 28, 0))
    yield from faces("cap", (0, 60, 0))
    for i in range(8):
        yield from faces("rim", (0, 14 + (i % 2) * .125, 0), -45 * i, f"rim{i}")
    for i in range(4):
        angle = -90 * i
        yield from faces("rim_clip", (0, 14, 0), angle, f"clip{i}")
        x, length = 6, radius - 9
        while length:
            n = min(16, 2 ** (length.bit_length() - 1))
            yield from faces(f"beam_{n}", (x, 50, 0), angle, f"beam{i}-{x}")
            x, length = x + n, length - n
        yield from faces("band", (7, 50, 0), angle, f"band{i}")
        yield from faces("tip", (radius, 50, 0), angle, f"tip{i}")
        yield from faces("yoke", (radius, 47, 0), angle, f"yoke{i}")
        for x in (0, 16):
            yield from faces("brace", (x, 0, 0), angle, f"brace{i}-{x}", brace=True)


class GinModelGeometryTest(unittest.TestCase):
    def test_overlap_detector_controls(self):
        a = ("a", (0, 1, 0), [(0, 0, 0), (1, 0, 0), (1, 0, 1), (0, 0, 1)])
        b = ("b", (0, 1, 0), [(.5, 0, 0), (1.5, 0, 0), (1.5, 0, 1), (.5, 0, 1)])
        c = ("c", (0, 1, 0), [(1, 0, 0), (2, 0, 0), (2, 0, 1), (1, 0, 1)])
        self.assertEqual(list(overlaps([a, b])), [("a", "b", .5)])
        self.assertEqual(list(overlaps([a, c])), [])

    def test_all_gin_models(self):
        for path in MODELS.glob("*.json"):
            with self.subTest(model=path.stem):
                if path.stem == "structure":
                    # The occupied cells reserve the real base, but only the
                    # controller renders the authored geometry. A proxy must
                    # not add another set of visible faces.
                    proxy = json.loads(path.read_text())
                    self.assertFalse(proxy.get("elements", []))
                    self.assertEqual(proxy.get("parent"), "minecraft:block/block")
                else:
                    self.assertEqual(list(overlaps(list(faces(path.stem, direct=True)))), [])

    def test_composed_gin_at_supported_radii(self):
        # Keep the fixture tied to the actual repeated part placement.
        renderer = (ROOT / "common/src/main/java/net/steampn/createhorsepower/blocks/horse_crank/HorseCrankRender.java").read_text()
        for call in ("model.part(RIM, 0, 14 + (i % 2) * .125, 0);",
                     "span(BEAMS, radius - 9, 6, 50);", "part(BAND, 7, 50, 0);",
                     "model.part(RIM_CLIP, 0, 14, 0);", "part(TIP, radius, 50, 0);",
                     "model.part(YOKE, radius, 47, 0);", "model.part(DRUM, 0, 0, 0);"):
            self.assertIn(call, renderer)
        # 3..6 blocks, every integer pixel span.
        for radius in range(48, 97):
            with self.subTest(radius=radius):
                self.assertEqual(list(overlaps(list(assembly(radius)))), [])


if __name__ == "__main__":
    unittest.main()

