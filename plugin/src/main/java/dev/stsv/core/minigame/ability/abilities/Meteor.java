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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 유성술사 (meteor): a star-tipped staff; the sky answers it.
 * <ul>
 *   <li>passive 별자국: the staff's bolts and the falling star leave a star mark on an enemy (a little star turning over
 *       their head, bigger with each mark); the last mark bursts it. Marked enemies are joined by faint lines of
 *       star-light, a constellation the caster is drawing</li>
 *   <li>active 별똥: a warning circle where they look, and a star already streaking down out of the sky towards it,
 *       landing as the warning fills: damage, a shove, a mark; it leaves a cracked, glowing crater</li>
 *   <li>ultimate 유성우: night falls over the players near, the sky over a wide circle turns pink and stars rain into
 *       it, each one with its own small warning circle; the last one lands hardest</li>
 * </ul>
 * Colour language: rose pink, white star-light, a deep night blue. Its own sounds: meteor.charge (the staff calls),
 * meteor.fall (a star coming), meteor.impact, meteor.shower.
 */
public final class Meteor extends Ability {

    private static final int PINK = 0xFF6F91, WHITE = 0xFFFFFF, NIGHT = 0x2B2D6E, BLUSH = 0xFFC2D1;
    /** The night the shower brings (player time: deep night, the stars out). */
    private static final long NIGHT_TIME = 18000;

    /** A star mark on someone: how many, until when, the little star over their head. */
    private static final class Mark {
        int stacks;
        long until;
        ItemDisplay star;
    }

    private final Map<UUID, Mark> marks = new HashMap<>();
    private ToolsE fx;

    private ToolsE fx() {
        if (fx == null) fx = new ToolsE(ctx);
        return fx;
    }

    /** The staff's star, in front of and over the raised hand. */
    private Location tip(Player me) {
        Location eye = me.getEyeLocation();
        return eye.clone().add(eye.getDirection().multiply(0.9)).add(0, 0.45, 0);
    }

    // ------------------------------------------------------------------------------------------
    // The weapon and the marks
    // ------------------------------------------------------------------------------------------

    @Override
    public void swing() {
        Player me = ctx.player();
        Location tip = tip(me);
        Fx.dust(tip, PINK, 1f, 3, 0.08);
        Fx.particle(tip, Particle.END_ROD, 1, 0.05, 0.02);
        Fx.soundVaried(me.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.35f, 1.7f);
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
                    ToolsE.fade(at, BLUSH, NIGHT, 0.8f, 1, 0.06);
                    if (ThreadLocalRandom.current().nextInt(3) == 0) Fx.particle(at, Particle.END_ROD, 1, 0.03, 0.005);
                })
                .onEnd(at -> {
                    Fx.dust(at, BLUSH, 0.8f, 5, 0.15);
                    Fx.particle(at, Particle.FIREWORK, 2, 0.05, 0.04);
                    Fx.particle(at, Particle.WAX_OFF, 2, 0.15, 0.2);
                });
    }

    @Override
    public void dealt(Hit hit) {
        LivingEntity t = hit.victim();
        if (hit.basic()) {
            Location at = Ctx.middle(t);
            Fx.particle(at, Particle.FLASH, 1, 0, 0, PINK);
            Fx.dust(at, PINK, 1f, 6, 0.25);
            ToolsE.fade(at, WHITE, PINK, 1.1f, 5, 0.3);
            Fx.particle(at, Particle.END_ROD, 4, 0.12, 0.08);
            Fx.sound(at, Sound.BLOCK_AMETHYST_BLOCK_HIT, 0.6f, 1.8f);
            Fx.sound(at, "meteor.impact", 0.35f, 1.9f);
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
            // a pulse: it swells past its new size and settles
            ItemDisplay s = m.star;
            float size = 0.45f + 0.12f * m.stacks;
            Models.pose(s, new Vector3f(), new Quaternionf(), size * 1.35f, 2);
            ctx.later(3, () -> Models.pose(s, new Vector3f(), new Quaternionf(), size, 4));
        }
        // a thread of star-light from the staff to the new mark, and a glint where it lands
        Location tip = tip(ctx.player());
        if (tip.getWorld().equals(head.getWorld()) && tip.distanceSquared(head) < 30 * 30) Fx.line(tip, head, 0.7, BLUSH, 0.5f);
        Fx.particle(head, Particle.END_ROD, 3 + m.stacks, 0.15, 0.03);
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

    /** Three marks: the star over their head bursts (a supernova in miniature). */
    private void starburst(LivingEntity t) {
        Location at = Ctx.middle(t);
        Location head = t.getLocation().add(0, t.getHeight() + 0.6, 0);
        Fx.sound(at, Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 1f, 1.1f);
        Fx.sound(at, Sound.BLOCK_AMETHYST_BLOCK_BREAK, 1f, 0.8f);
        Fx.sound(at, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.8f, 1.4f);
        Fx.sound(at, "meteor.impact", 0.8f, 1.35f);
        Fx.particle(head, Particle.FLASH, 1, 0, 0, PINK);
        fx().light(head, 13, 5);
        // the star swells white-hot, then bursts: a ring of light round them, sparks raining off
        ItemDisplay nova = fx().model(head, "ability_fx_star", Material.PINK_STAINED_GLASS, 8);
        if (nova != null) {
            nova.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
            ctx.later(1, () -> Models.pose(nova, new Vector3f(), new Quaternionf(), 1.6f, 3));
            ctx.later(5, () -> Models.pose(nova, new Vector3f(), new Quaternionf().rotateZ(0.8f), 0.01f, 3));
        }
        Fx.dust(at, PINK, 1.6f, 18, 0.45);
        Fx.dust(at, WHITE, 1f, 10, 0.5);
        Fx.particle(at, Particle.FIREWORK, 14, 0.1, 0.2);
        Fx.ring(head, 0.9, 16, WHITE, 1f);
        ctx.repeat(4, 2, (task, i) -> {
            Fx.ring(at.clone().add(0, -0.3 + i * 0.2, 0), 0.6 + i * 0.45, 14 + i * 3, i % 2 == 0 ? PINK : BLUSH, 1.1f);
            ToolsE.fade(at.clone().add(0, 0.6, 0), BLUSH, NIGHT, 1f, 4, 0.5);
        });
        ctx.damage(t, p.num("mark_damage"), Hit.Kind.PASSIVE);
        Fx.hitStop(ctx, t, 2, null);
    }

    @Override
    public void tick(long now) {
        // the staff's star breathes: two motes circling it, slow
        if (now % 3 == 0) {
            Location tip = tip(ctx.player());
            double a = now * 0.18;
            Fx.dust(tip.clone().add(Math.cos(a) * 0.35, 0.1 * Math.sin(a * 2), Math.sin(a) * 0.35), PINK, 0.55f, 1, 0);
            if (now % 6 == 0) Fx.dust(tip.clone().add(Math.cos(a + Math.PI) * 0.35, 0, Math.sin(a + Math.PI) * 0.35), WHITE, 0.45f, 1, 0);
        }
        if (marks.isEmpty() || now % 2 != 0) return;
        List<Location> stars = new ArrayList<>();
        for (Iterator<Map.Entry<UUID, Mark>> it = marks.entrySet().iterator(); it.hasNext(); ) {
            Mark m = it.next().getValue();
            LivingEntity t = m.star == null ? null : findTarget(it, m);
            if (t == null) continue;
            Location head = t.getLocation().add(0, t.getHeight() + 0.55 + 0.08 * Math.sin(now * 0.2), 0);
            head.setYaw((now * 9) % 360);
            Models.glide(m.star, head, 2);
            stars.add(head);
            double a = now * 0.25;
            for (int i = 0; i < m.stacks; i++) {
                double b = a + i * Math.PI * 2 / 3;
                Fx.dust(head.clone().add(Math.cos(b) * 0.5, -0.15, Math.sin(b) * 0.5), i == 0 ? WHITE : PINK, 0.7f, 1, 0);
            }
        }
        // the constellation: marked enemies joined by a faint dotted line of star-light
        if (now % 6 == 0 && stars.size() > 1) {
            for (int i = 0; i + 1 < stars.size(); i++) {
                Location a = stars.get(i), b = stars.get(i + 1);
                if (a.getWorld().equals(b.getWorld()) && a.distanceSquared(b) < 24 * 24) Fx.line(a, b, 0.9, BLUSH, 0.45f);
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
                Fx.particle(m.star.getLocation(), Particle.END_ROD, 3, 0.1, 0.02);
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
     * its tail behind it, a whistle rising as it comes; under it a rune circle of star-light tightens; then land runs.
     */
    private void fall(Location from, Location ground, int ticks, float size, double r, Runnable land) {
        Vector back = from.toVector().subtract(ground.toVector()).normalize();
        Quaternionf turn = Models.upTo(back);
        Location to = ground.clone().add(0, 0.4, 0);
        ItemDisplay rock = fx().model(from, "ability_fx_meteor", Material.MAGMA_BLOCK, ticks + 4);
        if (rock != null) {
            ctx.later(1, () -> {
                Models.pose(rock, new Vector3f(), turn, size, 3);
                Models.glide(rock, to, ticks - 1);
            });
        }
        Fx.sound(ground, "meteor.fall", 1.3f, ticks < 15 ? 1.2f : 1f);   // the clip is a second long: a shorter fall, played faster
        ctx.repeat(ticks, 1, (task, i) -> {
            double f = Math.min(1, (i + 1.0) / ticks);
            Location at = from.clone().add(to.toVector().subtract(from.toVector()).multiply(f));
            Fx.dust(at, PINK, size, 3, 0.25);
            Fx.dust(at.clone().add(back.clone().multiply(1.2)), BLUSH, 1.6f, 2, 0.3);
            ToolsE.fade(at.clone().add(back.clone().multiply(2.2)), PINK, NIGHT, 2f, 2, 0.35);
            Fx.particle(at.clone().add(back.clone().multiply(0.6)), Particle.END_ROD, 2, 0.15, 0.02);
            if (i % 2 == 0) Fx.particle(at, Particle.FIREWORK, 1, 0.1, 0.02);
            if (i % 4 == 0) Fx.sound(at, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.6f, 0.6f + 0.9f * (float) f);
            // the rune under it: a circle of star-light closing in on the spot, a turning cross of points inside
            if (i % 2 == 0) {
                Location g = ground.clone().add(0, 0.15, 0);
                Fx.ring(g, r * (1.15 - 0.85 * f), Math.max(10, (int) (r * 8)), f > 0.7 ? WHITE : BLUSH, 0.9f);
                double spin = i * 0.3;
                for (int k = 0; k < 4; k++) {
                    double a = spin + k * Math.PI / 2;
                    Fx.dust(g.clone().add(Math.cos(a) * r * 0.5, 0, Math.sin(a) * r * 0.5), PINK, 0.9f, 1, 0);
                }
            }
            // light stirs on the ground as it comes: motes rising towards it
            if (f > 0.5 && i % 2 == 1) Fx.particle(ground.clone().add(0, 0.3, 0), Particle.END_ROD, 2, r * 0.4, 0.04);
        }).then(() -> {
            if (rock != null && rock.isValid()) rock.remove();
            land.run();
        });
    }

    /**
     * The landing, in layers: a white flash and a real light, the boom; a rose shock-wave ring racing out and chunks of
     * the floor thrown up; a fountain of star sparks; then smoke and embers fading pink to night, and a cracked, glowing
     * crater left behind a couple of seconds. Damage and a shove for everyone in r.
     */
    private void land(Location at, double r, double damage, Hit.Kind kind, double push, boolean big) {
        Location mid = at.clone().add(0, 0.6, 0);
        // 1. the flash
        Fx.sound(at, "meteor.impact", big ? 2f : 1.5f, big ? 0.8f : 1f);
        Fx.sound(at, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1.4f, big ? 0.6f : 0.8f);
        Fx.sound(at, Sound.BLOCK_AMETHYST_BLOCK_BREAK, 1.2f, 0.6f);
        Fx.sound(at, Sound.ENTITY_GENERIC_EXPLODE, big ? 0.9f : 0.6f, 1.5f);
        Fx.particle(mid, Particle.FLASH, 1, 0, 0, PINK);
        Fx.particle(mid, Particle.EXPLOSION, 1, 0, 0);
        fx().light(mid, 15, big ? 10 : 6);
        Fx.dust(mid, PINK, 2f, big ? 26 : 16, r * 0.35);
        Fx.dust(mid, WHITE, 1.1f, 12, r * 0.4);
        // 2. the ring, the floor torn up
        fx().wave(at, "ability_fx_ring_rose", r * 1.15, big ? 8 : 6, PINK);
        Fx.shockwave(at, r, PINK);
        fx().debris(at, big ? 7 : 4, big ? 1.3 : 1, 22);
        Fx.shakeAround(at, r + (big ? 7 : 3), ctx.audience());
        // 3. the fountain of star sparks
        ctx.later(1, () -> {
            Fx.particle(mid, Particle.FIREWORK, big ? 24 : 12, 0.2, 0.28);
            Fx.particle(mid.clone().add(0, 0.5, 0), Particle.END_ROD, big ? 16 : 8, 0.25, 0.22);
            Fx.ring(at.clone().add(0, 0.2, 0), r * 0.55, 18, WHITE, 1f);
        });
        // 4. smoke and embers, pink fading to night
        ctx.later(3, () -> {
            Fx.particle(mid, Particle.LARGE_SMOKE, big ? 8 : 4, r * 0.25, 0.03);
            ToolsE.fade(mid, PINK, NIGHT, 1.8f, big ? 18 : 10, r * 0.35);
            Fx.dust(at.clone().add(0, 0.2, 0), NIGHT, 1.8f, 8, r * 0.3);
        });
        // 5. the crater: cracked and glowing, star-dust rising off it a couple of seconds
        fx().decal(at, "ability_fx_crater", Material.BLACK_CONCRETE, (float) (r * (big ? 1.5 : 1.2)), big ? 60 : 44);
        ctx.repeat(big ? 14 : 10, 4, (task, i) -> {
            Fx.dust(at.clone().add(0, 0.25, 0), i % 2 == 0 ? PINK : BLUSH, 1f, 3, r * 0.35);
            Fx.particle(at.clone().add(0, 0.3, 0), Particle.END_ROD, 1, r * 0.3, 0.01);
            if (i % 3 == 0) ToolsE.fade(at.clone().add(0, 0.5, 0), BLUSH, NIGHT, 0.9f, 2, r * 0.3);
        });
        for (LivingEntity t : ctx.enemiesIn(Shape.circle(r), at)) {
            ctx.damage(t, damage, kind);
            Vector away = t.getLocation().toVector().subtract(at.toVector()).setY(0);
            if (away.lengthSquared() < 1e-4) away = new Vector(0, 0, 1);
            Fx.hitStop(ctx, t, big ? 4 : 2, away.normalize().multiply(push).setY(0.35));
            Fx.particle(Ctx.middle(t), Particle.FLASH, 1, 0, 0, WHITE);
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
        // the staff calls it: a pink flare at the tip, a beam of light shot up to the sky, a rising chime
        Location tip = tip(me);
        Fx.particle(tip, Particle.FLASH, 1, 0, 0, PINK);
        Fx.dust(tip, PINK, 1.4f, 10, 0.2);
        Fx.line(tip, tip.clone().add(0, 7, 0), 0.5, BLUSH, 0.8f);
        Fx.particle(tip.clone().add(0, 3, 0), Particle.END_ROD, 6, 0.1, 0.25);
        Fx.sound(me.getLocation(), "meteor.charge", 1f, 1f);
        Fx.sound(me.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 1f, 1.4f);
        Fx.sound(me.getLocation(), Sound.ENTITY_ILLUSIONER_CAST_SPELL, 0.8f, 1.5f);
        ctx.telegraph(Shape.circle(r), g, warn).then(() -> {});
        fall(from, g, warn, 2.2f, r, () -> land(g, r, p.num("star_damage"), Hit.Kind.ACTIVE, p.num("star_push"), false));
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
        // the signature: night falls for everyone near, a chord swells, the card flashes on their screens
        List<Player> near = fx().near(center, R + 16);
        if (!near.contains(me)) near.add(me);
        fx().sky(near, NIGHT_TIME, null, span + warn + 24);
        fx().cue(near);
        Fx.sound(me.getLocation(), "meteor.shower", 1.6f, 1f);
        Fx.sound(center, "meteor.shower", 1.8f, 0.9f);
        Fx.sound(me.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1.5f, 0.6f);
        Fx.sound(center, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 2f, 0.5f);
        Fx.sound(center, Sound.ENTITY_ILLUSIONER_PREPARE_BLINDNESS, 1.2f, 1.4f);
        // the staff lifts: a pillar of star-light from the caster
        Location tip = tip(me);
        Fx.particle(tip, Particle.FLASH, 1, 0, 0, PINK);
        ctx.repeat(6, 2, (task, i) -> ToolsE.helix(me.getLocation(), 1.1, 3.5, 14, i * 0.6, PINK, WHITE, 0.9f));
        // a dome of star-light over the circle for a moment: where the sky will fall
        ctx.repeat(3, 3, (task, i) -> ToolsE.dome(center, R, 70, i % 2 == 0 ? BLUSH : PINK, 1.2f));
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
            // shooting stars far off in the night, crossing the sky
            if (i % 4 == 1) {
                Location s0 = center.clone().add(rnd.nextDouble(-R, R), 20 + rnd.nextDouble(6), rnd.nextDouble(-R, R));
                Fx.line(s0, s0.clone().add(rnd.nextDouble(-6, 6), -2.5, rnd.nextDouble(-6, 6)), 0.6, WHITE, 0.7f);
            }
        });
        Vector lean = me.getLocation().getDirection().multiply(-1);
        ctx.repeat(stars, every, (task, i) -> {
            Location g = spot(center, R);
            if (g == null) return;
            Vector from = lean.clone().add(new Vector(ThreadLocalRandom.current().nextDouble(-0.6, 0.6), 0, ThreadLocalRandom.current().nextDouble(-0.6, 0.6)));
            ctx.telegraph(Shape.circle(r), g, warn).color(PINK).quiet().then(() -> {});
            Fx.sound(g, Sound.BLOCK_NOTE_BLOCK_CHIME, 0.7f, 0.8f + 0.1f * i);
            boolean last = i == stars - 1;
            fall(sky(g, from, 20), g, warn, last ? 2.6f : 1.8f, r, () -> {
                land(g, r, p.num("shower_damage"), Hit.Kind.ULTIMATE, p.num("star_push") * 0.7, last);
                if (last) finale(center, R);
            });
        });
        return Result.ok();
    }

    /** The last star down: the whole circle answers it (a wave out to the edge, everyone near shaken, a hush). */
    private void finale(Location center, double R) {
        fx().wave(center, "ability_fx_ring_rose", R, 12, BLUSH);
        Fx.shakeAround(center, R + 8, ctx.audience());
        Fx.sound(center, Sound.BLOCK_BEACON_DEACTIVATE, 1.6f, 0.7f);
        Fx.sound(center, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 1.6f, 0.4f);
        ctx.repeat(6, 3, (task, i) -> ToolsE.dome(center, R * (1 - i * 0.12), 40, i % 2 == 0 ? WHITE : BLUSH, 1f));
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
        if (fx != null) fx.restore();
    }
}
