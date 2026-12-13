"""Draws each ticket of a dataset as four pictures (clean screenshot, photo at an angle,
cropped, blurred) to try OCR on: python make_images.py data/platform-tickets.json out-folder"""
import json, os, random, sys, textwrap
from PIL import Image, ImageDraw, ImageFont, ImageFilter
src, out = sys.argv[1], sys.argv[2]
tickets = json.load(open(src, encoding='utf-8'))
random.seed(7)
font = ImageFont.truetype(os.environ.get('FONT', '/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf'), 34)
W = 1080
def page(text):
    lines = []
    for raw in text.split('\n'):
        lines += textwrap.wrap(raw, 42) or ['']
    h = 60 + 52 * len(lines) + 60
    im = Image.new('RGB', (W, h), 'white')
    d = ImageDraw.Draw(im)
    for i, l in enumerate(lines):
        d.text((50, 60 + 52 * i), l, fill=(20, 20, 20), font=font)
    return im
def noise(im, amount):
    px = im.load()
    for _ in range(int(im.width * im.height * amount)):
        x, y = random.randrange(im.width), random.randrange(im.height)
        v = random.randrange(256); px[x, y] = (v, v, v)
    return im
for t in tickets:
    base = page(t['text'])
    n = t['id'][:3]
    base.save(f'{out}/{n}_clean.png')
    # photo at an angle: smaller, rotated, grey table, noise, jpeg
    ph = base.resize((int(base.width * .6), int(base.height * .6)))
    bg = Image.new('RGB', (ph.width + 200, ph.height + 200), (90, 80, 70))
    bg.paste(ph, (100, 100))
    bg = bg.rotate(random.choice([-7, -5, 5, 7]), resample=Image.BICUBIC, fillcolor=(90, 80, 70))
    bg = noise(bg, .02)
    bg.save(f'{out}/{n}_angled.jpg', quality=55)
    # cropped: lose the top third
    base.crop((0, base.height // 3, base.width, base.height)).save(f'{out}/{n}_cropped.png')
    # blurred and small
    sm = base.resize((int(base.width * .45), int(base.height * .45))).filter(ImageFilter.GaussianBlur(1.6))
    sm.save(f'{out}/{n}_blurred.jpg', quality=70)
print(len(tickets) * 4, 'images')
