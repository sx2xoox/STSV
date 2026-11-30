package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Blocking;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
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
 * Colour language: shield blue, white light, steel.
 */
public final class Guardian extends Ability implements Blocking {

    private static final int BLUE = 0x5C9DED, LIGHT = 0xE8F3FF, STEEL = 0x8E9AAB;

    /** The tower shield: its parts and where each sits on the back (display space: +z ahead, y up from the feet). */
    private final List<BlockDisplay> shield = new ArrayList<>();
    private final List<BlockDisplay> bubble = new ArrayList<>();
    private long steelUntil = Long.MIN_VALUE;
    private double absorb;
    private long absorbUntil, swallowedAt = Long.MIN_VALUE;
    private UUID swallowedFrom;
    private boolean braced;
    private final FxLayersC.Sky sky = new FxLayersC.Sky();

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
        } else if (steelUntil != Long.MIN_VALUE && now % 4 == 0) Fx.dust(me.getLocation().add(0, 1.2, 0), LIGHT, 1f, 2, 0.4);
        if (!bubble.isEmpty()) {
            if (now >= absorbUntil || absorb <= 0) pop(absorb > 0);
            else {
                Location mid = flat(me.getLocation().add(0, 0.95, 0), 0);
                for (BlockDisplay b : bubble) if (b.isValid()) b.teleport(mid);
                if (now % 4 == 0) Fx.ring(me.getLocation().add(0, 0.1 + (now / 4 % 5) * 0.4, 0), 1.15, 14, now % 8 == 0 ? BLUE : LIGHT, 0.8f);
                if (now % 5 == 0) {
                    // a facet catching the light somewhere on the barrier
                    java.util.concurrent.ThreadLocalRandom r = java.util.concurrent.ThreadLocalRandom.current();
                    double a = r.nextDouble(Math.PI * 2), y = r.nextDouble(-0.8, 0.8);
                    Fx.particle(mid.clone().add(Math.cos(a) * 1.05 * Math.sqrt(1 - y * y), y * 1.05, Math.sin(a) * 1.05 * Math.sqrt(1 - y * y)),
                            Particle.END_ROD, 1, 0, 0);
                }
            }
        }
        boolean low = me.getHealth() < maxHealth(me) * p.num("brace_health") / 100.0;
        if (low != braced) {
            braced = low;
            // braced: the tower shield on the back lights up blue-white (everyone sees it), off again when it ends
            for (BlockDisplay b : shield) if (b.isValid()) b.setBrightness(low || steelUntil != Long.MIN_VALUE ? new Display.Brightness(15, 15) : null);
            if (low) {
                ctx.flash("<#5c9ded>버팀");
                Fx.sound(me.getLocation(), Sound.ITEM_ARMOR_EQUIP_IRON, 1f, 0.6f);
                Fx.sound(me.getLocation(), "guardian.ward", 0.8f, 0.7f);
                Fx.ring(me.getLocation().add(0, 0.1, 0), 1.1, 18, BLUE, 1.2f);
                FxLayersC.decal(ctx, me.getLocation(), "ability_fx_ward", Material.BLUE_STAINED_GLASS, 3.2f, me.getLocation().getYaw(), 3, 8, 8);
                FxLayersC.helix(me.getLocation(), 0.7, 2, 1, 12, 2, BLUE, LIGHT, 0.7f, 0);
            }
        }
        if (braced && now % 10 == 0) Fx.dust(me.getLocation().add(0, 1, 0), BLUE, 0.9f, 2, 0.35);
        if (braced && now % 3 == 0) {
            // a slow blue ward turning round the waist while braced
            double a = now * 0.12;
            for (int k = 0; k < 3; k++) FxLayersC.fade(FxLayersC.around(me.getLocation(), 0.75, a + k * Math.PI * 2 / 3, 0.9), BLUE, STEEL, 0.6f, 1, 0);
        }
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
        Fx.slash(me, STEEL, 2.2, false);
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.5f, 0.55f);
        Fx.soundVaried(me.getLocation(), Sound.ITEM_MACE_SMASH_AIR, 0.35f, 0.8f);
        // the mace's heavy arc: steel turning to blue as it falls, a glint where it ends
        ctx.later(1, () -> {
            if (me.isValid()) Fx.slash(me, BLUE, 2.0, false);
        });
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
            Fx.dust(at, LIGHT, 1.4f, 10, 0.6);
            // where the blow met the barrier: a flash on its skin facing the attacker, a ring rippling out from it
            if (hit.by() != null) {
                org.bukkit.util.Vector d = Ctx.middle(hit.by()).toVector().subtract(at.toVector());
                if (d.lengthSquared() > 1e-6) {
                    Location skin = at.clone().add(d.normalize().multiply(1.05));
                    Fx.particle(skin, Particle.FLASH, 1, 0, 0, LIGHT);
                    FxLayersC.fade(skin, LIGHT, BLUE, 0.9f, 8, 0.2);
                }
            }
            for (BlockDisplay b : bubble) {
                float s = b.getTransformation().getScale().x;
                sized(b, s * 1.2f, 1);
                ctx.later(2, () -> sized(b, s, 3));
            }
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
        raise(p.num("barrier_amount"), p.ticks("barrier_seconds"));
        return Result.ok();
    }

    /** The faceted barrier round them, swallowing amount of damage for ticks. */
    private void raise(double amount, int ticks) {
        Player me = ctx.player();
        pop(false);
        absorb = amount;
        absorbUntil = ctx.now() + ticks;
        Location mid = flat(me.getLocation().add(0, 0.95, 0), 0);
        for (int i = 0; i < 2; i++) {
            BlockDisplay b = ctx.block(mid, (i == 0 ? Material.LIGHT_BLUE_STAINED_GLASS : Material.WHITE_STAINED_GLASS).createBlockData(), 0.01f, true);
            b.setTeleportDuration(1);
            Quaternionf q = i == 0 ? new Quaternionf() : new Quaternionf().rotateY((float) Math.PI / 4).rotateX((float) Math.PI / 4);
            b.setTransformation(new Transformation(new Vector3f(), q, new Vector3f(0.01f), new Quaternionf()));
            bubble.add(b);
            float s = i == 0 ? 2.1f : 1.7f;
            ctx.later(1, () -> sized(b, s, 4));
        }
        Fx.sound(me.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 1f, 1.4f);
        Fx.sound(me.getLocation(), Sound.ITEM_ARMOR_EQUIP_IRON, 1f, 0.8f);
        Fx.sound(me.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.8f, 1.2f);
        Fx.sound(me.getLocation(), "guardian.ward", 1.2f, 1f);
        Fx.burst(mid, BLUE, 16, 0.06);
        // raised: the ward sigil spreads under their feet, a shell of light closes round them, a helix winds up
        FxLayersC.decal(ctx, me.getLocation(), "ability_fx_ward", Material.BLUE_STAINED_GLASS, 3.6f, me.getLocation().getYaw(), 4, 14, 8);
        FxLayersC.sphere(mid, 1.3, 30, LIGHT, BLUE, 0.7f);
        FxLayersC.helix(me.getLocation(), 0.9, 2.1, 1.5, 14, 2, BLUE, LIGHT, 0.7f, 0);
    }

    /** A cube display to side s about its own middle (whatever its turn), over ticks. */
    private static void sized(BlockDisplay b, float s, int ticks) {
        if (!b.isValid()) return;
        Quaternionf q = b.getTransformation().getLeftRotation();
        Fx.grow(b, new Quaternionf(q).transform(new Vector3f(-s / 2)), s, ticks);
    }

    /** The barrier goes: shattered (spent) or fading (its time is up). */
    private void pop(boolean timeUp) {
        if (bubble.isEmpty()) return;
        Location at = ctx.player().getLocation().add(0, 1, 0);
        if (timeUp) {
            Fx.sound(at, Sound.BLOCK_BEACON_DEACTIVATE, 0.8f, 1.5f);
            for (BlockDisplay b : bubble) Fx.grow(b, new Vector3f(), 0.01f, 5);
            List<BlockDisplay> old = new ArrayList<>(bubble);
            ctx.later(6, () -> old.forEach(b -> {
                if (b.isValid()) b.remove();
            }));
        } else {
            Fx.sound(at, Sound.BLOCK_GLASS_BREAK, 1.2f, 0.8f);
            Fx.sound(at, Sound.ITEM_SHIELD_BREAK, 1f, 1f);
            Fx.sound(at, "guardian.shatter", 1.2f, 1f);
            Fx.dust(at, BLUE, 1.5f, 20, 0.8);
            Fx.dust(at, LIGHT, 1f, 14, 0.9);
            // spent: a flash, shards of the barrier thrown off and falling, a shell of blue bursting outward
            Fx.particle(at, Particle.FLASH, 1, 0, 0, LIGHT);
            FxLayersC.chunks(ctx, at.clone().add(0, -0.3, 0), Material.LIGHT_BLUE_STAINED_GLASS.createBlockData(), 4, 1.0, 0.25f);
            FxLayersC.sphere(at, 1.6, 30, LIGHT, BLUE, 0.9f);
            FxLayersC.wave(ctx, ctx.player().getLocation().add(0, 0.1, 0), 0.5, 2.4, 4, BLUE, STEEL, 1f);
            for (BlockDisplay b : bubble) if (b.isValid()) b.remove();
        }
        bubble.clear();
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
        // the shield swung round and slammed down: everyone close is hurt and thrown back
        for (LivingEntity t : ctx.enemiesNear(c.clone().add(0, 1, 0), r)) {
            ctx.damage(t, p.num("steel_damage"), Hit.Kind.ULTIMATE);
            Fx.hitStop(ctx, t, 2, ToolsB.away(c, t.getLocation()).multiply(1.2).setY(0.45));
            if (t instanceof Player tp) Fx.shake(tp);
        }
        Fx.shakeAround(c, r + 2, ctx.others());
        // two layers: a wave of light out over the ground, and the barrier closing round them (its own facets)
        FxLayersC.wave(ctx, c.clone().add(0, 0.12, 0), 0.5, r, 5, LIGHT, BLUE, 1.3f);
        raise(p.num("steel_absorb"), ticks);
        // steeled: everything that lands is smaller while it lasts, and the shield on the back burns blue-white
        steelUntil = ctx.now() + ticks;
        for (BlockDisplay b : shield) if (b.isValid()) b.setBrightness(new Display.Brightness(15, 15));
        ctx.flash("<#5c9ded>철벽");
        return Result.ok();
    }

    @Override
    public void end() {
        bubble.clear();
        shield.clear();
        steelUntil = Long.MIN_VALUE;
        sky.clear();
    }
}
