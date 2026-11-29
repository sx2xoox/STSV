package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Projectile;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 중력술사 (gravity): a staff with a violet sphere ringed by three black rings; they bend which way is down.
 * <ul>
 *   <li>passive 추락: enemies off the ground take more from everything they do (a purple streak drags them down)</li>
 *   <li>active 중력 구체: a slow black sphere in a violet shell drifts where they look, dragging every enemy near it
 *       along, and collapses at the end with a small blast</li>
 *   <li>ultimate 들었다 내리꽂기: a circle round them warns, then gravity lets go of everyone inside: they float up,
 *       hang for a beat, and are slammed into the ground</li>
 * </ul>
 * Colour language: deep violet, black, a pale lilac rim.
 */
public final class Gravity extends Ability {

    private static final int VIOLET = 0x7E57C2, LILAC = 0xD7C4FF, VOID = 0x1A1026;

    private final FxLayersC.Sky sky = new FxLayersC.Sky();

    // ------------------------------------------------------------------------------------------
    // the state everyone reads: three motes orbiting the gravity mage; enemies off the ground near them marked
    // ------------------------------------------------------------------------------------------

    @Override
    public void tick(long now) {
        Player me = ctx.player();
        if (now % 2 == 0) {
            // three motes on a tilted orbit round the body: the pull they carry with them
            for (int k = 0; k < 3; k++) {
                double a = now * 0.21 + k * Math.PI * 2 / 3;
                Location at = me.getLocation().add(Math.cos(a) * 0.8, 1.0 + Math.sin(a + k) * 0.35, Math.sin(a) * 0.8);
                FxLayersC.fade(at, k == 0 ? LILAC : VIOLET, VOID, 0.55f, 1, 0);
            }
        }
        if (now % 6 == 0) {
            // 추락: an enemy in the air near them gets a violet weight under its feet (hits on it land harder)
            for (LivingEntity t : ctx.enemiesNear(me.getLocation(), 14)) {
                if (!airborne(t)) continue;
                Location f = t.getLocation();
                FxLayersC.fadeRing(f.clone().add(0, -0.1, 0), 0.45, 6, VIOLET, VOID, 0.7f, now * 0.3);
                Fx.dust(f.clone().add(0, -0.6, 0), VIOLET, 0.7f, 1, 0.05);
            }
        }
    }

    @Override
    public void end() {
        sky.clear();
    }

    // ------------------------------------------------------------------------------------------
    // passive 추락
    // ------------------------------------------------------------------------------------------

    /** Off the ground: nothing solid just under the feet (players' own flag is the client's word, so look at the blocks). */
    static boolean airborne(LivingEntity t) {
        Location l = t.getLocation();
        double w = t.getWidth() / 2 - 0.05;
        for (double dx : new double[]{-w, w}) for (double dz : new double[]{-w, w}) {
            Block b = l.clone().add(dx, -0.2, dz).getBlock();
            if (!b.isPassable()) return false;
        }
        return !l.getBlock().isLiquid();
    }

    @Override
    public void beforeDeal(Hit hit) {
        if (hit.kind() == Hit.Kind.ZONE || hit.kind() == Hit.Kind.OTHER || !airborne(hit.victim())) return;
        hit.multiply(1 + p.num("fall_bonus") / 100.0);
        if (hit.basic()) hit.skill(ctx.spec().passive().name());
    }

    @Override
    public void dealt(Hit hit) {
        LivingEntity t = hit.victim();
        Location at = Ctx.middle(t);
        if (airborne(t)) {
            // dragged down: a violet streak from the body to the floor, a heavy thump
            Fx.line(at, at.clone().add(0, -2.2, 0), 0.25, VIOLET, 1.2f);
            Fx.sound(at, Sound.ITEM_MACE_SMASH_AIR, 0.7f, 1.4f);
            Fx.particle(at, Particle.REVERSE_PORTAL, 10, 0.2, 0.05);
        }
        if (hit.basic()) {
            // a little implosion: a flash, a shell of lilac falling in to a black point, a ring left spreading
            Fx.particle(at, Particle.PORTAL, 18, 0, 0.9);
            Fx.particle(at, Particle.FLASH, 1, 0, 0, VIOLET);
            FxLayersC.sphere(at, 0.55, 16, LILAC, VOID, 0.6f);
            FxLayersC.wave(ctx, at.clone().add(0, -0.3, 0), 0.2, 1.1, 3, VIOLET, VOID, 0.7f);
            Fx.sound(at, Sound.ENTITY_SHULKER_BULLET_HIT, 0.6f, 0.7f);
            Fx.sound(at, "gravity.collapse", 0.35f, 1.9f);
        }
    }

    // ------------------------------------------------------------------------------------------
    // the staff: a humming little well of dark
    // ------------------------------------------------------------------------------------------

    @Override
    public void swing() {
        Player me = ctx.player();
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_SHULKER_SHOOT, 0.45f, 0.6f);
        Fx.sound(me.getLocation(), Sound.BLOCK_BEACON_AMBIENT, 0.6f, 1.8f);
        Fx.sound(me.getLocation(), "gravity.cast", 0.35f, 1.7f);
        // the staff's sphere gathers before letting go: motes drawn in to the tip
        Location tip = me.getEyeLocation().add(me.getEyeLocation().getDirection().multiply(0.9)).add(0, -0.2, 0);
        FxLayersC.sphere(tip, 0.4, 10, LILAC, VIOLET, 0.5f);
        Fx.particle(tip, Particle.REVERSE_PORTAL, 4, 0.05, 0.03);
    }

    @Override
    public void bolt(Projectile shot) {
        shot.look(at -> ctx.block(at, Material.CRYING_OBSIDIAN.createBlockData(), 0.22f, true)).spin(36)
                .trail(at -> {
                    long n = ctx.now();
                    double a = n * 0.9;
                    Vector v = at.getDirection();
                    Vector side = new Vector(-v.getZ(), 0, v.getX());
                    if (side.lengthSquared() < 1e-6) side = new Vector(1, 0, 0);
                    side.normalize().multiply(0.28);
                    Vector up = side.clone().crossProduct(v).normalize().multiply(0.28);
                    Fx.dust(at.clone().add(side.clone().multiply(Math.cos(a))).add(up.clone().multiply(Math.sin(a))), VIOLET, 0.7f, 1, 0);
                    Fx.dust(at.clone().subtract(side.clone().multiply(Math.cos(a))).subtract(up.clone().multiply(Math.sin(a))), LILAC, 0.5f, 1, 0);
                    Fx.dust(at, VOID, 0.9f, 1, 0.02);
                })
                .onEnd(at -> {
                    Fx.particle(at, Particle.PORTAL, 14, 0, 0.7);
                    Fx.dust(at, VIOLET, 1f, 4, 0.12);
                    FxLayersC.fadeRing(at, 0.5, 8, LILAC, VOID, 0.6f, 0);
                });
    }

    // ------------------------------------------------------------------------------------------
    // active 중력 구체
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        Player me = ctx.player();
        Location eye = me.getEyeLocation();
        Vector dir = eye.getDirection().normalize();
        Location[] pos = {eye.clone().add(dir.clone().multiply(1.2))};
        double speed = p.num("orb_speed"), range = p.num("orb_range"), pullR = p.num("orb_pull_radius"), pull = p.num("orb_pull");
        int life = p.ticks("orb_seconds");
        Fx.sound(eye, Sound.BLOCK_BEACON_ACTIVATE, 1f, 0.6f);
        Fx.sound(eye, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 1f, 0.6f);
        Fx.sound(eye, "gravity.cast", 1.2f, 1f);
        Fx.particle(pos[0], Particle.PORTAL, 30, 0, 1.2);
        Fx.particle(pos[0], Particle.FLASH, 1, 0, 0, VIOLET);
        FxLayersC.sphere(pos[0], 1.1, 24, LILAC, VOID, 0.7f);
        // the accretion disc: a flat violet ring turning round the sphere as it goes
        Location disc0 = pos[0].clone();
        disc0.setYaw(0);
        disc0.setPitch(0);
        ItemDisplay disc = ctx.track(dev.stsv.core.minigame.ability.kit.Models.show(ctx, disc0, "ability_fx_well", Material.PURPLE_STAINED_GLASS, 0.01f),
                life + 10);
        disc.setTeleportDuration(1);
        ctx.later(1, () -> FxLayersC.turn(disc, 0, 3.4f, 4));
        BlockDisplay core = ctx.track(ctx.block(pos[0], Material.BLACK_CONCRETE.createBlockData(), 0.01f, false), life + 10);
        BlockDisplay shell = ctx.track(ctx.block(pos[0], Material.PURPLE_STAINED_GLASS.createBlockData(), 0.01f, true), life + 10);
        ctx.later(1, () -> {
            Fx.grow(core, new Vector3f(-0.3f), 0.6f, 4);
            Fx.grow(shell, new Vector3f(-0.5f), 1.0f, 4);
        });
        double[] went = {0};
        boolean[] stopped = {false};
        ctx.repeat(life, 1, (task, i) -> {
            Location at = pos[0];
            if (!stopped[0] && went[0] < range) {
                RayTraceResult wall = ctx.world().rayTraceBlocks(at, dir, speed + 0.5, FluidCollisionMode.NEVER, true);
                if (wall != null || !ctx.host().inArena(at.clone().add(dir.clone().multiply(speed)))) stopped[0] = true;
                else {
                    at.add(dir.clone().multiply(speed));
                    went[0] += speed;
                }
            }
            Location look = at.clone();
            look.setYaw(i * 17f);
            look.setPitch(0);
            if (core.isValid()) core.teleport(look);
            Location look2 = at.clone();
            look2.setYaw(-i * 11f);
            look2.setPitch(0);
            if (shell.isValid()) shell.teleport(look2);
            if (disc.isValid()) {
                Location d = at.clone();
                d.setYaw(0);
                d.setPitch(0);
                disc.teleport(d);
                if (i % 2 == 0 && i > 4) FxLayersC.turn(disc, i * 14f, 3.4f, 2);
            }
            if (i == life - 11) Fx.sound(at, "gravity.collapse", 1.4f, 1f);
            // the accretion ring and the in-fall
            double a = i * 0.45;
            for (int k = 0; k < 3; k++) {
                double b = a + k * Math.PI * 2 / 3;
                Fx.dust(at.clone().add(Math.cos(b) * 0.95, Math.sin(b * 2) * 0.12, Math.sin(b) * 0.95), k == 0 ? LILAC : VIOLET, 0.9f, 1, 0);
            }
            Fx.particle(at, Particle.PORTAL, 6, 0, pullR * 0.45);
            if (i % 4 == 0) Fx.ring(at.clone().add(0, -0.6, 0), pullR - (i / 4 % 4) * pullR / 4, 26, VIOLET, 0.8f);
            if (i % 10 == 0) Fx.sound(at, Sound.BLOCK_BEACON_AMBIENT, 1.2f, 0.6f);
            for (LivingEntity t : ctx.enemiesNear(at, pullR)) drag(t, at, pull);
        }).then(() -> {
            FxLayersC.turn(disc, 0, 0.01f, 3);
            collapse(pos[0], core, shell);
        });
        return Result.ok();
    }

    /** One tick of pull: towards the sphere at speed (fightable by running away), held level in the air. */
    private void drag(LivingEntity t, Location at, double pull) {
        Vector to = at.toVector().subtract(Ctx.middle(t).toVector());
        double d = to.length();
        if (d < 0.6) return;
        to.multiply(1 / d);
        double keep = 1 - Ctx.steady(t);
        t.setVelocity(new Vector(to.getX() * pull * keep, Math.clamp(to.getY() * pull, -0.08, 0.1), to.getZ() * pull * keep));
        t.setFallDistance(0);
        if (ctx.now() % 3 == 0) Fx.line(Ctx.middle(t), at, 0.5, VIOLET, 0.6f);
        if (ctx.now() % 4 == 0) FxLayersC.trail(Ctx.middle(t), at, LILAC, 2, 10);
    }

    private void collapse(Location at, BlockDisplay core, BlockDisplay shell) {
        Fx.grow(core, new Vector3f(), 0.01f, 3);
        Fx.grow(shell, new Vector3f(), 0.01f, 3);
        // the in-fall before the blast: a shell of motes rushing to the middle
        FxLayersC.sphere(at, 2.0, 30, LILAC, VOID, 0.8f);
        Fx.particle(at, Particle.REVERSE_PORTAL, 20, 0.1, 0.02);
        ctx.later(4, () -> {
            if (core.isValid()) core.remove();
            if (shell.isValid()) shell.remove();
            double r = p.num("orb_burst_radius");
            Fx.sound(at, Sound.BLOCK_RESPAWN_ANCHOR_DEPLETE, 1.3f, 0.7f);
            Fx.sound(at, Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 1.6f);
            Fx.sound(at, Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 0.5f);
            Fx.particle(at, Particle.FLASH, 1, 0, 0, VIOLET);
            Fx.particle(at, Particle.REVERSE_PORTAL, 40, 0.2, 0.25);
            Fx.dust(at, VOID, 1.8f, 16, r * 0.3);
            Fx.ring(at, r, 30, LILAC, 1.2f);
            FxLayersC.wave(ctx, at, 0.4, r + 0.6, 4, LILAC, VOID, 1.2f);
            Fx.shakeAround(at, r + 2, ctx.audience());
            // after: the pull let go, motes drift up slowly where it was for a second and a half
            Location mid = at.clone();
            ctx.repeat(10, 3, (task, i) -> FxLayersC.fade(mid.clone().add(0, i * 0.08, 0), LILAC, VIOLET, 0.6f, 3, r * 0.35));
            for (LivingEntity t : ctx.enemiesNear(at, r + 0.5)) {
                ctx.damage(t, p.num("orb_damage"), Hit.Kind.ACTIVE);
                Fx.hitStop(ctx, t, 2, null);
            }
        });
    }

    // ------------------------------------------------------------------------------------------
    // ultimate 들었다 내리꽂기
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        Location c = me.getLocation();
        double r = p.num("lift_radius");
        int warn = p.ticks("lift_warning");
        Fx.sound(c, Sound.BLOCK_BEACON_ACTIVATE, 1.4f, 0.5f);
        Fx.sound(c, Sound.BLOCK_END_PORTAL_FRAME_FILL, 1.2f, 0.6f);
        Fx.sound(c, "gravity.cast", 1.6f, 0.7f);
        // the well opens under the circle and turns while it gathers; the staff's holder rises a helix of lilac
        ItemDisplay well = FxLayersC.decal(ctx, c, "ability_fx_well", Material.PURPLE_STAINED_GLASS, (float) r * 1.6f, 0, warn, p.ticks("lift_seconds") + 4, 8);
        FxLayersC.helix(me.getLocation(), 0.7, 2.4, 2, 18, 3, LILAC, VIOLET, 0.7f, 0);
        ctx.repeat(warn / 2, 2, (task, i) -> FxLayersC.turn(well, (i + 1) * 18f, (float) (r * 1.6 * (i + 1) / Math.max(1, warn / 2)), 2));
        ctx.repeat(warn, 1, (task, i) -> {
            // the field gathers: lilac motes drift UP off the whole circle
            for (int k = 0; k < 4; k++) {
                double a = Math.random() * Math.PI * 2, d = Math.sqrt(Math.random()) * r;
                Fx.particle(c.clone().add(Math.cos(a) * d, 0.2, Math.sin(a) * d), Particle.REVERSE_PORTAL, 1, 0.05, 0.02);
            }
            if (i % 3 == 0) Fx.ring(c.clone().add(0, 0.2 + i * 0.05, 0), r, 36, VIOLET, 1.1f);
        });
        ctx.telegraph(Shape.circle(r), c, warn).then(() -> lift(c, r));
        return Result.ok();
    }

    private void lift(Location c, double r) {
        List<LivingEntity> caught = new ArrayList<>(ctx.enemiesIn(Shape.circle(r), c));
        Fx.sound(c, Sound.ENTITY_ENDERMAN_TELEPORT, 1.4f, 0.5f);
        Fx.sound(c, Sound.BLOCK_BEACON_DEACTIVATE, 1.4f, 0.6f);
        Fx.sound(c, "gravity.lift", 2f, 1f);
        Fx.shockwave(c.clone().add(0, 0.1, 0), r, VIOLET);
        int up = p.ticks("lift_seconds");
        // the signature: the sky goes to midnight for those near, a violet dome closes over the circle, a flash at its
        // heart; the caught see whose it is
        sky.tint(ctx, c, r + 8, 18_000, null, up + 16);
        Fx.particle(c.clone().add(0, 1, 0), Particle.FLASH, 1, 0, 0, VIOLET);
        FxLayersC.dome(ctx, c, r, 8, VIOLET, VOID, 1.2f);
        FxLayersC.wave(ctx, c.clone().add(0, 0.2, 0), 0.5, r, 5, LILAC, VIOLET, 1.2f);
        FxLayersC.cue(ctx, caught);
        Set<LivingEntity> held = new HashSet<>();
        for (LivingEntity t : caught) {
            if (ctx.knockUp(t, p.num("lift_power"), up) > 0) held.add(t);
            Fx.particle(t.getLocation(), Particle.REVERSE_PORTAL, 20, 0.3, 0.15);
            if (t instanceof Player tp) tp.playSound(tp, Sound.BLOCK_BEACON_DEACTIVATE, 1f, 1.6f);
        }
        int rise = Math.max(4, up * 3 / 5);
        ctx.repeat(up, 1, (task, i) -> {
            for (LivingEntity t : caught) {
                if (!t.isValid()) continue;
                Location at = t.getLocation();
                if (i >= rise && held.contains(t)) t.setVelocity(new Vector(0, 0.02, 0));          // hanging at the top
                if (i % 2 == 0) Fx.line(at, at.clone().add(0, -1.5, 0), 0.3, i % 4 == 0 ? VIOLET : LILAC, 0.8f);
                Fx.particle(at.clone().add(0, 1, 0), Particle.PORTAL, 3, 0.2, 0.4);
            }
            if (i == rise) {
                Fx.sound(c, Sound.BLOCK_RESPAWN_ANCHOR_SET_SPAWN, 1.3f, 0.5f);
                // the hang at the top: a ring of lilac round each one held, still for a beat
                for (LivingEntity t : caught) if (t.isValid()) FxLayersC.fadeRing(Ctx.middle(t), 0.9, 12, LILAC, VOID, 0.9f, 0);
            }
        }).then(() -> {
            for (LivingEntity t : caught) if (t.isValid() && ctx.isEnemy(t)) slam(t);
        });
    }

    private void slam(LivingEntity t) {
        t.setVelocity(new Vector(0, -p.num("slam_speed"), 0));
        Fx.sound(t.getLocation(), Sound.ITEM_MACE_SMASH_AIR, 1.2f, 0.6f);
        Fx.sound(t.getLocation(), "gravity.slam", 1.8f, 1f);
        double from = t.getLocation().getY();
        ctx.every(1, 1, (task, i) -> {
            boolean down = !airborne(t) || i >= 10;
            if (!t.isValid() || !down) {
                if (!t.isValid()) task.cancel();
                else Fx.dust(Ctx.middle(t), VIOLET, 1.3f, 4, 0.2);
                return;
            }
            task.cancel();
            Location at = t.getLocation();
            ctx.damage(t, p.num("slam_damage"), Hit.Kind.ULTIMATE);
            Fx.hitStop(ctx, t, 3, null);
            Fx.sound(at, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 1.4f, 0.7f);
            Fx.sound(at, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 0.6f);
            Fx.sound(at, Sound.ENTITY_WARDEN_SONIC_BOOM, 0.35f, 1.6f);
            Fx.particle(at.clone().add(0, 0.5, 0), Particle.FLASH, 1, 0, 0, VIOLET);
            Fx.shockwave(at.clone().add(0, 0.05, 0), 2.5, VIOLET);
            Fx.ring(at.clone().add(0, 0.1, 0), 1.4, 16, VOID, 1.6f);
            Material m = at.clone().add(0, -0.5, 0).getBlock().getType();
            at.getWorld().spawnParticle(Particle.BLOCK, at.clone().add(0, 0.2, 0), 30, 0.6, 0.2, 0.6, 0.15,
                    (m.isSolid() ? m : Material.STONE).createBlockData());
            Fx.shakeAround(at, 6 + Math.min(6, from - at.getY()), ctx.audience());
            // the crater: a spreading violet ring, chunks of the real floor thrown up, a violet well left on the ground,
            // motes rising off it after
            org.bukkit.block.data.BlockData floor = FxLayersC.floor(at, Material.STONE);
            FxLayersC.wave(ctx, at.clone().add(0, 0.1, 0), 0.4, 3.2, 5, LILAC, VOID, 1.4f);
            FxLayersC.chunks(ctx, at, floor, 3, 0.9, 0.35f);
            FxLayersC.decal(ctx, at, "ability_fx_well", Material.PURPLE_STAINED_GLASS, 2.6f, ThreadLocalRandom.current().nextFloat() * 360f, 3, 24, 10);
            Location spot = at.clone();
            ctx.repeat(12, 3, (task2, k) -> FxLayersC.fade(spot.clone().add(0, 0.3 + k * 0.1, 0), VIOLET, VOID, 0.7f, 2, 0.8));
        });
    }
}
