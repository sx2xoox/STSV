package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Models;
import dev.stsv.core.minigame.ability.kit.Projectile;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import dev.stsv.core.minigame.ability.kit.Vfx;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.Sink;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.VfxWorld;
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
 *   <li>active 별똥: a star drops straight down where they look (a thin ring under it while it falls): damage, a
 *       shove, a mark</li>
 *   <li>ultimate 대유성: one big star, straight down where they look, almost at once: one heavy hit and a knock-up</li>
 * </ul>
 * Colour language: rose pink, white star-light, a deep night blue. Its own sounds: meteor.charge (the staff calls),
 * meteor.fall (a star coming), meteor.impact, meteor.shower.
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
        if (tip.getWorld().equals(head.getWorld()) && tip.distanceSquared(head) < 30 * 30)
            thread(VfxWorld.active(ctx), VfxWorld.v(tip), VfxWorld.v(head), ctx.spec().palette(), m.stacks);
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
        Location head = t.getLocation().add(0, t.getHeight() + 0.6, 0);
        Fx.sound(head, "meteor.impact", 0.9f, 1.35f);
        Fx.sound(head, Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 1f, 1.1f);
        ItemDisplay nova = fx().model(head, "ability_fx_star", Material.PINK_STAINED_GLASS, 8);
        if (nova != null) {
            nova.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
            ctx.later(1, () -> Models.pose(nova, new Vector3f(), new Quaternionf(), 1.6f, 3));
            ctx.later(5, () -> Models.pose(nova, new Vector3f(), new Quaternionf().rotateZ(0.8f), 0.01f, 3));
        }
        nova(VfxWorld.active(ctx), VfxWorld.v(head), VfxWorld.v(Ctx.middle(t)), VfxWorld.v(ctx.player().getEyeLocation()), ctx.spec().palette());
        ctx.damage(t, p.num("mark_damage"), Hit.Kind.PASSIVE);
        Fx.hitStop(ctx, t, 2, null);
    }

    /** A mark lands: a shooting star from the staff to the star over their head, brighter with each mark. */
    static void thread(Sink s, V tip, V head, Palette p, int stacks) {
        for (int i = 0; i < 2 + stacks; i++) s.later(i, () -> s.trail(tip.add(V.random(), 0.08), head.add(V.random(), 0.12), p.core(), 5));
        s.later(5, () -> Vfx.pulse(s, head, V.UP, p, 0.5 + 0.15 * stacks, 3));
    }

    /** The star over a head bursts: a nova of glints round it, the blow landing on the body from above. */
    static void nova(Sink s, V head, V mid, V eye, Palette p) {
        Vfx.pulse(s, head, V.UP, p, 1.8, 4);
        Vfx.sparkle(s, head, eye, p, 0.8, 9);
        s.later(2, () -> Vfx.strike(s, mid, head.up(1), p, 1.4));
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
                if (a.getWorld().equals(b.getWorld()) && a.distanceSquared(b) < 24 * 24) {
                    // a mote of star-light running the line between them
                    Sink s = VfxWorld.active(ctx);
                    s.trail(VfxWorld.v(a), VfxWorld.v(b), ctx.spec().palette().core(), 6);
                    s.trail(VfxWorld.v(b).up(-0.1), VfxWorld.v(a).up(-0.1), ctx.spec().palette().body(), 6);
                }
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
    // A star from the sky (the active, and the ultimate's big one)
    // ------------------------------------------------------------------------------------------

    /**
     * A star falls on ground over ticks, slanting in from high over the caster's side: the meteor model riding a burning
     * head and tail, a thin ring under it (the only warning); then land runs and the star bursts.
     */
    private void fall(Location ground, int ticks, float size, boolean big, Runnable land) {
        V g = VfxWorld.v(ground), from = sky(g, VfxWorld.v(ctx.player().getLocation()), big);
        Location top = new Location(ground.getWorld(), from.x(), from.y(), from.z());
        ItemDisplay rock = fx().model(top, "ability_fx_meteor", Material.MAGMA_BLOCK, ticks + 4);
        if (rock != null) {
            Models.pose(rock, new Vector3f(), Models.upTo(top.toVector().subtract(ground.toVector())), size, 0);
            ctx.later(1, () -> Models.glide(rock, ground.clone().add(0, 0.4, 0), Math.max(1, ticks - 1)));
        }
        Fx.sound(ground, "meteor.fall", 1.3f, 1.3f);
        Sink s = big ? VfxWorld.ult(ctx) : VfxWorld.active(ctx);
        double r = p.num(big ? "big_radius" : "star_radius");
        star(s, from, g, ctx.spec().palette(), r, ticks, big, () -> {
            if (rock != null && rock.isValid()) rock.remove();
            land.run();
        });
    }

    /** Where a star falling on g starts: 11 up, 4 (big: 5) back towards the caster, so it slants in. */
    static V sky(V g, V caster, boolean big) {
        V back = caster.sub(g).flat();
        return g.add(back.len() < 1e-3 ? new V(0, 0, -1) : back.norm(), big ? 5 : 4).up(big ? 13 : 11);
    }

    /** The staff calls the sky: n motes of star-light shooting up off its tip. */
    static void call(Sink s, V tip, Palette p, int n) {
        for (int i = 0; i < n; i++) s.later(i / 2, () -> s.trail(tip.up(0.2), tip.up(7).add(V.random(), 1.2), p.core(), 6));
    }

    /** The look of a falling star (pure): ring cue, burning fall, then the burst (and hit) where it lands. */
    static void star(Sink s, V from, V g, Palette p, double r, int ticks, boolean big, Runnable hit) {
        Vfx.ring(s, g.up(0.1), V.UP, r, Math.max(16, (int) (r * 7)), p.body(), p.edge(), 0.6f, 0);
        Vfx.fall(s, from, g.up(0.5), p, big ? 1.1 : 0.55, ticks, () -> {
            Vfx.explosion(s, g.up(big ? 0.9 : 0.5), p, big ? 3.4 : 1.8);
            s.later(1, () -> Vfx.shockwave(s, g, p, r + 0.6, big ? 7 : 5));
            if (big) s.later(4, () -> Vfx.sparkle(s, g.up(2.2), g.up(2.2).add(from.sub(g).flat().norm(), 6), p, r * 0.5, 12));
            if (hit != null) hit.run();
        });
    }

    /** The landing: damage and a shove for everyone in r. */
    private void land(Location at, double r, double damage, Hit.Kind kind, double push, boolean big) {
        Fx.sound(at, "meteor.impact", big ? 2f : 1.5f, big ? 0.8f : 1f);
        Fx.sound(at, Sound.ENTITY_GENERIC_EXPLODE, big ? 0.9f : 0.6f, 1.5f);
        Fx.shakeAround(at, r + 2, ctx.others());
        for (LivingEntity t : ctx.enemiesIn(Shape.circle(r), at)) {
            ctx.damage(t, damage, kind);
            Vector away = t.getLocation().toVector().subtract(at.toVector()).setY(0);
            if (away.lengthSquared() < 1e-4) away = new Vector(0, 0, 1);
            if (big) ctx.knockUp(t, 0.7, 10);
            else Fx.hitStop(ctx, t, 2, away.normalize().multiply(push).setY(0.35));
        }
    }

    @Override
    public Result active() {
        Player me = ctx.player();
        Location g = Models.aimGround(ctx, p.num("star_range"));
        if (g == null) return Result.fail("별이 떨어질 곳이 없음");
        double r = p.num("star_radius");
        call(VfxWorld.active(ctx), VfxWorld.v(tip(me)), ctx.spec().palette(), 3);
        Fx.sound(me.getLocation(), "meteor.charge", 1f, 1.2f);
        fall(g, p.ticks("star_fall"), 2.2f, false, () -> land(g, r, p.num("star_damage"), Hit.Kind.ACTIVE, p.num("star_push"), false));
        return Result.ok();
    }

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        Location g = Models.aimGround(ctx, p.num("big_range"));
        if (g == null) return Result.fail("별이 떨어질 곳이 없음");
        double r = p.num("big_radius");
        call(VfxWorld.ult(ctx), VfxWorld.v(tip(me)), ctx.spec().palette(), 7);
        Fx.sound(me.getLocation(), "meteor.shower", 1.6f, 1.1f);
        Fx.sound(me.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1.2f, 0.8f);
        fall(g, p.ticks("big_fall"), 4f, true, () -> land(g, r, p.num("big_damage"), Hit.Kind.ULTIMATE, 0, true));
        return Result.ok();
    }

    @Override
    public void end() {
        for (Mark m : marks.values()) if (m.star != null && m.star.isValid()) m.star.remove();
        marks.clear();
        if (fx != null) fx.restore();
    }
}
