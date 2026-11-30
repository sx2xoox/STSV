package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Clone;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Vfx;
import dev.stsv.core.minigame.ability.kit.Vfx.Kind;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.Sink;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.VfxWorld;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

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
    private Clone make(Sink s, Location at, int life, int delay) {
        Player me = ctx.player();
        Clone[] self = new Clone[1];
        self[0] = ctx.clone(me, at).mirror().life(life).onHit((by, kind) -> burst(self[0])).spawn();
        clones.add(self[0]);
        MindCues.sound(at, "clone.split", 0.9f, 1f, Sound.BLOCK_GLASS_PLACE, 0.8f, 1.4f);
        V feet = VfxWorld.v(at);
        s.later(delay, () -> stepOut(s, feet, ctx.spec().palette()));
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
        shatter(VfxWorld.active(ctx), VfxWorld.v(at), VfxWorld.v(at.clone().add(0, -1, 0)), r, ctx.spec().palette());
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
        Sink s = VfxWorld.active(ctx);
        // who stepped out of whom: an afterimage of you sliding to where the clone stands
        Vfx.dash(s, VfxWorld.v(me.getLocation()), VfxWorld.v(at), ctx.spec().palette(), 1.8);
        make(s, at, p.ticks("clone_seconds"), 2);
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
        Sink s = VfxWorld.ult(ctx);
        maze(s, VfxWorld.v(c), d, ctx.spec().palette());
        int vanish = p.ticks("ult_vanish_seconds");
        for (Player o : ctx.audience()) if (!o.equals(me) && ctx.isEnemy(o)) ctx.hideFrom(o, me, vanish);
        mine.setYaw(c.getYaw());
        mine.setPitch(c.getPitch());
        List<Clone> made = new ArrayList<>();
        for (int i = 0; i < spots.size(); i++) {
            Location at = spots.get(i);
            at.setYaw(c.getYaw());
            made.add(make(s, at, life, 1 + 2 * i));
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
        Sink s = new VfxWorld(ctx);
        Palette pal = ctx.spec().palette();
        for (Location l : who) Vfx.sparkle(s, VfxWorld.v(l.add(0, 1.1, 0)), VfxWorld.v(l.add(0, 0, 2)), pal, 0.6, 1);
    }

    /** A clone stepping out of a pane of light: a thin column of cyan erupting where it stands, glints round it. */
    static void stepOut(Sink s, V feet, Palette p) {
        Vfx.pillar(s, feet, p, 0.45, 2.1, 3);
        s.later(2, () -> Vfx.sparkle(s, feet.up(1.1), feet.up(1.1).add(new V(0, 0, -3)), p, 0.7, 4));
    }

    /** A clone hit: it shatters, a burst of glass from its heart, a wave of shards over the floor to the reach. */
    static void shatter(Sink s, V mid, V feet, double r, Palette p) {
        Vfx.strike(s, mid, V.UP, p, 1.6);
        for (int i = 0; i < 14; i++) {
            V d = Vfx.sphereDir(i, 14, 0.4);
            s.trail(mid.add(d, 0.3), mid.add(d, 1.4 + 0.3 * (i % 3)).up(-1.0), i % 2 == 0 ? p.core() : p.body(), 7 + i % 4);
        }
        s.later(2, () -> Vfx.shockwave(s, feet, p, r, 5));
        s.spawn(Kind.END_ROD, mid, 4, 0.3, 0.08, 0);
    }

    /** The maze opening: a flash of shards out of the caster, a ring of glass flying out to where the clones stand. */
    static void maze(Sink s, V c, double d, Palette p) {
        V mid = c.up(1);
        s.spawn(Kind.FLASH, mid, 1, 0, 0, p.body());
        Vfx.shell(s, mid, 0.6, 16, p.core(), p.body(), 1.4f);
        Vfx.pulse(s, c.up(0.2), V.UP, p, d + 0.6, 5);
        s.later(1, () -> Vfx.sparkle(s, mid, mid.add(new V(0, 0, -4)), p, 1.4, 8));
    }

    @Override
    public void end() {
        for (Clone c : clones) c.remove(true);
        clones.clear();
    }
}
