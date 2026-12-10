package dev.stsv.economy.factory;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * 수출 계약 (README "회사 · 공장", factory.yml contracts): every day at 05:00 the 수출 게시판 shows a new set of offers
 * from foreign buyers (a filled one is replaced at once); each taken contract has its own deadline (hours after taking it). A company takes an offer (a deposit goes into escrow) and delivers its pallets to a 수출항
 * before the deadline: each one is paid the contract's price instead of the spot price (the difference on top of the
 * dock's pay). A filled contract gives the deposit back; a missed one keeps the undelivered share of it (burnt).
 * The same product delivered a lot one week is offered lower the next (the server's 수출 곡선). Pure: no Bukkit.
 */
public final class Contracts {

    private Contracts() {
    }

    /** factory.yml contracts */
    public record Spec(int perWeek, List<String> buyers, double minRatio, double maxRatio, int minPallets, int maxPallets,
                       double deposit, double urgentChance, int urgentHours, double urgentBonus, double curve, double curveFloor,
                       double[] stageRatio, int[] perPlayer, int bigStage, double bigBonus, double bigSize, int hours) {

        public static final Spec NONE = new Spec(8, List.of("일본", "미국", "독일", "베트남"), 1.05, 1.2, 2, 6, 0.05,
                0.25, 24, 0.10, 0.002, 0.8, new double[]{1.0, 1.08, 1.18, 1.27, 1.35}, new int[]{2, 3, 4, 5, 6}, 4, 0.08, 2, 24);

        /** The multiplier of a company of this stage (1 ..): later stages are paid more for the same contract. */
        public double stageRatio(int stage) {
            return stageRatio[Math.clamp(stage, 1, stageRatio.length) - 1];
        }

        /** A drawn pallet count made an urgent one's (a third, rounded up: a day's work) or a big one's (× big.size). */
        public int pallets(int n, boolean urgent, boolean big) {
            if (big) n = (int) Math.round(n * bigSize);
            if (urgent) n = (n + 2) / 3;
            return Math.max(1, n);
        }

        /** The most pallets an offer of this kind can ask for now (older boards asked for more: they are cut down to it). */
        public int maxPallets(boolean urgent, boolean big) {
            return pallets(maxPallets, urgent, big);
        }

        /** How many contracts a company of this stage may take in one week. */
        public int perPlayer(int stage) {
            return perPlayer[Math.clamp(stage, 1, perPlayer.length) - 1];
        }

        static Spec parse(ConfigurationSection c, List<String> problems) {
            if (c == null) return NONE;
            List<String> buyers = c.getStringList("buyers");
            if (buyers.isEmpty()) buyers = NONE.buyers;
            List<Double> r = c.getDoubleList("ratio"), st = c.getDoubleList("stage-ratio");
            List<Integer> v = c.getIntegerList("pallets");
            List<Integer> per = c.getIntegerList("per-player");
            double[] stage = st.size() == 5 ? st.stream().mapToDouble(Double::doubleValue).toArray() : NONE.stageRatio;
            int[] perPlayer = per.size() == 5 ? per.stream().mapToInt(Integer::intValue).toArray() : NONE.perPlayer;
            if (st.size() != 5 && !st.isEmpty()) problems.add("contracts.stage-ratio 는 5개 (단계 1 ~ 5)");
            Spec s = new Spec(Math.clamp(c.getInt("per-week", NONE.perWeek), 1, 27), List.copyOf(buyers),
                    r.size() == 2 ? r.get(0) : NONE.minRatio, r.size() == 2 ? r.get(1) : NONE.maxRatio,
                    v.size() == 2 ? v.get(0) : NONE.minPallets, v.size() == 2 ? v.get(1) : NONE.maxPallets,
                    c.getDouble("deposit", NONE.deposit), c.getDouble("urgent.chance", NONE.urgentChance),
                    c.getInt("urgent.hours", NONE.urgentHours), c.getDouble("urgent.bonus", NONE.urgentBonus),
                    c.getDouble("curve", NONE.curve), c.getDouble("curve-floor", NONE.curveFloor), stage, perPlayer,
                    c.getInt("big.stage", NONE.bigStage), c.getDouble("big.bonus", NONE.bigBonus), c.getDouble("big.size", NONE.bigSize),
                    Math.clamp(c.getInt("hours", NONE.hours), 1, 24 * 7));
            if (s.minRatio <= 0 || s.maxRatio < s.minRatio) problems.add("contracts.ratio: [작은 값, 큰 값]");
            if (s.minPallets <= 0 || s.maxPallets < s.minPallets) problems.add("contracts.pallets: [작은 수, 큰 수]");
            return s;
        }
    }

    /**
     * One offer on the board: a buyer wants this many pallets of one product (a job's 모듬 팔레트 of one size or its 기본
     * 팔레트) of at least this quality, at ratio × the pallet's 원료값. urgent = 긴급 (24 hours from taking it, more pay);
     * big = 대형 (stage big.stage and up only: more pallets, more pay).
     */
    public record Offer(int idx, String buyer, String job, FactorySpec.Size size, int pallets, double ratio, int minQuality,
                        boolean urgent, boolean big) {

        public String product() {
            return job + "_" + size.id;
        }

        /** Does a pallet (job, size, quality) count toward it? */
        public boolean takes(String job, FactorySpec.Size size, int quality) {
            return this.job.equals(job) && this.size == size && quality >= minQuality;
        }
    }

    /** An offer a company took: delivered so far, the deposit held, when it ends. */
    public record Deal(int week, Offer offer, long deadline, int done, long deposit) {

        public boolean full() {
            return done >= offer.pallets();
        }

        public int left() {
            return Math.max(0, offer.pallets() - done);
        }

        public Deal delivered(int n) {
            return new Deal(week, offer, deadline, done + n, deposit);
        }

        /** The share of the deposit lost if it ends now (the undelivered pallets' share). */
        public long forfeit() {
            return offer.pallets() <= 0 ? 0 : Math.round((double) deposit * left() / offer.pallets());
        }
    }

    /**
     * The board of a week: deterministic for (seed, week), so a restart shows the same. lastWeek = how many pallets of
     * each product (Offer#product) were delivered on contracts the week before (the 수출 곡선 lowers their ratio).
     */
    public static List<Offer> board(Spec spec, FactorySpec fs, long seed, int week, Map<String, Integer> lastWeek) {
        return board(spec, fs, seed, week, lastWeek, 0);
    }

    /** The same, its offers numbered from base (a board rolled again within a week keeps clear of the old numbers). */
    public static List<Offer> board(Spec spec, FactorySpec fs, long seed, int week, Map<String, Integer> lastWeek, int base) {
        Random rnd = new Random(seed * 31 + week * 7919L + base * 104_729L);
        List<String> jobs = new ArrayList<>(fs.kinds().keySet());
        List<Offer> out = new ArrayList<>();
        if (jobs.isEmpty()) return out;
        for (int i = 0; i < spec.perWeek(); i++) {
            // every job turns up (rotated by the week), then at random
            String job = i < jobs.size() ? jobs.get((i + week) % jobs.size()) : jobs.get(rnd.nextInt(jobs.size()));
            boolean big = i == spec.perWeek() - 1 && spec.perWeek() >= 4;   // the last one: a 대형 contract
            out.add(offer(spec, rnd, base + i, job, big, lastWeek));
        }
        return out;
    }

    /**
     * One offer of a job (a filled contract's place on the board gets a new one of the same job, and big stays big):
     * size, pallets, ratio (lowered by the 곡선: sold = this product's contract pallets of the week before), quality, buyer.
     */
    public static Offer offer(Spec spec, Random rnd, int idx, String job, boolean big, Map<String, Integer> sold) {
        FactorySpec.Size size = switch (rnd.nextInt(5)) {
            case 0, 1 -> FactorySpec.Size.BASIC;
            case 2 -> FactorySpec.Size.S;
            case 3 -> FactorySpec.Size.M;
            default -> FactorySpec.Size.L;
        };
        boolean urgent = !big && rnd.nextDouble() < spec.urgentChance();
        int pallets = spec.pallets(spec.minPallets() + rnd.nextInt(spec.maxPallets() - spec.minPallets() + 1), urgent, big);
        double ratio = spec.minRatio() + rnd.nextDouble() * (spec.maxRatio() - spec.minRatio());
        if (urgent) ratio += spec.urgentBonus();
        if (big) ratio += spec.bigBonus();
        ratio *= Math.max(spec.curveFloor(), 1 - spec.curve() * sold.getOrDefault(job + "_" + size.id, 0));
        ratio = Math.round(ratio * 100) / 100.0;
        int q = rnd.nextInt(10) < 6 ? 1 : rnd.nextInt(10) < 7 ? 2 : 3;
        return new Offer(idx, spec.buyers().get(rnd.nextInt(spec.buyers().size())), job, size, pallets, ratio, q, urgent, big);
    }

    /** What one pallet of this offer pays (its contract price) for a company of this stage, at this quality (1 .. 3). */
    public static long unitPay(FactorySpec fs, Spec spec, Offer o, int stage, int quality, long raw) {
        double mixed = o.size() == FactorySpec.Size.BASIC ? 1.0 : fs.export().mixed();
        return Math.round(raw * mixed * o.ratio() * spec.stageRatio(stage) * fs.export().quality(quality));
    }

    /** The deposit for taking this offer: deposit × the whole contract's 원료값. */
    public static long deposit(Spec spec, Offer o, long raw) {
        return Math.round(spec.deposit() * raw * o.pallets());
    }

    /**
     * A buyer the board knows (one of buyers); an older name (a country only, from before the buyers had names) becomes one
     * of them, the same one every time for the same old name and offer.
     */
    public static String buyer(String old, int idx, List<String> buyers) {
        if (buyers.isEmpty() || buyers.contains(old)) return old;
        return buyers.get(Math.floorMod(old.hashCode() * 31 + idx, buyers.size()));
    }

    /** The offers with every buyer one the board knows ({@link #buyer}). */
    public static List<Offer> withBuyers(List<Offer> offers, List<String> buyers) {
        List<Offer> out = new ArrayList<>();
        for (Offer o : offers) {
            String b = buyer(o.buyer(), o.idx(), buyers);
            out.add(b.equals(o.buyer()) ? o : new Offer(o.idx(), b, o.job(), o.size(), o.pallets(), o.ratio(), o.minQuality(), o.urgent(), o.big()));
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------ stored as text

    /** An offer cut down to what the board asks for now (boards and deals from before 3.167.0 asked for dozens of pallets). */
    public static Offer fit(Offer o, Spec spec) {
        int max = spec.maxPallets(o.urgent(), o.big());
        return o.pallets() <= max ? o
                : new Offer(o.idx(), o.buyer(), o.job(), o.size(), max, o.ratio(), o.minQuality(), o.urgent(), o.big());
    }

    /** offers: idx,buyer,job,size,pallets,ratio,minQ,urgent,big joined by '/' */
    public static String encodeOffers(List<Offer> offers) {
        StringBuilder b = new StringBuilder();
        for (Offer o : offers) {
            if (!b.isEmpty()) b.append('/');
            b.append(offer(o));
        }
        return b.toString();
    }

    private static String offer(Offer o) {
        return o.idx() + "," + o.buyer() + "," + o.job() + "," + o.size().id + "," + o.pallets() + "," + o.ratio() + "," + o.minQuality()
                + "," + (o.urgent() ? 1 : 0) + "," + (o.big() ? 1 : 0);
    }

    private static Offer offer(String[] v, int at) {
        return new Offer(Integer.parseInt(v[at]), v[at + 1], v[at + 2], FactorySpec.Size.of(v[at + 3]), Integer.parseInt(v[at + 4]),
                Double.parseDouble(v[at + 5]), Integer.parseInt(v[at + 6]), v[at + 7].equals("1"), v[at + 8].equals("1"));
    }

    public static List<Offer> decodeOffers(String s) {
        List<Offer> out = new ArrayList<>();
        if (s == null || s.isBlank()) return out;
        for (String part : s.split("/")) {
            try {
                Offer o = offer(part.split(","), 0);
                if (o.size() != null) out.add(o);
            } catch (RuntimeException ignored) {
                // a broken entry is dropped
            }
        }
        return out;
    }

    /** deals: week,deadline,done,deposit,offer… joined by '/' */
    public static String encodeDeals(List<Deal> deals) {
        StringBuilder b = new StringBuilder();
        for (Deal d : deals) {
            if (!b.isEmpty()) b.append('/');
            b.append(d.week()).append(',').append(d.deadline()).append(',').append(d.done()).append(',').append(d.deposit()).append(',')
                    .append(offer(d.offer()));
        }
        return b.toString();
    }

    public static List<Deal> decodeDeals(String s) {
        List<Deal> out = new ArrayList<>();
        if (s == null || s.isBlank()) return out;
        for (String part : s.split("/")) {
            try {
                String[] v = part.split(",");
                Offer o = offer(v, 4);
                if (o.size() != null) out.add(new Deal(Integer.parseInt(v[0]), o, Long.parseLong(v[1]), Integer.parseInt(v[2]), Long.parseLong(v[3])));
            } catch (RuntimeException ignored) {
                // a broken entry is dropped
            }
        }
        return out;
    }

    /** counts: key=n joined by ',' */
    public static String encodeCounts(Map<String, Integer> m) {
        StringBuilder b = new StringBuilder();
        for (var e : m.entrySet()) {
            if (!b.isEmpty()) b.append(',');
            b.append(e.getKey()).append('=').append(e.getValue());
        }
        return b.toString();
    }

    public static Map<String, Integer> decodeCounts(String s) {
        Map<String, Integer> out = new HashMap<>();
        if (s == null || s.isBlank()) return out;
        for (String part : s.split(",")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            try {
                out.put(part.substring(0, eq), Integer.parseInt(part.substring(eq + 1)));
            } catch (NumberFormatException ignored) {
                // dropped
            }
        }
        return out;
    }
}
