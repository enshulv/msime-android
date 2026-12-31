import math

ROWS = (("qwertyuiop", 0.0), ("asdfghjkl", 0.5), ("zxcvbnm", 1.5))
CENTERS = {c: (offset + at + 0.5, row + 0.5) for row, (letters, offset) in enumerate(ROWS)
           for at, c in enumerate(letters)}
NINE_CENTERS = {digit: ((int(digit) - 1) % 3 + 0.5, (int(digit) - 1) // 3 + 0.5) for digit in "23456789"}
BOARDS = {"qwerty": CENTERS, "nine": NINE_CENTERS}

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


def landed(x, y, centers=CENTERS):
    def missed(c):
        cx, cy = centers[c]
        return math.hypot(max(abs(x - cx) - 0.5, 0.0), max(abs(y - cy) - 0.5, 0.0))

    return min(centers, key=lambda c: (missed(c), math.dist(centers[c], (x, y))))


def read(strokes, aspect, board="qwerty"):
    centers = BOARDS[board]
    if board == "nine":
        aspect = 1.0
    letters, evidence = "", []
    for stroke in strokes:
        cx, cy = centers[stroke["key"]]
        x, y = cx + stroke["dx"], cy + stroke["dy"]
        pressed = landed(x, y, centers)

        def squared(c):
            return (centers[c][0] - x) ** 2 + ((centers[c][1] - y) * aspect) ** 2

        own = squared(pressed)
        near = sorted((c for c in centers if c != pressed), key=squared)[:NEIGHBOURS]
        spread = 2 * FINGER_SPREAD_IN_KEY_WIDTHS ** 2
        letters += pressed
        evidence.append([(c, min(AS_LIKELY_AS_TYPED,
                                 int(AS_LIKELY_AS_TYPED * math.exp(-(squared(c) - own) / spread) + 0.5)))
                         for c in near])
    return letters, evidence
