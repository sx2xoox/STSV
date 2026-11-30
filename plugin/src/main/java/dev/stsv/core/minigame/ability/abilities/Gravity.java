package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Projectile;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.VfxWorld;
import dev.stsv.core.minigame.ability.kit.stage.Limits;
import dev.stsv.core.minigame.ability.kit.stage.Place;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Cast;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 중력술사 (gravity): a staff with a violet sphere ringed by three black rings; they bend which way is down.
 * <ul>
 *   <li>passive 추락: enemies off the ground take more from everything they do (a purple streak drags them down)</li>
 *   <li>active 중력 구체: a black sphere in a violet shell flies where they look, dragging every enemy near it along,
 *       and collapses at the end with a blast that hurts and pops them up</li>
 *   <li>ultimate 들었다 내리꽂기: where they look, gravity lets go at once: everyone there is hurt and floats up, hangs
 *       for a beat, and is slammed into the ground</li>
 * </ul>
 * Colour language: deep violet, black, a pale lilac rim. The skills are drawn with the stage (display sprites:
 * {@link GravityLooks}); particles are only a few portal motes.
 */
public final class Gravity extends Ability {

    private static final int VIOLET = 0x7E57C2, LILAC = 0xD7C4FF, VOID = 0x1A1026;

    // ------------------------------------------------------------------------------------------
    // the state everyone reads: three motes orbiting the gravity mage; enemies off the ground near them marked
    // ------------------------------------------------------------------------------------------

    @Override
    public void tick(long now) {
        Player me = ctx.player();
        Palette pal = ctx.spec().palette();
        // three motes on a tilted orbit round the body: the pull they carry with them (one sprite, renewed every two seconds)
        if (now % 40 == 0) ctx.cast(Limits.Tier.BASIC).follow(() -> me.isValid() ? Place.at(VfxWorld.v(me.getLocation())) : null, GravityLooks.carried(pal, 40));
        // 추락: an enemy in the air near them is dragged at: violet weights streaming down off its feet
        if (now % 6 == 0) for (LivingEntity t : ctx.enemiesNear(me.getLocation(), 14)) if (airborne(t)) weight(t.getLocation());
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

    private void weight(Location feet) {
        ctx.cast(Limits.Tier.BASIC).play(Place.at(VfxWorld.v(feet)), GravityLooks.weight(ctx.spec().palette()));
    }

    @Override
    public void dealt(Hit hit) {
        LivingEntity t = hit.victim();
        Location at = Ctx.middle(t);
        if (airborne(t)) {
            // dragged down: a violet streak from the body to the floor, a heavy thump
            weight(t.getLocation());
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
        Cast fx = ctx.cast(Limits.Tier.ACTIVE);
        Palette pal = ctx.spec().palette();
        fx.play(Place.at(VfxWorld.v(pos[0])), GravityLooks.born(pal));
        // the sphere rides on its spot: a black heart in a violet shell, the accretion disc turning round it, lines falling in
        double[] went = {0};
        boolean[] stopped = {false}, over = {false};
        fx.follow(() -> over[0] ? null : Place.at(VfxWorld.v(pos[0])), GravityLooks.orb(pal, pullR, life + 2));
        Fx.particle(pos[0], Particle.REVERSE_PORTAL, 8, 0.3, 0.05);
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
            if (i == life - 11) Fx.sound(at, "gravity.collapse", 1.4f, 1f);
            if (i % 10 == 0) Fx.sound(at, Sound.BLOCK_BEACON_AMBIENT, 1.2f, 0.6f);
            for (LivingEntity t : ctx.enemiesNear(at, pullR)) drag(t, at, pull);
        }).then(() -> {
            over[0] = true;
            collapse(pos[0], fx, pal);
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
    }

    private void collapse(Location at, Cast fx, Palette pal) {
        fx.play(Place.at(VfxWorld.v(at)), GravityLooks.collapse(pal, p.num("orb_burst_radius"), ctx.now()));
        ctx.later(2, () -> {
            double r = p.num("orb_burst_radius");
            Fx.sound(at, Sound.BLOCK_RESPAWN_ANCHOR_DEPLETE, 1.3f, 0.7f);
            Fx.sound(at, Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 1.6f);
            Fx.sound(at, Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 0.5f);
            Fx.shakeAround(at, r + 2, ctx.others());
            for (LivingEntity t : ctx.enemiesNear(at, r + 0.5)) {
                ctx.damage(t, p.num("orb_damage"), Hit.Kind.ACTIVE);
                ctx.knockUp(t, p.num("orb_lift"), 8);
            }
        });
    }

    // ------------------------------------------------------------------------------------------
    // ultimate 들었다 내리꽂기
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        Location eye = me.getEyeLocation();
        double range = p.num("lift_range");
        RayTraceResult hit = ctx.world().rayTraceBlocks(eye, eye.getDirection(), range, FluidCollisionMode.NEVER, true);
        Location aim = hit != null ? hit.getHitPosition().toLocation(ctx.world()).subtract(eye.getDirection().multiply(0.4))
                : eye.clone().add(eye.getDirection().multiply(range));
        Location c = ctx.standAt(aim);
        for (int dy = 2; c == null && dy < 12; dy += 2) c = ctx.standAt(aim.clone().subtract(0, dy, 0));
        if (c == null || !ctx.host().inArena(c)) return Result.fail("들어 올릴 곳이 없음");
        Fx.sound(me.getLocation(), "gravity.cast", 1.6f, 0.7f);
        lift(c, p.num("lift_radius"));
        return Result.ok();
    }

    private void lift(Location c, double r) {
        List<LivingEntity> caught = new ArrayList<>(ctx.enemiesIn(Shape.circle(r), c));
        Fx.sound(c, Sound.ENTITY_ENDERMAN_TELEPORT, 1.4f, 0.5f);
        Fx.sound(c, Sound.BLOCK_BEACON_DEACTIVATE, 1.4f, 0.6f);
        Fx.sound(c, "gravity.lift", 2f, 1f);
        int up = p.ticks("lift_seconds");
        Cast fx = ctx.cast(Limits.Tier.ULTIMATE);
        Palette pal = ctx.spec().palette();
        fx.play(Place.at(VfxWorld.v(c)), GravityLooks.lift(pal, r, up, ctx.now()));
        Set<LivingEntity> held = new HashSet<>();
        for (LivingEntity t : caught) {
            ctx.damage(t, p.num("lift_damage"), Hit.Kind.ULTIMATE);
            if (ctx.knockUp(t, p.num("lift_power"), up) > 0) held.add(t);
            fx.follow(() -> t.isValid() ? Place.at(VfxWorld.v(Ctx.middle(t))) : null, GravityLooks.held(pal, up));
            if (t instanceof Player tp) tp.playSound(tp, Sound.BLOCK_BEACON_DEACTIVATE, 1f, 1.6f);
        }
        int rise = Math.max(4, up * 3 / 5);
        ctx.repeat(up, 1, (task, i) -> {
            for (LivingEntity t : caught) {
                if (!t.isValid()) continue;
                if (i >= rise && held.contains(t)) t.setVelocity(new Vector(0, 0.02, 0));          // hanging at the top
            }
            if (i == rise) Fx.sound(c, Sound.BLOCK_RESPAWN_ANCHOR_SET_SPAWN, 1.3f, 0.5f);
        }).then(() -> {
            // the slams share a budget of their own
            Cast down = ctx.cast(Limits.Tier.ULTIMATE);
            for (LivingEntity t : caught) if (t.isValid() && ctx.isEnemy(t)) slam(t, down, pal);
        });
    }

    private void slam(LivingEntity t, Cast fx, Palette pal) {
        t.setVelocity(new Vector(0, -p.num("slam_speed"), 0));
        Fx.sound(t.getLocation(), Sound.ITEM_MACE_SMASH_AIR, 1.2f, 0.6f);
        Fx.sound(t.getLocation(), "gravity.slam", 1.8f, 1f);
        double from = t.getLocation().getY();
        boolean[] landed = {false};
        fx.follow(() -> landed[0] || !t.isValid() ? null : Place.at(VfxWorld.v(Ctx.middle(t))), GravityLooks.drop(pal, 12));
        ctx.every(1, 1, (task, i) -> {
            boolean down = !airborne(t) || i >= 10;
            if (!t.isValid() || !down) {
                if (!t.isValid()) task.cancel();
                return;
            }
            task.cancel();
            landed[0] = true;
            Location at = t.getLocation();
            ctx.damage(t, p.num("slam_damage"), Hit.Kind.ULTIMATE);
            Fx.hitStop(ctx, t, 3, null);
            Fx.sound(at, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 1.4f, 0.7f);
            Fx.sound(at, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 0.6f);
            Fx.sound(at, Sound.ENTITY_WARDEN_SONIC_BOOM, 0.35f, 1.6f);
            Material m = at.clone().add(0, -0.5, 0).getBlock().getType();
            at.getWorld().spawnParticle(Particle.BLOCK, at.clone().add(0, 0.2, 0), 12, 0.6, 0.2, 0.6, 0.15,
                    (m.isSolid() ? m : Material.STONE).createBlockData());
            Fx.shakeAround(at, 6 + Math.min(6, from - at.getY()), ctx.others());
            fx.play(Place.at(VfxWorld.v(at)), GravityLooks.slam(pal, ctx.now() + t.getEntityId()));
        });
    }
}
