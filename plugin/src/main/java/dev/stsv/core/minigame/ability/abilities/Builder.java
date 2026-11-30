package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 건축가 (builder): a carpenter's mallet; the arena is theirs to rebuild, for a few seconds at a time.
 * <ul>
 *   <li>passive 내 땅: standing on or near something they built, they take less damage (a ring of sawdust shows it)</li>
 *   <li>active 벽: a timber wall springs up a few steps ahead across their view, row by row (never inside anyone),
 *       stopping people and projectiles, and falls apart in splinters when its time is up</li>
 *   <li>ultimate 요새: at once stone walls (barred windows at the top) slam up round the builder, throwing out and
 *       hurting anyone too close; inside, the builder heals while the walls stand</li>
 * </ul>
 * Colour language: pale oak, sawdust, grey stone, the iron of the mallet's band.
 */
public final class Builder extends Ability {

    private static final int OAK = 0xB38B5D, DUST = 0xE6D3A8, STONE = 0x8A8A8A, IRON = 0x5C6170;
    private static final String RING = "ability_fx_builder_ring";
    private static final Material PLANK = Material.OAK_PLANKS, POST = Material.STRIPPED_OAK_LOG, BEAM = Material.SPRUCE_PLANKS,
            BRICK = Material.STONE_BRICKS, CORNER = Material.POLISHED_ANDESITE, ROOF = Material.SMOOTH_STONE;

    /** Blocks this builder put up, and until when (the passive's ground). */
    private final Map<Block, Long> mine = new LinkedHashMap<>();
    private boolean onMine;

    // ------------------------------------------------------------------------------------------
    // Pure layout (tested): where a wall's columns and a cell's walls go
    // ------------------------------------------------------------------------------------------

    /** The block columns (x, z) of a wall width wide, centred on (cx, cz), across the direction (dx, dz). */
    static List<int[]> wallColumns(double cx, double cz, double dx, double dz, int width) {
        double len = Math.hypot(dx, dz);
        double rx = len < 1e-9 ? 1 : -dz / len, rz = len < 1e-9 ? 0 : dx / len;
        Set<Long> seen = new LinkedHashSet<>();
        List<int[]> out = new ArrayList<>();
        double half = width / 2.0;
        for (double t = -half + 0.25; t <= half - 0.25 + 1e-9; t += 0.25) {
            int x = (int) Math.floor(cx + rx * t), z = (int) Math.floor(cz + rz * t);
            if (seen.add(((long) x << 32) ^ (z & 0xffffffffL))) out.add(new int[]{x, z});
        }
        return out;
    }

    /** The lowest x and z of the two by two floor that holds a body standing at (x, z) well inside it. */
    static int[] cellCorner(double x, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        return new int[]{x - bx < 0.5 ? bx - 1 : bx, z - bz < 0.5 ? bz - 1 : bz};
    }

    /** The ring of columns round a two by two floor at (x0, z0): twelve, corners first. */
    static List<int[]> cellRing(int x0, int z0) {
        List<int[]> out = new ArrayList<>();
        for (int[] c : new int[][]{{-1, -1}, {2, -1}, {-1, 2}, {2, 2}}) out.add(new int[]{x0 + c[0], z0 + c[1]});
        for (int k = 0; k < 2; k++) {
            out.add(new int[]{x0 + k, z0 - 1});
            out.add(new int[]{x0 + k, z0 + 2});
            out.add(new int[]{x0 - 1, z0 + k});
            out.add(new int[]{x0 + 2, z0 + k});
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------
    // Building
    // ------------------------------------------------------------------------------------------

    /** Is anyone (anyone at all: never build inside a body) in this block? */
    private boolean occupied(Block b) {
        BoundingBox box = BoundingBox.of(b);
        for (LivingEntity t : ctx.enemies()) if (t.getBoundingBox().overlaps(box)) return true;
        return ctx.player().getBoundingBox().overlaps(box);
    }

    /** One block up for ticks, kept for the passive; false when the spot is taken. */
    private boolean put(Block b, BlockData data, int ticks, boolean quiet) {
        if (occupied(b) || !ctx.tempBlock(b, data, ticks)) return false;
        mine.put(b, ctx.now() + ticks);
        Location at = b.getLocation().add(0.5, 0.5, 0.5);
        b.getWorld().spawnParticle(Particle.BLOCK, at, 4, 0.3, 0.3, 0.3, 0, data);
        Material m = data.getMaterial();
        if (!quiet) Fx.soundVaried(at, m == BRICK || m == CORNER || m == ROOF ? Sound.BLOCK_STONE_PLACE : Sound.BLOCK_WOOD_PLACE, 0.8f, 0.9f);
        return true;
    }

    /** The floor's top under a column near y (the first block a body could stand in, searched a few down and up). */
    private Block footing(int x, int z, int y) {
        for (int dy : new int[]{0, -1, 1, -2, 2, -3}) {
            Block b = ctx.world().getBlockAt(x, y + dy, z);
            if (b.isPassable() && !b.getRelative(0, -1, 0).isPassable()) return b;
        }
        return null;
    }

    /** Splinters and a crack as something of theirs falls apart. */
    private void crumble(List<Block> blocks, Material data) {
        for (int i = 0; i < blocks.size(); i += 2) {
            Location at = blocks.get(i).getLocation().add(0.5, 0.5, 0.5);
            at.getWorld().spawnParticle(Particle.BLOCK, at, 10, 0.35, 0.35, 0.35, 0, data.createBlockData());
        }
        if (!blocks.isEmpty()) {
            Location at = blocks.get(blocks.size() / 2).getLocation();
            Fx.sound(at, data == BRICK ? Sound.BLOCK_STONE_BREAK : Sound.BLOCK_WOOD_BREAK, 1.2f, 0.7f);
            Fx.sound(at, Sound.BLOCK_SCAFFOLDING_BREAK, 1f, 0.6f);
            Fx.sound(at, "builder.collapse", data == BRICK ? 1.3f : 0.8f, data == BRICK ? 1f : 1.3f);
            // pieces of it fall away with weight, sawdust or stone dust hangs a moment
            Location mid = at.clone().add(0.5, 0.5, 0.5);
            ToolsB.chunks(ctx, mid, data.createBlockData(), 4, 0.25, 14);
            ToolsB.motes(ctx, mid, data == BRICK ? STONE : DUST, OAK, 0.8, 24);
        }
    }

    // ------------------------------------------------------------------------------------------
    // Passive: 내 땅
    // ------------------------------------------------------------------------------------------

    @Override
    public void tick(long now) {
        if (now % 5 != 0) return;
        mine.values().removeIf(until -> until <= now);
        Player me = ctx.player();
        Location feet = me.getLocation();
        double near = p.num("ground_within");
        boolean was = onMine;
        onMine = false;
        for (Block b : mine.keySet()) {
            if (b.getLocation().add(0.5, 0.5, 0.5).distanceSquared(feet) <= (near + 0.5) * (near + 0.5)) {
                onMine = true;
                break;
            }
        }
        if (onMine && now % 10 == 0) Fx.ring(feet.clone().add(0, 0.08, 0), 0.8, 12, DUST, 0.9f);
        // on their own ground: sawdust motes turning slowly round the builder (everyone can read the guard)
        if (onMine) {
            double a = now * 0.25;
            ToolsB.fade(feet.clone().add(Math.cos(a) * 0.75, 0.6 + 0.3 * Math.sin(a * 0.7), Math.sin(a) * 0.75), DUST, OAK, 0.8f, 1, 0.02);
        }
        if (onMine && !was) {
            Fx.sound(feet, Sound.BLOCK_WOOD_STEP, 0.7f, 0.8f);
            Fx.sound(feet, "builder.knock", 0.5f, 0.8f);
            ToolsB.ringModel(ctx, feet.clone().add(0, 0.06, 0), RING, Material.BIRCH_PRESSURE_PLATE, 0.3, 1.1, 4, 10);
        }
    }

    @Override
    public void beforeTake(Hit hit) {
        if (!onMine || hit.kind() == Hit.Kind.ZONE) return;
        hit.multiply(1 - p.num("ground_reduce") / 100.0);
        Location at = Ctx.middle(ctx.player());
        Fx.dust(at, OAK, 1f, 5, 0.35);
        Fx.sound(at, Sound.BLOCK_WOOD_HIT, 0.6f, 0.8f);
        Fx.sound(at, "builder.knock", 0.6f, 0.7f);
        ToolsB.fade(at, DUST, OAK, 1f, 4, 0.4);
    }

    // ------------------------------------------------------------------------------------------
    // The mallet
    // ------------------------------------------------------------------------------------------

    @Override
    public void swing() {
        Player me = ctx.player();
        Fx.slash(me, OAK, 1.9, false);
        Fx.slash(me, IRON, 1.6, false);
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.45f, 0.95f);
    }

    @Override
    public void dealt(Hit hit) {
        if (!hit.basic()) return;
        Location at = Ctx.middle(hit.victim());
        at.getWorld().spawnParticle(Particle.BLOCK, at, 10, 0.2, 0.2, 0.2, 0, PLANK.createBlockData());
        Fx.dust(at, DUST, 0.9f, 4, 0.25);
        Fx.soundVaried(at, Sound.BLOCK_WOOD_HIT, 1f, 0.7f);
        Fx.soundVaried(at, Sound.ENTITY_ZOMBIE_ATTACK_WOODEN_DOOR, 0.3f, 1.8f);
        Fx.sound(at, "builder.knock", 0.8f, 0.9f);
        // a mallet's thud: sawdust bursting, a splinter flying, the floor shaking up its dust
        ToolsB.fade(at, DUST, OAK, 1.1f, 5, 0.25);
        ToolsB.chunks(ctx, at.clone().subtract(0, 0.6, 0), PLANK.createBlockData(), 1, 0.25, 10);
        ToolsB.crack(hit.victim().getLocation(), 6, 0.3);
    }

    // ------------------------------------------------------------------------------------------
    // Active: 벽
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        Player me = ctx.player();
        Location at = me.getLocation();
        Vector f = at.getDirection().setY(0);
        if (f.lengthSquared() < 1e-6) return Result.fail("앞을 보세요");
        f.normalize();
        Location c = at.clone().add(f.clone().multiply(p.num("wall_distance")));
        int width = p.integer("wall_width"), height = p.integer("wall_height"), ticks = p.ticks("wall_seconds");
        List<int[]> cols = wallColumns(c.getX(), c.getZ(), f.getX(), f.getZ(), width);
        List<Block> bases = new ArrayList<>();
        for (int[] col : cols) {
            Block base = footing(col[0], col[1], at.getBlockY());
            if (base != null) bases.add(base);
        }
        if (bases.isEmpty()) return Result.fail("벽을 세울 곳이 없음");
        Fx.sound(c, Sound.BLOCK_SCAFFOLDING_PLACE, 1f, 0.7f);
        Fx.sound(at, Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 0.6f);
        Fx.sound(c, "builder.wall", 1.2f, 1f);
        // it rises row by row
        Location first = bases.get(0).getLocation().add(0.5, 0.05, 0.5), last = bases.get(bases.size() - 1).getLocation().add(0.5, 0.05, 0.5);
        ToolsB.fade(c.clone().add(0, 0.2, 0), DUST, OAK, 1.2f, 10, width * 0.3);
        ToolsB.crack(c, 16, width * 0.3);
        List<Block> built = new ArrayList<>();
        // up it goes, a row a tick: posts at the ends, planks between, a darker beam on top
        ctx.repeat(height, 2, (task, row) -> {
            for (int i = 0; i < bases.size(); i++) {
                Block b = bases.get(i).getRelative(0, row, 0);
                boolean end = i == 0 || i == bases.size() - 1;
                BlockData d = (end ? POST : row == height - 1 ? BEAM : PLANK).createBlockData();
                if (put(b, d, ticks - row * 2, i % 2 == 1)) built.add(b);
            }
            Fx.sound(c.clone().add(0, row, 0), Sound.BLOCK_WOOD_PLACE, 1f, 0.7f + row * 0.15f);
            Fx.sound(c.clone().add(0, row, 0), "builder.knock", 0.7f, 0.85f + row * 0.12f);
            Location top = first.clone().add(last).multiply(0.5).add(0, row + 0.95, 0);
            ToolsB.fade(top, DUST, OAK, 1f, 6, width * 0.25);
            if (row == height - 1) {
                Fx.line(first.clone().add(0, row + 1, 0), last.clone().add(0, row + 1, 0), 0.25, OAK, 1.2f);
                ToolsB.ringModel(ctx, c.clone().add(0, 0.06, 0), RING, Material.BIRCH_PRESSURE_PLATE, 0.4, width * 0.6, 5, 12);
            }
        });
        ctx.later(ticks - 1, () -> crumble(built, PLANK));
        return Result.ok();
    }

    // ------------------------------------------------------------------------------------------
    // Ultimate: 가두기
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        Location where = me.getLocation();
        Location floor = ctx.standAt(where);
        if (floor == null) return Result.fail("발밑이 비어 있음");
        int y0 = floor.getBlockY(), ticks = p.ticks("fort_seconds"), h = p.integer("fort_height");
        int[] corner = cellCorner(where.getX(), where.getZ());
        Location mid = new Location(ctx.world(), corner[0] + 1, y0, corner[1] + 1);
        Location centre = mid.clone().add(0, 1, 0);
        Fx.sound(centre, Sound.BLOCK_STONE_PLACE, 1.5f, 0.5f);
        Fx.sound(centre, Sound.BLOCK_ANVIL_LAND, 0.6f, 0.6f);
        Fx.sound(centre, "builder.slam", 1.6f, 1f);
        // the walls slam up from the floor: everyone too close is thrown out and hurt first, so the fort is the builder's alone
        for (LivingEntity t : ctx.enemiesNear(centre, p.num("fort_push"))) {
            ctx.damage(t, p.num("fort_damage"), Hit.Kind.ULTIMATE);
            Fx.hitStop(ctx, t, 2, ToolsB.away(mid, t.getLocation()).multiply(1.3).setY(0.5));
            if (t instanceof Player tp) Fx.shake(tp);
        }
        // two layers: a ring of dust racing out, stone chips off the rising walls
        ToolsB.ringModel(ctx, mid.clone().add(0, 0.06, 0), RING, Material.BIRCH_PRESSURE_PLATE, 1.5, 4.0, 6, 12);
        centre.getWorld().spawnParticle(Particle.BLOCK, centre, 40, 1.6, 0.6, 1.6, 0, BRICK.createBlockData());
        Fx.shakeAround(centre, 6, ctx.others());
        List<int[]> ring = cellRing(corner[0], corner[1]);
        List<Block> built = new ArrayList<>();
        for (int row = 0; row < h; row++) {
            int r = row;
            ctx.later(2 + row, () -> {
                for (int i = 0; i < ring.size(); i++) {
                    int[] col = ring.get(i);
                    Block b = ctx.world().getBlockAt(col[0], y0 + r, col[1]);
                    BlockData d = i < 4 ? CORNER.createBlockData() : r == h - 1 ? window(col, corner) : BRICK.createBlockData();
                    if (put(b, d, ticks - r, i % 3 != 0)) built.add(b);
                }
                Fx.sound(centre, Sound.BLOCK_STONE_PLACE, 1.2f, 0.6f + r * 0.2f);
            });
        }
        // inside, the builder patches themself up while the walls stand
        int every = 10;
        double each = p.num("fort_heal") / Math.max(1, ticks / every);
        ToolsB.aura(ctx, me, DUST, STONE, ticks);
        ctx.repeat(Math.max(1, ticks / every), every, (task, i) -> {
            if (!me.isValid()) return;
            ctx.heal(each);
            Fx.particle(me.getLocation().add(0, 1.2, 0), Particle.HEART, 1, 0.3, 0);
        });
        ctx.later(ticks - 1, () -> crumble(built, BRICK));
        ctx.later(ticks + 2, () -> {
            for (Block b : built) mine.remove(b);
        });
        return Result.ok();
    }

    /** The middle row's windows: iron bars along the wall (the cell's prisoner sees out, everyone sees in). */
    private static BlockData window(int[] col, int[] c0) {
        boolean alongX = col[1] == c0[1] - 1 || col[1] == c0[1] + 2;
        return Bukkit.createBlockData(alongX ? "minecraft:iron_bars[east=true,west=true]" : "minecraft:iron_bars[north=true,south=true]");
    }
}
