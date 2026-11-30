package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Models;
import dev.stsv.core.minigame.ability.kit.Result;
import org.bukkit.Color;
import dev.stsv.core.minigame.ability.kit.Vfx;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.Sink;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.VfxWorld;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;

/**
 * 그림자 (shadow): a scythe of living shadow; it is never in front of you.
 * <ul>
 *   <li>passive 등 뒤: weapon hits from behind (the back quarter) cut deeper. Its holder sees a faint mark on the back of
 *       an enemy in reach whose back is to them</li>
 *   <li>active 그림자 숨기: gone from every enemy's sight (name too) for a few seconds; only someone very close sees the
 *       shadow pooling at its feet. A hit brings them back out, with a burst of black smoke</li>
 *   <li>ultimate 처형: at once the shadow blinks behind the nearest enemies (up to three) in turn, one cut each
 *       blink, three cuts in all; it only ever lands on free ground behind or beside them</li>
 * </ul>
 * Colour language: dusk violet, ink black, a thin white edge.
 */
public final class Shadow extends Ability {

    private static final int DUSK = 0x5B4B8A, INK = 0x120C1E, EDGE = 0xE9E2FF, HAZE = 0x8C7BC4;

    private static final String CRESCENT = "ability_fx_shadow_crescent";

    private long hiddenUntil = Long.MIN_VALUE;

    /** The crescent model laid across a cut: its arc in the plane of right and up, tilted by tilt (radians). */
    private ItemDisplay crescent(Location at, Vector face, float scale, float tilt, int life) {
        Vector right = new Vector(-face.getZ(), 0, face.getX()).normalize();
        Location c = at.clone();
        c.setYaw(0);
        c.setPitch(0);
        Quaternionf rot = Models.basis(right, new Vector(0, 1, 0)).rotateZ(tilt);
        return ToolsB.pop(ctx, c, CRESCENT, Material.BLACK_DYE, rot, scale * 0.4f, scale, 2, life);
    }

    /** Is at behind victim (in the back quarter of where it faces: more than 135 degrees from its look, on the ground plane)? */
    static boolean behind(double faceX, double faceZ, double toAttackerX, double toAttackerZ) {
        double f = Math.hypot(faceX, faceZ), a = Math.hypot(toAttackerX, toAttackerZ);
        if (f < 1e-6 || a < 1e-6) return false;
        return (faceX * toAttackerX + faceZ * toAttackerZ) / (f * a) < -Math.sqrt(0.5);
    }

    private boolean behind(LivingEntity victim) {
        Vector face = victim.getLocation().getDirection();
        Vector to = ctx.player().getLocation().toVector().subtract(victim.getLocation().toVector());
        return behind(face.getX(), face.getZ(), to.getX(), to.getZ());
    }

    // ------------------------------------------------------------------------------------------
    // Passive: 등 뒤
    // ------------------------------------------------------------------------------------------

    @Override
    public void tick(long now) {
        Player me = ctx.player();
        if (now % 4 == 0) {
            // the backs in reach, marked for the shadow's eyes only
            for (LivingEntity t : ctx.enemiesNear(me.getLocation(), 5)) {
                if (!behind(t)) continue;
                Vector back = t.getLocation().getDirection().setY(0);
                if (back.lengthSquared() < 1e-6) continue;
                Location at = t.getLocation().add(0, t.getHeight() * 0.62, 0).subtract(back.normalize().multiply(0.4));
                me.spawnParticle(Particle.DUST, at, 2, 0.08, 0.12, 0.08, 0, new Particle.DustOptions(Color.fromRGB(HAZE), 0.8f));
            }
        }
        // the scythe's living shadow: a wisp of ink curling off the blade now and then (not while hidden)
        if (hiddenUntil == Long.MIN_VALUE && now % 6 == 0) {
            Location eye = me.getEyeLocation();
            Vector f = eye.getDirection().setY(0);
            if (f.lengthSquared() > 1e-6) {
                Location blade = me.getLocation().add(0, 2.0, 0).add(f.normalize().multiply(-0.3)).add(new Vector(-f.getZ(), 0, f.getX()).multiply(0.6));
                Palette pal = ctx.spec().palette();
                new VfxWorld(ctx).trail(VfxWorld.v(blade), VfxWorld.v(blade).up(0.5), pal.body(), 8);
            }
        }
        if (hiddenUntil == Long.MIN_VALUE) return;
        if (now >= hiddenUntil) {
            emerge(false);
            return;
        }
        if (now % 3 == 0) {
            // only the very near see the shadow pooling round its feet
            Location feet = me.getLocation().add(0, 0.05, 0);
            double near = p.num("hide_seen_within");
            for (Player o : ctx.audience()) {
                if (o.equals(me) || !o.getWorld().equals(feet.getWorld())) continue;
                boolean enemy = ctx.isEnemy(o);
                if (enemy && o.getLocation().distanceSquared(feet) > near * near) continue;
                o.spawnParticle(Particle.DUST, feet, enemy ? 4 : 2, 0.3, 0.02, 0.3, 0, new Particle.DustOptions(Color.fromRGB(INK), 1.3f));
                if (enemy) o.spawnParticle(Particle.SMOKE, feet, 1, 0.2, 0.02, 0.2, 0);
            }
            me.spawnParticle(Particle.DUST, me.getLocation().add(0, 1, 0), 3, 0.35, 0.6, 0.35, 0, new Particle.DustOptions(Color.fromRGB(DUSK), 0.7f));
        }
    }

    @Override
    public void beforeDeal(Hit hit) {
        if (!hit.basic() || !behind(hit.victim())) return;
        hit.multiply(1 + p.num("back_bonus") / 100.0);
        hit.skill(ctx.spec().passive().name());
        ctx.mark(hit.victim(), "back", 2);
    }

    // ------------------------------------------------------------------------------------------
    // The scythe
    // ------------------------------------------------------------------------------------------

    @Override
    public void swing() {
        Player me = ctx.player();
        Location eye = me.getEyeLocation();
        ToolsB.fade(eye.clone().add(eye.getDirection().multiply(2.0)).add(0, -0.4, 0), DUSK, INK, 1.1f, 4, 0.3);
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.55f, 0.55f);
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PHANTOM_FLAP, 0.4f, 0.7f);
    }

    @Override
    public void dealt(Hit hit) {
        LivingEntity t = hit.victim();
        Location at = Ctx.middle(t);
        if (hiddenUntil != Long.MIN_VALUE && hit.kind() != Hit.Kind.ZONE) emerge(true);
        if (!hit.basic()) return;
        if (ctx.marked(t, "back")) {
            ctx.unmark(t, "back");
            // a cut from behind: the shadow bites deep, a beat of stillness, a white crack
            Fx.sound(at, Sound.ENTITY_PLAYER_ATTACK_CRIT, 1f, 0.6f);
            Fx.sound(at, Sound.ENTITY_PHANTOM_BITE, 0.8f, 0.6f);
            Fx.sound(at, Sound.BLOCK_SCULK_BREAK, 1f, 0.5f);
            Fx.sound(at, "shadow.cut", 1f, 1f);
            // the cut in layers: a dusk flash, a crescent of shadow through the back, ink and a white edge spraying,
            // a ring of ink on the ground, then ink motes hanging where it happened
            Vector away = ToolsB.away(ctx.player().getLocation(), t.getLocation());
            crescent(at.clone().add(0, 0.3, 0), away, 1.4f, -0.45f, 7);
            Fx.particle(at, Particle.SQUID_INK, 10, 0.2, 0.08);
            cutFx(VfxWorld.active(ctx), ctx.spec().palette(), VfxWorld.v(at), VfxWorld.v(ctx.player().getEyeLocation()), false);
            Fx.hitStop(ctx, t, 3, away.clone().multiply(0.55).setY(0.3));
        } else {
            Fx.particle(at, Particle.LARGE_SMOKE, 6, 0.2, 0.02);
            Fx.dust(at, DUSK, 1.2f, 6, 0.25);
            ToolsB.fade(at, HAZE, INK, 1f, 5, 0.25);
            Fx.soundVaried(at, Sound.BLOCK_SCULK_HIT, 0.9f, 0.7f);
        }
    }

    // ------------------------------------------------------------------------------------------
    // Active: 그림자 숨기
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        if (hiddenUntil != Long.MIN_VALUE) return Result.fail("이미 숨어 있음");
        Player me = ctx.player();
        int ticks = p.ticks("hide_seconds");
        hiddenUntil = ctx.now() + ticks;
        Location at = me.getLocation();
        for (Player o : ctx.audience()) if (!o.equals(me) && ctx.isEnemy(o)) ctx.hideFrom(o, me, ticks);
        // sinking into its own shadow: ink and smoke up from the ground, a muffled whoosh
        Fx.sound(at, Sound.ENTITY_PHANTOM_SWOOP, 0.8f, 0.6f);
        Fx.sound(at, Sound.BLOCK_SCULK_SPREAD, 1f, 0.6f);
        Fx.sound(at, Sound.ENTITY_ENDERMAN_TELEPORT, 0.4f, 0.5f);
        Fx.sound(at, "shadow.hide", 1f, 1f);
        // sinking: the body's colour draining down into its own shadow, smoke closing over it
        hideFx(VfxWorld.active(ctx), ctx.spec().palette(), VfxWorld.v(at));
        ctx.flash("<#5b4b8a>그림자 속");
        return Result.ok();
    }

    /** Out of the shadow (struck from it, or its time up). */
    private void emerge(boolean struck) {
        hiddenUntil = Long.MIN_VALUE;
        ctx.host().illusions().release(ctx.owner());
        Player me = ctx.player();
        Location at = me.getLocation().add(0, 1, 0);
        emergeFx(VfxWorld.active(ctx), ctx.spec().palette(), VfxWorld.v(me.getLocation()), struck);
        Fx.sound(at, Sound.ENTITY_PHANTOM_FLAP, 0.8f, struck ? 0.5f : 0.9f);
        if (struck) {
            Fx.sound(at, Sound.ENTITY_WARDEN_ATTACK_IMPACT, 0.6f, 1.4f);
            Fx.sound(at, "shadow.hide", 0.8f, 1.5f);
        }
    }

    @Override
    public void end() {
        hiddenUntil = Long.MIN_VALUE;
    }

    // ------------------------------------------------------------------------------------------
    // Ultimate: 처형
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        List<LivingEntity> targets = new ArrayList<>();
        for (LivingEntity t : ctx.enemiesNear(me.getLocation(), p.num("execute_range")))
            if (ctx.host().decoys().decoy(t) == null) targets.add(t);
        if (targets.isEmpty()) return Result.fail("가까운 적이 없음");
        targets.sort(java.util.Comparator.comparingDouble(t -> t.getLocation().distanceSquared(me.getLocation())));
        if (targets.size() > 3) targets = targets.subList(0, 3);
        List<LivingEntity> marks = targets;
        int cuts = p.integer("execute_cuts"), gap = p.ticks("execute_gap");
        Location from = me.getLocation();
        Sink fx = VfxWorld.ult(ctx);
        Fx.particle(from.clone().add(0, 1, 0), Particle.LARGE_SMOKE, 12, 0.35, 0.03);
        Fx.sound(from, Sound.ENTITY_PHANTOM_SWOOP, 1f, 0.5f);
        Fx.sound(from, "shadow.execute", 1.4f, 1.1f);
        ctx.repeat(cuts, gap, (task, i) -> {
            LivingEntity t = marks.get(i % marks.size());
            if (!t.isValid() || !ctx.isEnemy(t)) {
                for (LivingEntity o : marks) if (o.isValid() && ctx.isEnemy(o)) t = o;
            }
            if (t.isValid() && ctx.isEnemy(t)) strike(t, i, i == cuts - 1, fx);
        }).then(() -> emerge(false));
        return Result.ok();
    }

    /** A free spot a step behind t (or to its sides), clear of its body and of walls; null when there is none. */
    private Location behindOf(LivingEntity t, Vector face) {
        double clear = t.getWidth() / 2 + 0.7;
        for (double side : new double[]{0, 1, -1}) {
            Vector off = face.clone().multiply(-1.3).add(new Vector(-face.getZ(), 0, face.getX()).multiply(side * 1.2));
            Location s = ctx.standAt(t.getLocation().add(off));
            if (s == null || !ctx.host().inArena(s)) continue;
            double dx = s.getX() - t.getX(), dz = s.getZ() - t.getZ();
            if (Math.hypot(dx, dz) >= clear) return s;
        }
        return null;
    }

    /** One blink behind t and a cut through it; the last cut is the big one. */
    private void strike(LivingEntity t, int n, boolean last, Sink fx) {
        Player me = ctx.player();
        if (!me.isValid()) return;
        Vector face = t.getLocation().getDirection().setY(0);
        if (face.lengthSquared() < 1e-6) face = new Vector(0, 0, 1);
        face.normalize();
        Location spot = behindOf(t, face);
        Palette pal = ctx.spec().palette();
        if (spot != null) {
            Vfx.dash(fx, VfxWorld.v(me.getLocation()), VfxWorld.v(spot), pal, 1.8);
            spot.setDirection(Ctx.middle(t).toVector().subtract(spot.clone().add(0, 1.6, 0).toVector()));
            ctx.teleport(me, spot);
            me.setFallDistance(0);
        } else if (me.getLocation().distanceSquared(t.getLocation()) > 16) return;
        Location at = Ctx.middle(t);
        ctx.damage(t, p.num("execute_damage"), Hit.Kind.ULTIMATE);
        Fx.sound(at, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.2f, 0.5f + n * 0.1f);
        Fx.sound(at, "shadow.cut", 1.1f, 0.9f + n * 0.1f);
        if (t instanceof Player tp) Fx.shake(tp);
        // each cut: a crescent of shadow through the body, the blow bursting out its front, a spray of ink
        crescent(at.clone().add(0, 0.4, 0), face, last ? 2.6f : 1.6f, n % 2 == 0 ? 0.4f : -0.4f, 8);
        Fx.particle(at, Particle.SQUID_INK, 10, 0.3, 0.1);
        V mid = VfxWorld.v(at), eye = VfxWorld.v(me.getEyeLocation());
        fx.later(1, () -> cutFx(fx, pal, mid, eye, last));
        if (!last) {
            Fx.hitStop(ctx, t, 2, null);
            return;
        }
        Fx.sound(at, Sound.ENTITY_WARDEN_ATTACK_IMPACT, 1.2f, 0.8f);
        Fx.hitStop(ctx, t, 5, face.clone().multiply(0.7).setY(0.35));
    }

    @Override
    public void killed(LivingEntity victim) {
        Location at = Ctx.middle(victim);
        Fx.particle(at, Particle.LARGE_SMOKE, 16, 0.4, 0.05);
        Fx.sound(at, Sound.ENTITY_PHANTOM_DEATH, 0.8f, 0.6f);
        emergeFx(VfxWorld.active(ctx), ctx.spec().palette(), VfxWorld.v(victim.getLocation()), true);
    }

    // ------------------------------------------------------------------------------------------
    // the look (pure: drawn into the world, or recorded by the preview)
    // ------------------------------------------------------------------------------------------

    /** A cut landing (from behind, or the execution's): the blow bursting out the body's front, a slash of light across it. */
    static void cutFx(Sink s, Palette p, V mid, V from, boolean big) {
        Vfx.strike(s, mid, from, p, big ? 2 : 1.1);
        V along = mid.sub(from).flat().norm();
        Vfx.mark(s, mid, from.sub(mid), new V(-along.z(), 0.6, along.x()), p, big ? 2.4 : 1.6, big);
        if (big) s.later(2, () -> Vfx.shockwave(s, mid.up(-0.95), p, 3.2, 5));
    }

    /** Sinking into its own shadow: dark motes drawn down from the body into the feet, smoke closing over, a thin ring. */
    static void hideFx(Sink s, Palette p, V feet) {
        for (int i = 0; i < 24; i++) {
            V d = V.random().flat().mul(0.4);
            V from = feet.add(d).up(0.2 + 1.7 * (i / 24.0));
            s.trail(from, feet.add(d, 1.6).up(0.05), i % 4 == 0 ? p.core() : p.body(), 5 + i % 4);
        }
        s.spawn(Vfx.Kind.LARGE_SMOKE, feet.up(0.9), 14, 0.35, 0.02, 0);
        s.later(1, () -> Vfx.vortex(s, feet, p, 0.8, 2, 6));
        s.later(6, () -> Vfx.pulse(s, feet.up(0.08), V.UP, p, 1.6, 4));
        s.later(4, () -> s.spawn(Vfx.Kind.SMOKE, feet.up(0.1), 10, 0.4, 0.01, 0));
    }

    /** Out of the shadow: smoke and ink thrown off, a ring of dark (struck: a burst, the dark flung wide). */
    static void emergeFx(Sink s, Palette p, V feet, boolean struck) {
        V mid = feet.up(1);
        s.spawn(Vfx.Kind.LARGE_SMOKE, mid, struck ? 14 : 8, 0.35, 0.04, 0);
        for (int i = 0; i < (struck ? 18 : 10); i++) {
            V d = V.random();
            s.trail(mid.add(d, 0.3), mid.add(d, struck ? 1.8 : 1.1), i % 3 == 0 ? p.core() : p.edge(), 6);
        }
        if (struck) Vfx.pulse(s, feet.up(0.15), V.UP, p, 2.2, 4);
    }
}
