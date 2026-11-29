package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 대지술사 (earth): a boulder gauntlet; the ground is their weapon.
 * <ul>
 *   <li>passive 뿌리내림: pushes move them less (knock-back resistance: vanilla hits and every ability's push)</li>
 *   <li>active 땅 솟구침: a punch into the ground sends a line of stone spikes erupting one after another along it,
 *       made of whatever the ground is; whoever a spike catches is thrown up</li>
 *   <li>ultimate 지진: a wide circle round them warns, then the ground heaves three times: chunks of it jump, cracks
 *       run out, everyone inside is hurt, slowed and jolted, every screen nearby shakes</li>
 * </ul>
 * Colour language: earth brown, stone grey, an amber glow from the cracks.
 */
public final class Earth extends Ability {

    private static final int EARTH = 0xA0784A, STONE = 0x8A8580, AMBER = 0xFFB54A, DARK = 0x3B2A1C;
    private static final NamespacedKey ROOTED = new NamespacedKey("stsv", "ability_earth_rooted");

    private final FxLayersC.Sky sky = new FxLayersC.Sky();

    @Override
    public void start() {
        AttributeInstance a = ctx.player().getAttribute(Attribute.KNOCKBACK_RESISTANCE);
        if (a == null) return;
        a.removeModifier(ROOTED);
        a.addTransientModifier(new AttributeModifier(ROOTED, p.num("steady_percent") / 100.0, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.ANY));
    }

    @Override
    public void end() {
        AttributeInstance a = ctx.player().getAttribute(Attribute.KNOCKBACK_RESISTANCE);
        if (a != null) a.removeModifier(ROOTED);
        sky.clear();
    }

    /** 뿌리내림 shown: grit of the floor settling round their feet, an earth-brown ring that the ground holds them by. */
    @Override
    public void tick(long now) {
        if (now % 12 != 0) return;
        Player me = ctx.player();
        Location feet = me.getLocation();
        if (Gravity.airborne(me)) return;
        FxLayersC.fadeRing(feet.clone().add(0, 0.06, 0), 0.55, 8, EARTH, DARK, 0.7f, now * 0.1);
        FxLayersC.pillar(feet.clone().add(0, 0.05, 0), FxLayersC.floor(feet, Material.COARSE_DIRT), 1, 0.3);
    }

    @Override
    public void taken(Hit hit) {
        if (hit.kind() == Hit.Kind.ZONE || ctx.now() % 3 != 0) return;
        // feet dug in: grit kicked up round them
        Location at = ctx.player().getLocation().add(0, 0.1, 0);
        debris(at, groundOf(at), 6, 0.35);
        FxLayersC.fadeRing(at, 0.8, 10, AMBER, DARK, 0.8f, 0);
    }

    // ------------------------------------------------------------------------------------------
    // the gauntlet
    // ------------------------------------------------------------------------------------------

    @Override
    public void swing() {
        Player me = ctx.player();
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_STRONG, 0.6f, 0.55f);
        Fx.soundVaried(me.getLocation(), Sound.BLOCK_STONE_HIT, 0.5f, 0.6f);
        Location fist = me.getEyeLocation().add(me.getEyeLocation().getDirection().multiply(1.4)).add(0, -0.4, 0);
        Fx.dust(fist, STONE, 1.4f, 3, 0.15);
        // the boulder fist's path: a thrust of grit from the shoulder out, fading brown to grey
        Location shoulder = me.getEyeLocation().add(0, -0.45, 0);
        Vector d = me.getEyeLocation().getDirection();
        for (int i = 1; i <= 5; i++) FxLayersC.fade(shoulder.clone().add(d.clone().multiply(0.35 * i)), EARTH, STONE, 0.6f + i * 0.12f, 1, 0.04);
    }

    @Override
    public void dealt(Hit hit) {
        if (!hit.basic()) return;
        LivingEntity v = hit.victim();
        Location at = Ctx.middle(v);
        Fx.sound(at, Sound.ENTITY_IRON_GOLEM_ATTACK, 0.8f, 0.8f);
        Fx.sound(at, Sound.BLOCK_DEEPSLATE_BREAK, 0.9f, 0.6f);
        Fx.sound(at, "earth.punch", 1f, 1f);
        // flash, grit off the fist, a ring spreading at the feet, the floor kicked up in chunks, dust after
        Fx.particle(at, Particle.FLASH, 1, 0, 0, AMBER);
        debris(at, Material.COBBLESTONE, 12, 0.3);
        Fx.dust(at, EARTH, 1.5f, 6, 0.3);
        Fx.particle(at, Particle.DUST_PLUME, 4, 0.2, 0.02);
        Location feet = v.getLocation().add(0, 0.1, 0);
        FxLayersC.wave(ctx, feet, 0.3, 1.5, 3, EARTH, DARK, 1f);
        org.bukkit.block.data.BlockData floor = FxLayersC.floor(feet, Material.COARSE_DIRT);
        FxLayersC.crumble(feet, floor, 8, 0.4);
        FxLayersC.chunks(ctx, feet, floor, 1, 0.6, 0.25f);
        ctx.later(4, () -> FxLayersC.fade(feet.clone().add(0, 0.4, 0), STONE, DARK, 1.2f, 4, 0.4));
        if (v instanceof Player tp) Fx.shake(tp);
    }

    // ------------------------------------------------------------------------------------------
    // active 땅 솟구침
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        Player me = ctx.player();
        Vector dir = me.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 1e-6) return Result.fail("땅을 볼 수 없음");
        dir.normalize();
        Location start = me.getLocation();
        double len = p.num("rise_length");
        int steps = (int) Math.ceil(len);
        int over = p.ticks("rise_seconds");
        double half = p.num("rise_width") / 2;
        Set<UUID> hit = new HashSet<>();
        // the punch into the ground
        Fx.sound(start, Sound.ITEM_MACE_SMASH_GROUND, 1f, 0.7f);
        Fx.sound(start, Sound.ENTITY_IRON_GOLEM_ATTACK, 1f, 0.5f);
        Fx.sound(start, "earth.punch", 1.3f, 0.8f);
        Fx.shockwave(start.clone().add(0, 0.05, 0), 1.2, EARTH);
        debris(start.clone().add(dir).add(0, 0.2, 0), groundOf(start), 14, 0.4);
        // the fist's mark: a star of cracks glowing amber where it went in, a ring of grit spreading, chunks thrown
        Location dent = start.clone().add(dir.clone().multiply(0.9));
        FxLayersC.decal(ctx, dent, "ability_fx_crack", Material.COARSE_DIRT, 2.2f, start.getYaw(), 2, 30, 12);
        FxLayersC.wave(ctx, dent.clone().add(0, 0.1, 0), 0.3, 2.0, 4, EARTH, DARK, 1.1f);
        FxLayersC.chunks(ctx, dent, FxLayersC.floor(dent, Material.COARSE_DIRT), 2, 0.8, 0.3f);
        Location[] last = {start};
        for (int step = 0; step < steps; step++) {
            // one spike after another, spread over the rise time
            int i = step, k = 1 + (int) Math.round((double) step * over / steps);
            ctx.later(k, () -> {
                if (last[0] == null) return;
                Location want = start.clone().add(dir.clone().multiply(i + 1.2));
                want.setY(last[0].getY());
                Location ground = ctx.standAt(want);
                if (ground == null || Math.abs(ground.getY() - last[0].getY()) > 1.5 || !ctx.host().inArena(ground)) {
                    if (last[0] != null) debris(last[0].clone().add(dir).add(0, 0.6, 0), Material.COBBLESTONE, 10, 0.3);
                    last[0] = null;
                    return;
                }
                last[0] = ground;
                spike(ground, i);
                // the crack runs on ahead of the spikes: a dark seam with amber in it to the next one
                Location next = ground.clone().add(dir.clone().multiply(1.1)).add(0, 0.08, 0);
                Fx.line(ground.clone().add(0, 0.08, 0), next, 0.2, i % 2 == 0 ? DARK : AMBER, 1f);
                if (i % 4 == 2) FxLayersC.decal(ctx, ground, "ability_fx_crack", Material.COARSE_DIRT, 1.5f, i * 47f, 2, 36, 12);
                for (LivingEntity t : ctx.enemiesIn(Shape.circle(half + 0.35), ground)) {
                    if (!hit.add(t.getUniqueId())) continue;
                    ctx.damage(t, p.num("rise_damage"), Hit.Kind.ACTIVE);
                    ctx.knockUp(t, p.num("rise_lift"), p.ticks("rise_knockup"));
                    Fx.sound(t.getLocation(), Sound.ENTITY_PLAYER_ATTACK_KNOCKBACK, 1f, 0.6f);
                    Fx.particle(Ctx.middle(t), Particle.CRIT, 10, 0.3, 0.3);
                    Fx.particle(Ctx.middle(t), Particle.FLASH, 1, 0, 0, AMBER);
                    FxLayersC.fade(Ctx.middle(t), AMBER, DARK, 1.2f, 8, 0.35);
                    if (t instanceof Player tp) Fx.shake(tp);
                }
            });
        }
        return Result.ok();
    }

    /** One spike of the line: a slab of the ground's own block bursting up at a tilt, holding, then sinking back. */
    private void spike(Location ground, int i) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        BlockData data = groundOf(ground).createBlockData();
        Location at = ground.clone();
        at.setYaw(0);
        at.setPitch(0);
        float w = 0.9f + r.nextFloat() * 0.25f, h = 1.3f + (i % 3) * 0.25f + r.nextFloat() * 0.3f;
        Quaternionf tilt = new Quaternionf().rotateY(r.nextFloat() * 6.28f).rotateX((r.nextFloat() - 0.5f) * 0.45f);
        Vector3f foot = tilt.transform(new Vector3f(-w / 2, 0, -w / 2));
        BlockDisplay d = ctx.track(ctx.block(at, data, 1f, false), 30);
        d.setTransformation(new Transformation(new Vector3f(foot).add(0, -h - 0.2f, 0), tilt, new Vector3f(w, h, w), new Quaternionf()));
        ctx.later(1, () -> move(d, new Vector3f(foot).add(0, -0.35f, 0), 2));
        ctx.later(16 + r.nextInt(5), () -> move(d, new Vector3f(foot).add(0, -h - 0.2f, 0), 8));
        Fx.sound(at, Sound.BLOCK_STONE_BREAK, 0.9f, 0.6f + r.nextFloat() * 0.3f);
        if (i % 2 == 0) Fx.sound(at, Sound.BLOCK_ROOTED_DIRT_BREAK, 0.8f, 0.7f);
        if (i % 2 == 0) Fx.sound(at, "earth.rise", 0.9f, 0.9f + r.nextFloat() * 0.25f);
        debris(at.clone().add(0, 0.3, 0), data.getMaterial(), 8, 0.35);
        Fx.particle(at.clone().add(0, 0.2, 0), Particle.DUST_PLUME, 3, 0.3, 0.03);
        FxLayersC.crumble(at.clone().add(0, 0.15, 0), data, 4, 0.4);
        if (i % 3 == 1) FxLayersC.chunks(ctx, at, data, 1, 0.7, 0.28f);
        // embers in the split: amber motes rising from its foot while it stands
        ctx.repeat(4, 4, (task, k) -> FxLayersC.fade(at.clone().add(0, 0.2 + k * 0.15, 0), AMBER, DARK, 0.7f, 1, 0.3));
    }

    // ------------------------------------------------------------------------------------------
    // ultimate 지진
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        Location c = me.getLocation();
        double r = p.num("quake_radius");
        int warn = p.ticks("quake_warning");
        Fx.sound(c, Sound.ENTITY_RAVAGER_ROAR, 0.8f, 0.5f);
        Fx.sound(c, Sound.BLOCK_ANCIENT_DEBRIS_BREAK, 1.4f, 0.5f);
        Fx.sound(c, "earth.charge", 1.8f, 1f);
        // the gathering: the sky turns to a dust-red dusk for those near, a crack star opens under the earth-mage and
        // spreads while the ground hums, dust columns rise round the edge
        int total = warn + p.integer("quake_count") * p.ticks("quake_interval") + 10;
        sky.tint(ctx, c, r + 8, 12_900, null, total);
        FxLayersC.decal(ctx, c, "ability_fx_crack", Material.COARSE_DIRT, (float) r * 0.9f, me.getLocation().getYaw(), warn, total - warn + 20, 14);
        FxLayersC.helix(me.getLocation(), 0.8, 2.2, 1.5, 14, 2, AMBER, EARTH, 0.8f, 0);
        ctx.repeat(warn / 4, 4, (task, i) -> {
            double a = i * 1.3;
            Location edge = FxLayersC.around(c, r, a, 0.1);
            FxLayersC.pillar(edge, FxLayersC.floor(edge, Material.COARSE_DIRT), 4, 0.3);
        });
        ctx.repeat(warn, 2, (task, i) -> {
            // the build-up: pebbles hop, grit rises round the earth-mage's feet, a growing rumble
            Fx.dust(me.getLocation().add(0, 0.3, 0), AMBER, 1.1f, 3, 0.5);
            for (int k = 0; k < 3; k++) {
                double a = ThreadLocalRandom.current().nextDouble(Math.PI * 2), d = ThreadLocalRandom.current().nextDouble(r);
                Location at = c.clone().add(Math.cos(a) * d, 0.15, Math.sin(a) * d);
                debris(at, groundOf(at), 2, 0.1);
            }
            if (i % 3 == 0) Fx.sound(c, Sound.AMBIENT_BASALT_DELTAS_MOOD, 1.2f, 0.6f);
        });
        ctx.telegraph(Shape.circle(r), c, warn).then(() -> {
            int every = p.ticks("quake_interval");
            ctx.repeat(p.integer("quake_count"), every, (task, i) -> quake(c, r, i, i == p.integer("quake_count") - 1));
        });
        return Result.ok();
    }

    private void quake(Location c, double r, int n, boolean last) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        Fx.sound(c, "earth.quake", 2f, 1f - n * 0.06f);
        Fx.sound(c, Sound.ENTITY_GENERIC_EXPLODE, 1.2f, 0.45f + n * 0.05f);
        Fx.sound(c, Sound.BLOCK_DEEPSLATE_BREAK, 1.6f, 0.5f);
        Fx.sound(c, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 1.2f, 0.6f);
        if (last) Fx.sound(c, Sound.ENTITY_WARDEN_SONIC_BOOM, 0.6f, 0.5f);
        Fx.shakeAround(c, r + 6, ctx.audience());
        Fx.shockwave(c.clone().add(0, 0.05, 0), r * (0.5 + 0.25 * n), EARTH);
        // each heave: a flash in the middle, a wave of grit running out to the edge, chunks of the floor jumping
        Fx.particle(c.clone().add(0, 0.6, 0), Particle.FLASH, 1, 0, 0, AMBER);
        FxLayersC.wave(ctx, c.clone().add(0, 0.12, 0), 0.5, r, 5, AMBER, DARK, 1.4f);
        FxLayersC.chunks(ctx, c, FxLayersC.floor(c, Material.COARSE_DIRT), last ? 4 : 2, 1.2, 0.4f);
        Fx.ring(c.clone().add(0, 0.2, 0), r, 50, AMBER, 1.3f);
        // cracks: jagged dark lines out from the middle, amber in them
        for (int k = 0; k < 6; k++) {
            double a = Math.PI * 2 * k / 6 + n * 0.5 + rnd.nextDouble(0.4);
            Location from = c.clone().add(0, 0.12, 0);
            for (double d = 0.6; d < r; d += 0.6) {
                a += rnd.nextDouble(-0.25, 0.25);
                Location at = c.clone().add(Math.cos(a) * d, 0.12, Math.sin(a) * d);
                Fx.line(from, at, 0.2, rnd.nextInt(4) == 0 ? AMBER : DARK, 1.1f);
                from = at;
            }
        }
        // chunks of the ground jump and fall back
        for (int k = 0; k < (last ? 12 : 8); k++) {
            double a = rnd.nextDouble(Math.PI * 2), d = 1 + rnd.nextDouble(r - 1);
            Location at = ctx.standAt(c.clone().add(Math.cos(a) * d, 0, Math.sin(a) * d));
            if (at != null) chunk(at);
        }
        java.util.List<LivingEntity> caught = ctx.enemiesIn(Shape.circle(r), c);
        if (n == 0) FxLayersC.cue(ctx, caught);
        if (last) {
            // the last heave: everyone caught hangs a beat before they are thrown (a slow-motion jolt), cracks left
            // glowing round the field for a while after
            for (int k = 0; k < 3; k++) {
                Location at = ctx.standAt(FxLayersC.around(c, r * (0.4 + 0.2 * k), k * 2.1 + rnd.nextDouble(0.5), 0));
                if (at != null) FxLayersC.decal(ctx, at, "ability_fx_crack", Material.COARSE_DIRT, 1.6f + k * 0.3f, rnd.nextFloat() * 360f, 3, 50, 14);
            }
            Location mid = c.clone();
            ctx.repeat(16, 4, (task, k) -> {
                double a = rnd.nextDouble(Math.PI * 2), d = rnd.nextDouble(r);
                FxLayersC.fade(FxLayersC.around(mid, d, a, 0.2 + k * 0.03), AMBER, DARK, 0.8f, 2, 0.15);
                if (k % 3 == 0) Fx.particle(FxLayersC.around(mid, d, a, 0.2), Particle.WHITE_SMOKE, 2, 0.3, 0.01);
            });
        }
        for (LivingEntity t : caught) {
            ctx.damage(t, p.num("quake_damage"), Hit.Kind.ULTIMATE);
            ctx.slow(t, p.ticks("quake_slow_seconds"), p.num("quake_slow") / 100.0);
            if (ctx.status().canMove(t)) {
                Vector jolt = new Vector(rnd.nextDouble(-0.15, 0.15), last ? 0.55 : 0.32, rnd.nextDouble(-0.15, 0.15));
                if (last) {
                    t.setVelocity(new Vector());
                    ctx.later(3, () -> {
                        if (t.isValid()) t.setVelocity(jolt);
                    });
                } else t.setVelocity(jolt);
            }
            debris(t.getLocation().add(0, 0.2, 0), groundOf(t.getLocation()), 10, 0.4);
            if (t instanceof Player tp) tp.playSound(tp, Sound.BLOCK_DEEPSLATE_BREAK, 1f, 0.5f);
        }
    }

    private void chunk(Location ground) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        Material m = groundOf(ground);
        Location at = ground.clone();
        at.setYaw(0);
        at.setPitch(0);
        float s = 0.45f + r.nextFloat() * 0.35f;
        Quaternionf q = new Quaternionf().rotateXYZ(r.nextFloat(), r.nextFloat() * 3, r.nextFloat());
        Vector3f mid = q.transform(new Vector3f(-s / 2, -s / 2, -s / 2));
        BlockDisplay d = ctx.track(ctx.block(at, m.createBlockData(), 1f, false), 22);
        d.setTransformation(new Transformation(new Vector3f(mid).add(0, -s * 0.4f, 0), q, new Vector3f(s), new Quaternionf()));
        float up = 0.8f + r.nextFloat() * 0.9f;
        ctx.later(1, () -> move(d, new Vector3f(mid).add(0, up, 0), 5));
        ctx.later(7, () -> move(d, new Vector3f(mid).add(0, -s * 0.4f, 0), 6));
        ctx.later(13, () -> debris(at.clone().add(0, 0.2, 0), m, 6, 0.25));
    }

    // ------------------------------------------------------------------------------------------
    // the ground
    // ------------------------------------------------------------------------------------------

    /** The ground's block under a spot (something solid and whole), or plain dirt. */
    private static Material groundOf(Location at) {
        Block b = at.getBlock().getRelative(0, -1, 0);
        for (int i = 0; i < 2 && b.isPassable(); i++) b = b.getRelative(0, -1, 0);
        Material m = b.getType();
        return m.isSolid() && m.isOccluding() ? m : Material.COARSE_DIRT;
    }

    /** Slides a display (its turn and size kept) to a new offset over ticks. */
    private static void move(BlockDisplay d, Vector3f translation, int ticks) {
        if (!d.isValid()) return;
        Transformation t = d.getTransformation();
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(ticks);
        d.setTransformation(new Transformation(translation, t.getLeftRotation(), t.getScale(), t.getRightRotation()));
    }

    private static void debris(Location at, Material m, int n, double spread) {
        at.getWorld().spawnParticle(Particle.BLOCK, at, n, spread, spread * 0.6, spread, 0.1, m.createBlockData());
    }
}
