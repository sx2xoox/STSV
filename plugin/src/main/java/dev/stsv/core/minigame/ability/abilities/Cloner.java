package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Clone;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.VfxWorld;
import dev.stsv.core.minigame.ability.kit.stage.Limits;
import dev.stsv.core.minigame.ability.kit.stage.Place;
import dev.stsv.core.minigame.ability.kit.stage.Turn;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;

/**
 * 분신술사 (clone): a twin-mirror blade; which one of them is real?
 * <ul>
 *   <li>passive 거울 파편: a clone an enemy hits bursts into mirror shards: damage and a slow round it</li>
 *   <li>active 거울 분신: a clone steps out beside you and copies every move you make (walks when you walk, swings when
 *       you swing)</li>
 *   <li>ultimate 거울 미궁: three clones round you in a flash of shards; you step into the one you face, a clone
 *       takes your place, and enemies lose sight of you for a couple of seconds; all of them copy you</li>
 * </ul>
 * Colour language: cyan glass, white glints, silver. Pack: ability_fx_clone_shard; sounds clone.split / shatter / maze.
 * The skills are drawn with the stage (display sprites: {@link CloneLooks}): a pane of mirror glass sliding to where a
 * clone stands and breaking off it; a struck clone breaks like a mirror.
 */
public final class Cloner extends Ability {

    private static final int GLASS = 0x4FD1E8, GLINT = 0xFFFFFF, SILVER = 0xC7D3DD;

    private final List<Clone> clones = new ArrayList<>();

    @Override
    public void swing() {
        Player me = ctx.player();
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
        ctx.cast(Limits.Tier.ACTIVE).play(Place.at(VfxWorld.v(at)), CloneLooks.shatter(ctx.spec().palette(), r, 1, ctx.now()));
        Fx.shakeAround(at, r + 2, ctx.others());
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
        // who stepped out of whom: a pane of mirror sliding out of you to where the clone stands, breaking off it
        V feet = VfxWorld.v(me.getLocation());
        Place here = Place.facing(feet, VfxWorld.v(me.getLocation().getDirection()));
        ctx.cast(Limits.Tier.ACTIVE).play(here, CloneLooks.split(ctx.spec().palette(), Turn.apply(new Quaternionf(here.turn()).invert(),
                VfxWorld.v(at).sub(feet)), ctx.now()));
        make(at, p.ticks("clone_seconds"));
        Fx.sound(me.getLocation(), Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 1f, 1.2f);
        return Result.ok();
    }

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        Location c = me.getLocation();
        double d = p.num("ult_distance");
        int life = p.ticks("ult_seconds");
        // three clones round you (the first straight ahead); you step into the one you look at most, a clone stays
        // where you stood, and you are unseen for a while among them
        List<Location> spots = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            double a = Math.toRadians(c.getYaw() + 90 + 120 * i);
            Location at = ctx.standAt(c.clone().add(Math.cos(a) * d, 0, Math.sin(a) * d));
            if (at != null && ctx.host().inArena(at)) spots.add(at);
        }
        if (spots.isEmpty()) return Result.fail("분신이 설 곳이 없음");
        Vector look = c.getDirection().setY(0);
        Location mine = spots.getFirst();
        double best = -2;
        for (Location at : spots) {
            Vector to = at.toVector().subtract(c.toVector()).setY(0);
            double dot = look.lengthSquared() < 1e-6 || to.lengthSquared() < 1e-6 ? 0 : to.normalize().dot(look.clone().normalize());
            if (dot > best) {
                best = dot;
                mine = at;
            }
        }
        spots.remove(mine);
        spots.add(c.clone());
        MindCues.sound(c, "clone.maze", 1.3f, 1f, Sound.ENTITY_ILLUSIONER_PREPARE_MIRROR, 1.3f, 1f);
        Fx.sound(c, Sound.BLOCK_GLASS_BREAK, 1f, 1.2f);
        // a pane of mirror flies out to every place (the one the caster takes too: nothing tells them apart)
        List<V> panes = new ArrayList<>();
        panes.add(VfxWorld.v(mine).sub(VfxWorld.v(c)));
        for (Location at : spots) panes.add(VfxWorld.v(at).sub(VfxWorld.v(c)));
        ctx.cast(Limits.Tier.ULTIMATE).play(Place.at(VfxWorld.v(c)), CloneLooks.maze(ctx.spec().palette(), panes, d, ctx.now()));
        int vanish = p.ticks("ult_vanish_seconds");
        for (Player o : ctx.audience()) if (!o.equals(me) && ctx.isEnemy(o)) ctx.hideFrom(o, me, vanish);
        mine.setYaw(c.getYaw());
        mine.setPitch(c.getPitch());
        List<Clone> made = new ArrayList<>();
        for (int i = 0; i < spots.size(); i++) {
            Location at = spots.get(i);
            at.setYaw(c.getYaw());
            made.add(make(at, life));
        }
        ctx.teleport(me, mine);
        me.setFallDistance(0);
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
        Palette pal = ctx.spec().palette();
        for (Location l : who) ctx.cast(Limits.Tier.BASIC).play(Place.at(VfxWorld.v(l.add(0, 1.1, 0))), CloneLooks.shimmer(pal, now + who.indexOf(l)));
    }

    @Override
    public void end() {
        for (Clone c : clones) c.remove(true);
        clones.clear();
    }
}
