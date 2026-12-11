// GymSheets notification logic, kept free of Android classes so it can be tested on its own.
// SPDX-License-Identifier: GPL-3.0-or-later
package com.ar52015.gymsheet;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * What the workout notification shows and what its buttons do.
 *
 * The page sends a state: mode ("work" / "rest"), since (ms), target rest (s), and q, the upcoming
 * sets in order. Each queued set says what follows it: "am" (rest or work, i.e. straight on to the
 * next superset exercise) and "rt" (rest seconds). Buttons change the state here and record events
 * the page applies to the log when it next runs.
 */
final class TimerLogic {
    static final String TOGGLE = "toggle", SET = "set", ALL = "all";

    private TimerLogic() { }

    /** Applies a notification button to the state; appends what happened to ev for the page. */
    static void step(JSONObject st, String act, long now, JSONArray ev) throws JSONException {
        if (!st.optBoolean("on")) return;
        if (TOGGLE.equals(act)) {
            String to = rest(st) ? "work" : "rest";
            ev.put(new JSONObject().put("to", to).put("at", now));
            st.put("mode", to).put("since", now).put("target", "rest".equals(to) ? st.optLong("nextRest") : 0);
            if (next(st) == null && "work".equals(to) && !st.optString("label").startsWith("All")) st.put("label", "");
        } else if (ALL.equals(act)) {
            // "Done all": tick off the rest of the stretch block in one go
            JSONObject it = next(st);
            while (it != null && it.optInt("st") == 1) {
                boolean more = "work".equals(it.optString("am"));
                step(st, SET, now, ev);
                if (!more) break;
                it = next(st);
            }
        } else if (SET.equals(act)) {
            JSONObject it = next(st);
            if (it == null) return;
            ev.put(new JSONObject().put("t", "set").put("ex", it.optString("ex")).put("at", now));
            if (it.optBoolean("rep")) it.put("n", it.optInt("n") + 1);
            else {
                JSONArray q = st.getJSONArray("q");
                q.remove(0);
                if (q.length() == 0) st.put("label", "All planned sets done");
            }
            boolean r = !"work".equals(it.optString("am"));
            st.put("mode", r ? "rest" : "work").put("since", now).put("target", r ? it.optLong("rt") : 0).put("nextRest", it.optLong("rt"));
        }
    }

    static boolean rest(JSONObject st) { return "rest".equals(st.optString("mode")); }

    static JSONObject next(JSONObject st) {
        JSONArray q = st.optJSONArray("q");
        return q != null && q.length() > 0 ? q.optJSONObject(0) : null;
    }

    /** Title and text of the timer notification. */
    static String[] view(JSONObject st, boolean over) {
        JSONObject nx = next(st);
        boolean stretch = nx != null && nx.optInt("st") == 1;
        String what = nx == null ? "" : stretch ? nx.optString("blk", "Stretch") + " " + nx.optInt("bi") + "/" + nx.optInt("bn") + " · " + nx.optString("name")
            : nx.optString("name") + " · set " + nx.optInt("n");
        String plan = nx == null ? "" : nx.optString("txt");
        if (rest(st)) {
            long t = st.optLong("target");
            String title = over ? "Rest's up, time to go" : t > 0 ? "Resting · " + mmss(t) + " rest" : "Resting";
            String text = nx != null ? "Next: " + what + (plan.isEmpty() ? "" : " · " + plan) : st.optString("label");
            return new String[]{title, text};
        }
        if (stretch) return new String[]{what, plan + (nx.optString("then").isEmpty() ? "" : " · then " + nx.optString("then"))};
        if (nx != null) return new String[]{what, plan.isEmpty() ? "Exercising" : plan};
        return new String[]{"Exercising", st.optString("label")};
    }

    /** The buttons, in order: label and action. Lock screens show them without unlocking. */
    static String[][] actions(JSONObject st) {
        JSONObject nx = next(st);
        boolean hasNext = nx != null, stretch = hasNext && nx.optInt("st") == 1;
        String blk = stretch ? nx.optString("blk", "Stretch") : "";
        if (rest(st)) return hasNext ? new String[][]{{stretch ? ("Stretch".equals(blk) ? "Start stretching" : "Start " + blk.toLowerCase()) : "Start set", TOGGLE}, {"Log set", SET}} : new String[][]{{"Start exercise", TOGGLE}};
        if (stretch) return new String[][]{{"Stretch".equals(blk) ? "Next stretch" : "Next", SET}, {"Done all", ALL}};
        return hasNext ? new String[][]{{"Done set", SET}, {"Rest", TOGGLE}} : new String[][]{{"Rest", TOGGLE}};
    }

    static String mmss(long s) { return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60); }
}
