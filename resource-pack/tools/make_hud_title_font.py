#!/usr/bin/env python3
"""Gradient "NEXORA" wordmark for the scoreboard title (NEXORA_Scoreboard plugin).

Same renderer as the rank and clan glyphs (glyph_style.py: bold Fira Sans, outline,
bevel, one continuous gradient over the whole word), so the title matches the chat
prefixes. The six letters N E X O R A live at U+F7F0..U+F7F5, in the free cells at
the end of page F7 (the rank glyphs stop around U+F7D2, see make_rank_gradient_font).

This is deliberately NOT an entry of make_rank_gradient_font.RANKS: that list has to
match the NEXORADonate / NEXORAAdminRanks tables exactly (verify_rank_glyph_map.py).

Run after make_clan_gradient_font and make_rank_gradient_font: it loads the existing
page F7 and only replaces its own cells. Requires Pillow.
"""
from pathlib import Path
from PIL import Image

import glyph_style as gs
import make_rank_gradient_font as ranks

ROOT = Path(__file__).resolve().parents[1] / "NEXORA_Beasts_RP"
BASE = 0xF7F0
WORD = "NEXORA"
# Left -> right: cyan, blue, violet.
STOPS = [(0, 229, 255), (60, 140, 255), (176, 75, 255)]
SHEET = 256


def build_all():
    _, rank_total = ranks.offsets()
    rank_end = ranks.BASE + rank_total  # first code point after the rank glyphs
    last = BASE + len(WORD) - 1
    if rank_end > BASE:
        raise SystemExit(f"Rank glyphs reach U+{rank_end - 1:04X}, they overlap the title glyphs at U+{BASE:04X}.")
    if (BASE >> 8) != (last >> 8):
        raise SystemExit("Title glyphs must stay inside one page.")

    page = BASE >> 8
    font_dir = ROOT / "font"
    font_dir.mkdir(parents=True, exist_ok=True)
    path = font_dir / f"glyph_{page:02X}.png"
    sheet = Image.open(path).convert("RGBA") if path.exists() else Image.new("RGBA", (SHEET, SHEET), (0, 0, 0, 0))

    # Lay the word out first so the gradient runs over its real width.
    x, starts = 0, []
    for ch in WORD:
        starts.append(x)
        x += gs.used_width(ch)
    total_w = max(1, x)
    for position, ch in enumerate(WORD):
        x0 = starts[position]
        glyph = gs.render(ch, lambda gx, x0=x0: gs.gradient(STOPS, (x0 + gs.PAD + gx) / total_w))
        slot = (BASE + position) & 0xFF
        sheet.paste(glyph, ((slot % 16) * gs.CELL, (slot // 16) * gs.CELL))
    sheet.save(path, optimize=True)
    codes = " ".join(f"U+{BASE + i:04X}" for i in range(len(WORD)))
    print(f"Generated title glyphs {WORD}: {codes}")


if __name__ == "__main__":
    build_all()
