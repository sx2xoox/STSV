package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.VfxWorld;
import dev.stsv.core.minigame.ability.kit.stage.Limits;
import dev.stsv.core.minigame.ability.kit.stage.Place;
import dev.stsv.core.minigame.ability.kit.stage.Sprite;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Cast;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Run;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * 낚시꾼 (angler): a harpoon rod; whatever the line touches comes to you, or you go to it.
 * <ul>
 *   <li>passive 물고기: much faster in water; coming out of it (or off the end of the line) gives a short burst of speed</li>
 *   <li>active 갈고리: a barbed hook on a line. Into a wall: it reels its owner in. Into an enemy: a jab of damage and the
 *       catch is hauled to the angler's feet. A miss reels back and gives part of the cooldown back</li>
 *   <li>ultimate 큰 그물: a weighted net is flung to where you look and slams down at once: everyone under it is hit
 *       hard and yanked into the air</li>
 * </ul>
 * Colour language: sea blue, white water, the pale line. The skills are drawn with the stage (display sprites:
 * {@link AnglerLooks}): the pack's harpoon on one taut white line, the pack's net flung open and slammed down in a wall
 * of white water. Particles are only spray.
 */
public final class Angler extends Ability {

    private static final int SEA = 0x3FA7D6, FOAM = 0xE8F8FF, DEEP = 0x1B4F6E;
    private static final NamespacedKey SWIM = new NamespacedKey("stsv", "ability_angler_swim");
    private static final NamespacedKey DASH = new NamespacedKey("stsv", "ability_angler_dash");

    private boolean wet;
    private long burstUntil = Long.MIN_VALUE;
    /** A cast in the air (one at a time). */
    private boolean casting;

    // ------------------------------------------------------------------------------------------
    // Passive: 물고기
    // ------------------------------------------------------------------------------------------

    @Override
    public void tick(long now) {
        Player me = ctx.player();
        boolean in = me.isInWater();
        if (in != wet) {
            wet = in;
            speed(SWIM, in ? p.num("swim_speed") / 100.0 : 0);
            if (in) {
                Fx.sound(me.getLocation(), Sound.ENTITY_DOLPHIN_SPLASH, 0.7f, 1.2f);
                ctx.cast(Limits.Tier.BASIC).play(Place.at(VfxWorld.v(me.getLocation()).up(0.6)), AnglerLooks.slap(ctx.spec().palette(), 1.4));
            } else burst();
        }
        if (in && now % 3 == 0) Fx.particle(me.getLocation().add(0, 0.4, 0), Particle.BUBBLE, 4, 0.3, 0.05);
        // in the water: a slow ring of sea motes round the angler, so everyone reads the fish's speed
        if (in && now % 4 == 0) {
            double a = now * 0.35;
            Fx.dust(me.getLocation().add(Math.cos(a) * 0.7, 0.9, Math.sin(a) * 0.7), FOAM, 0.8f, 1, 0);
        }
        if (burstUntil != Long.MIN_VALUE) {
            if (now >= burstUntil) {
                speed(DASH, 0);
                burstUntil = Long.MIN_VALUE;
            } else if (now % 2 == 0) {
                Location feet = me.getLocation().add(0, 0.15, 0);
                // drips off the heels and the body (the wake itself is the stage's aura)
                Fx.particle(feet, Particle.FALLING_WATER, 2, 0.2, 0);
                Fx.particle(me.getLocation().add(0, 1.2, 0), Particle.DRIPPING_WATER, 1, 0.25, 0);
            }
        }
    }

    /** Out of the water (or off the line): a short dash of speed. */
    private void burst() {
        Player me = ctx.player();
        burstUntil = ctx.now() + p.ticks("burst_seconds");
        speed(DASH, p.num("burst_speed") / 100.0);
        Fx.sound(me.getLocation(), Sound.ENTITY_FISH_SWIM, 0.8f, 1.4f);
        Fx.sound(me.getLocation(), Sound.ENTITY_PLAYER_SPLASH_HIGH_SPEED, 0.5f, 1.5f);
        Fx.particle(me.getLocation().add(0, 0.6, 0), Particle.SPLASH, 8, 0.3, 0.1);
        ctx.cast(Limits.Tier.ACTIVE).follow(() -> me.isValid() && ctx.now() < burstUntil ? Place.at(VfxWorld.v(me.getLocation())) : null,
                AnglerLooks.surge(ctx.spec().palette(), p.ticks("burst_seconds")));
    }

    private void speed(NamespacedKey key, double v) {
        Player me = ctx.player();
        for (Attribute a : key == SWIM ? new Attribute[]{Attribute.MOVEMENT_SPEED, Attribute.WATER_MOVEMENT_EFFICIENCY} : new Attribute[]{Attribute.MOVEMENT_SPEED}) {
            AttributeInstance in = me.getAttribute(a);
            if (in == null) continue;
            in.removeModifier(key);
            if (v != 0) in.addTransientModifier(new AttributeModifier(key, a == Attribute.MOVEMENT_SPEED ? v : Math.min(1, v),
                    a == Attribute.MOVEMENT_SPEED ? AttributeModifier.Operation.MULTIPLY_SCALAR_1 : AttributeModifier.Operation.ADD_NUMBER,
                    EquipmentSlotGroup.ANY));
        }
    }

    @Override
    public void end() {
        speed(SWIM, 0);
        speed(DASH, 0);
    }

    // ------------------------------------------------------------------------------------------
    // The rod
    // ------------------------------------------------------------------------------------------

    @Override
    public void swing() {
        Player me = ctx.player();
        // the thrust's wake: a spray of water off the harpoon's point
        Location tip = me.getEyeLocation().add(me.getEyeLocation().getDirection().multiply(2.4)).add(0, -0.3, 0);
        ToolsB.fade(tip, FOAM, SEA, 0.9f, 4, 0.12);
        Fx.particle(tip, Particle.SPLASH, 4, 0.1, 0.05);
        Fx.soundVaried(me.getLocation(), Sound.ITEM_SPEAR_WOOD_ATTACK, 0.6f, 1.15f);
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_FISHING_BOBBER_THROW, 0.25f, 1.6f);
    }

    @Override
    public void dealt(Hit hit) {
        if (!hit.basic()) return;
        Location at = Ctx.middle(hit.victim());
        Fx.particle(at, Particle.SPLASH, 14, 0.25, 0.15);
        Fx.particle(at, Particle.FALLING_WATER, 4, 0.25, 0);
        Fx.dust(at, SEA, 1.1f, 5, 0.2);
        Fx.soundVaried(at, Sound.ITEM_SPEAR_WOOD_HIT, 0.7f, 1.1f);
        Fx.soundVaried(at, Sound.ENTITY_FISHING_BOBBER_SPLASH, 0.35f, 1.5f);
        Fx.sound(at, "angler.hook", 0.45f, 1.35f);
        // a slap of water: white at the point, a small ring of spray spreading round the body
        ToolsB.fade(at, FOAM, DEEP, 1.2f, 6, 0.25);
    }

    /** The fishing line from the rod's tip to a point, for this tick of a reel: one taut white thread. */
    private void line(Cast cast, Location to) {
        V tip = VfxWorld.v(rodTip()), d = VfxWorld.v(to).sub(tip);
        if (d.len() > 0.3) cast.play(Place.look(tip, d), AnglerLooks.lineTaut(ctx.spec().palette(), d.len()));
    }

    private Location rodTip() {
        Player me = ctx.player();
        Location eye = me.getEyeLocation();
        Vector f = eye.getDirection();
        Vector right = new Vector(-f.getZ(), 0, f.getX());
        if (right.lengthSquared() < 1e-6) right = new Vector(1, 0, 0);
        return eye.clone().add(f.multiply(1.2)).add(right.normalize().multiply(0.35)).add(0, -0.2, 0);
    }

    // ------------------------------------------------------------------------------------------
    // Active: 갈고리
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        if (casting) return Result.fail("갈고리가 아직 날아가는 중");
        Player me = ctx.player();
        Location eye = me.getEyeLocation();
        Vector dir = eye.getDirection();
        casting = true;
        Fx.sound(eye, Sound.ENTITY_FISHING_BOBBER_THROW, 1f, 0.7f);
        Fx.sound(eye, Sound.ITEM_TRIDENT_THROW, 0.8f, 1.3f);
        Fx.sound(eye, "angler.cast", 0.9f, 1f);
        // the whip of the rod: a ring of spray off the tip; the harpoon out on its line (one thread growing with it)
        Cast fx = ctx.cast(Limits.Tier.ACTIVE);
        Palette pal = ctx.spec().palette();
        fx.play(Place.look(VfxWorld.v(rodTip()), VfxWorld.v(dir)), AnglerLooks.cast(pal));
        boolean[] caught = {false}, flying = {true};
        Location[] hook = {rodTip()};
        double speed = p.num("hook_speed");
        int life = (int) Math.ceil(p.num("hook_range") / speed) + 2;
        fx.follow(() -> {
            if (!flying[0] || !me.isValid()) return null;
            V tip = VfxWorld.v(rodTip()), d = VfxWorld.v(hook[0]).sub(tip);
            return Place.look(tip, d.len() < 0.2 ? VfxWorld.v(dir) : d);
        }, true, AnglerLooks.lineOut(pal, speed, life));
        ctx.projectile(rodTip(), dir).speed(speed).range(p.num("hook_range")).radius(0.45)
                .ride(fx, AnglerLooks.hook(pal, life))
                .trail(at -> hook[0] = at.clone())
                .onHit((t, at) -> {
                    caught[0] = true;
                    haul(t, fx, pal);
                })
                .onBlock(at -> {
                    caught[0] = true;
                    grapple(at, fx, pal);
                })
                .onEnd(at -> {
                    flying[0] = false;
                    if (caught[0]) return;
                    casting = false;
                    // a miss: the hook reels back, most of the wait is given back
                    Fx.sound(at, Sound.ENTITY_FISHING_BOBBER_RETRIEVE, 0.9f, 1.2f);
                    Fx.sound(rodTip(), "angler.reel", 0.6f, 1.3f);
                    Fx.particle(at, Particle.SPLASH, 8, 0.15, 0.05);
                    fx.play(Place.look(VfxWorld.v(at), VfxWorld.v(rodTip()).sub(VfxWorld.v(at))), AnglerLooks.cast(pal));
                    ctx.later(1, () -> ctx.cooldown(Math.min(ctx.cooldown(), p.ticks("miss_cooldown"))));
                })
                .launch();
        return Result.ok();
    }

    /** An enemy hooked: a jab, then hauled in to stop at the angler's feet. */
    private void haul(LivingEntity t, Cast fx, Palette pal) {
        Player me = ctx.player();
        Location at = Ctx.middle(t);
        ctx.damageShot(t, p.num("hook_damage"), Hit.Kind.ACTIVE);
        Fx.sound(at, Sound.ITEM_TRIDENT_HIT, 1f, 1.1f);
        Fx.sound(at, Sound.ENTITY_FISHING_BOBBER_SPLASH, 1f, 0.8f);
        Fx.sound(me.getLocation(), Sound.ENTITY_FISHING_BOBBER_RETRIEVE, 1f, 0.6f);
        Fx.sound(at, "angler.hook", 1f, 1f);
        Fx.sound(me.getLocation(), "angler.reel", 0.8f, 1f);
        // the bite: the harpoon's blow bursting out of the catch, white water spraying off it
        fx.play(Place.facing(VfxWorld.v(at), VfxWorld.v(rodTip()).sub(VfxWorld.v(at))), AnglerLooks.bite(pal, at.getY() - t.getLocation().getY(), ctx.now()));
        Fx.particle(at, Particle.SPLASH, 8, 0.3, 0.2);
        Fx.hitStop(ctx, t, 3, null);
        int max = p.ticks("pull_seconds");
        // the catch reeled in: the water split ahead of it, a wake behind
        boolean[] pulling = {true};
        fx.follow(() -> pulling[0] && t.isValid() && me.isValid() ? Place.look(VfxWorld.v(Ctx.middle(t)), VfxWorld.v(me.getLocation()).sub(VfxWorld.v(t.getLocation()))) : null,
                true, AnglerLooks.wake(pal, max));
        ctx.every(2, 1, (task, i) -> {
            if (!t.isValid() || !me.isValid() || i >= max || !ctx.isEnemy(t)) {
                task.cancel();
                return;
            }
            Vector f = me.getLocation().getDirection().setY(0);
            if (f.lengthSquared() < 1e-6) f = new Vector(0, 0, 1);
            Location stop = me.getLocation().add(f.normalize().multiply(p.num("pull_stop")));
            Vector d = stop.toVector().subtract(t.getLocation().toVector());
            double len = d.length();
            line(fx, Ctx.middle(t));
            if (len < 0.8) {
                task.cancel();
                return;
            }
            double sp = Math.min(len * 0.45, 1.5);
            t.setVelocity(d.normalize().multiply(sp).setY(Math.max(0.12, d.getY() * 0.3 + 0.1)));
            t.setFallDistance(0);
            Fx.particle(Ctx.middle(t), Particle.SPLASH, 3, 0.25, 0.05);
            if (i % 3 == 0) Fx.sound(me.getLocation(), Sound.ENTITY_FISHING_BOBBER_RETRIEVE, 0.5f, 1.4f + i * 0.04f);
        }).then(() -> {
            casting = false;
            pulling[0] = false;
            if (!t.isValid()) return;
            t.setVelocity(t.getVelocity().multiply(0.2));
            // landed at the angler's feet like a fish on the deck: a wet slap and a ring of water
            Fx.sound(t.getLocation(), Sound.ENTITY_COD_FLOP, 1f, 0.7f);
            Fx.sound(t.getLocation(), Sound.ENTITY_PLAYER_SPLASH, 0.6f, 1.2f);
            Fx.particle(t.getLocation().add(0, 0.3, 0), Particle.SPLASH, 6, 0.35, 0.1);
            fx.play(Place.at(VfxWorld.v(t.getLocation())), AnglerLooks.slap(pal, 1.6));
        });
    }

    /** A wall hooked: the barb bites, the line goes taut, the angler is reeled in. */
    private void grapple(Location anchor, Cast fx, Palette pal) {
        Player me = ctx.player();
        Fx.sound(anchor, Sound.ITEM_TRIDENT_HIT_GROUND, 1f, 1.2f);
        Fx.sound(anchor, Sound.BLOCK_CHAIN_PLACE, 0.8f, 1.4f);
        Fx.sound(anchor, "angler.hook", 0.9f, 1.25f);
        Fx.sound(me.getLocation(), "angler.reel", 0.8f, 1.15f);
        // the barb biting stone: sparks, the wall's own crumbs, a spray of sea-blue
        int max = p.ticks("pull_seconds");
        V in = VfxWorld.v(anchor).sub(VfxWorld.v(me.getEyeLocation()));
        Run lodged = fx.play(Place.look(VfxWorld.v(anchor), in), AnglerLooks.lodge(pal, max + 4, ctx.now()));
        org.bukkit.block.Block bit = anchor.clone().add(me.getEyeLocation().getDirection().multiply(0.3)).getBlock();
        if (!bit.isPassable()) anchor.getWorld().spawnParticle(Particle.BLOCK, anchor, 8, 0.15, 0.15, 0.15, 0.1, bit.getBlockData());
        Location from = me.getLocation();
        Location[] last = {from};
        // the reel's pull: the air split ahead of the angler, a wake of spray behind
        boolean[] pulling = {true};
        fx.follow(() -> pulling[0] && me.isValid() ? Place.look(VfxWorld.v(me.getLocation()).up(0.9), VfxWorld.v(anchor).sub(VfxWorld.v(me.getEyeLocation()))) : null,
                true, AnglerLooks.wake(pal, max));
        ctx.every(2, 1, (task, i) -> {
            if (!me.isValid() || i >= max) {
                task.cancel();
                return;
            }
            Vector d = anchor.toVector().subtract(me.getEyeLocation().toVector());
            line(fx, anchor);
            boolean stuck = i > 3 && me.getLocation().distanceSquared(last[0]) < 0.01;
            last[0] = me.getLocation();
            if (d.length() < 1.6 || stuck) {
                task.cancel();
                return;
            }
            double sp = Math.min(d.length() * 0.5, p.num("reel_speed"));
            ctx.dash(d.normalize().multiply(sp).add(new Vector(0, 0.08, 0)));
            if (i % 3 == 0) Fx.sound(me.getLocation(), Sound.ENTITY_FISHING_BOBBER_RETRIEVE, 0.6f, 1.2f + i * 0.05f);
        }).then(() -> {
            casting = false;
            pulling[0] = false;
            lodged.fade(2);
            if (!me.isValid()) return;
            // off the end of the line with a little hop over the lip, like a fish out of water
            ctx.dash(me.getVelocity().multiply(0.35).setY(0.42));
            Fx.sound(me.getLocation(), Sound.ENTITY_PLAYER_SPLASH, 0.6f, 1.6f);
            Fx.particle(me.getLocation().add(0, 0.8, 0), Particle.SPLASH, 8, 0.35, 0.15);
            fx.play(Place.at(VfxWorld.v(me.getLocation()).up(0.6)), AnglerLooks.slap(pal, 1.5));
            if (me.getLocation().distanceSquared(from) > 9) burst();
        });
    }

    // ------------------------------------------------------------------------------------------
    // Ultimate: 큰 그물
    // ------------------------------------------------------------------------------------------

    /** The ground where the owner looks (a wall or the floor), within range. */
    private Location aim(double range) {
        Player me = ctx.player();
        Location eye = me.getEyeLocation();
        RayTraceResult r = ctx.world().rayTraceBlocks(eye, eye.getDirection(), range, FluidCollisionMode.NEVER, true);
        Location at = r != null ? r.getHitPosition().toLocation(ctx.world()).subtract(eye.getDirection().multiply(0.4))
                : eye.clone().add(eye.getDirection().multiply(range));
        Location ground = ctx.standAt(at);
        for (int dy = 0; ground == null && dy < 12; dy += 2) ground = ctx.standAt(at.clone().subtract(0, dy, 0));
        return ground;
    }

    @Override
    public Result ultimate() {
        Location c = aim(p.num("net_range"));
        if (c == null || !ctx.host().inArena(c)) return Result.fail("그물을 던질 곳이 없음");
        double r = p.num("net_radius");
        int fly = 4;
        Location from = rodTip();
        Fx.sound(from, Sound.ENTITY_FISHING_BOBBER_THROW, 1.3f, 0.5f);
        Fx.sound(from, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1f, 0.5f);
        Fx.sound(from, "angler.cast", 1.2f, 0.7f);
        // the net in flight: a quick flat throw that opens as it goes, no warning on the ground (one timeline: it lies where it lands)
        Cast fx = ctx.cast(Limits.Tier.ULTIMATE);
        Palette pal = ctx.spec().palette();
        fx.play(Place.at(VfxWorld.v(from)), AnglerLooks.net(pal, VfxWorld.v(c).sub(VfxWorld.v(from)), r, fly));
        ctx.later(fly, () -> land(c, r, fx, pal));
        return Result.ok();
    }

    /** The net slams down: one heavy hit and everyone under it is yanked up out of the water. */
    private void land(Location c, double r, Cast fx, Palette pal) {
        Fx.sound(c, Sound.ENTITY_FISHING_BOBBER_SPLASH, 1.5f, 0.5f);
        Fx.sound(c, Sound.BLOCK_COBWEB_PLACE, 1.5f, 0.6f);
        Fx.sound(c, Sound.BLOCK_CHAIN_FALL, 1.2f, 0.7f);
        Fx.sound(c, "angler.net", 1.6f, 1f);
        // the slam: a wave of water racing out from under the net, the spray thrown up raining back down
        fx.play(Place.at(VfxWorld.v(c)), AnglerLooks.netLand(pal, r));
        Fx.shakeAround(c, r + 3, ctx.others());
        for (LivingEntity t : ctx.enemiesIn(Shape.circle(r), c)) {
            ctx.damage(t, p.num("net_damage"), Hit.Kind.ULTIMATE);
            ctx.knockUp(t, p.num("net_lift"), p.ticks("net_seconds"));
            Fx.particle(Ctx.middle(t), Particle.ITEM_COBWEB, 6, 0.35, 0.05);
            fx.play(Place.at(VfxWorld.v(Ctx.middle(t))), Sprite.delayed(AnglerLooks.yank(pal), 1));
        }
    }
}
