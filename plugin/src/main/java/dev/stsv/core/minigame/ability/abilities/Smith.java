package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Models;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.concurrent.ThreadLocalRandom;

/**
 * 대장장이 (smith): a forge hammer with a head the size of a chest; slow, and every blow lands like an anvil.
 * <ul>
 *   <li>passive 강철 피부: takes less from weapon blows (sparks fly off them, a clank)</li>
 *   <li>active 내려찍기: the hammer goes up (a beat), comes down; the ground cracks open in a cone in front, red-hot
 *       seams in the cracks, chunks of floor thrown up, everyone in it thrown into the air</li>
 *   <li>ultimate 모루 낙하: a giant anvil appears high over where you look and hangs there while its shadow (the warning)
 *       spreads; then it drops: the middle is crushed and stunned, the edge hurt less</li>
 * </ul>
 * Colour language: forge copper, red-hot orange, iron grey, sparks. The layers: the hammer's face always glowing, a glint
 * on the steel skin; every blow a clang and a fan of sparks with a second ghost of the swing; the slam gathered into the
 * hammer (embers drawn in) before it falls, then a flash of heat, a ring of red-hot light over the floor, cracks glowing;
 * the anvil (the pack's own, red-hot face down) hanging on a chain of dust, a whistle as it falls, a dome of heat and
 * the card on every screen under it, the floor split in a star of glowing cracks that smoke for seconds.
 */
public final class Smith extends Ability {

    private static final int COPPER = 0xC8743A, HOT = 0xFF5A1F, IRON = 0x5C6170, SPARK = 0xFFD27A;
    // materials, not block data: block data needs a running server (the content tests build abilities without one)
    private static final Material MAGMA = Material.MAGMA_BLOCK, CRACK = Material.BLACKSTONE, HEAT = Material.ORANGE_STAINED_GLASS;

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
        Fx.slash(me, COPPER, 2.4, true);
        // the weight of it: a ghost of the swing a tick behind, darker
        ctx.later(1, () -> {
            if (me.isValid()) Fx.slash(me, IRON, 2.2, true);
        });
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
        Fx.particle(me.getLocation().add(0, 2.6, 0), Particle.LAVA, 4, 0.2, 0);
        Fx.dust(me.getLocation().add(0, 2.4, 0), HOT, 1.4f, 10, 0.3);
        // the heat drawn into the head while it hangs up there
        ToolsA.gather(ctx, me.getLocation().add(0, 2.5, 0), 1.4, Math.max(2, p.ticks("slam_windup")), 3, m -> ToolsA.fade(m, SPARK, HOT, 0.9f, 1, 0));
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
        Fx.sound(from, "smith.slam", 1.6f, 1f);
        Location hitAt = from.clone().add(f.clone().multiply(1.2));
        ToolsA.flash(ctx, hitAt.clone().add(0, 0.3, 0), HEAT.createBlockData(), 1.4f, 4);
        ToolsA.wave(ctx, hitAt, "ability_fx_ring_hot", Material.ORANGE_CARPET, len * 0.6, 4);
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
            BlockDisplay seam = ToolsA.beam(ctx, a.clone().add(0, 0.02, 0), b.clone().add(0, 0.02, 0), MAGMA.createBlockData(), 1, 28);
            seam.setTransformation(flat(d, 0.14f, (float) a.distance(b)));
            // the seams cool: embers and smoke rising off them for a while
            Location ca = a.clone(), cb = b.clone();
            ctx.repeat(10, 3, (task, i) -> {
                Location m = ca.clone().add(cb.toVector().subtract(ca.toVector()).multiply(ThreadLocalRandom.current().nextDouble()));
                ToolsA.fade(m.add(0, 0.1, 0), HOT, IRON, 0.8f, 1, 0.05);
                if (i % 3 == 0) Fx.particle(m, Particle.SMOKE, 1, 0.05, 0.01);
            });
            for (double t = 1; t <= len; t += 0.8) {
                Location at = from.clone().add(d.clone().multiply(t));
                at.getWorld().spawnParticle(Particle.BLOCK, at.clone().add(0, 0.2, 0), 6, 0.2, 0.1, 0.2, 0, floor);
                Fx.particle(at.clone().add(0, 0.1, 0), Particle.DUST_PLUME, 2, 0.1, 0.02);
            }
        }
        ToolsA.debris(ctx, from.clone().add(f.clone().multiply(len * 0.5)), floor, 5, 1.1);
        Fx.particle(from.clone().add(f.clone().multiply(1.2)).add(0, 0.2, 0), Particle.EXPLOSION, 1, 0, 0);
        Fx.particle(from.clone().add(f.clone().multiply(1.2)).add(0, 0.3, 0), Particle.LAVA, 6, 0.4, 0);
        ctx.later(2, () -> ToolsA.fade(hitAt.clone().add(0, 0.4, 0), SPARK, IRON, 1.3f, 16, 0.6));
        for (LivingEntity t : ctx.enemiesIn(Shape.cone(f, half, len), from)) {
            ctx.damage(t, p.num("slam_damage"), Hit.Kind.ACTIVE);
            ctx.knockUp(t, p.num("slam_lift"), p.ticks("slam_airborne"));
            Location m = Ctx.middle(t);
            Fx.particle(m, Particle.CRIT, 18, 0.3, 0.4);
            Fx.dust(m, SPARK, 1f, 8, 0.3);
            Fx.sound(m, "smith.clang", 0.7f, 0.8f);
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
        // the pack's anvil (1.8 blocks long at scale 1, standing on its pivot), as long as the circle is wide
        float size = (float) (r * 1.35 / 1.8);
        float height = 15;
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
        ctx.repeat(warn - fall, 2, (task, i) -> {
            if (!anvil.isValid()) return;
            float sway = (float) Math.sin(i * 0.7) * 0.12f;
            Models.pose(anvil, new Vector3f(sway, height - i * 0.08f, 0), new Quaternionf().rotateY(sway * 0.3f).rotateZ(sway * 0.4f), size, 2);
            // it hangs from the sky on a chain (a dotted line of iron), red-hot sparks dripping off its face
            Location top = c.clone().add(sway, height - i * 0.08f + size * 0.75, 0);
            if (i % 2 == 0) Fx.line(top, top.clone().add(0, 8, 0), 0.4, IRON, 1.2f);
            Fx.particle(c.clone().add(0, height - i * 0.08f - 0.1, 0), Particle.FALLING_LAVA, 1, size * 0.3, 0);
            if (i % 4 == 0) Fx.sound(c.clone().add(0, 6, 0), Sound.BLOCK_CHAIN_STEP, 0.8f, 0.6f);
        });
        ctx.later(warn - fall, () -> {
            if (gone || !anvil.isValid()) return;
            Models.pose(anvil, new Vector3f(0, -0.1f, 0), new Quaternionf(), size, fall);
            Fx.sound(c, Sound.ITEM_MACE_SMASH_AIR, 1.5f, 0.5f);
            // the drop: a whistle of air down the column
            ctx.repeat(fall, 1, (task, i) -> Fx.particle(c.clone().add(0, height * (1 - (i + 1.0) / fall) + size, 0), Particle.CLOUD, 4, size * 0.3, 0.02));
        });
        ctx.telegraph(Shape.circle(r), c, warn).then(() -> {
            if (!gone) land(c, r, anvil, size);
        });
        return Result.ok();
    }

    private void land(Location c, double r, ItemDisplay anvil, float size) {
        Fx.sound(c, Sound.BLOCK_ANVIL_LAND, 2f, 0.5f);
        Fx.sound(c, "smith.anvil", 2.2f, 1f);
        // the moment: a flash of heat, a ring of red-hot light, a dome of it closing over, the card on their screens
        ToolsA.flash(ctx, c.clone().add(0, 0.8, 0), HEAT.createBlockData(), (float) r * 1.1f, 5);
        ToolsA.wave(ctx, c, "ability_fx_ring_hot", Material.ORANGE_CARPET, r * 1.5, 6);
        ToolsA.dome(ctx, c, r + 1, COPPER, HOT, 12);
        ToolsA.cue(ctx, c, r + 4);
        ctx.later(1, () -> ToolsA.kick(c, ToolsA.floorData(c), r, 12));
        cracks(c, r);
        Fx.sound(c, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 2f, 0.6f);
        Fx.sound(c, Sound.ENTITY_GENERIC_EXPLODE, 1.2f, 0.6f);
        Fx.particle(c.clone().add(0, 0.6, 0), Particle.EXPLOSION_EMITTER, 1, 0, 0);
        Fx.particle(c.clone().add(0, 0.4, 0), Particle.FLASH, 1, 0, 0, SPARK);
        Fx.particle(c.clone().add(0, 0.3, 0), Particle.CRIT, 40, r * 0.4, 0.6);
        Fx.particle(c.clone().add(0, 0.3, 0), Particle.LAVA, 10, r * 0.3, 0);
        ctx.later(4, () -> Fx.particle(c.clone().add(0, 0.2, 0), Particle.CAMPFIRE_COSY_SMOKE, 14, r * 0.35, 0.02));
        Fx.shockwave(c.clone().add(0, 0.05, 0), r, COPPER);
        ctx.later(2, () -> Fx.shockwave(c.clone().add(0, 0.05, 0), r * 1.5, IRON));
        BlockData floor = ToolsA.floorData(c);
        c.getWorld().spawnParticle(Particle.BLOCK, c.clone().add(0, 0.3, 0), 50, r * 0.4, 0.2, r * 0.4, 0, floor);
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
            Models.pose(anvil, new Vector3f(0, -size * 0.9f, 0), new Quaternionf(), size, 10);
            Fx.particle(c.clone().add(0, 0.3, 0), Particle.LARGE_SMOKE, 16, r * 0.3, 0.01);
        });
        // after: smoke and embers off the broken ground for a couple of seconds, the smith's hammer still glowing
        ToolsA.linger(ctx, c, r, 0.5, 60, 3, 3, m -> {
            ToolsA.fade(m, HOT, IRON, 0.9f, 1, 0.03);
            if (ThreadLocalRandom.current().nextInt(3) == 0) Fx.particle(m, Particle.SMOKE, 1, 0.03, 0.01);
        });
        ToolsA.aura(ctx, HOT, 40);
    }

    /** A star of cracks out of the middle (black, a glowing seam in each), lying a few seconds. */
    private void cracks(Location c, double r) {
        int n = 6;
        double turn = ThreadLocalRandom.current().nextDouble(Math.PI);
        for (int i = 0; i < n; i++) {
            Vector d = new Vector(Math.cos(turn + Math.PI * 2 * i / n), 0, Math.sin(turn + Math.PI * 2 * i / n));
            double len = r * ThreadLocalRandom.current().nextDouble(0.9, 1.4);
            Location a = c.clone().add(d.clone().multiply(0.6)).add(0, 0.03, 0), b = c.clone().add(d.clone().multiply(len)).add(0, 0.03, 0);
            BlockDisplay crack = ToolsA.beam(ctx, a, b, CRACK.createBlockData(), 1, 70);
            crack.setTransformation(flat(d, 0.4f, (float) a.distance(b)));
            BlockDisplay seam = ToolsA.beam(ctx, a.clone().add(0, 0.02, 0), b.clone().add(0, 0.02, 0), MAGMA.createBlockData(), 1, 55);
            seam.setTransformation(flat(d, 0.16f, (float) a.distance(b)));
        }
    }
}
