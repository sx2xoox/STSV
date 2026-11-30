package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Blocking;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.Sink;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.VfxWorld;
import dev.stsv.core.minigame.ability.kit.stage.Limits;
import dev.stsv.core.minigame.ability.kit.stage.Place;
import dev.stsv.core.minigame.ability.kit.stage.Sprite;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Cast;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 광부 (miner): a double-headed mining pick with a lamp on it; rock is on their side.
 * <ul>
 *   <li>passive 갱도 감각: a share of whatever an enemy's guard takes off their hit goes through anyway (a damage
 *       cut, a shield that swallowed it whole), with a crack of split stone</li>
 *   <li>active 광차 굴리기: an ore cart rattles off along the ground where they look, follows the floor's ups and
 *       downs, and smashes into the first enemy (a big shove), coming apart in planks and ore</li>
 *   <li>ultimate 낙석: three boulders crash down where they look, one on the spot and one each side, right after
 *       each other; whoever they catch is crushed and stunned (once each)</li>
 * </ul>
 * Colour language: dusty khaki, stone grey, the lamp's warm yellow. The skills are drawn with the stage (display sprites:
 * {@link MinerLooks}) round the cart and the boulders (block displays); particles are only chips of plank and stone.
 */
public final class Miner extends Ability {

    private static final int DUST = 0x9E8A6D, LAMP = 0xFFD23F, ROCK = 0x6E6A66;

    /** A hit of mine on its way: how big it left me, and when (to see what the victim's guard took off). */
    private record Swing(double amount, long tick) {}

    /** A part of a display group and where it sits in the group. */
    private record Part(BlockDisplay d, Vector3f at) {}

    private final Map<UUID, Swing> swings = new HashMap<>();

    /** The lamp on the pick, always lit: a warm mote at the head, now and then a beam of dust motes ahead of the eyes. */
    @Override
    public void tick(long now) {
        if (now % 4 != 0) return;
        Player me = ctx.player();
        Location eye = me.getEyeLocation();
        V lamp = VfxWorld.v(eye.clone().add(eye.getDirection().multiply(0.35)).add(0, 0.3, 0));
        Sink s = new VfxWorld(ctx);
        Palette pal = ctx.spec().palette();
        s.dust(lamp, pal.core(), pal.body(), 0.5f);
        if (now % 16 == 0) s.trail(lamp, lamp.add(VfxWorld.v(eye.getDirection()), 3), pal.core(), 8);
    }

    // ------------------------------------------------------------------------------------------
    // passive 갱도 감각
    // ------------------------------------------------------------------------------------------

    @Override
    public void beforeDeal(Hit hit) {
        if (hit.kind() == Hit.Kind.PASSIVE || hit.kind() == Hit.Kind.ZONE || hit.kind() == Hit.Kind.OTHER) return;
        LivingEntity v = hit.victim();
        long now = ctx.now();
        swings.put(v.getUniqueId(), new Swing(hit.amount(), now));
        ctx.later(1, () -> {
            // never landed: through only if a shield swallowed it (not a dodge)
            Swing s = swings.get(v.getUniqueId());
            if (s == null || s.tick != now) return;
            swings.remove(v.getUniqueId());
            if (v.isValid() && ctx.host().abilityOf(v.getUniqueId()) instanceof Blocking b && b.blocked(ctx.player(), now)) pierce(v, s.amount);
        });
    }

    @Override
    public void dealt(Hit hit) {
        LivingEntity v = hit.victim();
        if (hit.kind() != Hit.Kind.PASSIVE) {
            Swing s = swings.remove(v.getUniqueId());
            if (s != null && s.amount - hit.amount() > 0.05) pierce(v, s.amount - hit.amount());
        }
        if (!hit.basic()) return;
        Location at = Ctx.middle(v);
        Fx.sound(at, Sound.BLOCK_STONE_HIT, 1f, 0.6f);
        Fx.sound(at, Sound.BLOCK_DEEPSLATE_BREAK, 0.7f, 0.9f);
        Fx.sound(at, "miner.pick", 0.9f, 1f);
        // the pick bites: a lamp-yellow flash, sparks and chips of stone, a ring of dust, a chip flying off
        Fx.particle(at, Particle.FLASH, 1, 0, 0, LAMP);
        debris(at, Material.STONE, 10, 0.3);
        Fx.dust(at, DUST, 1.4f, 6, 0.3);
        Fx.particle(at, Particle.ELECTRIC_SPARK, 4, 0.2, 0.2);
        FxLayersC.wave(ctx, at, 0.3, 1.1, 3, DUST, ROCK, 0.8f);
        FxLayersC.chunks(ctx, at, Material.COBBLESTONE.createBlockData(), 1, 0.5, 0.2f);
        ctx.later(3, () -> FxLayersC.fade(at, LAMP, ROCK, 0.5f, 5, 0.3));
        if (v instanceof Player tp) Fx.shake(tp);
    }

    private void pierce(LivingEntity v, double cut) {
        double through = cut * p.num("pierce_percent") / 100.0;
        if (through < 0.05) return;
        ctx.damage(v, through, Hit.Kind.PASSIVE);
        Location at = Ctx.middle(v);
        Fx.sound(at, Sound.BLOCK_DEEPSLATE_BREAK, 1f, 1.3f);
        Fx.sound(at, Sound.ITEM_SHIELD_BREAK, 0.5f, 1.6f);
        Fx.sound(at, "miner.pick", 1f, 0.7f);
        debris(at, Material.COBBLED_DEEPSLATE, 8, 0.25);
        // through the guard: a lamp-yellow crack split across them, sparks thrown out of it
        ctx.cast(Limits.Tier.ACTIVE).play(Place.at(VfxWorld.v(at)), MinerLooks.pierce(ctx.spec().palette(), ctx.now()));
    }

    // ------------------------------------------------------------------------------------------
    // the pick
    // ------------------------------------------------------------------------------------------

    @Override
    public void swing() {
        Player me = ctx.player();
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.5f, 0.6f);
        Fx.soundVaried(me.getLocation(), Sound.ITEM_MACE_SMASH_AIR, 0.3f, 1.1f);
        // the pick's point drawn down through the air: a short streak of lamp light, sparks off its tip
        Location tip = me.getEyeLocation().add(me.getEyeLocation().getDirection().multiply(2.0)).add(0, -0.5, 0);
        Fx.line(tip.clone().add(0, 0.7, 0), tip, 0.15, LAMP, 0.6f);
        ctx.later(1, () -> Fx.particle(tip, Particle.ELECTRIC_SPARK, 3, 0.15, 0.1));
    }

    // ------------------------------------------------------------------------------------------
    // active 광차 굴리기
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        Player me = ctx.player();
        double yaw = Math.toRadians(me.getLocation().getYaw());
        Vector dir = new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
        Location start = ctx.standAt(me.getLocation().add(dir.clone().multiply(1.2)));
        if (start == null || !ctx.host().inArena(start)) return Result.fail("광차를 놓을 곳이 없음");
        start.setYaw(me.getLocation().getYaw());
        start.setPitch(0);
        List<Part> cart = cart(start);
        Fx.sound(start, Sound.ENTITY_MINECART_RIDING, 1.2f, 1.3f);
        Fx.sound(start, Sound.ENTITY_PLAYER_ATTACK_KNOCKBACK, 1f, 0.6f);
        Fx.sound(start, "miner.cart", 1.3f, 1f);
        // the shove: a ring of air off the cart's back, the floor scuffed
        Cast fx = ctx.cast(Limits.Tier.ACTIVE);
        Palette pal = ctx.spec().palette();
        V way = VfxWorld.v(dir);
        fx.play(Place.facing(VfxWorld.v(start), way), MinerLooks.shove(pal, ctx.now()));
        double speed = p.num("cart_speed");
        int steps = (int) Math.ceil(p.num("cart_range") / speed);
        Location[] pos = {start};
        // riding on the cart: a bow wave ahead of it, the lantern's light streaming behind, sparks off the wheels
        boolean[] over = {false};
        fx.follow(() -> over[0] ? null : Place.facing(VfxWorld.v(pos[0]), way), MinerLooks.roll(pal, steps + 2));
        ctx.every(1, 1, (task, i) -> {
            Location here = pos[0];
            Location want = here.clone().add(dir.clone().multiply(speed));
            Location next = ctx.standAt(want);
            if (i >= steps || next == null || Math.abs(next.getY() - here.getY()) > 1.1 || !ctx.host().inArena(next)) {
                task.cancel();
                over[0] = true;
                crash(cart, here, dir, false, fx, pal);
                return;
            }
            next.setYaw(here.getYaw());
            next.setPitch(0);
            pos[0] = next;
            for (Part c : cart) if (c.d.isValid()) c.d.teleport(next);
            if (i % 3 == 0) Fx.sound(next, i % 6 == 0 ? Sound.BLOCK_CHAIN_STEP : Sound.BLOCK_METAL_STEP, 1f, 0.7f);
            if (i % 3 == 1) fx.play(Place.at(VfxWorld.v(next)), MinerLooks.puff(i));
            LivingEntity hit = null;
            for (LivingEntity t : ctx.enemiesIn(Shape.circle(0.9), next)) if (t.getLocation().getY() - next.getY() < 1.6) hit = t;
            if (hit == null) return;
            task.cancel();
            ctx.damage(hit, p.num("cart_damage"), Hit.Kind.ACTIVE);
            Fx.hitStop(ctx, hit, 3, dir.clone().multiply(p.num("cart_push")).setY(0.45));
            if (hit instanceof Player tp) tp.playSound(tp, Sound.ENTITY_PLAYER_HURT, 1f, 0.7f);
            over[0] = true;
            crash(cart, next, dir, true, fx, pal);
        });
        return Result.ok();
    }

    /** An ore cart of block displays: a plank tub on two axles, a heap of ore, a lamp on the front corner. */
    private List<Part> cart(Location at) {
        List<Part> out = new ArrayList<>();
        part(out, at, Material.DARK_OAK_PLANKS, -0.5f, 0.22f, -0.65f, 1f, 0.1f, 1.3f);
        part(out, at, Material.SPRUCE_PLANKS, -0.55f, 0.22f, -0.65f, 0.1f, 0.6f, 1.3f);
        part(out, at, Material.SPRUCE_PLANKS, 0.45f, 0.22f, -0.65f, 0.1f, 0.6f, 1.3f);
        part(out, at, Material.STRIPPED_SPRUCE_WOOD, -0.5f, 0.22f, -0.7f, 1f, 0.6f, 0.1f);
        part(out, at, Material.STRIPPED_SPRUCE_WOOD, -0.5f, 0.22f, 0.6f, 1f, 0.6f, 0.1f);
        part(out, at, Material.IRON_BLOCK, -0.6f, 0.62f, -0.72f, 1.2f, 0.08f, 0.08f);
        part(out, at, Material.IRON_BLOCK, -0.6f, 0.62f, 0.64f, 1.2f, 0.08f, 0.08f);
        part(out, at, Material.BLACKSTONE, -0.62f, 0.02f, -0.45f, 1.24f, 0.24f, 0.24f);
        part(out, at, Material.BLACKSTONE, -0.62f, 0.02f, 0.25f, 1.24f, 0.24f, 0.24f);
        part(out, at, Material.COAL_ORE, -0.42f, 0.45f, -0.5f, 0.5f, 0.5f, 0.5f);
        part(out, at, Material.GOLD_ORE, -0.05f, 0.5f, -0.15f, 0.45f, 0.45f, 0.45f);
        part(out, at, Material.LANTERN, 0.3f, 0.7f, 0.5f, 0.3f, 0.3f, 0.3f);
        return out;
    }

    private void part(List<Part> out, Location at, Material m, float x, float y, float z, float w, float h, float d) {
        BlockDisplay b = ctx.track(ctx.block(at, m.createBlockData(), 1f, m == Material.LANTERN), 200);
        b.setTeleportDuration(1);
        Vector3f t = new Vector3f(x, y, z);
        b.setTransformation(new Transformation(t, new Quaternionf(), new Vector3f(w, h, d), new Quaternionf()));
        out.add(new Part(b, t));
    }

    /** The parts fly apart (tumbling out and dropping), then are gone; planks and ore in the air. */
    private void crash(List<Part> parts, Location at, Vector dir, boolean hard, Cast fx, Palette pal) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        Fx.sound(at, Sound.ENTITY_ZOMBIE_BREAK_WOODEN_DOOR, hard ? 1f : 0.6f, 0.8f);
        Fx.sound(at, Sound.BLOCK_ANVIL_LAND, hard ? 0.6f : 0.3f, 0.7f);
        Fx.sound(at, "miner.crash", hard ? 1.3f : 0.8f, 1f);
        if (hard) {
            Fx.sound(at, Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 1.4f);
            Fx.shakeAround(at, 6, ctx.others());
        }
        // the wreck: the cart bursting (hard: a real blast of lamp fire and dust), planks and ore flying
        fx.play(Place.facing(VfxWorld.v(at), VfxWorld.v(dir)), MinerLooks.wreck(pal, hard, ctx.now()));
        debris(at.clone().add(0, 0.6, 0), Material.SPRUCE_PLANKS, 6, 0.5);
        debris(at.clone().add(0, 0.6, 0), Material.GOLD_ORE, 3, 0.4);
        for (Part c : parts) {
            if (!c.d.isValid()) continue;
            Transformation t = c.d.getTransformation();
            Vector3f fly = new Vector3f(c.at).add(r.nextFloat() * 1.6f - 0.8f, 0.4f + r.nextFloat() * 0.8f, 0.6f + r.nextFloat() * 1.2f);
            Quaternionf spin = new Quaternionf().rotateXYZ(r.nextFloat() * 2 - 1, r.nextFloat() * 2 - 1, r.nextFloat() * 2 - 1);
            c.d.setInterpolationDelay(0);
            c.d.setInterpolationDuration(5);
            c.d.setTransformation(new Transformation(fly, spin, t.getScale(), t.getRightRotation()));
            ctx.later(5, () -> {
                if (!c.d.isValid()) return;
                c.d.setInterpolationDelay(0);
                c.d.setInterpolationDuration(6);
                c.d.setTransformation(new Transformation(new Vector3f(fly.x, -0.1f, fly.z + 0.3f), spin, new Vector3f(0.01f), t.getRightRotation()));
            });
            ctx.later(12, () -> {
                if (c.d.isValid()) c.d.remove();
            });
        }
    }

    // ------------------------------------------------------------------------------------------
    // ultimate 낙석
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        Location eye = me.getEyeLocation();
        Vector look = eye.getDirection();
        double range = p.num("rock_range");
        RayTraceResult ray = ctx.world().rayTraceBlocks(eye, look, range, FluidCollisionMode.NEVER, true);
        Location aim = ray != null ? ray.getHitPosition().toLocation(ctx.world()).subtract(look.clone().multiply(0.4))
                : eye.clone().add(look.clone().multiply(range));
        Location c = ctx.standAt(aim);
        for (int dy = 2; c == null && dy < 12; dy += 2) c = ctx.standAt(aim.clone().subtract(0, dy, 0));
        if (c == null || !ctx.host().inArena(c)) return Result.fail("돌이 떨어질 곳이 없음");
        // the rocks: one on the spot, the rest beside it across the line of sight, never on the miner
        Vector flat = look.clone().setY(0);
        if (flat.lengthSquared() < 1e-6) flat = new Vector(0, 0, 1);
        flat.normalize();
        Vector side = new Vector(-flat.getZ(), 0, flat.getX()).multiply(p.num("rock_radius") * 1.2);
        List<Location> spots = new ArrayList<>();
        add(spots, c);
        add(spots, c.clone().add(side));
        add(spots, c.clone().subtract(side));
        spots.removeIf(s -> s.distanceSquared(me.getLocation()) < 2.5 * 2.5);
        if (spots.isEmpty()) return Result.fail("너무 가까움");
        Fx.sound(c, Sound.BLOCK_POINTED_DRIPSTONE_FALL, 1.4f, 0.5f);
        Fx.sound(c, "miner.cart", 1.2f, 0.55f);
        int fall = p.ticks("rock_warning");
        Set<UUID> hit = new HashSet<>();
        Cast fx = ctx.cast(Limits.Tier.ULTIMATE);
        Palette pal = ctx.spec().palette();
        for (int k = 0; k < spots.size(); k++) {
            Location at = spots.get(k);
            int when = fall + k * 2;
            List<Part> boulder = boulder(at);
            ctx.later(k * 2 + 1, () -> drop(boulder, fall - 1));
            // the rock's shadow closing on its spot, a tail of dust torn out behind it on its way down
            fx.play(Place.at(VfxWorld.v(at)), Sprite.delayed(MinerLooks.falling(pal, p.num("rock_radius"), SKY, fall - 1), k * 2 + 1));
            ctx.later(when, () -> land(at, boulder, hit, fx, pal));
        }
        return Result.ok();
    }

    /** A spot for a rock: on the floor, inside the arena, not on top of another one. */
    private void add(List<Location> spots, Location want) {
        Location at = ctx.standAt(want);
        if (at == null || !ctx.host().inArena(at)) return;
        double gap = p.num("rock_radius") * 1.4;
        for (Location s : spots) if (s.distanceSquared(at) < gap * gap) return;
        at.setYaw(0);
        at.setPitch(0);
        spots.add(at);
    }

    private static final float SKY = 13f;

    /** A boulder of three stones, hanging high over the spot until it drops. */
    private List<Part> boulder(Location at) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        List<Part> out = new ArrayList<>();
        Material[] kinds = {Material.STONE, Material.COBBLESTONE, Material.TUFF};
        float[] sizes = {1.7f, 1.2f, 1.0f};
        for (int i = 0; i < 3; i++) {
            float s = sizes[i];
            Quaternionf q = new Quaternionf().rotateXYZ(r.nextFloat() * 1.5f, r.nextFloat() * 3, r.nextFloat() * 1.5f);
            Vector3f shift = q.transform(new Vector3f(-s / 2)).add(i == 0 ? 0 : (r.nextFloat() - 0.5f) * 0.9f, i * 0.35f + 0.6f, i == 0 ? 0 : (r.nextFloat() - 0.5f) * 0.9f);
            BlockDisplay b = ctx.track(ctx.block(at, kinds[i].createBlockData(), 1f, false), 80);
            b.setTransformation(new Transformation(new Vector3f(shift).add(0, SKY, 0), q, new Vector3f(s), new Quaternionf()));
            out.add(new Part(b, shift));
        }
        return out;
    }

    private void drop(List<Part> boulder, int ticks) {
        for (Part c : boulder) {
            if (!c.d.isValid()) continue;
            Transformation t = c.d.getTransformation();
            c.d.setInterpolationDelay(0);
            c.d.setInterpolationDuration(ticks);
            c.d.setTransformation(new Transformation(new Vector3f(c.at), t.getLeftRotation(), t.getScale(), t.getRightRotation()));
        }
    }

    private void land(Location at, List<Part> boulder, Set<UUID> hit, Cast fx, Palette pal) {
        double r = p.num("rock_radius");
        Fx.sound(at, Sound.ENTITY_GENERIC_EXPLODE, 1f, 0.7f);
        Fx.sound(at, Sound.BLOCK_STONE_BREAK, 1.4f, 0.5f);
        Fx.sound(at, Sound.BLOCK_ANVIL_LAND, 0.6f, 0.5f);
        Fx.shakeAround(at, r + 5, ctx.others());
        Fx.sound(at, "miner.rockfall", 1.6f, 0.9f + ThreadLocalRandom.current().nextFloat() * 0.2f);
        // the landing: a blast of dust and sparks, stone bursting off the impact, a wave rolling out
        debris(at.clone().add(0, 0.5, 0), Material.STONE, 8, r * 0.4);
        fx.play(Place.at(VfxWorld.v(at)), MinerLooks.rock(pal, r, ctx.now() + at.getBlockX()));
        for (LivingEntity t : ctx.enemiesIn(Shape.circle(r), at)) {
            if (!hit.add(t.getUniqueId())) continue;
            ctx.damage(t, p.num("rock_damage"), Hit.Kind.ULTIMATE);
            ctx.stun(t, p.ticks("rock_stun"));
            Fx.hitStop(ctx, t, 2, null);
        }
        // the boulder breaks: its pieces roll off and sink
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (Part c : boulder) {
            if (!c.d.isValid()) continue;
            Transformation t = c.d.getTransformation();
            float s = t.getScale().x * 0.6f;
            Vector3f out = new Vector3f(rnd.nextFloat() * 2.4f - 1.2f, 0.1f, rnd.nextFloat() * 2.4f - 1.2f);
            c.d.setInterpolationDelay(0);
            c.d.setInterpolationDuration(6);
            c.d.setTransformation(new Transformation(out, new Quaternionf(t.getLeftRotation()).rotateY(1.2f), new Vector3f(s), t.getRightRotation()));
            ctx.later(14, () -> {
                if (!c.d.isValid()) return;
                c.d.setInterpolationDelay(0);
                c.d.setInterpolationDuration(8);
                c.d.setTransformation(new Transformation(new Vector3f(out).add(0, -s, 0), c.d.getTransformation().getLeftRotation(), new Vector3f(s),
                        new Quaternionf()));
            });
            ctx.later(22, () -> {
                if (c.d.isValid()) c.d.remove();
            });
        }
    }

    private static void debris(Location at, Material m, int n, double spread) {
        at.getWorld().spawnParticle(Particle.BLOCK, at, n, spread, spread * 0.6, spread, 0.1, m.createBlockData());
    }
}
