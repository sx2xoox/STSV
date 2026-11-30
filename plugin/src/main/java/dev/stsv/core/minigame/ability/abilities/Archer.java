package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Models;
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
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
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
 *   <li>ultimate 화살비: arrows start raining at once into a circle where you look for a few seconds, sticking in the
 *       ground where they miss</li>
 * </ul>
 * Colour language: leaf green fletching, pale birch shafts, a gold glint for the head. The layers: leaves drifting off the
 * bow, a gold glint on the nocked arrow; every arrow the pack's own (gold head, green fletching) with a streak of wind
 * behind it, left standing where it lands; a headshot a gold flash, a ring and a bell; the fan drawn with a creak and
 * glowing in flight; the rain's moment a ring of green light over the circle, the card on the screens in it, the
 * ground bristling with arrows and leaves after.
 */
public final class Archer extends Ability {

    private static final int LEAF = 0x8BC34A, PALE = 0xF1F8E0, GOLD = 0xFFD54A;
    /** The headshot's own colours, whatever the ability's palette. */
    static final Palette HEAD = new Palette(0xFFFBE0, GOLD, 0x6B4A00);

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

    private Projectile dress(Projectile shot, boolean glow) {
        return dress(shot, glow, new VfxWorld(ctx));
    }

    private Projectile dress(Projectile shot, boolean glow, Sink s) {
        Palette pal = ctx.spec().palette();
        return shot.look(at -> {
                    ItemDisplay a = arrow(at, 0.9f);
                    if (glow) ToolsA.outline(ctx, a, LEAF, 40);
                    return a;
                })
                .trail(at -> streak(s, VfxWorld.v(at), VfxWorld.v(at.getDirection()), pal, glow, ctx.now()));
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
        dress(shot.gravity(p.num("arrow_gravity")), false)
                .onEnd(at -> {
                    Fx.sound(at, Sound.ENTITY_ARROW_HIT, 0.5f, 1.2f);
                    if (!at.getBlock().isPassable() || !at.clone().add(at.getDirection().multiply(0.3)).getBlock().isPassable())
                        ToolsA.crumbs(at, at.clone().add(at.getDirection().multiply(0.3)).getBlock().getBlockData(), 4, 0.05, 0.05);
                    planted(at, at.getDirection(), 30);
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
        headshot(VfxWorld.active(ctx), VfxWorld.v(head), VfxWorld.v(ctx.player().getEyeLocation()));
        Fx.hitStop(ctx, t, 2, null);
        ctx.flash("<#ffd54a><b>헤드샷");
    }

    /** An arrow left sticking where it struck (a wall, the floor), gone after a while. */
    private void planted(Location at, Vector dir, int life) {
        if (!at.getBlock().isPassable() || at.clone().add(dir.clone().normalize().multiply(0.3)).getBlock().isPassable()) return;
        Location p0 = at.clone().subtract(dir.clone().normalize().multiply(0.3));
        p0.setDirection(dir);
        ItemDisplay a = ctx.track(arrow(p0, 0.8f), life);
        Fx.dust(p0, LEAF, 0.7f, 2, 0.05);
        // it quivers as it lands, then sinks out of sight at the end
        ctx.later(1, () -> Models.pose(a, new Vector3f(), new Quaternionf().rotateY(0.08f), 0.8f / 0.94f, 2));
        ctx.later(3, () -> Models.pose(a, new Vector3f(), new Quaternionf(), 0.8f / 0.94f, 2));
        ctx.later(Math.max(4, life - 4), () -> Models.pose(a, new Vector3f(0, 0, 0.3f), new Quaternionf(), 0.01f, 4));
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
        Sink s = VfxWorld.active(ctx);
        loose(s, VfxWorld.v(nock), VfxWorld.v(eye.getDirection()), pal);
        int n = p.integer("fan_arrows");
        double spread = p.num("fan_angle");
        for (int i = 0; i < n; i++) {
            double deg = n == 1 ? 0 : -spread + 2 * spread * i / (n - 1);
            Vector d = eye.getDirection().rotateAroundY(Math.toRadians(deg));
            Location from = eye.clone().add(d.clone().multiply(0.6)).add(0, -0.15, 0);
            dress(ctx.projectile(from, d), true, s).speed(p.num("fan_speed")).gravity(p.num("arrow_gravity")).radius(0.35).range(p.num("fan_range"))
                    .onHit((t, at) -> {
                        boolean h = head(t, at);
                        ctx.damageShot(t, p.num("fan_damage") * (h ? 1 + p.num("headshot_bonus") / 100.0 : 1), Hit.Kind.ACTIVE);
                        if (h) ding(t);
                        else Fx.sound(at, Sound.ENTITY_ARROW_HIT_PLAYER, 0.7f, 1.1f);
                        Vfx.strike(s, VfxWorld.v(Ctx.middle(t)), VfxWorld.v(eye).sub(VfxWorld.v(Ctx.middle(t))), pal, 1);
                        Fx.hitStop(ctx, t, 1, null);
                    })
                    .onEnd(at -> planted(at, at.getDirection(), 36))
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
        Sink s = VfxWorld.ult(ctx);
        volley(s, VfxWorld.v(eye), VfxWorld.v(c), ctx.spec().palette());
        // no warning: the first arrows are already falling, they are the warning
        rain(s, c, r);
        return Result.ok();
    }

    private void rain(Sink s, Location c, double r) {
        int period = p.ticks("rain_interval"), volleys = Math.max(1, p.ticks("rain_seconds") / period), per = p.integer("rain_arrows");
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        Fx.sound(c, Sound.ENTITY_ARROW_SHOOT, 1.5f, 0.5f);
        Fx.sound(c, "archer.volley", 1.8f, 1f);
        Palette pal = ctx.spec().palette();
        storm(s, VfxWorld.v(c), r, pal, volleys * period);
        ctx.repeat(volleys, period, (task, v) -> {
            Fx.soundVaried(c, Sound.ENTITY_ARROW_SHOOT, 0.7f, 1.4f);
            if (v % 4 == 3) Fx.sound(c, "archer.volley", 1.2f, 1.1f);
            for (int k = 0; k < per; k++) {
                double a = rnd.nextDouble(Math.PI * 2), d = r * Math.sqrt(rnd.nextDouble());
                Location ground = c.clone().add(Math.cos(a) * d, 0, Math.sin(a) * d);
                Location sky = ground.clone().add(rnd.nextDouble(-0.8, 0.8), 8, rnd.nextDouble(-0.8, 0.8));
                Vector down = ground.toVector().subtract(sky.toVector());
                dress(ctx.projectile(sky, down), false, s).speed(1.8).radius(0.5).range(11)
                        .onHit((t, at) -> {
                            double got = rained.getOrDefault(t.getUniqueId(), 0.0), dmg = Math.min(p.num("rain_damage"), p.num("rain_max") - got);
                            if (dmg <= 0) return;
                            rained.put(t.getUniqueId(), got + dmg);
                            ctx.damageShot(t, dmg, Hit.Kind.ULTIMATE);
                            ctx.slow(t, p.ticks("rain_slow_seconds"), p.num("rain_slow") / 100.0);
                            Fx.sound(at, Sound.ENTITY_ARROW_HIT_PLAYER, 0.6f, 1f);
                            s.spawn(Kind.CRIT, VfxWorld.v(Ctx.middle(t)), 5, 0.2, 0.2, 0);
                        })
                        .onEnd(at -> {
                            thud(s, VfxWorld.v(at), pal);
                            if (rnd.nextInt(3) == 0) Fx.soundVaried(at, Sound.ENTITY_ARROW_HIT, 0.5f, 1.1f);
                            planted(at, at.getDirection(), 30);
                        })
                        .launch();
            }
        });
    }

    // ------------------------------------------------------------------------------------------
    // The looks (pure: previewed by SkillLooks1Test)
    // ------------------------------------------------------------------------------------------

    /** One tick of an arrow's flight: a streak of light chasing its head (brighter for a skill's arrows). */
    static void streak(Sink s, V at, V dir, Palette p, boolean glow, long now) {
        V f = dir.norm();
        s.trail(at.add(f, glow ? -1.6 : -1.1), at.add(f, -0.3), glow ? p.core() : p.body(), 2);
        if (glow) {
            s.trail(at.add(f, -2.2).add(V.random(), 0.08), at.add(f, -0.9), p.body(), 3);
            s.dust(at.add(f, -0.6), p.core(), p.body(), 0.8f);
        }
        if (now % 2 == 0) s.spawn(Kind.CRIT, at, 1, 0.02, 0, 0);
    }

    /** The fan let go: a flare at the bow, a ring of air thrown forward, a sweep. */
    static void loose(Sink s, V nock, V dir, Palette p) {
        Vfx.muzzle(s, nock, dir, p);
        Vfx.pulse(s, nock, dir, p, 1.0, 3);
        s.spawn(Kind.SWEEP, nock.add(dir.norm(), 0.3), 1, 0, 0, 0);
    }

    /** A headshot: a gold strike on the head, glints round it, a gold ring flying out over it. */
    static void headshot(Sink s, V head, V from) {
        Vfx.strike(s, head, from.sub(head), HEAD, 1.3);
        s.later(1, () -> {
            Vfx.sparkle(s, head, from, HEAD, 0.6, 5);
            Vfx.pulse(s, head.up(0.35), V.UP, HEAD, 1.2, 4);
        });
    }

    /** The volley going up: streaks of light flying from the bow high over where the rain will fall. */
    static void volley(Sink s, V eye, V c, Palette p) {
        V up = eye.lerp(c, 0.5).up(9);
        for (int i = 0; i < 12; i++) {
            V aim = up.add(V.random(), 1.2);
            s.trail(eye.up(0.3), aim, i % 3 == 0 ? p.core() : p.body(), 5);
        }
        Vfx.pulse(s, eye.up(0.2), V.UP, p, 1.0, 3);
        s.spawn(Kind.CRIT, eye.up(0.6), 10, 0.3, 0.6, 0);
    }

    /** Over the circle while it rains: one thin ring of light marking it, streaks of light falling all through it. */
    static void storm(Sink s, V c, double r, Palette p, int ticks) {
        Vfx.pulse(s, c.up(0.15), V.UP, p, r + 0.3, 6);
        Vfx.rain(s, c, p, r, 8, ticks * 2, ticks);
    }

    /** An arrow of the rain striking the floor: a spray of crumbs and a little star of light. */
    static void thud(Sink s, V at, Palette p) {
        s.crumbs(at, 4, 0.12, p.edge());
        for (int i = 0; i < 3; i++) s.trail(at, at.add(V.random(), 0.5).up(0.4), p.body(), 4);
        s.spawn(Kind.CRIT, at, 2, 0.1, 0.1, 0);
    }
}
