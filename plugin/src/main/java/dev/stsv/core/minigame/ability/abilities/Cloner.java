package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Clone;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Result;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 분신술사 (clone): a twin-mirror blade; which one of them is real?
 * <ul>
 *   <li>passive 거울 파편: a clone an enemy hits bursts into mirror shards: damage and a slow round it</li>
 *   <li>active 거울 분신: a clone steps out beside you and copies every move you make (walks when you walk, swings when
 *       you swing)</li>
 *   <li>ultimate 거울 미궁: three clones round you in a flash of shards, you vanish for a blink and come back in a
 *       shuffled place among them; all of them copy you</li>
 * </ul>
 * Colour language: cyan glass, white glints, silver. Pack: ability_fx_clone_shard; sounds clone.split / shatter / maze.
 */
public final class Cloner extends Ability {

    private static final int GLASS = 0x4FD1E8, GLINT = 0xFFFFFF, SILVER = 0xC7D3DD;

    private final List<Clone> clones = new ArrayList<>();

    @Override
    public void swing() {
        Player me = ctx.player();
        Fx.slash(me, GLASS, 1.8, false);
        ctx.later(2, () -> {
            if (me.isValid()) Fx.slash(me, SILVER, 1.6, false);     // the twin edge's echo
        });
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.4f, 1.4f);
        clones.removeIf(c -> !c.alive());
        for (Clone c : clones) c.entity().swingMainHand();
    }

    @Override
    public void dealt(Hit hit) {
        if (!hit.basic()) return;
        Location at = Ctx.middle(hit.victim());
        Fx.sound(at, Sound.BLOCK_GLASS_HIT, 0.8f, 1.6f);
        Fx.sound(at, Sound.ENTITY_PLAYER_ATTACK_STRONG, 0.5f, 1.3f);
        MindCues.fade(at, GLINT, GLASS, 1f, 6, 0.25);
        MindCues.glass(at, Material.LIGHT_BLUE_STAINED_GLASS, 4, 0.15);
        // the twin edge: a second, fainter cut a moment later
        ctx.later(3, () -> {
            MindCues.fade(at, GLASS, SILVER, 0.8f, 4, 0.3);
            Fx.particle(at, Particle.ENCHANTED_HIT, 4, 0.2, 0.1);
            Fx.sound(at, Sound.BLOCK_AMETHYST_CLUSTER_HIT, 0.4f, 1.9f);
        });
    }

    /** A new clone at a place, mirroring the owner, bursting when hit. */
    private Clone make(Location at, int life) {
        Player me = ctx.player();
        Clone[] self = new Clone[1];
        self[0] = ctx.clone(me, at).mirror().life(life).onHit((by, kind) -> burst(self[0])).spawn();
        clones.add(self[0]);
        MindCues.sound(at, "clone.split", 0.9f, 1f, Sound.BLOCK_GLASS_PLACE, 0.8f, 1.4f);
        Fx.dust(at.clone().add(0, 1, 0), GLASS, 1.3f, 14, 0.4);
        Fx.particle(at.clone().add(0, 1, 0), Particle.END_ROD, 6, 0.3, 0.05);
        // it steps out of a pane of light: a column of cyan rising, a ring on the floor
        MindCues.helix(at, 0.55, 2.0, 1, 16, GLASS, 0.9f, 0);
        MindCues.wave(ctx, at.clone().add(0, 0.12, 0), 0.2, 1.1, 3, GLINT, GLASS, 1f);
        return self[0];
    }

    private void burst(Clone c) {
        if (c == null || !c.alive()) return;
        Location at = c.location().add(0, 1, 0);
        c.remove(true);
        clones.remove(c);
        double r = p.num("burst_radius");
        MindCues.sound(at, "clone.shatter", 1.3f, 1f, Sound.BLOCK_GLASS_BREAK, 1.4f, 0.8f);
        Fx.sound(at, Sound.ENTITY_GENERIC_EXPLODE, 0.5f, 1.8f);
        // flash, a ring running out to the burst's reach, glass shards flung and falling, grit, a cold haze
        MindCues.impact(ctx, at, GLASS, SILVER, 2);
        MindCues.wave(ctx, at.clone().add(0, -0.85, 0), 0.3, r, 5, GLINT, GLASS, 1.3f);
        Fx.dust(at, GLASS, 1.6f, 24, r * 0.3);
        MindCues.glass(at, Material.LIGHT_BLUE_STAINED_GLASS, 24, 0.5);
        MindCues.chunks(ctx, at, "ability_fx_clone_shard", Material.LIGHT_BLUE_STAINED_GLASS, 0.9f, 6, 0.2, 14);
        MindCues.debris(at.clone().add(0, -1, 0), 10, 0.6);
        Fx.shakeAround(at, r + 2, ctx.audience());
        for (LivingEntity t : ctx.enemiesNear(at, r)) {
            if (ctx.host().decoys().decoy(t) != null) continue;
            ctx.damage(t, p.num("burst_damage"), Hit.Kind.PASSIVE);
            ctx.slow(t, p.ticks("burst_slow_seconds"), p.num("burst_slow") / 100.0);
            Fx.hitStop(ctx, t, 2, t.getLocation().toVector().subtract(at.toVector()).setY(0).normalize().multiply(0.5).setY(0.25));
        }
    }

    @Override
    public Result active() {
        Player me = ctx.player();
        Vector side = me.getLocation().getDirection().setY(0);
        if (side.lengthSquared() < 1e-6) side = new Vector(1, 0, 0);
        side = new Vector(-side.getZ(), 0, side.getX()).normalize().multiply(p.num("clone_offset"));
        Location at = ctx.standAt(me.getLocation().add(side));
        if (at == null) at = ctx.standAt(me.getLocation().subtract(side));
        if (at == null) return Result.fail("분신이 설 곳이 없음");
        at.setYaw(me.getLocation().getYaw());
        make(at, p.ticks("clone_seconds"));
        Fx.sound(me.getLocation(), Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 1f, 1.2f);
        // the mirror line between the two: who stepped out of whom
        MindCues.fadeLine(me.getLocation().add(0, 1, 0), at.clone().add(0, 1, 0), 0.2, GLINT, GLASS, 0.9f);
        return Result.ok();
    }

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        Location c = me.getLocation();
        double d = p.num("ult_distance");
        int life = p.ticks("ult_seconds");
        List<Location> spots = new ArrayList<>();
        spots.add(c.clone());
        for (int i = 0; i < 3; i++) {
            double a = Math.toRadians(c.getYaw() + 90 + 120 * i);
            Location at = ctx.standAt(c.clone().add(Math.cos(a) * d, 0, Math.sin(a) * d));
            if (at != null && ctx.host().inArena(at)) spots.add(at);
        }
        if (spots.size() < 2) return Result.fail("분신이 설 곳이 없음");
        // the flash: shards everywhere, the owner gone for a blink
        MindCues.sound(c, "clone.maze", 1.3f, 1f, Sound.ENTITY_ILLUSIONER_PREPARE_MIRROR, 1.3f, 1f);
        Fx.sound(c, Sound.BLOCK_GLASS_BREAK, 1f, 1.2f);
        Fx.particle(c.clone().add(0, 1, 0), Particle.FLASH, 1, 0, 0, GLINT);
        Fx.particle(c.clone().add(0, 1, 0), Particle.CLOUD, 30, 0.6, 0.05);
        MindCues.signature(ctx, c, d + 6, GLASS, 3);
        MindCues.glass(c.clone().add(0, 1, 0), Material.LIGHT_BLUE_STAINED_GLASS, 20, 0.5);
        MindCues.chunks(ctx, c.clone().add(0, 1.2, 0), "ability_fx_clone_shard", Material.LIGHT_BLUE_STAINED_GLASS, 1f, 8, 0.24, 14);
        int vanish = p.ticks("ult_vanish_seconds");
        for (Player o : ctx.audience()) if (!o.equals(me) && ctx.isEnemy(o)) ctx.hideFrom(o, me, vanish);
        Collections.shuffle(spots, ThreadLocalRandom.current());
        Location mine = spots.getFirst();
        mine.setYaw(c.getYaw());
        mine.setPitch(c.getPitch());
        List<Clone> made = new ArrayList<>();
        for (int i = 1; i < spots.size(); i++) {
            Location at = spots.get(i);
            at.setYaw(c.getYaw());
            made.add(make(at, life));
        }
        ctx.teleport(me, mine);
        me.setFallDistance(0);
        for (Location at : spots) {
            Fx.dust(at.clone().add(0, 1, 0), GLASS, 1.5f, 16, 0.4);
            Fx.particle(at.clone().add(0, 1, 0), Particle.CLOUD, 10, 0.3, 0.03);
            MindCues.fadeLine(c.clone().add(0, 1, 0), at.clone().add(0, 1, 0), 0.3, GLINT, GLASS, 0.9f);
            MindCues.debris(at, 6, 0.3);
        }
        for (Clone x : made) x.reanchor(x.location());
        return Result.ok();
    }

    /** While clones are out, all of them and the owner alike shimmer now and then (it marks the set, never the real one). */
    @Override
    public void tick(long now) {
        if (now % 16 != 0 || clones.isEmpty()) return;
        clones.removeIf(c -> !c.alive());
        if (clones.isEmpty()) return;
        List<Location> who = new ArrayList<>();
        who.add(ctx.player().getLocation());
        for (Clone c : clones) who.add(c.location());
        for (Location l : who) MindCues.fade(l.add(0, 0.3 + ThreadLocalRandom.current().nextDouble(1.5), 0), GLINT, GLASS, 0.6f, 1, 0.25);
    }

    @Override
    public void end() {
        for (Clone c : clones) c.remove(true);
        clones.clear();
    }
}
