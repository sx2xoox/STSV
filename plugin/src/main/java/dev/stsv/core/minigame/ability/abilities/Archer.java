package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Models;
import dev.stsv.core.minigame.ability.kit.Projectile;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.VfxWorld;
import dev.stsv.core.minigame.ability.kit.stage.Limits;
import dev.stsv.core.minigame.ability.kit.stage.Place;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Cast;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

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
 *   <li>ultimate 화살비: arrows start raining at once into a circle where you look for a few seconds, sticking in the
 *       ground where they miss</li>
 * </ul>
 * Colour language: leaf green fletching, pale birch shafts, a gold glint for the head. The skills are drawn with the stage
 * (display sprites: {@link ArcherLooks}): every skill arrow the pack's own inside a blade of green light; a headshot a
 * gold star over the head; the rain a hunter's mark burning on the ground, streaks of light and the real arrows falling
 * into it, each left standing where it lands. Particles are only leaves.
 */
public final class Archer extends Ability {

    private static final int LEAF = 0x8BC34A, PALE = 0xF1F8E0;

    /** The weapon's arrows in flight (to tell, as one lands, how high it hit). */
    private final List<Projectile> flying = new ArrayList<>();
    private final Map<UUID, Double> rained = new HashMap<>();
    private boolean gone, headshot;

    @Override
    public void end() {
        gone = true;
        flying.clear();
    }

    /** The pack's arrow along its flight (0.94 blocks long at scale 1, tip ahead; its entity turned by the flight's yaw and pitch). */
    private ItemDisplay arrow(Location at, float len) {
        return Models.show(ctx, at, "ability_fx_arrow", Material.ARROW, len / 0.94f);
    }

    /** The passive, readable: leaves drifting off the bow, a gold glint on the arrow's head now and then. */
    @Override
    public void tick(long now) {
        if (now % 7 != 0) return;
        Player me = ctx.player();
        Location bow = ToolsA.held(me, 1.25, 0.45, 0.35);
        ToolsA.fade(bow, LEAF, PALE, 0.6f, 1, 0.15);
        if (now % 28 == 0) Fx.particle(ToolsA.held(me, 1.35, 0.3, 0.7), Particle.WAX_OFF, 1, 0.03, 0.5);
    }

    // ------------------------------------------------------------------------------------------
    // The bow: an arrow that drops; a headshot
    // ------------------------------------------------------------------------------------------

    @Override
    public void bolt(Projectile shot) {
        Location eye = ctx.player().getEyeLocation();
        Fx.soundVaried(eye, Sound.ENTITY_ARROW_SHOOT, 0.7f, 1.1f);
        Fx.soundVaried(eye, Sound.ITEM_CROSSBOW_LOADING_END, 0.25f, 1.7f);
        Fx.sound(eye, "archer.loose", 0.45f, 1.1f);
        flying.removeIf(Projectile::ended);
        flying.add(shot);
        shot.gravity(p.num("arrow_gravity")).look(at -> arrow(at, 0.9f))
                .onEnd(at -> {
                    Fx.sound(at, Sound.ENTITY_ARROW_HIT, 0.5f, 1.2f);
                    if (!at.getBlock().isPassable() || !at.clone().add(at.getDirection().multiply(0.3)).getBlock().isPassable())
                        ToolsA.crumbs(at, at.clone().add(at.getDirection().multiply(0.3)).getBlock().getBlockData(), 4, 0.05, 0.05);
                    planted(ctx.cast(Limits.Tier.BASIC), at, at.getDirection(), 30);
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
            ToolsA.fade(at, PALE, LEAF, 0.8f, 3, 0.15);
        }
    }

    private void ding(LivingEntity t) {
        Location head = t.getEyeLocation().add(0, 0.25, 0);
        Fx.sound(head, Sound.BLOCK_NOTE_BLOCK_BELL, 0.9f, 2f);
        Fx.sound(head, Sound.ENTITY_ARROW_HIT_PLAYER, 0.9f, 0.8f);
        Fx.sound(head, Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.8f, 1.2f);
        Fx.sound(head, "archer.headshot", 1.2f, 1f);
        ctx.cast(Limits.Tier.BASIC).play(Place.look(VfxWorld.v(head), VfxWorld.v(ctx.player().getEyeLocation()).sub(VfxWorld.v(head))), ArcherLooks.headshot());
        Fx.hitStop(ctx, t, 2, null);
        ctx.flash("<#ffd54a><b>헤드샷");
    }

    /** An arrow left sticking where it struck (a wall, the floor), gone after a while. */
    private void planted(Cast cast, Location at, Vector dir, int life) {
        if (!at.getBlock().isPassable() || at.clone().add(dir.clone().normalize().multiply(0.3)).getBlock().isPassable()) return;
        Location p0 = at.clone().subtract(dir.clone().normalize().multiply(0.3));
        cast.play(Place.look(VfxWorld.v(p0), VfxWorld.v(dir)), ArcherLooks.planted(life));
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
        Fx.sound(eye, "archer.draw", 0.9f, 1.1f);
        Fx.sound(eye, "archer.loose", 1.2f, 0.85f);
        // the string snapping forward: a flare and a ring of air where the arrows leave
        Location nock = eye.clone().add(eye.getDirection().multiply(0.9)).add(0, -0.15, 0);
        Palette pal = ctx.spec().palette();
        Cast cast = ctx.cast(Limits.Tier.ACTIVE);
        int n = p.integer("fan_arrows");
        double spread = p.num("fan_angle"), speed = p.num("fan_speed"), range = p.num("fan_range");
        cast.play(Place.look(VfxWorld.v(nock), VfxWorld.v(eye.getDirection())), ArcherLooks.loose(pal, n, spread));
        for (int i = 0; i < n; i++) {
            double deg = n == 1 ? 0 : -spread + 2 * spread * i / (n - 1);
            Vector d = eye.getDirection().rotateAroundY(Math.toRadians(deg));
            Location from = eye.clone().add(d.clone().multiply(0.6)).add(0, -0.15, 0);
            ctx.projectile(from, d).speed(speed).gravity(p.num("arrow_gravity")).radius(0.35).range(range)
                    .ride(cast, ArcherLooks.arrow(pal, (int) Math.ceil(range / speed) + 2))
                    .onHit((t, at) -> {
                        boolean h = head(t, at);
                        ctx.damageShot(t, p.num("fan_damage") * (h ? 1 + p.num("headshot_bonus") / 100.0 : 1), Hit.Kind.ACTIVE);
                        if (h) ding(t);
                        else Fx.sound(at, Sound.ENTITY_ARROW_HIT_PLAYER, 0.7f, 1.1f);
                        cast.play(Place.look(VfxWorld.v(at), VfxWorld.v(at.getDirection()).mul(-1)), ArcherLooks.hit(pal));
                        Fx.hitStop(ctx, t, 1, null);
                    })
                    .onEnd(at -> planted(cast, at, at.getDirection(), 36))
                    .launch();
        }
        return Result.ok();
    }

    // ------------------------------------------------------------------------------------------
    // 화살비: arrows from the sky at once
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
        Fx.sound(eye, "archer.draw", 1.2f, 0.8f);
        Fx.sound(eye, "archer.loose", 1.4f, 0.7f);
        Cast cast = ctx.cast(Limits.Tier.ULTIMATE);
        cast.play(Place.at(VfxWorld.v(eye)), ArcherLooks.volley(ctx.spec().palette(), VfxWorld.v(c).sub(VfxWorld.v(eye)), ctx.now()));
        // no warning: the first arrows are already falling, they are the warning
        rain(cast, c, r);
        return Result.ok();
    }

    private void rain(Cast first, Location c, double r) {
        int period = p.ticks("rain_interval"), volleys = Math.max(1, p.ticks("rain_seconds") / period), per = p.integer("rain_arrows");
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        Fx.sound(c, Sound.ENTITY_ARROW_SHOOT, 1.5f, 0.5f);
        Fx.sound(c, "archer.volley", 1.8f, 1f);
        Palette pal = ctx.spec().palette();
        first.play(Place.at(VfxWorld.v(c)), ArcherLooks.mark(pal, r, volleys * period));
        ctx.repeat(volleys, period, (task, v) -> {
            // each volley of the rain has its own budget
            Cast cast = ctx.cast(Limits.Tier.ULTIMATE);
            Fx.soundVaried(c, Sound.ENTITY_ARROW_SHOOT, 0.7f, 1.4f);
            if (v % 4 == 3) Fx.sound(c, "archer.volley", 1.2f, 1.1f);
            for (int k = 0; k < per; k++) {
                double a = rnd.nextDouble(Math.PI * 2), d = r * Math.sqrt(rnd.nextDouble());
                Location ground = c.clone().add(Math.cos(a) * d, 0, Math.sin(a) * d);
                Location sky = ground.clone().add(rnd.nextDouble(-0.8, 0.8), 8, rnd.nextDouble(-0.8, 0.8));
                Vector down = ground.toVector().subtract(sky.toVector());
                ctx.projectile(sky, down).speed(1.8).radius(0.5).range(11).ride(cast, ArcherLooks.rainArrow(pal, 8))
                        .onHit((t, at) -> {
                            double got = rained.getOrDefault(t.getUniqueId(), 0.0), dmg = Math.min(p.num("rain_damage"), p.num("rain_max") - got);
                            if (dmg <= 0) return;
                            rained.put(t.getUniqueId(), got + dmg);
                            ctx.damageShot(t, dmg, Hit.Kind.ULTIMATE);
                            ctx.slow(t, p.ticks("rain_slow_seconds"), p.num("rain_slow") / 100.0);
                            Fx.sound(at, Sound.ENTITY_ARROW_HIT_PLAYER, 0.6f, 1f);
                            Fx.particle(Ctx.middle(t), Particle.CRIT, 4, 0.2, 0.2);
                        })
                        .onEnd(at -> {
                            cast.play(Place.at(VfxWorld.v(at)), ArcherLooks.thud(pal));
                            if (rnd.nextInt(3) == 0) Fx.soundVaried(at, Sound.ENTITY_ARROW_HIT, 0.5f, 1.1f);
                            planted(cast, at, at.getDirection(), 30);
                        })
                        .launch();
            }
        });
    }
}
