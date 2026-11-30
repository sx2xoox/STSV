package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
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
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.util.Vector;

import dev.stsv.core.minigame.ability.kit.stage.Limits;
import dev.stsv.core.minigame.ability.kit.stage.Place;
import dev.stsv.core.minigame.ability.kit.stage.Sprite;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Cast;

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
 * Colour language: earth brown, stone grey, an amber glow from the cracks. The skills are drawn with the stage (display
 * sprites: {@link EarthLooks}); particles are only the floor's grit.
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
        ctx.cast(Limits.Tier.BASIC).play(Place.at(VfxWorld.v(feet)), EarthLooks.rooted(ctx.spec().palette()));
    }

    @Override
    public void taken(Hit hit) {
        if (hit.kind() == Hit.Kind.ZONE || ctx.now() % 3 != 0) return;
        // feet dug in: grit kicked up round them
        Location at = ctx.player().getLocation().add(0, 0.1, 0);
        debris(at, groundOf(at), 6, 0.35);
        ctx.cast(Limits.Tier.BASIC).play(Place.at(VfxWorld.v(at).up(-0.1)), EarthLooks.dug(ctx.spec().palette(), ctx.now()));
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
        Cast cast = ctx.cast(Limits.Tier.ACTIVE);
        Palette pal = ctx.spec().palette();
        Fx.sound(start, Sound.ITEM_MACE_SMASH_GROUND, 1f, 0.7f);
        Fx.sound(start, Sound.ENTITY_IRON_GOLEM_ATTACK, 1f, 0.5f);
        Fx.sound(start, "earth.punch", 1.3f, 0.8f);
        V feet = VfxWorld.v(start), along = VfxWorld.v(dir);
        cast.play(Place.facing(feet, along), EarthLooks.punch(pal));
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
                    if (last[0] != null) debris(last[0].clone().add(dir).add(0, 0.3, 0), groundOf(last[0]), 10, 0.3);
                    last[0] = null;
                    return;
                }
                last[0] = ground;
                spike(ground, i);
                cast.play(Place.facing(VfxWorld.v(ground), along), EarthLooks.spike(pal, groundOf(ground), i, ctx.now() * 31 + i));
                for (LivingEntity t : ctx.enemiesIn(Shape.circle(half + 0.35), ground)) {
                    if (!hit.add(t.getUniqueId())) continue;
                    ctx.damage(t, p.num("rise_damage"), Hit.Kind.ACTIVE);
                    ctx.knockUp(t, p.num("rise_lift"), p.ticks("rise_knockup"));
                    Fx.sound(t.getLocation(), Sound.ENTITY_PLAYER_ATTACK_KNOCKBACK, 1f, 0.6f);
                    cast.play(Place.at(VfxWorld.v(Ctx.middle(t))), StageKitB.impact(pal, new V(0, 0, 0), 1.7));
                    if (t instanceof Player tp) Fx.shake(tp);
                }
            });
        }
        return Result.ok();
    }

    /** One spike of the line breaking out (its look: {@link EarthLooks#spike}): the crack of stone, grit of the floor's own block. */
    private void spike(Location at, int i) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        Fx.sound(at, Sound.BLOCK_STONE_BREAK, 0.9f, 0.6f + r.nextFloat() * 0.3f);
        if (i % 2 == 0) Fx.sound(at, Sound.BLOCK_ROOTED_DIRT_BREAK, 0.8f, 0.7f);
        if (i % 2 == 0) Fx.sound(at, "earth.rise", 0.9f, 0.9f + r.nextFloat() * 0.25f);
        debris(at.clone().add(0, 0.3, 0), groundOf(at), 8, 0.35);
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
        Fx.sound(c, "earth.quake", 2f, 1f - n * 0.06f);
        Fx.sound(c, Sound.ENTITY_GENERIC_EXPLODE, 1.2f, 0.45f + n * 0.05f);
        Fx.sound(c, Sound.BLOCK_DEEPSLATE_BREAK, 1.6f, 0.5f);
        Fx.sound(c, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 1.2f, 0.6f);
        if (last) Fx.sound(c, Sound.ENTITY_WARDEN_SONIC_BOOM, 0.6f, 0.5f);
        Fx.shakeAround(c, r + 6, ctx.others());
        // each heave has its own budget: the wave, the cracks, the ground's own blocks jumping (the last: stone thrown up in a ring)
        Cast cast = ctx.cast(Limits.Tier.ULTIMATE);
        Palette pal = ctx.spec().palette();
        cast.play(Place.at(VfxWorld.v(c)), EarthLooks.quake(pal, r, last, groundOf(c), ctx.now()));
        java.util.List<LivingEntity> caught = ctx.enemiesIn(Shape.circle(r), c);
        for (LivingEntity t : caught) {
            debris(t.getLocation().add(0, 0.2, 0), groundOf(t.getLocation()), 14, 0.4);
            if (last) cast.play(Place.at(VfxWorld.v(Ctx.middle(t))), Sprite.delayed(StageKitB.impact(pal, new V(0, 0, 0), 2.0), 1));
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

    private static void debris(Location at, Material m, int n, double spread) {
        at.getWorld().spawnParticle(Particle.BLOCK, at, n, spread, spread * 0.6, spread, 0.1, m.createBlockData());
    }
}
