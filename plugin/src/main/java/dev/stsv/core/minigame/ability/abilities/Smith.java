package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Models;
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
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;

/**
 * 대장장이 (smith): a forge hammer with a head the size of a chest; slow, and every blow lands like an anvil.
 * <ul>
 *   <li>passive 강철 피부: takes less from weapon blows (sparks fly off them, a clank)</li>
 *   <li>active 내려찍기: the hammer goes up (a beat), comes down; the ground cracks open in a cone in front, red-hot
 *       seams in the cracks, chunks of floor thrown up, everyone in it thrown into the air</li>
 *   <li>ultimate 모루 낙하: a giant anvil appears over where you look and drops within half a second (a thin ring the only
 *       warning): the middle is crushed and stunned, the edge hurt less</li>
 * </ul>
 * Colour language: forge copper, red-hot orange, iron grey, sparks. The layers: the hammer's face always glowing, a glint
 * on the steel skin; every blow a clang and a fan of sparks with a second ghost of the swing; the slam gathered into the
 * hammer (embers drawn in) before it falls, then a flash of heat, a ring of red-hot light over the floor, cracks glowing;
 * the anvil (the pack's own, red-hot face down) hanging on a chain of dust, a whistle as it falls, a dome of heat and
 * the card on every screen under it, the floor split in a star of glowing cracks that smoke for seconds.
 */
public final class Smith extends Ability {

    private static final int HOT = 0xFF5A1F, IRON = 0x5C6170, SPARK = 0xFFD27A;

    private boolean gone;
    private long sparkReady;

    @Override
    public void end() {
        gone = true;
    }

    // ------------------------------------------------------------------------------------------
    // The hammer: a slow heavy swing, a blow with a hit-stop
    // ------------------------------------------------------------------------------------------

    /** The passive, readable: the hammer's striking face always red-hot, a glint running over the steel skin. */
    @Override
    public void tick(long now) {
        Player me = ctx.player();
        if (now % 5 == 0) ToolsA.fade(ToolsA.held(me, 1.55, 0.55, 0.35), HOT, IRON, 0.8f, 1, 0.08);
        if (now % 14 == 0) {
            double a = now * 0.21;
            Fx.dust(me.getLocation().add(Math.cos(a) * 0.45, 0.4 + (now % 28) / 20.0, Math.sin(a) * 0.45), 0xD9DEE8, 0.6f, 1, 0);
        }
    }

    @Override
    public void swing() {
        Player me = ctx.player();
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.5f, 0.55f);
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_IRON_GOLEM_ATTACK, 0.4f, 0.8f);
    }

    @Override
    public void dealt(Hit hit) {
        if (!hit.basic()) return;
        LivingEntity t = hit.victim();
        Location at = Ctx.middle(t);
        Fx.sound(at, Sound.BLOCK_ANVIL_LAND, 0.45f, 1.5f);
        Fx.sound(at, Sound.ENTITY_IRON_GOLEM_DAMAGE, 0.5f, 0.9f);
        Fx.particle(at, Particle.LAVA, 2, 0.1, 0);
        Fx.particle(at, Particle.CRIT, 14, 0.25, 0.45);
        Fx.dust(at, SPARK, 0.8f, 8, 0.35);
        Fx.sound(at, "smith.clang", 0.6f, 1.1f);
        ToolsA.fade(at, SPARK, HOT, 0.9f, 6, 0.3);
        Vector away = t.getLocation().toVector().subtract(ctx.player().getLocation().toVector()).setY(0);
        if (away.lengthSquared() > 1e-6) away.normalize();
        Fx.hitStop(ctx, t, 2, away.multiply(0.45).setY(0.25));
    }

    @Override
    public void beforeTake(Hit hit) {
        if (!hit.basic() || hit.projectile()) return;
        hit.multiply(1 - p.num("skin_reduction") / 100.0);
    }

    @Override
    public void taken(Hit hit) {
        if (!hit.basic() || hit.projectile() || ctx.now() < sparkReady) return;
        sparkReady = ctx.now() + 10;
        Location at = Ctx.middle(ctx.player());
        Fx.sound(at, Sound.BLOCK_ANVIL_PLACE, 0.35f, 1.9f);
        Fx.particle(at, Particle.CRIT, 8, 0.3, 0.3);
        Fx.dust(at, IRON, 1f, 5, 0.3);
        Fx.sound(at, "smith.clang", 0.35f, 1.6f);
        Fx.ring(at, 0.6, 10, 0xD9DEE8, 0.7f);
    }

    // ------------------------------------------------------------------------------------------
    // 내려찍기: up, then down; the ground breaks open in a cone
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        Player me = ctx.player();
        Vector dir = me.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 1e-6) dir = new Vector(0, 0, 1);
        dir.normalize();
        Vector f = dir;
        // the lift: the hammer goes up with a creak and a glow, a beat of stillness
        Fx.sound(me.getLocation(), Sound.BLOCK_GRINDSTONE_USE, 0.8f, 0.6f);
        Fx.sound(me.getLocation(), Sound.ITEM_ARMOR_EQUIP_IRON, 1f, 0.6f);
        Fx.sound(me.getLocation(), "smith.lift", 1.2f, 0.9f);
        // the heat drawn into the head while it hangs up there
        Sink s = VfxWorld.active(ctx);
        lift(s, VfxWorld.v(me.getLocation().add(0, 2.5, 0)), ctx.spec().palette(), Math.max(2, p.ticks("slam_windup")));
        ctx.later(p.ticks("slam_windup"), () -> {
            if (!gone && me.isValid()) slam(s, me.getLocation(), f);
        });
        return Result.ok();
    }

    private void slam(Sink s, Location from, Vector f) {
        double len = p.num("slam_length"), half = p.num("slam_angle") / 2;
        Fx.sound(from, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 1.4f, 0.7f);
        Fx.sound(from, Sound.BLOCK_ANVIL_LAND, 0.9f, 0.6f);
        Fx.sound(from, Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 0.7f);
        Fx.sound(from, "smith.slam", 1.6f, 1f);
        Fx.shakeAround(from, len + 2, ctx.others());
        Palette pal = ctx.spec().palette();
        slam(s, VfxWorld.v(from), VfxWorld.v(f), len, Math.toRadians(half), pal);
        for (LivingEntity t : ctx.enemiesIn(Shape.cone(f, half, len), from)) {
            ctx.damage(t, p.num("slam_damage"), Hit.Kind.ACTIVE);
            ctx.knockUp(t, p.num("slam_lift"), p.ticks("slam_airborne"));
            Location m = Ctx.middle(t);
            Vfx.tap(s, VfxWorld.v(m), VfxWorld.v(from).sub(VfxWorld.v(m)), pal);
            Fx.sound(m, "smith.clang", 0.7f, 0.8f);
            if (t instanceof Player tp) Fx.shake(tp);
        }
    }

    /** The lift: heat and sparks drawn into the hammer's head while it hangs up there. */
    static void lift(Sink s, V head, Palette p, int ticks) {
        for (int k = 0; k < ticks; k++) {
            int left = ticks - k;
            s.later(k, () -> {
                for (int i = 0; i < 6; i++) s.trail(head.add(V.random(), 1.4), head.add(V.random(), 0.1), i % 2 == 0 ? p.core() : p.body(), left);
            });
        }
        s.dust(head, p.core(), p.body(), 1.1f);
        s.spawn(Kind.LAVA, head, 2, 0.2, 0, 0);
    }

    /** A crack racing out along the floor from a to b over ticks: a glowing seam left in it, the floor thrown up along it. */
    static void crack(Sink s, V a, V b, Palette p, int ticks, boolean dust) {
        List<V> pts = Vfx.jagged(a, b, 0.3, 4);
        for (int i = 1; i < pts.size(); i++) {
            V x = pts.get(i - 1), y = pts.get(i);
            int when = ticks * (i - 1) / pts.size();
            int ii = i;
            s.later(when, () -> {
                s.trail(x.up(0.05), y.up(0.05), p.core(), 2);
                s.dust(y.up(0.04), p.core(), p.edge(), 1.2f);
                if (dust && ii % 3 == 0) s.crumbs(y.up(0.1), 3, 0.15, p.edge());
                if (dust && ii % 5 == 0) s.fling(Kind.DUST_PLUME, y.up(0.1), new V(0, 0.08, 0), 0);
            });
        }
    }

    /** The slam: a blast of heat where the hammer lands, three cracks racing out in the cone, the floor thrown up. */
    static void slam(Sink s, V from, V f, double len, double half, Palette p) {
        V hit = from.add(f, 1.2).up(0.1);
        for (int k = -1; k <= 1; k++) {
            double a = Math.atan2(f.z(), f.x()) + k * half * 0.7;
            V d = new V(Math.cos(a), 0, Math.sin(a));
            crack(s, from.add(d, 0.8), from.add(d, len), p, 4, true);
        }
        s.spawn(Kind.FLASH, hit.up(0.3), 1, 0, 0, p.body());
        s.spawn(Kind.EXPLOSION, hit.up(0.4), 1, 0.1, 0, 0xFFFFFF);
        for (int i = 0; i < 10; i++) {
            V d = Vfx.sphereDir(i, 20, 0.3);
            s.trail(hit.up(0.2), hit.add(new V(d.x(), Math.abs(d.y()) + 0.3, d.z()), 1.6), i % 2 == 0 ? p.core() : p.body(), 6);
        }
        s.spawn(Kind.LAVA, hit, 3, 0.3, 0, 0);
        s.crumbs(hit, 8, 0.4, p.edge());
        s.later(1, () -> Vfx.pulse(s, hit, V.UP, p, len * 0.7, 4));
        s.later(3, () -> s.spawn(Kind.CRIT, hit.up(0.3), 10, 0.6, 0.4, 0));
    }

    /** The anvil falling the last stretch: a hot streak of air behind it down the column. */
    static void drop(Sink s, V top, V c, Palette p, int ticks) {
        Vfx.fall(s, top, c.up(0.6), p, 0.7, ticks, null);
    }

    /** The landing: a blast of heat and sparks, a star of glowing cracks out of the middle, a wave over the floor. */
    static void land(Sink s, V c, double r, Palette p) {
        Vfx.explosion(s, c.up(0.5), p, 2.2);
        double turn = Math.random() * Math.PI;
        for (int i = 0; i < 6; i++) {
            V d = new V(Math.cos(turn + Math.PI * 2 * i / 6), 0, Math.sin(turn + Math.PI * 2 * i / 6));
            crack(s, c.add(d, 0.6), c.add(d, r * (1.0 + 0.3 * (i % 2))), p, 2, false);
        }
        s.later(3, () -> Vfx.shockwave(s, c, p, r * 1.5, 7));
    }

    // ------------------------------------------------------------------------------------------
    // 모루 낙하: the anvil hangs, its shadow spreads, it drops
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        Location c = ToolsA.ground(ctx, p.num("anvil_range"));
        double r = p.num("anvil_radius");
        int warn = Math.min(10, p.ticks("anvil_warning")), fall = 4;
        // the pack's anvil (1.8 blocks long at scale 1, standing on its pivot), as long as the circle is wide
        float size = (float) (r * 1.35 / 1.8);
        float height = 7;
        Sink s = VfxWorld.ult(ctx);
        Location stand = c.clone();
        stand.setYaw(me.getLocation().getYaw() + 90);
        stand.setPitch(0);
        ItemDisplay anvil = ctx.track(Models.show(ctx, stand, "ability_fx_anvil", Material.ANVIL, 1), warn + 30);
        anvil.setViewRange(4f);
        Models.pose(anvil, new Vector3f(0, height, 0), new Quaternionf(), size, 0);
        anvil.setDisplayWidth(size * 4);
        anvil.setDisplayHeight(height + size * 2);
        Fx.sound(me.getLocation(), Sound.BLOCK_ANVIL_USE, 1f, 0.5f);
        Fx.sound(me.getLocation(), "smith.lift", 1.4f, 0.6f);
        Fx.sound(c, Sound.BLOCK_CHAIN_PLACE, 1.5f, 0.5f);
        Fx.particle(c.clone().add(0, height, 0), Particle.LARGE_SMOKE, 20, size * 0.4, 0.02);
        // it sways a little up there while the warning fills
        ctx.repeat(Math.max(1, (warn - fall) / 2), 2, (task, i) -> {
            if (!anvil.isValid()) return;
            float sway = (float) Math.sin(i * 0.7) * 0.12f;
            Models.pose(anvil, new Vector3f(sway, height - i * 0.08f, 0), new Quaternionf().rotateY(sway * 0.3f).rotateZ(sway * 0.4f), size, 2);
            // it hangs from the sky on a chain (a dotted line of iron), red-hot sparks dripping off its face
            Fx.particle(c.clone().add(0, height - i * 0.08f - 0.1, 0), Particle.FALLING_LAVA, 1, size * 0.3, 0);
            if (i % 4 == 0) Fx.sound(c.clone().add(0, 6, 0), Sound.BLOCK_CHAIN_STEP, 0.8f, 0.6f);
        });
        ctx.later(warn - fall, () -> {
            if (gone || !anvil.isValid()) return;
            Models.pose(anvil, new Vector3f(0, -0.1f, 0), new Quaternionf(), size, fall);
            Fx.sound(c, Sound.ITEM_MACE_SMASH_AIR, 1.5f, 0.5f);
            drop(s, VfxWorld.v(c.clone().add(0, height, 0)), VfxWorld.v(c), ctx.spec().palette(), fall);
        });
        ctx.telegraph(Shape.circle(r), c, warn).then(() -> {
            if (!gone) land(s, c, r, anvil, size);
        });
        return Result.ok();
    }

    private void land(Sink s, Location c, double r, ItemDisplay anvil, float size) {
        Fx.sound(c, Sound.BLOCK_ANVIL_LAND, 2f, 0.5f);
        Fx.sound(c, "smith.anvil", 2.2f, 1f);
        Fx.sound(c, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 2f, 0.6f);
        Fx.sound(c, Sound.ENTITY_GENERIC_EXPLODE, 1.2f, 0.6f);
        Palette pal = ctx.spec().palette();
        land(s, VfxWorld.v(c), r, pal);
        Fx.shakeAround(c, r + 10, ctx.others());
        double inner = r * p.num("anvil_core") / 100.0;
        for (LivingEntity t : ctx.enemiesIn(Shape.circle(r), c)) {
            double d = Math.hypot(t.getLocation().getX() - c.getX(), t.getLocation().getZ() - c.getZ());
            boolean core = d <= inner + t.getWidth() / 2;
            ctx.damage(t, p.num(core ? "anvil_damage" : "anvil_edge_damage"), Hit.Kind.ULTIMATE);
            if (core) ctx.stun(t, p.ticks("anvil_stun"));
            Vector away = t.getLocation().toVector().subtract(c.toVector()).setY(0);
            if (away.lengthSquared() > 1e-6) away.normalize();
            Fx.hitStop(ctx, t, core ? 4 : 2, core ? null : away.multiply(0.7).setY(0.3));
            Vfx.tap(s, VfxWorld.v(Ctx.middle(t)), VfxWorld.v(c).sub(VfxWorld.v(Ctx.middle(t))), pal);
        }
        // it sits there a moment, then sinks into the ground
        ctx.later(18, () -> {
            if (!anvil.isValid()) return;
            Models.pose(anvil, new Vector3f(0, -size * 0.9f, 0), new Quaternionf(), size, 10);
            Fx.particle(c.clone().add(0, 0.3, 0), Particle.LARGE_SMOKE, 8, r * 0.3, 0.01);
        });
    }
}
