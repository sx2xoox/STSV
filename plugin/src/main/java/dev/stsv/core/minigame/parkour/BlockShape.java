package dev.stsv.core.minigame.parkour;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * How a block feels to a player's feet, close to the game: its collision boxes (in the block, 0..1; fences and walls
 * reach 1.5 high), whether it is climbed (ladders, vines), its slipperiness (ice), whether it bounces (slime) and whether
 * touching it counts as a fall (water, lava). Only what the courses use is drawn exactly; anything unknown is a full
 * block, which errs towards "harder" for the jump checker. Pure.
 *
 * @param boxes    {x1, y1, z1, x2, y2, z2} each, block units
 * @param climb    a ladder or a vine: holding forward against it climbs
 * @param friction the block's slipperiness (0.6 most, ice 0.98, blue ice 0.989, slime 0.8)
 * @param bounce   slime: a fall onto it bounces back up
 * @param kill     water or lava: a runner touching it has fallen
 */
public record BlockShape(List<double[]> boxes, boolean climb, double friction, boolean bounce, boolean kill) {

    static final BlockShape AIR = new BlockShape(List.of(), false, 0.6, false, false);
    static final BlockShape FULL = new BlockShape(List.of(new double[]{0, 0, 0, 1, 1, 1}), false, 0.6, false, false);

    private static final Map<String, BlockShape> CACHE = new ConcurrentHashMap<>();

    private static final Set<String> PASS = Set.of("air", "cave_air", "void_air", "light", "structure_void", "short_grass", "tall_grass", "fern",
            "large_fern", "dead_bush", "dandelion", "poppy", "blue_orchid", "allium", "azure_bluet", "red_tulip", "orange_tulip", "white_tulip",
            "pink_tulip", "oxeye_daisy", "cornflower", "lily_of_the_valley", "torchflower", "wither_rose", "sunflower", "lilac", "rose_bush",
            "peony", "torch", "wall_torch", "soul_torch", "soul_wall_torch", "lantern_hanging_none", "redstone_wire", "tripwire", "vine",
            "glow_lichen", "sugar_cane", "kelp", "kelp_plant", "seagrass", "tall_seagrass", "cobweb", "pink_petals", "wildflowers", "leaf_litter",
            "fire", "soul_fire", "lever", "sweet_berry_bush", "hanging_roots", "spore_blossom", "weeping_vines", "weeping_vines_plant",
            "twisting_vines", "twisting_vines_plant", "cave_vines", "cave_vines_plant", "rail", "powered_rail", "detector_rail", "activator_rail",
            "nether_portal", "end_gateway", "bubble_column", "string", "sea_pickle", "small_dripleaf", "firefly_bush", "bush", "short_dry_grass",
            "tall_dry_grass", "cactus_flower", "open_eyeblossom", "closed_eyeblossom", "pale_hanging_moss", "frogspawn", "resin_clump",
            "sculk_vein", "crimson_roots", "warped_roots", "nether_sprouts", "crimson_fungus", "warped_fungus", "brown_mushroom", "red_mushroom");

    /** The block's name without "minecraft:" and properties. */
    public static String name(String data) {
        String d = data;
        int c = d.indexOf(':');
        int b = d.indexOf('[');
        if (c >= 0 && (b < 0 || c < b)) d = d.substring(c + 1);
        b = d.indexOf('[');
        return b < 0 ? d : d.substring(0, b);
    }

    /** A block state's properties. */
    public static Map<String, String> props(String data) {
        Map<String, String> out = new HashMap<>();
        int b = data.indexOf('[');
        if (b < 0) return out;
        for (String kv : data.substring(b + 1, data.length() - 1).split(",")) {
            int e = kv.indexOf('=');
            if (e > 0) out.put(kv.substring(0, e).trim(), kv.substring(e + 1).trim());
        }
        return out;
    }

    public static BlockShape of(String data) {
        if (data == null) return AIR;
        return CACHE.computeIfAbsent(data, BlockShape::parse);
    }

    public boolean solid() {
        return !boxes.isEmpty();
    }

    /** The highest point of its boxes (1 a full block, 0.5 a bottom slab, 1.5 a fence), 0 when it has none. */
    public double top() {
        double t = 0;
        for (double[] b : boxes) t = Math.max(t, b[4]);
        return t;
    }

    private static double[] px(double x1, double y1, double z1, double x2, double y2, double z2) {
        return new double[]{x1 / 16, y1 / 16, z1 / 16, x2 / 16, y2 / 16, z2 / 16};
    }

    private static BlockShape boxes(double[]... b) {
        return new BlockShape(List.of(b), false, 0.6, false, false);
    }

    private static BlockShape parse(String data) {
        String n = name(data);
        Map<String, String> p = props(data);
        if (n.equals("water") || n.equals("lava")) return new BlockShape(List.of(), false, 0.6, false, true);
        if (n.equals("ladder")) {
            double[] b = switch (p.getOrDefault("facing", "north")) {
                case "south" -> px(0, 0, 0, 16, 16, 3);
                case "east" -> px(0, 0, 0, 3, 16, 16);
                case "west" -> px(13, 0, 0, 16, 16, 16);
                default -> px(0, 0, 13, 16, 16, 16);
            };
            return new BlockShape(List.of(b), true, 0.6, false, false);
        }
        if (n.equals("vine") || n.endsWith("_vines") || n.endsWith("_vines_plant")) return new BlockShape(List.of(), true, 0.6, false, false);
        if (n.equals("scaffolding")) return new BlockShape(List.of(px(0, 14, 0, 16, 16, 16), px(0, 0, 0, 2, 14, 2), px(14, 0, 0, 16, 14, 2),
                px(0, 0, 14, 2, 14, 16), px(14, 0, 14, 16, 14, 16)), true, 0.6, false, false);
        if (PASS.contains(n) || n.endsWith("_sapling") || n.endsWith("_sign") || n.endsWith("_banner") || n.endsWith("_button")
                || n.endsWith("_pressure_plate") || n.endsWith("_coral_fan") || n.endsWith("_coral_wall_fan") || n.endsWith("_coral")
                || n.endsWith("_tulip") || n.equals("lightning_rod_none")) return AIR;
        if (n.equals("slime_block")) return new BlockShape(FULL.boxes, false, 0.8, true, false);
        if (n.equals("ice") || n.equals("packed_ice") || n.equals("frosted_ice")) return new BlockShape(FULL.boxes, false, 0.98, false, false);
        if (n.equals("blue_ice")) return new BlockShape(FULL.boxes, false, 0.989, false, false);
        if (n.endsWith("_slab")) {
            return switch (p.getOrDefault("type", "bottom")) {
                case "top" -> boxes(px(0, 8, 0, 16, 16, 16));
                case "double" -> FULL;
                default -> boxes(px(0, 0, 0, 16, 8, 16));
            };
        }
        if (n.endsWith("_stairs")) {
            boolean top = p.getOrDefault("half", "bottom").equals("top");
            double[] base = top ? px(0, 8, 0, 16, 16, 16) : px(0, 0, 0, 16, 8, 16);
            double y1 = top ? 0 : 8, y2 = top ? 8 : 16;
            double[] step = switch (p.getOrDefault("facing", "north")) {
                case "south" -> px(0, y1, 8, 16, y2, 16);
                case "east" -> px(8, y1, 0, 16, y2, 16);
                case "west" -> px(0, y1, 0, 8, y2, 16);
                default -> px(0, y1, 0, 16, y2, 8);
            };
            return boxes(base, step);
        }
        if (n.endsWith("_carpet") || n.equals("moss_carpet") || n.equals("pale_moss_carpet")) return boxes(px(0, 0, 0, 16, 1, 16));
        if (n.equals("snow")) {
            int layers = Integer.parseInt(p.getOrDefault("layers", "1"));
            return layers <= 1 ? AIR : boxes(px(0, 0, 0, 16, (layers - 1) * 2, 16));
        }
        if (n.equals("lily_pad")) return boxes(px(1, 0, 1, 15, 1.5, 15));
        if (n.endsWith("_trapdoor")) {
            if (p.getOrDefault("open", "false").equals("true")) {
                return boxes(switch (p.getOrDefault("facing", "north")) {
                    case "south" -> px(0, 0, 0, 16, 16, 3);
                    case "east" -> px(0, 0, 0, 3, 16, 16);
                    case "west" -> px(13, 0, 0, 16, 16, 16);
                    default -> px(0, 0, 13, 16, 16, 16);
                });
            }
            return p.getOrDefault("half", "bottom").equals("top") ? boxes(px(0, 13, 0, 16, 16, 16)) : boxes(px(0, 0, 0, 16, 3, 16));
        }
        if (n.endsWith("_fence_gate")) {
            if (p.getOrDefault("open", "false").equals("true")) return AIR;
            String f = p.getOrDefault("facing", "north");
            return f.equals("east") || f.equals("west") ? boxes(px(6, 0, 0, 10, 24, 16)) : boxes(px(0, 0, 6, 16, 24, 10));
        }
        if (n.endsWith("_fence")) return arms(p, 6, 10, 24, true);
        if (n.endsWith("_wall")) return arms(p, 4, 12, 24, false);
        if (n.endsWith("_pane") || n.equals("iron_bars")) return arms(p, 7, 9, 16, true);
        if (n.equals("lantern") || n.equals("soul_lantern")) {
            return p.getOrDefault("hanging", "false").equals("true") ? boxes(px(5, 1, 5, 11, 10, 11)) : boxes(px(5, 0, 5, 11, 9, 11));
        }
        if (n.equals("chain") || n.equals("iron_chain") || n.equals("end_rod") || n.equals("lightning_rod")) {
            String axis = p.containsKey("axis") ? p.get("axis") : switch (p.getOrDefault("facing", "up")) {
                case "north", "south" -> "z";
                case "east", "west" -> "x";
                default -> "y";
            };
            return switch (axis) {
                case "x" -> boxes(px(0, 6.5, 6.5, 16, 9.5, 9.5));
                case "z" -> boxes(px(6.5, 6.5, 0, 9.5, 9.5, 16));
                default -> boxes(px(6.5, 0, 6.5, 9.5, 16, 9.5));
            };
        }
        if (n.equals("flower_pot") || n.startsWith("potted_")) return boxes(px(5, 0, 5, 11, 6, 11));
        if (n.endsWith("candle") || n.endsWith("candles")) return boxes(px(6, 0, 6, 10, 6, 10));
        if (n.equals("campfire") || n.equals("soul_campfire")) return boxes(px(0, 0, 0, 16, 7, 16));
        if (n.endsWith("_bed")) return boxes(px(0, 0, 0, 16, 9, 16));
        if (n.endsWith("_head") || n.endsWith("_skull")) return boxes(px(4, 0, 4, 12, 8, 12));
        if (n.equals("chest") || n.equals("trapped_chest") || n.equals("ender_chest")) return boxes(px(1, 0, 1, 15, 14, 15));
        if (n.equals("dirt_path") || n.equals("farmland") || n.equals("mud") || n.equals("soul_sand")) return boxes(px(0, 0, 0, 16, 15, 16));
        if (n.equals("enchanting_table")) return boxes(px(0, 0, 0, 16, 12, 16));
        if (n.equals("stonecutter")) return boxes(px(0, 0, 0, 16, 9, 16));
        if (n.equals("daylight_detector")) return boxes(px(0, 0, 0, 16, 6, 16));
        if (n.equals("bell")) return boxes(px(4, 4, 4, 12, 13, 12));
        if (n.equals("decorated_pot")) return boxes(px(1, 0, 1, 15, 16, 15));
        if (n.equals("cake")) return boxes(px(1, 0, 1, 15, 8, 15));
        if (n.equals("turtle_egg") || n.equals("sniffer_egg")) return boxes(px(3, 0, 3, 13, 7, 13));
        if (n.endsWith("_door")) return AIR;   // never used on a route: drawn as nothing to be safe
        return FULL;
    }

    /** A post with arms to the sides that are joined (fences, walls, panes): height h in pixels. */
    private static BlockShape arms(Map<String, String> p, double a, double b, double h, boolean thinArms) {
        List<double[]> out = new ArrayList<>();
        out.add(px(a, 0, a, b, h, b));
        double aa = thinArms ? a : a + 1, bb = thinArms ? b : b - 1;
        if (joined(p.get("north"))) out.add(px(aa, 0, 0, bb, h, a));
        if (joined(p.get("south"))) out.add(px(aa, 0, b, bb, h, 16));
        if (joined(p.get("west"))) out.add(px(0, 0, aa, a, h, bb));
        if (joined(p.get("east"))) out.add(px(b, 0, aa, 16, h, bb));
        return new BlockShape(List.copyOf(out), false, 0.6, false, false);
    }

    private static boolean joined(String v) {
        return v != null && !v.equals("false") && !v.equals("none");
    }
}
