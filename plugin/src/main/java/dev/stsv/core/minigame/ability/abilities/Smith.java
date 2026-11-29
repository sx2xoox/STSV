package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 대장장이 (smith): a forge hammer with a head the size of a chest; slow, and every blow lands like an anvil.
 * <ul>
 *   <li>passive 강철 피부: takes less from weapon blows (sparks fly off them, a clank)</li>
 *   <li>active 내려찍기: the hammer goes up (a beat), comes down; the ground cracks open in a cone in front, red-hot
 *       seams in the cracks, chunks of floor thrown up, everyone in it thrown into the air</li>
 *   <li>ultimate 모루 낙하: a giant anvil appears high over where you look and hangs there while its shadow (the warning)
 *       spreads; then it drops: the middle is crushed and stunned, the edge hurt less</li>
 * </ul>
 * Colour language: forge copper, red-hot orange, iron grey, sparks.
 */
public final class Smith extends Ability {

    private static final int COPPER = 0xC8743A, HOT = 0xFF5A1F, IRON = 0x5C6170, SPARK = 0xFFD27A;

    private boolean gone;
    private long sparkReady;

    @Override
    public void end() {
        gone = true;
    }

    // ------------------------------------------------------------------------------------------
    // The hammer: a slow heavy swing, a blow with a hit-stop
    // ------------------------------------------------------------------------------------------

    @Override
    public void swing() {
        Player me = ctx.player();
        Fx.slash(me, COPPER, 2.4, true);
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
        Fx.particle(me.getLocation().add(0, 2.6, 0), Particle.LAVA, 4, 0.2, 0);
        Fx.dust(me.getLocation().add(0, 2.4, 0), HOT, 1.4f, 10, 0.3);
        ctx.later(p.ticks("slam_windup"), () -> {
            if (!gone && me.isValid()) slam(me.getLocation(), f);
        });
        return Result.ok();
    }

    private void slam(Location from, Vector f) {
        double len = p.num("slam_length"), half = p.num("slam_angle") / 2;
        Fx.sound(from, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 1.4f, 0.7f);
        Fx.sound(from, Sound.BLOCK_ANVIL_LAND, 0.9f, 0.6f);
        Fx.sound(from, Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 0.7f);
        Fx.shake(ctx.player());
        Fx.shakeAround(from, len + 2, ctx.audience());
        BlockData floor = ToolsA.floorData(from);
        // three cracks fanning out, red-hot seams in them, the floor spraying up along them
        for (int k = -1; k <= 1; k++) {
            Vector d = f.clone().rotateAroundY(Math.toRadians(k * half * 0.7));
            Location a = from.clone().add(d.clone().multiply(0.8)).add(0, 0.03, 0);
            Location b = from.clone().add(d.clone().multiply(len)).add(0, 0.03, 0);
            BlockDisplay crack = ToolsA.beam(ctx, a, b, Material.BLACKSTONE.createBlockData(), 1, 34);
            crack.setTransformation(flat(d, 0.32f, (float) a.distance(b)));
            BlockDisplay seam = ToolsA.beam(ctx, a.clone().add(0, 0.02, 0), b.clone().add(0, 0.02, 0), Material.MAGMA_BLOCK.createBlockData(), 1, 28);
            seam.setTransformation(flat(d, 0.14f, (float) a.distance(b)));
            for (double t = 1; t <= len; t += 0.8) {
                Location at = from.clone().add(d.clone().multiply(t));
                at.getWorld().spawnParticle(Particle.BLOCK, at.clone().add(0, 0.2, 0), 6, 0.2, 0.1, 0.2, 0, floor);
                Fx.particle(at.clone().add(0, 0.1, 0), Particle.DUST_PLUME, 2, 0.1, 0.02);
            }
        }
        ToolsA.debris(ctx, from.clone().add(f.clone().multiply(len * 0.5)), floor, 5, 1.1);
        Fx.particle(from.clone().add(f.clone().multiply(1.2)).add(0, 0.2, 0), Particle.EXPLOSION, 1, 0, 0);
        Fx.particle(from.clone().add(f.clone().multiply(1.2)).add(0, 0.3, 0), Particle.LAVA, 6, 0.4, 0);
        for (LivingEntity t : ctx.enemiesIn(Shape.cone(f, half, len), from)) {
            ctx.damage(t, p.num("slam_damage"), Hit.Kind.ACTIVE);
            ctx.knockUp(t, p.num("slam_lift"), p.ticks("slam_airborne"));
            Location m = Ctx.middle(t);
            Fx.particle(m, Particle.CRIT, 18, 0.3, 0.4);
            Fx.dust(m, SPARK, 1f, 8, 0.3);
            if (t instanceof Player tp) Fx.shake(tp);
        }
    }

    /** A strip lying on the ground along d (a crack): thick across, len along. */
    private static Transformation flat(Vector d, float thick, float len) {
        Quaternionf q = ToolsA.toward(d.clone().setY(0));
        Vector3f shift = q.transform(new Vector3f(-thick / 2, 0, 0));
        return new Transformation(shift, q, new Vector3f(thick, 0.03f, len), new Quaternionf());
    }

    // ------------------------------------------------------------------------------------------
    // 모루 낙하: the anvil hangs, its shadow spreads, it drops
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        Location c = ToolsA.ground(ctx, p.num("anvil_range"));
        double r = p.num("anvil_radius");
        int warn = p.ticks("anvil_warning"), fall = 5;
        float size = (float) (r * 0.95);
        float height = 15;
        BlockDisplay anvil = ctx.track(ctx.block(c, Material.ANVIL.createBlockData(), 1, false), warn + 30);
        anvil.setTransformation(new Transformation(new Vector3f(-size / 2, height, -size / 2), new Quaternionf(), new Vector3f(size), new Quaternionf()));
        anvil.setDisplayWidth(size * 2);
        anvil.setDisplayHeight(height + size);
        Fx.sound(me.getLocation(), Sound.BLOCK_ANVIL_USE, 1f, 0.5f);
        Fx.sound(c, Sound.BLOCK_CHAIN_PLACE, 1.5f, 0.5f);
        Fx.particle(c.clone().add(0, height, 0), Particle.LARGE_SMOKE, 20, size * 0.4, 0.02);
        // it sways a little up there while the warning fills
        ctx.repeat(warn - fall, 2, (task, i) -> {
            if (!anvil.isValid()) return;
            float sway = (float) Math.sin(i * 0.7) * 0.12f;
            anvil.setInterpolationDelay(0);
            anvil.setInterpolationDuration(2);
            anvil.setTransformation(new Transformation(new Vector3f(-size / 2 + sway, height - i * 0.08f, -size / 2), new Quaternionf().rotateY(sway * 0.3f),
                    new Vector3f(size), new Quaternionf()));
            if (i % 4 == 0) Fx.sound(c.clone().add(0, 6, 0), Sound.BLOCK_CHAIN_STEP, 0.8f, 0.6f);
        });
        ctx.later(warn - fall, () -> {
            if (gone || !anvil.isValid()) return;
            anvil.setInterpolationDelay(0);
            anvil.setInterpolationDuration(fall);
            anvil.setTransformation(new Transformation(new Vector3f(-size / 2, -0.1f, -size / 2), new Quaternionf(), new Vector3f(size), new Quaternionf()));
            Fx.sound(c, Sound.ITEM_MACE_SMASH_AIR, 1.5f, 0.5f);
        });
        ctx.telegraph(Shape.circle(r), c, warn).then(() -> {
            if (!gone) land(c, r, anvil, size);
        });
        return Result.ok();
    }

    private void land(Location c, double r, BlockDisplay anvil, float size) {
        Fx.sound(c, Sound.BLOCK_ANVIL_LAND, 2f, 0.5f);
        Fx.sound(c, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 2f, 0.6f);
        Fx.sound(c, Sound.ENTITY_GENERIC_EXPLODE, 1.2f, 0.6f);
        Fx.particle(c.clone().add(0, 0.6, 0), Particle.EXPLOSION_EMITTER, 1, 0, 0);
        Fx.particle(c.clone().add(0, 0.4, 0), Particle.FLASH, 1, 0, 0, SPARK);
        Fx.particle(c.clone().add(0, 0.3, 0), Particle.CRIT, 60, r * 0.4, 0.6);
        Fx.particle(c.clone().add(0, 0.3, 0), Particle.LAVA, 10, r * 0.3, 0);
        Fx.particle(c.clone().add(0, 0.2, 0), Particle.CAMPFIRE_COSY_SMOKE, 14, r * 0.35, 0.02);
        Fx.shockwave(c.clone().add(0, 0.05, 0), r, COPPER);
        Fx.shockwave(c.clone().add(0, 0.05, 0), r * 1.5, IRON);
        BlockData floor = ToolsA.floorData(c);
        c.getWorld().spawnParticle(Particle.BLOCK, c.clone().add(0, 0.3, 0), 80, r * 0.4, 0.2, r * 0.4, 0, floor);
        ToolsA.debris(ctx, c, floor, 7, 1.5);
        Fx.shakeAround(c, r + 10, ctx.audience());
        double inner = r * p.num("anvil_core") / 100.0;
        for (LivingEntity t : ctx.enemiesIn(Shape.circle(r), c)) {
            double d = Math.hypot(t.getLocation().getX() - c.getX(), t.getLocation().getZ() - c.getZ());
            boolean core = d <= inner + t.getWidth() / 2;
            ctx.damage(t, p.num(core ? "anvil_damage" : "anvil_edge_damage"), Hit.Kind.ULTIMATE);
            if (core) ctx.stun(t, p.ticks("anvil_stun"));
            Vector away = t.getLocation().toVector().subtract(c.toVector()).setY(0);
            if (away.lengthSquared() > 1e-6) away.normalize();
            Fx.hitStop(ctx, t, core ? 4 : 2, core ? null : away.multiply(0.7).setY(0.3));
            Fx.dust(Ctx.middle(t), SPARK, 1.3f, 12, 0.4);
        }
        // it sits there a moment, then sinks into the ground
        ctx.later(18, () -> {
            if (!anvil.isValid()) return;
            anvil.setInterpolationDelay(0);
            anvil.setInterpolationDuration(10);
            anvil.setTransformation(new Transformation(new Vector3f(-size / 2, -size, -size / 2), new Quaternionf(), new Vector3f(size), new Quaternionf()));
            Fx.particle(c.clone().add(0, 0.3, 0), Particle.LARGE_SMOKE, 16, r * 0.3, 0.01);
        });
    }
}
