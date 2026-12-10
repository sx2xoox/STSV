package dev.stsv.economy;

import dev.stsv.core.STSVPlugin;
import dev.stsv.core.command.AdminRegistry;
import dev.stsv.core.util.Lang;
import dev.stsv.core.util.Text;
import dev.stsv.economy.event.ActiveEvent;
import dev.stsv.economy.event.EventModule;
import dev.stsv.economy.util.Players;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * The economy server's admin tools, as sub commands of the core's /관리자 (날짜, 사건, 위치, 경매,
 * 직업, 땅, 수요고시, 순위, 기념비), its part of /관리자 보고서 and /관리자 초기화 경제서버.
 */
final class AdminCommands {

    private AdminCommands() {}

    private static int parseInt(String s, int def) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static void add(String name, String usage, String help, AdminRegistry.Handler h, AdminRegistry.Completer c) {
        STSVPlugin.get().admin().add(EcoPlugin.ADMIN_OWNER, name, usage, help, h, c);
    }

    static void register(EcoPlugin eco) {
        AdminRegistry admin = STSVPlugin.get().admin();
        EventModule events = eco.events();

        add("기본템", "<제외|해제|확인> <플레이어>", "/기본템 을 이미 받은 것으로 치기 (손으로 먼저 준 사람) / 다시 받을 수 있게 / 받았는지 보기",
                (s, args) -> {
                    if (args.length < 2 || !List.of("제외", "해제", "확인").contains(args[0])) {
                        s.sendMessage(Text.msg("<red>/관리자 기본템 <제외|해제|확인> <플레이어>"));
                        return;
                    }
                    Players.find(args[1], found -> {
                        if (found.isEmpty()) {
                            s.sendMessage(Text.msg("<red>없는 플레이어"));
                            return;
                        }
                        String key = "starter." + found.get();
                        switch (args[0]) {
                            case "제외" -> {
                                eco.kv().set(key, System.currentTimeMillis());
                                s.sendMessage(Text.msg("<green>" + args[1] + ": 기본템을 받은 것으로 처리했습니다 (/기본템 을 써도 받지 못함)"));
                            }
                            case "해제" -> {
                                eco.kv().remove(key);
                                s.sendMessage(Text.msg("<green>" + args[1] + ": /기본템 을 다시 받을 수 있습니다"));
                            }
                            default -> s.sendMessage(Text.msg(eco.kv().has(key) ? "<yellow>" + args[1] + ": 이미 받음 (또는 제외됨)" : "<gray>" + args[1] + ": 아직 안 받음"));
                        }
                    });
                }, (s, args) -> args.length == 1 ? List.of("제외", "해제", "확인") : args.length == 2 ? Players.complete(s, args[1]) : List.of());
        add("길라잡이", "체험관 <짓기|지우기> | 초기화 <플레이어> | 진행 <플레이어> | 안내원 [제거]",
                "길라잡이 체험관 월드 짓기 · 지우기, 한 사람의 길라잡이 기록 지우기 · 보기, 안내원(우클릭 = 길라잡이) 세우기",
                (s, args) -> eco.guide().admin(s, args), (s, args) -> eco.guide().adminComplete(s, args));
        add("비밀", dev.stsv.economy.secret.SecretModule.USAGE, "숨은 비밀 (docs/admin/숨은_비밀.md): 켜기·끄기, 누구에게 시작·단계 건너뛰기·장면 보기, 상태, 초기화, 테스트 모드",
                (s, args) -> eco.secrets().admin(s, args), (s, args) -> eco.secrets().adminComplete(s, args));
        add("땅기록", "<플레이어> [시간: 30m·6h·2d] ", "그 사람이 땅들에서 한 것 (땅마다 무엇을 얼마나, 최근 10줄). 기본: 기록을 남기는 기간 전체",
                (s, args) -> eco.landLog().adminLog(s, args), (s, args) -> args.length == 1 ? dev.stsv.core.nickname.Names.complete(s, args[0])
                        : args.length == 2 ? List.of("1h", "6h", "1d", "7d") : List.of());
        add("회사", dev.stsv.economy.factory.FactoryModule.ADMIN_USAGE, "5세대 회사 · 공장: 목록, 한 회사 보기, 테스트 설계도 (짓기 무료), 철거 (땅을 되돌리고 금고 · 랙을 주인에게), 유지비 지금 걷기",
                (s, args) -> eco.factory().admin(s, args), (s, args) -> eco.factory().adminComplete(args));
        add("드롭기록", dev.stsv.economy.droplog.DropLogModule.USAGE,
                "떨군 아이템 기록: 그 사람이 버리거나 죽어서 흘린 것과 그게 어디로 갔는지 (누가 주웠는지 · 호퍼 · 사라짐) / 여기 = 내 주변 / [추적] = 한 아이템의 행방",
                (s, args) -> eco.dropLog().admin(s, args), (s, args) -> args.length == 1
                        ? java.util.stream.Stream.concat(java.util.stream.Stream.of("여기"), dev.stsv.core.nickname.Names.complete(s, args[0]).stream()).toList()
                        : args.length == 2 ? List.of("1h", "6h", "1d", "7d") : List.of());
        add("테러", "<플레이어> <시간: 6h·2d> [확정] [강제]", "테러범 한 번에 처리: 요약을 보고, 확정하면 가져간 것 회수 + 회수한 만큼 모든 땅에서 되돌리기 + 영구 밴 + 접속 끊기 + 받은 돈 돌려주기. 강제 = 회수 못 한 부분까지 되돌림 (README \"테러 되돌리기\")",
                (s, args) -> eco.landLog().grief(s, args), (s, args) -> args.length == 1 ? dev.stsv.core.nickname.Names.complete(s, args[0])
                        : args.length == 2 ? List.of("1h", "6h", "1d", "3d") : args.length == 3 ? List.of("확정") : args.length == 4 ? List.of("강제") : List.of());

        add("날짜", "[다음날]", "오늘이 며칠째·몇 주째인지 / 테스트용으로 하루 넘기기 (05시 처리를 지금 실행)", (s, args) -> {
            if (args.length > 0 && args[0].equals("다음날")) eco.calendar().skipDay();
            var d = eco.calendar().days();
            long now = System.currentTimeMillis();
            String first = d.epoch() <= 0 ? "-" : DateTimeFormatter.ofPattern("yyyy.MM.dd").withZone(d.zone()).format(java.time.Instant.ofEpochMilli(d.epoch()));
            s.sendMessage(Text.msg("<white>" + d.day(now) + "일차 · " + d.week(now) + "주차 <gray>(" + d.date(now) + " " + Lang.raw("weekday." + d.weekday(now))
                    + ", 첫날 " + first + ", 다음 05시까지 " + EventModule.hoursText(d.nextDayStart(now) - now) + ")"));
        }, (s, args) -> List.of("다음날"));

        add("사건", "시작 <종류> [시간] [키=값...] | 종료 <종류> | 다음 [분] | 목록", "사건 바로 시작/종료, 다음 사건 시각 보기/바꾸기 (테스트)", (s, args) -> {
            String sub = args.length > 0 ? args[0] : "목록";
            switch (sub) {
                case "시작" -> {
                    if (args.length < 2 || !events.specs().containsKey(args[1])) {
                        s.sendMessage(Text.msg("<red>종류: " + String.join(", ", events.specs().keySet())));
                        return;
                    }
                    var es = events.specs().get(args[1]);
                    double hours = es.hours();
                    Map<String, String> params = new LinkedHashMap<>();
                    for (int i = 2; i < args.length; i++) {
                        int eq = args[i].indexOf('=');
                        if (eq > 0) params.put(args[i].substring(0, eq), args[i].substring(eq + 1));
                        else hours = Double.parseDouble(args[i]);
                    }
                    ActiveEvent e = events.start(args[1], hours, params);
                    s.sendMessage(Text.msg("<green>시작: " + es.name() + " <gray>" + e.params()));
                }
                case "종료" -> s.sendMessage(Text.msg("<gray>종료: " + (args.length > 1 ? events.end(args[1]) : 0) + "건"));
                case "다음" -> {
                    if (args.length > 1) events.scheduleIn(Double.parseDouble(args[1]));
                    long next = events.next();
                    s.sendMessage(Text.msg(next <= 0 ? "<gray>사건이 진행 중입니다. 끝나고 " + events.chain().gapHours() + "시간 뒤에 다음 사건."
                            : "<gray>다음 사건까지 <white>" + EventModule.hoursText(next - System.currentTimeMillis())
                            + "</white> <dark_gray>(" + java.time.Instant.ofEpochMilli(next).atZone(java.time.ZoneId.of(eco.getConfig().getString("time.zone")))
                            .toLocalTime().withNano(0) + ")"));
                }
                default -> {
                    s.sendMessage(Text.msg("<gray>진행 중인 사건 " + events.active().size() + "건 <dark_gray>(종류: "
                            + String.join(", ", events.specs().keySet()) + ")"));
                    for (ActiveEvent e : events.active()) {
                        s.sendMessage(Text.mm(" <white>" + events.name(e.type()) + " <gray>남은 시간 "
                                + EventModule.hoursText(e.ends() - System.currentTimeMillis()) + " " + e.params()));
                    }
                }
            }
        }, (s, args) -> args.length == 1 ? List.of("시작", "종료", "다음", "목록")
                : args.length == 2 && (args[0].equals("시작") || args[0].equals("종료")) ? new ArrayList<>(events.specs().keySet()) : List.of());

        add("위치", "<시세판|주식판|기념비N>", "지금 서 있는 곳을 저장 (시세판, 주식판, 기념비 자리)", (s, args) -> {
            if (!(s instanceof Player p) || args.length < 1) {
                s.sendMessage(Text.msg("<red>/관리자 위치 <시세판|주식판|기념비1...>"));
                return;
            }
            String key = switch (args[0]) {
                case "시세판" -> "price-board";
                case "주식판" -> "stock-board";
                default -> args[0].startsWith("기념비") ? "monument-" + args[0].substring(3) : args[0];
            };
            eco.setLocation(key, p.getLocation());
            s.sendMessage(Text.msg("<green>저장: " + key));
            if (key.equals("price-board")) eco.shop().updateBoard();
            if (key.equals("stock-board")) eco.stocks().updateBoard();
        }, (s, args) -> List.of("시세판", "주식판", "기념비1", "기념비2", "기념비3"));

        add("주식", "상장 <이름> <산업> <발행수> <시작가> | 상장폐지 <회사> | 가격 <회사> <가격> | 뉴스 <회사> <+/-%> [내용] | 정지 <회사> | 재개 <회사> | 성격 <회사> <변동성|민감도|배당> <값> | 움직이기 [횟수]",
                "주식 관리: 회사 상장·상장폐지(보유자에게 현재가로 정산), 주가 지정, 회사 뉴스, 거래 정지·재개, 성격 바꾸기, 주가를 N번(기본 6번 = 1시간어치) 움직이기 (테스트)", (s, args) -> {
            var st = eco.stocks();
            String sub = args.length > 0 ? args[0] : "";
            try {
                switch (sub) {
                    case "상장" -> {
                        if (args.length < 5) {
                            s.sendMessage(Text.msg("<red>/관리자 주식 상장 <이름> <산업> <발행수> <시작가>"));
                            return;
                        }
                        String err = st.list(args[1], args[2], Long.parseLong(args[3]), Double.parseDouble(args[4]));
                        s.sendMessage(Text.msg(err == null ? "<green>상장: " + args[1] : "<red>" + err));
                    }
                    case "움직이기" -> {
                        int n = args.length > 1 ? Math.max(1, Math.min(144, Integer.parseInt(args[1]))) : 6;
                        var movers = st.forceTicks(n);
                        s.sendMessage(Text.msg("<green>주가를 " + n + "번 움직였습니다 <gray>(10분씩, " + EventModule.hoursText(n * 600_000L) + "어치)"));
                        for (String line : movers) s.sendMessage(Text.mm(" <gray>" + line));
                    }
                    default -> {
                        var c = args.length > 1 ? st.find(args[1]) : null;
                        if (c == null) {
                            s.sendMessage(Text.msg("<red>없는 회사. /관리자 주식 " + (sub.isEmpty() ? "<상장|상장폐지|가격|뉴스|정지|재개|성격|움직이기>" : sub + " <회사> ...")));
                            return;
                        }
                        switch (sub) {
                            case "상장폐지" -> st.delist(c);
                            case "가격" -> st.setPrice(c, Double.parseDouble(args[2]));
                            case "뉴스" -> st.news(c, Double.parseDouble(args[2].replace("%", "")),
                                    args.length > 3 ? String.join(" ", java.util.Arrays.copyOfRange(args, 3, args.length)) : null);
                            case "정지" -> st.halt(c, true);
                            case "재개" -> st.halt(c, false);
                            case "성격" -> {
                                String f = switch (args[2]) {
                                    case "변동성" -> "volatility";
                                    case "민감도" -> "sensitivity";
                                    case "배당" -> "dividend";
                                    default -> args[2];
                                };
                                if (!st.personality(c, f, Double.parseDouble(args[3]))) {
                                    s.sendMessage(Text.msg("<red>변동성 | 민감도 | 배당"));
                                    return;
                                }
                            }
                            default -> {
                                s.sendMessage(Text.msg("<red>/관리자 주식 <상장|상장폐지|가격|뉴스|정지|재개|성격|움직이기>"));
                                return;
                            }
                        }
                        s.sendMessage(Text.msg("<green>" + c.name + ": " + sub));
                    }
                }
            } catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
                s.sendMessage(Text.msg("<red>숫자나 인자가 잘못됐습니다."));
            }
        }, (s, args) -> {
            if (args.length == 1) return List.of("상장", "상장폐지", "가격", "뉴스", "정지", "재개", "성격", "움직이기");
            if (args.length == 2 && !args[0].equals("상장")) return eco.stocks().listed().stream().map(c -> c.name).toList();
            if (args.length == 3 && args[0].equals("상장")) return eco.stocks().spec().industries().values().stream().map(i -> i.name()).toList();
            if (args.length == 3 && args[0].equals("성격")) return List.of("변동성", "민감도", "배당");
            return List.of();
        });

        add("경매", "시작 <시작가> [분] | 종료 <번호> | 취소 <번호>", "서버 경매 (손에 든 물건, 주간 낙찰 제한 적용) / 바로 끝내기", (s, args) -> {
            String sub = args.length > 0 ? args[0] : "";
            switch (sub) {
                case "시작" -> {
                    if (!(s instanceof Player p) || args.length < 2 || p.getInventory().getItemInMainHand().isEmpty()) {
                        s.sendMessage(Text.msg("<red>손에 물건을 들고 /관리자 경매 시작 <시작가> [분]"));
                        return;
                    }
                    long start;
                    double minutes;
                    try {   // read the numbers before the item leaves the hand: a typo must not eat it
                        start = Long.parseLong(args[1]);
                        minutes = args.length > 2 ? Double.parseDouble(args[2]) : eco.rules().auctionMinutes();
                    } catch (NumberFormatException e) {
                        s.sendMessage(Text.msg("<red>시작가와 분은 숫자: /관리자 경매 시작 <시작가> [분]"));
                        return;
                    }
                    var item = p.getInventory().getItemInMainHand().clone();
                    p.getInventory().setItemInMainHand(null);
                    var au = eco.auction().startServer(p.getUniqueId(), item, start, minutes);
                    s.sendMessage(Text.msg("<green>서버 경매 #" + au.id + " 시작"));
                }
                case "종료" -> s.sendMessage(Text.msg(args.length > 1 && eco.auction().endNow(Long.parseLong(args[1])) ? "<green>종료" : "<red>없는 경매"));
                case "취소" -> {
                    if (!(s instanceof Player p) || args.length < 2) return;
                    String r = eco.auction().cancel(p, Long.parseLong(args[1]));
                    s.sendMessage(r == null ? Text.msg("<green>취소") : Lang.msg(r));
                }
                default -> s.sendMessage(Text.msg("<red>/관리자 경매 시작 <시작가> [분] | 종료 <번호> | 취소 <번호>"));
            }
        }, (s, args) -> args.length == 1 ? List.of("시작", "종료", "취소") : List.of());

        add("낚시대회", "시작 [종목] | 끝 | 상태", "낚시대회 바로 시작 (종목을 안 적으면 뽑기, 10분) · 지금 대회를 바로 끝내고 결과·상 · 지금 상태 (테스트)",
                (s, args) -> eco.tournament().admin(s, args), (s, args) -> eco.tournament().adminComplete(s, args));
        add("어군", "목록 | 생성 [떼물고기] | 지우기 | 어황판", "어군(물고기 떼) 목록 · 내 자리에 떼 만들기 (테스트, 물 위에서) · 떼 모두 지우기 · 항구 어황판 다시 세우기",
                (s, args) -> eco.schools().admin(s, args), (s, args) -> eco.schools().adminComplete(args));
        add("낚시", "등급 <흔함|보통|희귀|전설|진주> [플레이어] [횟수] | 물고기 <이름> [플레이어] [횟수] | 취소 [플레이어] | 확인 [플레이어]",
                "다음 입질을 그 등급·그 물고기로 (테스트, 보물·쓰레기 입질도 바꿈. 물고기는 사는 곳·때와 상관없이)", (s, args) -> {
            var fishing = eco.fishing();
            String sub = args.length > 0 ? args[0] : "확인";
            boolean needsArg = sub.equals("등급") || sub.equals("물고기");
            int at = needsArg ? 2 : 1;
            Player target = args.length > at ? Players.online(args[at]) : s instanceof Player p ? p : null;
            if (target == null) {
                s.sendMessage(Text.msg("<red>" + (args.length > at ? "접속 중이 아닌 플레이어: " + args[at] : "플레이어를 적어 주세요")));
                return;
            }
            int times = 1;
            if (args.length > at + 1) {
                try {
                    times = Math.max(1, Integer.parseInt(args[at + 1]));
                } catch (NumberFormatException ex) {
                    s.sendMessage(Text.msg("<red>횟수는 숫자: " + args[at + 1]));
                    return;
                }
            }
            switch (sub) {
                case "등급" -> {
                    String rarity = args.length > 1 ? rarityId(fishing.spec(), args[1]) : null;
                    if (rarity == null) {
                        s.sendMessage(Text.msg("<red>등급: 흔함, 보통, 희귀, 전설, 진주"));
                        return;
                    }
                    fishing.force(target.getUniqueId(), rarity, null, times);
                    s.sendMessage(Text.msg("<green>" + target.getName() + " 다음 입질 " + times + "번: " + args[1]));
                }
                case "물고기" -> {
                    var fish = args.length > 1 ? speciesOf(fishing.spec(), args[1]) : null;
                    if (fish == null) {
                        s.sendMessage(Text.msg("<red>없는 물고기: " + (args.length > 1 ? args[1] : "") + " <gray>(이름 또는 id, 탭 완성)"));
                        return;
                    }
                    fishing.force(target.getUniqueId(), null, fish.id(), times);
                    s.sendMessage(Text.msg("<green>" + target.getName() + " 다음 입질 " + times + "번: " + fish.name()
                            + " <gray>(" + fishing.spec().rarities().get(fish.rarity()).name() + ")"));
                }
                case "취소" -> s.sendMessage(Text.msg(fishing.unforce(target.getUniqueId()) ? "<green>취소" : "<gray>정해 둔 입질 없음"));
                default -> {
                    var f = fishing.forced(target.getUniqueId());
                    String what = "";
                    if (f != null) {
                        // the species or rarity may be gone from fish.yml since (a reload): show its id, not an error
                        var sp = f.species() == null ? null : fishing.spec().species().get(f.species());
                        var ra = f.rarity() == null ? null : fishing.spec().rarities().get(f.rarity());
                        what = f.species() != null ? (sp == null ? f.species() + " (없음)" : sp.name())
                                : "pearl".equals(f.rarity()) ? "진주" : ra == null ? f.rarity() + " (없음)" : ra.name();
                    }
                    s.sendMessage(Text.msg(f == null ? "<gray>" + target.getName() + ": 정해 둔 입질 없음"
                            : "<white>" + target.getName() + ": 다음 " + f.left() + "번 " + what));
                }
            }
        }, (s, args) -> {
            if (args.length == 1) return List.of("등급", "물고기", "취소", "확인");
            if (args.length == 2 && args[0].equals("등급")) {
                List<String> out = new ArrayList<>();
                eco.fishing().spec().rarities().values().forEach(r -> out.add(r.name()));
                out.add("진주");
                return out;
            }
            if (args.length == 2 && args[0].equals("물고기")) {
                String a = args[1];
                return eco.fishing().spec().species().values().stream().map(f -> f.name().replace(" ", "_"))
                        .filter(n -> n.startsWith(a)).limit(40).toList();
            }
            int at = args[0].equals("등급") || args[0].equals("물고기") ? 3 : 2;
            if (args.length == at) return Players.complete(s, "");
            return List.of();
        });

        add("직업", "<플레이어> <직업> | 경험치 <플레이어> <값> | 레벨 <플레이어> <1~50> | 승급 <플레이어> <0~4>",
                "직업 지정(비용·대기 없음) / 지금 직업의 경험치·레벨·승급 단계 설정 (테스트)", (s, args) -> {
            if (args.length >= 3 && args[0].equals("승급")) {
                Players.find(args[1], found -> {
                    if (found.isEmpty()) s.sendMessage(Text.msg("<red>없는 플레이어"));
                    else {
                        eco.jobs().setPromoted(found.get(), Integer.parseInt(args[2]));
                        s.sendMessage(Text.msg("<green>" + args[1] + " 승급 " + eco.jobs().promoted(found.get(), eco.jobs().job(found.get()))
                                + "단계 (Lv " + eco.jobs().level(found.get()) + ")"));
                    }
                });
                return;
            }
            if (args.length >= 3 && args[0].equals("레벨")) {
                Players.find(args[1], found -> {
                    if (found.isEmpty()) s.sendMessage(Text.msg("<red>없는 플레이어"));
                    else {
                        eco.jobs().setXp(found.get(), eco.jobs().spec().xpFor(Integer.parseInt(args[2])));
                        s.sendMessage(Text.msg("<green>" + args[1] + " Lv " + eco.jobs().level(found.get())));
                    }
                });
                return;
            }
            if (args.length >= 3 && args[0].equals("경험치")) {
                Players.find(args[1], found -> {
                    if (found.isEmpty()) s.sendMessage(Text.msg("<red>없는 플레이어"));
                    else {
                        eco.jobs().setXp(found.get(), Double.parseDouble(args[2]));
                        s.sendMessage(Text.msg("<green>" + args[1] + " 경험치 " + args[2] + " (Lv " + eco.jobs().level(found.get()) + ")"));
                    }
                });
                return;
            }
            if (args.length < 2) {
                s.sendMessage(Text.msg("<red>/관리자 직업 <플레이어> <직업> | 경험치 <플레이어> <값> | 레벨 <플레이어> <1~50> | 승급 <플레이어> <0~4>"));
                return;
            }
            String id = Commands.jobId(eco, args[1]);
            if (id == null) {
                s.sendMessage(Text.msg("<red>없는 직업"));
                return;
            }
            Players.find(args[0], found -> {
                if (found.isEmpty()) s.sendMessage(Text.msg("<red>없는 플레이어"));
                else {
                    eco.jobs().store().choose(found.get(), id, System.currentTimeMillis() - 30L * 86_400_000L);
                    s.sendMessage(Text.msg("<green>" + args[0] + " → " + args[1]));
                }
            });
        }, (s, args) -> {
            if (args.length == 1) {
                List<String> out = new ArrayList<>(List.of("경험치", "레벨", "승급"));
                out.addAll(Players.complete(s, ""));
                return out;
            }
            if (args.length == 2 && (args[0].equals("경험치") || args[0].equals("레벨"))) return Players.complete(s, "");
            if (args.length == 2) return eco.jobs().spec().jobs().values().stream().map(j -> j.name()).toList();
            return List.of();
        });

        add("장신구", "<플레이어> <효과> <등급> [굴림 0~1 | -] [강화 0~10] | 분해기록 <플레이어> [개수]", "장신구 지급 (테스트). 효과: accessories.yml effects 의 id, 등급: common · fine · masterwork · treasure, 강화 단계를 정해 줄 수도 있음. 분해기록: 그 사람의 최근 장신구 분해 (자동 분해 포함, 기본 20개)", (s, args) -> {
            if (args.length >= 1 && args[0].equals("분해기록")) {
                if (args.length < 2) {
                    s.sendMessage(Text.msg("<red>/관리자 장신구 분해기록 <플레이어> [개수]"));
                    return;
                }
                int limit;
                try {
                    limit = args.length > 2 ? Math.clamp(Integer.parseInt(args[2]), 1, 200) : 20;
                } catch (NumberFormatException e) {
                    s.sendMessage(Text.msg("<red>개수는 숫자"));
                    return;
                }
                Players.find(args[1], found -> {
                    if (found.isEmpty()) {
                        s.sendMessage(Text.msg("<red>없는 플레이어"));
                        return;
                    }
                    java.util.UUID u = found.get();
                    eco.accessories().dismantles(u, limit).thenAccept(list -> org.bukkit.Bukkit.getScheduler().runTask(eco, () -> {
                        s.sendMessage(Text.msg("<gold>" + Players.name(u) + "<gold> 장신구 분해 기록 <gray>(최근 " + list.size() + "개)"));
                        if (list.isEmpty()) s.sendMessage(Text.msg("<gray>기록 없음"));
                        var fmt = java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(java.time.ZoneId.of("Asia/Seoul"));
                        for (var l : list) {
                            s.sendMessage(Text.msg("<dark_gray>" + fmt.format(java.time.Instant.ofEpochMilli(l.at())) + " " + eco.accessories().logName(l)
                                    + " <gray>→ 조각 <white>" + l.fragments() + "</white> · 단련석 <white>" + l.stones() + "</white>"
                                    + (l.auto() ? " <aqua>(자동)" : "") + " <dark_gray>" + l.serial().toString().substring(0, 8)));
                        }
                    })).exceptionally(e -> {
                        eco.getLogger().warning("[장신구 분해기록] " + e.getMessage());
                        return null;
                    });
                });
                return;
            }
            if (args.length < 3) {
                s.sendMessage(Text.msg("<red>/관리자 장신구 <플레이어> <효과> <등급> [굴림 0~1 | -] [강화 0~10]"));
                return;
            }
            org.bukkit.entity.Player t = org.bukkit.Bukkit.getPlayerExact(args[0]);
            if (t == null) {
                s.sendMessage(Text.msg("<red>접속 중이 아닌 플레이어: " + args[0]));
                return;
            }
            Double roll = null;
            int enhance = 0;
            try {
                if (args.length > 3 && !args[3].equals("-")) roll = Double.parseDouble(args[3]);
                if (args.length > 4) enhance = Integer.parseInt(args[4]);
            } catch (NumberFormatException e) {
                s.sendMessage(Text.msg("<red>굴림은 0~1 숫자 (- = 무작위), 강화는 0~10"));
                return;
            }
            var it = eco.accessories().adminGive(t, args[1], args[2], roll, enhance);
            s.sendMessage(Text.msg(it == null ? "<red>없는 효과 또는 등급" : "<green>" + t.getName() + " 에게 장신구를 줬습니다"));
        }, (s, args) -> {
            if (args.length >= 1 && args[0].equals("분해기록")) return args.length == 2 ? Players.complete(s, args[1]) : List.of();
            if (args.length == 1) {
                List<String> out = new ArrayList<>(List.of("분해기록"));
                out.addAll(Players.complete(s, args[0]));
                return out;
            }
            if (args.length == 2) return List.copyOf(eco.accessories().spec().effects().keySet());
            if (args.length == 3) return List.copyOf(eco.accessories().spec().grades().keySet());
            return List.of();
        });

        add("땅", "서버 [반지름] | 서버해제 [반지름] | 해제 [반지름] | 정보 | 빈땅", "운영자 땅(스폰 마을): 둘레 청크를 서버 땅으로 / 둘레의 서버 땅만 해제 (플레이어 땅은 그대로) / 둘레 청크를 누구 땅이든 해제 / 서 있는 땅 정보 / 오래 아무도 안 들어온 빈 땅 목록 (금고로만 세금, 무료 청크 없음). 반지름은 청크 수 (0 = 지금 청크)", (s, args) -> {
            if (args.length >= 1 && args[0].equals("빈땅")) {
                eco.land().adminEmpty(s);
                return;
            }
            if (!(s instanceof Player p) || args.length < 1) {
                s.sendMessage(Text.msg("<red>/관리자 땅 서버 [반지름] | 서버해제 [반지름] | 해제 [반지름] | 정보 | 빈땅"));
                return;
            }
            int radius = args.length > 1 ? Math.clamp(Integer.parseInt(args[1]), 0, 32) : 0;
            switch (args[0]) {
                case "서버" -> s.sendMessage(Text.msg("<green>서버 땅으로: 청크 " + eco.land().claimServer(p, radius) + "개"));
                case "서버해제" -> s.sendMessage(Text.msg("<yellow>서버 땅 해제: 청크 " + eco.land().releaseServerAround(p, radius) + "개"));
                case "해제" -> s.sendMessage(Text.msg("<yellow>해제: 청크 " + eco.land().releaseAround(p, radius) + "개"));
                default -> eco.land().adminInfo(p);
            }
        }, (s, args) -> args.length == 1 ? List.of("서버", "서버해제", "해제", "정보", "빈땅") : List.of());

        add("정류장", "설치 <이름> [손님 최대] | 삭제 <정류장> | 다시짓기 <정류장|전체> | 옮기기 <정류장> | 이름짓기 | 이름 <정류장> <새 이름> | 목록 | 자동 | 손님 <정류장> <수>   (<정류장>: 띄어쓴 이름 그대로, \"따옴표\", 번호 #12)",
                "마을버스 정류장: 서 있는 곳에서 가장 가까운 국도 점에 버스 베이·대기소·표지판을 지음 (서 있는 쪽) / 지은 블록을 되돌리며 삭제 / 서 있는 곳 옆 국도로 옮기기 (블록 되돌리고 새 자리에 지음) / 되돌린 뒤 지금 방식으로 다시 짓기 (산에 파묻힌 정류장, 대기소 모양이 바뀐 뒤, 베이 앞뒤 18칸까지 버스가 걸리던 가로등 치우기, 비탈에서 차로와 높이가 안 맞던 베이) / 이름 바꾸기 / 자동 정류장 이름을 주변에 맞는 귀여운 이름으로 (하역장 앞은 그대로) / 목록 / 이 월드의 국도를 따라 자동으로 (터미널 출구 뒤, 하역장 앞, 그 사이 700칸마다) / 기다리는 손님 수 (테스트). 정류장은 띄어쓴 이름 그대로(\"다람쥐 고개\"처럼 따옴표도 됨)나 번호(#12, 목록에 나옴)로",
                (s, args) -> {
                    var bus = eco.bus();
                    String sub = args.length > 0 ? args[0] : "";
                    // the stop named by the words after the sub-command (a name may have spaces), the words left after it
                    String all = args.length > 1 ? String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length)) : null;
                    switch (sub) {
                        case "설치" -> {
                            if (!(s instanceof org.bukkit.entity.Player p) || all == null) {
                                s.sendMessage(Text.msg("<red>게임 안에서: /관리자 정류장 설치 <이름> [손님 최대]"));
                                return;
                            }
                            // a trailing number is the most passengers (a name of several words otherwise)
                            int max = bus.spec().stops().waitingMax(), size = max;
                            String name = all;
                            if (args.length > 2 && args[args.length - 1].matches("\\d+")) {
                                size = parseInt(args[args.length - 1], max);
                                name = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length - 1));
                            }
                            s.sendMessage(Text.msg(bus.install(p.getLocation(), name, Math.clamp(size, 1, 8))));
                        }
                        case "삭제" -> s.sendMessage(Text.msg(all == null ? "<red>/관리자 정류장 삭제 <정류장>" : bus.remove(all)));
                        case "이름짓기" -> s.sendMessage(Text.msg("<green>자동 정류장 " + bus.cuteNames() + "곳 이름을 새로 지었어요 (하역장 앞은 그대로)"));
                        case "옮기기" -> {
                            if (!(s instanceof org.bukkit.entity.Player p) || all == null) {
                                s.sendMessage(Text.msg("<red>게임 안에서 옮길 자리(국도 옆)에 서서: /관리자 정류장 옮기기 <정류장>"));
                                return;
                            }
                            s.sendMessage(Text.msg(bus.move(all, p.getLocation())));
                        }
                        case "다시짓기" -> {
                            if (all == null) {
                                s.sendMessage(Text.msg("<red>/관리자 정류장 다시짓기 <정류장|전체>"));
                                return;
                            }
                            var names = all.equals("전체") ? bus.stops().stream().map(st -> "#" + st.id()).toList() : List.of(all);
                            for (String n : names) s.sendMessage(Text.msg(bus.rebuild(n)));
                        }
                        case "이름" -> {
                            var m = dev.stsv.economy.bus.StopNames.split(bus.stops(), args, 1, 1);
                            if (m == null || m.rest().length == 0) {
                                s.sendMessage(Text.msg(args.length < 3 ? "<red>/관리자 정류장 이름 <정류장> <새 이름>"
                                        : "<red>없는 정류장: " + all + " <gray>(띄어쓴 이름은 \"따옴표\"로 묶거나 번호 #12로)"));
                                return;
                            }
                            s.sendMessage(Text.msg(bus.rename(m.stop(), String.join(" ", m.rest()))));
                        }
                        case "자동" -> {
                            if (!(s instanceof org.bukkit.entity.Player p)) {
                                s.sendMessage(Text.msg("<red>게임 안에서 그 월드에 서서 쓰세요"));
                                return;
                            }
                            s.sendMessage(Text.msg(bus.autoPlace(p.getWorld())));
                        }
                        case "손님" -> {
                            var m = dev.stsv.economy.bus.StopNames.split(bus.stops(), args, 1, 1);
                            if (m == null || m.rest().length != 1) {
                                s.sendMessage(Text.msg(args.length < 3 ? "<red>/관리자 정류장 손님 <정류장> <수>" : "<red>없는 정류장: "
                                        + String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length - 1))));
                                return;
                            }
                            s.sendMessage(Text.msg(bus.addWaiting("#" + m.stop().id(), parseInt(m.rest()[0], 0))));
                        }
                        case "목록" -> {
                            var lines = bus.listLines(s instanceof org.bukkit.entity.Player p ? p.getLocation() : null, true);
                            s.sendMessage(Text.msg("<green>정류장 " + lines.size() + "곳"));
                            lines.forEach(l -> s.sendMessage(Text.mm(l)));
                        }
                        default -> s.sendMessage(Text.msg("<red>/관리자 정류장 설치|삭제|옮기기|다시짓기|이름|이름짓기|목록|자동|손님"));
                    }
                }, (s, args) -> {
                    if (args.length == 1) return List.of("설치", "삭제", "옮기기", "다시짓기", "이름", "이름짓기", "목록", "자동", "손님");
                    if (args.length >= 2 && List.of("삭제", "옮기기", "다시짓기", "이름", "손님").contains(args[0])) {
                        var stops = eco.bus().stops();
                        // past a whole stop name: 손님 offers a number, 이름 nothing (the new name is free)
                        var m = args.length > 2 ? dev.stsv.economy.bus.StopNames.split(stops, java.util.Arrays.copyOf(args, args.length - 1), 1, 0) : null;
                        if (m != null && m.rest().length == 0 && (args[1].startsWith("\"") || args[1].startsWith("#")
                                || dev.stsv.economy.bus.StopNames.complete(stops, args, 1).isEmpty()))
                            return args[0].equals("손님") ? List.of("1", "3", "5", "8") : List.of();
                        List<String> out = new java.util.ArrayList<>(dev.stsv.economy.bus.StopNames.complete(stops, args, 1));
                        if (args.length == 2 && args[0].equals("다시짓기") && "전체".startsWith(args[1])) out.addFirst("전체");
                        return out;
                    }
                    return List.of();
                });
        add("버스", "손님 <종류|전체> [상황|별난] | 장면 <목록|장면> [지금] | 별난 [종류] | 바둑이 [플레이어] | 바둑이 상태 [플레이어] | 바둑이 끝 [플레이어] | 비밀 소환 [1-5] | 비밀 쪽지 <플레이어> <1-5|전부> | 비밀 최종 [플레이어] | 비밀 초기화 <플레이어> | 비밀 상태 <플레이어>",
                "마을버스 손님 미리보기: 앞 3칸에 그 종류 마네킹을 5초 (전체: 모든 종류를 줄지어 8초) 세워 동작 · 말풍선 (상황을 빼면 탈 때 → 특징 → 내릴 때) · 액션바에 운임 배수와 특징 (별난: 별난 손님 모습 · 대사) / "
                        + "합승 대화: 장면 목록 / 그 장면의 손님들을 앞에 세워 대사를 차례로 (효과는 알려만 줌) / 지금: 내가 모는 버스에 그 손님들이 타고 있으면 확률 · 쿨타임 · 조건 없이 바로 연기하고 효과 적용 / "
                        + "별난 손님 테스트: 가장 가까운 정류장에 다음에 나타나는 손님이 별난 손님 (종류를 주면 그 종류, 기다리는 손님 +1) / "
                        + "바둑아 어디 가 테스트: 그 사람(빼면 나)의 버스에 다음에 타는 강아지 할아버지가 강아지 없이 탐 (이미 타고 있으면 바로 시작; 확률 · 하루 횟수 무시) / 지금 상태 / 보상 없이 끝내기 / "
                        + "선글라스 남자 테스트 (docs/admin/버스_비밀_의뢰.md): 가까운 정류장에 미션을 정해 세우기 / 쪽지를 직접 얻은 것으로 기록 (+아이템) / 운전 중인 사람에게 최종 미션을 조건 없이 바로 시작 / 비밀 진행 초기화 / 상태 (바둑이 상태도 함께)",
                (s, args) -> {
                    if (args.length > 0 && args[0].equals("손님")) eco.bus().previewAdmin(s, args);
                    else if (args.length > 0 && args[0].equals("장면")) eco.bus().sceneAdmin(s, args);
                    else if (args.length > 0 && args[0].equals("별난")) eco.bus().shinyAdmin(s, args);
                    else if (args.length > 0 && args[0].equals("바둑이")) eco.bus().dogAdmin(s, args);
                    else eco.bus().secretAdmin(s, args);
                },
                (s, args) -> {
                    if (args.length == 1) return java.util.stream.Stream.of("손님", "장면", "별난", "바둑이", "비밀").filter(k -> k.startsWith(args[0])).toList();
                    if (args[0].equals("장면")) return eco.bus().sceneComplete(args);
                    if (args[0].equals("별난")) return eco.bus().shinyComplete(args);
                    return args[0].equals("손님") ? eco.bus().previewComplete(args) : args[0].equals("바둑이") ? eco.bus().dogComplete(args)
                            : eco.bus().secretComplete(args);
                });
        add("수요고시", "", "이번 주 수요 고시를 지금 새로 뽑기", (s, args) -> {
            var picked = eco.shop().announceNotice(System.currentTimeMillis());
            s.sendMessage(Text.msg("<green>수요 고시: " + picked));
        }, null);

        add("순위", "결산", "테스트용: 이번 주 순위를 지금 결산 (1위에게 기념비 건립권, 새 주 기준점)", (s, args) -> {
            if (args.length < 1 || !args[0].equals("결산")) {
                s.sendMessage(Text.msg("<yellow>이번 주 순위를 지금 마감합니다. 정말이면 /관리자 순위 결산"));
                return;
            }
            eco.rank().settleNow();
        }, (s, args) -> List.of("결산"));

        add("기념비", "지급 <플레이어> | 목록", "기념비 건립권 지급 (보통은 주간 1위가 받음) / 세워진 기념비", (s, args) -> {
            String sub = args.length > 0 ? args[0] : "목록";
            if (sub.equals("지급")) {
                if (args.length < 2) {
                    s.sendMessage(Text.msg("<red>/관리자 기념비 지급 <플레이어>"));
                    return;
                }
                Players.find(args[1], found -> {
                    if (found.isEmpty()) s.sendMessage(Text.msg("<red>없는 플레이어"));
                    else s.sendMessage(Text.msg("<green>" + args[1] + " 기념비 건립권 " + eco.vanity().grantMonument(found.get()) + "장"));
                });
                return;
            }
            s.sendMessage(Text.msg("<gray>기념비 " + eco.vanity().monuments().size() + "개"));
            for (var m : eco.vanity().monuments()) s.sendMessage(Text.mm(" <white>#" + m.slot() + " " + Players.name(m.player()) + " <gray>\"" + m.text() + "\""));
        }, (s, args) -> args.length == 1 ? List.of("지급", "목록")
                : args.length == 2 ? Players.complete(s, "") : List.of());

        // /관리자 보고서 [일차]: the economy's health under the server's
        admin.report(EcoPlugin.ADMIN_OWNER, (s, args) -> {
            Integer day = null;
            if (args.length > 0) {
                try {
                    day = Integer.valueOf(args[0]);
                } catch (NumberFormatException e) {
                    s.sendMessage(Text.msg("<red>/관리자 보고서 [일차]"));
                    return;
                }
            }
            eco.metrics().show(s, day);
        });

        admin.reset(EcoPlugin.ADMIN_OWNER, "경제서버", "상점 시세, 거래소, 경매, 직업, 땅, 의뢰, 사건, 순위 기록. 1일차부터 다시", by -> {
            eco.resetAll();
            eco.getLogger().warning(by.getName() + " 님이 경제 서버 기록을 초기화했습니다.");
            return CompletableFuture.completedFuture(null);
        });
    }

    /** 흔함 / 보통 / 희귀 / 전설 (or the ids), 진주 = "pearl"; null if none. */
    static String rarityId(dev.stsv.economy.fishing.FishSpec spec, String q) {
        if (q.equals("진주") || q.equalsIgnoreCase("pearl")) return "pearl";
        for (var r : spec.rarities().values()) if (r.name().equals(q) || r.id().equalsIgnoreCase(q)) return r.id();
        return null;
    }

    /** A fish by its Korean name (spaces may be written as _) or its id. */
    static dev.stsv.economy.fishing.FishSpec.Species speciesOf(dev.stsv.economy.fishing.FishSpec spec, String q) {
        String n = q.replace("_", " ");
        for (var f : spec.species().values()) if (f.name().equals(n) || f.id().equalsIgnoreCase(q)) return f;
        return null;
    }
}
