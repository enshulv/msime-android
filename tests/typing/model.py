import functools
import math
import random
from dataclasses import dataclass, field

import geometry


@dataclass(frozen=True)
class Pace:
    miss: float
    errors: float
    interval_ms: float
    hold_ms: float
    overlap: float
    slide: float
    ghost: float


@dataclass(frozen=True)
class Contact:
    diameter_mm: float
    spread: float
    extra: float


PACES = {
    "稳": Pace(0.4, 0.4, 250, 75, 0.05, 0.01, 0.7),
    "平常": Pace(1.0, 1.0, 180, 70, 0.12, 0.02, 1.0),
    "赶": Pace(2.0, 1.6, 140, 65, 0.25, 0.04, 1.5),
}
CONTACTS = {"small": Contact(7.0, 0.92, 0.6), "medium": Contact(9.0, 1.0, 1.0), "large": Contact(11.0, 1.15, 1.8)}
POSTURES = {
    "两拇指": ("two", False), "两拇指侧指": ("two", True),
    "右手单拇指": ("right", False), "右手单拇指侧指": ("right", True),
    "左手单拇指": ("left", False), "左手单拇指侧指": ("left", True),
    "另一手食指": ("index", False),
}
OUT_OF_KEY = {"two": (0.1069, 0.074), "right": (0.0659, 0.037), "left": (0.0659, 0.037), "index": (0.0792, 0.058)}
NOISE = ("scatter", "neighbor", "omit", "extra", "swap", "ghost_pad", "ghost_palm", "ghost_thumb", "ghost_brush",
         "slide", "overlap")
NATURAL = dict.fromkeys(NOISE, 1.0) | {"neighbor": 0.0}
QUIET = dict.fromkeys(NOISE, 0.0)
NEIGHBOR_SHARE, EXTRA_SHARE, OMIT_SHARE, SWAP_SHARE = 0.02, 0.0097, 0.0094, 0.0008
SIDES = {"N": (0, -1), "NE": (1, -1), "E": (1, 0), "SE": (1, 1), "S": (0, 1), "SW": (-1, 1), "W": (-1, 0),
         "NW": (-1, -1)}
LEAN_MM, DROP_MM, DROP_SD_MM = 0.32, 0.78, 0.29
CONTACT_SHIFT = (0.1, 0.2)
SIDE_SPREAD, SIDE_SHIFT_MM = 1.38, 0.8
THUMB_BASE_OUTSIDE_MM, THUMB_BASE_BELOW_MM = 6.0, 11.32
CALIBRATION_DRAWS = 6000


def noise(items, base=NATURAL):
    chosen = dict(base)
    for item in items:
        name, _, value = item.partition("=")
        if name != "all" and name not in NOISE:
            raise ValueError(f"没有这类注入：{name}（可选 {', '.join(NOISE)}、all）")
        try:
            strength = float(value)
        except ValueError:
            raise ValueError(f"{name} 的强度要是数字：{value!r}") from None
        if not 0 <= strength < math.inf:
            raise ValueError(f"{name} 的强度不能小于 0：{value}")
        chosen.update(dict.fromkeys(NOISE if name == "all" else (name,), strength))
    return chosen


class Board:
    def __init__(self, keys, screen, bottom, reach):
        self.keys, self.screen, self.bottom = keys, screen, bottom
        self.centers = {name: geometry.center(rect) for name, rect in keys.items()}
        self.typing = {name: rect for name, rect in keys.items() if not name.startswith("cand")}
        self.candidates = {name: rect for name, rect in keys.items() if name.startswith("cand")}
        self.top = min(rect[1] for rect in self.typing.values())
        self.near = {name: [other for other in self.typing if other != name
                            and abs(self.centers[other][0] - x) <= reach[0]
                            and abs(self.centers[other][1] - y) <= reach[1]]
                     for name, (x, y) in self.centers.items()}

    def targets(self, name):
        return self.centers[name]

    def landed(self, x, y):
        inside = self.candidates if y < self.top - 1 else self.typing
        for name, (left, above, right, below) in inside.items():
            if left <= x <= right and above <= y <= below:
                return name
        return geometry.hit(inside, x, y)


def board(geo, layout, phone="reference", height=1.0, scroll=0):
    keys = geo.keys(layout, phone, height, scroll)
    keys.update(geo.candidates(keys, phone))
    return Board(keys, geo.width(phone), geo.phone(phone)["bottom_mm"], (1.05 * geo.pitch[0], 1.05 * geo.pitch[1]))


@dataclass
class Context:
    grip: str
    side: bool
    pace: Pace
    contact: Contact
    noise: dict
    pitch: tuple
    k: float
    looseness: float
    lean: float
    drop: float
    board: Board = None
    jitter_mm: float = 0.0
    slide_factor: float = 1.0
    bias: tuple = (0.0, 0.0)
    key_bias: object = None
    extra_targets: object = None
    mean_interval: float = field(init=False)

    def __post_init__(self):
        self.mean_interval = self.pace.interval_ms * (1.0 if self.grip == "two" else 1.43)


def box_miss(spread, offset, pitch):
    def inside(sd, shift, half):
        def cdf(value):
            return 0.5 * (1 + math.erf(value / (sd * math.sqrt(2))))
        return cdf(half - shift) - cdf(-half - shift)
    return 1 - inside(spread[0], offset[0], pitch[0] / 2) * inside(spread[1], offset[1], pitch[1] / 2)


def finger_spread(pitch):
    return math.sqrt(0.0073 * pitch[0] ** 2 + 1.35), math.sqrt(0.0113 * pitch[1] ** 2 + 1.18)


@functools.lru_cache(maxsize=4096)
def widening(share, pitch):
    sigma = finger_spread(pitch)
    low, high = 0.2, 6.0
    for _ in range(40):
        middle = (low + high) / 2
        if box_miss((sigma[0] * middle, sigma[1] * middle), (LEAN_MM, DROP_MM), pitch) < share:
            low = middle
        else:
            high = middle
    return low


def person_looseness(rng, grip, pace, pitch):
    base, deviation = OUT_OF_KEY[grip]
    mean = base * pace.miss
    variance = math.log(1 + (deviation / base) ** 2)
    share = min(0.6, max(0.005, rng.lognormvariate(math.log(mean) - variance / 2, math.sqrt(variance))))
    return widening(round(share, 4), pitch) / widening(round(mean, 4), pitch)


def press_interval(rng, ctx):
    return ctx.mean_interval * math.exp(rng.gauss(-0.06, 0.35))


def speed_factor(ctx, interval):
    return min(1.25, max(0.85, (ctx.mean_interval / interval) ** 0.3))


def thumb_hand(rng, grip, x, screen):
    if grip != "two":
        return grip
    hand = "left" if x < screen / 2 else "right"
    if abs(x - screen / 2) < 10 and rng.random() < 0.15:
        hand = "right" if hand == "left" else "left"
    return hand


def displacement(ctx, spot, hand, z, speed=1.0):
    cx, cy = spot
    screen, bottom = ctx.board.screen, ctx.board.bottom
    ax = -THUMB_BASE_OUTSIDE_MM if hand == "left" else screen + THUMB_BASE_OUTSIDE_MM
    ay = bottom + THUMB_BASE_BELOW_MM
    reach = math.hypot(ax - cx, ay - cy)
    ux, uy = (ax - cx) / reach, (ay - cy) / reach
    spread_factor, pull = 1.0, 0.0
    if ctx.grip != "index":
        weak = 0.5 if ctx.grip == "two" else 1.0
        spread_factor = 1 + weak * 0.5 * ((reach - 45) / 30) ** 2
        pull = weak * (0.04 * (reach - 45) if reach > 45 else -0.02 * (45 - reach))
    k = ctx.k * ctx.looseness * ctx.contact.spread * speed * spread_factor
    sigma = finger_spread(ctx.pitch)
    ex, ey = z[0] * sigma[0] * k, z[1] * sigma[1] * k
    outward = {"left": -1, "right": 1, "index": 1}[hand if ctx.grip == "two" else ctx.grip]
    wider = ctx.contact.diameter_mm - CONTACTS["medium"].diameter_mm
    mx = ctx.lean + outward * LEAN_MM + pull * ux + outward * wider * CONTACT_SHIFT[0]
    my = ctx.drop + pull * uy + wider * CONTACT_SHIFT[1]
    if ctx.side:
        along, across = ex * ux + ey * uy, -ex * uy + ey * ux
        variance = (sigma[0] * k) ** 2 + (sigma[1] * k) ** 2
        total = variance + mx * mx + my * my
        mx += SIDE_SHIFT_MM * ux
        my += SIDE_SHIFT_MM * uy
        grow = math.sqrt(max(variance, SIDE_SPREAD ** 2 * total - mx * mx - my * my) / variance)
        along *= grow * 1.13
        across *= grow / 1.13
        ex, ey = along * ux - across * uy, along * uy + across * ux
    return mx + ex, my + ey, (ux, uy), reach


@functools.lru_cache(maxsize=None)
def calibrate(geo, grip, pace_name, letters):
    rng = random.Random(f"calibrate/{grip}/{pace_name}")
    pace, pitch = PACES[pace_name], geo.pitch
    ctx = Context(grip, False, pace, CONTACTS["medium"], NATURAL, pitch, 1.0, 1.0, 0.0, 0.0,
                  board=board(geo, "qwerty"))
    draws = []
    for index in range(CALIBRATION_DRAWS):
        spot = ctx.board.targets(letters[index % len(letters)])
        draws.append((spot, thumb_hand(rng, grip, spot[0], ctx.board.screen),
                      (rng.gauss(0, 1), rng.gauss(0, 1)), speed_factor(ctx, press_interval(rng, ctx)),
                      person_looseness(rng, grip, pace, pitch),
                      rng.gauss(0, LEAN_MM), rng.gauss(DROP_MM, DROP_SD_MM)))
    target = OUT_OF_KEY[grip][0] * pace.miss
    low, high = 0.05, 6.0
    for _ in range(18):
        ctx.k = (low + high) / 2
        out = 0
        for spot, hand, z, speed, ctx.looseness, ctx.lean, ctx.drop in draws:
            dx, dy, *_ = displacement(ctx, spot, hand, z, speed)
            out += abs(dx) > pitch[0] / 2 or abs(dy) > pitch[1] / 2
        low, high = (ctx.k, high) if out / len(draws) < target else (low, ctx.k)
    return (low + high) / 2


def context(rng, geo, posture, pace_name, letters, chosen=NATURAL, contact="medium", **extra):
    grip, side = POSTURES[posture] if posture in POSTURES else (posture, False)
    pace = PACES[pace_name]
    return Context(grip, side, pace, CONTACTS[contact], chosen, geo.pitch, calibrate(geo, grip, pace_name, letters),
                   person_looseness(rng, grip, pace, geo.pitch), rng.gauss(0, LEAN_MM),
                   rng.gauss(DROP_MM, DROP_SD_MM), **extra)


def press(rng, ctx, key, interval, following=None):
    spot = ctx.board.targets(key)
    hand = thumb_hand(rng, ctx.grip, spot[0], ctx.board.screen)
    dx, dy, toward_thumb, reach = displacement(ctx, spot, hand, (rng.gauss(0, 1), rng.gauss(0, 1)),
                                               speed_factor(ctx, interval))
    scatter = ctx.noise["scatter"]
    own = ctx.key_bias(key) if ctx.key_bias else (0.0, 0.0)
    dx = (dx + ctx.bias[0] + own[0] + rng.gauss(0, 1) * ctx.jitter_mm) * scatter
    dy = (dy + ctx.bias[1] + own[1] + rng.gauss(0, 1) * ctx.jitter_mm) * scatter
    dx = min(ctx.board.screen - 0.3, max(0.3, spot[0] + dx)) - spot[0]
    travel = rng.gammavariate(2, (1.28 if ctx.side else 0.68) / 2) * min(1.0, scatter)
    angle = rng.uniform(0, 2 * math.pi)
    slid = False
    chance = rng.random()
    if following and following != key and chance < ctx.pace.slide * ctx.noise["slide"] * ctx.slide_factor:
        to = ctx.board.targets(following)
        angle = math.atan2(to[1] - spot[1], to[0] - spot[0]) + rng.gauss(0, 0.3)
        travel, slid = rng.uniform(2, 5), True
    size = ctx.contact.diameter_mm / CONTACTS["medium"].diameter_mm
    if ctx.side:
        major, minor = max(8.0, rng.gauss(12, 1.5)), max(5.0, rng.gauss(8, 1))
    else:
        major, minor = max(4.0, rng.gauss(7, 1)), max(3.5, rng.gauss(6, 0.8))
    return dict(key=key, mm=[dx, dy], up=[dx + travel * math.cos(angle), dy + travel * math.sin(angle)],
                hold=max(30, rng.gauss(ctx.pace.hold_ms, 18)), major=major * size, minor=minor * size,
                orient=math.degrees(math.atan2(toward_thumb[1], toward_thumb[0])) % 180, injected=None,
                hand=hand, reach=reach, toward=toward_thumb, slid=slid)


def chances(share, weights):
    total = sum(weights)
    return [share * len(weights) * weight / total for weight in weights] if total else []


def aim_at_neighbor(rng, ctx, stroke):
    spot = ctx.board.targets(stroke["key"])
    rect = ctx.board.keys[stroke["key"]]
    half = ((rect[2] - rect[0]) / 2, (rect[3] - rect[1]) / 2)
    margin = rng.uniform(0.6, 1.4)
    found = []
    for side, (sx, sy) in SIDES.items():
        dx, dy = sx * (half[0] + margin), sy * (half[1] + margin)
        if ctx.board.landed(spot[0] + dx, spot[1] + dy) != stroke["key"]:
            found.append((side, dx, dy))
    if found:
        side, dx, dy = rng.choice(found)
        stroke["up"] = [stroke["up"][0] - stroke["mm"][0] + dx, stroke["up"][1] - stroke["mm"][1] + dy]
        stroke["mm"], stroke["injected"] = [dx, dy], f"neighbor:{side}"
    return bool(found)


def neighbors(ctx, key):
    near = ctx.board.near[key]
    return [name for name in near if name in ctx.extra_targets] if ctx.extra_targets else near


def position(ctx, stroke):
    spot = ctx.board.targets(stroke["key"])
    return spot[0] + stroke["mm"][0], spot[1] + stroke["mm"][1]


def gesture(rng, stroke, kind, travel):
    if kind == "long_press":
        stroke["hold"] = rng.uniform(380, 550)
    else:
        distance = rng.uniform(5, 8) if kind == "swipe_down" else -travel
        stroke["up"] = [stroke["up"][0], stroke["mm"][1] + distance]
    stroke["gesture"], stroke["slid"] = kind, False


def timeline(rng, ctx, sequence, errors, gestures):
    strokes, previous = [], None
    for index, key in enumerate(sequence):
        interval = press_interval(rng, ctx)
        stroke = press(rng, ctx, key, interval, sequence[index + 1] if index + 1 < len(sequence) else None)
        stroke["at"] = 0.0
        if index in gestures:
            gesture(rng, stroke, *gestures[index])
        if previous:
            if key == previous["key"]:
                factor = 0.67 if ctx.grip == "two" else 0.48
            else:
                factor = (0.91 if stroke["hand"] != previous["hand"] else 1.09) if ctx.grip == "two" else 1.0
            end = previous["at"] + previous["hold"]
            alternating = ctx.grip == "two" and stroke["hand"] != previous["hand"]
            if alternating and rng.random() < ctx.pace.overlap * ctx.noise["overlap"]:
                stroke["at"] = max(previous["at"] + 15, end - rng.uniform(10, 45))
                errors.append("overlap")
            else:
                stroke["at"] = max(previous["at"] + interval * factor, end + 15)
        if stroke["slid"]:
            errors.append("slide")
        strokes.append(stroke)
        previous = stroke
    return strokes


def swap(rng, ctx, strokes, errors):
    half = ctx.board.screen / 2 - 0.1 * ctx.pitch[0]
    sides = [ctx.board.targets(s["key"])[0] < half for s in strokes]
    eligible = [i for i in range(len(strokes) - 1)
                if strokes[i]["key"] != strokes[i + 1]["key"] and sides[i] != sides[i + 1]]
    if not eligible:
        return
    chance = SWAP_SHARE * ctx.pace.errors * ctx.noise["swap"] * len(strokes) / len(eligible)
    done = -1
    for i in eligible:
        if rng.random() < chance and i > done:
            first, second = strokes[i], strokes[i + 1]
            first["at"], second["at"] = second["at"], first["at"]
            strokes[i], strokes[i + 1] = second, first
            first["injected"] = second["injected"] = "swap"
            errors.append("swap")
            done = i + 1


def omit(rng, ctx, strokes, errors):
    weights = []
    for i, stroke in enumerate(strokes):
        before = strokes[i - 1] if i else None
        weights.append(1 + (2 * (before["key"] == stroke["key"])
                            + 2 * (stroke["at"] - before["at"] < 0.7 * ctx.mean_interval)
                            + 0.5 * (before["hand"] == stroke["hand"]) if before else 0))
    kept = []
    for stroke, chance in zip(strokes, chances(OMIT_SHARE * ctx.pace.errors * ctx.noise["omit"], weights)):
        if stroke["injected"] or rng.random() >= chance:
            kept.append(stroke)
        else:
            errors.append("omit")
    return kept


def neighbor(rng, ctx, strokes, errors):
    for stroke in strokes:
        if not stroke["injected"] and rng.random() < NEIGHBOR_SHARE * ctx.noise["neighbor"]:
            if aim_at_neighbor(rng, ctx, stroke):
                errors.append("neighbor")


def extra(rng, ctx, strokes, errors):
    pressed = []
    for stroke in strokes:
        x, y = position(ctx, stroke)
        near = neighbors(ctx, stroke["key"])
        other = min(near, key=lambda n: geometry.distance(ctx.board.keys[n], x, y), default=None)
        edge = other is not None and geometry.distance(ctx.board.keys[other], x, y) < 1.2
        pressed.append((x, y, other if edge else None))
    weights = [1 + 3 * (other is not None) for *_, other in pressed]
    share = EXTRA_SHARE * ctx.pace.errors * ctx.contact.extra * ctx.noise["extra"]
    played = []
    for i, (stroke, (x, y, other), chance) in enumerate(zip(strokes, pressed, chances(share, weights))):
        played.append(stroke)
        if stroke["injected"] or rng.random() >= chance:
            continue
        if other and rng.random() < 0.75:
            key, rect = other, ctx.board.keys[other]
            px = min(max(x, rect[0] + 0.3), rect[2] - 0.3)
            py = min(max(y, rect[1] + 0.3), rect[3] - 0.3)
            at = stroke["at"] + rng.uniform(1, 25)
        else:
            key = stroke["key"]
            px, py = x + rng.gauss(0, 0.5) * ctx.noise["scatter"], y + rng.gauss(0, 0.5) * ctx.noise["scatter"]
            at = stroke["at"] + stroke["hold"] + rng.uniform(15, 60)
        if i + 1 < len(strokes):
            at = min(at, strokes[i + 1]["at"] - 1)
        spot = ctx.board.targets(key)
        offset = [px - spot[0], py - spot[1]]
        bounced = {name: value for name, value in stroke.items() if name != "gesture"}
        played.append(dict(bounced, key=key, at=at, hold=max(20, rng.gauss(40, 10)), mm=offset, up=list(offset),
                           injected="extra", slid=False))
        errors.append("extra")
    return played


def ghosts_of(rng, ctx, strokes):
    top, screen = ctx.board.top, ctx.board.screen
    found = []

    def happens(kind, share):
        return rng.random() < share * ctx.pace.ghost * ctx.noise[kind]

    for index, stroke in enumerate(strokes):
        spot = ctx.board.targets(stroke["key"])
        x, y = spot[0] + stroke["mm"][0], spot[1] + stroke["mm"][1]
        u = stroke["toward"]
        far = min(1.0, max(0.0, (stroke["reach"] - 45) / 30))
        kinds = []
        if happens("ghost_pad", 0.008 if ctx.side else 0.001):
            r = rng.uniform(7, 10)
            kinds.append(("ghost_pad", x + u[0] * r, y + u[1] * r, rng.uniform(0, 30), rng.uniform(40, 120), True))
        if ctx.grip in ("right", "left") and happens("ghost_palm", 0.003 + 0.01 * far):
            edge = rng.uniform(0.3, 4)
            kinds.append(("ghost_palm", screen - edge if ctx.grip == "right" else edge,
                          rng.uniform(top + 10, top + 45), rng.uniform(-60, 40), rng.uniform(80, 300), False))
        if ctx.grip == "two" and happens("ghost_thumb", 0.006 if ctx.side else 0.003):
            gx = rng.uniform(screen * 0.6, screen - 1) if stroke["hand"] == "left" else rng.uniform(1, screen * 0.4)
            kinds.append(("ghost_thumb", gx, rng.uniform(top + 2, top + 36), rng.uniform(-50, 30),
                          rng.uniform(30, 90), False))
        if happens("ghost_brush", 0.005 if ctx.side else 0.002):
            a, r = rng.uniform(0, 2 * math.pi), rng.uniform(3, 7)
            kinds.append(("ghost_brush", spot[0] + stroke["up"][0] + r * math.cos(a),
                          spot[1] + stroke["up"][1] + r * math.sin(a), stroke["hold"] + rng.uniform(0, 30),
                          rng.uniform(10, 30), True))
        for kind, gx, gy, delay, hold, anchored in kinds:
            gx = min(screen - 0.3, max(0.3, gx))
            found.append(dict(kind=kind, of=index, at=max(0.0, stroke["at"] + delay), hold=hold,
                              anchor=dict(key=stroke["key"], mm=[gx - spot[0], gy - spot[1]]) if anchored else None,
                              screen=[gx, gy], major=rng.uniform(5, 14), minor=rng.uniform(3.5, 8),
                              orient=stroke["orient"]))
    return found


def typed(rng, ctx, sequence, gestures=None):
    errors = []
    strokes = timeline(rng, ctx, sequence, errors, gestures or {})
    swap(rng, ctx, strokes, errors)
    strokes = omit(rng, ctx, strokes, errors)
    neighbor(rng, ctx, strokes, errors)
    strokes = extra(rng, ctx, strokes, errors)
    return strokes, ghosts_of(rng, ctx, strokes), errors


def finish(ctx, strokes, ghosts):
    for stroke in strokes:
        spot = ctx.board.targets(stroke["key"])
        stroke["hit"] = ctx.board.landed(spot[0] + stroke["mm"][0], spot[1] + stroke["mm"][1])
        stroke["up_hit"] = ctx.board.landed(spot[0] + stroke["up"][0], spot[1] + stroke["up"][1])
        for name in ("hand", "reach", "toward", "slid"):
            stroke.pop(name)
    for ghost in ghosts:
        ghost["hits"] = ctx.board.landed(*ghost["screen"])


def is_letter(name):
    return len(name) == 1 and "a" <= name <= "z"


def engine_case(geo, keys, strokes, ghosts, errors):
    touches, device_only = [], False
    for stroke in strokes:
        device_only |= not is_letter(stroke["hit"])
        if is_letter(stroke["key"]):
            touches.append((stroke["at"], stroke["key"], stroke["mm"], stroke["up"], stroke["hold"],
                            stroke["injected"] and stroke["injected"].split(":")[0]))
        else:
            device_only = True
    ghosted = 0
    for ghost in ghosts:
        if is_letter(ghost["hits"]):
            spot = geometry.center(keys[ghost["hits"]])
            offset = [ghost["screen"][0] - spot[0], ghost["screen"][1] - spot[1]]
            touches.append((ghost["at"], ghost["hits"], offset, offset, ghost["hold"], "ghost"))
            ghosted += 1
        else:
            device_only = True
    touches.sort(key=lambda touch: touch[0])
    flat = []
    for index, (at, key, offset, up, hold, injected) in enumerate(touches):
        following = touches[index + 1][0] if index + 1 < len(touches) else at + hold + 100
        move = up[0] - offset[0], up[1] - offset[1]
        flat.append(dict(key=key, dx=round(offset[0] / geo.pitch[0], 3), dy=round(offset[1] / geo.pitch[1], 3),
                         hold=round(hold), gap=round(following - at - hold),
                         drift=round(math.hypot(*move) * 160 / 25.4, 1),
                         angle=round(math.degrees(math.atan2(move[1], move[0])) % 360), injected=injected))
    kinds = [e for e in errors if e in ("extra", "omit", "swap", "neighbor")] + ["ghost"] * ghosted
    return flat, kinds, device_only


def rounded(value):
    if isinstance(value, float):
        return round(value, 2)
    if isinstance(value, (list, tuple)):
        return [rounded(item) for item in value]
    if isinstance(value, dict):
        return {key: rounded(item) for key, item in value.items()}
    return value
