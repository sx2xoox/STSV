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
import java.util.Deque;
import java.util.List;

/**
 * 시간술사 (chrono): a clock-hand blade; time bends round its holder.
 * <ul>
 *   <li>passive 가속: being hit makes them briefly faster (not more often than every few seconds)</li>
 *   <li>active 되감기: back to where they stood, with the health they had, a few seconds ago (the oldest of those spots
 *       they still fit at); one golden thread back</li>
 *   <li>ultimate 시간 정지: a clock face flashes on the ground; every enemy inside freezes and every projectile in it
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
    }

    @Override
    public Result active() {
        Player me = ctx.player();
        if (past.size() < 4) return Result.fail("되돌아갈 시간이 없음");
        // the oldest place they still fit at (a cage or a wall put there since is skipped)
        Past then = null;
        Location back = null;
        for (var it = past.descendingIterator(); it.hasNext() && back == null; ) {
            Past x = it.next();
            Location stand = ctx.standAt(x.at);
            if (stand != null && Math.abs(stand.getY() - x.at.getY()) < 1.1) {
                then = x;
                back = stand;
            }
        }
        if (then == null) return Result.fail("돌아갈 자리가 막힘");
        Location from = me.getLocation();
        // one golden thread straight back, a single afterimage left where they were
        ctx.clone(me, from).glow(GOLD).life(12).spawn();
        FxLayersC.sound(from, "chrono.rewind", 1f, 1f, Sound.ITEM_TRIDENT_RETURN, 1f, 0.7f);
        Fx.sound(from, Sound.BLOCK_BELL_RESONATE, 0.6f, 1.6f);
        Fx.particle(from.clone().add(0, 1, 0), Particle.ENCHANT, 40, 0.4, 1.0);
        FxLayersC.trail(from.clone().add(0, 1, 0), back.clone().add(0, 1, 0), GOLD, 14, 12);
        Location to = back.clone();
        to.setX(then.at.getX());
        to.setZ(then.at.getZ());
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
        // the moment: a clock face flashes open on the ground and is gone; one gold wave marks the reach
        ItemDisplay face = ctx.track(ctx.sprite(c.clone().add(0, 0.08, 0), "ability_fx_clock", Material.CLOCK, 0.01f, Display.Billboard.FIXED, true), 14);
        face.setTransformation(new Transformation(new Vector3f(), Fx.flat(), new Vector3f(0.01f), new Quaternionf()));
        ctx.later(1, () -> {
            face.setInterpolationDelay(0);
            face.setInterpolationDuration(4);
            face.setTransformation(new Transformation(new Vector3f(), Fx.flat(), new Vector3f((float) r * 2), new Quaternionf()));
        });
        ctx.later(8, () -> {
            if (face.isValid()) Fx.grow(face, new Vector3f(), 0.01f, 5);
        });
        Fx.sound(c, Sound.BLOCK_BELL_USE, 1.5f, 0.5f);
        Fx.sound(c, Sound.BLOCK_BEACON_DEACTIVATE, 1f, 1.4f);
        Fx.sound(c, "chrono.stop", 2f, 1f);
        FxLayersC.wave(ctx, c.clone().add(0, 0.15, 0), 0.5, r, 6, GOLD, GREY, 1.3f);
        List<LivingEntity> caught = ctx.enemiesIn(Shape.circle(r), c);
        ctx.freezeField(c.clone().add(0, 1, 0), r + 1, ticks);
        for (LivingEntity t : caught) {
            ctx.freeze(t, ticks);
            Fx.particle(Ctx.middle(t), Particle.FLASH, 1, 0, 0, GREY);
            if (t instanceof Player tp) tp.playSound(tp, Sound.BLOCK_BELL_RESONATE, 1f, 0.5f);
        }
        ctx.repeat(ticks, 1, (task, i) -> {
            // the frozen stay grey; the clock ticks once a half second
            if (i % 10 == 0) Fx.sound(c, i % 20 == 0 ? Sound.BLOCK_NOTE_BLOCK_HAT : Sound.BLOCK_NOTE_BLOCK_SNARE, 0.8f, 0.5f);
            if (i % 4 == 0) for (LivingEntity t : caught) if (t.isValid()) Fx.dust(Ctx.middle(t), GREY, 1.4f, 5, 0.35);
        }).then(() -> {
            Fx.sound(c, Sound.BLOCK_GLASS_BREAK, 1.2f, 0.6f);
            Fx.sound(c, "chrono.resume", 1.8f, 1f);
            for (LivingEntity t : caught) {
                if (!t.isValid() || !ctx.isEnemy(t)) continue;
                ctx.damage(t, p.num("stop_damage"), Hit.Kind.ULTIMATE);
                Fx.particle(Ctx.middle(t), Particle.FLASH, 1, 0, 0, GOLD);
                // the glass of the stopped moment breaks off them
                BlockData glass = Material.YELLOW_STAINED_GLASS.createBlockData();
                FxLayersC.chunks(ctx, t.getLocation().add(0, 1, 0), glass, 2, 0.8, 0.22f);
            }
        });
        return Result.ok();
    }
}
