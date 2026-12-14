import sys
import numpy as np
from PIL import Image
from scipy import ndimage as ndi
src, out = sys.argv[1], sys.argv[2]
a = np.asarray(Image.open(src).convert('RGB')).astype(np.float32)
H, W, _ = a.shape
c = a.copy()

# 1) Linien aus dem Papier nehmen (werden im Code passend zum Text gezeichnet).
band = a[:, 140:700].mean(axis=(1, 2))
lines = [y for y in range(30, 1200) if band[y] < (band[y-3] + band[y+3]) / 2 - 3
         and abs(((y - 216.5) + 27) % 54.55 - 27) < 2.5]
print('lines', lines)
for y in lines:
    for yy in range(y - 2, y + 3):
        c[yy, 95:745] = (a[y-5, 95:745] + a[y+5, 95:745]) / 2

# 2) Inhalt entfernen: weiche Papierhelligkeit aus der Umgebung + Struktur vom Spender.
regions = [  # x0, y0, x1, y1, dx, dy
    (108, 38, 298, 104, 205, 0),     # Etikett
    (660, 26, 716, 166, -62, 0),     # Lesebändchen auf der Seite
    (100, 104, 318, 184, 255, 0),    # Titel
    (97, 182, 428, 221, 0, 218),    # Zeitzeile
    (100, 218, 612, 286, 0, 109),    # erste Textzeile
    (100, 768, 614, 1150, 0, -436),  # Fotostapel + Büroklammer
    (543, 1092, 714, 1192, 0, -436), # Symbole
]
M = np.zeros((H, W), np.float32)
for x0, y0, x1, y1, dx, dy in regions:
    M[y0:y1, x0:x1] = 1
keep = 1 - ndi.maximum_filter(M, size=11)
page_area = np.zeros((H, W), np.float32); page_area[30:1205, 96:744] = 1
keep *= page_area
def blur(img, s):
    if img.ndim == 3:
        return np.dstack([ndi.gaussian_filter(img[..., k], s) for k in range(img.shape[2])])
    return ndi.gaussian_filter(img, s)
# Helligkeitsverlauf des Papiers: grobes Raster, Löcher per Diffusion füllen.
G = 8
gh, gw = H // G, W // G
kc = keep[:gh*G, :gw*G].reshape(gh, G, gw, G).mean((1, 3))
cc = (c * keep[..., None])[:gh*G, :gw*G].reshape(gh, G, gw, G, 3).sum((1, 3)) / np.maximum(kc[..., None] * G * G, 1e-6)
known = kc > 0.6
grid = np.where(known[..., None], cc, cc[known].mean(0))
for _ in range(600):
    avg = (np.roll(grid, 1, 0) + np.roll(grid, -1, 0) + np.roll(grid, 1, 1) + np.roll(grid, -1, 1)) / 4
    grid = np.where(known[..., None], cc, avg)
low = np.dstack([ndi.zoom(grid[..., k], G, order=3) for k in range(3)])
low = np.pad(low, ((0, H - low.shape[0]), (0, W - low.shape[1]), (0, 0)), mode='edge')
high = c - blur(c, 3)
fill = c.copy()
for x0, y0, x1, y1, dx, dy in regions:
    fill[y0:y1, x0:x1] = low[y0:y1, x0:x1] + high[y0+dy:y1+dy, x0+dx:x1+dx]
m = np.clip(ndi.gaussian_filter(M, 2.0) * 1.8, 0, 1)[..., None]
c = c * (1 - m) + fill * m

def rounded_mask(x0, y0, x1, y1, r, left_open=False):
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    inside = (xx <= x1) & (yy >= y0) & (yy <= y1) & ((xx >= x0) | left_open)
    cx = x1 - r
    for cy, top in ((y0 + r, True), (y1 - r, False)):
        corner = (xx > cx) & ((yy < cy) if top else (yy > cy))
        d = np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2)
        inside &= ~(corner & (d > r))
    return ndi.gaussian_filter(inside.astype(np.float32), 0.7)

def save(rgb, alpha, box, name):
    x0, y0, x1, y1 = box
    img = np.dstack([rgb, alpha[..., None] * 255]).clip(0, 255).astype(np.uint8)
    Image.fromarray(img[y0:y1, x0:x1], 'RGBA').save(f'{out}/{name}.png')

# Einband: Leder, linke umgeblätterte Seite, Seitenschnitt, unteres Bandende.
cover_a = rounded_mask(0, 13, 789, 1241, 30, left_open=True)
green = (a[..., 1] - a[..., 0] > 18)
tail = np.zeros((H, W), bool); tail[1225:H, 120:195] = True
cover_a = np.maximum(cover_a, ndi.gaussian_filter((green & tail).astype(np.float32), 0.6))
save(c, cover_a, (0, 0, W, H), 'diary_cover')

# Die Seite (leer, ohne Linien), rechts runde Ecken.
page_a = rounded_mask(82, 27, 748, 1208, 30)
save(c, page_a, (82, 27, 749, 1209), 'diary_page')

def green_sprite(box, name):
    x0, y0, x1, y1 = box
    m = (a[..., 1] - a[..., 0] > 12)
    sub = np.zeros((H, W), bool); sub[y0:y1, x0:x1] = m[y0:y1, x0:x1]
    sub = ndi.binary_closing(sub, iterations=3)
    sub = ndi.binary_fill_holes(sub).astype(np.float32)
    save(a, ndi.gaussian_filter(sub, 0.6), box, name)

green_sprite((660, 4, 716, 170), 'diary_ribbon')
green_sprite((108, 40, 298, 102), 'diary_label')

def ink_sprite(box, name, cut=None):
    x0, y0, x1, y1 = box
    lum = a[y0:y1, x0:x1].mean(2); plum = c[y0:y1, x0:x1].mean(2)
    ink = np.array([92, 72, 55], np.float32)
    alpha = np.clip((plum - lum) / (plum - ink.mean()), 0, 1)
    alpha[alpha < 0.10] = 0
    if cut:
        alpha[:cut[1] - y0, :cut[0] - x0] = 0
    full = np.zeros((H, W), np.float32); full[y0:y1, x0:x1] = alpha
    save(np.broadcast_to(ink, a.shape), full, box, name)

ink_sprite((553, 1100, 630, 1182), 'diary_add_photo', cut=(588, 1118))
ink_sprite((654, 1114, 697, 1172), 'diary_trash')
print('paper', c[600, 400], 'rule', a[380, 400])
