package dev.stsv.core.minigame.alkkagi;

/**
 * The janggi pieces as 알까기 discs: size and weight by rank (궁 the biggest and heaviest, 차 · 포 · 마 · 상 in the middle,
 * 사 · 졸 small and light), the model ids of content/stsv/models (janggi_&lt;cho|han&gt;_&lt;kind&gt;), the starting layout.
 * No Bukkit types.
 */
public final class Piece {

    /** The two sides: 초 (green, at the bottom, ranks 0-3, moves first) and 한 (red, at the top). */
    public enum Side {
        CHO("cho", "초", 0x2fa84f), HAN("han", "한", 0xe0362c);

        public final String id;
        public final String label;
        public final int rgb;

        Side(String id, String label, int rgb) {
            this.id = id;
            this.label = label;
            this.rgb = rgb;
        }

        public Side other() {
            return this == CHO ? HAN : CHO;
        }
    }

    /** Diameters as drawn (§6): king 1.0, middle 0.82, small 0.66 blocks. Masses grow with the disc's area. */
    public enum Kind {
        KING("king", "궁", 1.00, 2.4, 15),
        CHA("cha", "차", 0.82, 1.55, 13),
        PO("po", "포", 0.82, 1.55, 7),
        MA("ma", "마", 0.82, 1.55, 5),
        SANG("sang", "상", 0.82, 1.55, 3),
        SA("sa", "사", 0.66, 1.0, 3),
        JOL("jol", "졸", 0.66, 1.0, 2);

        public final String id;
        public final String label;
        public final double diameter;
        public final double radius;
        public final double mass;
        /** what losing it costs (janggi's usual piece values; the king, the hardest to move, the most) */
        public final int value;

        Kind(String id, String label, double diameter, double mass, int value) {
            this.id = id;
            this.label = label;
            this.diameter = diameter;
            this.radius = diameter / 2;
            this.mass = mass;
            this.value = value;
        }

        /** 졸 is 兵 (병) on 한's side. */
        public String label(Side side) {
            return this == JOL && side == Side.HAN ? "병" : label;
        }
    }

    /** One piece on the starting board: its side, kind and intersection (file 0-8 left to right, rank 0-9 from 초's side). */
    public record Start(Side side, Kind kind, int file, int rank) {}

    public static final int FILES = 9, RANKS = 10;

    private Piece() {}

    /** The model id of a piece (content/stsv/models): janggi_cho_king, janggi_han_jol ... */
    public static String model(Side side, Kind kind) {
        return "janggi_" + side.id + "_" + kind.id;
    }

    /**
     * The real janggi opening: 차 마 상 사 _ 사 상 마 차 on the back rank, 궁 in the middle of the palace, 포 on the third rank
     * behind the 마, five 졸 on the fourth; 한 the same, mirrored at the top. 16 a side, 초 first.
     */
    public static java.util.List<Start> layout() {
        java.util.List<Start> out = new java.util.ArrayList<>();
        for (Side s : Side.values()) {
            java.util.function.IntUnaryOperator rank = r -> s == Side.CHO ? r : RANKS - 1 - r;
            Kind[] back = {Kind.CHA, Kind.MA, Kind.SANG, Kind.SA, null, Kind.SA, Kind.SANG, Kind.MA, Kind.CHA};
            for (int f = 0; f < FILES; f++) if (back[f] != null) out.add(new Start(s, back[f], f, rank.applyAsInt(0)));
            out.add(new Start(s, Kind.KING, 4, rank.applyAsInt(1)));
            out.add(new Start(s, Kind.PO, 1, rank.applyAsInt(2)));
            out.add(new Start(s, Kind.PO, 7, rank.applyAsInt(2)));
            for (int f = 0; f < FILES; f += 2) out.add(new Start(s, Kind.JOL, f, rank.applyAsInt(3)));
        }
        return out;
    }
}
