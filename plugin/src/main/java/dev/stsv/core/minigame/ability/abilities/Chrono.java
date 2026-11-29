package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.data.BlockData;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * 시간술사 (chrono): a clock-hand blade; time bends round its holder.
 * <ul>
 *   <li>passive 가속: being hit makes them briefly faster (not more often than every few seconds)</li>
 *   <li>active 되감기: back to where they stood, with the health they had, a few seconds ago; the path back is drawn as
 *       a golden trail with afterimages along it</li>
 *   <li>ultimate 시간 정지: a clock face spreads on the ground; every enemy inside freezes and every projectile in it
 *       hangs in the air until time runs again, with a crack of the clock's bell</li>
 * </ul>
 * Colour language: old gold, sand, a ticking clock; the frozen world grey.
 */
public final class Chrono extends Ability {

    private static final int GOLD = 0xFFC94A, SAND = 0xF5E6B8, GREY = 0xB8B8C8;
    private static final NamespacedKey HASTE = new NamespacedKey("stsv", "ability_chrono_haste");

    /** Where they were and how healthy, every 2 ticks (newest first). */
    private record Past(Location at, double health) {}

    private final Deque<Past> past = new ArrayDeque<>();
    private final FxLayersC.Sky sky = new FxLayersC.Sky();
    private long hasteReady, hasteEnd = Long.MIN_VALUE;

    @Override
    public void tick(long tick) {
        Player me = ctx.player();
        if (tick % 2 == 0) {
            past.addFirst(new Past(me.getLocation(), me.getHealth()));
            int keep = p.ticks("rewind_seconds") / 2 + 1;
            while (past.size() > keep) past.removeLast();
        }
        if (hasteEnd != Long.MIN_VALUE && tick >= hasteEnd) {
            haste(false);
            hasteEnd = Long.MIN_VALUE;
        }
        if (hasteEnd != Long.MIN_VALUE) {
            // hasted: sand streaming off the heels, a gold afterimage of the body left a step behind
            if (tick % 3 == 0) Fx.dust(me.getLocation().add(0, 0.2, 0), SAND, 0.9f, 2, 0.2);
            if (tick % 2 == 0) FxLayersC.fade(me.getLocation().add(0, 1.0, 0), GOLD, SAND, 0.9f, 2, 0.25);
            if (tick % 4 == 0) FxLayersC.fadeRing(me.getLocation().add(0, 0.1, 0), 0.6, 6, GOLD, SAND, 0.6f, tick * 0.5);
        }
        // the second hand: one gold mote going round the waist, a full turn a second (a clock always running)
        if (tick % 2 == 0) {
            double a = -tick * Math.PI / 10;
            FxLayersC.fade(FxLayersC.around(me.getLocation(), 0.55, a, 0.95), GOLD, SAND, 0.5f, 1, 0);
        }
    }

    @Override
    public void swing() {
        Player me = ctx.player();
        Fx.slash(me, GOLD, 2.0, true);
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.5f, 0.9f);
        Fx.sound(me.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.25f, 1.8f);
        Fx.sound(me.getLocation(), "chrono.tick", 0.45f, 1.1f);
        // the blade's sweep leaves its own afterimage a tick later, fading gold to sand
        ctx.later(2, () -> {
            if (me.isValid()) Fx.slash(me, SAND, 2.1, true);
        });
    }

    @Override
    public void dealt(Hit hit) {
        if (!hit.basic()) return;
        Location at = Ctx.middle(hit.victim());
        Fx.sound(at, Sound.BLOCK_BELL_USE, 0.35f, 1.9f);
        Fx.sound(at, "chrono.tick", 0.7f, 0.8f);
        // flash, then a little clock face of twelve marks round the hit, then gold dust and wax sparks settling
        Fx.particle(at, Particle.FLASH, 1, 0, 0, GOLD);
        Fx.dust(at, GOLD, 1.2f, 6, 0.25);
        Fx.particle(at, Particle.WAX_OFF, 4, 0.2, 0.5);
        Location face = at.clone();
        ctx.later(1, () -> FxLayersC.fadeRing(face, 0.7, 12, GOLD, SAND, 0.8f, 0));
        ctx.later(3, () -> FxLayersC.fade(face, SAND, GREY, 0.7f, 6, 0.35));
    }

    @Override
    public void taken(Hit hit) {
        if (ctx.now() < hasteReady || hit.kind() == Hit.Kind.ZONE) return;
        hasteReady = ctx.now() + p.ticks("haste_cooldown");
        hasteEnd = ctx.now() + p.ticks("haste_seconds");
        haste(true);
        Player me = ctx.player();
        Fx.sound(me.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.6f, 1.8f);
        Fx.sound(me.getLocation(), "chrono.tick", 0.8f, 1.4f);
        Fx.ring(me.getLocation().add(0, 0.1, 0), 0.9, 14, GOLD, 1f);
        FxLayersC.wave(ctx, me.getLocation().add(0, 0.1, 0), 0.4, 1.6, 4, GOLD, SAND, 0.8f);
        FxLayersC.helix(me.getLocation(), 0.5, 1.8, 1.0, 10, 2, GOLD, SAND, 0.6f, 0);
    }

    private void haste(boolean on) {
        AttributeInstance a = ctx.player().getAttribute(Attribute.MOVEMENT_SPEED);
        if (a == null) return;
        a.removeModifier(HASTE);
        if (on) a.addTransientModifier(new AttributeModifier(HASTE, p.num("haste_speed") / 100.0, AttributeModifier.Operation.MULTIPLY_SCALAR_1,
                EquipmentSlotGroup.ANY));
    }

    @Override
    public void end() {
        haste(false);
        sky.clear();
    }

    @Override
    public Result active() {
        Player me = ctx.player();
        if (past.size() < 4) return Result.fail("되돌아갈 시간이 없음");
        Past then = past.getLast();
        List<Location> path = new ArrayList<>();
        for (Past x : past) path.add(x.at);
        Location from = me.getLocation();
        // the trail back: a golden thread through every place, afterimages along it
        for (int i = 1; i < path.size(); i++) Fx.line(path.get(i - 1).clone().add(0, 1, 0), path.get(i).clone().add(0, 1, 0), 0.4, i % 2 == 0 ? GOLD : SAND, 0.9f);
        int ghosts = Math.min(3, path.size() / 6);
        for (int k = 1; k <= ghosts; k++) {
            Location g = path.get(path.size() * k / (ghosts + 1));
            ctx.clone(me, g).glow(GOLD).life(10 + k * 4).spawn();
        }
        FxLayersC.sound(from, "chrono.rewind", 1f, 1f, Sound.ITEM_TRIDENT_RETURN, 1f, 0.7f);
        Fx.sound(from, Sound.BLOCK_BELL_RESONATE, 0.6f, 1.6f);
        Fx.particle(from.clone().add(0, 1, 0), Particle.ENCHANT, 40, 0.4, 1.0);
        // where they leave: a clock hand spun backwards under their feet, gold threads drawn off toward the past
        FxLayersC.decal(ctx, from, "ability_fx_clock_hand", Material.CLOCK, 2.2f, from.getYaw(), 2, 6, 6);
        ItemDisplay hand = FxLayersC.decal(ctx, from, "ability_fx_clock_hand", Material.CLOCK, 1.4f, from.getYaw() + 180, 2, 6, 6);
        ctx.every(3, 2, (task, i) -> {
            if (i >= 4) task.cancel();
            else FxLayersC.turn(hand, from.getYaw() + 180 - (i + 1) * 120, 1.4f, 2);
        });
        FxLayersC.trail(from.clone().add(0, 1, 0), then.at.clone().add(0, 1, 0), GOLD, 14, 12);
        Location to = then.at.clone();
        to.setYaw(from.getYaw());
        to.setPitch(from.getPitch());
        ctx.teleport(me, to);
        me.setFallDistance(0);
        me.setFireTicks(0);
        if (then.health > me.getHealth()) ctx.heal(then.health - me.getHealth());
        ctx.status().cleanse(me);
        // where they land: a flash, a gold ring spreading, a helix wound up the body, an aura of sand fading off them
        Fx.burst(to.clone().add(0, 1, 0), GOLD, 20, 0.1);
        Fx.sound(to, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 0.6f);
        Fx.sound(to, "chrono.tick", 0.9f, 0.7f);
        FxLayersC.wave(ctx, to.clone().add(0, 0.1, 0), 0.3, 2.2, 5, GOLD, SAND, 1f);
        FxLayersC.helix(to, 0.6, 2.0, 1.5, 14, 2, GOLD, SAND, 0.8f, 0);
        FxLayersC.aura(ctx, me, GOLD, SAND, 40);
        past.clear();
        return Result.ok();
    }

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        Location c = me.getLocation();
        double r = p.num("stop_radius");
        int ticks = p.ticks("stop_seconds");
        // the clock face spreads under everyone in reach
        ItemDisplay face = ctx.track(ctx.sprite(c.clone().add(0, 0.08, 0), "ability_fx_clock", Material.CLOCK, 0.01f, Display.Billboard.FIXED, true),
                ticks + 16);
        face.setTransformation(new Transformation(new Vector3f(), Fx.flat(), new Vector3f(0.01f), new Quaternionf()));
        ctx.later(1, () -> {
            face.setInterpolationDelay(0);
            face.setInterpolationDuration(6);
            face.setTransformation(new Transformation(new Vector3f(), Fx.flat(), new Vector3f((float) r * 2), new Quaternionf()));
        });
        Fx.sound(c, Sound.BLOCK_BELL_USE, 1.5f, 0.5f);
        Fx.sound(c, Sound.BLOCK_BELL_RESONATE, 1.2f, 0.7f);
        Fx.sound(c, Sound.BLOCK_BEACON_DEACTIVATE, 1f, 1.4f);
        Fx.sound(c, "chrono.stop", 2f, 1f);
        Fx.shockwave(c.clone().add(0, 0.1, 0), r, GOLD);
        Fx.shakeAround(c, r + 4, ctx.audience());
        // the stopped moment: a grey dome closing over the field, the sky held still in old gold for those near, the
        // clock's two hands on the face (the minute hand running, the hour hand creeping)
        Fx.particle(c.clone().add(0, 1, 0), Particle.FLASH, 1, 0, 0, GOLD);
        FxLayersC.wave(ctx, c.clone().add(0, 0.15, 0), 0.5, r, 6, GOLD, GREY, 1.3f);
        FxLayersC.dome(ctx, c, r, 10, GREY, GOLD, 1.1f);
        sky.tint(ctx, c, r + 6, 12_400, null, ticks + 12);
        float yaw = me.getLocation().getYaw();
        ItemDisplay minute = FxLayersC.decal(ctx, c.clone().add(0, 0.06, 0), "ability_fx_clock_hand", Material.CLOCK, (float) r * 0.55f, yaw, 6, ticks, 6);
        ItemDisplay hour = FxLayersC.decal(ctx, c.clone().add(0, 0.07, 0), "ability_fx_clock_hand", Material.CLOCK, (float) r * 0.35f, yaw + 90, 6, ticks, 6);
        List<LivingEntity> caught = ctx.enemiesIn(Shape.circle(r), c);
        FxLayersC.cue(ctx, caught);
        ctx.freezeField(c.clone().add(0, 1, 0), r + 1, ticks);
        for (LivingEntity t : caught) {
            ctx.freeze(t, ticks);
            Fx.particle(Ctx.middle(t), Particle.FLASH, 1, 0, 0, GREY);
            if (t instanceof Player tp) {
                Fx.shake(tp);
                tp.playSound(tp, Sound.BLOCK_BELL_RESONATE, 1f, 0.5f);
            }
        }
        ctx.repeat(ticks, 1, (task, i) -> {
            // the second hand sweeps; the stopped world goes grey round the frozen
            if (face.isValid() && i % 2 == 0) Fx.spin(face, -6f, (float) r * 2, 2);
            if (i >= 6 && i % 2 == 0) {
                FxLayersC.turn(minute, yaw + (i - 6) * 9f, (float) r * 0.55f, 2);
                FxLayersC.turn(hour, yaw + 90 + (i - 6) * 1.5f, (float) r * 0.35f, 2);
            }
            if (i % 5 == 0) {
                // dust hanging in the air, not falling: motes that stay where they are
                double a = i * 0.9;
                FxLayersC.fade(FxLayersC.around(c, r * 0.6, a, 1.2), SAND, GREY, 0.9f, 3, 0.6);
            }
            if (i % 10 == 0) Fx.sound(c, i % 20 == 0 ? Sound.BLOCK_NOTE_BLOCK_HAT : Sound.BLOCK_NOTE_BLOCK_SNARE, 0.8f, 0.5f);
            if (i % 3 == 0) {
                Fx.ring(c.clone().add(0, 0.15, 0), r, 40, GOLD, 1.3f);
                for (LivingEntity t : caught) if (t.isValid()) Fx.dust(Ctx.middle(t), GREY, 1.4f, 6, 0.35);
            }
        }).then(() -> {
            if (face.isValid()) Fx.grow(face, new Vector3f(), 0.01f, 6);
            Fx.sound(c, Sound.BLOCK_GLASS_BREAK, 1.2f, 0.6f);
            Fx.sound(c, Sound.BLOCK_BELL_USE, 1f, 1.2f);
            Fx.sound(c, "chrono.resume", 1.8f, 1f);
            // time rushes back: the sky of those near spins through a few hours at once, then is theirs again
            long[] lapse = {13_400, 15_000, 17_500, 20_500, 23_000, 1_500, 4_000, 6_000};
            ctx.repeat(lapse.length, 1, (t2, k) -> sky.step(lapse[k]));
            FxLayersC.wave(ctx, c.clone().add(0, 0.2, 0), r, 0.5, 5, GREY, GOLD, 1.2f);
            for (LivingEntity t : caught) {
                if (!t.isValid() || !ctx.isEnemy(t)) continue;
                ctx.damage(t, p.num("stop_damage"), Hit.Kind.ULTIMATE);
                Fx.dust(Ctx.middle(t), GOLD, 1.6f, 14, 0.4);
                Fx.particle(Ctx.middle(t), Particle.CRIT, 12, 0.3, 0.3);
                Fx.particle(Ctx.middle(t), Particle.FLASH, 1, 0, 0, GOLD);
                FxLayersC.sphere(Ctx.middle(t), 0.8, 24, GOLD, SAND, 0.8f);
                // the glass of the stopped moment breaks off them
                BlockData glass = Material.YELLOW_STAINED_GLASS.createBlockData();
                FxLayersC.chunks(ctx, t.getLocation().add(0, 1, 0), glass, 2, 0.8, 0.22f);
                if (t instanceof Player tp) Fx.shake(tp);
            }
        });
        return Result.ok();
    }
}
