"""Bake the LuV Odyssey blocks and connected glass / lamp atlases.

Run python scripts/odyssey/BakeOdyssey.py with Pillow and NumPy installed.
All artwork is procedural. Box coordinates include their last pixel.
"""
from math import cos, sin, pi
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

dest = (Path(__file__).resolve().parents[2] /
        "src/main/resources/assets/cointcoregto/textures/block/odyssey")
N = 64
y, x = np.indices((N, N))

ink, base, gun, mid, al, ice, pearl = 0x0d1722, 0x1e2c3c, 0x435769, 0x738a9f, 0xa7bccd, 0xc0d3de, 0xd4e1e9
hot, white, mint, amber = 0xf3f9f9, 0xffffff, 0x79f7ff, 0xffac42
COOL = (0x123b53, 0x116c94, 0x079fd7, 0x19d5f7, 0x87f6ff, 0xeaffff)
WARM = (0x592910, 0x914211, 0xe26109, 0xff9418, 0xffcf61, 0xfff7ce)
t = np.zeros((N, N, 4), dtype='int16')


def rgb(c):
    return np.array([(c >> 16) & 255, (c >> 8) & 255, c & 255])


def ramp(c, a):
    return np.clip(rgb(c)+np.array(a)[..., None], 0, 255)


def begin(c=None):
    t.fill(0)
    if c is not None:
        fill(np.ones((N, N), bool), c)


def fill(m, c):
    if c is None:
        t[m] = 0
    else:
        a = c if isinstance(c, np.ndarray) else rgb(c)
        t[m, :3] = a[m] if a.ndim == 3 else a
        t[m, 3] = 255


def rect(a, b, c, d):
    return (x >= a) & (x <= c) & (y >= b) & (y <= d)


def box(a, b, c, d, color):
    fill(rect(a, b, c, d), color)


def octa(a, b, c, d, n):
    return rect(a, b, c, d) & ((x-a)+(y-b) >= n) & ((c-x)+(y-b) >= n) & ((x-a)+(d-y) >= n) & ((c-x)+(d-y) >= n)


def panel(a, b, c, d, n, col):
    fill(octa(a, b, c, d, n), col)


def contour(p, width=0):
    i = Image.new('1', (N, N))
    q = ImageDraw.Draw(i)
    if width:
        q.line(p, fill=1, width=width)
    else:
        q.polygon(p, fill=1)
    return np.asarray(i)


def line(a, b, c, d, col, w=1):
    fill(contour([(a, b), (c, d)], w), col)


def shift(m, dx, dy):
    m = np.roll(m, (dy, dx), (0, 1))
    if dx > 0:
        m[:, :dx] = False
    if dx < 0:
        m[:, dx:] = False
    if dy > 0:
        m[:dy, :] = False
    if dy < 0:
        m[dy:, :] = False
    return m


def rim(m, hi, lo, n=1):
    fill(m & ~(shift(m, 0, n) & shift(m, n, 0)), hi)
    fill(m & ~(shift(m, 0, -n) & shift(m, -n, 0)), lo)


def face(m, c=pearl, depth=1, shadow=2):
    if shadow:
        fill(shift(m, 1, shadow), ink)
    value = np.floor((31-y)*.35 / 4)*4+np.floor((32-x)*.12 / 3)*3
    value += ((x+y > 29) & (x+y < 42))*3 - (y > 53)*4
    fill(m, ramp(c, value))
    rim(m, ramp(c, 20), ramp(c, -32), depth)
    rim(m, ramp(c, 52), ramp(c, -67))


def plate(a, b, c, d, n=2, col=pearl, depth=1, shadow=2):
    face(octa(a, b, c, d, n), col, depth, shadow)


def inset(a, b, c, d, n=1, col=base):
    m = octa(a, b, c, d, n)
    fill(shift(m, 0, 1), hot)
    fill(m, col)
    rim(m, ink, gun)


def screw(a, b, large=False):
    if large:
        panel(a-2, b-2, a+2, b+3, 1, hot)
        panel(a-2, b-2, a+2, b+2, 1, gun)
        box(a-1, b-1, a+1, b+1, mid)
        box(a-1, b-1, a+1, b-1, ice)
        box(a-1, b, a+1, b, base)
    else:
        box(a, b+1, a+1, b+2, hot)
        box(a, b, a+1, b+1, gun)
        box(a, b+1, a+1, b+1, mid)


def led(a, b, c, d, pal=COOL):
    box(a-1, b-1, c+1, d+1, ink)
    box(a, b, c, d, pal[3])
    box(a, b, c, b, pal[5])
    if d-b > 1:
        box(a, d, c, d, pal[2])


def corner_bolts(a, b, big=False):
    for X in (a, 63-a if big else 62-a):
        for Y in (b, 63-b if big else 62-b):
            screw(X, Y, big)


def save(name, direction=None, connected=False):
    # Plate finish is quantized to avoid subpixel noise in mipmaps.
    light = t[:, :, :3].mean(axis=-1)
    rough = (light > 68) & (light < 234) & (t[:, :, 3] > 0)
    speck = ((x*11+y*41+x*y*3) % 19 == 0)*3 - ((x*31+y*11+x*y*7) % 27 == 0)*4
    if direction:
        rough &= (y > 3) & (y < 60)
    if connected:
        rough &= False
    t[:, :, :3] += (rough * speck)[:, :, None].astype('int16')
    arr = t.clip(0, 255).astype('uint8')
    if direction:
        assert np.array_equal(arr[0], arr[-1]), name
    assert set(np.unique(arr[:, :, 3])) <= {0, 255}
    img = Image.fromarray(arr)
    img.save(dest / (name+'.png'), optimize=True)
    return img


def body():
    begin(base)
    plate(1, 1, 62, 62, 3, gun, 1, 0)
    panel(3, 3, 60, 60, 2, ink)
    for i in (0, 1):
        Y = 1+i*60
        for X in (9, 47):
            box(X, Y, X+6, Y+1, mid)
            box(X+1, Y+1, X+4, Y+1, ice)


def badge(cx, cy, c):
    # A two-part inset chevron.
    for i in range(-4, 5):
        yy = cy+abs(i)-2
        box(cx+i, yy, cx+i, yy+1, c)
    box(cx-1, cy+2, cx+1, cy+3, c)


def casing():
    begin(gun)
    plate(1, 1, 62, 62, 3, mid, 1, 0)
    panel(2, 2, 61, 61, 3, base)
    for sign in (-1, 1):
        dx = lambda a: a if sign < 0 else 63-a
        xx = lambda a, b: (dx(a), dx(b)) if sign < 0 else (dx(b), dx(a))
        p = [(dx(a), b) for a, b in [(6, 2), (18, 2), (18, 5), (11, 12), (11, 51), (18, 58), (18, 61), (6, 61), (2, 57), (2, 6)]]
        face(contour(p), ice)
        a, b = xx(4, 8)
        inset(a, 22, b, 41, 1)
        box(a+1, 25, b-1, 38, mid)
        box(a+1, 25, b-1, 26, al)
        box(a+1, 37, b-1, 38, gun)
    plate(12, 2, 51, 61, 7, pearl, 2, 1)
    for Y in [2, 59]:
        panel(24, Y, 39, Y+2, 1, mid)
        box(26, Y+1, 37, Y+1, gun)
    # Asymmetric service split at the lower end.
    groove = [(13, 43), (19, 49), (39, 49), (45, 43), (50, 43)]
    fill(shift(contour(groove, 1), 0, 1), hot)
    fill(contour(groove, 1), mid)
    for i in range(3):
        line(18+i*3, 40, 20+i*3, 38, al)
    inset(32, 45, 40, 47, 1)
    led(33, 46, 38, 46)
    badge(31, 14, mid)
    corner_bolts(6, 6)
    save('casing')


def reinforced():
    body()
    plate(4, 3, 59, 60, 4, al, 2)
    panel(6, 7, 57, 56, 8, base)
    plate(8, 10, 55, 53, 9, gun, 2)
    panel(10, 12, 53, 51, 8, ink)
    plate(12, 13, 51, 50, 7, pearl, 2)
    # Ceramic outriggers shoulder a central armored shield.
    for side in (-1, 1):
        dx = lambda a: a if side < 0 else 63-a
        for row in (-1, 1):
            dy = lambda b: b if row < 0 else 63-b
            p = [(dx(a), dy(b)) for a, b in [(2, 5), (5, 2), (23, 2), (23, 7), (9, 21), (2, 21)]]
            face(contour(p), pearl, 2)
            line(dx(12), dy(5), dx(19), dy(5), al)
        X = 5 if side == -1 else 54
        inset(X, 23, X+4, 40, 1)
        for Y in [24, 29, 34]:
            box(X+1, Y, X+3, Y+2, mid)
    for Y in [4, 52]:
        plate(25, Y, 38, Y+7, 2, mid)
        box(27, Y+2, 36, Y+4, gun)
        box(28, Y+3, 35, Y+3, ink)
    for X in [16, 45]:
        box(X, 22, X, 41, al)
        box(X+1, 22, X+1, 41, hot)
    inset(21, 19, 42, 44, 5)
    plate(23, 21, 40, 42, 4, mid)
    panel(25, 23, 38, 40, 3, gun)
    badge(31, 29, ice)
    led(28, 36, 35, 37, WARM)
    corner_bolts(7, 7, True)
    save('reinforced')


def frame():
    begin()
    arms = (abs(x-y) <= 6) | (abs(x+y-63) <= 6)
    face(arms, gun, 2, 0)
    face((abs(x-y) <= 3) | (abs(x+y-63) <= 3), ice, 1, 0)
    for a, b, c, d in [(10, 10, 22, 22), (10, 53, 22, 41), (53, 53, 41, 41), (53, 10, 41, 22)]:
        line(a, b, c, d, mid)
    bars = (x < 8) | (x > 55) | (y < 8) | (y > 55)
    face(bars, pearl, 1, 0)
    for X in [3, 59]:
        box(X, 19, X+1, 44, mid)
        box(19, X, 44, X+1, mid)
        box(X, 29, X+1, 34, gun)
        box(29, X, 34, X+1, gun)
    for X in [1, 48]:
        for Y in [1, 48]:
            plate(X, Y, X+14, Y+14, 3, gun, 1, 0)
            plate(X+1, Y+1, X+13, Y+13, 3, pearl, 1, 0)
    corner_bolts(8, 8, True)
    plate(22, 22, 41, 41, 5, gun, 1, 0)
    plate(24, 24, 39, 39, 4, pearl, 1, 0)
    inset(27, 27, 36, 36, 2)
    panel(29, 29, 34, 34, 2, mid)
    box(30, 30, 33, 30, al)
    box(30, 32, 33, 32, ink)
    save('frame')


def cylinder(a, b, colors):
    # Axial brushwork deliberately runs across block boundaries.
    for i, col in enumerate(colors):
        x0 = a+round((b+1-a)*i / len(colors))
        x1 = a+round((b+1-a)*(i+1) / len(colors))-1
        box(x0, 0, x1, 63, col)


def pipe(pal=None):
    begin(ink)
    for k in (0, 54):
        cylinder(k, k+9, [gun, al, hot, pearl, ice, ice, al, mid, gun, base])
        plate(k+1, 9, k+8, 54, 1, pearl)
        inset(k+3, 15, k+6, 48)
        box(k+4, 18, k+5, 45, mid)
        screw(k+4, 11)
        screw(k+4, 51)
    for k in (11, 45):
        cylinder(k, k+7, [base, gun, mid, al, mid, gun, base, ink])
        for Y in [10, 47]:
            plate(k-1, Y, k+7, Y+5, 1, mid)
            box(k+2, Y+2, k+4, Y+3, gun)
    cylinder(19, 44, [base, gun, mid, al, ice, pearl, hot, white, hot, pearl, pearl, pearl, ice, ice, ice, al, al, al, mid, gun, base])
    if pal:
        cylinder(23, 40, [hot, gun, ink, pal[0], pal[3], pal[1], pal[3], pal[4], pal[5], pal[5], pal[4], pal[3], pal[1], pal[3], pal[0], ink, gun, ice])
        for i in range(4):
            Y = 4+16*i
            for dx in range(-3, 4):
                box(31+dx, Y+abs(dx), 32+dx, Y+abs(dx)+1, pal[3])
        for X in [15, 39]:
            plate(X, 17, X+9, 46, 2, gun)
            plate(X+1, 19, X+8, 44, 2, ice)
            inset(X+3, 23, X+6, 40)
            led(X+4, 25, X+5, 38, pal)
        save('conduit_'+('cyan' if pal == COOL else 'amber'), direction=True)
    else:
        for X in [22, 39]:
            box(X, 0, X, 63, mid)
            box(X+1, 0, X+1, 63, ice)
        for Y in [15, 40]:
            plate(17, Y, 46, Y+8, 2, gun)
            plate(18, Y+1, 45, Y+6, 1, mid)
            box(22, Y+2, 29, Y+5, ice)
            box(25, Y+2, 26, Y+5, hot)
            box(36, Y+2, 42, Y+5, gun)
        inset(26, 26, 37, 37, 2)
        badge(31, 30, amber)
        save('pipe', direction=True)


def pipe_end():
    body()
    plate(2, 2, 61, 61, 4, pearl, 2)
    corner_bolts(7, 7, True)
    for n, h in [(4, mid), (6, ink), (8, gun), (10, ice), (12, pearl), (14, al), (17, gun), (18, ink), (20, gun), (22, mid), (23, base), (25, ink)]:
        m = octa(n, n, 63-n, 63-n, round((32-n)*.58))
        face(m, h, 1, 0)
    for k in range(8):
        a = pi*k / 4
        screw(round(31+19*cos(a)), round(31+19*sin(a)))
    save('pipe_end')


def vent():
    body()
    plate(2, 2, 61, 61, 4, ice, 2)
    plate(3, 3, 60, 60, 4, pearl, 1, 0)
    corner_bolts(6, 6)
    inset(6, 10, 57, 53, 5, gun)
    panel(8, 12, 55, 51, 3, ink)
    for i in range(6):
        Y = 13+6*i
        panel(10, Y, 53, Y+4, 1, base)
        box(12, Y, 51, Y, ice)
        box(11, Y+1, 52, Y+1, mid)
        box(11, Y+2, 52, Y+3, gun)
        box(12, Y+3, 51, Y+3, base)
        box(13, Y+1, 16, Y+1, al)
        box(47, Y+1, 50, Y+1, al)
    for X in [18, 43]:
        plate(X, 11, X+2, 51, 1, gun)
    for Y in [4, 55]:
        inset(19, Y, 44, Y+3, 1)
        box(21, Y+1, 42, Y+2, mid)
        for i in [24, 30, 36]:
            box(i, Y+1, i+2, Y+2, gun)
    save('vent')


def service():
    body()
    plate(2, 2, 61, 61, 4, pearl, 2)
    corner_bolts(6, 6)
    inset(6, 11, 57, 53, 3)
    plate(8, 13, 36, 36, 2, mid)
    inset(10, 15, 34, 33, 2)
    panel(12, 17, 32, 31, 1, 0x124562)
    for k, S in enumerate([6, 8, 4, 7, 11, 9, 6]):
        X = 12+k*3
        box(X, 30-S, X+1, 30, mint if k < 5 else 0x208ba6)
        box(X, 30-S, X+1, 30-S, hot)
    box(12, 17, 20, 17, COOL[2])
    plate(8, 39, 36, 51, 2, ice)
    for X in [11, 19, 27]:
        inset(X, 41, X+6, 48)
        led(X+2, 43, X+4, 46, WARM if X == 11 else COOL)
    for X in [40, 51]:
        box(X, 14, X+3, 50, mid)
        box(X, 14, X, 50, al)
        box(X+3, 14, X+3, 50, gun)
        for Y in [15, 44]:
            plate(X-1, Y, X+4, Y+4, 1, gun)
    plate(39, 23, 55, 40, 2, gun)
    plate(40, 24, 54, 38, 2, pearl)
    badge(47, 30, gun)
    for k in range(5):
        line(38+k*3, 9, 40+k*3, 6, mid, 2)
    inset(13, 5, 28, 8)
    led(14, 6, 19, 7)
    led(22, 6, 25, 7)
    box(20, 56, 43, 56, al)
    box(20, 57, 43, 57, hot)
    save('service')


def trim(mask, colors):
    border = np.full((N, N), N)
    for bit, d in [(1, y), (2, 63-x), (4, 63-y), (8, x)]:
        if not (mask & bit):
            border = np.minimum(border, d)
    for i, c in enumerate(colors):
        fill(border == i, c)
    for X, Xbit in [(0, 8), (57, 2)]:
        for Y, Ybit in [(0, 1), (57, 4)]:
            if mask & (Xbit | Ybit):
                continue
            plate(X, Y, X+6, Y+6, 1, ice, 1, 0)
            screw(X+2, Y+2)


def glass(mask):
    begin()
    trim(mask, [gun, mid])
    for X, Y, L in [(8, 19, 10), (14, 17, 3), (43, 55, 12), (52, 51, 4)]:
        line(X, Y, X+L, Y-L, ice)


def light(mask, pal):
    # Diffuser cells meet exactly at every edge. No dark line at block boundaries.
    cyan = pal == COOL
    begin(0x70f3ff if cyan else 0xffc15d)
    u = np.minimum(x % 16, 15-x % 16)
    v = np.minimum(y % 16, 15-y % 16)
    for threshold, color in [(0, 0x43dcff if cyan else 0xffab35), (1, 0x71edff if cyan else 0xffbf55),
                          (2, 0x8ef6ff if cyan else 0xffcd6f), (4, 0xb7fbff if cyan else 0xffdf8f),
                          (6, 0xdcffff if cyan else 0xffedb2)]:
        fill((np.minimum(u, v) >= threshold) & (u+v >= threshold+3), color)
    fill((u+v < 3), 0x39c8ed if cyan else 0xec8d22)
    trim(mask, [gun, ice, al, base, pal[2]])


def cladding(mask, name):
    """Keep broad ceramic surfaces quiet. Put fittings at exposed edges or corners."""
    armor = name == 'reinforced'
    controls = name == 'service'
    begin(0xd3e0e8 if armor else 0xe0eaf0)
    if not mask:
        # Preserve the exact single-block sprite, including the brushed finish.
        with Image.open(dest / (name+'.png')) as original:
            t[:] = np.asarray(original)
        return

    # Shallow, offset interlocking plate seams. Each channel taps into its
    # neighbor in the same position, including from the opposite direction.
    field = 0xb7c9d6 if armor else 0xcddbe3
    if mask & 2 or mask & 8:
        seam = contour([(0, 40), (19, 40), (27, 48), (54, 48), (62, 40), (63, 40)], 1)
        fill(shift(seam, 0, 1), hot)
        fill(seam, field)
    if mask & 1 or mask & 4:
        seam = contour([(44, 0), (44, 15), (37, 22), (37, 40), (44, 47), (44, 63)], 1)
        fill(shift(seam, 1, 0), hot)
        fill(seam, field)
    # Straight runs have a consistent highlight instead of a gridded edge.
    if armor:
        rim_colors = [base, gun, mid, ice, hot, pearl, ice, al, gun, base, mid, hot]
    elif controls:
        rim_colors = [base, mid, ice, gun, base, 0x1997bc, mint, gun, mid, hot]
    else:
        rim_colors = [gun, mid, al, hot, ice, al, hot]
    trim(mask, rim_colors)
    for bit, across, depth in [(1, x, y), (4, x, 63-y), (2, y, 63-x), (8, y, x)]:
        if mask & bit:
            continue
        # Recessed catches fused into the external trim.
        a = 38 if bit in (1, 8) else 12
        z = len(rim_colors)-3
        fill((depth >= z-1) & (depth <= z+3) & (across >= a) & (across <= a+13), al)
        fill((depth >= z) & (depth <= z+2) & (across >= a+1) & (across <= a+12), gun)
        fill((depth == z+1) & (across >= a+3) & (across <= a+10),
             amber if armor else mint if controls else ice)
    # One operator display per rectangular group, service vents at the far end.
    if controls and not (mask & 9):
        plate(12, 12, 49, 45, 4, gun)
        inset(15, 15, 46, 34, 3)
        panel(17, 17, 44, 32, 2, 0x103850)
        for i, size in enumerate([8, 5, 9, 6, 12, 8, 5, 10]):
            X = 19+i*3
            box(X, 30-size, X+1, 30, mint if i < 6 else COOL[2])
            box(X, 30-size, X+1, 30-size, white)
        for X in (17, 24, 31):
            led(X, 38, X+3, 40, WARM if X == 17 else COOL)
    elif not (mask & 6):
        for i in range(4):
            a = 26+5*i
            line(a, 45, a+4, 38, hot, 3)
            line(a, 44, a+4, 37, gun if controls else mid, 2)
    elif not (mask & 9):
        badge(24, 25, mid)
        led(19, 32, 29, 33, WARM if armor else COOL)
    if armor:
        for X, Xbit in [(0, 8), (63, 2)]:
            for Y, Ybit in [(0, 1), (63, 4)]:
                if mask & (Xbit | Ybit):
                    continue
                dist = abs(x-X)+abs(y-Y)
                fill((dist >= 20) & (dist <= 29), mid)
                fill((dist >= 21) & (dist <= 27), gun)
                fill((dist >= 23) & (dist <= 25), amber)


def connected(name, fn, *args):
    # Mask bits correspond to above, right, below, left in face-local UV.
    frames = []
    for mask in range(16):
        fn(mask, *args)
        frames.append(t.astype('uint8'))
        if mask == 0:
            inventory = save(name, connected=True)
    # Joined edges must match their opposite along every continuous strip.
    # This includes the visible rim running beside two neighboring panes.
    atlas = Image.new('RGBA', (4*N, 4*N))
    for mask, tile in enumerate(frames):
        assert set(np.unique(tile[:, :, 3])) <= {0, 255}
        if mask & 2:
            assert np.array_equal(tile[:, -1], frames[mask | 8][:, 0])
        if mask & 4:
            assert np.array_equal(tile[-1], frames[mask | 1][0])
        atlas.paste(Image.fromarray(tile), ((mask % 4)*N, (mask // 4)*N))
    assert inventory.tobytes() == atlas.crop((0, 0, N, N)).tobytes()
    atlas.save(dest / ('ctm_'+name+'.png'), optimize=True)


def main():
    dest.mkdir(exist_ok=True, parents=True)
    casing()
    reinforced()
    frame()
    connected('glass', glass)
    pipe()
    pipe_end()
    pipe(COOL)
    pipe(WARM)
    vent()
    service()
    connected('light_cyan', light, COOL)
    connected('light_amber', light, WARM)
    for name in ('casing', 'reinforced', 'service'):
        connected(name, cladding, name)


if __name__ == '__main__':
    main()
