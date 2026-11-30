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
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Cast;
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
 * Colour language: old gold, sand, a ticking clock; the frozen world grey. The skills are drawn with the stage (display
 * sprites: {@link ChronoLooks}): a clock face on the floor with the pack's hands turning on it. Particles are only motes.
 */
public final class Chrono extends Ability {

    private static final int GOLD = 0xFFC94A, SAND = 0xF5E6B8;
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
        // gold dust and wax sparks settling (the blow itself is the stage's)
        Fx.dust(at, GOLD, 1.2f, 4, 0.25);
        Fx.particle(at, Particle.WAX_OFF, 3, 0.2, 0.5);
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
        // hasted: a ring of sand flying off, a gold aura wound round them while it lasts, a clock hand racing round their feet
        ctx.cast(Limits.Tier.ACTIVE).follow(() -> me.isValid() && hasteEnd != Long.MIN_VALUE ? Place.at(VfxWorld.v(me.getLocation())) : null,
                ChronoLooks.haste(ctx.spec().palette(), p.ticks("haste_seconds")));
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
        // a clock under them whose hands spin backwards, the way back reeled in to it
        V way = VfxWorld.v(from).sub(VfxWorld.v(to));
        ctx.cast(Limits.Tier.ACTIVE).play(Place.facing(VfxWorld.v(to), way), ChronoLooks.rewind(ctx.spec().palette(), new V(0, way.y(), way.flat().len())));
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
        // the moment: a great clock face thrown open over the reach, its hand racing round and stopping dead; it stays, grey
        Fx.sound(c, Sound.BLOCK_BELL_USE, 1.5f, 0.5f);
        Fx.sound(c, Sound.BLOCK_BEACON_DEACTIVATE, 1f, 1.4f);
        Fx.sound(c, "chrono.stop", 2f, 1f);
        Palette pal = ctx.spec().palette();
        Cast cast = ctx.cast(Limits.Tier.ULTIMATE);
        cast.play(Place.at(VfxWorld.v(c)), ChronoLooks.stop(pal, r, ticks));
        List<LivingEntity> caught = ctx.enemiesIn(Shape.circle(r), c);
        ctx.freezeField(c.clone().add(0, 1, 0), r + 1, ticks);
        for (LivingEntity t : caught) {
            ctx.freeze(t, ticks);
            cast.play(Place.at(VfxWorld.v(t.getLocation())), ChronoLooks.held(pal, ticks));
            if (t instanceof Player tp) tp.playSound(tp, Sound.BLOCK_BELL_RESONATE, 1f, 0.5f);
        }
        ctx.repeat(ticks, 1, (task, i) -> {
            // the frozen stay grey; the clock ticks once a half second
            if (i % 10 == 0) Fx.sound(c, i % 20 == 0 ? Sound.BLOCK_NOTE_BLOCK_HAT : Sound.BLOCK_NOTE_BLOCK_SNARE, 0.8f, 0.5f);
        }).then(() -> {
            Cast wave = ctx.cast(Limits.Tier.ULTIMATE);
            Fx.sound(c, Sound.BLOCK_GLASS_BREAK, 1.2f, 0.6f);
            Fx.sound(c, "chrono.resume", 1.8f, 1f);
            for (LivingEntity t : caught) {
                if (!t.isValid() || !ctx.isEnemy(t)) continue;
                ctx.damage(t, p.num("stop_damage"), Hit.Kind.ULTIMATE);
                V mid = VfxWorld.v(Ctx.middle(t));
                wave.play(Place.look(mid, VfxWorld.v(c).up(1).sub(mid)), ChronoLooks.resume(pal, ctx.now() + t.getEntityId()));
            }
        });
        return Result.ok();
    }
}
