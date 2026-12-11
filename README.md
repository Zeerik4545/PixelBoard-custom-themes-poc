# PixelBoard custom themes (proof of concept)

This adds Rboard theme import to [PixelBoard](https://github.com/Akshayykadam/PixelBoard) 1.4.0 (Gboard 18.8.3), with no root.
It was proposed in [PixelBoard#269](https://github.com/Akshayykadam/PixelBoard/issues/269).

<p>
<img width="220" alt="Custom themes row in PixelBoard Settings" src="screenshots/1-settings-entry.png" />
<img width="220" alt="Theme grid with previews" src="screenshots/2-theme-grid.png" />
<img width="220" alt="Custom theme with Expressive look" src="screenshots/3-keyboard-expressive.png" />
</p>

## What it adds

- A **Custom themes** row in PixelBoard Settings, right under Theme.
- An import screen that takes `.pack` or `.zip` files. Multi-theme packs import every theme they contain.
- A two-column grid of installed themes, each with a preview. Packs that ship a preview image use it; otherwise a mini keyboard is drawn from the theme's CSS colours. Tap a card to apply that theme; long-press it to delete.
- Opening a `.pack` or `.zip` from a file manager also imports it.
- Imported themes also show up in Gboard's own Theme → My themes.

Tested on a OnePlus CPH2573 (Android 17) and on an API 37 emulator:
- 57 community themes from 9 packs imported, with no crashes.
- Generated themes, hand-written CSS, custom key icons and light themes all render.
- Expressive look (rounded keys, sunburst buttons) keeps working on top of custom themes.

## How it works

1. Gboard's ThemePackageManager (obfuscated `rsp` in 18.8.3) already loads theme IDs of the form `files:<name>.zip` from the app's own `getFilesDir()`. A theme zip is `metadata.json` plus CSS stylesheets and optional images (format_version ≤ 3).
2. The importer unzips the picked file and copies each theme zip that contains a `metadata.json` to `files/rboard_<name>.zip`. If a pack has a preview image named after the theme, that image is saved to `files/rboard_previews/`.
3. To apply a theme, it writes `additional_keyboard_theme = files:rboard_<name>.zip` and puts the theme at the top of `recent_theme_spec_json_array`. **These writes must go through Gboard's own preferences singleton** (`qzm.I(Context)`, with `cgm.i(key, value)` to put and `cgm.d(key, def)` to get, in 18.8.3). Writing the same SharedPreferences file directly saves the value, but Gboard's in-memory listeners don't fire, so the keyboard doesn't switch until it restarts.
4. Gboard reloads the theme straight away.

The obfuscated names are the only version-specific part. In the PixelBoard patch source they should be resolved through the target-binding system rather than hard-coded. The code falls back to a plain SharedPreferences write if the lookup fails.

## Files

| Path | What it is |
| :--- | :--- |
| `importer/src/.../ThemeImportActivity.java` | The whole feature: import, preview grid, apply and delete. One Activity, no dependencies, about 600 lines. |
| `rebuild.sh` | Builds the test APK on top of the official `PixelBoard-1.4.0.apk` with apktool (details below). |
| `themes/` | Custom themes made for the test, with the Python scripts that generate them. |

What `rebuild.sh` does:
- Compiles the importer to a dex and adds it as an extra `classesN.dex`.
- Registers the activity, and adds the settings row to `res/xml/settings.xml` and `settings_legacy.xml`.
- Removes the API-37 `<memory-budget>` manifest lines, which aapt2 can't handle.
- Points PixelBoard's signature self-check at a locally generated test key, then signs with it.

Requirements: Android SDK build-tools 36, `apktool` 3.x, a JDK and Python 3. The script generates the test keystore on its first run.

## Test build

The [release](../../releases) has a ready-made APK. It's signed with a test key, so it **won't install over an official PixelBoard**: uninstall that first, which wipes PixelBoard's data.

## Themes included

- `Aurora_Glass.zip`: charcoal keys over a soft pink, teal and purple glow.
- `Styles.pack`:
  - Liquid Glass Light, Dark and Sunset: translucent keys over a blurred backdrop.
  - Expressive Lilac, Night, Tangerine and Mint: Material 3 tonal colours.
  - OLED Neon and Paper.
- `Lookalikes.pack`: iOS Style Light and Dark, and One UI Style Light and Dark.

<img width="520" alt="iOS and One UI style themes" src="screenshots/4-ios-oneui-styles.png" />

The `style_sheet_md2*.css` base stylesheets come from the Rboard Web Theme Creator template that community themes use.

## License

GPL-3.0, the same as PixelBoard.
