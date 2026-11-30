package dev.peanuts.controls;

import android.content.SharedPreferences;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * PEANUTS: per-button layout state for TouchControls (position offset in physical layout units,
 * individual scale, individual opacity or inherited global opacity, and per-button visibility).
 * Persisted in the shared {@code touch_controls} preferences per screen shape ({@code prof}),
 * using {@code commit()} so both the launcher and {@code :game} processes stay synchronized.
 */
public final class ControlLayout {
    public static final float MIN_SCALE = 0.50f;
    public static final float MAX_SCALE = 2.00f;
    public static final float MIN_OPACITY = 0.10f;
    public static final float MAX_OPACITY = 1.00f;

    public static final class Entry {
        public float dx;
        public float dy;
        public float scale = 1f;
        /** Individual opacity in [0.10, 1.00], or {@code < 0} to inherit the global opacity. */
        public float opacity = -1f;
        public boolean hidden;

        public boolean isDefault() {
            return Math.abs(dx) < 0.01f && Math.abs(dy) < 0.01f
                    && Math.abs(scale - 1f) < 0.005f
                    && opacity < 0f
                    && !hidden;
        }

        public Entry copy() {
            Entry c = new Entry();
            c.dx = dx;
            c.dy = dy;
            c.scale = scale;
            c.opacity = opacity;
            c.hidden = hidden;
            return c;
        }
    }

    private final Map<String, Entry> entries = new HashMap<>();
    private Map<String, Entry> savedSnapshot;

    public Entry get(String key) {
        Entry e = entries.get(key);
        if (e == null) {
            e = new Entry();
            entries.put(key, e);
        }
        return e;
    }

    public boolean isHidden(String key) {
        Entry e = entries.get(key);
        return e != null && e.hidden;
    }

    public float effectiveOpacity(String key, float globalOpacity) {
        Entry e = entries.get(key);
        if (e != null && e.opacity >= 0f) return clamp(e.opacity, MIN_OPACITY, MAX_OPACITY);
        return clamp(globalOpacity, MIN_OPACITY, MAX_OPACITY);
    }

    public boolean hasPerButtonOpacity(String key) {
        Entry e = entries.get(key);
        return e != null && e.opacity >= 0f;
    }

    public boolean hasCustom() {
        for (Entry e : entries.values()) {
            if (!e.isDefault()) return true;
        }
        return false;
    }

    public void resetOne(String key) {
        entries.put(key, new Entry());
    }

    public void resetAll() {
        entries.clear();
    }

    public void snapshot() {
        savedSnapshot = new HashMap<>();
        for (Map.Entry<String, Entry> it : entries.entrySet()) {
            savedSnapshot.put(it.getKey(), it.getValue().copy());
        }
    }

    public void restoreSnapshot() {
        if (savedSnapshot == null) return;
        entries.clear();
        for (Map.Entry<String, Entry> it : savedSnapshot.entrySet()) {
            entries.put(it.getKey(), it.getValue().copy());
        }
        savedSnapshot = null;
    }

    public void clearSnapshot() {
        savedSnapshot = null;
    }

    /**
     * Loads per-button settings for screen shape {@code prof}.
     *
     * @return {@code true} if no v2 per-button layout exists yet for this screen shape (caller may migrate legacy group offsets).
     */
    public boolean load(SharedPreferences prefs, String prof, String[] keys, int count) {
        entries.clear();
        if (prof == null || prefs == null) return false;
        boolean hasV2 = prefs.getBoolean("ctrl_v2@" + prof, false);
        if (!hasV2) return true;
        for (int i = 0; i < count; i++) {
            String key = keys[i];
            if (key == null) continue;
            String raw = prefs.getString("ctrl_" + key + "@" + prof, null);
            Entry e = new Entry();
            if (raw != null && !raw.isEmpty()) {
                String[] p = raw.trim().split("\\s+");
                try {
                    if (p.length >= 3) {
                        e.dx = Float.parseFloat(p[0]);
                        e.dy = Float.parseFloat(p[1]);
                        e.scale = clamp(Float.parseFloat(p[2]), MIN_SCALE, MAX_SCALE);
                    }
                    if (p.length >= 4) {
                        float op = Float.parseFloat(p[3]);
                        e.opacity = op < 0f ? -1f : clamp(op, MIN_OPACITY, MAX_OPACITY);
                    }
                    if (p.length >= 5) {
                        e.hidden = "1".equals(p[4]) || "true".equalsIgnoreCase(p[4]);
                    }
                } catch (RuntimeException ignored) {
                    e = new Entry();
                }
            }
            entries.put(key, e);
        }
        return false;
    }

    /**
     * One-time migration from upstream's 6-group offsets ({@code group<0..5>@<prof>}) into individual button entries
     * so existing user customizations carry over seamlessly.
     */
    public void migrateLegacy(SharedPreferences prefs, String prof, String[] keys, int[] groups,
                              float[] baseX, float[] baseY, int count, int groupCount, float u) {
        if (prefs == null || prof == null || u <= 0f) return;
        float[] gdx = new float[groupCount], gdy = new float[groupCount], gsc = new float[groupCount];
        boolean any = false;
        for (int g = 0; g < groupCount; g++) {
            String raw = prefs.getString("group" + g + "@" + prof, "0 0 1");
            String[] v = raw.split(" ");
            try {
                gdx[g] = Float.parseFloat(v[0]);
                gdy[g] = Float.parseFloat(v[1]);
                gsc[g] = clamp(Float.parseFloat(v[2]), MIN_SCALE, MAX_SCALE);
            } catch (RuntimeException ignored) {
                gdx[g] = 0f; gdy[g] = 0f; gsc[g] = 1f;
            }
            if (Math.abs(gdx[g]) > 0.01f || Math.abs(gdy[g]) > 0.01f || Math.abs(gsc[g] - 1f) > 0.005f) any = true;
        }
        if (!any) return;
        for (int g = 0; g < groupCount; g++) {
            float sx = 0f, sy = 0f;
            int k = 0;
            for (int i = 0; i < count; i++) {
                if (groups[i] == g) { sx += baseX[i]; sy += baseY[i]; k++; }
            }
            if (k == 0) continue;
            float mx = sx / k, my = sy / k, sc = gsc[g];
            for (int i = 0; i < count; i++) {
                if (groups[i] != g || keys[i] == null) continue;
                Entry e = get(keys[i]);
                float nx = mx + (baseX[i] - mx) * sc + gdx[g] * u;
                float ny = my + (baseY[i] - my) * sc + gdy[g] * u;
                e.dx = (nx - baseX[i]) / u;
                e.dy = (ny - baseY[i]) / u;
                e.scale = sc;
            }
        }
    }

    public void save(SharedPreferences prefs, String prof, String[] keys, int count) {
        if (prefs == null || prof == null) return;
        SharedPreferences.Editor ed = prefs.edit();
        ed.putBoolean("ctrl_v2@" + prof, true);
        for (int i = 0; i < count; i++) {
            String key = keys[i];
            if (key == null) continue;
            Entry e = get(key);
            if (e.isDefault()) {
                ed.remove("ctrl_" + key + "@" + prof);
            } else {
                String line = String.format(Locale.ROOT, "%.2f %.2f %.3f %.3f %d",
                        e.dx, e.dy, clamp(e.scale, MIN_SCALE, MAX_SCALE),
                        e.opacity < 0f ? -1f : clamp(e.opacity, MIN_OPACITY, MAX_OPACITY),
                        e.hidden ? 1 : 0);
                ed.putString("ctrl_" + key + "@" + prof, line);
            }
        }
        ed.commit();
    }

    public static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
