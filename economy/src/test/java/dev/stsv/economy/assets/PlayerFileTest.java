package dev.stsv.economy.assets;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/** 관리자 자산: a saved player file read without the server (NBT, gzip), read only. */
class PlayerFileTest {

    static Map<String, Object> item(int slot, String id, int count, Map<String, Object> components) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("Slot", (byte) slot);
        m.put("id", id);
        m.put("count", count);
        if (components != null) m.put("components", components);
        return m;
    }

    static Nbt.Tags list(byte type, Object... values) {
        Nbt.Tags t = new Nbt.Tags(type);
        t.addAll(List.of(values));
        return t;
    }

    /** A file shaped like world/players/data/<uuid>.dat of this server version. */
    static Map<String, Object> sample() {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("DataVersion", 5023);
        root.put("Health", 20.0f);
        root.put("Pos", list(Nbt.DOUBLE, 1.5, 64.0, -3.25));
        root.put("UUID", new int[]{1, 2, 3, 4});
        Map<String, Object> custom = new LinkedHashMap<>();
        Map<String, Object> pbv = new LinkedHashMap<>();
        pbv.put("stsv:custom_item", "economy:ruby");
        custom.put("PublicBukkitValues", pbv);
        Map<String, Object> comps = new LinkedHashMap<>();
        comps.put("minecraft:custom_data", custom);
        root.put("Inventory", list(Nbt.COMPOUND,
                item(0, "minecraft:diamond", 12, null),
                item(1, "minecraft:paper", 1, comps),
                item(2, "minecraft:air", 1, null),           // never counted
                item(103, "minecraft:diamond_helmet", 1, null),  // an older file's armor slot
                item(-106, "minecraft:shield", 1, null)));     // an older file's off hand
        Map<String, Object> eq = new LinkedHashMap<>();
        Map<String, Object> feet = new LinkedHashMap<>();
        feet.put("id", "minecraft:iron_boots");
        feet.put("count", 1);
        eq.put("feet", feet);
        root.put("equipment", eq);
        root.put("EnderItems", list(Nbt.COMPOUND, item(5, "minecraft:emerald", 64, null), item(6, "minecraft:shulker_box", 1, null)));
        Map<String, Object> bv = new LinkedHashMap<>();
        bv.put("economy:guide_return", "items: abc\n");
        bv.put("stsv:hub_tip", (byte) 1);
        root.put("BukkitValues", bv);
        root.put("recipeBook", new LinkedHashMap<>());
        root.put("empty", new Nbt.Tags(Nbt.END));
        root.put("longs", new long[]{7L, -8L});
        root.put("bytes", new byte[]{1, 2, 3});
        return root;
    }

    @Test
    void readsASavedFileWithoutTheServer(@TempDir Path dir) throws IOException {
        UUID u = UUID.randomUUID();
        Path f = dir.resolve("players").resolve("data").resolve(u + ".dat");
        Files.createDirectories(f.getParent());
        Files.write(f, Nbt.writeGzip(sample()));
        byte[] before = Files.readAllBytes(f);
        long mtime = Files.getLastModifiedTime(f).toMillis();

        assertEquals(f, PlayerFile.find(dir, u));
        // the main world's own folder on newer servers: world/dimensions/minecraft/overworld
        assertEquals(f, PlayerFile.find(dir.resolve("dimensions").resolve("minecraft").resolve("overworld"), u));
        PlayerFile.Stored s = PlayerFile.read(f);
        assertEquals(5023, s.dataVersion());
        assertEquals(List.of("minecraft:diamond", "minecraft:paper"), s.inventory().stream().map(i -> PlayerFile.id(i.tag())).toList());
        assertEquals(12, PlayerFile.count(s.inventory().getFirst().tag()));
        assertEquals(List.of("minecraft:diamond_helmet", "minecraft:shield", "minecraft:iron_boots"),
                s.equipment().stream().map(i -> PlayerFile.id(i.tag())).toList());
        assertEquals(List.of("minecraft:emerald", "minecraft:shulker_box"), s.ender().stream().map(i -> PlayerFile.id(i.tag())).toList());
        assertEquals(64, PlayerFile.count(s.ender().getFirst().tag()));
        assertFalse(s.inventory().getFirst().tag().containsKey("Slot"), "the slot is not part of the item");
        assertEquals("items: abc\n", PlayerFile.tag(s, "economy:guide_return"));
        assertNull(PlayerFile.tag(s, "stsv:hub_tip"), "not a string tag");
        // read only: the file is exactly as it was
        assertArrayEquals(before, Files.readAllBytes(f));
        assertEquals(mtime, Files.getLastModifiedTime(f).toMillis());
    }

    @Test
    void olderLayoutAndMissingFile(@TempDir Path dir) throws IOException {
        UUID u = UUID.randomUUID();
        assertNull(PlayerFile.find(dir, u));
        Path old = dir.resolve("playerdata").resolve(u + ".dat");
        Files.createDirectories(old.getParent());
        Files.write(old, Nbt.writeGzip(sample()));
        assertEquals(old, PlayerFile.find(dir, u));
    }

    @Test
    void itemBytesCarryTheDataVersion() throws IOException {
        PlayerFile.Stored s = PlayerFile.parse(sample());
        Map<String, Object> tag = s.inventory().get(1).tag();
        Map<String, Object> back = Nbt.readGzip(PlayerFile.itemBytes(tag, s.dataVersion()));
        assertEquals("minecraft:paper", back.get("id"));
        assertEquals(1, back.get("count"));
        assertEquals(5023, back.get("DataVersion"));
        @SuppressWarnings("unchecked") Map<String, Object> comps = (Map<String, Object>) back.get("components");
        assertTrue(comps.toString().contains("economy:ruby"));
    }

    @Test
    void roundTripKeepsEveryTagType() throws IOException {
        Map<String, Object> back = Nbt.readGzip(Nbt.writeGzip(sample()));
        assertEquals(1.5, ((List<?>) back.get("Pos")).getFirst());
        assertEquals(Nbt.DOUBLE, ((Nbt.Tags) back.get("Pos")).type);
        assertArrayEquals(new int[]{1, 2, 3, 4}, (int[]) back.get("UUID"));
        assertArrayEquals(new long[]{7L, -8L}, (long[]) back.get("longs"));
        assertArrayEquals(new byte[]{1, 2, 3}, (byte[]) back.get("bytes"));
        assertEquals(20.0f, back.get("Health"));
        assertTrue(((List<?>) back.get("empty")).isEmpty());
    }

    @Test
    void brokenFilesAreRefusedNotTrusted() throws IOException {
        // not gzip
        assertThrows(IOException.class, () -> Nbt.readGzip(new byte[]{1, 2, 3}));
        // cut short
        byte[] whole = Nbt.writeGzip(sample());
        byte[] raw = new java.util.zip.GZIPInputStream(new ByteArrayInputStream(whole)).readAllBytes();
        assertThrows(IOException.class, () -> Nbt.read(new ByteArrayInputStream(java.util.Arrays.copyOf(raw, raw.length / 2))));
        // a list claiming two billion entries
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(b))) {
            out.writeByte(Nbt.COMPOUND);
            out.writeUTF("");
            out.writeByte(Nbt.INT_ARRAY);
            out.writeUTF("x");
            out.writeInt(Integer.MAX_VALUE);
        }
        assertThrows(IOException.class, () -> Nbt.readGzip(b.toByteArray()));
    }
}
