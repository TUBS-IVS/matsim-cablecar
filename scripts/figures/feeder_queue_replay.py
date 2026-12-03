"""Replay the four regular-bus queues from the checked-in MATSim minute counts."""

import csv
from pathlib import Path

from matplotlib import font_manager
from PIL import Image, ImageDraw, ImageFont

import neon


ROOT = Path(__file__).resolve().parents[2]
RESULTS = ROOT / "scenarios/flesser-bus-mdg/results"
SYSTEMS = {"MDG": "Monocable", "BDG": "Bicable", "TDG": "Tricable", "TDG-TRI": "Tri-Line"}
PLOT_X = 211
BLOCK_WIDTH = 46
PEAK = "#AF8CDD"


def font(size, weight="normal"):
    family = font_manager.FontProperties(family="DejaVu Sans", weight=weight)
    return ImageFont.truetype(font_manager.findfont(family), size)


def read_bus_rows(name):
    with (RESULTS / name).open(encoding="utf-8", newline="") as stream:
        return [r for r in csv.DictReader(stream) if r["feeder"] == "bus"]


def draw(destination):
    supply = {r["system"]: r for r in read_bus_rows("systems.csv")}
    minutes = {(r["system"], int(r["minute"])): r for r in read_bus_rows("minutes.csv")}
    title, heading, body, small = font(30, "bold"), font(21, "bold"), font(17), font(15)
    card = Image.new("RGB", (1080, 445), neon.BG)
    pen = ImageDraw.Draw(card)
    pen.text((28, 19), "One bus stop, four gondola systems", font=title, fill=neon.TEXT)
    pen.text((30, 66), "80 passengers arrive every minute. Each dot is one person waiting at station A.",
             font=body, fill=neon.TEXT2)
    pen.text((30, 109), "Cable car", font=small, fill=neon.TEXT2)
    pen.text((PLOT_X, 109), "One block holds 80 people", font=small, fill=neon.TEXT2)
    pen.text((1050, 109), "At minute end", font=small, fill=neon.TEXT2, anchor="rt")
    # Fill down each column, then across ten columns per busload.
    points = [(PLOT_X + block * BLOCK_WIDTH + 4 + col * 4, 4 + row * 4)
              for block in range(16) for col in range(10) for row in range(8)]
    row_tops = {}
    for index, (system, label) in enumerate(SYSTEMS.items()):
        top = 149 + index * 64
        row_tops[system] = top
        pen.text((30, top - 4), label, font=heading, fill=neon.TEXT)
        capacity = float(supply[system]["nominal_p_h"])
        pen.text((30, top + 23), f"{capacity:,.0f} seats/h", font=small, fill=neon.TEXT2)
        for block in range(16):
            x = PLOT_X + block * BLOCK_WIDTH
            pen.rounded_rectangle((x, top, x + 43, top + 36), radius=3, fill=neon.PANEL, outline=neon.AXIS)
    pen.ellipse((30, 407, 40, 417), fill=neon.CYAN)
    pen.text((49, 402), "Waiting at minute end", font=body, fill=neon.TEXT)
    pen.ellipse((283, 407, 293, 417), fill=PEAK)
    pen.text((302, 402), "Additional people at the peak within that minute", font=body, fill=neon.TEXT)

    frames = []
    for minute in range(1, 61):
        frame = card.copy()
        pen = ImageDraw.Draw(frame)
        pen.text((1050, 28), f"Minute {minute:02d} / 60", font=heading, fill=neon.AMBER, anchor="rt")
        for system, top in row_tops.items():
            record = minutes[system, minute]
            end, peak = int(record["end_queue"]), int(record["max_queue"])
            if not 0 <= end <= peak <= len(points):
                raise ValueError(f"{system} minute {minute}: queue outside the plotted range")
            for i, (x, y) in enumerate(points[:peak]):
                pen.ellipse((x - 1, top + y - 1, x + 1, top + y + 1), fill=neon.CYAN if i < end else PEAK)
            pen.text((1050, top + 5), f"{end:,}", font=heading, fill=neon.CYAN, anchor="rt")
        frames.append(frame)
    frames[0].save(destination, save_all=True, append_images=frames[1:],
                   duration=[1000] + [220] * 58 + [3200], loop=0)


if __name__ == "__main__":
    draw(ROOT / "docs/img/feeder-queue-replay.gif")
