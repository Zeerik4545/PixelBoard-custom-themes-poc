package com.akshaykadam.pixelboard.themes;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.MenuItem;
import android.widget.ImageView;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Test build: imports Rboard-style Gboard themes (.pack or .zip) into the
 * keyboard's own files dir and selects them via the stock theme preference.
 * Gboard's ThemePackageManager already loads "files:<name>.zip" packages
 * containing metadata.json + CSS style sheets.
 */
public class ThemeImportActivity extends Activity {
    private static final String TAG = "PixelBoardThemes";
    private static final int REQ_PICK = 4101;
    private static final String PREFIX = "rboard_";
    private static final String PREF_THEME = "additional_keyboard_theme";
    private static final String PREF_RECENT = "recent_theme_spec_json_array";
    private static final long MAX_BYTES = 30L * 1024 * 1024;

    private static final String PREVIEW_DIR = "rboard_previews";

    private LinearLayout list;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        Intent in = getIntent();
        if (savedInstanceState == null && in != null) {
            Uri data = in.getData();
            if (data == null && Intent.ACTION_SEND.equals(in.getAction())) {
                data = in.getParcelableExtra(Intent.EXTRA_STREAM);
            }
            if (data != null) {
                importFrom(data);
            }
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void buildUi() {
        if (getActionBar() != null) {
            getActionBar().setTitle("Custom themes");
            getActionBar().setDisplayHomeAsUpEnabled(true);
        }
        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(24));
        scroll.addView(root);

        TextView sub = new TextView(this);
        sub.setText("Import Rboard theme packs (.pack or .zip). Tap a theme to apply it, long-press to delete it.");
        sub.setPadding(dp(4), 0, dp(4), dp(12));
        root.addView(sub);

        Button importBtn = new Button(this);
        importBtn.setText("Import theme file");
        importBtn.setAllCaps(false);
        importBtn.setOnClickListener(v -> pick());
        root.addView(importBtn);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(16), 0, 0);
        root.addView(list);

        setContentView(scroll);
        refreshList();
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    private void refreshList() {
        list.removeAllViews();
        String active = gboardTheme();
        File[] files = getApplicationContext().getFilesDir().listFiles(
                (d, n) -> n.startsWith(PREFIX) && n.endsWith(".zip"));
        if (files == null || files.length == 0) {
            TextView empty = new TextView(this);
            empty.setText("No custom themes yet.");
            empty.setPadding(dp(4), 0, 0, 0);
            list.addView(empty);
            return;
        }
        Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        TextView header = new TextView(this);
        header.setText("Installed (" + files.length + ")");
        header.setTextSize(16);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setPadding(dp(4), 0, 0, dp(8));
        list.addView(header);

        LinearLayout row = null;
        for (int i = 0; i < files.length; i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                list.addView(row);
            }
            row.addView(card(files[i], active), cellParams());
        }
        if (files.length % 2 == 1) row.addView(new View(this), cellParams());
    }

    private LinearLayout.LayoutParams cellParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(4), dp(4), dp(4), dp(8));
        return lp;
    }

    private View card(File f, String active) {
        final String id = "files:" + f.getName();
        final boolean on = id.equals(active);
        final String label = prettyName(f.getName());

        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setPadding(dp(6), dp(6), dp(6), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(14));
        bg.setColor(0x14808080);
        if (on) bg.setStroke(dp(3), accentColor());
        cell.setBackground(bg);

        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        img.setClipToOutline(true);
        GradientDrawable ib = new GradientDrawable();
        ib.setCornerRadius(dp(10));
        ib.setColor(0x22808080);
        img.setBackground(ib);
        cell.addView(img, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(104)));

        TextView name = new TextView(this);
        name.setText(on ? "✓ " + label : label);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setPadding(dp(4), dp(6), dp(4), 0);
        if (on) name.setTypeface(Typeface.DEFAULT_BOLD);
        cell.addView(name);

        cell.setOnClickListener(v -> {
            applyTheme(id);
            refreshList();
            toast("Applied " + label);
        });
        cell.setOnLongClickListener(v -> {
            new AlertDialog.Builder(this)
                    .setTitle("Delete " + label + "?")
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton("Delete", (d, w) -> deleteTheme(f, id))
                    .show();
            return true;
        });

        worker.execute(() -> {
            Bitmap b = loadPreview(f);
            if (b != null) main.post(() -> img.setImageBitmap(b));
        });
        return cell;
    }

    private int accentColor() {
        android.util.TypedValue tv = new android.util.TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.colorAccent, tv, true)) return tv.data;
        return 0xFF4C8DF6;
    }

    private void deleteTheme(File f, String id) {
        if (id.equals(gboardTheme())) {
            Object g = gboardPrefs();
            try {
                if (g != null) g.getClass().getMethod("i", String.class, String.class).invoke(g, PREF_THEME, "");
            } catch (Throwable ignored) {
            }
            prefs().edit().remove(PREF_THEME).apply();
        }
        //noinspection ResultOfMethodCallIgnored
        f.delete();
        //noinspection ResultOfMethodCallIgnored
        previewFile(f.getName()).delete();
        refreshList();
    }

    // ---------- previews ----------

    private File previewFile(String zipName) {
        File dir = new File(getApplicationContext().getFilesDir(), PREVIEW_DIR);
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return new File(dir, zipName.substring(0, zipName.length() - 4) + ".img");
    }

    /** Pack-supplied preview if we saved one, otherwise one drawn from the theme's colours (cached). */
    private Bitmap loadPreview(File zip) {
        File pf = previewFile(zip.getName());
        try {
            if (pf.exists()) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inSampleSize = 2;
                Bitmap b = BitmapFactory.decodeFile(pf.getAbsolutePath(), o);
                if (b != null) return b;
            }
            Bitmap b = renderPreview(unzip(readAll(new java.io.FileInputStream(zip))));
            try (FileOutputStream fos = new FileOutputStream(pf)) {
                b.compress(Bitmap.CompressFormat.PNG, 100, fos);
            }
            return b;
        } catch (Throwable t) {
            Log.w(TAG, "Preview failed for " + zip.getName(), t);
            return null;
        }
    }

    private static final Pattern DEF = Pattern.compile("@def\\s+(web_color_[a-z_]+)\\s+(#[0-9a-fA-F]{3,8})");
    private static final Pattern RULE = Pattern.compile("([^{}]+)\\{([^}]*)\\}");

    private static Integer parseColor(String hex) {
        if (hex == null) return null;
        String h = hex.trim();
        if (h.startsWith("#")) h = h.substring(1);
        try {
            if (h.length() == 3) h = "" + h.charAt(0) + h.charAt(0) + h.charAt(1) + h.charAt(1) + h.charAt(2) + h.charAt(2);
            if (h.length() == 6) return 0xFF000000 | (int) Long.parseLong(h, 16);
            if (h.length() == 8) { // CSS order RRGGBBAA
                long v = Long.parseLong(h, 16);
                return (int) (((v & 0xFF) << 24) | (v >>> 8));
            }
        } catch (NumberFormatException ignored) {
        }
        return null;
    }

    /** Finds a property in the first rule whose selector contains `selector`. */
    private static String prop(String css, String selector, String name) {
        Matcher m = RULE.matcher(css);
        while (m.find()) {
            if (!m.group(1).contains(selector)) continue;
            for (String decl : m.group(2).split(";")) {
                int c = decl.indexOf(':');
                if (c > 0 && decl.substring(0, c).trim().equals(name)) {
                    return decl.substring(c + 1).trim();
                }
            }
        }
        return null;
    }

    private static Bitmap renderPreview(Map<String, byte[]> e) {
        StringBuilder all = new StringBuilder();
        for (Map.Entry<String, byte[]> x : e.entrySet()) {
            if (x.getKey().endsWith(".css")) all.append(new String(x.getValue(), StandardCharsets.UTF_8)).append('\n');
        }
        String css = all.toString().replaceAll("(?s)/\\*.*?\\*/", "");
        Map<String, Integer> v = new java.util.HashMap<>();
        Matcher m = DEF.matcher(css);
        while (m.find()) {
            Integer c = parseColor(m.group(2));
            if (c != null) v.put(m.group(1), c);
        }
        Integer bg = v.get("web_color_bg");
        if (bg == null) bg = parseColor(prop(css, ".keyboard-background", "background_color"));
        if (bg == null) bg = 0xFF202124;
        Integer key = v.get("web_color_key_bg");
        if (key == null) key = parseColor(prop(css, ".key", "background_color"));
        if (key == null) key = blend(bg, isDark(bg) ? 0xFFFFFFFF : 0xFF000000, 0.12f);
        Integer sec = v.get("web_color_secondary_key_bg");
        if (sec == null) sec = blend(key, bg, 0.5f);
        Integer acc = v.get("web_color_accent");
        if (acc == null) acc = sec;
        Integer lab = v.get("web_color_label");
        if (lab == null) lab = parseColor(prop(css, ".label", "color"));
        if (lab == null) lab = isDark(key) ? 0xFFF1F3F4 : 0xFF202124;

        int W = 810, H = 540;
        Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(bg);

        String ref = prop(css, ".keyboard-background", "background_image_ref");
        if (ref != null) {
            byte[] img = e.get(ref.replace("\"", "").replace("'", "").trim());
            Bitmap bi = img == null ? null : BitmapFactory.decodeByteArray(img, 0, img.length);
            if (bi != null) {
                float s = Math.max((float) W / bi.getWidth(), (float) H / bi.getHeight());
                int sw = Math.round(W / s), sh = Math.round(H / s);
                int sx = (bi.getWidth() - sw) / 2, sy = bi.getHeight() - sh;
                c.drawBitmap(bi, new Rect(sx, Math.max(0, sy), sx + sw, Math.max(0, sy) + sh), new Rect(0, 0, W, H), null);
            }
        }

        Paint kp = new Paint(Paint.ANTI_ALIAS_FLAG);
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(lab);
        tp.setTextSize(34);
        tp.setTextAlign(Paint.Align.CENTER);
        float pad = 12, gap = 10, top = 70, rowH = (H - top - pad - gap * 3) / 4f, kw = (W - pad * 2 - gap * 9) / 10f;
        String[] rows = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};
        // suggestion strip
        tp.setTextSize(28);
        c.drawText("the", W / 6f, 46, tp);
        c.drawText("I", W / 2f, 46, tp);
        c.drawText("and", W * 5 / 6f, 46, tp);
        tp.setTextSize(34);
        for (int r = 0; r < 4; r++) {
            float y = top + r * (rowH + gap);
            if (r < 3) {
                String keys = rows[r];
                float x = pad + (10 - keys.length() - (r == 2 ? 3 : 0)) * (kw + gap) / 2f;
                if (r == 2) {
                    key(c, kp, tp, pad, y, kw * 1.5f + gap * 0.5f, rowH, sec, "⇧");
                    x = pad + kw * 1.5f + gap * 1.5f;
                }
                for (int i = 0; i < keys.length(); i++) {
                    key(c, kp, tp, x, y, kw, rowH, key, String.valueOf(keys.charAt(i)));
                    x += kw + gap;
                }
                if (r == 2) key(c, kp, tp, W - pad - kw * 1.5f - gap * 0.5f, y, kw * 1.5f + gap * 0.5f, rowH, sec, "⌫");
            } else {
                float x = pad;
                key(c, kp, tp, x, y, kw * 1.5f + gap * 0.5f, rowH, sec, "?123");
                x += kw * 1.5f + gap * 1.5f;
                key(c, kp, tp, x, y, kw, rowH, sec, ",");
                x += kw + gap;
                float space = W - pad - x - (kw + gap) - (kw * 1.5f + gap * 0.5f) - gap;
                key(c, kp, tp, x, y, space, rowH, key, "");
                x += space + gap;
                key(c, kp, tp, x, y, kw, rowH, sec, ".");
                x += kw + gap;
                key(c, kp, tp, x, y, W - pad - x, rowH, acc, "↵");
            }
        }
        return b;
    }

    private static void key(Canvas c, Paint kp, Paint tp, float x, float y, float w, float h, int color, String label) {
        kp.setColor(color);
        c.drawRoundRect(new RectF(x, y, x + w, y + h), 14, 14, kp);
        if (!label.isEmpty()) {
            float size = tp.getTextSize();
            if (label.length() > 2) tp.setTextSize(size * 0.7f);
            Paint.FontMetrics fm = tp.getFontMetrics();
            c.drawText(label, x + w / 2f, y + h / 2f - (fm.ascent + fm.descent) / 2f, tp);
            tp.setTextSize(size);
        }
    }

    private static boolean isDark(int c) {
        return (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000 < 128;
    }

    private static int blend(int a, int b, float t) {
        return Color.rgb(
                Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    private static String prettyName(String file) {
        String s = file.substring(PREFIX.length(), file.length() - 4).replace('_', ' ');
        return s.isEmpty() ? file : s;
    }

    private void pick() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, REQ_PICK);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK && resultCode == RESULT_OK && data != null && data.getData() != null) {
            importFrom(data.getData());
        }
    }

    /** Device-protected default prefs: the same file Gboard's main process uses. */
    private SharedPreferences prefs() {
        Context app = getApplicationContext();
        Context dps = app.createDeviceProtectedStorageContext();
        Context c = dps != null ? dps : app;
        return c.getSharedPreferences(app.getPackageName() + "_preferences", MODE_PRIVATE);
    }

    private void importFrom(Uri uri) {
        try {
            byte[] bytes = readAll(getContentResolver().openInputStream(uri));
            String fallback = displayName(uri);
            Map<String, byte[]> entries = unzip(bytes);
            List<String> imported = new ArrayList<>();

            if (entries.containsKey("metadata.json")) {
                String saved = save(bytes, themeName(entries, fallback));
                imported.add(saved);
                savePreview(saved.substring(6), null);
            } else {
                String packName = packMetaName(entries.get("pack.meta"));
                for (Map.Entry<String, byte[]> e : entries.entrySet()) {
                    if (!e.getKey().toLowerCase(Locale.US).endsWith(".zip")) continue;
                    Map<String, byte[]> inner;
                    try {
                        inner = unzip(e.getValue());
                    } catch (IOException ex) {
                        continue;
                    }
                    if (!inner.containsKey("metadata.json")) continue;
                    String base = e.getKey();
                    base = base.substring(base.lastIndexOf('/') + 1, base.length() - 4);
                    String n = (packName != null && countZips(entries) == 1) ? packName : base;
                    String saved = save(e.getValue(), n);
                    imported.add(saved);
                    String stem = e.getKey().substring(0, e.getKey().length() - 4);
                    byte[] prev = null;
                    for (String cand : new String[]{stem, stem + ".png", stem + ".jpg", stem + ".webp"}) {
                        if (entries.containsKey(cand)) { prev = entries.get(cand); break; }
                    }
                    savePreview(saved.substring(6), prev);
                }
            }

            if (imported.isEmpty()) {
                toast("No Gboard theme found in this file (needs metadata.json).");
                return;
            }
            applyTheme(imported.get(0));
            toast("Imported " + imported.size() + " theme(s) and applied "
                    + prettyName(imported.get(0).substring(6)));
            refreshList();
        } catch (Exception ex) {
            Log.e(TAG, "Import failed", ex);
            toast("Import failed: " + ex.getMessage());
        }
    }

    private static int countZips(Map<String, byte[]> entries) {
        int n = 0;
        for (String k : entries.keySet()) {
            if (k.toLowerCase(Locale.US).endsWith(".zip")) n++;
        }
        return n;
    }

    /** Stores the pack's own preview picture, or clears a stale one so it is drawn again. */
    private void savePreview(String zipName, byte[] img) {
        File pf = previewFile(zipName);
        //noinspection ResultOfMethodCallIgnored
        pf.delete();
        if (img == null) return;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(img, 0, img.length, o);
        if (o.outWidth <= 0) return;
        try (FileOutputStream fos = new FileOutputStream(pf)) {
            fos.write(img);
        } catch (IOException ex) {
            Log.w(TAG, "Could not save preview", ex);
        }
    }

    private String save(byte[] zipBytes, String name) throws IOException {
        String slug = name.trim().replaceAll("[^A-Za-z0-9]+", "_").replaceAll("^_+|_+$", "");
        if (slug.isEmpty()) slug = "theme_" + System.currentTimeMillis();
        File out = new File(getApplicationContext().getFilesDir(), PREFIX + slug + ".zip");
        try (FileOutputStream fos = new FileOutputStream(out)) {
            fos.write(zipBytes);
        }
        Log.i(TAG, "Saved theme " + out.getAbsolutePath());
        return "files:" + out.getName();
    }

    private void applyTheme(String id) {
        SharedPreferences p = prefs();
        JSONArray recent = new JSONArray();
        try {
            recent.put(new JSONObject().put(PREF_THEME, id));
            JSONArray old = new JSONArray(p.getString(PREF_RECENT, "[]"));
            for (int i = 0; i < old.length() && recent.length() < 10; i++) {
                JSONObject o = old.optJSONObject(i);
                if (o != null && !id.equals(o.optString(PREF_THEME))) recent.put(o);
            }
        } catch (Exception ignored) {
        }
        Object g = gboardPrefs();
        if (g != null) {
            try {
                // Gboard 18.8.3 obfuscated: cgm.i(String key, String value) = putString
                g.getClass().getMethod("i", String.class, String.class).invoke(g, PREF_RECENT, recent.toString());
                g.getClass().getMethod("i", String.class, String.class).invoke(g, PREF_THEME, id);
                Log.i(TAG, "Applied theme via Gboard prefs " + id + " -> now " + gboardTheme());
                return;
            } catch (Throwable t) {
                Log.w(TAG, "Gboard prefs write failed, falling back", t);
            }
        }
        p.edit().putString(PREF_THEME, id).putString(PREF_RECENT, recent.toString()).commit();
        Log.i(TAG, "Applied theme via SharedPreferences " + id);
    }

    /** Gboard's own preference singleton (qzm.I(Context) in 18.8.3), or null. */
    private Object gboardPrefs() {
        try {
            Class<?> c = Class.forName("qzm");
            return c.getMethod("I", Context.class).invoke(null, getApplicationContext());
        } catch (Throwable t) {
            Log.w(TAG, "Gboard prefs not found", t);
            return null;
        }
    }

    private String gboardTheme() {
        Object g = gboardPrefs();
        if (g == null) return "(unavailable)";
        try {
            // cgm.d(String key, String def) = getString
            return String.valueOf(g.getClass().getMethod("d", String.class, String.class).invoke(g, PREF_THEME, ""));
        } catch (Throwable t) {
            return "(error " + t + ")";
        }
    }

    private static String themeName(Map<String, byte[]> entries, String fallback) {
        try {
            JSONObject meta = new JSONObject(new String(entries.get("metadata.json"), StandardCharsets.UTF_8));
            String n = meta.optString("name", "");
            if (!n.isEmpty() && !n.startsWith("Rboard Web Theme Creator")) return n;
        } catch (Exception ignored) {
        }
        return fallback;
    }

    private static String packMetaName(byte[] meta) {
        if (meta == null) return null;
        for (String line : new String(meta, StandardCharsets.UTF_8).split("\n")) {
            if (line.startsWith("name=")) {
                String n = line.substring(5).trim();
                return n.isEmpty() ? null : n;
            }
        }
        return null;
    }

    private String displayName(Uri uri) {
        String n = null;
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) n = c.getString(0);
        } catch (Exception ignored) {
        }
        if (n == null) n = uri.getLastPathSegment();
        if (n == null) n = "theme";
        int dot = n.lastIndexOf('.');
        return dot > 0 ? n.substring(0, dot) : n;
    }

    private static Map<String, byte[]> unzip(byte[] bytes) throws IOException {
        Map<String, byte[]> out = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry e;
            boolean any = false;
            while ((e = zis.getNextEntry()) != null) {
                any = true;
                if (e.isDirectory() || e.getName().contains("..")) continue;
                out.put(e.getName(), readAll(zis, false));
            }
            if (!any) throw new IOException("Not a zip file");
        }
        return out;
    }

    private static byte[] readAll(InputStream in) throws IOException {
        if (in == null) throw new IOException("Cannot open file");
        try {
            return readAll(in, true);
        } finally {
            in.close();
        }
    }

    private static byte[] readAll(InputStream in, boolean unused) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int r;
        long total = 0;
        while ((r = in.read(buf)) != -1) {
            total += r;
            if (total > MAX_BYTES) throw new IOException("File too large");
            bos.write(buf, 0, r);
        }
        return bos.toByteArray();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }
}
