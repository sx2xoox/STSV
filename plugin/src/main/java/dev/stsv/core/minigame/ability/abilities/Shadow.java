package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Models;
import dev.stsv.core.minigame.ability.kit.Result;
import org.bukkit.Color;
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

    private static final String RING = "ability_fx_shadow_ring", CRESCENT = "ability_fx_shadow_crescent";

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
                ToolsB.fade(blade, DUSK, INK, 0.9f, 1, 0.15);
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
        Fx.slash(me, DUSK, 2.6, true);
        Fx.slash(me, INK, 2.2, true);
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
            Fx.particle(at, Particle.FLASH, 1, 0, 0, DUSK);
            Vector away = ToolsB.away(ctx.player().getLocation(), t.getLocation());
            crescent(at.clone().add(0, 0.3, 0), away, 1.4f, -0.45f, 7);
            Fx.dust(at, EDGE, 0.9f, 10, 0.4);
            Fx.particle(at, Particle.SQUID_INK, 10, 0.2, 0.08);
            ctx.later(1, () -> ToolsB.fade(at, EDGE, INK, 1.3f, 10, 0.35));
            ToolsB.ringModel(ctx, t.getLocation().add(0, 0.06, 0), RING, Material.BLACK_CARPET, 0.3, 1.5, 4, 14);
            ToolsB.motes(ctx, at, INK, DUSK, 0.35, 30);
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
        // sinking: a ring of ink closing on the feet, the body's colour draining down into it
        ToolsB.ringModel(ctx, at.clone().add(0, 0.06, 0), RING, Material.BLACK_CARPET, 1.6, 0.2, 8, 10);
        for (int k = 0; k < 4; k++) {
            int kk = k;
            ctx.later(k, () -> ToolsB.fade(at.clone().add(0, 1.6 - kk * 0.45, 0), DUSK, INK, 1.4f, 6, 0.3));
        }
        Fx.particle(at.clone().add(0, 1, 0), Particle.LARGE_SMOKE, 30, 0.35, 0.03);
        Fx.particle(at.clone().add(0, 0.6, 0), Particle.SQUID_INK, 20, 0.3, 0.05);
        Fx.ring(at.clone().add(0, 0.1, 0), 1.1, 18, DUSK, 1.4f);
        ctx.flash("<#5b4b8a>그림자 속");
        return Result.ok();
    }

    /** Out of the shadow (struck from it, or its time up). */
    private void emerge(boolean struck) {
        hiddenUntil = Long.MIN_VALUE;
        ctx.host().illusions().release(ctx.owner());
        Player me = ctx.player();
        Location at = me.getLocation().add(0, 1, 0);
        Fx.particle(at, Particle.LARGE_SMOKE, struck ? 24 : 12, 0.35, 0.04);
        Fx.dust(at, INK, 1.6f, struck ? 16 : 8, 0.4);
        Fx.sound(at, Sound.ENTITY_PHANTOM_FLAP, 0.8f, struck ? 0.5f : 0.9f);
        if (struck) {
            Fx.sound(at, Sound.ENTITY_WARDEN_ATTACK_IMPACT, 0.6f, 1.4f);
            Fx.sound(at, "shadow.hide", 0.8f, 1.5f);
            ToolsB.shock(ctx, me.getLocation().add(0, 0.15, 0), 0.3, 2.0, 4, INK, DUSK, 1.3f);
        }
        ToolsB.fade(at, INK, HAZE, 1.2f, struck ? 12 : 6, 0.4);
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
        Fx.particle(from.clone().add(0, 1, 0), Particle.LARGE_SMOKE, 20, 0.35, 0.03);
        Fx.sound(from, Sound.ENTITY_PHANTOM_SWOOP, 1f, 0.5f);
        Fx.sound(from, "shadow.execute", 1.4f, 1.1f);
        ctx.repeat(cuts, gap, (task, i) -> {
            LivingEntity t = marks.get(i % marks.size());
            if (!t.isValid() || !ctx.isEnemy(t)) {
                for (LivingEntity o : marks) if (o.isValid() && ctx.isEnemy(o)) t = o;
            }
            if (t.isValid() && ctx.isEnemy(t)) strike(t, i, i == cuts - 1);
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
    private void strike(LivingEntity t, int n, boolean last) {
        Player me = ctx.player();
        if (!me.isValid()) return;
        Vector face = t.getLocation().getDirection().setY(0);
        if (face.lengthSquared() < 1e-6) face = new Vector(0, 0, 1);
        face.normalize();
        Location spot = behindOf(t, face);
        if (spot != null) {
            Fx.particle(me.getLocation().add(0, 1, 0), Particle.LARGE_SMOKE, 10, 0.3, 0.02);
            spot.setDirection(Ctx.middle(t).toVector().subtract(spot.clone().add(0, 1.6, 0).toVector()));
            ctx.teleport(me, spot);
            me.setFallDistance(0);
        } else if (me.getLocation().distanceSquared(t.getLocation()) > 16) return;
        Location at = Ctx.middle(t);
        ctx.damage(t, p.num("execute_damage"), Hit.Kind.ULTIMATE);
        Fx.sound(at, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.2f, 0.5f + n * 0.1f);
        Fx.sound(at, "shadow.cut", 1.1f, 0.9f + n * 0.1f);
        if (t instanceof Player tp) Fx.shake(tp);
        // each cut in two layers: a crescent of shadow through the body, a spray of ink
        crescent(at.clone().add(0, 0.4, 0), face, last ? 2.6f : 1.6f, n % 2 == 0 ? 0.4f : -0.4f, 8);
        Fx.particle(at, Particle.SQUID_INK, 16, 0.3, 0.1);
        if (!last) {
            Fx.hitStop(ctx, t, 2, null);
            return;
        }
        Fx.sound(at, Sound.ENTITY_WARDEN_ATTACK_IMPACT, 1.2f, 0.8f);
        ToolsB.ringModel(ctx, t.getLocation().add(0, 0.06, 0), RING, Material.BLACK_CARPET, 0.4, 3.2, 6, 14);
        Fx.hitStop(ctx, t, 5, face.clone().multiply(0.7).setY(0.35));
    }

    @Override
    public void killed(LivingEntity victim) {
        Location at = Ctx.middle(victim);
        Fx.particle(at, Particle.LARGE_SMOKE, 40, 0.4, 0.05);
        Fx.dust(at, DUSK, 1.8f, 20, 0.6);
        Fx.sound(at, Sound.ENTITY_PHANTOM_DEATH, 0.8f, 0.6f);
        ToolsB.ringModel(ctx, victim.getLocation().add(0, 0.06, 0), RING, Material.BLACK_CARPET, 0.3, 2.0, 6, 24);
        ToolsB.motes(ctx, at, INK, DUSK, 0.4, 40);
    }
}
