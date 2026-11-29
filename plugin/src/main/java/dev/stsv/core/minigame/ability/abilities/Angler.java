package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Models;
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
    private static final String RIPPLE = "ability_fx_angler_ripple";
    /** The net model's drawn radius in blocks at display scale 1 (models/ability_weapons_b.py: 30 drawn, k 0.5). */
    private static final double NET = 30.0 / 32.0;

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
                ToolsB.ringModel(ctx, me.getLocation().add(0, 0.6, 0), RIPPLE, Material.LIGHT_BLUE_STAINED_GLASS_PANE, 0.3, 1.4, 6, 12);
            } else burst();
        }
        if (in && now % 3 == 0) Fx.particle(me.getLocation().add(0, 0.4, 0), Particle.BUBBLE, 4, 0.3, 0.05);
        // in the water: a slow ring of sea motes round the angler, so everyone reads the fish's speed
        if (in && now % 4 == 0) {
            double a = now * 0.35;
            ToolsB.fade(me.getLocation().add(Math.cos(a) * 0.7, 0.9, Math.sin(a) * 0.7), SEA, FOAM, 0.8f, 1, 0.02);
        }
        if (burstUntil != Long.MIN_VALUE) {
            if (now >= burstUntil) {
                speed(DASH, 0);
                burstUntil = Long.MIN_VALUE;
            } else if (now % 2 == 0) {
                Location feet = me.getLocation().add(0, 0.15, 0);
                Fx.particle(feet, Particle.FALLING_WATER, 2, 0.2, 0);
                Fx.dust(feet, FOAM, 0.8f, 1, 0.15);
                // the burst's wake: foam fading to deep blue behind the heels, drips off the body
                ToolsB.fade(feet.clone().subtract(me.getLocation().getDirection().setY(0).multiply(0.4)), FOAM, DEEP, 1.1f, 2, 0.12);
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
        Fx.particle(me.getLocation().add(0, 0.6, 0), Particle.SPLASH, 16, 0.3, 0.1);
        ToolsB.shock(ctx, me.getLocation().add(0, 0.1, 0), 0.3, 1.4, 4, FOAM, SEA, 1.0f);
        ToolsB.aura(ctx, me, SEA, FOAM, p.ticks("burst_seconds"));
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
        ToolsB.shock(ctx, at, 0.2, 0.9, 3, FOAM, SEA, 0.8f);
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
        Fx.sound(eye, "angler.cast", 0.9f, 1f);
        // the whip of the rod: a spray off the tip as the line pays out
        ToolsB.fade(rodTip(), FOAM, SEA, 1.1f, 6, 0.15);
        boolean[] caught = {false};
        ctx.projectile(rodTip(), dir).speed(p.num("hook_speed")).range(p.num("hook_range")).radius(0.45)
                .look(at -> {
                    ItemDisplay hook = Models.show(ctx, at, "ability_fx_angler_harpoon", Material.TRIPWIRE_HOOK, 0.85f);
                    hook.setTeleportDuration(1);
                    return hook;
                })
                .trail(at -> {
                    line(rodTip(), at);
                    Fx.dust(at, SEA, 0.9f, 1, 0.03);
                    // a glint at the point and a thin wake of spray behind it
                    ToolsB.fade(at.clone().subtract(at.getDirection().multiply(0.6)), FOAM, SEA, 0.7f, 2, 0.04);
                    if (ctx.now() % 2 == 0) Fx.particle(at, Particle.FALLING_WATER, 1, 0.05, 0);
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
                    Fx.sound(rodTip(), "angler.reel", 0.6f, 1.3f);
                    Fx.particle(at, Particle.SPLASH, 8, 0.15, 0.05);
                    ToolsB.fade(at, LINE, DEEP, 0.8f, 4, 0.15);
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
        Fx.sound(at, "angler.hook", 1f, 1f);
        Fx.sound(me.getLocation(), "angler.reel", 0.8f, 1f);
        // the bite in layers: a sea-blue flash, the spray bursting, a ring of white water, then drips off the catch
        Fx.particle(at, Particle.FLASH, 1, 0, 0, SEA);
        Fx.particle(at, Particle.SPLASH, 30, 0.3, 0.2);
        Fx.dust(at, DEEP, 1.4f, 8, 0.3);
        Fx.particle(at, Particle.CRIT, 8, 0.2, 0.3);
        ctx.later(1, () -> ToolsB.shock(ctx, at, 0.3, 1.6, 4, FOAM, SEA, 1.2f));
        ctx.later(2, () -> ToolsB.fade(at, FOAM, DEEP, 1.3f, 10, 0.4));
        ToolsB.motes(ctx, at, SEA, FOAM, 0.4, 20);
        Fx.hitStop(ctx, t, 3, null);
        Fx.shake(me);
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
            ToolsB.fade(Ctx.middle(t), FOAM, SEA, 1.0f, 2, 0.25);
            if (i % 3 == 0) Fx.sound(me.getLocation(), Sound.ENTITY_FISHING_BOBBER_RETRIEVE, 0.5f, 1.4f + i * 0.04f);
        }).then(() -> {
            casting = false;
            if (!t.isValid()) return;
            t.setVelocity(t.getVelocity().multiply(0.2));
            // landed at the angler's feet like a fish on the deck: a wet slap and a ring of water
            Fx.sound(t.getLocation(), Sound.ENTITY_COD_FLOP, 1f, 0.7f);
            Fx.sound(t.getLocation(), Sound.ENTITY_PLAYER_SPLASH, 0.6f, 1.2f);
            Fx.particle(t.getLocation().add(0, 0.3, 0), Particle.SPLASH, 16, 0.35, 0.1);
            ToolsB.ringModel(ctx, t.getLocation().add(0, 0.08, 0), RIPPLE, Material.LIGHT_BLUE_STAINED_GLASS_PANE, 0.3, 1.3, 5, 10);
        });
    }

    /** A wall hooked: the barb bites, the line goes taut, the angler is reeled in. */
    private void grapple(Location anchor) {
        Player me = ctx.player();
        Fx.sound(anchor, Sound.ITEM_TRIDENT_HIT_GROUND, 1f, 1.2f);
        Fx.sound(anchor, Sound.BLOCK_CHAIN_PLACE, 0.8f, 1.4f);
        Fx.sound(anchor, "angler.hook", 0.9f, 1.25f);
        Fx.sound(me.getLocation(), "angler.reel", 0.8f, 1.15f);
        // the barb biting stone: sparks, the wall's own crumbs, a spray of sea-blue
        Fx.particle(anchor, Particle.CRIT, 10, 0.1, 0.2);
        Fx.particle(anchor, Particle.ELECTRIC_SPARK, 6, 0.1, 0.1);
        org.bukkit.block.Block bit = anchor.clone().add(me.getEyeLocation().getDirection().multiply(0.3)).getBlock();
        if (!bit.isPassable()) anchor.getWorld().spawnParticle(Particle.BLOCK, anchor, 14, 0.15, 0.15, 0.15, 0.1, bit.getBlockData());
        ToolsB.fade(anchor, FOAM, SEA, 1f, 6, 0.15);
        Location lodged = anchor.clone();
        lodged.setDirection(anchor.toVector().subtract(me.getEyeLocation().toVector()));
        ItemDisplay hook = ctx.track(Models.show(ctx, lodged, "ability_fx_angler_harpoon", Material.TRIPWIRE_HOOK, 0.85f), p.ticks("pull_seconds") + 4);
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
            // the reel's pull: a wake of spray streaming off the angler, the line twanging bright
            ToolsB.fade(me.getLocation().add(0, 0.8, 0).subtract(d.clone().normalize().multiply(0.5)), FOAM, DEEP, 1.1f, 2, 0.15);
            if (i % 3 == 0) Fx.sound(me.getLocation(), Sound.ENTITY_FISHING_BOBBER_RETRIEVE, 0.6f, 1.2f + i * 0.05f);
        }).then(() -> {
            casting = false;
            if (hook.isValid()) hook.remove();
            if (!me.isValid()) return;
            // off the end of the line with a little hop over the lip, like a fish out of water
            ctx.dash(me.getVelocity().multiply(0.35).setY(0.42));
            Fx.sound(me.getLocation(), Sound.ENTITY_PLAYER_SPLASH, 0.6f, 1.6f);
            Fx.particle(me.getLocation().add(0, 0.8, 0), Particle.SPLASH, 18, 0.35, 0.15);
            ToolsB.shock(ctx, me.getLocation().add(0, 0.6, 0), 0.3, 1.5, 4, FOAM, SEA, 1f);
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
        Fx.sound(from, "angler.cast", 1.2f, 0.7f);
        ToolsB.fade(from, FOAM, SEA, 1.3f, 12, 0.3);
        // the net in flight: a bundle that opens as it arcs over, landing as the warning fills
        ItemDisplay net = ctx.track(Models.show(ctx, from, "ability_fx_angler_net", Material.COBWEB, 0.1f), warn + 4);
        ctx.repeat(warn, 1, (task, i) -> {
            double t = (i + 1.0) / warn;
            Location at = from.clone().add(c.clone().add(0, 0.2, 0).toVector().subtract(from.toVector()).multiply(t))
                    .add(0, Math.sin(Math.PI * t) * (2.5 + from.distance(c) * 0.15), 0);
            at.setPitch(0);
            if (net.isValid()) {
                net.teleport(at);
                float s = (float) ((0.15 + (r - 0.15) * t * t) / NET);
                Quaternionf rot = new Quaternionf().rotateY(i * 0.35f).rotateX((float) (0.9 * (1 - t)));
                net.setInterpolationDelay(0);
                net.setInterpolationDuration(1);
                net.setTransformation(new Transformation(new Vector3f(), rot, new Vector3f(s), new Quaternionf()));
            }
            Fx.dust(at, LINE, 0.8f, 3, 0.4 * t * r);
            if (i % 2 == 0) Fx.particle(at, Particle.FALLING_WATER, 3, 0.4 * t * r, 0);
        });
        // the ground under it darkens as the shadow of the net grows
        ctx.repeat(Math.max(1, warn / 3), 3, (task, i) -> ToolsB.fade(c.clone().add(0, 0.15, 0), DEEP, SEA, 1.4f, 6, r * 0.45));
        ctx.telegraph(Shape.circle(r), c, warn).then(() -> land(c, r));
        return Result.ok();
    }

    private void land(Location c, double r) {
        int hold = p.ticks("net_seconds");
        Fx.sound(c, Sound.ENTITY_FISHING_BOBBER_SPLASH, 1.5f, 0.5f);
        Fx.sound(c, Sound.BLOCK_COBWEB_PLACE, 1.5f, 0.6f);
        Fx.sound(c, Sound.BLOCK_CHAIN_FALL, 1.2f, 0.7f);
        Fx.sound(c, "angler.net", 1.6f, 1f);
        Fx.sound(c, Sound.AMBIENT_UNDERWATER_ENTER, 0.9f, 1.3f);
        // the landing in layers: a sea-blue flash for everyone under it, the splash, two rings of water spreading out,
        // the floor's crumbs kicked up, then the ground stays wet a while
        ToolsB.flash(ctx, c, r + 4, SEA);
        Fx.particle(c.clone().add(0, 0.3, 0), Particle.SPLASH, 80, r * 0.5, 0.3);
        Fx.shockwave(c, r, SEA);
        ToolsB.ringModel(ctx, c.clone().add(0, 0.1, 0), RIPPLE, Material.LIGHT_BLUE_STAINED_GLASS_PANE, r * 0.4, r * 1.35, 7, 14);
        ctx.later(2, () -> ToolsB.shock(ctx, c.clone().add(0, 0.2, 0), r * 0.6, r * 1.5, 6, FOAM, DEEP, 1.4f));
        ToolsB.crack(c, 30, r * 0.5);
        ToolsB.chunks(ctx, c, null, 5, 0.3, 16);
        Fx.shakeAround(c, r + 3, ctx.audience());
        ctx.repeat(Math.max(1, hold / 5), 5, (task, i) -> {
            Fx.particle(c.clone().add(0, 0.2, 0), Particle.DRIPPING_WATER, 4, r * 0.5, 0);
            ToolsB.fade(c.clone().add(0, 0.25, 0), SEA, DEEP, 1f, 3, r * 0.5);
        });
        // the net lies over the ground, weighted at its rim by lead sinkers, and wraps everyone it caught
        Location lay = c.clone().add(0, 0.06, 0);
        lay.setYaw(0);
        lay.setPitch(0);
        ItemDisplay web = ctx.track(Models.show(ctx, lay, "ability_fx_angler_net", Material.COBWEB, (float) (r * 1.25 / NET)), hold + 10);
        ctx.later(1, () -> Models.pose(web, new Vector3f(), new Quaternionf().rotateY(0.3f), (float) (r / NET), 3));
        for (LivingEntity t : ctx.enemiesIn(Shape.circle(r), c)) {
            ctx.damage(t, p.num("net_damage"), Hit.Kind.ULTIMATE);
            int got = ctx.root(t, hold);
            Fx.particle(Ctx.middle(t), Particle.ITEM_COBWEB, 20, 0.35, 0.05);
            ToolsB.fade(Ctx.middle(t), FOAM, DEEP, 1.3f, 8, 0.35);
            Fx.hitStop(ctx, t, 4, new Vector(0, -0.3, 0));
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
            Fx.sound(c, Sound.ENTITY_FISHING_BOBBER_RETRIEVE, 1f, 0.8f);
            if (web.isValid()) Fx.grow(web, new Vector3f(), 0.01f, 8);
            ToolsB.fade(c.clone().add(0, 0.3, 0), LINE, SEA, 1f, 12, r * 0.4);
        });
    }
}
