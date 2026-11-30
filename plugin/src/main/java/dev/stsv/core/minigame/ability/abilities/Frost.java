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
import dev.stsv.core.minigame.ability.kit.Vfx.Kind;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.Sink;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.VfxWorld;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 빙결술사 (frost): an icicle staff; everything it touches slows, then stops.
 * <ul>
 *   <li>passive 서리: every hit chills (slower for a moment); a second hit while chilled chills harder (the slow
 *       stacks to its cap), frost creeping up the target's legs</li>
 *   <li>active 얼음 창: a long lance of ice flies straight and fast, through the first enemies it meets, freezing each</li>
 *   <li>ultimate 얼음 감옥: at once, every enemy within reach of the caster is frozen in a cage of real ice (built
 *       round them only); a moment later the cages burst for damage and a long slow</li>
 * </ul>
 * Colour language: pale sky blue, white frost, a deep glacier blue for shadows. The layers: cold mist always falling off
 * the staff's crystal; frost gathering at its tip before a cast; afterimages of ice behind the lance; crystals sprouting
 * on whatever it freezes (and frost on a frozen player's screen); the prison's moment a frost dome, a ring of ice racing
 * out, spikes of ice; and snow drifting over the place after.
 */
public final class Frost extends Ability {

    private static final int ICE = 0x7FD4FF, WHITE = 0xF2FBFF, DEEP = 0x2F6FB0;
    // materials, not block data: block data needs a running server (the content tests build abilities without one)
    private static final Material CLEAR = Material.ICE, PACKED = Material.PACKED_ICE;

    /** The chill on each target: how many stacks, until when. */
    private record Chill(int stacks, long until) {}

    private final Map<UUID, Chill> chills = new HashMap<>();
    private boolean gone;

    @Override
    public void end() {
        gone = true;
        chills.clear();
    }

    // ------------------------------------------------------------------------------------------
    // The staff: a sliver of ice; the passive chill
    // ------------------------------------------------------------------------------------------

    /** The passive, readable: cold mist always falling off the staff's crystal, a glint now and then. */
    @Override
    public void tick(long now) {
        if (now % 5 != 0) return;
        Location head = ToolsA.held(ctx.player(), 2.15, 0.45, 0.25);
        ToolsA.fade(head, WHITE, ICE, 0.7f, 1, 0.08);
        if (now % 20 == 0) Fx.particle(head, Particle.SNOWFLAKE, 1, 0.05, 0.005);
        if (now % 35 == 0) Fx.particle(head, Particle.END_ROD, 1, 0.05, 0.005);
    }

    /** Frost on a player's screen (the powder-snow overlay; never enough to freeze them for real). */
    private static void rime(LivingEntity t, int level) {
        if (t instanceof Player tp) tp.setFreezeTicks(Math.min(120, Math.max(tp.getFreezeTicks(), level)));
    }

    /** Ice crystals sprouting round t's feet (the pack's icicles), melting away after life ticks. */
    private void crystals(LivingEntity t, int n, float size, int life) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n + rnd.nextDouble(0.5);
            Location at = t.getLocation().add(Math.cos(a) * 0.45, 0, Math.sin(a) * 0.45);
            at.setYaw((float) Math.toDegrees(-a));
            at.setPitch(0);
            ItemDisplay d = ctx.track(Models.show(ctx, at, "ability_fx_icicle", Material.PACKED_ICE, 0.05f), life);
            Quaternionf lean = new Quaternionf().rotateX((float) Math.toRadians(rnd.nextDouble(15, 35)));
            float s = size * (float) rnd.nextDouble(0.75, 1.1);
            ctx.later(1, () -> Models.pose(d, new Vector3f(), lean, s, 3));
            ctx.later(Math.max(2, life - 6), () -> Models.pose(d, new Vector3f(0, -0.2f, 0), lean, 0.01f, 6));
        }
    }

    @Override
    public void swing() {
        Fx.soundVaried(ctx.player().getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.45f, 1.9f);
    }

    @Override
    public void bolt(Projectile shot) {
        Fx.soundVaried(ctx.player().getEyeLocation(), Sound.ENTITY_PLAYER_HURT_FREEZE, 0.25f, 1.8f);
        Location tip = ctx.player().getEyeLocation().add(ctx.player().getEyeLocation().getDirection().multiply(0.7));
        ToolsA.fade(tip, WHITE, ICE, 0.8f, 3, 0.06);
        shot.look(at -> ctx.block(at, PACKED.createBlockData(), 0.2f, true)).spin(40)
                .trail(at -> {
                    Fx.dust(at, ICE, 0.8f, 1, 0.03);
                    ToolsA.fade(at, WHITE, DEEP, 0.7f, 1, 0.03);
                    Fx.particle(at, Particle.SNOWFLAKE, 1, 0.03, 0.005);
                })
                .onEnd(at -> {
                    Fx.particle(at, Particle.ITEM_SNOWBALL, 5, 0.1, 0.05);
                    Fx.dust(at, WHITE, 0.7f, 4, 0.12);
                    ToolsA.crumbs(at, CLEAR.createBlockData(), 4, 0.08, 0.08);
                    Fx.ring(at, 0.3, 6, WHITE, 0.6f);
                });
    }

    @Override
    public void dealt(Hit hit) {
        if (hit.kind() == Hit.Kind.ZONE) return;
        LivingEntity t = hit.victim();
        chill(t);
        if (hit.basic()) {
            Location at = Ctx.middle(t);
            Fx.sound(at, Sound.BLOCK_GLASS_HIT, 0.6f, 1.7f);
            Fx.sound(at, Sound.BLOCK_AMETHYST_CLUSTER_HIT, 0.4f, 2f);
            Fx.sound(at, "frost.shatter", 0.3f, 1.6f);
            Fx.particle(at, Particle.SNOWFLAKE, 6, 0.25, 0.03);
            Fx.dust(at, WHITE, 0.9f, 5, 0.25);
            ToolsA.crumbs(at, CLEAR.createBlockData(), 6, 0.15, 0.15);
            ToolsA.fade(at, WHITE, ICE, 1f, 3, 0.2);
        }
    }

    /** One more stack of chill: slower by a step for a while, up to the cap. */
    private void chill(LivingEntity t) {
        long now = ctx.now();
        Chill c = chills.get(t.getUniqueId());
        int max = Math.max(1, (int) Math.round(p.num("chill_max") / p.num("chill_slow")));
        int stacks = c != null && c.until > now ? Math.min(max, c.stacks + 1) : 1;
        int ticks = p.ticks("chill_seconds");
        chills.put(t.getUniqueId(), new Chill(stacks, now + ticks));
        ctx.slow(t, ticks, stacks * p.num("chill_slow") / 100.0);
        // the frost climbs higher with each stack
        Location feet = t.getLocation();
        Fx.ring(feet.clone().add(0, 0.1, 0), 0.55, 10, stacks >= max ? WHITE : ICE, 1f);
        for (int k = 0; k < stacks; k++) Fx.particle(feet.clone().add(0, 0.3 + 0.45 * k, 0), Particle.SNOWFLAKE, 3, 0.25, 0.01);
        rime(t, 40 + 25 * stacks);
        if (stacks >= max) {
            Fx.sound(feet, Sound.BLOCK_POWDER_SNOW_STEP, 0.8f, 0.7f);
            ToolsA.fade(feet.clone().add(0, 0.6, 0), WHITE, DEEP, 1f, 5, 0.3);
        }
    }

    // ------------------------------------------------------------------------------------------
    // 얼음 창: a lance of ice through the line
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        Player me = ctx.player();
        Location eye = me.getEyeLocation();
        Vector dir = eye.getDirection();
        Location from = eye.clone().add(dir.clone().multiply(0.8)).add(0, -0.2, 0);
        // the wind-up: frost gathers to a point at the staff's tip with a rising crackle
        Fx.sound(eye, Sound.BLOCK_GLASS_PLACE, 1f, 0.6f);
        Fx.sound(eye, Sound.ENTITY_PLAYER_HURT_FREEZE, 0.8f, 0.7f);
        Fx.sound(eye, Sound.ITEM_TRIDENT_THROW, 1f, 0.6f);
        Fx.sound(eye, "frost.charge", 0.8f, 1.3f);
        Fx.sound(eye, "frost.cast", 1.1f, 1f);
        Palette pal = ctx.spec().palette();
        Sink s = VfxWorld.active(ctx);
        lanceCast(s, VfxWorld.v(from), VfxWorld.v(dir), pal);
        float len = 2.4f;
        BlockDisplay[] shine = new BlockDisplay[1];
        ctx.projectile(from, dir).speed(p.num("lance_speed")).radius(0.5).range(p.num("lance_range"))
                .pierce(p.integer("lance_targets") - 1)
                .look(at -> {
                    BlockDisplay body = ctx.block(at, Material.PACKED_ICE.createBlockData(), 1, true);
                    body.setTransformation(new Transformation(new Vector3f(-0.15f, -0.15f, -len / 2), new Quaternionf(), new Vector3f(0.3f, 0.3f, len),
                            new Quaternionf()));
                    shine[0] = ctx.block(at, Material.BLUE_ICE.createBlockData(), 1, true);
                    shine[0].setTransformation(new Transformation(new Vector3f(-0.09f, -0.09f, len / 2 - 0.1f), new Quaternionf(),
                            new Vector3f(0.18f, 0.18f, 0.7f), new Quaternionf()));
                    return body;
                })
                .trail(at -> {
                    if (shine[0] != null && shine[0].isValid()) shine[0].teleport(at);
                    // afterimages: a ghost of the lance left behind every other tick, thinning out
                    if (ctx.now() % 2 == 0) ghost(at, len);
                    lanceFly(s, VfxWorld.v(at), VfxWorld.v(at.getDirection()), pal, ctx.now());
                })
                .onHit((t, at) -> {
                    ctx.damageShot(t, p.num("lance_damage"), Hit.Kind.ACTIVE);
                    ctx.freeze(t, p.ticks("lance_freeze"));
                    Location m = Ctx.middle(t);
                    Fx.sound(m, Sound.BLOCK_GLASS_BREAK, 1f, 1.3f);
                    Fx.sound(m, Sound.ITEM_TRIDENT_HIT, 0.9f, 1.2f);
                    Fx.sound(m, Sound.BLOCK_POWDER_SNOW_BREAK, 1f, 0.6f);
                    m.getWorld().spawnParticle(Particle.BLOCK, m, 16, 0.3, 0.4, 0.3, 0, Material.ICE.createBlockData());
                    lanceHit(s, VfxWorld.v(m), VfxWorld.v(me.getEyeLocation()), pal);
                    Fx.sound(m, "frost.shatter", 1.1f, 1f);
                    Fx.hitStop(ctx, t, 2, null);
                    crystals(t, 3, 0.8f, p.ticks("lance_freeze") + 14);
                    rime(t, 110);
                    if (t instanceof Player tp) tp.playSound(tp, Sound.ENTITY_PLAYER_HURT_FREEZE, 1f, 0.6f);
                })
                .onEnd(at -> {
                    if (shine[0] != null && shine[0].isValid()) shine[0].remove();
                    Fx.sound(at, Sound.BLOCK_GLASS_BREAK, 0.8f, 1.6f);
                    Fx.sound(at, "frost.shatter", 0.7f, 1.2f);
                    at.getWorld().spawnParticle(Particle.BLOCK, at, 12, 0.25, 0.25, 0.25, 0, PACKED.createBlockData());
                    if (!gone) lanceEnd(s, VfxWorld.v(at), VfxWorld.v(at.getDirection()), pal);
                })
                .launch();
        return Result.ok();
    }

    /** A ghost of the lance where it was, fading thinner over a few ticks. */
    private void ghost(Location at, float len) {
        BlockDisplay g = ctx.track(ctx.block(at, Material.LIGHT_BLUE_STAINED_GLASS.createBlockData(), 1, true), 5);
        g.setTransformation(new Transformation(new Vector3f(-0.12f, -0.12f, -len / 2), new Quaternionf(), new Vector3f(0.24f, 0.24f, len), new Quaternionf()));
        ctx.later(1, () -> {
            if (!g.isValid()) return;
            g.setInterpolationDelay(0);
            g.setInterpolationDuration(4);
            g.setTransformation(new Transformation(new Vector3f(-0.01f, -0.01f, -len / 2), new Quaternionf(), new Vector3f(0.02f, 0.02f, len * 0.6f), new Quaternionf()));
        });
    }

    // ------------------------------------------------------------------------------------------
    // 얼음 감옥: the ring of frost, cages, the burst
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        if (!gone) shut(ctx.player().getLocation(), p.num("prison_radius"));
        return Result.ok();
    }

    private void shut(Location c, double r) {
        int hold = p.ticks("prison_seconds");
        // at once: the cold bursts out of the caster, one ring of frost racing to the reach, everyone in it caged
        Fx.sound(c, Sound.BLOCK_GLASS_PLACE, 1.6f, 0.5f);
        Fx.sound(c, Sound.ENTITY_PLAYER_HURT_FREEZE, 1.5f, 0.6f);
        Fx.sound(c, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 1.2f, 0.5f);
        Fx.sound(c, "frost.prison", 2f, 1f);
        Palette pal = ctx.spec().palette();
        Sink s = VfxWorld.ult(ctx);
        burst(s, VfxWorld.v(c), r, pal);
        List<LivingEntity> caught = ctx.enemiesIn(Shape.circle(r), c);
        for (int i = 0; i < caught.size(); i++) {
            LivingEntity t = caught.get(i);
            int got = ctx.freeze(t, hold);
            if (got > 0) cage(t, got);
            V feet = VfxWorld.v(t.getLocation());
            s.later(2 + i % 3, () -> Vfx.pillar(s, feet, pal, 0.75, 2.8, 3));
            rime(t, 120);
            if (t instanceof Player tp) tp.playSound(tp, Sound.BLOCK_GLASS_PLACE, 1f, 0.5f);
        }
        ctx.later(hold, () -> {
            if (gone) return;
            Fx.sound(c, Sound.BLOCK_GLASS_BREAK, 2f, 0.6f);
            Fx.sound(c, Sound.BLOCK_GLASS_BREAK, 1.5f, 1.1f);
            Fx.sound(c, Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 1.6f);
            Fx.sound(c, "frost.shatter", 2f, 0.7f);
            int k = 0;
            for (LivingEntity t : caught) {
                if (!t.isValid() || !ctx.isEnemy(t)) continue;
                Location m = Ctx.middle(t);
                ctx.damage(t, p.num("prison_damage"), Hit.Kind.ULTIMATE);
                ctx.slow(t, p.ticks("prison_slow_seconds"), p.num("prison_slow") / 100.0);
                m.getWorld().spawnParticle(Particle.BLOCK, m, 30, 0.5, 0.7, 0.5, 0, CLEAR.createBlockData());
                V mid = VfxWorld.v(m);
                s.later(k++ % 3, () -> shatter(s, mid, pal));
                Fx.hitStop(ctx, t, 3, null);
            }
        });
    }

    /** Real ice round a frozen target (feet and head on every side, a lid), melting when the freeze ends. */
    private void cage(LivingEntity t, int ticks) {
        Block feet = t.getLocation().getBlock();
        // stood in the middle of its block, so the walls close round it and never into it
        Location mid = feet.getLocation().add(0.5, 0, 0.5);
        mid.setYaw(t.getLocation().getYaw());
        mid.setPitch(t.getLocation().getPitch());
        if (t.getLocation().getY() - feet.getY() < 0.2) ctx.teleport(t, mid.add(0, t.getLocation().getY() - feet.getY(), 0));
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (int dy = 0; dy <= 2; dy++)
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++) {
                    boolean side = dx != 0 || dz != 0;
                    if (dy < 2 && !side || dy == 2 && side && (dx != 0 && dz != 0)) continue;
                    ctx.tempBlock(feet.getRelative(dx, dy, dz), rnd.nextInt(4) == 0 ? Material.PACKED_ICE.createBlockData() : Material.ICE.createBlockData(), ticks);
                }
    }

    // ------------------------------------------------------------------------------------------
    // The looks (pure: previewed by SkillLooks1Test)
    // ------------------------------------------------------------------------------------------

    /** The lance leaving the staff: a flare, a ring of frost thrown forward, a star of ice round the tip. */
    static void lanceCast(Sink s, V from, V dir, Palette p) {
        Vfx.muzzle(s, from, dir, p);
        Vfx.pulse(s, from, dir, p, 1.1, 3);
        Vfx.spikes(s, from, dir, p, 6, 0.6);
        s.spawn(Kind.SNOWFLAKE, from, 8, 0.2, 0.06, 0);
    }

    /** One tick of its flight: streaks of frost peeling back off it, a white glint at the head, snow shed. */
    static void lanceFly(Sink s, V at, V dir, Palette p, long now) {
        V f = dir.norm();
        for (int i = 0; i < 4; i++) {
            V side = V.random().mul(0.12);
            s.trail(at.add(f, -0.6 * i).add(side), at.add(f, -2.2 - 0.6 * i).add(side, 2.5), i == 0 ? p.core() : p.body(), 4 + i);
        }
        s.dust(at.add(f, 1.1), p.core(), p.body(), 1.2f);
        s.dust(at.add(f, -1.3), p.body(), p.edge(), 1.1f);
        s.spawn(Kind.SNOWFLAKE, at, 2, 0.12, 0.01, 0);
        if (now % 2 == 0) s.spawn(Kind.END_ROD, at.add(f, 1.1), 1, 0.03, 0.01, 0);
    }

    /** The lance through a body: a strike, a star of ice spikes bursting out square to it. */
    static void lanceHit(Sink s, V m, V from, Palette p) {
        Vfx.strike(s, m, from.sub(m), p, 1.2);
        s.later(1, () -> Vfx.spikes(s, m, from.sub(m), p, 8, 1.3));
        s.spawn(Kind.SNOWFLAKE, m, 8, 0.3, 0.05, 0);
    }

    /** Where it ends: it breaks into glinting splinters and snow. */
    static void lanceEnd(Sink s, V at, V dir, Palette p) {
        Vfx.sparkle(s, at, at.add(dir.norm(), -3), p, 0.7, 5);
        for (int i = 0; i < 10; i++) {
            V d = Vfx.sphereDir(i, 10, 0.2);
            s.trail(at, at.add(d, 1.1).up(-0.5), i % 2 == 0 ? p.core() : p.body(), 6);
        }
        s.spawn(Kind.SNOWFLAKE, at, 10, 0.3, 0.05, 0);
    }

    /** The prison's moment: the cold bursts out of the caster, a ring of ice spikes round them, a wave of frost to the reach. */
    static void burst(Sink s, V c, double r, Palette p) {
        for (int i = 0; i < 12; i++) {
            double a = Math.PI * 2 * i / 12;
            V d = new V(Math.cos(a), 0, Math.sin(a));
            V root = c.add(d, 1.2).up(0.1);
            s.trail(root, root.add(d, 0.5).up(1.1 + (i % 2) * 0.6), i % 2 == 0 ? p.core() : p.body(), 2);
            s.dust(root.add(d, 0.3).up(0.7), p.body(), p.edge(), 1.3f);
        }
        s.spawn(Kind.SNOWFLAKE, c.up(1), 20, 0.6, 0.1, 0);
        s.later(1, () -> Vfx.shockwave(s, c, p, r + 0.5, 6));
    }

    /** A cage breaking: ice bursting off the body, splinters falling, snow. */
    static void shatter(Sink s, V m, Palette p) {
        Vfx.strike(s, m, V.UP, p, 1.8);
        for (int i = 0; i < 14; i++) {
            V d = Vfx.sphereDir(i, 14, 0.7);
            s.trail(m.add(d, 0.4), m.add(d, 1.6).up(-1.1), i % 3 == 0 ? p.core() : p.body(), 8 + i % 4);
        }
        s.spawn(Kind.SNOWFLAKE, m, 10, 0.5, 0.08, 0);
    }
}
