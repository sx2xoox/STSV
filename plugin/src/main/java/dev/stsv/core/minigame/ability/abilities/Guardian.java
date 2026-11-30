package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Blocking;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.VfxWorld;
import dev.stsv.core.minigame.ability.kit.stage.Limits;
import dev.stsv.core.minigame.ability.kit.stage.Looks;
import dev.stsv.core.minigame.ability.kit.stage.Place;
import dev.stsv.core.minigame.ability.kit.stage.Sprite;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Cast;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Run;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 수호자 (guardian): a spiked mace in hand, a tower shield on the back; hard to put down.
 * <ul>
 *   <li>passive 버팀: below a share of their health every hit on them is smaller (a clang, a blue flash)</li>
 *   <li>active 보호막: a faceted blue barrier round them for a few seconds swallows the next few points of damage,
 *       pulsing at each blow, shattering when spent</li>
 *   <li>ultimate 철벽: at once the shield slams down round them, hurting and throwing back everyone close; then for a
 *       few seconds a barrier swallows damage and every hit that gets through is smaller</li>
 * </ul>
 * Colour language: shield blue, white light, steel. The skills are drawn with the stage (display sprites:
 * {@link GuardianLooks}); the tower shield on the back is the only thing built of block displays.
 */
public final class Guardian extends Ability implements Blocking {

    private static final int BLUE = 0x5C9DED, LIGHT = 0xE8F3FF, STEEL = 0x8E9AAB;

    /** The tower shield: its parts and where each sits on the back (display space: +z ahead, y up from the feet). */
    private final List<BlockDisplay> shield = new ArrayList<>();
    /** The barrier's sprites (riding on the guardian), while one is up. */
    private Run bubble;
    private long steelUntil = Long.MIN_VALUE;
    private double absorb;
    private long absorbUntil, swallowedAt = Long.MIN_VALUE;
    private UUID swallowedFrom;
    private boolean braced;

    @Override
    public void start() {
        Location at = ctx.player().getLocation();
        part(at, Material.IRON_BLOCK, -0.48f, 0.5f, -0.34f, 0.96f, 1.3f, 0.06f);
        part(at, Material.BLUE_CONCRETE, -0.43f, 0.55f, -0.4f, 0.86f, 1.2f, 0.07f);
        part(at, Material.WHITE_CONCRETE, -0.07f, 0.68f, -0.42f, 0.14f, 0.94f, 0.03f);
        part(at, Material.WHITE_CONCRETE, -0.3f, 1.2f, -0.42f, 0.6f, 0.14f, 0.03f);
        part(at, Material.GOLD_BLOCK, -0.11f, 1.16f, -0.46f, 0.22f, 0.22f, 0.05f);
    }

    private void part(Location at, Material m, float x, float y, float z, float w, float h, float d) {
        BlockDisplay b = ctx.block(flat(at, 0), m.createBlockData(), 1f, false);
        b.setTeleportDuration(2);
        b.setTransformation(new Transformation(new Vector3f(x, y, z), new Quaternionf(), new Vector3f(w, h, d), new Quaternionf()));
        shield.add(b);
    }

    private static Location flat(Location at, float yaw) {
        Location l = at.clone();
        l.setYaw(yaw);
        l.setPitch(0);
        return l;
    }

    @Override
    public void tick(long now) {
        Player me = ctx.player();
        Location back = flat(me.getLocation(), me.getBodyYaw());
        for (BlockDisplay b : shield) if (b.isValid()) b.teleport(back);
        if (steelUntil != Long.MIN_VALUE && now >= steelUntil) {
            steelUntil = Long.MIN_VALUE;
            if (!braced) for (BlockDisplay b : shield) if (b.isValid()) b.setBrightness(null);
            Fx.sound(me.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.8f, 1.3f);
        }
        Palette pal = ctx.spec().palette();
        if (bubble != null && (now >= absorbUntil || absorb <= 0)) pop(absorb > 0);
        boolean low = me.getHealth() < maxHealth(me) * p.num("brace_health") / 100.0;
        if (low != braced) {
            braced = low;
            // braced: the tower shield on the back lights up blue-white (everyone sees it), off again when it ends
            for (BlockDisplay b : shield) if (b.isValid()) b.setBrightness(low || steelUntil != Long.MIN_VALUE ? new Display.Brightness(15, 15) : null);
            if (low) {
                ctx.flash("<#5c9ded>버팀");
                Fx.sound(me.getLocation(), Sound.ITEM_ARMOR_EQUIP_IRON, 1f, 0.6f);
                Fx.sound(me.getLocation(), "guardian.ward", 0.8f, 0.7f);
                Cast c = ctx.cast(Limits.Tier.ACTIVE);
                c.play(Place.at(VfxWorld.v(me.getLocation())), GuardianLooks.braced(pal));
                c.follow(() -> me.isValid() ? Place.at(VfxWorld.v(me.getLocation())) : null, Looks.aura(pal, 0.9, 14));
            }
        }
        // a slow blue ward turning round the waist while braced (or steeled): one sprite, renewed every two seconds
        if ((braced || steelUntil != Long.MIN_VALUE) && now % 40 == 0)
            ctx.cast(Limits.Tier.BASIC).follow(() -> me.isValid() && (braced || steelUntil != Long.MIN_VALUE) ? Place.at(VfxWorld.v(me.getLocation())) : null,
                    GuardianLooks.ward(pal, 40));
    }

    private static double maxHealth(LivingEntity e) {
        AttributeInstance a = e.getAttribute(Attribute.MAX_HEALTH);
        return a == null ? 20 : a.getValue();
    }

    // ------------------------------------------------------------------------------------------
    // the mace
    // ------------------------------------------------------------------------------------------

    @Override
    public void swing() {
        Player me = ctx.player();
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.5f, 0.55f);
        Fx.soundVaried(me.getLocation(), Sound.ITEM_MACE_SMASH_AIR, 0.35f, 0.8f);
        Location end = me.getEyeLocation().add(me.getEyeLocation().getDirection().multiply(2.0)).add(0, -0.6, 0);
        ctx.later(2, () -> FxLayersC.fade(end, LIGHT, STEEL, 0.6f, 3, 0.2));
    }

    @Override
    public void dealt(Hit hit) {
        if (!hit.basic()) return;
        LivingEntity v = hit.victim();
        Location at = Ctx.middle(v);
        Fx.sound(at, Sound.BLOCK_ANVIL_PLACE, 0.45f, 1.5f);
        Fx.sound(at, Sound.ENTITY_PLAYER_ATTACK_STRONG, 0.8f, 0.7f);
        Fx.sound(at, "guardian.clang", 0.9f, 1f);
        // flash, sparks off the steel, a blue ring knocked out round the body, steel filings falling after
        Fx.particle(at, Particle.FLASH, 1, 0, 0, LIGHT);
        Fx.particle(at, Particle.ELECTRIC_SPARK, 10, 0.25, 0.25);
        Fx.particle(at, Particle.CRIT, 8, 0.25, 0.2);
        Fx.dust(at, BLUE, 1.2f, 4, 0.25);
        FxLayersC.wave(ctx, at, 0.3, 1.2, 3, BLUE, LIGHT, 0.8f);
        ctx.later(3, () -> FxLayersC.fade(at.clone().add(0, -0.2, 0), LIGHT, STEEL, 0.6f, 5, 0.35));
        if (v instanceof Player tp) Fx.shake(tp);
    }

    // ------------------------------------------------------------------------------------------
    // what reaches them: 버팀, the barrier, the sanctuary
    // ------------------------------------------------------------------------------------------

    @Override
    public void beforeTake(Hit hit) {
        if (hit.kind() == Hit.Kind.ZONE) return;
        Player me = ctx.player();
        if (braced) hit.multiply(1 - p.num("brace_reduction") / 100.0);
        if (steelUntil != Long.MIN_VALUE && ctx.now() < steelUntil) hit.multiply(1 - p.num("steel_resist") / 100.0);
        if (absorb > 0 && ctx.now() < absorbUntil && hit.amount() > 0) {
            double took = Math.min(absorb, hit.amount());
            absorb -= took;
            hit.amount(hit.amount() - took);
            if (hit.amount() <= 0) {
                swallowedAt = ctx.now();
                swallowedFrom = hit.by() == null ? null : hit.by().getUniqueId();
            }
            Location at = me.getLocation().add(0, 1, 0);
            Fx.sound(at, Sound.ITEM_SHIELD_BLOCK, 1f, 0.9f);
            Fx.sound(at, Sound.BLOCK_AMETHYST_BLOCK_HIT, 1f, 0.7f);
            Fx.sound(at, "guardian.clang", 0.7f, 1.4f);
            // where the blow met the barrier: a star on its skin facing the attacker, rings rippling out from it, the shell flaring
            V mid = VfxWorld.v(at), from = hit.by() == null ? mid.add(VfxWorld.v(me.getLocation().getDirection())) : VfxWorld.v(Ctx.middle(hit.by()));
            ctx.cast(Limits.Tier.BASIC).play(Place.look(mid, from.sub(mid)), GuardianLooks.blocked(ctx.spec().palette()));
        }
    }

    @Override
    public void taken(Hit hit) {
        if (braced && hit.kind() != Hit.Kind.ZONE) {
            Location at = Ctx.middle(ctx.player());
            Fx.sound(at, Sound.ITEM_SHIELD_BLOCK, 0.6f, 0.6f);
            Fx.particle(at, Particle.FLASH, 1, 0, 0, BLUE);
        }
    }

    @Override
    public boolean blocked(LivingEntity by, long tick) {
        return tick == swallowedAt && by != null && by.getUniqueId().equals(swallowedFrom);
    }

    // ------------------------------------------------------------------------------------------
    // active 보호막
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        raise(p.num("barrier_amount"), p.ticks("barrier_seconds"), ctx.cast(Limits.Tier.ACTIVE));
        return Result.ok();
    }

    /** The faceted barrier round them, swallowing amount of damage for ticks. */
    private void raise(double amount, int ticks, Cast fx) {
        Player me = ctx.player();
        pop(false);
        absorb = amount;
        absorbUntil = ctx.now() + ticks;
        Palette pal = ctx.spec().palette();
        bubble = fx.follow(() -> me.isValid() ? Place.at(VfxWorld.v(me.getLocation())) : null, GuardianLooks.barrier(pal, ticks + 4));
        Fx.sound(me.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 1f, 1.4f);
        Fx.sound(me.getLocation(), Sound.ITEM_ARMOR_EQUIP_IRON, 1f, 0.8f);
        Fx.sound(me.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.8f, 1.2f);
        Fx.sound(me.getLocation(), "guardian.ward", 1.2f, 1f);
        fx.play(Place.at(VfxWorld.v(me.getLocation())), GuardianLooks.raise(pal));
    }

    /** The barrier goes: shattered (spent) or fading (its time is up). */
    private void pop(boolean timeUp) {
        if (bubble == null) return;
        Location at = ctx.player().getLocation().add(0, 1, 0);
        Cast fx = ctx.cast(Limits.Tier.ACTIVE);
        Palette pal = ctx.spec().palette();
        if (timeUp) {
            Fx.sound(at, Sound.BLOCK_BEACON_DEACTIVATE, 0.8f, 1.5f);
            bubble.fade(5);
            fx.play(Place.at(VfxWorld.v(at)), GuardianLooks.lapse(pal, ctx.now()));
        } else {
            Fx.sound(at, Sound.BLOCK_GLASS_BREAK, 1.2f, 0.8f);
            Fx.sound(at, Sound.ITEM_SHIELD_BREAK, 1f, 1f);
            Fx.sound(at, "guardian.shatter", 1.2f, 1f);
            // spent: a flash, shards of the barrier thrown off and falling, a ring of blue bursting outward
            bubble.stop();
            fx.play(Place.at(VfxWorld.v(at)), GuardianLooks.shatter(pal, ctx.now()));
        }
        bubble = null;
        absorb = 0;
    }

    // ------------------------------------------------------------------------------------------
    // ultimate 성역
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        Location c = me.getLocation();
        double r = p.num("steel_radius");
        int ticks = p.ticks("steel_seconds");
        Fx.sound(c, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 1.4f, 0.8f);
        Fx.sound(c, Sound.BLOCK_BELL_RESONATE, 1f, 1.4f);
        Fx.sound(c, "guardian.sanctum", 2f, 1f);
        Cast fx = ctx.cast(Limits.Tier.ULTIMATE);
        Palette pal = ctx.spec().palette();
        fx.play(Place.at(VfxWorld.v(c)), GuardianLooks.slam(pal, r, ctx.now()));
        // the shield swung round and slammed down: everyone close is hurt and thrown back
        for (LivingEntity t : ctx.enemiesNear(c.clone().add(0, 1, 0), r)) {
            ctx.damage(t, p.num("steel_damage"), Hit.Kind.ULTIMATE);
            fx.play(Place.at(VfxWorld.v(Ctx.middle(t))), Sprite.delayed(StageKitB.impact(pal, new V(0, 0, 0), 1.8), 1));
            Fx.hitStop(ctx, t, 2, ToolsB.away(c, t.getLocation()).multiply(1.2).setY(0.45));
            if (t instanceof Player tp) Fx.shake(tp);
        }
        Fx.shakeAround(c, r + 2, ctx.others());
        raise(p.num("steel_absorb"), ticks, fx);
        // steeled: everything that lands is smaller while it lasts, and the shield on the back burns blue-white
        steelUntil = ctx.now() + ticks;
        for (BlockDisplay b : shield) if (b.isValid()) b.setBrightness(new Display.Brightness(15, 15));
        ctx.flash("<#5c9ded>철벽");
        return Result.ok();
    }

    @Override
    public void end() {
        bubble = null;
        shield.clear();
        steelUntil = Long.MIN_VALUE;
    }
}
