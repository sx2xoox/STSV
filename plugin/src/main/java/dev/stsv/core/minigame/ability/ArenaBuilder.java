package dev.stsv.core.minigame.ability;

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
 * Puts the arena and the practice yards ({@link ArenaPlan}) into the minigame world the way the circuit's and the
 * 장기알까기's builders do: the chunks loaded first (asynchronously, held while it works), every plot cleared column by
 * column (only inside its own plot: nothing of anyone else is touched), then its blocks bottom up, a few thousand a
 * tick, set without updates. One plot after another; a stop half way simply starts over next time (the built file is
 * written only at the end).
 */
final class ArenaBuilder {

    private record Job(int ox, int oy, int oz, int radius, boolean round, List<ArenaPlan.Block> blocks) {}

    private final Plugin plugin;
    private final World world;
    private final int perTick;
    private final Runnable done;
    private final List<Job> jobs = new ArrayList<>();
    private final List<Chunk> held = new ArrayList<>();
    private final Map<String, BlockData> parsed = new HashMap<>();
    private BukkitTask task;
    private int pending, job, phase, cursor;

    ArenaBuilder(Plugin plugin, World world, int perTick, Runnable done) {
        this.plugin = plugin;
        this.world = world;
        this.perTick = Math.max(500, perTick);
        this.done = done;
        jobs.add(new Job(ArenaPlan.ORIGIN_X, ArenaPlan.BASE_Y, ArenaPlan.ORIGIN_Z, ArenaPlan.ISLAND_R + 2, true, ArenaPlan.arena()));
        List<ArenaPlan.Block> yard = ArenaPlan.yard();
        for (int i = 0; i < ArenaPlan.YARDS; i++)
            jobs.add(new Job(ArenaPlan.yardX(i), ArenaPlan.BASE_Y, ArenaPlan.ORIGIN_Z, ArenaPlan.YARD_HALF + 3, false, yard));
    }

    void start() {
        for (Job j : jobs) {
            for (int cx = Math.floorDiv(j.ox - j.radius, 16); cx <= Math.floorDiv(j.ox + j.radius, 16); cx++)
                for (int cz = Math.floorDiv(j.oz - j.radius, 16); cz <= Math.floorDiv(j.oz + j.radius, 16); cz++) {
                    pending++;
                    world.getChunkAtAsync(cx, cz, true).whenComplete((ch, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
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

    /** How far it is (0..1), for the admin's list. */
    double progress() {
        return jobs.isEmpty() ? 1 : Math.min(1, job / (double) jobs.size());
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
            if (job >= jobs.size()) {
                cancel();
                done.run();
                return;
            }
            Job j = jobs.get(job);
            int side = j.radius * 2 + 1;
            if (phase == 0) {
                if (cursor >= side * side) {
                    phase = 1;
                    cursor = 0;
                    continue;
                }
                int dx = cursor / side - j.radius, dz = cursor % side - j.radius;
                cursor++;
                if (j.round && dx * dx + dz * dz > j.radius * j.radius) continue;
                for (int y = j.oy - 30; y <= j.oy + ArenaPlan.BARRIER_TOP + 12; y++) {
                    var b = world.getBlockAt(j.ox + dx, y, j.oz + dz);
                    if (!b.getType().isAir()) b.setType(Material.AIR, false);
                }
                budget -= 12;
            } else {
                if (cursor >= j.blocks.size()) {
                    job++;
                    phase = 0;
                    cursor = 0;
                    continue;
                }
                ArenaPlan.Block b = j.blocks.get(cursor++);
                BlockData data = parsed.computeIfAbsent(b.data(), d -> {
                    try {
                        return Bukkit.createBlockData(d);
                    } catch (IllegalArgumentException e) {
                        plugin.getLogger().warning("[능력자 대전] 블록 '" + d + "' 를 모름: 돌로 대신함");
                        return Material.STONE.createBlockData();
                    }
                });
                int wy = j.oy + b.y();
                if (wy >= world.getMinHeight() && wy < world.getMaxHeight()) world.getBlockAt(j.ox + b.x(), wy, j.oz + b.z()).setBlockData(data, false);
                budget--;
            }
        }
    }
}
