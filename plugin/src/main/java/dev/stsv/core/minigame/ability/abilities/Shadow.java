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

/**
 * 그림자 (shadow): a scythe of living shadow; it is never in front of you.
 * <ul>
 *   <li>passive 등 뒤: weapon hits from behind (the back quarter) cut deeper. Its holder sees a faint mark on the back of
 *       an enemy in reach whose back is to them</li>
 *   <li>active 그림자 숨기: gone from every enemy's sight (name too) for a few seconds; only someone very close sees the
 *       shadow pooling at its feet. A hit brings them back out, with a burst of black smoke</li>
 *   <li>ultimate 처형: the weakest wounded enemy in range is marked (they hear it, everyone sees the mark), the shadow
 *       sinks into the ground and rises behind them with one great cut</li>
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
            Fx.shake(ctx.player());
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

    private static double maxHealth(LivingEntity t) {
        AttributeInstance a = t.getAttribute(Attribute.MAX_HEALTH);
        return a == null ? 20 : a.getValue();
    }

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        LivingEntity target = null;
        double low = Double.MAX_VALUE, cut = p.num("execute_below") / 100.0;
        for (LivingEntity t : ctx.enemiesNear(me.getLocation(), p.num("execute_range"))) {
            if (ctx.host().decoys().decoy(t) != null || t.getHealth() >= maxHealth(t) * cut) continue;
            if (t.getHealth() < low) {
                low = t.getHealth();
                target = t;
            }
        }
        if (target == null) return Result.fail("약한 적이 없음");
        LivingEntity t = target;
        int wait = p.ticks("execute_warning");
        Location from = me.getLocation();
        // the mark: a ring of ink under the victim, a whisper in their ear; the shadow sinks away
        Fx.sound(t.getLocation(), Sound.ENTITY_EVOKER_PREPARE_ATTACK, 1f, 0.6f);
        Fx.sound(t.getLocation(), "shadow.mark", 1.2f, 1f);
        if (t instanceof Player tp) {
            tp.playSound(tp, Sound.ENTITY_WARDEN_HEARTBEAT, 1f, 1.2f);
            Fx.shake(tp);
        }
        // the marked one's screen goes dusk for a blink; a ring of ink closes on them; the execution's swell starts
        // just early enough that its cut lands with the blade
        ToolsB.flash(ctx, t.getLocation(), 1.5, DUSK);
        ToolsB.ringModel(ctx, t.getLocation().add(0, 0.06, 0), RING, Material.BLACK_CARPET, 2.2, 0.6, wait, wait + 2);
        ctx.later(Math.max(0, wait - 8), () -> {
            if (t.isValid()) Fx.sound(t.getLocation(), "shadow.execute", 1.6f, 1f);
        });
        Fx.particle(from.clone().add(0, 1, 0), Particle.LARGE_SMOKE, 30, 0.35, 0.03);
        Fx.particle(from.clone().add(0, 0.5, 0), Particle.SQUID_INK, 24, 0.3, 0.05);
        Fx.sound(from, Sound.ENTITY_PHANTOM_SWOOP, 1f, 0.5f);
        for (Player o : ctx.audience()) if (!o.equals(me) && ctx.isEnemy(o)) ctx.hideFrom(o, me, wait + 1);
        ctx.repeat(wait, 1, (task, i) -> {
            if (!t.isValid()) return;
            Location feet = t.getLocation().add(0, 0.1, 0);
            Fx.ring(feet, 1.3 - i * 0.05, 16, i % 2 == 0 ? DUSK : INK, 1.3f);
            Fx.dust(Ctx.middle(t), INK, 1.2f, 3, 0.35);
            Fx.line(Ctx.middle(me), Ctx.middle(t), 0.8, DUSK, 0.6f);
            if (i % 2 == 0) ToolsB.fade(t.getLocation().add(0, t.getHeight() + 0.3, 0), EDGE, INK, 0.9f, 2, 0.1);
        }).then(() -> strike(t));
        return Result.ok();
    }

    private void strike(LivingEntity t) {
        Player me = ctx.player();
        if (!me.isValid()) return;
        if (!t.isValid() || !ctx.isEnemy(t)) {
            emerge(false);
            return;
        }
        Vector face = t.getLocation().getDirection().setY(0);
        if (face.lengthSquared() < 1e-6) face = new Vector(0, 0, 1);
        face.normalize();
        Location spot = null;
        for (double side : new double[]{0, 1, -1}) {
            Vector off = face.clone().multiply(-1.3).add(new Vector(-face.getZ(), 0, face.getX()).multiply(side * 1.2));
            Location s = ctx.standAt(t.getLocation().add(off));
            if (s != null && ctx.host().inArena(s)) {
                spot = s;
                break;
            }
        }
        if (spot == null) spot = t.getLocation();
        spot.setDirection(Ctx.middle(t).toVector().subtract(spot.clone().add(0, 1.6, 0).toVector()));
        ctx.teleport(me, spot);
        me.setFallDistance(0);
        emerge(true);
        Location at = Ctx.middle(t);
        ctx.damage(t, p.num("execute_damage"), Hit.Kind.ULTIMATE);
        // the cut: a great crescent of shadow with a white edge through the victim, the world holding still a moment
        Vector right = new Vector(-face.getZ(), 0, face.getX());
        for (int k = -8; k <= 8; k++) {
            double a = k / 8.0;
            Location s = at.clone().add(right.clone().multiply(a * 1.6)).add(0, -a * 0.9 + (1 - a * a) * 0.35, 0).add(face.clone().multiply((1 - a * a) * 0.5));
            Fx.dust(s, Math.abs(k) % 3 == 0 ? EDGE : DUSK, 1.6f, 2, 0.05);
            Fx.dust(s.clone().add(face.clone().multiply(-0.15)), INK, 1.8f, 1, 0.05);
        }
        Fx.sound(at, Sound.ENTITY_WARDEN_ATTACK_IMPACT, 1.2f, 0.8f);
        Fx.sound(at, Sound.ENTITY_PLAYER_ATTACK_CRIT, 1.2f, 0.5f);
        Fx.sound(at, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.2f, 0.45f);
        Fx.particle(at, Particle.FLASH, 1, 0, 0, EDGE);
        Fx.particle(at, Particle.SQUID_INK, 30, 0.35, 0.12);
        Fx.particle(at, Particle.SWEEP_ATTACK, 3, 0.4, 0);
        // the signature: everyone near sees the world flash dusk, a great crescent hangs through the victim, ink rings
        // spread over the ground and the floor cracks; the victim hangs still, then ink lingers where they stood
        ToolsB.flash(ctx, at, 8, DUSK);
        crescent(at.clone().add(0, 0.6, 0), face, 2.6f, 0.4f, 12);
        ToolsB.ringModel(ctx, t.getLocation().add(0, 0.06, 0), RING, Material.BLACK_CARPET, 0.4, 3.2, 6, 20);
        ctx.later(2, () -> ToolsB.shock(ctx, t.getLocation().add(0, 0.15, 0), 0.5, 3.5, 6, EDGE, INK, 1.5f));
        ToolsB.crack(t.getLocation(), 24, 0.6);
        ToolsB.chunks(ctx, t.getLocation(), null, 4, 0.3, 14);
        ToolsB.motes(ctx, at, INK, HAZE, 0.6, 60);
        ToolsB.aura(ctx, me, DUSK, INK, 40);
        Fx.shakeAround(at, 6, ctx.audience());
        Fx.hitStop(ctx, t, 6, face.clone().multiply(0.7).setY(0.35));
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
