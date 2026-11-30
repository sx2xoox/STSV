package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Models;
import dev.stsv.core.minigame.ability.kit.Mirrors;
import dev.stsv.core.minigame.ability.kit.Params;
import dev.stsv.core.minigame.ability.kit.Projectile;
import dev.stsv.core.minigame.ability.kit.Result;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 거울술사 (mirror): a round silver mirror swung like a shield; what you throw at it comes back.
 * <ul>
 *   <li>passive 반사: every projectile that hits lands softer, and a part of it goes back to the shooter at once</li>
 *   <li>active 반사막: a tall mirror stands in front for a moment, turning as its holder turns; every enemy projectile
 *       that reaches it is swallowed and a glass shard flies back at whoever threw it</li>
 *   <li>ultimate 되갚음: the mirror bursts: shards hit every foe near at once, then circle the holder for a few
 *       seconds, cutting every hit taken and returning it to the striker</li>
 * </ul>
 * Colour language: silver, white glints, a cold blue shimmer. Pack: ability_fx_mirror_shard; sounds mirror.chime / wall /
 * shatter / payback.
 */
public final class Mirror extends Ability {

    private static final int SILVER = 0xCFD8DC, GLINT = 0xFFFFFF, SHIMMER = 0x8EC9FF;

    private long retaliateUntil = Long.MIN_VALUE;
    private final List<ItemDisplay> shards = new ArrayList<>();

    /** What 되갚음 returns (pure): the hit times mult, never more than cap. */
    static double payback(double hit, double mult, double cap) {
        return Math.min(cap, Math.max(0, hit) * mult);
    }

    // ------------------------------------------------------------------------------------------
    // The mirror disc
    // ------------------------------------------------------------------------------------------

    @Override
    public void swing() {
        Player me = ctx.player();
        Fx.slash(me, SILVER, 1.9, true);
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.5f, 1.25f);
    }

    @Override
    public void dealt(Hit hit) {
        if (!hit.basic()) return;
        Location at = Ctx.middle(hit.victim());
        // the disc lands flat: a white flash off the glass, glass grit, a cold shimmer settling
        MindCues.sound(at, "mirror.chime", 0.7f, 0.9f + (float) ThreadLocalRandom.current().nextDouble(0.2), Sound.BLOCK_GLASS_HIT, 1f, 1.3f);
        Fx.sound(at, Sound.ENTITY_PLAYER_ATTACK_STRONG, 0.6f, 1.2f);
        MindCues.impact(ctx, at, SILVER, SHIMMER, 0);
        MindCues.glass(at, Material.WHITE_STAINED_GLASS, 6, 0.15);
    }

    /** 반사 shows: a glint runs round the disc now and then (it is ready to throw things back). */
    @Override
    public void tick(long now) {
        if (now % 12 != 0) return;
        Player me = ctx.player();
        Location c = me.getLocation();
        Vector f = c.getDirection().setY(0);
        if (f.lengthSquared() < 1e-6) return;
        f.normalize();
        Vector right = new Vector(-f.getZ(), 0, f.getX());
        Location hand = c.clone().add(right.multiply(0.4)).add(f.multiply(0.3)).add(0, 1.05, 0);
        Fx.particle(hand, Particle.END_ROD, 1, 0.08, 0.0);
        MindCues.fade(hand, GLINT, SHIMMER, 0.6f, 2, 0.12);
    }

    // ------------------------------------------------------------------------------------------
    // 반사 and 되갚음: on the way in
    // ------------------------------------------------------------------------------------------

    @Override
    public void beforeTake(Hit hit) {
        LivingEntity by = hit.by();
        Player me = ctx.player();
        if (by == null || by.equals(me) || !ctx.isEnemy(by) || hit.kind() == Hit.Kind.ZONE || hit.kind() == Hit.Kind.OTHER) return;
        double in = hit.amount();
        boolean ult = ctx.now() <= retaliateUntil;
        if (!ult && !hit.projectile()) return;
        hit.amount(in * (1 - p.num(ult ? "payback_cut" : "reflect_cut") / 100.0));
        // what comes back: never a returned return (two mirrors do not ping-pong a hit forever)
        if (hit.kind() == Hit.Kind.PASSIVE || hit.kind() == Hit.Kind.ULTIMATE) return;
        double back = ult ? payback(in, p.num("payback_reflect") / 100.0, p.num("payback_max")) : in * p.num("reflect_ratio") / 100.0;
        Location a = Ctx.middle(me), b = Ctx.middle(by);
        MindCues.fadeLine(a, b, 0.35, GLINT, SHIMMER, ult ? 1.1f : 0.7f);
        MindCues.sound(a, "mirror.chime", 1.1f, ult ? 0.9f : 1.2f, Sound.BLOCK_AMETHYST_BLOCK_HIT, 1f, 2f);
        ctx.damage(by, back, ult ? Hit.Kind.ULTIMATE : Hit.Kind.PASSIVE);
        MindCues.impact(ctx, b, SILVER, SHIMMER, ult ? 2 : 1);
        MindCues.glass(b, Material.WHITE_STAINED_GLASS, ult ? 12 : 6, 0.2);
        if (by instanceof Player bp) ctx.host().flash(bp, ult ? "<#cfd8dc><b>되갚음</b> <gray>-" + Params.format(back) : "<#cfd8dc>반사됨", 900);
    }

    // ------------------------------------------------------------------------------------------
    // 반사막
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        Player me = ctx.player();
        int ticks = p.ticks("wall_seconds");
        double dist = p.num("wall_distance"), half = p.num("wall_width") / 2, high = p.num("wall_height");
        List<BlockDisplay> parts = new ArrayList<>();
        parts.add(pane(Material.WHITE_STAINED_GLASS, (float) half, (float) high, 0.08f, 0f, ticks));
        parts.add(pane(Material.LIGHT_BLUE_STAINED_GLASS, (float) half - 0.25f, (float) high - 0.3f, 0.1f, 0.15f, ticks));
        parts.add(pane(Material.IRON_BLOCK, (float) half + 0.1f, 0.14f, 0.16f, (float) high - 0.05f, ticks));
        parts.add(pane(Material.IRON_BLOCK, (float) half + 0.1f, 0.14f, 0.16f, -0.08f, ticks));
        for (BlockDisplay d : parts) MindCues.pop(ctx, d, 1f);
        MindCues.sound(me.getLocation(), "mirror.wall", 1.1f, 1f, Sound.BLOCK_GLASS_PLACE, 1.2f, 0.8f);
        Fx.sound(me.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.6f, 2f);
        // it rises out of the floor: a line of glass grit and a cold flash along its foot
        Location foot = wallCenter(dist);
        Vector across = right();
        for (int k = -2; k <= 2; k++) MindCues.debris(foot.clone().add(across.clone().multiply(half * k / 2.0)), 4, 0.2);
        MindCues.fadeLine(foot.clone().add(across.clone().multiply(-half)).add(0, 0.1, 0), foot.clone().add(across.clone().multiply(half)).add(0, 0.1, 0),
                0.2, GLINT, SHIMMER, 1.1f);
        ctx.repeat(ticks, 1, (task, i) -> {
            if (!me.isValid()) {
                task.cancel();
                return;
            }
            Location c = wallCenter(dist);
            for (BlockDisplay d : parts) if (d.isValid()) d.teleport(c);
            if (i % 3 == 0) {
                Vector right = right();
                Location s = c.clone().add(right.multiply((ThreadLocalRandom.current().nextDouble() * 2 - 1) * half)).add(0, ThreadLocalRandom.current().nextDouble() * high, 0);
                Fx.particle(s, Particle.END_ROD, 1, 0.02, 0.01);
            }
            // a sheen sweeping across the glass, side to side
            double sweep = Math.sin(i * 0.35) * half;
            Location s0 = c.clone().add(right().multiply(sweep)).add(forward().multiply(-0.1));
            MindCues.fadeLine(s0.clone().add(0, 0.2, 0), s0.clone().add(0, high - 0.2, 0), 0.35, GLINT, SHIMMER, 0.5f);
        }).then(() -> {
            for (BlockDisplay d : parts) if (d.isValid()) d.remove();
            Location c = wallCenter(dist).add(0, high / 2, 0);
            // it shatters: glass bursting, shards falling to the floor and fading
            MindCues.sound(c, "mirror.shatter", 0.9f, 1.1f, Sound.BLOCK_GLASS_BREAK, 0.9f, 1.4f);
            MindCues.glass(c, Material.WHITE_STAINED_GLASS, 24, 0.6);
            MindCues.fade(c, SILVER, SHIMMER, 1.2f, 14, 0.6);
            MindCues.chunks(ctx, c, "ability_fx_mirror_shard", Material.WHITE_STAINED_GLASS, 0.8f, 5, 0.12, 14);
        });
        Mirrors.wall(ctx, ticks, at -> inWall(at, dist, half, high), this::bounceBack);
        return Result.ok();
    }

    private Vector forward() {
        Vector f = ctx.player().getLocation().getDirection().setY(0);
        return f.lengthSquared() < 1e-6 ? new Vector(0, 0, 1) : f.normalize();
    }

    private Vector right() {
        Vector f = forward();
        return new Vector(-f.getZ(), 0, f.getX());
    }

    private Location wallCenter(double dist) {
        Location c = ctx.player().getLocation().add(forward().multiply(dist));
        c.setPitch(0);
        return c;
    }

    private boolean inWall(Location at, double dist, double half, double high) {
        Player me = ctx.player();
        if (!me.isValid() || !at.getWorld().equals(me.getWorld())) return false;
        Vector rel = at.toVector().subtract(me.getLocation().toVector());
        double fwd = rel.dot(forward()), side = rel.dot(right()), up = rel.getY();
        return fwd >= dist - 0.6 && fwd <= dist + 0.6 && Math.abs(side) <= half + 0.2 && up >= -0.4 && up <= high + 0.3;
    }

    /** A mirror pane: a slab across the facing (half width, height, thickness), its bottom at lift. */
    private BlockDisplay pane(Material m, float half, float high, float thick, float lift, int ticks) {
        BlockDisplay b = ctx.track(ctx.block(wallCenter(p.num("wall_distance")), m.createBlockData(), 1f, true), ticks + 2);
        b.setTransformation(new Transformation(new Vector3f(-half, lift, -thick / 2), new Quaternionf(), new Vector3f(half * 2, high, thick), new Quaternionf()));
        return b;
    }

    /** A projectile reached the mirror: it is gone, a shard flies back at whoever threw it. */
    private void bounceBack(Projectile shot, Location at) {
        LivingEntity thrower = shot.owner().player();
        Vector dir = thrower.isValid() && thrower.getWorld().equals(at.getWorld()) && thrower.getLocation().distanceSquared(at) < 40 * 40
                ? Ctx.middle(thrower).toVector().subtract(at.toVector()) : shot.velocity().multiply(-1);
        Fx.particle(at, Particle.FLASH, 1, 0, 0, SILVER);
        MindCues.sound(at, "mirror.chime", 1.2f, 1.3f, Sound.BLOCK_AMETHYST_BLOCK_HIT, 1.2f, 1.9f);
        Fx.sound(at, Sound.BLOCK_GLASS_HIT, 1f, 1.2f);
        MindCues.fade(at, GLINT, SHIMMER, 1f, 8, 0.2);
        MindCues.wave(ctx, at, 0.1, 0.8, 3, GLINT, SHIMMER, 0.8f);
        ctx.projectile(at, dir).speed(p.num("reflect_speed")).radius(0.45).range(40).homing(0.12)
                .look(x -> MindCues.model(ctx, x, "ability_fx_mirror_shard", Material.WHITE_STAINED_GLASS, 1.1f, 0)).spin(36)
                .trail(x -> {
                    MindCues.fade(x, GLINT, SHIMMER, 0.8f, 1, 0.03);
                    Fx.particle(x, Particle.END_ROD, 1, 0.01, 0);
                })
                .onHit((t, x) -> {
                    ctx.damageShot(t, p.num("wall_reflect_damage"), Hit.Kind.ACTIVE);
                    MindCues.sound(x, "mirror.shatter", 0.8f, 1.3f, Sound.BLOCK_GLASS_BREAK, 0.9f, 1.6f);
                    MindCues.impact(ctx, x, SILVER, SHIMMER, 1);
                    MindCues.glass(x, Material.WHITE_STAINED_GLASS, 10, 0.2);
                    Fx.hitStop(ctx, t, 2, null);
                    if (t instanceof Player tp) ctx.host().flash(tp, "<#cfd8dc>반사됨", 900);
                })
                .launch();
    }

    // ------------------------------------------------------------------------------------------
    // 되갚음
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        int ticks = p.ticks("payback_seconds");
        retaliateUntil = ctx.now() + ticks;
        clearShards();
        Location c = me.getLocation(), mid = Ctx.middle(me);
        // the burst: the mirror breaks outward, every foe near takes the shards at once
        double r = p.num("payback_radius");
        MindCues.sound(c, "mirror.payback", 1.5f, 1f, Sound.BLOCK_GLASS_BREAK, 1.5f, 0.6f);
        Fx.sound(c, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 1.2f, 0.7f);
        MindCues.wave(ctx, c.clone().add(0, 0.2, 0), 0.4, r, 4, GLINT, SHIMMER, 1.4f);
        MindCues.glass(mid, Material.WHITE_STAINED_GLASS, 24, 0.6);
        for (LivingEntity t : ctx.enemiesNear(mid, r)) {
            ctx.damage(t, p.num("payback_burst"), Hit.Kind.ULTIMATE);
            MindCues.impact(ctx, Ctx.middle(t), SILVER, SHIMMER, 2);
            ctx.knock(t, c, 0.6, 0.3);
            if (t instanceof Player tp) ctx.host().flash(tp, "<#cfd8dc><b>되갚음</b> <gray>· 그를 때리면 돌아온다", 1400);
        }
        // then the shards circle the holder for the rest: every hit is cut and returned
        for (int i = 0; i < 6; i++) {
            ItemDisplay b = MindCues.model(ctx, me.getLocation().add(0, 1, 0), "ability_fx_mirror_shard", Material.WHITE_STAINED_GLASS, 0.01f, ticks + 4);
            shards.add(b);
            ctx.later(1, () -> Models.pose(b, new Vector3f(), new Quaternionf(), 1.5f, 3));
        }
        ctx.repeat(ticks, 1, (task, i) -> {
            if (ctx.now() > retaliateUntil || !me.isValid()) {
                task.cancel();
                return;
            }
            Location l = me.getLocation();
            for (int k = 0; k < shards.size(); k++) {
                double a = i * 0.25 + Math.PI * 2 / shards.size() * k;
                Location s = l.clone().add(Math.cos(a) * 1.2, 1.0 + Math.sin(i * 0.2 + k) * 0.25, Math.sin(a) * 1.2);
                s.setYaw((float) Math.toDegrees(a));
                s.setPitch(0);
                if (shards.get(k).isValid()) shards.get(k).teleport(s);
            }
        }).then(() -> {
            retaliateUntil = Long.MIN_VALUE;
            if (me.isValid()) Fx.sound(me.getLocation(), Sound.BLOCK_GLASS_BREAK, 0.6f, 0.8f);
            clearShards();
        });
        return Result.ok();
    }

    private void clearShards() {
        for (ItemDisplay b : shards) if (b.isValid()) b.remove();
        shards.clear();
    }

    @Override
    public void end() {
        clearShards();
    }
}
