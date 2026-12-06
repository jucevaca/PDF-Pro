"""Generate Windows ICO resources from the embedded PNG in each Qt icon."""
import base64
import re
import struct
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
for app in ("Pdf4QtEditor", "Pdf4QtViewer", "Pdf4QtLaunchPad"):
    folder = ROOT / app
    svg = (folder / "app-icon.svg").read_text(encoding="utf-8")
    match = re.search(r"data:image/png;base64,([A-Za-z0-9+/=]+)", svg)
    if not match:
        raise ValueError(f"No embedded PNG in {app}")
    png = base64.b64decode(match.group(1), validate=True)
    if png[:8] != b"\x89PNG\r\n\x1a\n":
        raise ValueError(f"Invalid PNG in {app}")
    width, height = struct.unpack_from(">II", png, 16)
    if not (1 <= width <= 256 and 1 <= height <= 256):
        raise ValueError(f"Unsupported icon dimensions: {width}x{height}")
    header = struct.pack("<HHH", 0, 1, 1)
    entry = struct.pack("<BBBBHHII", width % 256, height % 256, 0, 0, 1, 32, len(png), 22)
    (folder / "app-icon.ico").write_bytes(header + entry + png)
    print(f"Prepared {app}/app-icon.ico ({width}x{height})")
