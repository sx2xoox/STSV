package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Models;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 천검 (skyblade): a long sword of white light, and more swords waiting in the air behind its holder.
 * <ul>
 *   <li>passive 떠도는 검: every few sword hits a light sword appears floating behind their back (a fan of up to three)</li>
 *   <li>active 검 날리기: the floating swords turn on the enemy and fly at them one after another, homing</li>
 *   <li>ultimate 빛의 대검: a strip of ground is marked; a colossal sword of light appears high over it, hangs, and
 *       falls edge first along the whole strip, throwing everyone on it into the air; the ground rings out from it</li>
 * </ul>
 * Colour language: sky blue, white light, a pale gold for the guard.
 */
public final class Skyblade extends Ability {

    private static final int SKY = 0x90CAF9, WHITE = 0xFFFFFF, GILT = 0xFFE9A8, DEEP = 0x3D7CC9;
    /** The floating swords' places behind the back: (to the side, up, back) in blocks, and their lean (radians). */
    private static final double[][] FAN = {{0, 2.05, 0.55, 0}, {-0.75, 1.75, 0.6, 0.38}, {0.75, 1.75, 0.6, -0.38}};

    private final List<ItemDisplay> floating = new ArrayList<>();
    private int hits;

    @Override
    public void swing() {
        Player me = ctx.player();
        Fx.slash(me, SKY, 2.2, false);
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.45f, 1.45f);
        Fx.sound(me.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.3f, 1.9f);
    }

    @Override
    public void dealt(Hit hit) {
        if (!hit.basic()) return;
        Location at = Ctx.middle(hit.victim());
        Fx.sound(at, Sound.ENTITY_PLAYER_ATTACK_STRONG, 0.6f, 1.7f);
        Fx.sound(at, Sound.BLOCK_AMETHYST_BLOCK_HIT, 0.7f, 2f);
        Fx.dust(at, SKY, 1.1f, 5, 0.25);
        Fx.particle(at, Particle.END_ROD, 4, 0.15, 0.08);
        if (++hits % p.integer("hits_per_sword") == 0 && floating.size() < p.integer("max_swords")) summon();
    }

    /** One more light sword behind the back: it rises out of a glint into its place in the fan. */
    private void summon() {
        Player me = ctx.player();
        Location at = place(me, floating.size(), ctx.now());
        ItemDisplay d = Models.show(ctx, at, "ability_fx_skysword", Material.END_ROD, 0.01f);
        floating.add(d);
        float lean = (float) FAN[floating.size() - 1][3];
        ctx.later(1, () -> Models.pose(d, new Vector3f(), new Quaternionf().rotateZ(lean), 1f, 6));
        Fx.particle(at, Particle.FLASH, 1, 0, 0, SKY);
        Fx.dust(at, WHITE, 1f, 8, 0.3);
        Fx.sound(at, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.8f, 1.6f);
        Fx.sound(at, Sound.ITEM_TRIDENT_RETURN, 0.6f, 1.6f);
    }

    /** Where floating sword i hangs: behind the back, bobbing, turned with its holder. */
    private static Location place(Player me, int i, long now) {
        Location l = me.getLocation();
        double yaw = Math.toRadians(l.getYaw());
        Vector fwd = new Vector(-Math.sin(yaw), 0, Math.cos(yaw)), right = new Vector(-Math.cos(yaw), 0, -Math.sin(yaw));
        double[] f = FAN[Math.min(i, FAN.length - 1)];
        Location at = l.clone().add(right.multiply(f[0])).add(fwd.multiply(-f[2])).add(0, f[1] + 0.07 * Math.sin(now * 0.12 + i * 2.1), 0);
        at.setYaw(l.getYaw());
        at.setPitch(0);
        return at;
    }

    @Override
    public void tick(long now) {
        if (floating.isEmpty()) return;
        Player me = ctx.player();
        for (int i = 0; i < floating.size(); i++) {
            ItemDisplay d = floating.get(i);
            Location at = place(me, i, now);
            Models.glide(d, at, 2);
            if ((now + i * 5) % 12 == 0) Fx.dust(at.clone().add(0, 0.6, 0), i % 2 == 0 ? SKY : WHITE, 0.7f, 1, 0.1);
        }
    }

    @Override
    public Result active() {
        floating.removeIf(d -> !d.isValid());
        if (floating.isEmpty()) return Result.fail("떠도는 검이 없음");
        Player me = ctx.player();
        LivingEntity aim = ctx.enemyInSight(p.num("blade_range"), 1.2);
        List<ItemDisplay> go = new ArrayList<>(floating);
        floating.clear();
        Fx.sound(me.getLocation(), Sound.ITEM_TRIDENT_RIPTIDE_1, 0.9f, 1.5f);
        for (int i = 0; i < go.size(); i++) {
            ItemDisplay d = go.get(i);
            // each one turns to point the way it flies, then leaves a beat after the one before
            Models.pose(d, new Vector3f(), new Quaternionf().rotateX((float) Math.PI / 2), 1.1f, 3);
            ctx.later(2 + i * 4, () -> launch(d, aim));
        }
        return Result.ok();
    }

    private void launch(ItemDisplay d, LivingEntity aim) {
        if (!d.isValid()) return;
        Player me = ctx.player();
        Location from = d.getLocation();
        Vector dir = aim != null && aim.isValid() ? Ctx.middle(aim).toVector().subtract(from.toVector()) : me.getEyeLocation().getDirection();
        Fx.sound(from, Sound.ITEM_TRIDENT_THROW, 1f, 1.3f);
        Fx.dust(from, WHITE, 1f, 6, 0.2);
        ctx.projectile(from, dir).speed(p.num("blade_speed")).homing(p.num("blade_homing")).radius(0.5).range(p.num("blade_range"))
                .look(at -> d)
                .trail(at -> {
                    Fx.dust(at, SKY, 0.9f, 2, 0.06);
                    Fx.particle(at, Particle.END_ROD, 1, 0.02, 0.003);
                })
                .onHit((t, at) -> {
                    ctx.damageShot(t, p.num("blade_damage"), Hit.Kind.ACTIVE);
                    Fx.particle(at, Particle.FLASH, 1, 0, 0, SKY);
                    Fx.dust(at, SKY, 1.3f, 10, 0.3);
                    Fx.particle(at, Particle.END_ROD, 8, 0.1, 0.12);
                    Fx.sound(at, Sound.ITEM_TRIDENT_HIT, 1f, 1.3f);
                    Fx.sound(at, Sound.BLOCK_GLASS_BREAK, 0.6f, 1.6f);
                    Fx.hitStop(ctx, t, 2, null);
                })
                .onEnd(at -> {
                    Fx.dust(at, WHITE, 0.9f, 6, 0.2);
                    Fx.sound(at, Sound.BLOCK_AMETHYST_CLUSTER_BREAK, 0.6f, 1.6f);
                })
                .launch();
    }

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        Vector dir = me.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 1e-6) dir = new Vector(0, 0, 1);
        dir.normalize();
        Location start = Models.ground(ctx, me.getLocation().add(dir.clone().multiply(1.2)), 4);
        if (start == null) {
            start = me.getLocation();
            start.setYaw(0);
            start.setPitch(0);
        }
        double len = p.num("blade_length"), half = p.num("blade_width") / 2;
        int warn = p.ticks("blade_warning");
        Shape strip = Shape.line(dir, len, half);
        Location s0 = start.clone();
        Vector d0 = dir.clone();
        // the sword appears high over the strip while it fills, already lying along it
        ItemDisplay blade = ctx.track(Models.show(ctx, s0, "ability_fx_lightblade", Material.END_ROD, 0.01f), warn + 30);
        Quaternionf turn = Models.basis(new Vector(0, -1, 0), d0);
        float scale = (float) (len / BLADE_LONG);
        ctx.later(1, () -> Models.pose(blade, lift(d0, scale, HIGH), turn, scale, Math.min(10, warn - 2)));
        ctx.telegraph(strip, s0, warn).then(() -> {
            Models.pose(blade, lift(d0, scale, 0), turn, scale, 3);
            ctx.later(3, () -> impact(s0, d0, len, half, strip, blade, scale, turn));
        });
        Fx.sound(me.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 1.4f, 1.6f);
        Fx.sound(me.getLocation(), Sound.BLOCK_BELL_RESONATE, 1.2f, 1.4f);
        ctx.repeat(warn / 2, 2, (task, i) -> {
            Location over = s0.clone().add(d0.clone().multiply(len * Math.random())).add(0, HIGH + Math.random(), 0);
            Fx.particle(over, Particle.END_ROD, 2, 0.4, 0.02);
            Fx.dust(over, SKY, 1.5f, 2, 0.6);
        });
        return Result.ok();
    }

    /** The light blade model's blade length in blocks at display scale 1, and where its guard sits from the pivot. */
    private static final double BLADE_LONG = 2.125, GUARD_BACK = 0.625, HIGH = 11;

    /** The pose's translation: guard on the strip's start, blade lying along dir, raised by up. */
    private static Vector3f lift(Vector dir, float scale, double up) {
        Vector v = dir.clone().multiply(GUARD_BACK * scale).add(new Vector(0, up + 0.22 * scale, 0));
        return new Vector3f((float) v.getX(), (float) v.getY(), (float) v.getZ());
    }

    private void impact(Location start, Vector dir, double len, double half, Shape strip, ItemDisplay blade, float scale, Quaternionf turn) {
        Location mid = start.clone().add(dir.clone().multiply(len / 2));
        Fx.sound(mid, Sound.ITEM_TRIDENT_THUNDER, 1.6f, 1.2f);
        Fx.sound(mid, Sound.BLOCK_ANVIL_LAND, 1.4f, 0.5f);
        Fx.sound(mid, Sound.ENTITY_GENERIC_EXPLODE, 1f, 0.8f);
        Fx.sound(mid, Sound.BLOCK_BELL_USE, 1.4f, 0.7f);
        Fx.shakeAround(mid, len, ctx.audience());
        for (double t = 0; t <= len; t += 1.5) {
            Location at = start.clone().add(dir.clone().multiply(t)).add(0, 0.3, 0);
            Fx.dust(at, t % 3 == 0 ? WHITE : SKY, 1.8f, 4, 0.35);
            Fx.particle(at, Particle.END_ROD, 3, 0.2, 0.15);
            Fx.particle(at, Particle.CLOUD, 2, 0.3, 0.04);
        }
        Fx.particle(mid.clone().add(0, 1, 0), Particle.FLASH, 1, 0, 0, SKY);
        Fx.particle(start.clone().add(0, 1, 0), Particle.FLASH, 1, 0, 0, WHITE);
        Set<UUID> struck = new HashSet<>();
        for (LivingEntity t : ctx.enemiesIn(strip, start)) {
            struck.add(t.getUniqueId());
            ctx.damage(t, p.num("blade_damage_ult"), Hit.Kind.ULTIMATE);
            ctx.knockUp(t, 0.9, p.ticks("blade_lift"));
            Fx.particle(Ctx.middle(t), Particle.FLASH, 1, 0, 0, WHITE);
            Fx.dust(Ctx.middle(t), SKY, 1.6f, 12, 0.4);
        }
        // the ground rings out from the blade: two waves rolling away from it on both sides, the edge of them shoving
        Vector side = new Vector(-dir.getZ(), 0, dir.getX());
        ctx.repeat(6, 1, (task, i) -> {
            double out = half + 0.6 + i * 0.7;
            for (double t = 0; t <= len; t += 0.9) {
                Location a = start.clone().add(dir.clone().multiply(t)).add(0, 0.2, 0);
                Fx.dust(a.clone().add(side.clone().multiply(out)), i % 2 == 0 ? SKY : WHITE, 1.2f, 1, 0.05);
                Fx.dust(a.clone().subtract(side.clone().multiply(out)), i % 2 == 0 ? SKY : WHITE, 1.2f, 1, 0.05);
            }
            if (i == 2) for (LivingEntity t : ctx.enemiesIn(Shape.line(dir, len, half + 3), start)) {
                if (struck.contains(t.getUniqueId())) continue;
                Vector v = t.getLocation().toVector().subtract(start.toVector());
                double s = Math.signum(v.dot(side));
                t.setVelocity(side.clone().multiply((s == 0 ? 1 : s) * p.num("wave_push")).setY(0.3));
            }
        });
        Fx.ring(start.clone().add(dir.clone().multiply(len)).add(0, 0.2, 0), 3, 30, DEEP, 1.5f);
        // it stands in the ground a moment, glowing, then breaks into light
        ctx.later(p.ticks("blade_stay"), () -> {
            if (!blade.isValid()) return;
            Models.pose(blade, lift(dir, scale * 0.05f, 0.2), turn, scale * 0.05f, 8);
            for (double t = 0; t <= len; t += 1) {
                Location at = start.clone().add(dir.clone().multiply(t)).add(0, 0.9, 0);
                Fx.particle(at, Particle.END_ROD, 2, 0.3, 0.06);
                Fx.dust(at, GILT, 1f, 1, 0.3);
            }
            Fx.sound(mid, Sound.BLOCK_GLASS_BREAK, 1.4f, 0.7f);
            Fx.sound(mid, Sound.BLOCK_AMETHYST_BLOCK_BREAK, 1.2f, 0.9f);
            ctx.later(9, () -> {
                if (blade.isValid()) blade.remove();
            });
        });
    }

    @Override
    public void end() {
        for (ItemDisplay d : floating) if (d.isValid()) d.remove();
        floating.clear();
    }
}
