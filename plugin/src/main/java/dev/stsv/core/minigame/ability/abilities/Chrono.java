package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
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
        // the second hand: one gold mote going round the waist, a full turn a second (a clock always running)
        if (tick % 2 == 0) {
            double a = -tick * Math.PI / 10;
            FxLayersC.fade(FxLayersC.around(me.getLocation(), 0.55, a, 0.95), GOLD, SAND, 0.5f, 1, 0);
        }
    }

    @Override
    public void swing() {
        Player me = ctx.player();
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.5f, 0.9f);
        Fx.sound(me.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.25f, 1.8f);
        Fx.sound(me.getLocation(), "chrono.tick", 0.45f, 1.1f);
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
        // hasted: a ring of sand flying off, a gold aura wound round them while it lasts
        Sink s = VfxWorld.active(ctx);
        Vfx.pulse(s, VfxWorld.v(me.getLocation().add(0, 0.15, 0)), V.UP, ctx.spec().palette(), 1.6, 4);
        Vfx.aura(s, () -> me.isValid() && hasteEnd != Long.MIN_VALUE ? VfxWorld.v(me.getLocation()) : null, ctx.spec().palette(), 1.9,
                p.ticks("haste_seconds"));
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
        // afterimages of the way back, a single one left where they were
        ctx.clone(me, from).glow(GOLD).life(12).spawn();
        Sink s = VfxWorld.active(ctx);
        FxLayersC.sound(from, "chrono.rewind", 1f, 1f, Sound.ITEM_TRIDENT_RETURN, 1f, 0.7f);
        Fx.sound(from, Sound.BLOCK_BELL_RESONATE, 0.6f, 1.6f);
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
        rewind(s, VfxWorld.v(from), VfxWorld.v(to), ctx.spec().palette());
        Fx.sound(to, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 0.6f);
        Fx.sound(to, "chrono.tick", 0.9f, 0.7f);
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
        Sink s = VfxWorld.ult(ctx);
        Palette pal = ctx.spec().palette();
        stop(s, VfxWorld.v(c), r, pal);
        List<LivingEntity> caught = ctx.enemiesIn(Shape.circle(r), c);
        ctx.freezeField(c.clone().add(0, 1, 0), r + 1, ticks);
        for (LivingEntity t : caught) {
            ctx.freeze(t, ticks);
            if (t instanceof Player tp) tp.playSound(tp, Sound.BLOCK_BELL_RESONATE, 1f, 0.5f);
        }
        ctx.repeat(ticks, 1, (task, i) -> {
            // the frozen stay grey; the clock ticks once a half second
            if (i % 10 == 0) Fx.sound(c, i % 20 == 0 ? Sound.BLOCK_NOTE_BLOCK_HAT : Sound.BLOCK_NOTE_BLOCK_SNARE, 0.8f, 0.5f);
            if (i % 5 == 0) for (LivingEntity t : caught) if (t.isValid()) dial(s, VfxWorld.v(Ctx.middle(t)), pal, i);
        }).then(() -> {
            Fx.sound(c, Sound.BLOCK_GLASS_BREAK, 1.2f, 0.6f);
            Fx.sound(c, "chrono.resume", 1.8f, 1f);
            for (LivingEntity t : caught) {
                if (!t.isValid() || !ctx.isEnemy(t)) continue;
                ctx.damage(t, p.num("stop_damage"), Hit.Kind.ULTIMATE);
                resume(s, VfxWorld.v(Ctx.middle(t)), VfxWorld.v(c.clone().add(0, 1, 0)), pal);
            }
        });
        return Result.ok();
    }

    /** The rewind: afterimages of the body along the way back, a clock's hand sweeping back where they land, a ring of sand. */
    static void rewind(Sink s, V from, V to, Palette p) {
        Vfx.dash(s, from, to, p, 1.8);
        V mid = to.up(1.0);
        s.later(1, () -> {
            Vfx.pulse(s, to.up(0.15), V.UP, p, 2.2, 5);
            Vfx.sparkle(s, mid, from.up(1.6), p, 0.8, 5);
        });
        // the hand turning backwards a full turn over 6 ticks
        for (int k = 0; k < 6; k++) {
            double a = -Math.PI * 2 * k / 6;
            s.later(k, () -> {
                V tipOf = mid.add(new V(Math.cos(a), 0, Math.sin(a)), 0.9);
                Vfx.trace(s, mid, tipOf, p, 0.15, 1f);
            });
        }
    }

    /** Time stops: a wave of gold out to the reach, a thin ring of light at its edge, the dust in the air hanging. */
    static void stop(Sink s, V c, double r, Palette p) {
        Vfx.shockwave(s, c, p, r, 6);
        s.later(2, () -> Vfx.pulse(s, c.up(1.2), V.UP, p, r, 5));
    }

    /** A frozen body every few ticks: a clock dial round its waist, twelve marks and a hand pointing to the tick. */
    static void dial(Sink s, V mid, Palette p, long i) {
        Vfx.ring(s, mid, V.UP, 0.85, 12, p.core(), p.body(), 0.9f, 0);
        double a = -i * Math.PI / 20;
        Vfx.trace(s, mid, mid.add(new V(Math.cos(a), 0, Math.sin(a)), 0.7), p, 0.14, 0.9f);
        s.spawn(Kind.WAX_OFF, mid, 1, 0.3, 0.2, 0);
    }

    /** Time runs again: the stopped moment cracks off them (a strike, its pieces thrown out). */
    static void resume(Sink s, V mid, V from, Palette p) {
        Vfx.strike(s, mid, from.sub(mid), p, 1.5);
        for (int i = 0; i < 10; i++) {
            V d = Vfx.sphereDir(i, 10, 0.5);
            s.trail(mid.add(d, 0.6), mid.add(d, 1.6).up(-0.6), i % 2 == 0 ? p.core() : 0xB8B8C8, 8);
        }
    }
}
