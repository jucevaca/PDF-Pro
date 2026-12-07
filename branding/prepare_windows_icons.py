"""Generate native Windows icons and WiX bitmaps from VARGO artwork."""
from pathlib import Path
from PIL import Image, ImageOps
import base64
import io

ROOT = Path(__file__).resolve().parents[1]
BRANDING = ROOT / "branding"
logo = Image.open(BRANDING / "vargo_pdf_pro_logo.png").convert("RGBA")
logo = logo.crop(logo.getbbox())
icon = Image.new("RGBA", (256, 256))
scaled = ImageOps.contain(logo, (240, 240), Image.Resampling.LANCZOS)
icon.alpha_composite(scaled, ((256-scaled.width)//2, (256-scaled.height)//2))
buf = io.BytesIO()
icon.save(buf, format="PNG")
encoded = base64.b64encode(buf.getvalue()).decode("ascii")
svg = ('<svg xmlns="http://www.w3.org/2000/svg" '
       'xmlns:xlink="http://www.w3.org/1999/xlink" width="256" height="256" '
       'viewBox="0 0 256 256"><image width="256" height="256" '
       f'xlink:href="data:image/png;base64,{encoded}"/></svg>')

for app in ("Pdf4QtEditor", "Pdf4QtViewer", "Pdf4QtLaunchPad"):
    folder = ROOT / app
    icon.save(folder / "app-icon.ico", sizes=[(16,16),(24,24),(32,32),(48,48),(64,64),(128,128),(256,256)])
    (folder / "app-icon.svg").write_text(svg, encoding="utf-8")
    print(f"Prepared {app} icon")

art = Image.open(BRANDING / "vargo_pdf_pro_installer_branding.png").convert("RGB")
wix = ROOT / "WixInstaller"
# Fit artwork without stretching; keep WiX's expected bitmap dimensions.
# WiX renders the heading and description in dark text over this bitmap.
banner = Image.new("RGB", (493,58), "#F2F6FC")
mark = ImageOps.contain(logo, (150,54), Image.Resampling.LANCZOS)
banner.paste(mark, (493-mark.width-12, (58-mark.height)//2), mark)
banner.save(wix / "vargo-banner.bmp")
dialog = Image.new("RGB", (493,312), "white")
panel = Image.new("RGB", (164,312), "#102B50")
mark = ImageOps.contain(art, (156,300), Image.Resampling.LANCZOS)
panel.paste(mark, ((164-mark.width)//2,(312-mark.height)//2))
dialog.paste(panel, (0,0))
dialog.save(wix / "vargo-dialog.bmp")
print("Prepared WiX banner and dialog")
