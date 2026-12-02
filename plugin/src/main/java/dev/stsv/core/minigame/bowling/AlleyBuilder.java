package dev.stsv.core.minigame.bowling;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Puts the 볼링장 ({@link AlleyLayout}) into the minigame world the way 장기알까기's BoardBuilder does: the chunks loaded
 * first (asynchronously, held while it builds), the hall's whole box cleared, then its blocks bottom up, a few thousand
 * a tick, set without updates.
 */
final class AlleyBuilder {

    private final Plugin plugin;
    private final World world;
    private final AlleyLayout layout, clear;
    private final int perTick;
    private final Runnable done;
    private final List<Chunk> held = new ArrayList<>();
    private final Map<String, BlockData> parsed = new HashMap<>();
    private BukkitTask task;
    private int pending;
    private int phase;      // 0 clearing, 1 blocks
    private int cursor;
    private List<AlleyLayout.Block> blocks;

    /** clear: the box emptied first (the hall as it may have been built before, with more lanes). */
    AlleyBuilder(Plugin plugin, World world, AlleyLayout layout, AlleyLayout clear, int perTick, Runnable done) {
        this.plugin = plugin;
        this.world = world;
        this.layout = layout;
        this.clear = clear;
        this.perTick = Math.max(500, perTick);
        this.done = done;
    }

    void start() {
        for (int[] c : clear.chunks()) {
            pending++;
            world.getChunkAtAsync(c[0], c[1], true).whenComplete((ch, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
                if (ch != null && task != null) {
                    ch.addPluginChunkTicket(plugin);
                    held.add(ch);
                }
                pending--;
            }));
        }
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    boolean running() {
        return task != null;
    }

    void cancel() {
        if (task != null) task.cancel();
        task = null;
        for (Chunk c : held) c.removePluginChunkTicket(plugin);
        held.clear();
    }

    private void tick() {
        if (pending > 0) return;
        int budget = perTick;
        int w = clear.maxBx() - clear.minBx() + 1, d = clear.maxBz() - clear.minBz() + 1;
        while (budget > 0) {
            if (phase == 0) {
                if (cursor >= w * d) {
                    phase = 1;
                    cursor = 0;
                    blocks = layout.blocks();
                    continue;
                }
                int x = clear.blockX(clear.minBx() + cursor / d), z = clear.blockZ(clear.minBz() + cursor % d);
                for (int y = layout.baseY() - 3; y <= layout.baseY() + AlleyLayout.HEIGHT + 3; y++) {
                    var b = world.getBlockAt(x, y, z);
                    if (!b.getType().isAir()) b.setType(Material.AIR, false);
                }
                cursor++;
                budget -= 8;
            } else {
                if (cursor >= blocks.size()) {
                    cancel();
                    done.run();
                    return;
                }
                AlleyLayout.Block b = blocks.get(cursor++);
                BlockData data = parsed.computeIfAbsent(b.data(), Bukkit::createBlockData);
                int wy = layout.baseY() + b.y();
                if (wy >= world.getMinHeight() && wy < world.getMaxHeight())
                    world.getBlockAt(layout.blockX(b.x()), wy, layout.blockZ(b.z())).setBlockData(data, false);
                budget--;
            }
        }
    }
}
