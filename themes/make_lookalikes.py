"""Builds iOS-style and One UI-style Rboard themes from the Aurora Glass template.
Output: custom/Lookalikes.pack (one pack, four themes) plus each theme zip."""
import json, os, re, shutil, zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
TPL = os.path.join(HERE, "aurora_glass")

THEMES = [
    dict(slug="iOS_Style_Light", name="iOS Style Light", light=True, radius=6,
         bg="#d1d4da", key="#ffffff", key_p="#bcc0c7", sec="#abb1ba", sec_p="#ffffff",
         label="#000000", accent="#007aff", accent_p="#0062cc", action_icon="#ffffff",
         shadow="#898a8d", elevation=2),
    dict(slug="iOS_Style_Dark", name="iOS Style Dark", light=False, radius=6,
         bg="#262628", key="#646466", key_p="#3f3f41", sec="#3f3f41", sec_p="#646466",
         label="#ffffff", accent="#0a84ff", accent_p="#0060df", action_icon="#ffffff",
         shadow="#0c0c0c", elevation=2),
    dict(slug="One_UI_Style_Light", name="One UI Style Light", light=True, radius=12,
         bg="#f1f1f4", key="#ffffff", key_p="#dadadf", sec="#e1e2e7", sec_p="#cacbd1",
         label="#1a1a1a", accent="#e1e2e7", accent_p="#cacbd1", action_icon="#1a1a1a",
         shadow=None, elevation=0),
    dict(slug="One_UI_Style_Dark", name="One UI Style Dark", light=False, radius=12,
         bg="#171717", key="#2f2f2f", key_p="#454545", sec="#242424", sec_p="#3a3a3a",
         label="#f5f5f5", accent="#242424", accent_p="#3a3a3a", action_icon="#f5f5f5",
         shadow=None, elevation=0),
]


def build(t, out_dir):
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

    open(os.path.join(d, "variables.css"), "w").write(
        f"@def web_color_bg {t['bg']};\n"
        f"@def web_color_label {t['label']};\n"
        f"@def web_color_accent {t['accent']};\n"
        f"@def web_color_accent_pressed {t['accent_p']};\n"
        f"@def web_color_key_bg {t['key']};\n"
        f"@def web_color_key_bg_pressed {t['key_p']};\n"
        f"@def web_color_secondary_key_bg {t['sec']};\n"
        f"@def web_color_secondary_key_bg_pressed {t['sec_p']};\n")

    extra = [f"/* {t['name']} */",
             ".navbar, .navbar.for-one-handed, .navbar-overlay {",
             f"    background_color: {t['bg']};", "}",
             ".icon.for-action-key, .icon.for-action-key:pressed,",
             ".icon.for-action-key.for-action-default-key,",
             ".icon.for-action-key.for-action-default-key:pressed {",
             f"    color: {t['action_icon']};", "}"]
    if t["shadow"]:
        # iOS keys sit on a thin dark shadow along their bottom edge
        extra += [".keytop, .keytop.for-space-bar {",
                  f"    elevation: {t['elevation']};",
                  f"    shadow_color: {t['shadow']};", "}"]
    open(os.path.join(d, "extra.css"), "w").write("\n".join(extra) + "\n")

    meta = {
        "format_version": 3,
        "id": "pixelboard_" + t["slug"].lower(),
        "name": t["name"],
        "prefer_key_border": True,
        "lock_key_border": False,
        "is_light_theme": t["light"],
        "style_sheets": ["variables.css", "style_sheet_md2.css", "extra.css"],
        "flavors": [{"type": "BORDER", "style_sheets": ["style_sheet_md2_border.css", "extra.css"]}],
    }
    open(os.path.join(d, "metadata.json"), "w").write(json.dumps(meta, indent=2))

    zp = os.path.join(out_dir, t["slug"] + ".zip")
    with zipfile.ZipFile(zp, "w", zipfile.ZIP_STORED) as z:
        for f in sorted(os.listdir(d)):
            z.write(os.path.join(d, f), f)
    return zp


if __name__ == "__main__":
    out = os.path.join(HERE, "lookalikes")
    os.makedirs(out, exist_ok=True)
    zips = [build(t, out) for t in THEMES]
    pack = os.path.join(HERE, "Lookalikes.pack")
    with zipfile.ZipFile(pack, "w", zipfile.ZIP_STORED) as z:
        z.writestr("pack.meta", "name=\nauthor=PixelBoard test\n")
        for zp in zips:
            z.write(zp, os.path.basename(zp))
    print(pack)
