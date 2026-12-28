"""读屏幕像素与造皮肤、插件包素材。不依赖第三方库。"""
import base64
import io
import json
import struct
import zipfile
import zlib

# 显眼的颜色，内置主题里不会出现
MAGENTA = 0xD01880
ORANGE = 0xF08000


def screen(device):
    """整屏的原始像素：(宽, 高, RGBA 字节串)。"""
    data = device.adb("exec-out", "screencap")
    width, height = struct.unpack("<II", data[:8])
    return width, height, data[len(data) - width * height * 4:]


def region(shot, bounds):
    width, height, pixels = shot
    x0, y0, x1, y1 = bounds
    x0, x1 = max(x0, 0), min(x1, width)
    y0, y1 = max(y0, 0), min(y1, height)
    return b"".join(pixels[(y * width + x0) * 4:(y * width + x1) * 4] for y in range(y0, y1))


def share_of(pixels, colour, tolerance=28):
    """和 colour 相近的像素占比（隔点取样）。"""
    want = (colour >> 16, colour >> 8 & 255, colour & 255)
    hits = total = 0
    for at in range(0, len(pixels), 4 * 7):
        total += 1
        hits += all(abs(pixels[at + i] - want[i]) <= tolerance for i in range(3))
    return round(hits / max(total, 1), 3)


def differing(one, other, tolerance=10):
    """两块同样大小的区域里不一样的像素占比（隔点取样）。"""
    if len(one) != len(other):
        return 1.0
    hits = total = 0
    for at in range(0, len(one), 4 * 3):
        total += 1
        hits += any(abs(one[at + i] - other[at + i]) > tolerance for i in range(3))
    return round(hits / max(total, 1), 4)


def png(width, height):
    """条纹图片，当皮肤照片用。"""
    rows = b"".join(b"\0" + b"".join(b"\x10\xa0\x30" if (x + y) // 20 % 2 else b"\x10\x30\xa0" for x in range(width))
                    for y in range(height))

    def chunk(kind, body):
        return struct.pack(">I", len(body)) + kind + body + struct.pack(">I", zlib.crc32(kind + body))

    head = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", head) + chunk(b"IDAT", zlib.compress(rows)) + chunk(b"IEND", b"")


def design(background, **more):
    return {"background": background, "keyBackground": 0x20D0D0, "keyForeground": 0x000000, "accent": 0xFFCC00,
            "actionBackground": 0xFFCC00, "cornerRadius": 10, "borderWidth": 1, "shadow": 0.1, "pattern": 1,
            "monospaced": False, "keyShape": "rounded", "keyMaterial": "flat", "keyOpacity": 1, **more}


def skin_file(with_photo=True):
    skins = [{"id": "e2eskinone", "name": "e2eskin", "design": design(MAGENTA), "updated_at": 1700000000000}]
    if with_photo:
        photo = base64.b64encode(png(240, 160)).decode()
        skins.append({"id": "e2eskintwo", "name": "e2ephoto",
                      "design": design(ORANGE, photo=photo, photoShade=0.1, keyOpacity=0.6),
                      "updated_at": 1700000000001})
    return json.dumps(skins).encode()


def pack(manifest):
    out = io.BytesIO()
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as archive:
        archive.writestr("plugin.toml", manifest)
    return out.getvalue()


def head(kind, ident, name):
    return (f'schema_version = 1\nkind = "{kind}"\nid = "{ident}"\nname = "{name}"\n'
            'version = "1.0.0"\nlicense = "CC0-1.0"\n')


def phrase_pack():
    return pack(head("phrase_table", "e2e-phrases", "e2ephrases")
                + '\n[[phrases]]\nkey = "zzbk"\ntext = "e2epackphrase"\n')


def symbol_pack():
    return pack(head("symbol_set", "e2e-symbols", "e2esymbols")
                + '\n[[groups]]\ntab = "symbols"\ntitle = "e2egroup"\nitems = ["\u2605", "\u2606", "\u2740"]\n')
