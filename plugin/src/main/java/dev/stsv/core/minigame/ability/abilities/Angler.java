package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * 낚시꾼 (angler): a harpoon rod; whatever the line touches comes to you, or you go to it.
 * <ul>
 *   <li>passive 물고기: much faster in water; coming out of it (or off the end of the line) gives a short burst of speed</li>
 *   <li>active 갈고리: a barbed hook on a line. Into a wall: it reels its owner in. Into an enemy: a jab of damage and the
 *       catch is hauled to the angler's feet. A miss reels back and gives part of the cooldown back</li>
 *   <li>ultimate 큰 그물: a weighted net is flung in an arc to where you look (its landing ring warned on the ground);
 *       everyone under it is tangled (rooted) and hurt</li>
 * </ul>
 * Colour language: sea blue, white water, the pale line.
 */
public final class Angler extends Ability {

    private static final int SEA = 0x3FA7D6, FOAM = 0xE8F8FF, LINE = 0xD8E4EA, DEEP = 0x1B4F6E;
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
            if (in) Fx.sound(me.getLocation(), Sound.ENTITY_DOLPHIN_SPLASH, 0.7f, 1.2f);
            else burst();
        }
        if (in && now % 3 == 0) Fx.particle(me.getLocation().add(0, 0.4, 0), Particle.BUBBLE, 4, 0.3, 0.05);
        if (burstUntil != Long.MIN_VALUE) {
            if (now >= burstUntil) {
                speed(DASH, 0);
                burstUntil = Long.MIN_VALUE;
            } else if (now % 2 == 0) {
                Location feet = me.getLocation().add(0, 0.15, 0);
                Fx.particle(feet, Particle.FALLING_WATER, 2, 0.2, 0);
                Fx.dust(feet, FOAM, 0.8f, 1, 0.15);
            }
        }
    }

    /** Out of the water (or off the line): a short dash of speed. */
    private void burst() {
        Player me = ctx.player();
        burstUntil = ctx.now() + p.ticks("burst_seconds");
        speed(DASH, p.num("burst_speed") / 100.0);
        Fx.sound(me.getLocation(), Sound.ENTITY_FISH_SWIM, 0.8f, 1.4f);
        Fx.particle(me.getLocation().add(0, 0.6, 0), Particle.SPLASH, 16, 0.3, 0.1);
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
        Fx.slash(me, SEA, 2.2, false);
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
    }

    /** The fishing line from the rod's tip to a point: a pale line sagging a little in the middle. */
    private void line(Location tip, Location to) {
        Vector d = to.toVector().subtract(tip.toVector());
        double len = d.length();
        if (len < 0.3) return;
        int n = (int) Math.min(48, len / 0.4);
        for (int i = 1; i < n; i++) {
            double t = (double) i / n;
            Location at = tip.clone().add(d.clone().multiply(t)).add(0, -Math.sin(Math.PI * t) * Math.min(1.2, len * 0.06), 0);
            Fx.dust(at, LINE, 0.45f, 1, 0);
        }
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
        boolean[] caught = {false};
        ctx.projectile(rodTip(), dir).speed(p.num("hook_speed")).range(p.num("hook_range")).radius(0.45)
                .look(at -> {
                    ItemDisplay hook = ctx.sprite(at, null, Material.TRIPWIRE_HOOK, 0.75f, Display.Billboard.FIXED, true);
                    hook.setTransformation(new Transformation(new Vector3f(), new Quaternionf().rotateX((float) Math.PI / 2), new Vector3f(0.75f),
                            new Quaternionf()));
                    return hook;
                }).spin(40)
                .trail(at -> {
                    line(rodTip(), at);
                    Fx.dust(at, SEA, 0.9f, 1, 0.03);
                })
                .onHit((t, at) -> {
                    caught[0] = true;
                    haul(t);
                })
                .onBlock(at -> {
                    caught[0] = true;
                    grapple(at);
                })
                .onEnd(at -> {
                    if (caught[0]) return;
                    casting = false;
                    // a miss: the hook reels back, most of the wait is given back
                    Fx.sound(at, Sound.ENTITY_FISHING_BOBBER_RETRIEVE, 0.9f, 1.2f);
                    ctx.later(1, () -> ctx.cooldown(Math.min(ctx.cooldown(), p.ticks("miss_cooldown"))));
                })
                .launch();
        return Result.ok();
    }

    /** An enemy hooked: a jab, then hauled in to stop at the angler's feet. */
    private void haul(LivingEntity t) {
        Player me = ctx.player();
        Location at = Ctx.middle(t);
        ctx.damageShot(t, p.num("hook_damage"), Hit.Kind.ACTIVE);
        Fx.sound(at, Sound.ITEM_TRIDENT_HIT, 1f, 1.1f);
        Fx.sound(at, Sound.ENTITY_FISHING_BOBBER_SPLASH, 1f, 0.8f);
        Fx.sound(me.getLocation(), Sound.ENTITY_FISHING_BOBBER_RETRIEVE, 1f, 0.6f);
        Fx.particle(at, Particle.SPLASH, 30, 0.3, 0.2);
        Fx.particle(at, Particle.FLASH, 1, 0, 0, SEA);
        Fx.dust(at, DEEP, 1.4f, 8, 0.3);
        Fx.hitStop(ctx, t, 2, null);
        int max = p.ticks("pull_seconds");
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
            line(rodTip(), Ctx.middle(t));
            if (len < 0.8) {
                task.cancel();
                return;
            }
            double sp = Math.min(len * 0.45, 1.5);
            t.setVelocity(d.normalize().multiply(sp).setY(Math.max(0.12, d.getY() * 0.3 + 0.1)));
            t.setFallDistance(0);
            Fx.particle(Ctx.middle(t), Particle.SPLASH, 6, 0.25, 0.05);
            if (i % 3 == 0) Fx.sound(me.getLocation(), Sound.ENTITY_FISHING_BOBBER_RETRIEVE, 0.5f, 1.4f + i * 0.04f);
        }).then(() -> {
            casting = false;
            if (t.isValid()) t.setVelocity(t.getVelocity().multiply(0.2));
        });
    }

    /** A wall hooked: the barb bites, the line goes taut, the angler is reeled in. */
    private void grapple(Location anchor) {
        Player me = ctx.player();
        Fx.sound(anchor, Sound.ITEM_TRIDENT_HIT_GROUND, 1f, 1.2f);
        Fx.sound(anchor, Sound.BLOCK_CHAIN_PLACE, 0.8f, 1.4f);
        Fx.particle(anchor, Particle.CRIT, 10, 0.1, 0.2);
        ItemDisplay hook = ctx.track(ctx.sprite(anchor, null, Material.TRIPWIRE_HOOK, 0.75f, Display.Billboard.FIXED, true), p.ticks("pull_seconds") + 4);
        Location from = me.getLocation();
        Location[] last = {from};
        int max = p.ticks("pull_seconds");
        ctx.every(2, 1, (task, i) -> {
            if (!me.isValid() || i >= max) {
                task.cancel();
                return;
            }
            Vector d = anchor.toVector().subtract(me.getEyeLocation().toVector());
            line(rodTip(), anchor);
            boolean stuck = i > 3 && me.getLocation().distanceSquared(last[0]) < 0.01;
            last[0] = me.getLocation();
            if (d.length() < 1.6 || stuck) {
                task.cancel();
                return;
            }
            double sp = Math.min(d.length() * 0.5, p.num("reel_speed"));
            ctx.dash(d.normalize().multiply(sp).add(new Vector(0, 0.08, 0)));
            if (i % 2 == 0) Fx.dust(me.getLocation().add(0, 1, 0), FOAM, 0.9f, 2, 0.2);
            if (i % 3 == 0) Fx.sound(me.getLocation(), Sound.ENTITY_FISHING_BOBBER_RETRIEVE, 0.6f, 1.2f + i * 0.05f);
        }).then(() -> {
            casting = false;
            if (hook.isValid()) hook.remove();
            if (!me.isValid()) return;
            // off the end of the line with a little hop over the lip, like a fish out of water
            ctx.dash(me.getVelocity().multiply(0.35).setY(0.42));
            Fx.sound(me.getLocation(), Sound.ENTITY_PLAYER_SPLASH, 0.6f, 1.6f);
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
        Player me = ctx.player();
        Location c = aim(p.num("net_range"));
        if (c == null || !ctx.host().inArena(c)) return Result.fail("그물을 던질 곳이 없음");
        double r = p.num("net_radius");
        int warn = p.ticks("net_warning");
        Location from = rodTip();
        Fx.sound(from, Sound.ENTITY_FISHING_BOBBER_THROW, 1.3f, 0.5f);
        Fx.sound(from, Sound.ITEM_ARMOR_EQUIP_LEATHER, 1f, 0.6f);
        Fx.sound(from, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1f, 0.5f);
        // the net in flight: a bundle that opens as it arcs over, landing as the warning fills
        ItemDisplay net = ctx.track(ctx.sprite(from, null, Material.COBWEB, 0.6f, Display.Billboard.FIXED, true), warn + 4);
        ctx.repeat(warn, 1, (task, i) -> {
            double t = (i + 1.0) / warn;
            Location at = from.clone().add(c.clone().add(0, 0.2, 0).toVector().subtract(from.toVector()).multiply(t))
                    .add(0, Math.sin(Math.PI * t) * (2.5 + from.distance(c) * 0.15), 0);
            if (net.isValid()) {
                net.teleport(at);
                float s = (float) (0.6 + (r * 2 - 0.6) * t * t);
                Quaternionf rot = new Quaternionf(Fx.flat()).rotateZ(i * 0.35f);
                net.setInterpolationDelay(0);
                net.setInterpolationDuration(1);
                net.setTransformation(new Transformation(new Vector3f(), rot, new Vector3f(s), new Quaternionf()));
            }
            Fx.dust(at, LINE, 0.8f, 3, 0.4 * t * r);
        });
        ctx.telegraph(Shape.circle(r), c, warn).then(() -> land(c, r));
        return Result.ok();
    }

    private void land(Location c, double r) {
        int hold = p.ticks("net_seconds");
        Fx.sound(c, Sound.ENTITY_FISHING_BOBBER_SPLASH, 1.5f, 0.5f);
        Fx.sound(c, Sound.BLOCK_COBWEB_PLACE, 1.5f, 0.6f);
        Fx.sound(c, Sound.BLOCK_CHAIN_FALL, 1.2f, 0.7f);
        Fx.particle(c.clone().add(0, 0.3, 0), Particle.SPLASH, 80, r * 0.5, 0.3);
        Fx.shockwave(c, r, SEA);
        Fx.shakeAround(c, r + 3, ctx.audience());
        // the net lies over the ground, weighted at its rim by lead sinkers, and wraps everyone it caught
        ItemDisplay web = ctx.track(ctx.sprite(c.clone().add(0, 0.12, 0), null, Material.COBWEB, (float) r * 2, Display.Billboard.FIXED, true), hold + 10);
        web.setTransformation(new Transformation(new Vector3f(), Fx.flat(), new Vector3f((float) r * 2), new Quaternionf()));
        List<BlockDisplay> sinkers = new ArrayList<>();
        for (int k = 0; k < 8; k++) {
            double a = Math.PI * 2 * k / 8;
            Location s = c.clone().add(Math.cos(a) * r * 0.92, 0.15, Math.sin(a) * r * 0.92);
            sinkers.add(ctx.track(ctx.block(s, Material.GRAY_CONCRETE.createBlockData(), 0.3f, false), hold + 10));
        }
        for (LivingEntity t : ctx.enemiesIn(Shape.circle(r), c)) {
            ctx.damage(t, p.num("net_damage"), Hit.Kind.ULTIMATE);
            int got = ctx.root(t, hold);
            Fx.particle(Ctx.middle(t), Particle.ITEM_COBWEB, 20, 0.35, 0.05);
            Fx.hitStop(ctx, t, 2, new Vector(0, -0.3, 0));
            if (got <= 0) continue;
            BlockDisplay wrap = ctx.track(ctx.block(Ctx.middle(t), Material.COBWEB.createBlockData(), 1.5f, false), got);
            ctx.repeat(got, 2, (task, i) -> {
                if (!t.isValid() || !wrap.isValid()) {
                    task.cancel();
                    return;
                }
                wrap.teleport(t.getLocation().add(0, 0.95, 0));
                if (i % 4 == 0) Fx.particle(t.getLocation().add(0, 0.4, 0), Particle.DRIPPING_WATER, 2, 0.3, 0);
            });
        }
        ctx.later(hold, () -> {
            Fx.sound(c, Sound.BLOCK_COBWEB_BREAK, 1.2f, 0.8f);
            Fx.particle(c.clone().add(0, 0.3, 0), Particle.ITEM_COBWEB, 30, r * 0.4, 0.05);
            if (web.isValid()) Fx.grow(web, new Vector3f(), 0.01f, 8);
            for (BlockDisplay s : sinkers) if (s.isValid()) s.remove();
        });
    }
}
