package dev.sbkit;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/** One persisted, GUI-editable value. The settings screen renders these by type, so features never touch the GUI. */
public abstract class Setting<T> {
    public final String key, label;
    /** Hide the row (e.g. when another setting selects a different group). */
    public BooleanSupplier visible = () -> true;
    /** Optional accent bar on the row while this returns true. */
    public BooleanSupplier highlight;
    private T value;

    private Setting(String key, String label, T def) { this.key = key; this.label = label; this.value = def; }

    public T get() { return value; }
    public void set(T v) { value = v; }
    abstract JsonElement toJson();
    abstract void fromJson(JsonElement e);

    public static final class Bool extends Setting<Boolean> {
        public Bool(String key, String label, boolean def) { super(key, label, def); }
        JsonElement toJson() { return new JsonPrimitive(get()); }
        void fromJson(JsonElement e) { set(e.getAsBoolean()); }
    }

    public static final class Int extends Setting<Integer> {
        public final int min, max, step;
        public Int(String key, String label, int def, int min, int max, int step) {
            super(key, label, def); this.min = min; this.max = max; this.step = step;
        }
        /** Slider position 0..1 to a value. Squared curve (fine control at the low end), snapped to step. Same as fastleap 1.0.0. */
        public int fromFraction(double t) {
            t = Math.max(0, Math.min(1, t));
            int v = (int) Math.round((min + (max - min) * t * t) / step) * step;
            return Math.max(min, Math.min(max, v));
        }
        @Override public void set(Integer v) { super.set(Math.max(min, Math.min(max, v))); }
        JsonElement toJson() { return new JsonPrimitive(get()); }
        void fromJson(JsonElement e) { set(e.getAsInt()); }
    }

    public static final class Text extends Setting<String> {
        public Text(String key, String label, String def) { super(key, label, def); }
        JsonElement toJson() { return new JsonPrimitive(get()); }
        void fromJson(JsonElement e) { set(e.getAsString()); }
    }

    /** A list of block ids ("minecraft:stone"), block tags ("#c:glass_panes") or "*" for every block. */
    public static final class Blocks extends Setting<List<String>> {
        public Blocks(String key, String label, List<String> def) { super(key, label, def); }

        /** The stored form of what was typed, with "minecraft:" filled in; null if it cannot be an id. */
        public static String id(String typed) {
            String s = typed.trim().toLowerCase(java.util.Locale.ROOT);
            if (s.equals("*")) return s;
            String tag = s.startsWith("#") ? "#" : "";
            s = s.substring(tag.length());
            if (!s.contains(":")) s = "minecraft:" + s;
            return s.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") ? tag + s : null;
        }

        /** Replaces the list instead of changing it, so a reader can spot a change by identity. */
        @Override public void set(List<String> v) {
            super.set(v.stream().map(Blocks::id).filter(java.util.Objects::nonNull).distinct().toList());
        }
        public void add(String entry) { var l = new ArrayList<>(get()); l.add(entry); set(l); }
        public void remove(String entry) { var l = new ArrayList<>(get()); l.remove(entry); set(l); }
        JsonElement toJson() { var a = new JsonArray(); get().forEach(a::add); return a; }
        void fromJson(JsonElement e) {
            var l = new ArrayList<String>();
            e.getAsJsonArray().forEach(x -> l.add(x.getAsString()));
            set(l);
        }
    }

    public static final class Choice extends Setting<String> {
        public final List<String> options;
        public Choice(String key, String label, String def, List<String> options) {
            super(key, label, def); this.options = options;
        }
        public void cycle() { set(options.get((options.indexOf(get()) + 1) % options.size())); }
        JsonElement toJson() { return new JsonPrimitive(get()); }
        void fromJson(JsonElement e) { if (options.contains(e.getAsString())) set(e.getAsString()); }
    }
}
