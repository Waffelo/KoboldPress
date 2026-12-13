#!/usr/bin/env python3
"""Regenerates the printer raster golden files from m4mmon/canon_zoemini2 (MIT).

Written against commit ccd2d7a. Usage, from the repository root:
    python3 -I document/tools/generate_golden.py /path/to/canon_zoemini2
Needs Pillow. Writes raster_input.png (1280x1920) and raster_expected.png (640x1608).
"""
import sys
from pathlib import Path

sys.path.append(str(Path(sys.argv[1]) / "src"))
from PIL import Image  # noqa: E402
from zoemini import image  # noqa: E402

out = Path(__file__).resolve().parent.parent / "src/test/resources/golden"
page = image.test_pattern().resize((1280, 1920), Image.Resampling.LANCZOS)
page.save(out / "raster_input.png", optimize=True)
canvas = Image.new("RGB", image.PRINTOUT_SIZE, "white")
canvas.paste(page.resize(image.CONTENT_SIZE, Image.Resampling.LANCZOS), (3, 6))
image._fill_edges(canvas.rotate(180)).save(out / "raster_expected.png", optimize=True)
