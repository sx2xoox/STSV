package dev.stsv.core.minigame.ability.kit;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An ability's numbers (its file's {@code params:}), read by the ability's code and written into its lore from the same
 * place, so what a player reads is always what happens. Seconds are numbers like 2.5; {@link #ticks} turns them into
 * game ticks. Asking for a number the file does not have is a mistake of the ability: it throws (the match's guard logs
 * it with the ability's id), never silently 0.
 */
public final class Params {

    private static final Pattern REF = Pattern.compile("\\{([a-z0-9_]+)}");
    private final Map<String, Double> values;

    public Params(Map<String, Double> values) {
        this.values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
    }

    public double num(String key) {
        Double v = values.get(key);
        if (v == null) throw new IllegalArgumentException("params." + key + " 이 없음");
        return v;
    }

    public int integer(String key) {
        return (int) Math.round(num(key));
    }

    /** A number of seconds as ticks (at least 1). */
    public int ticks(String key) {
        return Math.max(1, (int) Math.round(num(key) * 20));
    }

    public boolean has(String key) {
        return values.containsKey(key);
    }

    public Map<String, Double> all() {
        return values;
    }

    /** A number as a player reads it: 3 not 3.0, 2.5, 0.25. */
    public static String format(double v) {
        if (Math.abs(v - Math.rint(v)) < 1e-9) return String.valueOf((long) Math.rint(v));
        String s = String.format(java.util.Locale.ROOT, "%.2f", v);
        while (s.endsWith("0")) s = s.substring(0, s.length() - 1);
        return s;
    }

    /** text with every {key} replaced by its number. An unknown key throws (AbilitySpecTest checks every file). */
    public String fill(String text) {
        if (text == null) return "";
        Matcher m = REF.matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) m.appendReplacement(out, Matcher.quoteReplacement(format(num(m.group(1)))));
        m.appendTail(out);
        return out.toString();
    }
}
