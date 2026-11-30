package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Blocking;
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
        Sink s = new VfxWorld(ctx);
        Palette pal = ctx.spec().palette();
        if (!bubble.isEmpty()) {
            if (now >= absorbUntil || absorb <= 0) pop(absorb > 0);
            else {
                Location mid = flat(me.getLocation().add(0, 0.95, 0), 0);
                for (BlockDisplay b : bubble) if (b.isValid()) b.teleport(mid);
                barrierFx(s, pal, VfxWorld.v(mid), now);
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
                Vfx.pulse(s, VfxWorld.v(me.getLocation()).up(0.1), V.UP, pal, 1.5, 4);
                Vfx.aura(s, () -> me.isValid() ? VfxWorld.v(me.getLocation()) : null, pal, 1.9, 14);
            }
        }
        if ((braced || steelUntil != Long.MIN_VALUE) && now % 3 == 0) {
            // a slow blue ward turning round the waist while braced (or steeled)
            double a = now * 0.12;
            for (int k = 0; k < 3; k++)
                s.dust(VfxWorld.v(me.getLocation()).add(new V(Math.cos(a + k * 2.09) * 0.75, 0.9, Math.sin(a + k * 2.09) * 0.75)), pal.core(), pal.body(), 0.6f);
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
            // where the blow met the barrier: a flash on its skin facing the attacker, glints and a ring rippling out from it
            if (hit.by() != null) blockedFx(new VfxWorld(ctx), ctx.spec().palette(), VfxWorld.v(at), VfxWorld.v(Ctx.middle(hit.by())));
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
        raise(p.num("barrier_amount"), p.ticks("barrier_seconds"), VfxWorld.active(ctx));
        return Result.ok();
    }

    /** The faceted barrier round them, swallowing amount of damage for ticks. */
    private void raise(double amount, int ticks, Sink fx) {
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
        raiseFx(fx, ctx.spec().palette(), VfxWorld.v(me.getLocation()));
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
        Sink fx = new VfxWorld(ctx);
        Palette pal = ctx.spec().palette();
        if (timeUp) {
            Fx.sound(at, Sound.BLOCK_BEACON_DEACTIVATE, 0.8f, 1.5f);
            Vfx.sparkle(fx, VfxWorld.v(at), VfxWorld.v(at).up(3), pal, 1.1, 6);
            for (BlockDisplay b : bubble) Fx.grow(b, new Vector3f(), 0.01f, 5);
            List<BlockDisplay> old = new ArrayList<>(bubble);
            ctx.later(6, () -> old.forEach(b -> {
                if (b.isValid()) b.remove();
            }));
        } else {
            Fx.sound(at, Sound.BLOCK_GLASS_BREAK, 1.2f, 0.8f);
            Fx.sound(at, Sound.ITEM_SHIELD_BREAK, 1f, 1f);
            Fx.sound(at, "guardian.shatter", 1.2f, 1f);
            // spent: a flash, shards of the barrier thrown off and falling, a ring of blue bursting outward
            shatterFx(fx, pal, VfxWorld.v(at));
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
        Sink fx = VfxWorld.ult(ctx);
        Palette pal = ctx.spec().palette();
        slamFx(fx, pal, VfxWorld.v(c), r);
        // the shield swung round and slammed down: everyone close is hurt and thrown back
        for (LivingEntity t : ctx.enemiesNear(c.clone().add(0, 1, 0), r)) {
            ctx.damage(t, p.num("steel_damage"), Hit.Kind.ULTIMATE);
            fx.later(1, () -> Vfx.strike(fx, VfxWorld.v(Ctx.middle(t)), VfxWorld.v(c).up(1), pal, 1.5));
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
        bubble.clear();
        shield.clear();
        steelUntil = Long.MIN_VALUE;
    }

    // ------------------------------------------------------------------------------------------
    // the look (pure: drawn into the world, or recorded by the preview)
    // ------------------------------------------------------------------------------------------

    /** The barrier held: a band of light climbing its skin every 4 ticks, a facet glinting now and then. */
    static void barrierFx(Sink s, Palette p, V mid, long now) {
        if (now % 4 == 0) {
            double y = -0.9 + (now / 4 % 5) * 0.45, rr = Math.sqrt(Math.max(0.05, 1.3 - y * y));
            Vfx.ring(s, mid.up(y), V.UP, rr, 16, now % 8 == 0 ? p.core() : p.body(), p.edge(), 0.7f, now * 0.3);
        }
        if (now % 5 == 0) s.spawn(Vfx.Kind.END_ROD, mid.add(V.random(), 1.1), 1, 0, 0, 0);
    }

    /** A blow swallowed: glints on the skin facing the attacker, a ring rippling out from that spot. */
    static void blockedFx(Sink s, Palette p, V mid, V from) {
        V d = from.sub(mid).norm(), skin = mid.add(d, 1.1);
        s.spawn(Vfx.Kind.FLASH, skin, 1, 0, 0, p.core());
        Vfx.sparkle(s, skin, from, p, 0.35, 4);
        Vfx.ring(s, skin, d, 0.4, 12, p.core(), p.body(), 0.8f, 0);
        s.later(1, () -> Vfx.ring(s, skin.add(d, -0.05), d, 0.8, 16, p.body(), p.edge(), 0.6f, 0));
    }

    /** Raised: a faceted shell of light drawn round them top-down, a ring of air out from their feet. */
    static void raiseFx(Sink s, Palette p, V feet) {
        Vfx.dome(s, feet.up(0.95), p, 1.25, 8, true);
        s.later(3, () -> Vfx.pulse(s, feet.up(0.1), V.UP, p, 1.8, 4));
    }

    /** Spent: a flash and the shell's shards thrown out, falling as they go, a ring of blue racing out. */
    static void shatterFx(Sink s, Palette p, V mid) {
        s.spawn(Vfx.Kind.FLASH, mid, 1, 0, 0, p.core());
        for (int i = 0; i < 28; i++) {
            V d = Vfx.sphereDir(i, 28, 0.4), at = mid.add(d, 1.15);
            s.dust(at, p.core(), p.body(), 1.0f);
            s.trail(at, at.add(d, 1.4).up(-0.9 - (i % 3) * 0.3), i % 3 == 0 ? p.core() : p.body(), 7 + i % 4);
        }
        Vfx.pulse(s, mid.up(-0.8), V.UP, p, 2.6, 5);
    }

    /** 철벽: the shield driven into the floor: a column of light, then a wave of it rolling out to the edge. */
    static void slamFx(Sink s, Palette p, V c, double r) {
        Vfx.pillar(s, c, p, 0.7, 4.5, 3);
        s.later(1, () -> Vfx.shockwave(s, c, p, r + 0.5, 6));
    }
}
