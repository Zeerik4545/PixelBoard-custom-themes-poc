"""Design set: Material Expressive, Liquid Glass and a few extras.
Builds custom/styles/<slug>.zip for each theme and custom/Styles.pack with all of them.
Liquid Glass themes use translucent key colours (CSS #RRGGBBAA) over a generated blurred backdrop."""
import json, os, re, shutil, zipfile, random
from PIL import Image, ImageDraw, ImageFilter

HERE = os.path.dirname(os.path.abspath(__file__))
TPL = os.path.join(HERE, "aurora_glass")

THEMES = [
    # ---- Material 3 Expressive: tonal surfaces, bold accent, big radii
    dict(slug="Expressive_Lilac", name="Expressive Lilac", light=True, radius=16,
         bg="#f3edf7", key="#fffbfe", key_p="#e8def8", sec="#e8def8", sec_p="#d0bcff",
         label="#1d1b20", accent="#6750a4", accent_p="#4f378b", action_icon="#ffffff"),
    dict(slug="Expressive_Night", name="Expressive Night", light=False, radius=16,
         bg="#141218", key="#2b2930", key_p="#49454f", sec="#4a4458", sec_p="#625b71",
         label="#e6e0e9", accent="#d0bcff", accent_p="#b69df8", action_icon="#381e72"),
    dict(slug="Expressive_Tangerine", name="Expressive Tangerine", light=True, radius=16,
         bg="#fff1ea", key="#fffaf7", key_p="#ffdbcc", sec="#ffdbcc", sec_p="#ffb693",
         label="#2b1710", accent="#e5541c", accent_p="#b83c0b", action_icon="#ffffff"),
    dict(slug="Expressive_Mint", name="Expressive Mint", light=False, radius=16,
         bg="#0f1512", key="#1f2a24", key_p="#334139", sec="#2e4a3c", sec_p="#3f6150",
         label="#dbe5de", accent="#7fdcae", accent_p="#5fc493", action_icon="#00391f"),
    # ---- Liquid Glass: frosted translucent keys over a blurred colourful backdrop
    dict(slug="Liquid_Glass_Light", name="Liquid Glass Light", light=True, radius=12,
         bg="#e9edf5", key="#ffffffa6", key_p="#ffffffe6", sec="#ffffff59", sec_p="#ffffffa6",
         label="#111111", accent="#0a84ff", accent_p="#0062cc", action_icon="#ffffff",
         glass=dict(base=(232, 236, 245), base2=(214, 222, 236),
                    blobs=[(120, 170, 255), (255, 170, 205), (255, 214, 170), (170, 235, 225)]),
         rim="#ffffffcc"),
    dict(slug="Liquid_Glass_Dark", name="Liquid Glass Dark", light=False, radius=12,
         bg="#14161c", key="#ffffff2e", key_p="#ffffff59", sec="#ffffff17", sec_p="#ffffff40",
         label="#ffffff", accent="#0a84ff", accent_p="#0060df", action_icon="#ffffff",
         glass=dict(base=(22, 24, 32), base2=(12, 13, 18),
                    blobs=[(40, 90, 200), (150, 60, 190), (20, 150, 160), (200, 70, 120)]),
         rim="#ffffff40"),
    dict(slug="Liquid_Glass_Sunset", name="Liquid Glass Sunset", light=False, radius=12,
         bg="#2a1530", key="#ffffff33", key_p="#ffffff66", sec="#ffffff1c", sec_p="#ffffff45",
         label="#ffffff", accent="#ff7a45", accent_p="#e0602c", action_icon="#ffffff",
         glass=dict(base=(60, 25, 70), base2=(30, 14, 40),
                    blobs=[(255, 120, 70), (255, 70, 140), (140, 70, 220), (255, 190, 90)]),
         rim="#ffffff4d"),
    # ---- extras
    dict(slug="OLED_Neon", name="OLED Neon", light=False, radius=10,
         bg="#000000", key="#0d0d0f", key_p="#1f1f24", sec="#000000", sec_p="#1f1f24",
         label="#e8fbff", accent="#00e5ff", accent_p="#00b8cc", action_icon="#001f24",
         rim="#00e5ff55"),
    dict(slug="Paper", name="Paper", light=True, radius=8,
         bg="#f4efe6", key="#fbf8f2", key_p="#e7dfd0", sec="#e7dfd0", sec_p="#d6cbb6",
         label="#2d2a26", accent="#2d2a26", accent_p="#4a453e", action_icon="#fbf8f2"),
]


def backdrop(spec, path, seed):
    """Soft blurred colour field, like the wallpaper glow behind iOS glass."""
    random.seed(seed)
    W, H = 1080, 900
    im = Image.new("RGB", (W, H))
    top, bot = spec["base"], spec["base2"]
    d = ImageDraw.Draw(im)
    for y in range(H):
        t = y / H
        d.line([(0, y), (W, y)], fill=tuple(int(top[i] + (bot[i] - top[i]) * t) for i in range(3)))
    glow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    g = ImageDraw.Draw(glow)
    spots = [(0.15, 0.25), (0.8, 0.2), (0.35, 0.85), (0.85, 0.75)]
    for (cx, cy), col in zip(spots, spec["blobs"]):
        r = random.randint(300, 420)
        x, y = int(cx * W), int(cy * H)
        g.ellipse([x - r, y - r, x + r, y + r], fill=col + (200,))
    glow = glow.filter(ImageFilter.GaussianBlur(150))
    im = Image.alpha_composite(im.convert("RGBA"), glow).convert("RGB")
    im.save(path, optimize=True)


def build(t, out_dir, i):
    d = os.path.join(out_dir, t["slug"])
    shutil.rmtree(d, ignore_errors=True)
    os.makedirs(d)
    md2 = open(os.path.join(TPL, "style_sheet_md2.css")).read()
    md2 = re.sub(r"@def default_background_corner_radius \d+;",
                 f"@def default_background_corner_radius {t['radius']};", md2)
    open(os.path.join(d, "style_sheet_md2.css"), "w").write(md2)
    border = open(os.path.join(TPL, "style_sheet_md2_border.css")).read()
    border = border.replace("background_corner_radius: 8;", f"background_corner_radius: {t['radius']};")
    open(os.path.join(d, "style_sheet_md2_border.css"), "w").write(border)

    open(os.path.join(d, "variables.css"), "w").write("".join(
        f"@def web_color_{k} {t[v]};\n" for k, v in [
            ("bg", "bg"), ("label", "label"), ("accent", "accent"), ("accent_pressed", "accent_p"),
            ("key_bg", "key"), ("key_bg_pressed", "key_p"),
            ("secondary_key_bg", "sec"), ("secondary_key_bg_pressed", "sec_p")]))

    css = [f"/* {t['name']} */",
           ".icon.for-action-key, .icon.for-action-key:pressed,",
           ".icon.for-action-key.for-action-default-key,",
           ".icon.for-action-key.for-action-default-key:pressed {",
           f"    color: {t['action_icon']};", "}"]
    nav = t["bg"]
    if "glass" in t:
        backdrop(t["glass"], os.path.join(d, "background.png"), i)
        b = t["glass"]["base2"]
        nav = "#%02x%02x%02x" % b
        css += [".keyboard-background {",
                f"    background_color: {t['bg']};",
                '    background_image_ref: "background.png";',
                "    background_image_gravity: bottom;",
                "    background_image_scale_mode: fill_horizontal|fill_vertical;", "}",
                ".keyboard-body-area, .keyboard-base-area, .keyboard-header-area, .candidates-area {",
                "    background_color: #00000000;", "}"]
    if t.get("rim"):
        # thin light rim on each key, the glass/neon edge
        css += [".keytop, .keytop.for-space-bar, .keytop:pressed {",
                f"    edge_color: {t['rim']};", "}"]
    css += [".navbar, .navbar.for-one-handed, .navbar-overlay {",
            f"    background_color: {nav};", "}"]
    open(os.path.join(d, "extra.css"), "w").write("\n".join(css) + "\n")

    meta = {"format_version": 3, "id": "pixelboard_" + t["slug"].lower(), "name": t["name"],
            "prefer_key_border": True, "lock_key_border": False, "is_light_theme": t["light"],
            "style_sheets": ["variables.css", "style_sheet_md2.css", "extra.css"],
            "flavors": [{"type": "BORDER", "style_sheets": ["style_sheet_md2_border.css", "extra.css"]}]}
    open(os.path.join(d, "metadata.json"), "w").write(json.dumps(meta, indent=2))

    zp = os.path.join(out_dir, t["slug"] + ".zip")
    with zipfile.ZipFile(zp, "w", zipfile.ZIP_STORED) as z:
        for f in sorted(os.listdir(d)):
            z.write(os.path.join(d, f), f)
    return zp


if __name__ == "__main__":
    out = os.path.join(HERE, "styles")
    os.makedirs(out, exist_ok=True)
    zips = [build(t, out, i) for i, t in enumerate(THEMES)]
    pack = os.path.join(HERE, "Styles.pack")
    with zipfile.ZipFile(pack, "w", zipfile.ZIP_STORED) as z:
        z.writestr("pack.meta", "name=\nauthor=PixelBoard test\n")
        for zp in zips:
            z.write(zp, os.path.basename(zp))
    print(pack, len(zips))
