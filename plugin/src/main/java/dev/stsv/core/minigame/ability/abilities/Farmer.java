package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import org.bukkit.FluidCollisionMode;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.Sink;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.VfxWorld;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import dev.stsv.core.minigame.ability.kit.stage.Limits;
import dev.stsv.core.minigame.ability.kit.stage.Looks;
import dev.stsv.core.minigame.ability.kit.stage.Place;
import dev.stsv.core.minigame.ability.kit.stage.Sprite;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Cast;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 농부 (farmer): a rusty great scythe; the field itself fights for them.
 * <ul>
 *   <li>passive 풀밭: standing on grass (a grass block, moss, or in tall grass) slowly heals, even mid-fight</li>
 *   <li>active 덩굴 덫: a pouch of seeds tossed where they look sprouts a thorn patch (two at most, a while each); the
 *       first enemy to step on it is snared by vines that whip up round their legs</li>
 *   <li>ultimate 거대 덩굴: giant vines burst at once from a circle where they look, arch over and drag everyone
 *       inside to the middle, hurting and binding them; a meadow is left behind (grass to heal on)</li>
 * </ul>
 * Colour language: leaf green, white, a wheat-gold accent. The skills are drawn with the stage (display sprites:
 * {@link FarmerLooks}); the trap itself is a little plant of block displays; particles are only leaves and clods.
 */
public final class Farmer extends Ability {

    private static final int LEAF = 0x7CB342, WHEAT = 0xE8C66A, DEEP = 0x3E6B1F;
    private static final Set<Material> GRASS = EnumSet.of(Material.GRASS_BLOCK, Material.MOSS_BLOCK, Material.MOSS_CARPET, Material.PALE_MOSS_BLOCK,
            Material.PALE_MOSS_CARPET, Material.SHORT_GRASS, Material.TALL_GRASS, Material.FERN, Material.LARGE_FERN, Material.ROOTED_DIRT,
            Material.PODZOL, Material.MYCELIUM);

    /** A planted trap: where, its displays, when it arms and withers. */
    private record Trap(Location at, List<Display> parts, long armed, long until) {}

    private final List<Trap> traps = new ArrayList<>();

    // ------------------------------------------------------------------------------------------
    // passive 풀밭
    // ------------------------------------------------------------------------------------------

    @Override
    public void tick(long now) {
        Player me = ctx.player();
        boolean grass = now % 2 == 0 && onGrass(me);
        Sink s = new VfxWorld(ctx);
        Palette pal = ctx.spec().palette();
        if (grass) {
            // 풀밭 shown: on grass two leaf motes drift round the knees (the field is with them)
            double a = now * 0.16;
            for (int k = 0; k < 2; k++)
                s.dust(VfxWorld.v(me.getLocation()).add(new V(Math.cos(a + k * Math.PI) * 0.6, 0.45 + 0.2 * Math.sin(a * 2 + k), Math.sin(a + k * Math.PI) * 0.6)), pal.body(), pal.edge(), 0.55f);
        }
        if (now % 10 == 0 && grass) {
            if (me.getHealth() < maxHealth(me)) {
                ctx.heal(p.num("grass_heal") / 2);
                if (now % 20 == 0) {
                    Fx.particle(me.getLocation().add(0, 0.3, 0), Particle.HAPPY_VILLAGER, 2, 0.3, 0);
                    // mending: green motes rising up out of the grass round them
                    ctx.cast(Limits.Tier.BASIC).play(Place.at(VfxWorld.v(me.getLocation())), FarmerLooks.mend(pal, now));
                }
            }
        }
        if (now % 2 == 0) checkTraps(now);
    }

    private static boolean onGrass(Player me) {
        Block feet = me.getLocation().getBlock();
        return GRASS.contains(feet.getType()) || (me.getLocation().getY() - feet.getY() < 0.1 && GRASS.contains(feet.getRelative(BlockFace.DOWN).getType()));
    }

    private static double maxHealth(Player me) {
        var a = me.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
        return a == null ? 20 : a.getValue();
    }

    // ------------------------------------------------------------------------------------------
    // the scythe
    // ------------------------------------------------------------------------------------------

    @Override
    public void swing() {
        Player me = ctx.player();
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.6f, 0.75f);
        Fx.soundVaried(me.getLocation(), Sound.BLOCK_GRASS_BREAK, 0.5f, 0.8f);
        Location front = me.getEyeLocation().add(me.getEyeLocation().getDirection().multiply(1.8)).add(0, -0.4, 0);
        Fx.particle(front, Particle.TINTED_LEAVES, 3, 0.5, 0, LEAF);
        Fx.sound(me.getLocation(), "farmer.reap", 0.8f, 1f);
        // the reaping sweep: a green crescent swept from the right to the left in front of them, chaff left in the air
        FxLayersC.sweep(ctx, me, "ability_fx_reap", Material.WHEAT, 2.6f);
        ctx.later(3, () -> FxLayersC.fade(front, WHEAT, DEEP, 0.7f, 4, 0.6));
    }

    @Override
    public void dealt(Hit hit) {
        if (!hit.basic()) return;
        LivingEntity v = hit.victim();
        Location at = Ctx.middle(v);
        Fx.sound(at, Sound.ENTITY_SHEEP_SHEAR, 0.8f, 0.7f);
        Fx.sound(at, Sound.BLOCK_GRASS_BREAK, 0.8f, 0.6f);
        Fx.sound(at, "farmer.snap", 0.55f, 1.35f);
        // flash, the cut (leaves and chaff thrown the way the blade went), a ring at the feet, the turf kicked up,
        // seeds drifting down after
        Fx.particle(at, Particle.FLASH, 1, 0, 0, LEAF);
        Fx.particle(at, Particle.TINTED_LEAVES, 10, 0.35, 0, LEAF);
        Fx.dust(at, WHEAT, 1.0f, 4, 0.3);
        Fx.particle(at, Particle.SWEEP_ATTACK, 1, 0, 0);
        Location feet = v.getLocation().add(0, 0.1, 0);
        FxLayersC.wave(ctx, feet, 0.3, 1.3, 3, LEAF, DEEP, 0.9f);
        FxLayersC.crumble(feet, FxLayersC.floor(feet, Material.GRASS_BLOCK), 6, 0.35);
        ctx.later(4, () -> FxLayersC.fade(at.clone().add(0, 0.4, 0), WHEAT, DEEP, 0.6f, 5, 0.45));
    }

    // ------------------------------------------------------------------------------------------
    // active 덩굴 덫
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        Player me = ctx.player();
        Location ground = aimGround(p.num("trap_range"));
        if (ground == null) return Result.fail("덫을 놓을 곳이 없음");
        Location from = me.getEyeLocation().add(me.getEyeLocation().getDirection().multiply(0.6)).add(0, -0.3, 0);
        double dist = from.distance(ground);
        int n = (int) Math.clamp(Math.round(dist / 1.3), 4, 14);
        Fx.sound(from, Sound.ENTITY_SNOWBALL_THROW, 0.8f, 0.6f);
        Fx.sound(from, Sound.ITEM_BUNDLE_DROP_CONTENTS, 0.6f, 1.3f);
        // a handful of seeds flung: a glint at the hand, a bright pouch of them on its arc
        Cast fx = ctx.cast(Limits.Tier.ACTIVE);
        Palette pal = ctx.spec().palette();
        fx.play(Place.look(VfxWorld.v(from), VfxWorld.v(me.getEyeLocation().getDirection())), FarmerLooks.toss(pal));
        Vector span = ground.toVector().subtract(from.toVector());
        V[] seed = {VfxWorld.v(from)};
        fx.follow(() -> seed[0] == null ? null : Place.at(seed[0]), FarmerLooks.seed(pal, n + 2));
        ctx.repeat(n, 1, (task, i) -> {
            double t = (i + 1) / (double) n;
            Location at = from.clone().add(span.clone().multiply(t)).add(0, Math.sin(t * Math.PI) * Math.min(3, dist * 0.25), 0);
            seed[0] = VfxWorld.v(at);
            if (i % 2 == 0) Fx.particle(at, Particle.TINTED_LEAVES, 1, 0.05, 0, LEAF);
        }).then(() -> {
            seed[0] = null;
            plant(ground, fx, pal);
        });
        return Result.ok();
    }

    /** The ground where the owner looks (a floor, short of a wall), or null. */
    private Location aimGround(double range) {
        Player me = ctx.player();
        Location eye = me.getEyeLocation();
        Vector dir = eye.getDirection();
        RayTraceResult r = ctx.world().rayTraceBlocks(eye, dir, range, FluidCollisionMode.NEVER, true);
        Location spot = r == null ? eye.clone().add(dir.clone().multiply(range)) : r.getHitPosition().toLocation(ctx.world()).subtract(dir.clone().multiply(0.3));
        Location ground = ctx.standAt(spot);
        if (ground == null && r == null) ground = ctx.standAt(spot.clone().add(0, -3, 0));
        return ground != null && ctx.host().inArena(ground) ? ground : null;
    }

    private void plant(Location at, Cast fx, Palette pal) {
        while (traps.size() >= p.integer("trap_max")) wither(traps.removeFirst(), true);
        Location base = flatAt(at);
        List<Display> parts = new ArrayList<>();
        BlockDisplay patch = ctx.block(base, Material.MOSS_CARPET.createBlockData(), 1f, false);
        patch.setTransformation(new Transformation(new Vector3f(-0.8f, 0.01f, -0.8f), new Quaternionf(), new Vector3f(1.6f, 1f, 1.6f), new Quaternionf()));
        parts.add(patch);
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int i = 0; i < 3; i++) {
            double a = i * 2.1 + r.nextDouble(0.6);
            BlockDisplay bush = ctx.block(base.clone().add(Math.cos(a) * 0.4, 0, Math.sin(a) * 0.4), Material.SWEET_BERRY_BUSH.createBlockData("[age=1]"), 1f, false);
            bush.setTransformation(new Transformation(new Vector3f(-0.3f, 0, -0.3f), new Quaternionf().rotateY((float) a), new Vector3f(0.6f), new Quaternionf()));
            parts.add(bush);
        }
        // the sprout: a thorny shoot pushing up out of the patch (it wilts with the trap)
        Location shoot = base.clone().add(0, 0.02, 0);
        org.bukkit.entity.ItemDisplay sprout = dev.stsv.core.minigame.ability.kit.Models.show(ctx, shoot, "ability_fx_sprout", Material.SWEET_BERRIES, 0.01f);
        sprout.setViewRange(1.5f);
        float turn = r.nextFloat() * 360f;
        FxLayersC.turn(sprout, turn, 0.01f, 0);
        ctx.later(1, () -> FxLayersC.turn(sprout, turn + 40, 1.25f, 5));
        parts.add(sprout);
        long now = ctx.now();
        traps.add(new Trap(at.clone(), parts, now + p.ticks("trap_arm"), now + p.ticks("trap_seconds")));
        Fx.sound(at, Sound.ITEM_CROP_PLANT, 1f, 0.8f);
        Fx.sound(at, "farmer.sprout", 1f, 1f);
        fx.play(Place.at(VfxWorld.v(at)), FarmerLooks.plant(pal, p.num("trap_radius"), ctx.now()));
        // armed: a wheat-gold pulse round it, the sprout shivering
        Location armAt = at.clone();
        ctx.later(p.ticks("trap_arm"), () -> {
            if (!sprout.isValid()) return;
            fx.play(Place.at(VfxWorld.v(armAt)), FarmerLooks.armed(pal, p.num("trap_radius")));
            FxLayersC.turn(sprout, turn + 70, 1.35f, 2);
            ctx.later(3, () -> FxLayersC.turn(sprout, turn + 40, 1.25f, 3));
            Fx.sound(armAt, Sound.BLOCK_SWEET_BERRY_BUSH_PLACE, 0.6f, 1.4f);
        });
        Fx.sound(at, Sound.BLOCK_ROOTED_DIRT_BREAK, 0.8f, 1.2f);
        clods(at.clone().add(0, 0.2, 0), Material.MOSS_BLOCK, 8, 0.3);
    }

    private static void clods(Location at, Material m, int n, double spread) {
        at.getWorld().spawnParticle(Particle.BLOCK, at, n, spread, spread * 0.5, spread, 0, m.createBlockData());
    }

    /** A location with no turn (display parts lined up with the world's axes). */
    private static Location flatAt(Location at) {
        Location l = at.clone();
        l.setYaw(0);
        l.setPitch(0);
        return l;
    }

    private void checkTraps(long now) {
        if (traps.isEmpty()) return;
        double r = p.num("trap_radius");
        for (Trap t : new ArrayList<>(traps)) {
            if (now >= t.until) {
                traps.remove(t);
                wither(t, false);
                continue;
            }
            if (now < t.armed) continue;
            for (LivingEntity e : ctx.enemies()) {
                Location l = e.getLocation();
                double dy = l.getY() - t.at.getY();
                if (dy < -0.6 || dy > 1.4 || Math.hypot(l.getX() - t.at.getX(), l.getZ() - t.at.getZ()) > r + e.getWidth() / 2) continue;
                traps.remove(t);
                snap(t, e);
                break;
            }
        }
    }

    private void snap(Trap t, LivingEntity e) {
        for (Display d : t.parts) if (d.isValid()) d.remove();
        int root = p.ticks("trap_root");
        ctx.root(e, root);
        ctx.damage(e, p.num("trap_damage"), Hit.Kind.ACTIVE);
        Location at = e.getLocation();
        Fx.sound(at, Sound.ENTITY_EVOKER_FANGS_ATTACK, 0.9f, 1.3f);
        Fx.sound(at, Sound.BLOCK_ROOTS_BREAK, 1f, 0.7f);
        Fx.sound(at, Sound.BLOCK_SWEET_BERRY_BUSH_BREAK, 1f, 0.8f);
        Fx.particle(at.clone().add(0, 0.6, 0), Particle.TINTED_LEAVES, 10, 0.4, 0, LEAF);
        Fx.sound(at, "farmer.snap", 1.2f, 1f);
        if (e instanceof Player tp) Fx.shake(tp);
        Fx.hitStop(ctx, e, 2, null);
        vines(ctx.cast(Limits.Tier.ACTIVE), e, 5, root);
    }

    /** Vines whipping up round a body's legs, held for ticks, then let go (they ride on it). */
    private void vines(Cast fx, LivingEntity e, int n, int ticks) {
        fx.follow(() -> e.isValid() ? Place.at(VfxWorld.v(e.getLocation())) : null, FarmerLooks.snare(ctx.spec().palette(), n, ticks, n > 3, ctx.now() + e.getEntityId()));
        ctx.later(ticks, () -> {
            if (e.isValid()) Fx.particle(e.getLocation().add(0, 0.5, 0), Particle.TINTED_LEAVES, 6, 0.4, 0, DEEP);
        });
    }

    private void wither(Trap t, boolean replaced) {
        for (Display d : t.parts) if (d.isValid()) d.remove();
        Fx.particle(t.at.clone().add(0, 0.3, 0), Particle.TINTED_LEAVES, 5, 0.3, 0, replaced ? DEEP : 0x8D7B4A);
        Fx.sound(t.at, Sound.BLOCK_GRASS_BREAK, 0.5f, 0.6f);
    }

    // ------------------------------------------------------------------------------------------
    // ultimate 거대 덩굴
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Location c = aimGround(p.num("vine_range"));
        if (c == null) return Result.fail("보는 곳에 땅이 없음");
        Player me = ctx.player();
        double r = p.num("vine_radius");
        Fx.sound(me.getLocation(), Sound.BLOCK_ROOTS_BREAK, 1.2f, 0.5f);
        burst(c, r);
        return Result.ok();
    }

    private void burst(Location c, double r) {
        int root = p.ticks("vine_root");
        Fx.sound(c, "farmer.ult", 2f, 1f);
        Fx.sound(c, Sound.ENTITY_EVOKER_FANGS_ATTACK, 1.6f, 0.6f);
        Fx.sound(c, Sound.BLOCK_ROOTS_BREAK, 1.6f, 0.5f);
        Fx.sound(c, Sound.BLOCK_BIG_DRIPLEAF_TILT_DOWN, 1.4f, 0.5f);
        Fx.sound(c, Sound.BLOCK_AZALEA_LEAVES_BREAK, 1.4f, 0.7f);
        Fx.shakeAround(c, r + 4, ctx.others());
        // the signature: a green wave rolling out, motes torn in to the middle like a closing hand, and the vines themselves
        // (the giant vines: out of the edge, arching over the middle like a closing hand, a bloom where they meet)
        Cast fx = ctx.cast(Limits.Tier.ULTIMATE);
        Palette pal = ctx.spec().palette();
        fx.play(Place.at(VfxWorld.v(c)), FarmerLooks.vines(pal, r, root, ctx.now()));
        for (int i = 0; i < 10; i += 2) clods(c.clone().add(Math.cos(i * 0.628) * r, 0.3, Math.sin(i * 0.628) * r), Material.ROOTED_DIRT, 5, 0.3);
        List<LivingEntity> caught = ctx.enemiesIn(Shape.circle(r), c);
        int shown = 0;
        for (LivingEntity t : caught) {
            Vector to = c.toVector().subtract(t.getLocation().toVector()).setY(0);
            double d = to.length();
            ctx.damage(t, p.num("vine_damage"), Hit.Kind.ULTIMATE);
            ctx.root(t, root);
            // a beat of stillness as the vines take hold, then the drag to the middle
            if (d > 0.4) {
                Vector pull = to.normalize().multiply(Math.min(1.15, d * 0.3)).setY(0.42);
                t.setVelocity(new Vector());
                ctx.later(2, () -> {
                    if (t.isValid()) t.setVelocity(pull);
                });
            }
            if (shown++ < 4) ctx.later(6, () -> {
                if (t.isValid()) vines(fx, t, 3, root - 6);
            });
            Fx.particle(Ctx.middle(t), Particle.TINTED_LEAVES, 8, 0.3, 0, LEAF);
            fx.play(Place.at(VfxWorld.v(Ctx.middle(t))), Sprite.delayed(StageKitB.impact(pal, new V(0, 0, 0), 1.7), 2));
            if (t instanceof Player tp) tp.playSound(tp, Sound.BLOCK_ROOTS_BREAK, 1f, 0.5f);
        }
        meadow(c, r);
        // after: fireflies over the new meadow while it lasts, a fading green aura on the farmer
        int meadowTicks = p.ticks("meadow_seconds");
        ctx.repeat(meadowTicks / 10, 10, (task, i) -> {
            double a = ThreadLocalRandom.current().nextDouble(Math.PI * 2), d = Math.sqrt(ThreadLocalRandom.current().nextDouble()) * r;
            Fx.particle(c.clone().add(Math.cos(a) * d, 0.6, Math.sin(a) * d), Particle.FIREFLY, 2, 0.4, 0);
        });
        Player me = ctx.player();
        fx.follow(() -> me.isValid() ? Place.at(VfxWorld.v(me.getLocation())) : null, Looks.aura(pal, 0.9, 40));
        ctx.later(root, () -> {
            Fx.sound(c, Sound.BLOCK_AZALEA_LEAVES_BREAK, 1.2f, 0.9f);
            Fx.particle(c.clone().add(0, 1, 0), Particle.TINTED_LEAVES, 12, r * 0.4, 0, LEAF);
        });
    }

    /** Grass springs up over the circle for a while (the passive heals on it). */
    private void meadow(Location c, double r) {
        int ticks = p.ticks("meadow_seconds");
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (double x = -r; x <= r; x += 1) for (double z = -r; z <= r; z += 1) {
            if (x * x + z * z > r * r || rnd.nextDouble() > 0.55) continue;
            Location at = ctx.standAt(c.clone().add(x, 0, z));
            if (at == null) continue;
            Material m = rnd.nextDouble() < 0.12 ? (rnd.nextBoolean() ? Material.DANDELION : Material.POPPY) : Material.SHORT_GRASS;
            ctx.tempBlock(at.getBlock(), m.createBlockData(), ticks + rnd.nextInt(10));
        }
    }

    @Override
    public void end() {
        for (Trap t : traps) for (Display d : t.parts) if (d.isValid()) d.remove();
        traps.clear();
    }
}
