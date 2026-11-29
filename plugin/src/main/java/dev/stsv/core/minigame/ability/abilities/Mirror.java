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
import dev.stsv.core.util.Text;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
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
 *   <li>passive 반사: now and then a projectile's hit glints off and part of it flies back at the shooter (a silver
 *       beam to them, a glass ping: they see why they were hurt)</li>
 *   <li>active 반사막: a tall mirror stands in front for a moment, turning as its holder turns; every enemy projectile
 *       that reaches it is swallowed and a glass shard flies back at whoever threw it</li>
 *   <li>ultimate 되갚음: mirror shards circle the holder (and a sign says so) for a few seconds: the next big hit is
 *       stopped and returned doubled to the one who struck</li>
 * </ul>
 * Colour language: silver, white glints, a cold blue shimmer. Pack: ability_fx_mirror_shard; sounds mirror.chime / wall /
 * shatter / payback.
 */
public final class Mirror extends Ability {

    private static final int SILVER = 0xCFD8DC, GLINT = 0xFFFFFF, SHIMMER = 0x8EC9FF;

    private long retaliateUntil = Long.MIN_VALUE;
    private final List<ItemDisplay> shards = new ArrayList<>();
    private TextDisplay retaliateSign;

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
        if (ctx.now() <= retaliateUntil) MindCues.fade(c.clone().add(0, 0.1, 0), SHIMMER, SILVER, 0.9f, 4, 0.5);
    }

    // ------------------------------------------------------------------------------------------
    // 반사 and 되갚음: on the way in
    // ------------------------------------------------------------------------------------------

    @Override
    public void beforeTake(Hit hit) {
        LivingEntity by = hit.by();
        Player me = ctx.player();
        if (by == null || by.equals(me) || !ctx.isEnemy(by)) return;
        if (ctx.now() <= retaliateUntil && hit.amount() >= p.num("payback_min")) {
            double back = payback(hit.amount(), p.num("payback_mult"), p.num("payback_max"));
            hit.cancel();
            retaliateUntil = Long.MIN_VALUE;
            payback(by, back);
            return;
        }
        if (!hit.projectile() || ThreadLocalRandom.current().nextDouble() * 100 >= p.num("reflect_chance")) return;
        hit.cancel();
        double back = hit.amount() * p.num("reflect_ratio") / 100.0;
        Location a = Ctx.middle(me), b = Ctx.middle(by);
        // the glint: a flash off the disc, a silver beam back, a shard riding it
        MindCues.fadeLine(a, b, 0.3, GLINT, SHIMMER, 0.8f);
        Fx.particle(a, Particle.FLASH, 1, 0, 0, SILVER);
        MindCues.glass(a, Material.WHITE_STAINED_GLASS, 6, 0.2);
        MindCues.sound(a, "mirror.chime", 1.1f, 1.2f, Sound.BLOCK_AMETHYST_BLOCK_HIT, 1f, 2f);
        Fx.sound(a, Sound.BLOCK_GLASS_HIT, 1f, 1.6f);
        ItemDisplay sh = MindCues.model(ctx, a, "ability_fx_mirror_shard", Material.WHITE_STAINED_GLASS, 1f, 6);
        Models.pose(sh, new Vector3f(), Models.upTo(b.toVector().subtract(a.toVector())), 1f, 0);
        Models.glide(sh, b, 2);
        ctx.later(2, () -> {
            if (sh.isValid()) sh.remove();
            if (!by.isValid() || !ctx.isEnemy(by)) return;
            ctx.damage(by, back, Hit.Kind.PASSIVE);
            MindCues.impact(ctx, Ctx.middle(by), SILVER, SHIMMER, 1);
            MindCues.glass(Ctx.middle(by), Material.WHITE_STAINED_GLASS, 8, 0.2);
            if (by instanceof Player bp) ctx.host().flash(bp, "<#cfd8dc>반사됨", 1000);
        });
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
        for (int i = 0; i < 6; i++) {
            ItemDisplay b = MindCues.model(ctx, me.getLocation().add(0, 1, 0), "ability_fx_mirror_shard", Material.WHITE_STAINED_GLASS, 0.01f, ticks + 4);
            shards.add(b);
            ctx.later(1 + i, () -> Models.pose(b, new Vector3f(), new Quaternionf(), 1.7f, 4));
        }
        retaliateSign = MindCues.sign(ctx, me.getLocation().add(0, 2.6, 0), "<#cfd8dc><b>되갚음", 1.1f, ticks + 2, null, false);
        MindCues.follow(ctx, retaliateSign, me, 0.6, ticks + 2);
        MindCues.sound(me.getLocation(), "mirror.wall", 1.2f, 0.8f, Sound.ENTITY_ILLUSIONER_PREPARE_MIRROR, 1.2f, 1.3f);
        Fx.sound(me.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 0.8f, 1.8f);
        Fx.burst(me.getLocation().add(0, 1.1, 0), SILVER, 20, 0.1);
        MindCues.helix(me.getLocation(), 1.2, 2.4, 2, 32, SHIMMER, 1f, 0);
        MindCues.signature(ctx, me.getLocation(), 8, SILVER, 0);
        ctx.repeat(ticks, 1, (task, i) -> {
            if (ctx.now() > retaliateUntil || !me.isValid()) {
                task.cancel();
                return;
            }
            Location c = me.getLocation();
            for (int k = 0; k < shards.size(); k++) {
                double a = i * 0.18 + Math.PI * 2 / shards.size() * k;
                Location s = c.clone().add(Math.cos(a) * 1.2, 1.0 + Math.sin(i * 0.2 + k) * 0.25, Math.sin(a) * 1.2);
                s.setYaw((float) Math.toDegrees(a));
                s.setPitch(0);
                if (shards.get(k).isValid()) shards.get(k).teleport(s);
            }
            if (i % 20 == 0 && retaliateSign != null && retaliateSign.isValid())
                retaliateSign.text(Text.mm("<#cfd8dc><b>되갚음</b> <gray>" + (ticks - i + 19) / 20));
            if (i % 5 == 0) Fx.dust(c.clone().add(0, 1, 0), SHIMMER, 0.7f, 2, 0.6);
        }).then(() -> {
            if (!shards.isEmpty() && retaliateUntil != Long.MIN_VALUE) {
                Fx.sound(me.getLocation(), Sound.BLOCK_GLASS_BREAK, 0.6f, 0.8f);
                Fx.particle(me.getLocation().add(0, 1, 0), Particle.POOF, 8, 0.4, 0.02);
                MindCues.fade(me.getLocation().add(0, 1, 0), SHIMMER, SILVER, 1f, 8, 0.5);
            }
            retaliateUntil = Long.MIN_VALUE;
            clearShards();
        });
        return Result.ok();
    }

    private void payback(LivingEntity by, double amount) {
        Player me = ctx.player();
        Location a = Ctx.middle(me), b = Ctx.middle(by);
        // the orbiting shards fly at the striker along the beam
        List<ItemDisplay> fly = new ArrayList<>(shards);
        shards.clear();
        Vector dir = b.toVector().subtract(a.toVector());
        for (int k = 0; k < fly.size(); k++) {
            ItemDisplay s = fly.get(k);
            if (!s.isValid()) continue;
            Models.pose(s, new Vector3f(), Models.upTo(dir), 1.7f, 1);
            int k2 = k;
            ctx.later(k / 2, () -> Models.glide(s, b.clone().add((k2 % 3 - 1) * 0.2, (k2 % 2) * 0.3 - 0.15, 0), 2));
            ctx.later(k / 2 + 3, () -> MindCues.vanish(ctx, s, 2));
        }
        clearShards();
        // the slow beat: everyone near holds still a moment, then the blow, returned
        for (LivingEntity t : ctx.enemiesNear(a, 8)) if (!t.equals(by)) Fx.hitStop(ctx, t, 3, null);
        MindCues.sound(a, "mirror.payback", 1.5f, 1f, Sound.BLOCK_GLASS_BREAK, 1.5f, 0.6f);
        Fx.sound(a, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 1.2f, 0.7f);
        Fx.sound(b, Sound.ENTITY_PLAYER_ATTACK_CRIT, 1.2f, 0.7f);
        Fx.particle(a, Particle.FLASH, 1, 0, 0, GLINT);
        Fx.dust(a, SILVER, 1.6f, 24, 0.6);
        MindCues.glass(a, Material.WHITE_STAINED_GLASS, 20, 0.5);
        MindCues.fadeLine(a, b, 0.2, GLINT, SHIMMER, 1.3f);
        Fx.line(a, b, 0.5, SHIMMER, 0.8f);
        Fx.shakeAround(a, 6, ctx.audience());
        ctx.later(2, () -> {
            if (!by.isValid() || !ctx.isEnemy(by)) return;
            ctx.damage(by, amount, Hit.Kind.ULTIMATE);
            Location h = Ctx.middle(by);
            MindCues.impact(ctx, h, SILVER, SHIMMER, 2);
            MindCues.glass(h, Material.WHITE_STAINED_GLASS, 16, 0.3);
            MindCues.debris(by.getLocation(), 12, 0.5);
            MindCues.sound(h, "mirror.shatter", 1.3f, 0.8f, Sound.ENTITY_PLAYER_ATTACK_STRONG, 1f, 0.6f);
            Fx.hitStop(ctx, by, 4, by.getLocation().toVector().subtract(me.getLocation().toVector()).setY(0).normalize().multiply(0.6).setY(0.3));
            if (by instanceof Player bp) ctx.host().flash(bp, "<#cfd8dc><b>되갚음</b> <gray>-" + Params.format(amount), 1400);
        });
    }

    private void clearShards() {
        for (ItemDisplay b : shards) if (b.isValid()) b.remove();
        shards.clear();
        if (retaliateSign != null && retaliateSign.isValid()) retaliateSign.remove();
    }

    @Override
    public void end() {
        clearShards();
    }
}
