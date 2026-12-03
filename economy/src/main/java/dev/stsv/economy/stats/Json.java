package dev.stsv.economy.stats;

import java.util.Collection;
import java.util.Locale;
import java.util.Map;

/** A small JSON writer (관리자 성적 data): objects, arrays, strings, numbers, null. No dependencies. */
public final class Json {

    private final StringBuilder sb = new StringBuilder();
    /** true when the next value in the current container needs a comma before it */
    private boolean comma;

    private final java.util.ArrayDeque<Character> open = new java.util.ArrayDeque<>();

    public Json o() {
        sep();
        sb.append('{');
        open.push('}');
        comma = false;
        return this;
    }

    public Json a() {
        sep();
        sb.append('[');
        open.push(']');
        comma = false;
        return this;
    }

    public Json close() {
        sb.append(open.pop());
        comma = true;
        return this;
    }

    public Json key(String k) {
        sep();
        str(k);
        sb.append(':');
        comma = false;
        return this;
    }

    public Json val(String s) {
        sep();
        if (s == null) sb.append("null");
        else str(s);
        comma = true;
        return this;
    }

    public Json val(Number n) {
        sep();
        if (n == null || n instanceof Double d && (d.isNaN() || d.isInfinite())) sb.append("null");
        else if (n instanceof Double || n instanceof Float) sb.append(String.format(Locale.ROOT, "%.2f", n.doubleValue()));
        else sb.append(n);
        comma = true;
        return this;
    }

    public Json val(boolean b) {
        sep();
        sb.append(b);
        comma = true;
        return this;
    }

    public Json put(String k, String v) {
        return key(k).val(v);
    }

    public Json put(String k, Number v) {
        return key(k).val(v);
    }

    public Json put(String k, boolean v) {
        return key(k).val(v);
    }

    public Json strings(String k, Collection<String> values) {
        key(k).a();
        for (String v : values) val(v);
        return close();
    }

    public Json longs(String k, long[] values) {
        key(k).a();
        for (long v : values) val(v);
        return close();
    }

    public Json map(String k, Map<String, ? extends Number> m) {
        key(k).o();
        for (Map.Entry<String, ? extends Number> e : m.entrySet()) put(e.getKey(), e.getValue());
        return close();
    }

    private void sep() {
        if (comma) sb.append(',');
    }

    private void str(String s) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                // never let a string close a <script> it is embedded in (the exported file)
                case '<' -> sb.append("\\u003c");
                case '>' -> sb.append("\\u003e");
                case '&' -> sb.append("\\u0026");
                default -> {
                    if (c < 0x20 || c == ' ' || c == ' ') sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
                }
            }
        }
        sb.append('"');
    }

    @Override
    public String toString() {
        return sb.toString();
    }
}
