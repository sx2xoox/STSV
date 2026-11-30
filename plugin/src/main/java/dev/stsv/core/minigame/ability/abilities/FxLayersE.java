package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Models;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;

/**
 * The bigger layered moments of roster E's abilities, drawn here so the ability classes keep to their rules: only the
 * look and sound of them (the damage, pushes and state stay in the ability). Each takes the ability's ctx and its
 * {@link ToolsE}, so everything is the owner's and cleaned up with them.
 */
final class FxLayersE {

    private FxLayersE() {}

    // 유성술사's colours (Meteor.java)
    private static final int M_PINK = 0xFF6F91, M_WHITE = 0xFFFFFF, M_NIGHT = 0x2B2D6E, M_BLUSH = 0xFFC2D1;
    // 불사조's colours (Phoenix.java)
    private static final int P_FLAME = 0xFF8A65, P_HEART = 0xFFE7A1, P_ASH = 0x4A4241;
    /** The sky 불사조 변신 brings for the players near (player time: a burning sunset). */
    private static final long PHOENIX_SUNSET = 12600;

    /**
     * 유성술사: a star's landing, in layers: a white flash and a real light, the boom; a rose shock-wave ring racing out
     * and chunks of the floor thrown up; a fountain of star sparks; then smoke and embers fading pink to night, and a
     * cracked, glowing crater left behind a couple of seconds.
     */
    static void meteorLanding(Ctx ctx, ToolsE fx, Location at, double r, boolean big) {
        Location mid = at.clone().add(0, 0.6, 0);
        // 1. the flash
        Fx.sound(at, "meteor.impact", big ? 2f : 1.5f, big ? 0.8f : 1f);
        Fx.sound(at, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1.4f, big ? 0.6f : 0.8f);
        Fx.sound(at, Sound.BLOCK_AMETHYST_BLOCK_BREAK, 1.2f, 0.6f);
        Fx.sound(at, Sound.ENTITY_GENERIC_EXPLODE, big ? 0.9f : 0.6f, 1.5f);
        Fx.particle(mid, Particle.FLASH, 1, 0, 0, M_PINK);
        Fx.particle(mid, Particle.EXPLOSION, 1, 0, 0);
        fx.light(mid, 15, big ? 10 : 6);
        Fx.dust(mid, M_PINK, 2f, big ? 26 : 16, r * 0.35);
        Fx.dust(mid, M_WHITE, 1.1f, 12, r * 0.4);
        // 2. the ring, the floor torn up
        fx.wave(at, "ability_fx_ring_rose", r * 1.15, big ? 8 : 6, M_PINK);
        Fx.shockwave(at, r, M_PINK);
        fx.debris(at, big ? 7 : 4, big ? 1.3 : 1, 22);
        Fx.shakeAround(at, r + (big ? 7 : 3), ctx.audience());
        // 3. the fountain of star sparks
        ctx.later(1, () -> {
            Fx.particle(mid, Particle.FIREWORK, big ? 24 : 12, 0.2, 0.28);
            Fx.particle(mid.clone().add(0, 0.5, 0), Particle.END_ROD, big ? 16 : 8, 0.25, 0.22);
            Fx.ring(at.clone().add(0, 0.2, 0), r * 0.55, 18, M_WHITE, 1f);
        });
        // 4. smoke and embers, pink fading to night
        ctx.later(3, () -> {
            Fx.particle(mid, Particle.LARGE_SMOKE, big ? 8 : 4, r * 0.25, 0.03);
            ToolsE.fade(mid, M_PINK, M_NIGHT, 1.8f, big ? 18 : 10, r * 0.35);
            Fx.dust(at.clone().add(0, 0.2, 0), M_NIGHT, 1.8f, 8, r * 0.3);
        });
        // 5. the crater: cracked and glowing, star-dust rising off it a couple of seconds
        fx.decal(at, "ability_fx_crater", Material.BLACK_CONCRETE, (float) (r * (big ? 1.5 : 1.2)), big ? 60 : 44);
        ctx.repeat(big ? 14 : 10, 4, (task, i) -> {
            Fx.dust(at.clone().add(0, 0.25, 0), i % 2 == 0 ? M_PINK : M_BLUSH, 1f, 3, r * 0.35);
            Fx.particle(at.clone().add(0, 0.3, 0), Particle.END_ROD, 1, r * 0.3, 0.01);
            if (i % 3 == 0) ToolsE.fade(at.clone().add(0, 0.5, 0), M_BLUSH, M_NIGHT, 0.9f, 2, r * 0.3);
        });
    }

    /** 유성술사: three marks, the star over their head swells white-hot and bursts (a supernova in miniature). */
    static void meteorStarburst(Ctx ctx, ToolsE fx, LivingEntity t) {
        Location at = Ctx.middle(t);
        Location head = t.getLocation().add(0, t.getHeight() + 0.6, 0);
        Fx.sound(at, Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 1f, 1.1f);
        Fx.sound(at, Sound.BLOCK_AMETHYST_BLOCK_BREAK, 1f, 0.8f);
        Fx.sound(at, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.8f, 1.4f);
        Fx.sound(at, "meteor.impact", 0.8f, 1.35f);
        Fx.particle(head, Particle.FLASH, 1, 0, 0, M_PINK);
        fx.light(head, 13, 5);
        // the star swells white-hot, then bursts: a ring of light round them, sparks raining off
        ItemDisplay nova = fx.model(head, "ability_fx_star", Material.PINK_STAINED_GLASS, 8);
        if (nova != null) {
            nova.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
            ctx.later(1, () -> Models.pose(nova, new Vector3f(), new Quaternionf(), 1.6f, 3));
            ctx.later(5, () -> Models.pose(nova, new Vector3f(), new Quaternionf().rotateZ(0.8f), 0.01f, 3));
        }
        Fx.dust(at, M_PINK, 1.6f, 18, 0.45);
        Fx.dust(at, M_WHITE, 1f, 10, 0.5);
        Fx.particle(at, Particle.FIREWORK, 14, 0.1, 0.2);
        Fx.ring(head, 0.9, 16, M_WHITE, 1f);
        ctx.repeat(4, 2, (task, i) -> {
            Fx.ring(at.clone().add(0, -0.3 + i * 0.2, 0), 0.6 + i * 0.45, 14 + i * 3, i % 2 == 0 ? M_PINK : M_BLUSH, 1.1f);
            ToolsE.fade(at.clone().add(0, 0.6, 0), M_BLUSH, M_NIGHT, 1f, 4, 0.5);
        });
    }

    /** 불사조: rising out of the ashes: a flash, a ring of fire, a spiralling pillar of it, feathers bursting free. */
    static void phoenixRise(Ctx ctx, ToolsE fx, Location at, double pushR) {
        Fx.sound(at, "phoenix.rebirth", 1.8f, 1f);
        Fx.sound(at, "phoenix.cry", 1.5f, 1.1f);
        Fx.sound(at, Sound.ITEM_TOTEM_USE, 0.9f, 1.2f);
        Fx.sound(at, Sound.ENTITY_BLAZE_SHOOT, 1.2f, 0.6f);
        Fx.sound(at, Sound.ITEM_FIRECHARGE_USE, 1.2f, 0.5f);
        Fx.particle(at.clone().add(0, 1, 0), Particle.FLASH, 1, 0, 0, P_FLAME);
        fx.light(at.clone().add(0, 1, 0), 15, 10);
        for (int k = 0; k < 6; k++) Fx.particle(at.clone().add(0, 0.4 * k, 0), Particle.FLAME, 10, 0.3, 0.05);
        Fx.dust(at.clone().add(0, 1.2, 0), P_HEART, 1.6f, 20, 0.6);
        Fx.shockwave(at, pushR, P_FLAME);
        fx.wave(at, "ability_fx_ring_flame", pushR + 0.5, 6, P_FLAME);
        fx.cue(fx.near(at, 16));
        // a pillar of fire spiralling up out of the ashes, feathers bursting free of it, sparks raining down after
        Location base = at.clone();
        ctx.repeat(8, 1, (task, i) -> ToolsE.helix(base, 1.0, 1 + i * 0.5, 12, i * 0.5, P_FLAME, P_HEART, 1.1f));
        fx.scatter(at.clone().add(0, 1.2, 0), "ability_fx_feather", Material.FEATHER, 8, 2.4, 0.9f, 1.4, 9);
        ctx.later(6, () -> {
            Fx.particle(base.clone().add(0, 4, 0), Particle.LAVA, 6, 0.6, 0);
            ToolsE.fade(base.clone().add(0, 2.5, 0), P_HEART, P_ASH, 1.4f, 14, 0.8);
        });
    }

    /** 불사조: one of the transformation's fireballs bursting on the ground. */
    static void phoenixBlast(Ctx ctx, ToolsE fx, Location g, double r) {
        Fx.sound(g, "phoenix.blast", 1.4f, 1f);
        Fx.sound(g, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.5f);
        Fx.sound(g, Sound.ITEM_FIRECHARGE_USE, 1f, 0.7f);
        Fx.particle(g.clone().add(0, 0.5, 0), Particle.FLASH, 1, 0, 0, P_FLAME);
        fx.light(g.clone().add(0, 0.8, 0), 14, 5);
        Fx.particle(g.clone().add(0, 0.4, 0), Particle.FLAME, 24, r * 0.3, 0.08);
        Fx.particle(g.clone().add(0, 0.4, 0), Particle.LAVA, 4, 0.3, 0);
        Fx.shockwave(g, r, P_FLAME);
        fx.wave(g, "ability_fx_ring_flame", r * 1.1, 5, P_FLAME);
        fx.debris(g, 2, 0.9, 18);
        fx.decal(g, "ability_fx_scorch", Material.BLACK_CONCRETE, (float) (r * 1.2), 40);
        // a column of fire licking up, then smoke and embers cooling to ash
        ctx.repeat(3, 1, (task, i) -> Fx.particle(g.clone().add(0, 0.6 + i * 0.6, 0), Particle.FLAME, 6, 0.25 - 0.06 * i, 0.03));
        ctx.later(4, () -> {
            Fx.particle(g.clone().add(0, 1, 0), Particle.LARGE_SMOKE, 4, r * 0.3, 0.03);
            ToolsE.fade(g.clone().add(0, 0.8, 0), P_FLAME, P_ASH, 1.4f, 8, r * 0.35);
        });
        ctx.repeat(6, 5, (task, i) -> Fx.particle(g.clone().add(0, 0.2, 0), Particle.SMALL_FLAME, 2, r * 0.4, 0.01));
        Fx.shakeAround(g, r + 2, ctx.audience());
    }

    /** 불사조 변신's take-off: the burst under them, the sunset for the players near, feathers and a pillar of fire. */
    static void phoenixTakeoff(Ctx ctx, ToolsE fx, Player me) {
        Location at = me.getLocation();
        Fx.sound(at, "phoenix.cry", 2f, 0.9f);
        Fx.sound(at, "phoenix.rebirth", 1.6f, 1.15f);
        Fx.sound(at, Sound.ENTITY_ENDER_DRAGON_FLAP, 1.6f, 0.8f);
        Fx.sound(at, Sound.ENTITY_BLAZE_SHOOT, 1.4f, 0.5f);
        Fx.sound(at, Sound.ITEM_TOTEM_USE, 0.6f, 1.6f);
        Fx.particle(at.clone().add(0, 1, 0), Particle.FLASH, 1, 0, 0, P_FLAME);
        fx.light(at.clone().add(0, 1, 0), 15, 8);
        Fx.shockwave(at, 4, P_FLAME);
        fx.wave(at, "ability_fx_ring_flame", 5, 8, P_FLAME);
        Location g = Models.ground(ctx, at, 2);
        if (g != null) {
            fx.debris(g, 4, 1.1, 20);
            fx.decal(g, "ability_fx_scorch", Material.BLACK_CONCRETE, 3f, 70);
        }
        for (int k = 0; k < 8; k++) Fx.particle(at.clone().add(0, 0.5 * k, 0), Particle.FLAME, 8, 0.4, 0.04);
        // the signature: the sky goes to a burning sunset for the players near, the card on their screens, feathers
        // of fire bursting off the caster as the great wings open
        List<Player> near = fx.near(at, 24);
        if (!near.contains(me)) near.add(me);
        fx.sky(near, PHOENIX_SUNSET, null, 50);
        fx.cue(near);
        fx.scatter(at.clone().add(0, 1.4, 0), "ability_fx_feather", Material.FEATHER, 6, 2.8, 1f, 1.8, 10);
        Location base = at.clone();
        ctx.repeat(10, 1, (task, i) -> ToolsE.helix(base, 1.4, 1.5 + i * 0.6, 14, i * 0.55, P_FLAME, P_HEART, 1.2f));
    }
}
