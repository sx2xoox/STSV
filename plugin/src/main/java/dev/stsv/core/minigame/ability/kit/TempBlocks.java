package dev.stsv.core.minigame.ability.kit;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Blocks an ability puts in the arena for a while (a wall, ice, a cage): only where there is air or something a player
 * walks through, never over the arena's own blocks; each goes back to what was there after its time, when its owner is
 * out, or when the match ends. Every pending one is written to the match's own journal file (data/ability_tempblocks/) once a
 * second while any stand, so a crash leaves nothing: {@link #recover} puts the journal's blocks back on the next start.
 */
public final class TempBlocks {

    private record Placed(UUID owner, Block block, String before, long until) {}

    private final Map<Block, Placed> placed = new LinkedHashMap<>();
    private final File journal;
    private final Logger log;
    private boolean dirty;
    private long now;

    public TempBlocks(File journal, Logger log) {
        this.journal = journal;
        this.log = log;
    }

    /** Can a temporary block go here (air, grass, flowers, a carpet of snow: nothing solid of the arena's)? */
    public static boolean free(Block b) {
        return b.getType().isAir() || (b.isPassable() && !b.isLiquid() && b.getType() != org.bukkit.Material.WATER);
    }

    /** Does a living body (players, dummies, clones) overlap b? */
    private static boolean occupied(Block b) {
        org.bukkit.util.BoundingBox box = org.bukkit.util.BoundingBox.of(b);
        return !b.getWorld().getNearbyEntities(box, e -> e instanceof org.bukkit.entity.LivingEntity).isEmpty();
    }

    /** Puts data at b for ticks (owner: whose); false when the spot is taken. A block placed twice keeps its first "before". */
    public boolean place(UUID owner, Block b, BlockData data, int ticks) {
        Placed old = placed.get(b);
        if (old == null && !free(b)) return false;
        // never inside anyone (the caster above all): a solid block in a body traps or shoves them
        if (old == null && data.getMaterial().isSolid() && occupied(b)) return false;
        String before = old != null ? old.before : b.getBlockData().getAsString();
        b.setBlockData(data, false);
        placed.put(b, new Placed(owner, b, before, now + Math.max(1, ticks)));
        dirty = true;
        return true;
    }

    public boolean isTemp(Block b) {
        return placed.containsKey(b);
    }

    /** Puts one back now. */
    public void revert(Block b) {
        Placed p = placed.remove(b);
        if (p != null) restore(p);
        dirty = true;
    }

    private void restore(Placed p) {
        try {
            p.block.setBlockData(Bukkit.createBlockData(p.before), false);
        } catch (IllegalArgumentException e) {
            p.block.setType(org.bukkit.Material.AIR, false);
        }
    }

    public void tick(long tick) {
        now = tick;
        for (Iterator<Placed> it = placed.values().iterator(); it.hasNext(); ) {
            Placed p = it.next();
            if (p.until <= now) {
                it.remove();
                restore(p);
                dirty = true;
            }
        }
        if (tick % 20 == 0 && dirty) save();
    }

    public void release(UUID owner) {
        for (Iterator<Placed> it = placed.values().iterator(); it.hasNext(); ) {
            Placed p = it.next();
            if (owner.equals(p.owner)) {
                it.remove();
                restore(p);
                dirty = true;
            }
        }
    }

    public void releaseAll() {
        for (Placed p : placed.values()) restore(p);
        placed.clear();
        dirty = true;
        save();
    }

    public int size() {
        return placed.size();
    }

    private void save() {
        dirty = false;
        if (placed.isEmpty()) {
            if (journal.exists() && !journal.delete()) log.warning("[능력자 대전] " + journal + " 를 지우지 못함");
            return;
        }
        YamlConfiguration y = new YamlConfiguration();
        List<String> rows = new ArrayList<>();
        for (Placed p : placed.values()) {
            Block b = p.block;
            rows.add(b.getWorld().getName() + " " + b.getX() + " " + b.getY() + " " + b.getZ() + " " + p.before);
        }
        y.set("blocks", rows);
        try {
            journal.getParentFile().mkdirs();
            y.save(journal);
        } catch (IOException e) {
            log.warning("[능력자 대전] 임시 블록 기록 실패: " + e.getMessage());
        }
    }

    /** After a crash: the journal's blocks back as they were. Returns how many. */
    public static int recover(File journal, Logger log) {
        if (!journal.exists()) return 0;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(journal);
        int n = 0;
        for (String row : y.getStringList("blocks")) {
            String[] a = row.split(" ", 5);
            if (a.length < 5) continue;
            World w = Bukkit.getWorld(a[0]);
            if (w == null) continue;
            try {
                w.getBlockAt(Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3])).setBlockData(Bukkit.createBlockData(a[4]), false);
                n++;
            } catch (IllegalArgumentException e) {
                log.warning("[능력자 대전] 임시 블록 복구 실패: " + row);
            }
        }
        if (!journal.delete()) log.warning("[능력자 대전] " + journal + " 를 지우지 못함");
        return n;
    }
}
