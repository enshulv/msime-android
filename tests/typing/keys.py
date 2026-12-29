import math

ROWS = (("qwertyuiop", 0.0), ("asdfghjkl", 0.5), ("zxcvbnm", 1.5))
CENTERS = {c: (offset + at + 0.5, row + 0.5) for row, (letters, offset) in enumerate(ROWS)
           for at, c in enumerate(letters)}

FINGER_SPREAD_IN_KEY_WIDTHS = 0.36
NEIGHBOURS = 3
AS_LIKELY_AS_TYPED = 100


def hand(letter):
    return -1 if CENTERS[letter][0] < 5 else 1


def adjacent(a, b):
    (ax, ay), (bx, by) = CENTERS[a], CENTERS[b]
    return a != b and abs(ax - bx) <= 1.0 and abs(ay - by) <= 1.0


def outside(letter, x, y):
    cx, cy = CENTERS[letter]
    return math.hypot(max(abs(x - cx) - 0.5, 0.0), max(abs(y - cy) - 0.5, 0.0))


def landed(x, y):
    return min(CENTERS, key=lambda c: (outside(c, x, y), math.dist(CENTERS[c], (x, y))))


def read(strokes, aspect):
    letters, evidence = "", []
    for stroke in strokes:
        cx, cy = CENTERS[stroke["key"]]
        x, y = cx + stroke["dx"], cy + stroke["dy"]
        pressed = landed(x, y)

        def squared(c):
            return (CENTERS[c][0] - x) ** 2 + ((CENTERS[c][1] - y) * aspect) ** 2

        own = squared(pressed)
        near = sorted((c for c in CENTERS if c != pressed), key=squared)[:NEIGHBOURS]
        spread = 2 * FINGER_SPREAD_IN_KEY_WIDTHS ** 2
        letters += pressed
        evidence.append([(c, min(AS_LIKELY_AS_TYPED,
                                 int(AS_LIKELY_AS_TYPED * math.exp(-(squared(c) - own) / spread) + 0.5)))
                         for c in near])
    return letters, evidence
