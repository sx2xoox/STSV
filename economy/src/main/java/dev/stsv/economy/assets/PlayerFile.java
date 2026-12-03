package dev.stsv.economy.assets;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What a saved player file (world/players/data/&lt;uuid&gt;.dat, older servers world/playerdata/) holds that is worth
 * something: the inventory (with armor and off hand: the "equipment" compound of newer versions, slots 100-103 / -106 of
 * older), the ender chest, and the plugin tags (BukkitValues: an inventory kept aside while in the tutorial or a minigame).
 * Read only, never written. Pure (unit-tested): no server classes.
 */
public final class PlayerFile {

    private PlayerFile() {}

    /** One item compound as saved ({id, count, components}), its slot dropped. */
    public record Item(int slot, Map<String, Object> tag) {}

    public record Stored(int dataVersion, List<Item> inventory, List<Item> equipment, List<Item> ender, Map<String, Object> tags) {
        public int items() {
            return inventory.size() + equipment.size() + ender.size();
        }
    }

    /** Where a player's file can be: the new layout first, then the old one. */
    public static List<Path> candidates(Path worldFolder, UUID player) {
        return List.of(worldFolder.resolve("players").resolve("data").resolve(player + ".dat"),
                worldFolder.resolve("playerdata").resolve(player + ".dat"));
    }

    /**
     * The first existing candidate, or null. Looked for in the world folder and up to three folders above it: on newer
     * servers the main world's folder is world/dimensions/minecraft/overworld while the players are in world/players/data.
     */
    public static Path find(Path worldFolder, UUID player) {
        Path dir = worldFolder;
        for (int up = 0; up <= 3 && dir != null; up++, dir = dir.getParent()) {
            for (Path p : candidates(dir, player)) if (Files.isRegularFile(p)) return p;
        }
        return null;
    }

    public static Stored read(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            return parse(Nbt.readGzip(in));
        }
    }

    @SuppressWarnings("unchecked")
    public static Stored parse(Map<String, Object> root) {
        int dv = root.get("DataVersion") instanceof Integer i ? i : 0;
        List<Item> inv = new ArrayList<>(), eq = new ArrayList<>(), ender = new ArrayList<>();
        for (Map<String, Object> t : compounds(root.get("Inventory"))) {
            int slot = t.get("Slot") instanceof Number n ? n.intValue() : -1;
            if (!real(t)) continue;
            // before the equipment compound: 100-103 armor, -106 the off hand
            if (slot >= 100 && slot <= 103 || slot == -106) eq.add(new Item(slot, strip(t)));
            else inv.add(new Item(slot, strip(t)));
        }
        if (root.get("equipment") instanceof Map<?, ?> m) {
            int k = 0;
            for (Map.Entry<String, Object> e : ((Map<String, Object>) m).entrySet()) {
                if (e.getValue() instanceof Map<?, ?> t && real((Map<String, Object>) t)) eq.add(new Item(200 + k, strip((Map<String, Object>) t)));
                k++;
            }
        }
        for (Map<String, Object> t : compounds(root.get("EnderItems"))) {
            if (!real(t)) continue;
            ender.add(new Item(t.get("Slot") instanceof Number n ? n.intValue() : -1, strip(t)));
        }
        Map<String, Object> tags = root.get("BukkitValues") instanceof Map<?, ?> b ? (Map<String, Object>) b : Map.of();
        return new Stored(dv, inv, eq, ender, tags);
    }

    /** A string plugin tag ("economy:guide_return"), or null. */
    public static String tag(Stored s, String key) {
        return s.tags().get(key) instanceof String v ? v : null;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> compounds(Object list) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (list instanceof List<?> l) for (Object o : l) if (o instanceof Map<?, ?> m) out.add((Map<String, Object>) m);
        return out;
    }

    private static boolean real(Map<String, Object> t) {
        Object id = t.get("id");
        if (!(id instanceof String s) || s.isEmpty() || s.equals("minecraft:air")) return false;
        Object n = t.containsKey("count") ? t.get("count") : t.get("Count");
        return !(n instanceof Number c) || c.intValue() > 0;
    }

    private static Map<String, Object> strip(Map<String, Object> t) {
        Map<String, Object> c = new LinkedHashMap<>(t);
        c.remove("Slot");
        return c;
    }

    /** The id of a saved item ("minecraft:diamond"). */
    public static String id(Map<String, Object> tag) {
        return tag.get("id") instanceof String s ? s : "minecraft:air";
    }

    public static int count(Map<String, Object> tag) {
        Object n = tag.containsKey("count") ? tag.get("count") : tag.get("Count");
        return n instanceof Number c ? Math.max(1, c.intValue()) : 1;
    }

    /** One item as {@code ItemStack.deserializeBytes} reads it: its compound with the file's DataVersion, gzipped. */
    public static byte[] itemBytes(Map<String, Object> tag, int dataVersion) {
        Map<String, Object> root = new LinkedHashMap<>(tag);
        root.put("DataVersion", dataVersion);
        return Nbt.writeGzip(root);
    }
}
