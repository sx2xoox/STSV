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
import dev.stsv.core.minigame.ability.kit.Vfx;
import dev.stsv.core.minigame.ability.kit.Vfx.Kind;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.Sink;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.VfxWorld;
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
        retort(ult ? VfxWorld.ult(ctx) : VfxWorld.active(ctx), VfxWorld.v(a), VfxWorld.v(b), ctx.spec().palette(), ult);
        MindCues.sound(a, "mirror.chime", 1.1f, ult ? 0.9f : 1.2f, Sound.BLOCK_AMETHYST_BLOCK_HIT, 1f, 2f);
        ctx.damage(by, back, ult ? Hit.Kind.ULTIMATE : Hit.Kind.PASSIVE);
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
        // it rises out of the floor: grit along its foot, a sheet of light running up it
        Sink s = VfxWorld.active(ctx);
        Palette pal = ctx.spec().palette();
        rise(s, VfxWorld.v(wallCenter(dist)), VfxWorld.v(right()), half, high, pal);
        ctx.repeat(ticks, 1, (task, i) -> {
            if (!me.isValid()) {
                task.cancel();
                return;
            }
            Location c = wallCenter(dist);
            for (BlockDisplay d : parts) if (d.isValid()) d.teleport(c);
            sheen(s, VfxWorld.v(c).add(VfxWorld.v(forward()), -0.1), VfxWorld.v(right()), half, high, i, pal);
        }).then(() -> {
            for (BlockDisplay d : parts) if (d.isValid()) d.remove();
            Location c = wallCenter(dist).add(0, high / 2, 0);
            // it shatters: glass bursting, shards falling to the floor and fading
            MindCues.sound(c, "mirror.shatter", 0.9f, 1.1f, Sound.BLOCK_GLASS_BREAK, 0.9f, 1.4f);
            MindCues.glass(c, Material.WHITE_STAINED_GLASS, 16, 0.6);
            shatter(s, VfxWorld.v(c), VfxWorld.v(ctx.player().getEyeLocation()), pal);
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
        Sink s = VfxWorld.active(ctx);
        Palette pal = ctx.spec().palette();
        s.spawn(Kind.FLASH, VfxWorld.v(at), 1, 0, 0, pal.body());
        Vfx.pulse(s, VfxWorld.v(at), VfxWorld.v(dir), pal, 0.9, 3);
        MindCues.sound(at, "mirror.chime", 1.2f, 1.3f, Sound.BLOCK_AMETHYST_BLOCK_HIT, 1.2f, 1.9f);
        Fx.sound(at, Sound.BLOCK_GLASS_HIT, 1f, 1.2f);
        ctx.projectile(at, dir).speed(p.num("reflect_speed")).radius(0.45).range(40).homing(0.12)
                .look(x -> MindCues.model(ctx, x, "ability_fx_mirror_shard", Material.WHITE_STAINED_GLASS, 1.1f, 0)).spin(36)
                .trail(x -> glint(s, VfxWorld.v(x), pal))
                .onHit((t, x) -> {
                    ctx.damageShot(t, p.num("wall_reflect_damage"), Hit.Kind.ACTIVE);
                    MindCues.sound(x, "mirror.shatter", 0.8f, 1.3f, Sound.BLOCK_GLASS_BREAK, 0.9f, 1.6f);
                    Vfx.strike(s, VfxWorld.v(x), VfxWorld.v(at), pal, 1);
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
        Sink s = VfxWorld.ult(ctx);
        Palette pal = ctx.spec().palette();
        burst(s, VfxWorld.v(c), VfxWorld.v(me.getEyeLocation().add(c.getDirection().multiply(4))), pal, r);
        MindCues.glass(mid, Material.WHITE_STAINED_GLASS, 16, 0.6);
        Vfx.orbit(s, () -> me.isValid() && ctx.now() <= retaliateUntil ? VfxWorld.v(Ctx.middle(me)) : null, pal, 1.3, 3, ticks);
        for (LivingEntity t : ctx.enemiesNear(mid, r)) {
            ctx.damage(t, p.num("payback_burst"), Hit.Kind.ULTIMATE);
            Location tm = Ctx.middle(t);
            s.later(2, () -> Vfx.strike(s, VfxWorld.v(tm), VfxWorld.v(mid), pal, 2));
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
                Location sp = l.clone().add(Math.cos(a) * 1.2, 1.0 + Math.sin(i * 0.2 + k) * 0.25, Math.sin(a) * 1.2);
                sp.setYaw((float) Math.toDegrees(a));
                sp.setPitch(0);
                if (shards.get(k).isValid()) shards.get(k).teleport(sp);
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

    // ------------------------------------------------------------------------------------------
    // The looks (pure: drawn through a sink, so a test draws them as the match does)
    // ------------------------------------------------------------------------------------------

    /** A hit thrown back: a thin beam of glass-light from the mirror to them, and the blow landing. */
    static void retort(Sink s, V from, V to, Palette p, boolean ult) {
        Vfx.beam(s, from, to, p, ult ? 0.45 : 0.3, 3);
        s.later(1, () -> Vfx.strike(s, to, from, p, ult ? 2 : 1));
    }

    /** The wall rises: grit along its foot, light running up its face from the floor to its top. */
    static void rise(Sink s, V foot, V right, double half, double high, Palette p) {
        for (int k = 0; k <= 10; k++) {
            V at = foot.add(right, half * (k / 5.0 - 1));
            s.crumbs(at.up(0.1), 2, 0.1, p.edge());
            s.trail(at.up(0.1), at.up(high), k % 2 == 0 ? p.core() : p.body(), 4);
        }
    }

    /** A sheen sweeping side to side across the glass (tick i), and a glint now and then. */
    static void sheen(Sink s, V c, V right, double half, double high, int i, Palette p) {
        V foot = c.add(right, Math.sin(i * 0.35) * half);
        for (int k = 0; k < 5; k++) s.dust(foot.up(0.25 + (high - 0.5) * k / 4), k == 2 ? p.core() : p.body(), p.edge(), 0.6f);
        if (i % 3 == 0) s.spawn(Kind.END_ROD, c.add(right, (Math.random() * 2 - 1) * half).up(Math.random() * high), 1, 0, 0.01, 0);
    }

    /** The wall breaks: glints all over where it stood, shards of light thrown out and falling. */
    static void shatter(Sink s, V c, V eye, Palette p) {
        Vfx.sparkle(s, c, eye, p, 1.3, 12);
        for (int i = 0; i < 18; i++) {
            V d = V.random();
            s.trail(c.add(d, 0.4), c.add(d, 1.8).up(-1.2), i % 3 == 0 ? p.core() : p.body(), 10);
        }
    }

    /** A shard flying back: a cold point and a streak of glints behind it. */
    static void glint(Sink s, V at, Palette p) {
        s.dust(at, p.core(), p.body(), 0.9f);
        s.trail(at, at.add(V.random(), 0.25), p.body(), 4);
        if (Math.random() < 0.4) s.spawn(Kind.END_ROD, at, 1, 0, 0.005, 0);
    }

    /** 되갚음 breaks out: a wave of glass-light over the floor, a ring at chest height, glints bursting round the holder. */
    static void burst(Sink s, V feet, V eye, Palette p, double r) {
        Vfx.shockwave(s, feet, p, r, 6);
        Vfx.pulse(s, feet.up(1.1), V.UP, p, r * 0.8, 4);
        for (int i = 0; i < 18; i++) {
            V d = V.random().flat().norm().up(Math.random() * 0.6 - 0.2);
            s.trail(feet.up(1.1).add(d, 1.0), feet.up(1.1).add(d, r * 0.8).up(-0.8), i % 3 == 0 ? p.core() : p.body(), 7);
        }
        s.later(2, () -> Vfx.sparkle(s, feet.up(2.8), eye, p, 1.0, 8));
    }
}
