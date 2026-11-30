package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Models;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import dev.stsv.core.minigame.ability.kit.Vfx;
import dev.stsv.core.minigame.ability.kit.Vfx.Kind;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.Sink;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.VfxWorld;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 불사조 (phoenix): a spear with a crest of red feathers; its holder does not stay dead.
 * <ul>
 *   <li>passive 부활: once a match, the blow that would end them burns them to a heap of embers instead; a heartbeat,
 *       then they rise out of it in a burst of flame with half their health (nothing can touch them, they can do nothing
 *       meanwhile, and nobody is credited with a kill)</li>
 *   <li>active 불꽃 날개: wings of fire open on their back and they glide forward low and fast, striking whoever is in the
 *       way and leaving a strip of burning ground</li>
 *   <li>ultimate 불사조 변신: great flapping wings and a tail of flame; they fly for a few seconds and fire bursts on
 *       the ground under them every half second (no warning: the streak of fire lands at once), then sail slowly down</li>
 * </ul>
 * Colour language: coral flame, a gold-white heart, ash grey. While the rebirth is still to come, embers drift up off
 * their shoulders (ash once it is spent). Its own sounds: phoenix.cry, .wings, .rebirth, .blast.
 */
public final class Phoenix extends Ability {

    private static final int FLAME = 0xFF8A65, HEART = 0xFFE7A1, ASH = 0x4A4241;
    private static final NamespacedKey GLIDE = new NamespacedKey("stsv", "ability_phoenix_glide");

    /** The phoenix form: two wings and a tail, posed round a body every tick. */
    private final class Form {
        final ItemDisplay left, right, tail;
        final float scale;

        Form(Location at, float scale) {
            this.scale = scale;
            left = Models.show(ctx, at, "ability_fx_phoenix_wing_l", Material.ORANGE_STAINED_GLASS, 0.01f);
            right = Models.show(ctx, at, "ability_fx_phoenix_wing_r", Material.ORANGE_STAINED_GLASS, 0.01f);
            tail = Models.show(ctx, at, "ability_fx_phoenix_tail", Material.ORANGE_STAINED_GLASS, 0.01f);
        }

        /** Around a body at feet, facing yaw; flap: how far the wings are raised (radians); ease: ticks. */
        void place(Location feet, float yaw, double flap, int ease) {
            Location at = feet.clone();
            at.setYaw(yaw);
            at.setPitch(0);
            Vector3f back = new Vector3f(0, 1.35f, -0.3f);
            for (ItemDisplay d : List.of(left, right, tail)) Models.glide(d, at, 1);
            Models.pose(left, back, new Quaternionf().rotateZ((float) -flap), scale, ease);
            Models.pose(right, back, new Quaternionf().rotateZ((float) flap), scale, ease);
            Models.pose(tail, new Vector3f(0, 1.0f, -0.35f), new Quaternionf().rotateX((float) (0.25 + 0.1 * flap)), scale, ease);
        }

        /** Folds away into sparks. */
        void fade() {
            for (ItemDisplay d : new ItemDisplay[]{left, right, tail}) {
                if (!d.isValid()) continue;
                Models.pose(d, new Vector3f(0, 1.3f, -0.3f), new Quaternionf(), 0.01f, 6);
                Fx.particle(d.getLocation().add(0, 1.4, 0), Particle.FLAME, 10, 0.6, 0.03);
            }
            ctx.later(7, () -> List.of(left, right, tail).forEach(ItemDisplay::remove));
        }
    }

    private boolean reborn, flying;
    private long ashUntil = Long.MIN_VALUE, flyStart, flyUntil, glideUntil = Long.MIN_VALUE;
    private Location ashAt;
    private double ceiling;
    private Form form;
    private Sink flight;
    private ToolsE fx;

    private ToolsE fx() {
        if (fx == null) fx = new ToolsE(ctx);
        return fx;
    }

    private boolean ashes() {
        return ctx.now() < ashUntil;
    }

    // ------------------------------------------------------------------------------------------
    // The spear
    // ------------------------------------------------------------------------------------------

    @Override
    public void swing() {
        Player me = ctx.player();
        Location eye = me.getEyeLocation().add(0, -0.3, 0);
        Location tip = eye.clone().add(eye.getDirection().multiply(3.4));
        // the thrust's heat: a flare at the point, a wisp of it fading coral to ash
        Fx.particle(tip, Particle.SMALL_FLAME, 3, 0.05, 0.03);
        ToolsE.fade(eye.clone().add(eye.getDirection().multiply(2.2)), HEART, ASH, 0.8f, 3, 0.15);
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.4f, 0.85f);
        Fx.sound(me.getLocation(), Sound.ITEM_FIRECHARGE_USE, 0.2f, 1.6f);
    }

    @Override
    public void dealt(Hit hit) {
        if (!hit.basic()) return;
        Location at = Ctx.middle(hit.victim());
        Fx.particle(at, Particle.FLASH, 1, 0, 0, FLAME);
        Fx.particle(at, Particle.FLAME, 7, 0.15, 0.06);
        Fx.particle(at, Particle.LAVA, 1, 0.1, 0);
        Fx.dust(at, HEART, 0.9f, 3, 0.2);
        ctx.later(2, () -> ToolsE.fade(at, FLAME, ASH, 1f, 5, 0.3));
        Fx.sound(at, Sound.ITEM_TRIDENT_HIT, 0.6f, 1.2f);
        Fx.sound(at, Sound.ITEM_FIRECHARGE_USE, 0.35f, 1.5f);
        Fx.sound(at, "phoenix.blast", 0.3f, 1.7f);
    }

    // ------------------------------------------------------------------------------------------
    // 부활
    // ------------------------------------------------------------------------------------------

    @Override
    public void beforeTake(Hit hit) {
        if (ashes()) {
            hit.cancel();
            return;
        }
        if (!reborn && hit.amount() >= ctx.player().getHealth()) {
            hit.cancel();
            toAshes();
        }
    }

    @Override
    public void beforeDeal(Hit hit) {
        if (ashes()) hit.cancel();
    }

    private void toAshes() {
        Player me = ctx.player();
        reborn = true;
        int ticks = p.ticks("revive_delay");
        ashUntil = ctx.now() + ticks;
        if (flying) land();
        ashAt = me.getLocation();
        me.setFireTicks(0);
        me.setVelocity(new Vector());
        ctx.status().cleanse(me);
        for (Player o : ctx.audience()) if (!o.equals(me)) ctx.hideFrom(o, me, ticks);
        Location at = ashAt.clone();
        Fx.sound(at, Sound.ENTITY_BLAZE_DEATH, 1.2f, 0.7f);
        Fx.sound(at, Sound.BLOCK_FIRE_EXTINGUISH, 1.2f, 0.6f);
        Fx.sound(at, "phoenix.cry", 1.2f, 0.7f);
        Location floor = Models.ground(ctx, at, 2);
        fx().decal(floor != null ? floor : at, "ability_fx_scorch", Material.BLACK_CONCRETE, 2.2f, ticks + 30);
        Sink s = VfxWorld.active(ctx);
        Vfx.explosion(s, VfxWorld.v(at).up(1), ctx.spec().palette(), 1.3);
        s.later(4, () -> Vfx.gather(s, VfxWorld.v(at).up(0.5), ctx.spec().palette(), 1.6, ticks - 4));
        BlockDisplay heap = ctx.track(ctx.block(at.clone().add(0, 0.15, 0), Material.MAGMA_BLOCK.createBlockData(), 1f, true), ticks + 2);
        heap.setTransformation(new Transformation(new Vector3f(-0.45f, -0.15f, -0.45f), new Quaternionf(), new Vector3f(0.9f, 0.3f, 0.9f), new Quaternionf()));
        ctx.flash("<#ff8a65><b>부활");
        ctx.repeat(ticks, 1, (task, i) -> {
            if (i % 9 == 0) Vfx.pulse(s, VfxWorld.v(at).up(0.3), V.UP, ctx.spec().palette(), 0.8 + 0.02 * i, 3);     // a heartbeat
            if (i % 9 == 0) Fx.sound(at, Sound.BLOCK_NOTE_BLOCK_BASEDRUM, 1f, 0.6f + 0.1f * i / 9);
        }).then(this::rise);
    }

    private void rise() {
        Player me = ctx.player();
        if (!me.isValid()) return;
        ashUntil = Long.MIN_VALUE;
        AttributeInstance max = me.getAttribute(Attribute.MAX_HEALTH);
        double want = (max == null ? 30 : max.getValue()) * p.num("revive_health") / 100.0;
        if (want > me.getHealth()) ctx.heal(want - me.getHealth());
        Location at = me.getLocation();
        Fx.sound(at, "phoenix.rebirth", 1.8f, 1f);
        Fx.sound(at, "phoenix.cry", 1.5f, 1.1f);
        Fx.sound(at, Sound.ITEM_TOTEM_USE, 0.9f, 1.2f);
        fx().light(at.clone().add(0, 1, 0), 15, 10);
        Sink s = VfxWorld.ult(ctx);
        s.later(2, () -> Vfx.pillar(s, VfxWorld.v(at), ctx.spec().palette(), 1.0, 5, 4));
        rebirth(s, VfxWorld.v(at), ctx.spec().palette(), p.num("revive_push_radius"));
        fx().scatter(at.clone().add(0, 1.2, 0), "ability_fx_feather", Material.FEATHER, 8, 2.4, 0.9f, 1.4, 9);
        for (LivingEntity t : ctx.enemiesNear(at, p.num("revive_push_radius"))) ctx.knock(t, at, 0.9, 0.35);
        // the wings open wide once, then fold away
        Form f = new Form(at, 1.3f);
        ctx.later(1, () -> f.place(me.getLocation(), me.getLocation().getYaw(), 0.9, 4));
        ctx.later(5, () -> f.place(me.getLocation(), me.getLocation().getYaw(), -0.2, 6));
        ctx.later(12, f::fade);
    }

    // ------------------------------------------------------------------------------------------
    // 불꽃 날개
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        if (ashes()) return Result.fail("재 속에 있음");
        if (flying) return Result.fail("날고 있음");
        Player me = ctx.player();
        Vector dir = me.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 1e-6) return Result.fail("방향이 없음");
        dir.normalize();
        int ticks = p.ticks("dash_seconds");
        double speed = p.num("dash_distance") / ticks;
        Form f = new Form(me.getLocation(), 0.8f);
        Set<UUID> struck = new HashSet<>();
        List<Location> trail = new ArrayList<>();
        Fx.sound(me.getLocation(), "phoenix.wings", 1.3f, 1f);
        Fx.sound(me.getLocation(), "phoenix.cry", 0.7f, 1.3f);
        Fx.sound(me.getLocation(), Sound.ENTITY_BLAZE_SHOOT, 1f, 0.8f);
        Fx.sound(me.getLocation(), Sound.ENTITY_ENDER_DRAGON_FLAP, 0.8f, 1.4f);
        // the wings snap open wide before the glide: a burst of flame off them, a ring of heat off the floor
        ctx.later(1, () -> f.place(me.getLocation(), me.getLocation().getYaw(), 0.9, 1));
        Sink s = VfxWorld.active(ctx);
        Palette pal = ctx.spec().palette();
        Location start = me.getLocation();
        Vfx.pulse(s, VfxWorld.v(start).up(0.2), V.UP, pal, 1.8, 4);
        float[] scorchYaw = {me.getLocation().getYaw()};
        ctx.repeat(ticks, 1, (task, i) -> {
            if (!me.isValid()) return;
            ctx.dash(dir.clone().multiply(speed).setY(i == 0 ? 0.25 : 0.02));
            Location here = me.getLocation();
            f.place(here, here.getYaw(), 0.35 * Math.sin(i * 1.3), 1);
            wake(s, VfxWorld.v(here), VfxWorld.v(dir), pal, 1);
            Location g = Models.ground(ctx, here, 3);
            if (g != null && (trail.isEmpty() || trail.getLast().distanceSquared(g) > 0.8)) {
                // a burn on the ground every few blocks of the glide, lasting as long as its fire
                if (trail.size() % 3 == 0) fx().decal(g, "ability_fx_scorch", Material.BLACK_CONCRETE, 1.6f, 1.9f, scorchYaw[0], p.ticks("trail_seconds") + 10);
                trail.add(g);
            }
            for (LivingEntity t : ctx.enemiesNear(Ctx.middle(me), 1.8)) {
                if (!struck.add(t.getUniqueId())) continue;
                ctx.damage(t, p.num("dash_damage"), Hit.Kind.ACTIVE);
                Fx.hitStop(ctx, t, 2, dir.clone().multiply(0.6).setY(0.3));
                Vfx.strike(s, VfxWorld.v(Ctx.middle(t)), VfxWorld.v(Ctx.middle(me)), pal, 1);
                Fx.sound(t.getLocation(), Sound.ENTITY_BLAZE_HURT, 0.8f, 1.2f);
                Fx.sound(t.getLocation(), "phoenix.blast", 0.7f, 1.4f);
            }
        }).then(() -> {
            if (me.isValid()) me.setVelocity(dir.clone().multiply(0.25));
            f.fade();
            if (me.isValid()) Vfx.dash(s, VfxWorld.v(start), VfxWorld.v(me.getLocation()), pal, 1.9);
        });
        burning(trail);
        return Result.ok();
    }

    /** The strip of fire a glide leaves (its points come in while it glides). */
    private void burning(List<Location> trail) {
        double dmg = p.num("trail_damage");
        Sink s = VfxWorld.active(ctx);
        ctx.every(1, 2, (task, i) -> {
            if (i * 2 >= p.ticks("trail_seconds")) {
                task.cancel();
                for (Location g : trail) Fx.particle(g.clone().add(0, 0.3, 0), Particle.SMOKE, 3, 0.2, 0.01);
                return;
            }
            for (int k = 0; k < trail.size(); k++) {
                Location g = trail.get(k);
                if ((k + i) % 2 == 0) burn(s, VfxWorld.v(g), ctx.spec().palette());
            }
            if (i % 5 != 0) return;
            for (LivingEntity t : ctx.enemies()) {
                Location l = t.getLocation();
                for (Location g : trail) {
                    if (Math.abs(l.getY() - g.getY()) < 1.6 && Math.hypot(l.getX() - g.getX(), l.getZ() - g.getZ()) < 1.1) {
                        ctx.damage(t, dmg, Hit.Kind.ACTIVE);
                        break;
                    }
                }
            }
        });
    }

    // ------------------------------------------------------------------------------------------
    // 불사조 변신
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        if (ashes()) return Result.fail("재 속에 있음");
        Player me = ctx.player();
        flying = true;
        flyStart = ctx.now();
        flyUntil = flyStart + p.ticks("fly_seconds");
        ceiling = me.getLocation().getY() + p.num("fly_height");
        glide(false);
        me.setAllowFlight(true);
        me.setFlying(true);
        me.setVelocity(new Vector(0, 0.9, 0));
        form = new Form(me.getLocation(), 1.6f);
        // the take-off: a cry, a flash, one ring of flame, feathers bursting off the opening wings
        Location at = me.getLocation();
        Fx.sound(at, "phoenix.cry", 2f, 0.9f);
        Fx.sound(at, Sound.ENTITY_ENDER_DRAGON_FLAP, 1.6f, 0.8f);
        flight = VfxWorld.ult(ctx);
        rebirth(flight, VfxWorld.v(at), ctx.spec().palette(), 4);
        fx().scatter(at.clone().add(0, 1.4, 0), "ability_fx_feather", Material.FEATHER, 6, 2.8, 1f, 1.8, 10);
        return Result.ok();
    }

    @Override
    public void tick(long now) {
        Player me = ctx.player();
        // the rebirth to come: embers drifting up off the shoulders, a gold-white spark at the heart; once spent, ash
        if (!ashes() && !flying && now % 5 == 0) {
            Location back = me.getLocation().add(me.getLocation().getDirection().setY(0).multiply(-0.25)).add(0, 1.35, 0);
            if (!reborn) {
                Fx.particle(back, Particle.SMALL_FLAME, 1, 0.25, 0.01);
                if (now % 15 == 0) Fx.dust(back.clone().add(0, 0.3, 0), HEART, 0.6f, 1, 0.1);
            } else if (now % 20 == 0) {
                Fx.dust(back, ASH, 0.7f, 1, 0.25);
            }
        }
        if (ashes()) {
            if (ashAt != null && me.getLocation().distanceSquared(ashAt) > 0.04) {
                Location back = ashAt.clone();
                back.setYaw(me.getLocation().getYaw());
                back.setPitch(me.getLocation().getPitch());
                ctx.teleport(me, back);
            }
            return;
        }
        if (glideUntil != Long.MIN_VALUE && (now >= glideUntil || (now > glideUntil - p.ticks("glide_seconds") + 5 && me.isOnGround()))) glide(false);
        if (!flying) return;
        if (now >= flyUntil) {
            land();
            return;
        }
        Location l = me.getLocation();
        if (!me.isFlying()) me.setFlying(true);
        if (l.getY() > ceiling) me.setVelocity(me.getVelocity().setY(-0.25));
        long age = now - flyStart;
        form.place(l, l.getYaw(), 0.55 * Math.sin(age * 0.45) + 0.1, 2);
        // the tail of flame streaming behind: embers that cool to ash as they fall away
        wake(flight, VfxWorld.v(l), VfxWorld.v(l.getDirection().setY(0)), ctx.spec().palette(), 1.6);
        if (age % 9 == 0) Fx.sound(l, Sound.ENTITY_ENDER_DRAGON_FLAP, 0.7f, 1.3f);
        if (age % 18 == 9) Fx.sound(l, "phoenix.wings", 0.9f, 0.85f);
        int every = p.ticks("fire_every");
        if (age >= 6 && (age - 6) % every == 0) fireball(l);
    }

    /** A fire burst straight down under the flyer, at once: a streak of flame to the ground, a flash and a ring there. */
    private void fireball(Location from) {
        Location g = Models.ground(ctx, from, 30);
        if (g == null || from.getY() - g.getY() < 1.5) return;
        double r = p.num("fire_radius");
        dive(flight, VfxWorld.v(from), VfxWorld.v(g), ctx.spec().palette(), r);
        Fx.sound(g, "phoenix.blast", 1.4f, 1f);
        Fx.sound(from, Sound.ENTITY_BLAZE_SHOOT, 0.9f, 0.9f);
        Fx.shakeAround(g, r + 1, ctx.others());
        for (LivingEntity t : ctx.enemiesIn(Shape.circle(r), g)) {
            ctx.damage(t, p.num("fire_damage"), Hit.Kind.ULTIMATE);
            t.setFireTicks(Math.max(t.getFireTicks(), 30));
            ctx.knock(t, g, 0.45, 0.3);
        }
    }

    /** Ends the flight: the form folds, they sail down slowly. */
    private void land() {
        flying = false;
        Player me = ctx.player();
        me.setFlying(false);
        me.setAllowFlight(false);
        glide(true);
        if (form != null) form.fade();
        form = null;
        Fx.sound(me.getLocation(), Sound.ENTITY_BLAZE_AMBIENT, 1f, 0.6f);
        Fx.sound(me.getLocation(), "phoenix.wings", 1f, 0.7f);
        Fx.particle(me.getLocation().add(0, 1.2, 0), Particle.WHITE_ASH, 20, 0.6, 0.02);
    }

    /** Slow falling (a lighter gravity) for a while, or back to normal. */
    private void glide(boolean on) {
        AttributeInstance a = ctx.player().getAttribute(Attribute.GRAVITY);
        glideUntil = on ? ctx.now() + p.ticks("glide_seconds") : Long.MIN_VALUE;
        if (a == null) return;
        a.removeModifier(GLIDE);
        if (on) a.addTransientModifier(new AttributeModifier(GLIDE, -0.8, AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.ANY));
    }

    @Override
    public void end() {
        Player me = ctx.player();
        if (flying) {
            me.setFlying(false);
            me.setAllowFlight(false);
            flying = false;
        }
        glide(false);
        if (fx != null) fx.restore();
    }

    // The looks (pure: drawn through a sink, so a test draws them as the match does)

    /** Out of the ashes, or taking wing: a wave of heat racing over the floor, flame lifting off round them like wings. */
    static void rebirth(Sink s, V feet, Palette p, double r) {
        Vfx.shockwave(s, feet, p, r + 0.5, 6);
        for (int i = 0; i < 16; i++) {
            V d = V.random().flat().norm();
            s.later(i % 3, () -> s.trail(feet.add(d, 1.3).up(0.2), feet.add(d, 2.2).up(4 + Math.random() * 2), i % 4 == 0 ? p.core() : p.body(), 8));
        }
    }

    /** The wake of a flying body going along dir: flame peeling off the wings and streaming back, embers dropping. */
    static void wake(Sink s, V feet, V dir, Palette p, double size) {
        V f = dir.flat().len() < 1e-3 ? new V(0, 0, 1) : dir.flat().norm(), r = f.cross(V.UP).norm();
        for (int i = 0; i < 6; i++) {
            V o = feet.up(1.2 + Math.random() * 0.4).add(r, (i % 2 == 0 ? 1 : -1) * size * (0.3 + Math.random() * 0.6));
            s.trail(o, o.add(f, -1.6 * size).up(-0.3).add(V.random(), 0.2), i < 2 ? p.core() : p.body(), 6);
        }
        s.dust(feet.up(1).add(f, -0.6), p.at(0.4), p.edge(), (float) (1.2 * size));
        s.spawn(Kind.FLAME, feet.up(1).add(f, -0.9), 2, 0.3, 0.02, 0);
    }

    static void burn(Sink s, V g, Palette p) {
        s.spawn(Kind.FLAME, g.up(0.2), 1, 0.3, 0.01, 0);
        V o = g.add(V.random().flat(), 0.4).up(0.1);
        s.trail(o, o.up(0.7 + Math.random() * 0.5), Math.random() < 0.5 ? p.body() : p.at(0.75), 8);
    }

    /** A fireball dropped from the flying phoenix: a streak of fire onto the floor, a burst and a ring of heat there. */
    static void dive(Sink s, V from, V g, Palette p, double r) {
        for (int i = 0; i < 6; i++) s.trail(from.add(V.random(), 0.25), g.up(0.3).add(V.random(), 0.3), i < 2 ? p.core() : p.body(), 2);
        s.later(2, () -> {
            Vfx.explosion(s, g.up(0.5), p, r * 0.6);
            Vfx.shockwave(s, g, p, r + 0.3, 4);
        });
    }
}
