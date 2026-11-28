package dev.stsv.core.minigame.alkkagi;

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
 * Puts the 장기알까기 tables ({@link BoardLayout}) into the minigame world, like the circuit's TrackBuilder: the chunks
 * loaded first (asynchronously, held while it builds), the table's whole area cleared, then its blocks bottom up, a few
 * thousand a tick, set without updates. One table after another.
 */
final class BoardBuilder {

    private final Plugin plugin;
    private final World world;
    private final List<BoardLayout> layouts;
    private final int perTick;
    private final Runnable done;
    private final List<Chunk> held = new ArrayList<>();
    private final Map<String, BlockData> parsed = new HashMap<>();
    private BukkitTask task;
    private int pending;
    private int table;
    private int phase;      // 0 clearing, 1 blocks
    private int cursor;
    private List<BoardLayout.Block> blocks;

    BoardBuilder(Plugin plugin, World world, List<BoardLayout> layouts, int perTick, Runnable done) {
        this.plugin = plugin;
        this.world = world;
        this.layouts = layouts;
        this.perTick = Math.max(500, perTick);
        this.done = done;
    }

    void start() {
        for (BoardLayout l : layouts) {
            for (int[] c : l.chunks()) {
                pending++;
                world.getChunkAtAsync(c[0], c[1], true).whenComplete((ch, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (ch != null && task != null) {
                        ch.addPluginChunkTicket(plugin);
                        held.add(ch);
                    }
                    pending--;
                }));
            }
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
        while (budget > 0) {
            if (table >= layouts.size()) {
                cancel();
                done.run();
                return;
            }
            BoardLayout l = layouts.get(table);
            if (phase == 0) {
                // a column a step: everything the table's area held (an older build), from under it to over its walls
                int w = BoardLayout.OUT_MAX_X - BoardLayout.OUT_MIN_X + 1, d = BoardLayout.OUT_MAX_Z - BoardLayout.OUT_MIN_Z + 1;
                if (cursor >= w * d) {
                    phase = 1;
                    cursor = 0;
                    blocks = l.blocks();
                    continue;
                }
                int x = l.originX() + BoardLayout.OUT_MIN_X + cursor / d, z = l.originZ() + BoardLayout.OUT_MIN_Z + cursor % d;
                for (int y = l.baseY() - 3; y <= l.baseY() + BoardLayout.WALL + 3; y++) {
                    var b = world.getBlockAt(x, y, z);
                    if (!b.getType().isAir()) b.setType(Material.AIR, false);
                }
                cursor++;
                budget -= 8;
            } else {
                if (cursor >= blocks.size()) {
                    table++;
                    phase = 0;
                    cursor = 0;
                    continue;
                }
                BoardLayout.Block b = blocks.get(cursor++);
                BlockData data = parsed.computeIfAbsent(b.data(), Bukkit::createBlockData);
                int wy = l.baseY() + b.y();
                if (wy >= world.getMinHeight() && wy < world.getMaxHeight())
                    world.getBlockAt(l.originX() + b.x(), wy, l.originZ() + b.z()).setBlockData(data, false);
                budget--;
            }
        }
    }
}
