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
 *   <li>ultimate 성역: they plant the tower shield in the ground: a ring of light pillars for a few seconds where
 *       enemies hit them softer and they mend while they stand inside</li>
 * </ul>
 * Colour language: shield blue, white light, steel.
 */
public final class Guardian extends Ability implements Blocking {

    private static final int BLUE = 0x5C9DED, LIGHT = 0xE8F3FF, STEEL = 0x8E9AAB;

    /** The tower shield: its parts and where each sits on the back (display space: +z ahead, y up from the feet). */
    private final List<BlockDisplay> shield = new ArrayList<>();
    private final List<BlockDisplay> bubble = new ArrayList<>();
    private Location planted;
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
        if (planted == null) {
            Location back = flat(me.getLocation(), me.getBodyYaw());
            for (BlockDisplay b : shield) if (b.isValid()) b.teleport(back);
        }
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
            for (BlockDisplay b : shield) if (b.isValid()) b.setBrightness(low ? new Display.Brightness(15, 15) : null);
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
        if (planted != null && hit.by() != null && Shape.circle(p.num("haven_radius")).contains(planted, hit.by()))
            hit.multiply(1 - p.num("haven_weaken") / 100.0);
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
        Player me = ctx.player();
        pop(false);
        absorb = p.num("barrier_amount");
        absorbUntil = ctx.now() + p.ticks("barrier_seconds");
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
        return Result.ok();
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
        if (planted != null) return Result.fail("이미 성역이 있음");
        Location c = me.getLocation();
        double r = p.num("haven_radius");
        int ticks = p.ticks("haven_seconds");
        planted = flat(c, me.getBodyYaw());
        // the shield comes off the back and slams into the ground right behind them, twice its size
        for (BlockDisplay b : shield) if (b.isValid()) {
            b.teleport(planted.clone().add(0, -0.95, 0));
            Transformation t = b.getTransformation();
            b.setInterpolationDelay(0);
            b.setInterpolationDuration(4);
            b.setTransformation(new Transformation(new Vector3f(t.getTranslation()).mul(1.6f), t.getLeftRotation(), new Vector3f(t.getScale()).mul(1.6f), t.getRightRotation()));
        }
        Fx.sound(c, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 1.4f, 0.8f);
        Fx.sound(c, Sound.BLOCK_ANVIL_LAND, 0.8f, 0.6f);
        Fx.sound(c, Sound.BLOCK_BEACON_ACTIVATE, 1.4f, 1.2f);
        Fx.sound(c, Sound.BLOCK_BELL_RESONATE, 1f, 1.4f);
        Fx.sound(c, "guardian.sanctum", 2f, 1f);
        Fx.shockwave(c.clone().add(0, 0.05, 0), r, BLUE);
        Fx.shakeAround(c, r, ctx.audience());
        // the signature: a dawn sky for those near, a flash where the shield bites the ground (its floor thrown up),
        // a wave of light running out to the pillars, a dome of light closing over the sanctuary, the great ward on
        // the ground for as long as it stands; enemies inside stop for a beat and see whose it is
        sky.tint(ctx, c, r + 6, 23_300, null, 50);
        Fx.particle(c.clone().add(0, 0.8, 0), Particle.FLASH, 1, 0, 0, LIGHT);
        org.bukkit.block.data.BlockData floor = FxLayersC.floor(c, Material.STONE);
        FxLayersC.crumble(c.clone().add(0, 0.15, 0), floor, 16, 0.6);
        FxLayersC.chunks(ctx, c, floor, 3, 1.0, 0.35f);
        FxLayersC.wave(ctx, c.clone().add(0, 0.12, 0), 0.5, r, 6, LIGHT, BLUE, 1.3f);
        FxLayersC.dome(ctx, c, r, 10, LIGHT, BLUE, 1.1f);
        ItemDisplay ward = FxLayersC.decal(ctx, c, "ability_fx_ward", Material.BLUE_STAINED_GLASS, (float) r * 1.9f, me.getBodyYaw(), 6, ticks - 6, 10);
        List<LivingEntity> within = ctx.enemiesIn(Shape.circle(r), c);
        FxLayersC.cue(ctx, within);
        FxLayersC.hold(ctx, within, 3);
        List<BlockDisplay> pillars = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * 2 * i / 8;
            Location at = ctx.standAt(c.clone().add(Math.cos(a) * r, 0, Math.sin(a) * r));
            if (at == null) at = c.clone().add(Math.cos(a) * r, 0, Math.sin(a) * r);
            BlockDisplay b = ctx.track(ctx.block(flat(at, 0), Material.LIGHT_BLUE_STAINED_GLASS.createBlockData(), 1f, true), ticks + 8);
            b.setTransformation(new Transformation(new Vector3f(-0.09f, 0, -0.09f), new Quaternionf(), new Vector3f(0.18f, 0.01f, 0.18f), new Quaternionf()));
            ctx.later(1 + i, () -> {
                if (!b.isValid()) return;
                b.setInterpolationDelay(0);
                b.setInterpolationDuration(5);
                b.setTransformation(new Transformation(new Vector3f(-0.09f, 0, -0.09f), new Quaternionf(), new Vector3f(0.18f, 3.2f, 0.18f), new Quaternionf()));
            });
            pillars.add(b);
        }
        double heal = p.num("haven_heal");
        ctx.area(Shape.circle(r), c).duration(ticks).every(10)
                .draw((at, age) -> {
                    if (age % 3 == 0) Fx.ring(at.clone().add(0, 0.12, 0), r, 48, age % 6 == 0 ? BLUE : LIGHT, 1.2f);
                    if (age % 2 == 0) {
                        double a = Math.random() * Math.PI * 2, d = Math.sqrt(Math.random()) * r;
                        Fx.particle(at.clone().add(Math.cos(a) * d, 0.2, Math.sin(a) * d), Particle.END_ROD, 1, 0, 0.04);
                    }
                    if (age % 20 == 0) Fx.sound(at, Sound.BLOCK_BEACON_AMBIENT, 1.2f, 1.3f);
                    if (age > 6 && age % 4 == 0) FxLayersC.turn(ward, me.getBodyYaw() + age * 1.5f, (float) r * 1.9f, 4);
                })
                .onTick((inside, i) -> {
                    if (me.isValid() && Shape.circle(r).contains(c, me)) {
                        ctx.heal(heal);
                        Fx.particle(me.getLocation().add(0, 1.9, 0), Particle.HEART, 1, 0.1, 0);
                        FxLayersC.helix(me.getLocation(), 0.6, 1.9, 1, 8, 2, LIGHT, BLUE, 0.6f, i * 0.7);
                    }
                    for (LivingEntity t : inside) Fx.dust(t.getLocation().add(0, t.getHeight() + 0.4, 0), BLUE, 1f, 3, 0.15);
                })
                .onEnd(at -> {
                    planted = null;
                    for (BlockDisplay b : pillars) if (b.isValid()) Fx.grow(b, new Vector3f(), 0.01f, 6);
                    for (BlockDisplay b : shield) if (b.isValid()) {
                        Transformation t = b.getTransformation();
                        b.setInterpolationDelay(0);
                        b.setInterpolationDuration(4);
                        b.setTransformation(new Transformation(new Vector3f(t.getTranslation()).div(1.6f), t.getLeftRotation(), new Vector3f(t.getScale()).div(1.6f),
                                t.getRightRotation()));
                    }
                    if (at != null) {
                        Fx.sound(at, Sound.BLOCK_BEACON_DEACTIVATE, 1.2f, 1.1f);
                        Fx.particle(at.clone().add(0, 1, 0), Particle.END_ROD, 20, r * 0.3, 0.05);
                    }
                })
                .start();
        return Result.ok();
    }

    @Override
    public void end() {
        bubble.clear();
        shield.clear();
        planted = null;
        sky.clear();
    }
}
