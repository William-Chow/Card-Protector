"""Put emulator screenshots on a 1080x1920 store canvas with a caption on top,
and draw the 1024x500 feature graphic.

    python3 frame_shots.py <shots dir> <out dir> <launcher icon png>

<shots dir> holds raw captures named in SHOTS below; missing ones are skipped."""
import os
import sys
from PIL import Image, ImageDraw, ImageFont

src, out, icon_path = sys.argv[1], sys.argv[2], sys.argv[3]
os.makedirs(out, exist_ok=True)
F = "/System/Library/Fonts/Helvetica.ttc"
BG = "#0F2A4A"
ACCENT = "#7CC4FF"


def font(size, bold=False):
    return ImageFont.truetype(F, size, index=1 if bold else 0)


def wrap(d, text, f, width):
    lines, line = [], ""
    for word in text.split():
        trial = (line + " " + word).strip()
        if d.textlength(trial, font=f) <= width:
            line = trial
        else:
            lines.append(line)
            line = word
    lines.append(line)
    return lines


def rounded(img, radius):
    mask = Image.new("L", img.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, *img.size], radius, fill=255)
    img.putalpha(mask)
    return img


SHOTS = [
    ("1_photo_covered.png", "Hide card numbers in screenshots", "Found and covered on your phone"),
    ("2_photo_home.png", "Pick a picture or share one in", "Receipts, transfer slips, chats"),
    ("3_photo_pixelate.png", "Solid boxes or pixelate", "Tap a box to remove it, drag to add one"),
    ("4_text.png", "Mask numbers in text too", "Card, phone, email, IBAN, IP and more"),
    ("5_card.png", "Keep the last four digits", "Choose how much stays visible"),
]

W, H = 1080, 1920
for name, title, sub in SHOTS:
    p = os.path.join(src, name)
    if not os.path.exists(p):
        print("skip", name)
        continue
    canvas = Image.new("RGB", (W, H), BG)
    d = ImageDraw.Draw(canvas)
    tf, sf = font(68, True), font(40)
    y = 70
    for line in wrap(d, title, tf, W - 120):
        d.text((W / 2, y), line, font=tf, fill="white", anchor="ma")
        y += 82
    d.text((W / 2, y + 10), sub, font=sf, fill=ACCENT, anchor="ma")
    top = y + 90
    shot = Image.open(p).convert("RGB")
    h = H - top - 40
    w = round(shot.width * h / shot.height)
    shot = rounded(shot.resize((w, h), Image.LANCZOS).convert("RGBA"), 36)
    canvas.paste(shot, ((W - w) // 2, top), shot)
    canvas.save(os.path.join(out, name))
    print("wrote", name)

# Feature graphic: icon, name, promise, and a covered receipt crop on the right.
fg = Image.new("RGB", (1024, 500), BG)
d = ImageDraw.Draw(fg)
icon = Image.open(icon_path).convert("RGBA").resize((150, 150), Image.LANCZOS)
fg.paste(rounded(icon, 34), (64, 70), rounded(icon, 34))
d.text((64, 250), "Card Pro", font=font(74, True), fill="white")
y = 345
for line in wrap(d, "Redact screenshots before you share them", font(38), 470):
    d.text((64, y), line, font=font(38), fill=ACCENT)
    y += 48
cover = os.path.join(src, "1_photo_covered.png")
if os.path.exists(cover):
    c = Image.open(cover).convert("RGB")
    crop = c.crop((0, int(c.height * 0.12), c.width, int(c.height * 0.62)))
    h = 420
    w = round(crop.width * h / crop.height)
    crop = rounded(crop.resize((w, h), Image.LANCZOS).convert("RGBA"), 28)
    fg.paste(crop, (1024 - w - 50, 40), crop)
fg.save(os.path.join(out, "feature_graphic.png"))
print("wrote feature_graphic.png")
