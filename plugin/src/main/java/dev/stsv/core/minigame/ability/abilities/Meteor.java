package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Models;
import dev.stsv.core.minigame.ability.kit.Projectile;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 유성술사 (meteor): a star-tipped staff; the sky answers it.
 * <ul>
 *   <li>passive 별자국: the staff's bolts and the falling star leave a star mark on an enemy (a little star turning over
 *       their head, bigger with each mark); the last mark bursts it</li>
 *   <li>active 별똥: a warning circle where they look, and a star already streaking down out of the sky towards it,
 *       landing as the warning fills: damage, a shove, a mark</li>
 *   <li>ultimate 유성우: the sky over a wide circle turns pink and stars rain into it, each one with its own small
 *       warning circle</li>
 * </ul>
 * Colour language: rose pink, white star-light, a deep night blue.
 */
public final class Meteor extends Ability {

    private static final int PINK = 0xFF6F91, WHITE = 0xFFFFFF, NIGHT = 0x2B2D6E, BLUSH = 0xFFC2D1;

    /** A star mark on someone: how many, until when, the little star over their head. */
    private static final class Mark {
        int stacks;
        long until;
        ItemDisplay star;
    }

    private final Map<UUID, Mark> marks = new HashMap<>();

    // ------------------------------------------------------------------------------------------
    // The weapon and the marks
    // ------------------------------------------------------------------------------------------

    @Override
    public void swing() {
        Fx.soundVaried(ctx.player().getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.35f, 1.7f);
    }

    @Override
    public void bolt(Projectile shot) {
        shot.look(at -> {
                    ItemDisplay d = Models.show(ctx, at, "ability_fx_star", Material.PINK_STAINED_GLASS, 0.3f);
                    d.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
                    return d;
                }).spin(30)
                .trail(at -> {
                    Fx.dust(at, PINK, 0.9f, 1, 0.04);
                    if (ThreadLocalRandom.current().nextInt(3) == 0) Fx.particle(at, Particle.END_ROD, 1, 0.03, 0.005);
                })
                .onEnd(at -> {
                    Fx.dust(at, BLUSH, 0.8f, 5, 0.15);
                    Fx.particle(at, Particle.FIREWORK, 2, 0.05, 0.04);
                });
    }

    @Override
    public void dealt(Hit hit) {
        LivingEntity t = hit.victim();
        if (hit.basic()) {
            Location at = Ctx.middle(t);
            Fx.dust(at, PINK, 1f, 6, 0.25);
            Fx.particle(at, Particle.END_ROD, 3, 0.15, 0.04);
            Fx.sound(at, Sound.BLOCK_AMETHYST_BLOCK_HIT, 0.6f, 1.8f);
        }
        if ((hit.basic() || hit.kind() == Hit.Kind.ACTIVE) && t.isValid()) mark(t);
    }

    private void mark(LivingEntity t) {
        Mark m = marks.computeIfAbsent(t.getUniqueId(), k -> new Mark());
        m.stacks++;
        m.until = ctx.now() + p.ticks("mark_seconds");
        Location head = t.getLocation().add(0, t.getHeight() + 0.6, 0);
        if (m.star == null || !m.star.isValid()) {
            m.star = Models.show(ctx, head, "ability_fx_star", Material.PINK_STAINED_GLASS, 0.01f);
            ItemDisplay s = m.star;
            ctx.later(1, () -> Models.pose(s, new Vector3f(), new Quaternionf(), 0.45f, 4));
        } else {
            Models.pose(m.star, new Vector3f(), new Quaternionf(), 0.45f + 0.12f * m.stacks, 4);
        }
        Fx.sound(head, Sound.BLOCK_AMETHYST_CLUSTER_PLACE, 0.6f, 1.2f + 0.25f * m.stacks);
        if (m.stacks >= p.integer("mark_max")) {
            drop(t.getUniqueId(), m);
            starburst(t);
        }
    }

    private void drop(UUID id, Mark m) {
        marks.remove(id);
        if (m.star != null && m.star.isValid()) m.star.remove();
    }

    /** Three marks: the star over their head bursts. */
    private void starburst(LivingEntity t) {
        Location at = Ctx.middle(t);
        Fx.sound(at, Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 1f, 1.1f);
        Fx.sound(at, Sound.BLOCK_AMETHYST_BLOCK_BREAK, 1f, 0.8f);
        Fx.sound(at, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.8f, 1.4f);
        Fx.particle(at, Particle.FLASH, 1, 0, 0, PINK);
        Fx.dust(at, PINK, 1.6f, 18, 0.45);
        Fx.dust(at, WHITE, 1f, 10, 0.5);
        Fx.particle(at, Particle.FIREWORK, 14, 0.1, 0.2);
        ctx.damage(t, p.num("mark_damage"), Hit.Kind.PASSIVE);
        Fx.hitStop(ctx, t, 2, null);
    }

    @Override
    public void tick(long now) {
        if (marks.isEmpty() || now % 2 != 0) return;
        for (Iterator<Map.Entry<UUID, Mark>> it = marks.entrySet().iterator(); it.hasNext(); ) {
            Mark m = it.next().getValue();
            LivingEntity t = m.star == null ? null : findTarget(it, m);
            if (t == null) continue;
            Location head = t.getLocation().add(0, t.getHeight() + 0.55 + 0.08 * Math.sin(now * 0.2), 0);
            head.setYaw((now * 9) % 360);
            Models.glide(m.star, head, 2);
            double a = now * 0.25;
            for (int i = 0; i < m.stacks; i++) {
                double b = a + i * Math.PI * 2 / 3;
                Fx.dust(head.clone().add(Math.cos(b) * 0.5, -0.15, Math.sin(b) * 0.5), i == 0 ? WHITE : PINK, 0.7f, 1, 0);
            }
        }
    }

    /** The marked enemy if the mark still holds (else it is taken off). */
    private LivingEntity findTarget(Iterator<Map.Entry<UUID, Mark>> it, Mark m) {
        LivingEntity hit = null;
        for (LivingEntity t : ctx.enemies()) if (marks.get(t.getUniqueId()) == m) hit = t;
        if (hit == null || ctx.now() > m.until) {
            if (m.star != null && m.star.isValid()) {
                Fx.dust(m.star.getLocation(), BLUSH, 0.8f, 6, 0.2);
                m.star.remove();
            }
            it.remove();
            return null;
        }
        return hit;
    }

    // ------------------------------------------------------------------------------------------
    // A star from the sky (the active, and each of the ultimate's)
    // ------------------------------------------------------------------------------------------

    /**
     * A star falls on ground over ticks along from (a point up in the sky), drawn as the meteor model streaking in with
     * its tail behind it, a whistle rising as it comes; then land runs.
     */
    private void fall(Location from, Location ground, int ticks, float size, Runnable land) {
        Vector back = from.toVector().subtract(ground.toVector()).normalize();
        ItemDisplay rock = ctx.track(Models.show(ctx, from, "ability_fx_meteor", Material.MAGMA_BLOCK, 0.01f), ticks + 4);
        Quaternionf turn = Models.upTo(back);
        Location to = ground.clone().add(0, 0.4, 0);
        ctx.later(1, () -> {
            Models.pose(rock, new Vector3f(), turn, size, 3);
            Models.glide(rock, to, ticks - 1);
        });
        ctx.repeat(ticks, 1, (task, i) -> {
            double f = Math.min(1, (i + 1.0) / ticks);
            Location at = from.clone().add(to.toVector().subtract(from.toVector()).multiply(f));
            Fx.dust(at, PINK, size, 3, 0.25);
            Fx.dust(at.clone().add(back.clone().multiply(1.2)), BLUSH, 1.6f, 2, 0.3);
            Fx.particle(at.clone().add(back.clone().multiply(0.6)), Particle.END_ROD, 2, 0.15, 0.02);
            if (i % 2 == 0) Fx.particle(at, Particle.FIREWORK, 1, 0.1, 0.02);
            if (i % 4 == 0) Fx.sound(at, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.6f, 0.6f + 0.9f * (float) f);
        }).then(() -> {
            if (rock.isValid()) rock.remove();
            land.run();
        });
    }

    /** The landing: a crater of star-light, a ring, damage and a shove for everyone in r. */
    private void land(Location at, double r, double damage, Hit.Kind kind, double push, boolean big) {
        Location mid = at.clone().add(0, 0.6, 0);
        Fx.sound(at, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1.4f, big ? 0.6f : 0.8f);
        Fx.sound(at, Sound.BLOCK_AMETHYST_BLOCK_BREAK, 1.2f, 0.6f);
        Fx.sound(at, Sound.ENTITY_GENERIC_EXPLODE, big ? 0.9f : 0.6f, 1.5f);
        Fx.particle(mid, Particle.FLASH, 1, 0, 0, PINK);
        Fx.particle(mid, Particle.EXPLOSION, 1, 0, 0);
        Fx.dust(mid, PINK, 2f, big ? 26 : 16, r * 0.35);
        Fx.dust(mid, WHITE, 1.1f, 12, r * 0.4);
        Fx.dust(at.clone().add(0, 0.2, 0), NIGHT, 1.8f, 8, r * 0.3);
        Fx.particle(mid, Particle.FIREWORK, big ? 22 : 12, 0.2, 0.25);
        Fx.shockwave(at, r, PINK);
        Fx.ring(at.clone().add(0, 0.2, 0), r * 0.55, 18, WHITE, 1f);
        Fx.shakeAround(at, r + (big ? 6 : 3), ctx.audience());
        // the crater glimmers a moment after
        ctx.repeat(8, 3, (task, i) -> {
            Fx.dust(at.clone().add(0, 0.25, 0), i % 2 == 0 ? PINK : BLUSH, 1f, 4, r * 0.35);
            Fx.particle(at.clone().add(0, 0.3, 0), Particle.END_ROD, 1, r * 0.3, 0.01);
        });
        for (LivingEntity t : ctx.enemiesIn(Shape.circle(r), at)) {
            ctx.damage(t, damage, kind);
            Vector away = t.getLocation().toVector().subtract(at.toVector()).setY(0);
            if (away.lengthSquared() < 1e-4) away = new Vector(0, 0, 1);
            Fx.hitStop(ctx, t, big ? 3 : 2, away.normalize().multiply(push).setY(0.35));
        }
    }

    /** A point high up behind and above a spot, for a star to come from. */
    private static Location sky(Location ground, Vector from, double height) {
        Vector side = from.clone().setY(0);
        if (side.lengthSquared() < 1e-6) side = new Vector(0, 0, 1);
        return ground.clone().add(side.normalize().multiply(height * 0.45)).add(0, height, 0);
    }

    @Override
    public Result active() {
        Player me = ctx.player();
        Location g = Models.aimGround(ctx, p.num("star_range"));
        if (g == null) return Result.fail("별이 떨어질 곳이 없음");
        double r = p.num("star_radius");
        int warn = p.ticks("star_warning");
        Vector back = me.getLocation().toVector().subtract(g.toVector());
        Location from = sky(g, back.lengthSquared() < 1 ? me.getLocation().getDirection().multiply(-1) : back, 18);
        // the staff calls it: a pink flare at the tip, a rising chime
        Location tip = me.getEyeLocation().add(me.getEyeLocation().getDirection().multiply(0.9)).add(0, 0.5, 0);
        Fx.particle(tip, Particle.FLASH, 1, 0, 0, PINK);
        Fx.dust(tip, PINK, 1.4f, 10, 0.2);
        Fx.sound(me.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 1f, 1.4f);
        Fx.sound(me.getLocation(), Sound.ENTITY_ILLUSIONER_CAST_SPELL, 0.8f, 1.5f);
        ctx.telegraph(Shape.circle(r), g, warn).then(() -> {});
        fall(from, g, warn, 2.2f, () -> land(g, r, p.num("star_damage"), Hit.Kind.ACTIVE, p.num("star_push"), false));
        return Result.ok();
    }

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        Location c = Models.aimGround(ctx, p.num("shower_range"));
        if (c == null) c = Models.ground(ctx, me.getLocation(), 6);
        if (c == null) return Result.fail("별이 떨어질 곳이 없음");
        Location center = c;
        double R = p.num("shower_radius"), r = p.num("shower_star_radius");
        int stars = p.integer("shower_count"), span = p.ticks("shower_seconds"), warn = p.ticks("shower_warning");
        int every = Math.max(1, span / stars);
        Fx.sound(me.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1.5f, 0.6f);
        Fx.sound(center, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 2f, 0.5f);
        Fx.sound(center, Sound.ENTITY_ILLUSIONER_PREPARE_BLINDNESS, 1.2f, 1.4f);
        // the sky over the circle blushes for the whole shower; its edge is drawn pink on the ground
        ctx.repeat((span + warn) / 2 + 6, 2, (task, i) -> {
            ThreadLocalRandom rnd = ThreadLocalRandom.current();
            for (int k = 0; k < 14; k++) {
                double a = rnd.nextDouble(Math.PI * 2), d = Math.sqrt(rnd.nextDouble()) * R;
                Location up = center.clone().add(Math.cos(a) * d, 13 + rnd.nextDouble(4), Math.sin(a) * d);
                Fx.dust(up, k % 4 == 0 ? BLUSH : PINK, 3.2f, 1, 0.4);
            }
            if (i % 3 == 0) Fx.ring(center.clone().add(0, 0.2, 0), R, 64, PINK, 1.3f);
            if (i % 2 == 0) Fx.particle(center.clone().add(rnd.nextDouble(-R, R), 15, rnd.nextDouble(-R, R)), Particle.END_ROD, 1, 0.3, 0.02);
        });
        Vector lean = me.getLocation().getDirection().multiply(-1);
        ctx.repeat(stars, every, (task, i) -> {
            Location g = spot(center, R);
            if (g == null) return;
            Vector from = lean.clone().add(new Vector(ThreadLocalRandom.current().nextDouble(-0.6, 0.6), 0, ThreadLocalRandom.current().nextDouble(-0.6, 0.6)));
            ctx.telegraph(Shape.circle(r), g, warn).color(PINK).quiet().then(() -> {});
            Fx.sound(g, Sound.BLOCK_NOTE_BLOCK_CHIME, 0.7f, 0.8f + 0.1f * i);
            fall(sky(g, from, 20), g, warn, 1.8f, () -> land(g, r, p.num("shower_damage"), Hit.Kind.ULTIMATE, p.num("star_push") * 0.7, i == stars - 1));
        });
        return Result.ok();
    }

    /** Where one star of the shower lands: half of them on an enemy inside (where they stand now), the rest anywhere. */
    private Location spot(Location center, double R) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        if (rnd.nextBoolean()) {
            var in = ctx.enemiesIn(Shape.circle(R), center);
            if (!in.isEmpty()) {
                LivingEntity t = in.get(rnd.nextInt(in.size()));
                Location g = Models.ground(ctx, t.getLocation().add(rnd.nextDouble(-1, 1), 0, rnd.nextDouble(-1, 1)), 6);
                if (g != null) return g;
            }
        }
        for (int k = 0; k < 6; k++) {
            double a = rnd.nextDouble(Math.PI * 2), d = Math.sqrt(rnd.nextDouble()) * R;
            Location g = Models.ground(ctx, center.clone().add(Math.cos(a) * d, 2, Math.sin(a) * d), 10);
            if (g != null && ctx.host().inArena(g)) return g;
        }
        return null;
    }

    @Override
    public void end() {
        for (Mark m : marks.values()) if (m.star != null && m.star.isValid()) m.star.remove();
        marks.clear();
    }
}
