package dev.stsv.economy.stats;

import dev.stsv.core.util.Text;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.CommandSender;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/** /관리자 성적 in chat: the overview (players, jobs), one player's days, one job's players. */
final class ScoresChat {

    private ScoresChat() {}

    static final int MAX_PLAYERS = 15;

    static String esc(String s) {
        return MiniMessage.miniMessage().escapeTags(s == null ? "" : s);
    }

    static String h(long seconds) {
        return String.format(Locale.ROOT, "%.1fh", seconds / 3600.0);
    }

    static String g(Number n) {
        return n == null ? "-" : String.format(Locale.ROOT, "%,d", Math.round(n.doubleValue()));
    }

    static String pct(Double d) {
        return d == null ? "<dark_gray>기록 없음</dark_gray>" : String.format(Locale.ROOT, "%.0f%%", d);
    }

    /** "채광 60% · 농사 10%" (shares of active time, biggest first, 5% and up). */
    static String split(long[] work, long active) {
        if (active <= 0) return "";
        StringBuilder sb = new StringBuilder();
        Integer[] order = new Integer[Work.values().length];
        for (int i = 0; i < order.length; i++) order[i] = i;
        java.util.Arrays.sort(order, (a, b) -> Long.compare(work[b], work[a]));
        for (int i : order) {
            long pc = Math.round(work[i] * 100.0 / active);
            if (pc < 5) continue;
            if (!sb.isEmpty()) sb.append(" · ");
            sb.append(Work.values()[i].ko).append(' ').append(pc).append('%');
        }
        return sb.toString();
    }

    private static long[] work(long[] v) {
        return java.util.Arrays.copyOfRange(v, DetailStore.WORK, DetailStore.WORK + Work.values().length);
    }

    private static void header(CommandSender s, Scores.Board b, int days, String what) {
        s.sendMessage(Text.mm("<gold><b>관리자 성적</b></gold> <white>" + what + "</white> <gray>최근 " + days + "일 (" + esc(b.label(b.from())) + " ~ "
                + esc(b.label(b.to())) + ")"));
        String note = RealDates.note(b.calendarOffset());
        if (note != null) s.sendMessage(Text.mm("<yellow>" + esc(note) + "</yellow> <dark_gray>(여기 날짜는 실제 날짜)"));
        if (b.trackedSince() > b.from()) {
            s.sendMessage(Text.mm("<dark_gray>활동(AFK 제외) 기록은 " + b.trackedSince() + "일차부터: 그 전 날은 접속·수입만, 활동 시간은 기록 없음"));
        }
    }

    static void overview(CommandSender s, Scores.Board b, int days) {
        header(s, b, days, "플레이어");
        if (b.players().isEmpty()) {
            s.sendMessage(Text.mm("<gray>기간 안에 접속한 사람이 없습니다."));
            return;
        }
        int n = 0;
        for (Scores.PlayerScore p : b.players()) {
            if (++n > MAX_PLAYERS) {
                s.sendMessage(Text.mm("<dark_gray>... 외 " + (b.players().size() - MAX_PLAYERS) + "명 (전체는 웹 페이지 / 파일)"));
                break;
            }
            String name = esc(p.name());
            s.sendMessage(Text.mm("<click:run_command:'/관리자 성적 " + days + " " + name + "'><hover:show_text:'날마다 보기'><white>" + name
                    + "</white></hover></click> <gray>" + esc(Scores.jobName(b, p.mainJob())) + "</gray> · 접속 " + h(p.online())
                    + " · 활동 " + (p.trackedDays() == 0 ? "<dark_gray>기록 없음</dark_gray>" : h(p.active())) + " · AFK " + pct(p.afkPct())
                    + " · 수입 <yellow>" + g(p.income()) + "G"));
            s.sendMessage(Text.mm("   <gray>시간당: 접속 " + g(p.perOnlineHour()) + " / 활동 <white>" + g(p.perActiveHour()) + "</white> G   "
                    + "<dark_gray>" + split(work(p.v()), p.active())));
            s.sendMessage(Text.mm("   " + prod(b, p.prod())));
        }
        s.sendMessage(Text.mm("<dark_gray>" + NOTE));
        s.sendMessage(Text.mm("<gold>직업별</gold> <dark_gray>(주 직업 = 판 물건으로 가장 많이 번 직업, 없으면 지금 직업. 활동h당 = 활동 10분 이상인 사람. "
                + "생산h당 = 생산액으로 본 주 직업별)"));
        for (Scores.JobScore j : b.jobs()) {
            if (j.players() == 0 && j.attributed() == 0) continue;
            s.sendMessage(Text.mm(job(b, j, days)));
        }
    }

    private static String job(Scores.Board b, Scores.JobScore j, int days) {
        String name = esc(Scores.jobName(b, j.job()));
        StringBuilder sb = new StringBuilder("<click:run_command:'/관리자 성적 " + days + " " + name + "'><white>" + name + "</white></click> <gray>"
                + j.players() + "명 · 활동 " + h(j.active()) + " · 활동h당 중앙 <white>" + g(j.median()) + "</white> / 최고 " + g(j.top())
                + " · 이 직업 물건 판매 " + g(j.attributed()) + "G");
        if (j.ores() > 0) sb.append(" · 광석 ").append(g(j.oresPerHour())).append("/h");
        if (j.crops() > 0) sb.append(" · 작물 ").append(g(j.cropsPerHour())).append("/h");
        if (j.fish() > 0) sb.append(" · 물고기 ").append(g(j.fishPerHour())).append("/h");
        if (j.prodPlayers() > 0) sb.append(" · 생산h당 중앙 <white>").append(g(j.prodMedian())).append("</white> / 최고 ").append(g(j.prodTop()));
        return sb.toString();
    }

    /** The measure, as the page says it. */
    static final String NOTE = "생산액 = 캐고·거두고·낚은 것의 기준가 + 기계가 더한 값(완성품 − 재료). 팔았는지와 상관없음.";

    /** "생산 12,300G (활동h당 4,100) · 판매/생산 0.62 · 생산 주 직업 광부 · 의심 1일", or 기록 없음. */
    static String prod(Scores.Board b, Scores.Prod p) {
        if (p == null) return "<gray>생산 <dark_gray>기록 없음</dark_gray>";
        StringBuilder sb = new StringBuilder("<gray>생산 <aqua>" + g(p.total()) + "G</aqua> (활동h당 " + g(p.perActiveHour()) + ") · 판매/생산 "
                + (p.salesRatio() == null ? "-" : String.format(Locale.ROOT, "%.2f", p.salesRatio())) + " · 생산 주 직업 "
                + esc(p.mainJob() == null ? "없음" : Scores.jobName(b, p.mainJob())));
        if (p.suspectDays() > 0) sb.append(" <red>의심 ").append(p.suspectDays()).append("일</red>");
        if (p.clamped() > 0) sb.append(" <yellow>상한 ").append(p.clamped()).append("번</yellow>");
        return sb.toString();
    }

    static void target(CommandSender s, Scores.Board b, int days, String target) {
        for (Map.Entry<String, String> e : b.jobNames().entrySet()) {
            if (e.getKey().equalsIgnoreCase(target) || e.getValue().equals(target)) {
                jobDetail(s, b, days, e.getKey());
                return;
            }
        }
        for (Scores.PlayerScore p : b.players()) {
            if (p.name().equalsIgnoreCase(target)) {
                player(s, b, days, p);
                return;
            }
        }
        s.sendMessage(Text.msg("<red>" + esc(target) + ": 기간 안에 기록이 없는 플레이어이거나 없는 직업입니다."));
    }

    private static void jobDetail(CommandSender s, Scores.Board b, int days, String job) {
        header(s, b, days, Scores.jobName(b, job));
        for (Scores.JobScore j : b.jobs()) if (j.job().equals(job)) s.sendMessage(Text.mm(job(b, j, days)));
        for (Scores.PlayerScore p : b.players()) {
            if (!job.equals(p.mainJob())) continue;
            s.sendMessage(Text.mm(" <white>" + esc(p.name()) + "</white> <gray>활동 " + (p.trackedDays() == 0 ? "기록 없음" : h(p.active()))
                    + " · AFK " + pct(p.afkPct()) + " · 활동h당 <white>" + g(p.perActiveHour()) + "</white> · 이 직업 판매 "
                    + g(p.jobs().getOrDefault(job, 0L)) + "G · " + split(work(p.v()), p.active())));
            s.sendMessage(Text.mm("   " + prod(b, p.prod())));
        }
    }

    private static void player(CommandSender s, Scores.Board b, int days, Scores.PlayerScore p) {
        header(s, b, days, esc(p.name()));
        s.sendMessage(Text.mm("<gray>주 직업 <white>" + esc(Scores.jobName(b, p.mainJob())) + "</white> · 접속 " + h(p.online()) + " · 활동 "
                + (p.trackedDays() == 0 ? "기록 없음" : h(p.active())) + " · AFK " + pct(p.afkPct()) + " · 수입 <yellow>" + g(p.income()) + "G</yellow>"
                + " · 시간당 접속 " + g(p.perOnlineHour()) + " / 활동 " + g(p.perActiveHour())));
        if (p.active() > 0) s.sendMessage(Text.mm("<gray>일: " + split(work(p.v()), p.active()) + " · 광석 " + p.v()[DetailStore.ORES]
                + " · 작물 " + p.v()[DetailStore.CROPS] + " · 물고기 " + p.v()[DetailStore.FISH]));
        s.sendMessage(Text.mm(prod(b, p.prod())));
        s.sendMessage(Text.mm("<dark_gray>" + NOTE));
        if (!p.jobs().isEmpty()) {
            StringBuilder sb = new StringBuilder("<gray>판매 수입(만든 직업별): ");
            p.jobs().forEach((k, v) -> sb.append(esc(Scores.jobName(b, k))).append(' ').append(g(v)).append("G  "));
            s.sendMessage(Text.mm(sb.toString()));
        }
        list(s, "직업", p.info().jobs());
        list(s, "기계", p.info().machines());
        list(s, "장신구", p.info().accessories());
        for (Scores.Day d : p.days()) {
            String line = " <white>" + esc(b.label(d.day())) + "</white> <gray>접속 " + h(d.online()) + " · ";
            if (!d.tracked()) line += "<dark_gray>활동 기록 없음</dark_gray>";
            else {
                long act = d.v()[DetailStore.ACTIVE], afk = d.v()[DetailStore.AFK];
                line += "활동 " + h(act) + " · AFK " + (act + afk == 0 ? "-" : Math.round(afk * 100.0 / (act + afk)) + "%")
                        + " · " + split(work(d.v()), act);
            }
            line += " · 수입 " + g(d.income()) + "G" + (d.tracked() && d.v()[DetailStore.ACTIVE] > 0
                    ? " (활동h당 " + g(d.income() * 3600.0 / d.v()[DetailStore.ACTIVE]) + ")" : "");
            // 판매 · 생산 · 자산 변화 side by side
            line += " · 판매 " + g(d.sales()) + " · 생산 " + (d.prod() == null ? "<dark_gray>기록 없음</dark_gray>"
                    : "<aqua>" + g(d.prod().total()) + "</aqua>" + (d.prod().suspect() ? " <red>의심</red>" : ""))
                    + " · 자산 " + (d.asset() == null ? "<dark_gray>-</dark_gray>" : (d.asset() > 0 ? "+" : "") + g(d.asset()));
            s.sendMessage(Text.mm(line));
        }
    }

    private static void list(CommandSender s, String what, List<String> lines) {
        if (lines.isEmpty()) return;
        s.sendMessage(Text.mm("<gray>" + what + ": <white>" + esc(String.join(", ", lines))));
    }
}
