package com.feri.coco;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** The paired tasks: up to SLOTS tasks, each a list of steps. Saved as JSON in preferences. */
final class Flow {

    static final int SLOTS = 5;

    static final String TAP = "tap";          // tap the template if it is visible
    static final String TAP_ALL = "tapall";   // tap every match (collectors)
    static final String WAIT_TPL = "waittpl"; // wait until the template is visible
    static final String XY = "xy";            // tap a fixed point
    static final String WAIT = "wait";        // pause
    static final String SWIPE = "swipe";      // drag

    static final class Step {
        String type;
        String tpl;
        boolean must;
        int x, y, x2, y2;
        int sw, sh; // screen size when it was paired
        long ms;

        JSONObject toJson() throws Exception {
            JSONObject o = new JSONObject();
            o.put("t", type);
            if (tpl != null) o.put("tpl", tpl);
            o.put("must", must);
            o.put("x", x).put("y", y).put("x2", x2).put("y2", y2);
            o.put("sw", sw).put("sh", sh).put("ms", ms);
            return o;
        }

        static Step fromJson(JSONObject o) {
            Step s = new Step();
            s.type = o.optString("t");
            s.tpl = o.has("tpl") ? o.optString("tpl") : null;
            s.must = o.optBoolean("must");
            s.x = o.optInt("x");
            s.y = o.optInt("y");
            s.x2 = o.optInt("x2");
            s.y2 = o.optInt("y2");
            s.sw = o.optInt("sw");
            s.sh = o.optInt("sh");
            s.ms = o.optLong("ms");
            return s;
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("coco", Context.MODE_PRIVATE);
    }

    static synchronized List<Step> load(Context c, int slot) {
        List<Step> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("slot" + slot, "[]"));
            for (int i = 0; i < a.length(); i++) out.add(Step.fromJson(a.getJSONObject(i)));
        } catch (Exception ignored) {
        }
        return out;
    }

    static synchronized void save(Context c, int slot, List<Step> steps) {
        try {
            JSONArray a = new JSONArray();
            for (Step s : steps) a.put(s.toJson());
            prefs(c).edit().putString("slot" + slot, a.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    static synchronized void add(Context c, int slot, Step s) {
        List<Step> l = load(c, slot);
        l.add(s);
        save(c, slot, l);
    }

    static synchronized void clear(Context c, int slot) {
        for (Step s : load(c, slot)) {
            if (s.tpl != null) tplFile(c, s.tpl).delete();
        }
        save(c, slot, new ArrayList<Step>());
    }

    static File tplFile(Context c, String name) {
        File d = new File(c.getFilesDir(), "tpl");
        if (!d.exists()) d.mkdirs();
        return new File(d, name + ".png");
    }

    static int intPref(Context c, String key, int def) {
        return prefs(c).getInt(key, def);
    }

    static void setIntPref(Context c, String key, int v) {
        prefs(c).edit().putInt(key, v).apply();
    }
}
