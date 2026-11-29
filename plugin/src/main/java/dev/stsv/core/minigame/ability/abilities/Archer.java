package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Projectile;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 궁수 (archer): a hunter's bow; arrows that drop over distance, and a reward for the head.
 * <ul>
 *   <li>passive 헤드샷: an arrow that hits at head height hurts much more (a gold flash, a bright ding)</li>
 *   <li>active 부채살: three arrows at once in a fan</li>
 *   <li>ultimate 화살비: a circle where you look is marked; then arrows rain into it for a few seconds, sticking in the
 *       ground where they miss</li>
 * </ul>
 * Colour language: leaf green fletching, pale birch shafts, a gold glint for the head.
 */
public final class Archer extends Ability {

    private static final int LEAF = 0x8BC34A, PALE = 0xF1F8E0, GOLD = 0xFFD54A;

    /** The weapon's arrows in flight (to tell, as one lands, how high it hit). */
    private final List<Projectile> flying = new ArrayList<>();
    private final Map<UUID, Double> rained = new HashMap<>();
    private boolean gone, headshot;

    @Override
    public void end() {
        gone = true;
        flying.clear();
    }

    /** A thin arrow drawn along its flight (its entity turned by the flight's yaw and pitch). */
    private BlockDisplay arrow(Location at, float len) {
        BlockDisplay a = ctx.block(at, Material.STRIPPED_BIRCH_WOOD.createBlockData(), 1, true);
        a.setTransformation(new Transformation(new Vector3f(-0.04f, -0.04f, -len / 2), new Quaternionf(), new Vector3f(0.08f, 0.08f, len), new Quaternionf()));
        return a;
    }

    private Projectile dress(Projectile shot, boolean glow) {
        return shot.look(at -> arrow(at, 0.9f))
                .trail(at -> {
                    Location back = at.clone().subtract(at.getDirection().multiply(0.45));
                    Fx.dust(back, LEAF, glow ? 1.1f : 0.7f, 1, 0.02);
                    if (glow) Fx.particle(at, Particle.HAPPY_VILLAGER, 1, 0.05, 0);
                    else if (ctx.now() % 2 == 0) Fx.particle(at, Particle.CRIT, 1, 0.02, 0);
                });
    }

    // ------------------------------------------------------------------------------------------
    // The bow: an arrow that drops; a headshot
    // ------------------------------------------------------------------------------------------

    @Override
    public void bolt(Projectile shot) {
        Location eye = ctx.player().getEyeLocation();
        Fx.soundVaried(eye, Sound.ENTITY_ARROW_SHOOT, 0.7f, 1.1f);
        Fx.soundVaried(eye, Sound.ITEM_CROSSBOW_LOADING_END, 0.25f, 1.7f);
        flying.removeIf(Projectile::ended);
        flying.add(shot);
        dress(shot.gravity(p.num("arrow_gravity")), false)
                .onEnd(at -> {
                    Fx.sound(at, Sound.ENTITY_ARROW_HIT, 0.5f, 1.2f);
                    planted(at, at.getDirection(), 14);
                });
    }

    @Override
    public void beforeDeal(Hit hit) {
        headshot = false;
        if (!hit.basic() || !hit.projectile()) return;
        LivingEntity t = hit.victim();
        Projectile best = null;
        double bestD = 4;
        for (Projectile s : flying) {
            if (s.ended()) continue;
            double d = s.here().distanceSquared(Ctx.middle(t));
            if (d < bestD) {
                bestD = d;
                best = s;
            }
        }
        if (best != null && head(t, best.here())) {
            headshot = true;
            hit.multiply(1 + p.num("headshot_bonus") / 100.0);
            hit.skill(ctx.spec().passive().name());
        }
    }

    /** At head height on t (the top quarter of its body). */
    private static boolean head(LivingEntity t, Location at) {
        return at.getY() >= t.getLocation().getY() + t.getHeight() * 0.75 - 0.15;
    }

    @Override
    public void dealt(Hit hit) {
        LivingEntity t = hit.victim();
        if (headshot) {
            headshot = false;
            ding(t);
        } else if (hit.basic()) {
            Location at = Ctx.middle(t);
            Fx.sound(at, Sound.ENTITY_ARROW_HIT_PLAYER, 0.5f, 1.3f);
            Fx.particle(at, Particle.CRIT, 6, 0.2, 0.2);
            Fx.dust(at, LEAF, 0.8f, 4, 0.2);
        }
    }

    private void ding(LivingEntity t) {
        Location head = t.getEyeLocation().add(0, 0.25, 0);
        Fx.sound(head, Sound.BLOCK_NOTE_BLOCK_BELL, 0.9f, 2f);
        Fx.sound(head, Sound.ENTITY_ARROW_HIT_PLAYER, 0.9f, 0.8f);
        Fx.sound(head, Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.8f, 1.2f);
        Fx.particle(head, Particle.FLASH, 1, 0, 0, GOLD);
        Fx.dust(head, GOLD, 1.3f, 12, 0.25);
        Fx.particle(head, Particle.CRIT, 16, 0.2, 0.4);
        Fx.ring(head.clone().add(0, 0.25, 0), 0.5, 12, GOLD, 1f);
        Fx.hitStop(ctx, t, 2, null);
        ctx.flash("<#ffd54a><b>헤드샷");
    }

    /** An arrow left sticking where it struck (a wall, the floor), gone after a while. */
    private void planted(Location at, Vector dir, int life) {
        if (!at.getBlock().isPassable() || at.clone().add(dir.clone().normalize().multiply(0.3)).getBlock().isPassable()) return;
        Location p0 = at.clone().subtract(dir.clone().normalize().multiply(0.3));
        p0.setDirection(dir);
        ctx.track(arrow(p0, 0.8f), life);
        Fx.dust(p0, LEAF, 0.7f, 2, 0.05);
    }

    // ------------------------------------------------------------------------------------------
    // 부채살: three at once
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        Player me = ctx.player();
        Location eye = me.getEyeLocation();
        Fx.sound(eye, Sound.ITEM_CROSSBOW_SHOOT, 1f, 0.9f);
        Fx.sound(eye, Sound.ENTITY_ARROW_SHOOT, 1f, 0.8f);
        Fx.sound(eye, Sound.ITEM_CROSSBOW_LOADING_END, 0.6f, 1.3f);
        Fx.particle(eye.clone().add(eye.getDirection().multiply(0.8)), Particle.SWEEP_ATTACK, 1, 0, 0);
        int n = p.integer("fan_arrows");
        double spread = p.num("fan_angle");
        for (int i = 0; i < n; i++) {
            double deg = n == 1 ? 0 : -spread + 2 * spread * i / (n - 1);
            Vector d = eye.getDirection().rotateAroundY(Math.toRadians(deg));
            Location from = eye.clone().add(d.clone().multiply(0.6)).add(0, -0.15, 0);
            dress(ctx.projectile(from, d), true).speed(p.num("fan_speed")).gravity(p.num("arrow_gravity")).radius(0.35).range(p.num("fan_range"))
                    .onHit((t, at) -> {
                        boolean h = head(t, at);
                        ctx.damageShot(t, p.num("fan_damage") * (h ? 1 + p.num("headshot_bonus") / 100.0 : 1), Hit.Kind.ACTIVE);
                        if (h) ding(t);
                        else Fx.sound(at, Sound.ENTITY_ARROW_HIT_PLAYER, 0.7f, 1.1f);
                        Fx.particle(Ctx.middle(t), Particle.CRIT, 10, 0.2, 0.3);
                        Fx.dust(Ctx.middle(t), LEAF, 1.2f, 8, 0.25);
                    })
                    .onEnd(at -> planted(at, at.getDirection(), 20))
                    .launch();
        }
        return Result.ok();
    }

    // ------------------------------------------------------------------------------------------
    // 화살비: a marked circle, then arrows from the sky
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        Location c = ToolsA.ground(ctx, p.num("rain_range"));
        double r = p.num("rain_radius");
        rained.clear();
        // the volley goes up first: a burst of arrows from the bow into the sky
        Location eye = me.getEyeLocation();
        Fx.sound(eye, Sound.ITEM_CROSSBOW_SHOOT, 1.2f, 0.6f);
        Fx.sound(eye, Sound.ENTITY_ARROW_SHOOT, 1.2f, 0.6f);
        for (int k = 0; k < 6; k++) Fx.line(eye, eye.clone().add(ThreadLocalRandom.current().nextDouble(-1.5, 1.5), 7, ThreadLocalRandom.current().nextDouble(-1.5, 1.5)),
                0.5, k % 2 == 0 ? LEAF : PALE, 0.8f);
        ctx.telegraph(Shape.circle(r), c, p.ticks("rain_warning")).then(() -> {
            if (!gone) rain(c, r);
        });
        return Result.ok();
    }

    private void rain(Location c, double r) {
        int period = p.ticks("rain_interval"), volleys = Math.max(1, p.ticks("rain_seconds") / period), per = p.integer("rain_arrows");
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        Fx.sound(c, Sound.ENTITY_ARROW_SHOOT, 1.5f, 0.5f);
        ctx.repeat(volleys, period, (task, v) -> {
            Fx.dust(c.clone().add(0, 11, 0), LEAF, 2.2f, 6, r * 0.5);
            Fx.soundVaried(c, Sound.ENTITY_ARROW_SHOOT, 0.7f, 1.4f);
            for (int k = 0; k < per; k++) {
                double a = rnd.nextDouble(Math.PI * 2), d = r * Math.sqrt(rnd.nextDouble());
                Location ground = c.clone().add(Math.cos(a) * d, 0, Math.sin(a) * d);
                Location sky = ground.clone().add(rnd.nextDouble(-0.8, 0.8), 11, rnd.nextDouble(-0.8, 0.8));
                Vector down = ground.toVector().subtract(sky.toVector());
                dress(ctx.projectile(sky, down), false).speed(1.5).radius(0.45).range(14)
                        .onHit((t, at) -> {
                            double got = rained.getOrDefault(t.getUniqueId(), 0.0), dmg = Math.min(p.num("rain_damage"), p.num("rain_max") - got);
                            if (dmg <= 0) return;
                            rained.put(t.getUniqueId(), got + dmg);
                            ctx.damageShot(t, dmg, Hit.Kind.ULTIMATE);
                            ctx.slow(t, p.ticks("rain_slow_seconds"), p.num("rain_slow") / 100.0);
                            Fx.sound(at, Sound.ENTITY_ARROW_HIT_PLAYER, 0.6f, 1f);
                            Fx.particle(Ctx.middle(t), Particle.CRIT, 6, 0.2, 0.2);
                        })
                        .onEnd(at -> {
                            Fx.particle(at, Particle.CRIT, 3, 0.1, 0.1);
                            at.getWorld().spawnParticle(Particle.BLOCK, at, 3, 0.1, 0.05, 0.1, 0, ToolsA.floorData(at.clone().add(0, 0.5, 0)));
                            if (rnd.nextInt(3) == 0) Fx.soundVaried(at, Sound.ENTITY_ARROW_HIT, 0.5f, 1.1f);
                            planted(at, at.getDirection(), 16);
                        })
                        .launch();
            }
        });
    }
}
