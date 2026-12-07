"""Draw a generic payment-receipt screenshot (fictional details) for testing the
photo screen and for the store screenshots. No real bank, brand or person."""
import sys
from PIL import Image, ImageDraw, ImageFont

out = sys.argv[1]
W, H = 1080, 2400
img = Image.new("RGB", (W, H), "#F4F6FA")
d = ImageDraw.Draw(img)
F = "/System/Library/Fonts/Helvetica.ttc"
def font(size, bold=False):
    return ImageFont.truetype(F, size, index=1 if bold else 0)

# status bar + header
d.rectangle([0, 0, W, 120], fill="#1F3A68")
d.text((48, 40), "9:41", font=font(40, True), fill="white")
d.rectangle([0, 120, W, 330], fill="#1F3A68")
d.text((60, 170), "Payment receipt", font=font(64, True), fill="white")
d.text((60, 260), "Transfer successful", font=font(40), fill="#BFD3F2")

# amount card
d.rounded_rectangle([48, 380, W - 48, 640], 32, fill="white")
d.text((96, 420), "Amount", font=font(38), fill="#6B7280")
d.text((96, 480), "RM 1,250.00", font=font(92, True), fill="#111827")

rows = [
    ("To", "Ahmad bin Ali"),
    ("Account no.", "5621 8834 9012"),
    ("Paid with card", "4111 1111 1111 1111"),
    ("Phone", "+60 12-345 6789"),
    ("Email", "siti.aminah@gmail.com"),
    ("IC", "901231-14-5678"),
    ("Date", "8 Dec 2026, 10:42"),
    ("Reference", "Rent for December"),
]
y = 700
d.rounded_rectangle([48, y, W - 48, y + 110 * len(rows) + 60], 32, fill="white")
y += 50
for label, value in rows:
    d.text((96, y), label, font=font(38), fill="#6B7280")
    d.text((96, y + 46), value, font=font(44, True), fill="#111827")
    y += 110
d.rounded_rectangle([48, H - 260, W - 48, H - 140], 60, fill="#1F3A68")
d.text((W // 2, H - 200), "Done", font=font(48, True), fill="white", anchor="mm")
img.save(out)
print(out)
