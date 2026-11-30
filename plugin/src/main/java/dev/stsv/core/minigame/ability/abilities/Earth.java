package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import dev.stsv.core.minigame.ability.kit.Vfx;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.Sink;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.VfxWorld;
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
 *   <li>ultimate 지진: at once the ground round them heaves: everyone inside is hurt and held fast in it, then a
 *       second heave hurts again and throws them up, slowed</li>
 * </ul>
 * Colour language: earth brown, stone grey, an amber glow from the cracks.
 */
public final class Earth extends Ability {

    private static final int EARTH = 0xA0784A, STONE = 0x8A8580, AMBER = 0xFFB54A, DARK = 0x3B2A1C;
    private static final NamespacedKey ROOTED = new NamespacedKey("stsv", "ability_earth_rooted");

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
    }

    /** 뿌리내림 shown: grit of the floor settling round their feet, an earth-brown ring that the ground holds them by. */
    @Override
    public void tick(long now) {
        if (now % 12 != 0) return;
        Player me = ctx.player();
        Location feet = me.getLocation();
        if (Gravity.airborne(me)) return;
        rootedFx(new VfxWorld(ctx), ctx.spec().palette(), VfxWorld.v(feet), now * 0.1);
    }

    @Override
    public void taken(Hit hit) {
        if (hit.kind() == Hit.Kind.ZONE || ctx.now() % 3 != 0) return;
        // feet dug in: grit kicked up round them
        Location at = ctx.player().getLocation().add(0, 0.1, 0);
        debris(at, groundOf(at), 6, 0.35);
        Palette pal = ctx.spec().palette();
        Vfx.ring(new VfxWorld(ctx), VfxWorld.v(at), V.UP, 0.8, 10, pal.core(), pal.edge(), 0.8f, 0);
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
        Sink fx = VfxWorld.active(ctx);
        Palette pal = ctx.spec().palette();
        Fx.sound(start, Sound.ITEM_MACE_SMASH_GROUND, 1f, 0.7f);
        Fx.sound(start, Sound.ENTITY_IRON_GOLEM_ATTACK, 1f, 0.5f);
        Fx.sound(start, "earth.punch", 1.3f, 0.8f);
        V feet = VfxWorld.v(start), along = VfxWorld.v(dir);
        punchFx(fx, pal, feet, along);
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
                    if (last[0] != null) fx.crumbs(VfxWorld.v(last[0]).add(along, 1).up(0.3), 10, 0.3, pal.edge());
                    last[0] = null;
                    return;
                }
                last[0] = ground;
                spike(ground, i);
                riseFx(fx, pal, VfxWorld.v(ground), along, i);
                for (LivingEntity t : ctx.enemiesIn(Shape.circle(half + 0.35), ground)) {
                    if (!hit.add(t.getUniqueId())) continue;
                    ctx.damage(t, p.num("rise_damage"), Hit.Kind.ACTIVE);
                    ctx.knockUp(t, p.num("rise_lift"), p.ticks("rise_knockup"));
                    Fx.sound(t.getLocation(), Sound.ENTITY_PLAYER_ATTACK_KNOCKBACK, 1f, 0.6f);
                    Vfx.strike(fx, VfxWorld.v(Ctx.middle(t)), VfxWorld.v(ground).up(-0.5), pal, 1);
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
    }

    // ------------------------------------------------------------------------------------------
    // ultimate 지진
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        Location c = me.getLocation();
        double r = p.num("quake_radius");
        Fx.sound(c, Sound.ENTITY_RAVAGER_ROAR, 0.8f, 0.5f);
        Fx.sound(c, "earth.charge", 1.8f, 1.2f);
        // at once: the first heave locks everyone in the ground, the second throws them out of it
        quake(c, r, 0, false);
        ctx.later(p.ticks("quake_interval"), () -> quake(c, r, 1, true));
        return Result.ok();
    }

    private void quake(Location c, double r, int n, boolean last) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        Fx.sound(c, "earth.quake", 2f, 1f - n * 0.06f);
        Fx.sound(c, Sound.ENTITY_GENERIC_EXPLODE, 1.2f, 0.45f + n * 0.05f);
        Fx.sound(c, Sound.BLOCK_DEEPSLATE_BREAK, 1.6f, 0.5f);
        Fx.sound(c, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 1.2f, 0.6f);
        if (last) Fx.sound(c, Sound.ENTITY_WARDEN_SONIC_BOOM, 0.6f, 0.5f);
        Fx.shakeAround(c, r + 6, ctx.others());
        Sink fx = VfxWorld.ult(ctx);
        Palette pal = ctx.spec().palette();
        quakeFx(fx, pal, VfxWorld.v(c), r, last);
        // chunks of the ground jump and fall back
        for (int k = 0; k < (last ? 12 : 8); k++) {
            double a = rnd.nextDouble(Math.PI * 2), d = 1 + rnd.nextDouble(r - 1);
            Location at = ctx.standAt(c.clone().add(Math.cos(a) * d, 0, Math.sin(a) * d));
            if (at != null) chunk(at);
        }
        java.util.List<LivingEntity> caught = ctx.enemiesIn(Shape.circle(r), c);
        for (LivingEntity t : caught) {
            debris(t.getLocation().add(0, 0.2, 0), groundOf(t.getLocation()), 14, 0.4);
            if (last) fx.later(1, () -> Vfx.strike(fx, VfxWorld.v(Ctx.middle(t)), VfxWorld.v(t.getLocation()).up(-0.6), pal, 1.6));
            if (t instanceof Player tp) tp.playSound(tp, Sound.BLOCK_DEEPSLATE_BREAK, 1f, 0.5f);
            if (!last) {
                // the ground closes on their feet: a rock prison for a moment
                ctx.damage(t, p.num("quake_damage"), Hit.Kind.ULTIMATE);
                ctx.root(t, p.ticks("quake_root"));
                continue;
            }
            ctx.damage(t, p.num("quake_final"), Hit.Kind.ULTIMATE);
            ctx.slow(t, p.ticks("quake_slow_seconds"), p.num("quake_slow") / 100.0);
            ctx.knockUp(t, 0.6, 8);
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
    // the look (pure: drawn into the world, or recorded by the preview)
    // ------------------------------------------------------------------------------------------

    /** 뿌리내림: grit settling round the feet, drawn in to them (a cue that they are rooted, not a decal). */
    static void rootedFx(Sink s, Palette p, V feet, double phase) {
        for (int i = 0; i < 4; i++) {
            double a = phase + i * Math.PI / 2;
            V d = new V(Math.cos(a), 0, Math.sin(a));
            s.trail(feet.add(d, 0.6).up(0.55), feet.add(d, 0.4).up(0.05), i % 2 == 0 ? p.body() : p.edge(), 7);
        }
        s.crumbs(feet.up(0.05), 2, 0.3, p.edge());
    }

    /** The fist into the ground: an amber flash, a shock along the floor, the fissure opening ahead. */
    static void punchFx(Sink s, Palette p, V feet, V dir) {
        V dent = feet.add(dir, 0.9);
        s.spawn(Vfx.Kind.FLASH, dent.up(0.3), 1, 0, 0, p.core());
        Vfx.shockwave(s, dent, p, 2.4, 5);
        s.spawn(Vfx.Kind.DUST_PLUME, dent.up(0.2), 6, 0.4, 0.05, 0);
        for (int i = 0; i < 8; i++) s.trail(dent.up(0.1), dent.add(dir, 1.2 + i * 0.5).up(0.08), i % 2 == 0 ? p.core() : p.body(), 3 + i / 2);
    }

    /** One spike breaking the floor: grit and amber sparks thrown up, the split glowing at its foot a moment. */
    static void riseFx(Sink s, Palette p, V ground, V dir, int i) {
        s.crumbs(ground.up(0.15), 8, 0.4, p.edge());
        s.spawn(Vfx.Kind.DUST_PLUME, ground.up(0.2), 2, 0.3, 0.04, 0);
        for (int k = 0; k < 6; k++) {
            V d = V.random().flat().mul(0.45);
            s.trail(ground.add(d).up(0.2), ground.add(d, 1.6).up(1.2 + 0.25 * (k % 3) + (i % 3) * 0.2), k % 3 == 0 ? p.core() : p.body(), 4 + k % 3);
        }
        V side = new V(-dir.z(), 0, dir.x());
        for (int k = -1; k <= 1; k++) s.dust(ground.add(dir, -0.5).add(side, 0.3 * k).up(0.05), p.core(), p.edge(), 1.3f);
    }

    /** A heave of the quake: the floor's wave rolling out to the edge, the middle cracking open (the second throws stone up). */
    static void quakeFx(Sink s, Palette p, V c, double r, boolean last) {
        Vfx.shockwave(s, c, p, r, 8);
        s.spawn(Vfx.Kind.FLASH, c.up(0.4), 1, 0, 0, p.core());
        s.crumbs(c.up(0.1), 16, r * 0.25, p.edge());
        if (!last) return;
        s.later(2, () -> {
            for (int k = 0; k < 14; k++) {
                V d = V.random().flat().norm();
                V from = c.add(d, r * (0.25 + 0.06 * k)).up(0.1);
                s.trail(from, from.up(1.8 + (k % 4) * 0.5).add(d, 0.4), k % 3 == 0 ? p.core() : p.body(), 5);
            }
            s.spawn(Vfx.Kind.DUST_PLUME, c.up(0.3), 10, r * 0.35, 0.06, 0);
        });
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
