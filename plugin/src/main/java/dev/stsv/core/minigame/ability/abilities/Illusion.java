package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Clone;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Projectile;
import dev.stsv.core.minigame.ability.kit.Result;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 환영술사 (illusion): a wand of trembling violet crystal; nobody is sure where its holder is. Every trick here is seen
 * by one viewer only (an enemy) and never moves a hit box: the real body is always where it is, spectators see the truth,
 * and every trick is short.
 * <ul>
 *   <li>passive 흔들림: now and then, the enemy who just hit them sees them stagger back from the blow, while the real
 *       one has slipped a step aside, unseen by that enemy for a blink</li>
 *   <li>active 환영 분산: every enemy sees a different copy of them run off a different way, and none of them sees the
 *       real one for a moment (attacking ends it)</li>
 *   <li>ultimate 모두가 나: for a few seconds every enemy sees everybody else as them, name and all; a hit on any of
 *       those still lands on whoever is really there</li>
 * </ul>
 * Colour language: lilac, white, a deep violet haze; sounds come twice (an echo).
 */
public final class Illusion extends Ability {

    private static final int LILAC = 0xCE93D8, WHITE = 0xFFFFFF, HAZE = 0x6A4C93;

    private final List<Clone> fakes = new ArrayList<>();
    private long shakeReady, blurUntil = Long.MIN_VALUE, allUntil = Long.MIN_VALUE;

    /** A sound and its echo a moment later, softer and a little lower. */
    private void echo(Location at, Sound s, float volume, float pitch) {
        Fx.sound(at, s, volume, pitch);
        ctx.later(4, () -> Fx.sound(at, s, volume * 0.45f, pitch * 0.92f));
    }

    @Override
    public void swing() {
        echo(ctx.player().getLocation(), Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 0.3f, 1.8f);
        unblur();
    }

    @Override
    public void bolt(Projectile shot) {
        shot.look(at -> ctx.block(at, Material.PURPLE_STAINED_GLASS.createBlockData(), 0.2f, true)).spin(35)
                .trail(at -> {
                    Fx.dust(at, LILAC, 0.9f, 1, 0.03);
                    // its afterimage, a beat behind
                    ctx.later(3, () -> Fx.dust(at, WHITE, 0.6f, 1, 0.08));
                })
                .onEnd(at -> {
                    Fx.dust(at, LILAC, 1f, 6, 0.2);
                    Fx.particle(at, Particle.WITCH, 3, 0.1, 0.02);
                });
    }

    @Override
    public void dealt(Hit hit) {
        unblur();
        if (!hit.basic()) return;
        Location at = Ctx.middle(hit.victim());
        Fx.dust(at, LILAC, 1.1f, 6, 0.25);
        Fx.particle(at, Particle.WITCH, 3, 0.15, 0.02);
        echo(at, Sound.BLOCK_AMETHYST_BLOCK_HIT, 0.6f, 1.5f);
    }

    /** Every enemy player in the match (who can be fooled), or just the owner where there is none (practice). */
    private List<Player> viewers() {
        List<Player> out = new ArrayList<>();
        for (Player o : ctx.audience()) if (!o.equals(ctx.player()) && ctx.isEnemy(o)) out.add(o);
        return out;
    }

    /** Where a fake can stand a step on from at going dir, or null. */
    private Location step(Location at, Vector dir) {
        Location to = ctx.standAt(at.clone().add(dir));
        if (to == null || Math.abs(to.getY() - at.getY()) > 1.1 || !ctx.host().inArena(to)) return null;
        return to;
    }

    // ------------------------------------------------------------------------------------------
    // 흔들림
    // ------------------------------------------------------------------------------------------

    @Override
    public void taken(Hit hit) {
        if (!(hit.by() instanceof Player by) || !ctx.isEnemy(by) || ctx.now() < shakeReady) return;
        if (ThreadLocalRandom.current().nextDouble(100) >= p.num("shake_chance")) return;
        shakeReady = ctx.now() + p.ticks("shake_cooldown");
        Player me = ctx.player();
        Location at = me.getLocation();
        Vector away = at.toVector().subtract(by.getLocation().toVector()).setY(0);
        if (away.lengthSquared() < 1e-4) away = at.getDirection().setY(0);
        if (away.lengthSquared() < 1e-4) away = new Vector(0, 0, 1);
        away.normalize();
        Vector side = new Vector(-away.getZ(), 0, away.getX()).multiply(ThreadLocalRandom.current().nextBoolean() ? 1 : -1);
        int life = p.ticks("shake_seconds");
        // the one who hit sees "me" reel back from the blow...
        Clone fake = ctx.clone(me, at).onlyFor(List.of(by)).life(life + 6).spawn();
        ctx.hideFrom(by, me, life);
        Vector back = away.clone();
        ctx.repeat(life, 1, (task, i) -> {
            if (!fake.alive()) return;
            Location now = fake.location();
            Location next = step(now, back.clone().multiply(0.16 - i * 0.008).add(side.clone().multiply(0.04 * Math.sin(i * 0.9))));
            if (next == null) return;
            next.setYaw(at.getYaw() + (float) (12 * Math.sin(i * 0.8)));
            next.setPitch(18);
            fake.move(next);
        }).then(() -> fake.remove(false));
        // ...while the real one has slipped a step aside
        Location aside = ctx.blinkSpot(at, side, p.num("shake_step"), false);
        if (aside == null) aside = ctx.blinkSpot(at, side.clone().multiply(-1), p.num("shake_step"), false);
        if (aside != null) {
            aside.setYaw(at.getYaw());
            aside.setPitch(at.getPitch());
            ctx.teleport(me, aside);
        }
        echo(at, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 0.8f, 1.2f);
        Fx.dust(at.clone().add(0, 1, 0), LILAC, 1f, 6, 0.3);
    }

    // ------------------------------------------------------------------------------------------
    // 환영 분산
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        Player me = ctx.player();
        Location at = me.getLocation();
        int ticks = p.ticks("scatter_seconds");
        double speed = p.num("scatter_speed") / 20.0;
        List<Player> viewers = viewers();
        List<Player> shownTo = viewers.isEmpty() ? List.of(me) : viewers;
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (int k = 0; k < shownTo.size(); k++) {
            Player v = shownTo.get(k);
            Vector dir = v.equals(me) ? at.getDirection().setY(0) : at.toVector().subtract(v.getLocation().toVector()).setY(0);
            if (dir.lengthSquared() < 1e-4) dir = new Vector(1, 0, 0);
            double angle = Math.toRadians((k - (shownTo.size() - 1) / 2.0) * 55 + rnd.nextDouble(-25, 25));
            Vector run = turn(dir.normalize(), angle);
            Clone c = ctx.clone(me, at).onlyFor(List.of(v)).life(ticks + 10).spawn();
            fakes.add(c);
            run(c, run, speed, ticks);
        }
        for (Player v : viewers) ctx.hideFrom(v, me, ticks);
        if (!viewers.isEmpty()) blurUntil = ctx.now() + ticks;
        echo(at, Sound.ENTITY_ILLUSIONER_CAST_SPELL, 1f, 1.3f);
        Fx.sound(at, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 1f, 0.9f);
        Fx.particle(at.clone().add(0, 1, 0), Particle.FLASH, 1, 0, 0, LILAC);
        Fx.dust(at.clone().add(0, 1, 0), LILAC, 1.5f, 20, 0.6);
        Fx.dust(at.clone().add(0, 1, 0), HAZE, 2f, 10, 0.8);
        // the real one is only a shimmer in the air while it lasts
        ctx.repeat(ticks / 4, 4, (task, i) -> {
            if (ctx.now() >= blurUntil) return;
            Fx.dust(me.getLocation().add(0, 1, 0), i % 2 == 0 ? LILAC : WHITE, 0.6f, 2, 0.35);
        });
        return Result.ok();
    }

    private static Vector turn(Vector v, double a) {
        double c = Math.cos(a), s = Math.sin(a);
        return new Vector(v.getX() * c - v.getZ() * s, 0, v.getX() * s + v.getZ() * c);
    }

    /** A fake running off along dir (turning aside at walls), gone in a puff at the end. */
    private void run(Clone c, Vector dir, double speed, int ticks) {
        Vector[] way = {dir.clone()};
        ctx.repeat(ticks, 1, (task, i) -> {
            if (!c.alive()) return;
            Location now = c.location();
            Location next = step(now, way[0].clone().multiply(speed));
            if (next == null) {
                way[0] = turn(way[0], ThreadLocalRandom.current().nextBoolean() ? 1.1 : -1.1);
                return;
            }
            next.setDirection(way[0]);
            next.setPitch(0);
            c.move(next);
        }).then(() -> {
            c.remove(false);
            fakes.remove(c);
        });
    }

    private void unblur() {
        if (ctx.now() >= blurUntil) return;
        blurUntil = Long.MIN_VALUE;
        if (ctx.now() < allUntil) return;          // the ultimate's hidings run on; its own end shows them
        ctx.host().illusions().release(ctx.owner());
        for (Clone c : new ArrayList<>(fakes)) c.remove(false);
        fakes.clear();
        Fx.dust(ctx.player().getLocation().add(0, 1, 0), LILAC, 1.2f, 10, 0.4);
        echo(ctx.player().getLocation(), Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 0.6f, 1.6f);
    }

    // ------------------------------------------------------------------------------------------
    // 모두가 나
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        int ticks = p.ticks("all_seconds");
        List<Player> viewers = viewers();
        boolean practice = viewers.isEmpty();
        List<LivingEntity> others = new ArrayList<>();
        for (LivingEntity t : ctx.enemies()) {
            if (ctx.host().decoys().decoy(t) != null || ctx.host().decoys().real(t) != null) continue;   // someone's copy
            if (practice == (t instanceof Player)) continue;     // a match: the players; practice: the dummies
            others.add(t);
        }
        if (others.isEmpty()) return Result.fail("속일 사람이 없음");
        allUntil = ctx.now() + ticks;
        for (LivingEntity o : others) {
            List<Player> see = new ArrayList<>();
            if (practice) see.add(me);
            else for (Player v : viewers) if (!v.equals(o)) see.add(v);
            if (see.isEmpty()) continue;
            Clone c = ctx.clone(me, o.getLocation()).standIn(o).onlyFor(see).life(ticks + 2).spawn();
            c.entity().setGravity(false);
            for (Player v : see) ctx.hideFrom(v, o, ticks);
            Fx.dust(Ctx.middle(o), LILAC, 1.4f, 10, 0.4);
            ctx.repeat(ticks, 1, (task, i) -> {
                if (!c.alive()) return;
                if (!o.isValid() || !ctx.isEnemy(o)) {
                    c.remove(false);
                    task.cancel();
                    return;
                }
                c.move(o.getLocation());
                if (i % 10 == 0) Fx.dust(o.getLocation().add(0, 0.1, 0), HAZE, 0.8f, 2, 0.3);
            }).then(() -> c.remove(false));
        }
        Location at = me.getLocation();
        echo(at, Sound.ENTITY_ILLUSIONER_PREPARE_MIRROR, 1.5f, 1f);
        Fx.sound(at, Sound.BLOCK_BEACON_ACTIVATE, 1f, 1.8f);
        Fx.particle(at.clone().add(0, 1, 0), Particle.FLASH, 1, 0, 0, LILAC);
        Fx.ring(at.clone().add(0, 0.2, 0), 3, 36, LILAC, 1.4f);
        for (Player v : practice ? List.of(me) : viewers) {
            v.playSound(v, Sound.ENTITY_ILLUSIONER_CAST_SPELL, 1f, 0.7f);
            Fx.shake(v);
        }
        ctx.later(ticks, () -> echo(me.getLocation(), Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 1f, 0.8f));
        return Result.ok();
    }

    @Override
    public void end() {
        for (Clone c : fakes) c.remove(true);
        fakes.clear();
    }
}
