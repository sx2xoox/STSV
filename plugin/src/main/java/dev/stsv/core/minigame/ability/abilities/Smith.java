package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.VfxWorld;
import dev.stsv.core.minigame.ability.kit.stage.Limits;
import dev.stsv.core.minigame.ability.kit.stage.Place;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Cast;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/**
 * 대장장이 (smith): a forge hammer with a head the size of a chest; slow, and every blow lands like an anvil.
 * <ul>
 *   <li>passive 강철 피부: takes less from weapon blows (sparks fly off them, a clank)</li>
 *   <li>active 내려찍기: the hammer goes up (a beat), comes down; the ground cracks open in a cone in front, red-hot
 *       seams in the cracks, chunks of floor thrown up, everyone in it thrown into the air</li>
 *   <li>ultimate 모루 낙하: a giant anvil appears over where you look and drops within half a second (a thin ring the only
 *       warning): the middle is crushed and stunned, the edge hurt less</li>
 * </ul>
 * Colour language: forge copper, red-hot orange, iron grey, sparks. The skills are drawn with the stage (display sprites:
 * {@link SmithLooks}): heat drawn into the lifted hammer, then the floor ripped open in white-hot seams with ridges of
 * broken floor marching out along the cone; the pack's anvil appearing high in a flash, hanging on a thread of iron
 * over its spreading shadow, dropping with a tail of heat into a star of glowing cracks. Particles are only sparks.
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
        Fx.particle(at, Particle.CRIT, 5, 0.3, 0.3);
        Fx.sound(at, "smith.clang", 0.35f, 1.6f);
        // the blow rings off the steel skin: a star and a ring of iron light
        ctx.cast(Limits.Tier.BASIC).play(Place.at(VfxWorld.v(at)), SmithLooks.clang(SmithLooks.IRON, 0.8));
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
        Cast cast = ctx.cast(Limits.Tier.ACTIVE);
        cast.play(Place.at(VfxWorld.v(me.getLocation().add(0, 2.5, 0))), SmithLooks.lift(ctx.spec().palette(), Math.max(2, p.ticks("slam_windup"))));
        ctx.later(p.ticks("slam_windup"), () -> {
            if (!gone && me.isValid()) slam(cast, me.getLocation(), f);
        });
        return Result.ok();
    }

    private void slam(Cast cast, Location from, Vector f) {
        double len = p.num("slam_length"), half = p.num("slam_angle") / 2;
        Fx.sound(from, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 1.4f, 0.7f);
        Fx.sound(from, Sound.BLOCK_ANVIL_LAND, 0.9f, 0.6f);
        Fx.sound(from, Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 0.7f);
        Fx.sound(from, "smith.slam", 1.6f, 1f);
        Fx.shakeAround(from, len + 2, ctx.others());
        Palette pal = ctx.spec().palette();
        cast.play(Place.facing(VfxWorld.v(from), VfxWorld.v(f)), SmithLooks.slam(pal, len, Math.toRadians(half), ctx.now()));
        Fx.particle(from.clone().add(f.clone().multiply(1.2)).add(0, 0.3, 0), Particle.LAVA, 3, 0.3, 0);
        for (LivingEntity t : ctx.enemiesIn(Shape.cone(f, half, len), from)) {
            ctx.damage(t, p.num("slam_damage"), Hit.Kind.ACTIVE);
            ctx.knockUp(t, p.num("slam_lift"), p.ticks("slam_airborne"));
            Location m = Ctx.middle(t);
            cast.play(Place.at(VfxWorld.v(m)), SmithLooks.clang(pal, 1));
            Fx.sound(m, "smith.clang", 0.7f, 0.8f);
            if (t instanceof Player tp) Fx.shake(tp);
        }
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
        // the pack's anvil, as long as the circle is wide: it appears high up, hangs swaying, and drops (one timeline)
        float height = 7;
        Palette pal = ctx.spec().palette();
        Cast cast = ctx.cast(Limits.Tier.ULTIMATE);
        cast.play(Place.facing(VfxWorld.v(c), VfxWorld.v(me.getLocation().getDirection())), SmithLooks.anvilDrop(pal, r, warn, fall));
        Fx.sound(me.getLocation(), Sound.BLOCK_ANVIL_USE, 1f, 0.5f);
        Fx.sound(me.getLocation(), "smith.lift", 1.4f, 0.6f);
        Fx.sound(c, Sound.BLOCK_CHAIN_PLACE, 1.5f, 0.5f);
        // it sways a little up there while the warning fills, red-hot sparks dripping off its face
        ctx.repeat(Math.max(1, (warn - fall) / 2), 2, (task, i) -> {
            if (gone) return;
            Fx.particle(c.clone().add(0, height - i * 0.08f - 0.1, 0), Particle.FALLING_LAVA, 1, r * 0.3, 0);
            if (i % 4 == 0) Fx.sound(c.clone().add(0, 6, 0), Sound.BLOCK_CHAIN_STEP, 0.8f, 0.6f);
        });
        ctx.later(warn - fall, () -> {
            if (!gone) Fx.sound(c, Sound.ITEM_MACE_SMASH_AIR, 1.5f, 0.5f);
        });
        ctx.telegraph(Shape.circle(r), c, warn).then(() -> {
            if (!gone) land(cast, c, r);
        });
        return Result.ok();
    }

    private void land(Cast cast, Location c, double r) {
        Fx.sound(c, Sound.BLOCK_ANVIL_LAND, 2f, 0.5f);
        Fx.sound(c, "smith.anvil", 2.2f, 1f);
        Fx.sound(c, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 2f, 0.6f);
        Fx.sound(c, Sound.ENTITY_GENERIC_EXPLODE, 1.2f, 0.6f);
        Palette pal = ctx.spec().palette();
        cast.play(Place.at(VfxWorld.v(c)), SmithLooks.anvilLand(pal, r, ctx.now()));
        Fx.particle(c.clone().add(0, 0.4, 0), Particle.LAVA, 4, r * 0.3, 0);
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
            cast.play(Place.at(VfxWorld.v(Ctx.middle(t))), SmithLooks.clang(pal, core ? 1.2 : 0.9));
        }
    }
}
