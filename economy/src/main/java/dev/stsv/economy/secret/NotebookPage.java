package dev.stsv.economy.secret;

import dev.stsv.economy.secret.SequelState.State;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * The pure part of the 수첩 (/수첩, {@link Notebook}): which secrets a player sees and the lines of each. Only what the
 * player solved is ever listed; nothing here names a secret that is not in the list it was given as solved. Nothing here
 * touches the server (NotebookTest).
 */
public final class NotebookPage {

    private NotebookPage() {}

    /**
     * One secret for one player. solved: this player solved it (the 수첩 lists nothing else). mission: its weekly
     * 후속 임무 now, or null when it has none.
     */
    public record Source(String id, boolean solved, String title, String story, String icon, Mission mission) {}

    /**
     * A weekly mission as the player sees it: the state this week, the next thing to do (while it goes on), how it tends to
     * begin (while nothing came), how many were done, what this week's gave (when done), how long until the week ends.
     */
    public record Mission(State state, String next, String waiting, long count, String reward, long leftMs, boolean test) {}

    /** One line of the list: an item named title with these lore lines. */
    public record Entry(String id, String title, String icon, List<String> lore) {}

    /**
     * The entries, in the given order: only the solved ones. words: common.yml {@code journal.<key>} with a default (never
     * null).
     */
    public static List<Entry> entries(List<Source> sources, UnaryOperator<String> words) {
        List<Entry> out = new ArrayList<>();
        for (Source s : sources) {
            if (s == null || !s.solved()) continue;
            List<String> lore = new ArrayList<>();
            if (s.story() != null && !s.story().isBlank()) lore.add("<gray>" + s.story());
            lore.add("");
            lore.addAll(mission(s.mission(), words));
            out.add(new Entry(s.id(), s.title(), s.icon(), lore));
        }
        return out;
    }

    /** The line of the info button: how many are written, or the plain empty page. */
    public static String summary(int n, UnaryOperator<String> words) {
        return n <= 0 ? words.apply("empty") : words.apply("count").replace("{n}", String.valueOf(n));
    }

    /** The lines about this week's mission (none: "more is not coming"). */
    public static List<String> mission(Mission m, UnaryOperator<String> words) {
        List<String> out = new ArrayList<>();
        if (m == null) {
            out.add(words.apply("over"));
            return out;
        }
        switch (m.state()) {
            case OFFERED, ACTIVE -> {
                out.add(words.apply("live"));
                if (m.next() != null && !m.next().isBlank()) out.add(words.apply("next").replace("{next}", m.next()));
                out.add(words.apply(m.test() ? "ends-test" : "ends").replace("{left}", left(m.leftMs())));
            }
            case DONE -> {
                out.add(words.apply("done"));
                if (m.reward() != null && !m.reward().isBlank()) out.add(words.apply("got").replace("{reward}", m.reward()));
                out.add(words.apply("again"));
            }
            case FAILED -> out.add(words.apply("failed"));
            default -> {
                out.add(words.apply("none"));
                if (m.waiting() != null && !m.waiting().isBlank()) out.add("<dark_gray>" + m.waiting());
            }
        }
        if (m.count() > 0) out.add(words.apply("times").replace("{count}", String.valueOf(m.count())));
        return out;
    }

    /** "2일 5시간", "3시간 10분", "40분", "1분" (never negative). */
    public static String left(long ms) {
        long min = Math.max(1, (Math.max(0, ms) + 59_999) / 60_000);
        long d = min / 1440, h = min % 1440 / 60, mm = min % 60;
        if (d > 0) return d + "일" + (h > 0 ? " " + h + "시간" : "");
        if (h > 0) return h + "시간" + (mm > 0 ? " " + mm + "분" : "");
        return mm + "분";
    }
}
