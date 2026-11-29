package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Models;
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
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 폭탄마 (bomber): a hammer with a powder keg for a head, a lit fuse on top; everything ends in a bang.
 * <ul>
 *   <li>passive 점화: a hammer blow sticks a lit charge on the enemy (a little keg on them, fizzing); more blows, more
 *       charges; a moment later, or when it is full, it goes off, hurting them and everyone close to them</li>
 *   <li>active 튀는 폭탄: a keg thrown on an arc that bounces twice, fuse beeping faster, and blows up on the first
 *       enemy it touches or when the fuse is out</li>
 *   <li>ultimate 자폭 돌진: pays with health; crouches glowing while the landing circle warns everyone, then charges
 *       ahead in a trail of fire and blows up where it stops, throwing everyone up</li>
 * </ul>
 * Colour language: gunpowder orange, flame yellow, soot black. The layers: the hammer's fuse always spitting sparks; every
 * stuck charge the pack's own keg, fizzing, blinking and beeping faster as it nears; every blast in steps (a flash of
 * fire, a ring of it racing over the floor, chunks, a column of smoke), a scorch left behind smoking; the charge a
 * whine climbing while the bomber pulses brighter, a trail of burning footprints, and the last blast's moment a dome
 * of fire over it with the card on every screen inside.
 */
public final class Bomber extends Ability {

    private static final int POWDER = 0xFF9F1C, FLAME = 0xFFE066, SOOT = 0x2A2420;
    // materials, not block data: block data needs a running server (the content tests build abilities without one)
    private static final Material SCORCH = Material.BLACK_CONCRETE_POWDER, BURST = Material.ORANGE_STAINED_GLASS;
    /** The pack's keg is this tall at scale 1, in blocks. */
    private static final float KEG = 0.63f;
    private static final NamespacedKey BRACE = new NamespacedKey("stsv", "ability_bomber_brace");

    /** The charges stuck on one enemy. */
    private static final class Charge {
        final LivingEntity t;
        final ItemDisplay keg;
        int n;
        long boom;

        Charge(LivingEntity t, ItemDisplay keg) {
            this.t = t;
            this.keg = keg;
        }
    }

    private final Map<UUID, Charge> charges = new HashMap<>();
    private boolean gone;

    @Override
    public void end() {
        gone = true;
        brace(false);
        for (Charge c : charges.values()) if (c.keg.isValid()) c.keg.remove();
        charges.clear();
    }

    // ------------------------------------------------------------------------------------------
    // The keg hammer; 점화: charges that go off
    // ------------------------------------------------------------------------------------------

    @Override
    public void swing() {
        Fx.sound(ctx.player().getLocation(), "bomber.fuse", 0.2f, 1.4f);
        Player me = ctx.player();
        Fx.slash(me, POWDER, 2.2, true);
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.5f, 0.65f);
        Fx.particle(me.getEyeLocation().add(0, 0.6, 0), Particle.SMALL_FLAME, 2, 0.1, 0.01);
    }

    @Override
    public void dealt(Hit hit) {
        if (!hit.basic()) return;
        LivingEntity t = hit.victim();
        Location at = Ctx.middle(t);
        // the little bang of every blow
        Fx.sound(at, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.6f, 1.3f);
        Fx.sound(at, Sound.ENTITY_IRON_GOLEM_ATTACK, 0.4f, 0.9f);
        Fx.particle(at, Particle.POOF, 6, 0.2, 0.05);
        Fx.particle(at, Particle.FLAME, 5, 0.2, 0.04);
        Fx.dust(at, SOOT, 1.2f, 5, 0.25);
        ToolsA.fade(at, FLAME, SOOT, 1f, 5, 0.25);
        Vector away = t.getLocation().toVector().subtract(ctx.player().getLocation().toVector()).setY(0);
        if (away.lengthSquared() > 1e-6) away.normalize();
        Fx.hitStop(ctx, t, 2, away.multiply(0.4).setY(0.25));
        Charge c = charges.get(t.getUniqueId());
        if (c == null || !c.keg.isValid()) {
            c = new Charge(t, Models.show(ctx, t.getLocation(), "ability_fx_keg", Material.TNT, 0.3f / KEG));
            charges.put(t.getUniqueId(), c);
        }
        c.n = Math.min(p.integer("fuse_max"), c.n + 1);
        c.boom = ctx.now() + p.ticks("fuse_seconds");
        Models.pose(c.keg, new Vector3f(), new Quaternionf(), (0.3f + 0.1f * c.n) / KEG, 3);
        Fx.sound(t.getLocation(), Sound.ENTITY_TNT_PRIMED, 0.5f, 1.4f + c.n * 0.15f);
        Fx.sound(t.getLocation(), "bomber.fuse", 0.5f, 1f + c.n * 0.1f);
    }

    @Override
    public void tick(long now) {
        // the hammer's own fuse, always spitting
        if (now % 3 == 0) {
            Location fuse = ToolsA.held(ctx.player(), 2.15, 0.5, 0.3);
            Fx.particle(fuse, Particle.SMALL_FLAME, 1, 0.02, 0.01);
            if (now % 9 == 0) ToolsA.fade(fuse, FLAME, SOOT, 0.6f, 1, 0.04);
        }
        if (charges.isEmpty()) return;
        for (Iterator<Charge> it = charges.values().iterator(); it.hasNext(); ) {
            Charge c = it.next();
            if (!c.t.isValid() || !ctx.isEnemy(c.t)) {
                if (c.keg.isValid()) c.keg.remove();
                it.remove();
                continue;
            }
            // on the hip, fizzing
            float yaw = c.t.getLocation().getYaw();
            Vector side = new Vector(-Math.cos(Math.toRadians(yaw)), 0, -Math.sin(Math.toRadians(yaw))).multiply(0.38);
            Location hip = c.t.getLocation().add(side).add(0, c.t.getHeight() * 0.45, 0);
            if (c.keg.isValid()) c.keg.teleport(hip);
            if (now % 2 == 0) Fx.particle(hip.clone().add(0, 0.3, 0), Particle.SMALL_FLAME, 1, 0.02, 0.01);
            if (now % 4 == 0) Fx.particle(hip.clone().add(0, 0.35, 0), Particle.SMOKE, 1, 0.02, 0.01);
            // nearing the bang: it blinks and beeps faster
            long left = c.boom - now;
            int every = left > 20 ? 10 : left > 10 ? 5 : 2;
            if (c.keg.isValid() && now % every == 0) {
                boolean on = !c.keg.isGlowing();
                c.keg.setGlowing(on);
                c.keg.setGlowColorOverride(org.bukkit.Color.fromRGB(on ? 0xFF3B30 : POWDER));
                if (on) Fx.sound(hip, Sound.BLOCK_NOTE_BLOCK_BIT, 0.5f, 1.2f + 0.6f * (1 - Math.max(0, left) / (float) p.ticks("fuse_seconds")));
            }
            if (now >= c.boom || c.n >= p.integer("fuse_max") && now >= c.boom - p.ticks("fuse_seconds") + 6) {
                it.remove();
                if (c.keg.isValid()) c.keg.remove();
                blast(hip, p.num("fuse_radius"), c.n * p.num("fuse_damage"), Hit.Kind.PASSIVE, 0.45, 0.25, false);
            }
        }
    }

    // ------------------------------------------------------------------------------------------
    // Explosions (all of the bomber's: never the vanilla kind, which hurts everyone)
    // ------------------------------------------------------------------------------------------

    private void blast(Location at, double r, double damage, Hit.Kind kind, double push, double up, boolean big) {
        Location floor = ToolsA.floor(ctx, at.clone().add(0, 0.3, 0));
        boolean low = at.getY() - floor.getY() < r;
        Fx.sound(at, big ? "bomber.big" : "bomber.boom", big ? 2.2f : r >= 2.5 ? 1.4f : 0.9f, r >= 2.5 ? 1f : 1.25f);
        // t0: a flash of fire swelling and gone
        ToolsA.flash(ctx, at, BURST.createBlockData(), (float) r * (big ? 1.2f : 0.8f), big ? 5 : 3);
        if (low) ToolsA.wave(ctx, floor, "ability_fx_ring_fire", Material.ORANGE_CARPET, r + (big ? 1.5 : 0.5), big ? 6 : 4);
        if (big) {
            ToolsA.dome(ctx, floor, r + 1, POWDER, FLAME, 12);
            ToolsA.cue(ctx, floor, r + 5);
        }
        Fx.sound(at, Sound.ENTITY_GENERIC_EXPLODE, big ? 1.6f : 0.9f, big ? 0.8f : 1.3f);
        Fx.sound(at, Sound.ENTITY_FIREWORK_ROCKET_BLAST, big ? 1.4f : 0.8f, big ? 0.6f : 1f);
        if (big) Fx.sound(at, Sound.ENTITY_DRAGON_FIREBALL_EXPLODE, 1f, 0.8f);
        Fx.particle(at, big ? Particle.EXPLOSION_EMITTER : Particle.EXPLOSION, 1, 0, 0);
        Fx.particle(at, Particle.FLASH, 1, 0, 0, POWDER);
        Fx.particle(at, Particle.FLAME, (int) (r * 10), r * 0.3, 0.12);
        Fx.particle(at, Particle.LARGE_SMOKE, (int) (r * 6), r * 0.3, 0.04);
        Fx.dust(at, SOOT, 2f, (int) (r * 6), r * 0.35);
        Fx.dust(at, FLAME, 1.4f, (int) (r * 5), r * 0.3);
        if (r >= 2.5) {
            Fx.shockwave(at.clone().add(0, -0.3, 0), r, POWDER);
            ToolsA.debris(ctx, ToolsA.floor(ctx, at), ToolsA.floorData(ToolsA.floor(ctx, at)), big ? 7 : 4, big ? 1.5 : 1.1);
        }
        Fx.shakeAround(at, r + (big ? 8 : 3), ctx.audience());
        // t2..t6: embers flying out cooling to soot, then a column of smoke
        ctx.later(2, () -> ToolsA.fade(at, FLAME, SOOT, big ? 2.2f : 1.5f, (int) (r * 6), r * 0.45));
        ctx.later(5, () -> Fx.particle(at.clone().add(0, 0.5, 0), Particle.CAMPFIRE_COSY_SMOKE, big ? 10 : 4, r * 0.2, 0.03));
        // after: a scorch on the floor, smoking for a while
        if (low) {
            ToolsA.blot(ctx, floor, SCORCH.createBlockData(), r * 0.7, big ? 4 : 2, big ? 90 : 50, false);
            ToolsA.linger(ctx, floor, r * 0.7, 0.3, big ? 60 : 30, 4, big ? 3 : 1, m -> {
                Fx.particle(m, Particle.SMOKE, 1, 0.03, 0.01);
                if (ThreadLocalRandom.current().nextInt(3) == 0) ToolsA.fade(m, POWDER, SOOT, 0.8f, 1, 0.03);
            });
        }
        for (LivingEntity t : ctx.enemiesNear(at, r + 0.5)) {
            ctx.damage(t, damage, kind);
            Vector away = t.getLocation().toVector().subtract(at.toVector()).setY(0);
            if (away.lengthSquared() < 1e-6) away = new Vector(0, 0, 1);
            if (kind == Hit.Kind.ULTIMATE) ctx.knockUp(t, up, p.ticks("charge_airborne"));
            else Fx.hitStop(ctx, t, 2, away.normalize().multiply(push).setY(up));
        }
    }

    // ------------------------------------------------------------------------------------------
    // 튀는 폭탄: a bouncing keg
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        Player me = ctx.player();
        Location eye = me.getEyeLocation();
        Vector dir = eye.getDirection().add(new Vector(0, 0.12, 0));
        Fx.sound(eye, Sound.ENTITY_TNT_PRIMED, 1f, 1.2f);
        Fx.sound(eye, Sound.ENTITY_WITCH_THROW, 0.8f, 0.7f);
        Fx.sound(eye, "bomber.fuse", 1f, 1f);
        ToolsA.fade(eye.clone().add(eye.getDirection().multiply(0.8)), FLAME, SOOT, 1f, 6, 0.2);
        int fuse = p.ticks("bomb_fuse");
        long lit = ctx.now();
        var shot = ctx.projectile(eye.clone().add(eye.getDirection().multiply(0.8)), dir).speed(p.num("bomb_speed")).gravity(p.num("bomb_gravity"))
                .radius(0.45).range(60).bounce(p.integer("bomb_bounces"), 0.6)
                .look(at -> Models.show(ctx, at, "ability_fx_keg", Material.TNT, 0.6f / KEG)).spin(20)
                .trail(at -> {
                    Location top = at.clone().add(0, 0.35, 0);
                    Fx.particle(top, Particle.SMALL_FLAME, 1, 0.02, 0.01);
                    Fx.particle(top, Particle.SMOKE, 1, 0.03, 0.01);
                    long left = fuse - (ctx.now() - lit);
                    int every = left > fuse / 2 ? 6 : left > fuse / 4 ? 3 : 2;
                    if ((ctx.now() - lit) % every == 0) Fx.sound(at, Sound.BLOCK_NOTE_BLOCK_BIT, 0.7f, 1.2f + 0.8f * (1 - (float) left / fuse));
                })
                .onBlock(at -> {
                    Fx.sound(at, Sound.BLOCK_WOOD_HIT, 1f, 0.7f);
                    Fx.particle(at, Particle.POOF, 3, 0.1, 0.02);
                    ToolsA.crumbs(at, ToolsA.floorData(at.clone().add(0, 0.4, 0)), 8, 0.2, 0.05);
                    Fx.ring(at.clone().add(0, 0.05, 0), 0.6, 10, SOOT, 1f);
                })
                .onEnd(at -> {
                    if (!gone) blast(at.clone().add(0, 0.3, 0), p.num("bomb_radius"), p.num("bomb_damage"), Hit.Kind.ACTIVE, 0.8, 0.45, false);
                })
                .launch();
        ctx.later(fuse, shot::end);
        return Result.ok();
    }

    // ------------------------------------------------------------------------------------------
    // 자폭 돌진: pay, glow, charge, boom
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        Location from = me.getLocation();
        Location to = ctx.blinkSpot(from, from.getDirection(), p.num("charge_distance"), false);
        if (to == null) to = from.clone();
        double cost = Math.min(p.num("charge_cost"), me.getHealth() - 1);
        if (cost > 0) me.setHealth(me.getHealth() - cost);
        Location end = to;
        int wind = p.ticks("charge_windup");
        brace(true);
        Fx.sound(from, Sound.ENTITY_CREEPER_PRIMED, 1.4f, 0.6f);
        Fx.sound(from, Sound.ENTITY_TNT_PRIMED, 1.2f, 0.7f);
        Fx.sound(from, "bomber.primed", 1.6f, 1f);
        ctx.repeat(wind, 1, (task, i) -> {
            Location m = Ctx.middle(me);
            Fx.dust(m, i % 2 == 0 ? POWDER : FLAME, 1.6f, 6, 0.45);
            Fx.particle(m, Particle.SMALL_FLAME, 3, 0.35, 0.02);
            if (i % 4 == 0) Fx.sound(m, Sound.ENTITY_CREEPER_HURT, 0.5f, 0.6f + i * 0.05f);
            // it pulses brighter and faster, a swelling flash round the body
            if (i % Math.max(2, 6 - i / 3) == 0) ToolsA.flash(ctx, m, BURST.createBlockData(), 0.8f + 1.2f * i / Math.max(1, wind), 2);
        });
        ctx.telegraph(Shape.circle(p.num("charge_radius")), end, wind).then(() -> {
            brace(false);
            if (!gone && me.isValid()) charge(end);
        });
        return Result.ok();
    }

    /** Rooted in place while the fuse burns (the owner's own movement only: no crowd control on them). */
    private void brace(boolean on) {
        AttributeInstance a = ctx.player().getAttribute(Attribute.MOVEMENT_SPEED);
        if (a == null) return;
        a.removeModifier(BRACE);
        if (on) a.addTransientModifier(new AttributeModifier(BRACE, -0.9, AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.ANY));
    }

    private void charge(Location end) {
        Player me = ctx.player();
        Location start = me.getLocation();
        int steps = 4;
        Fx.sound(start, Sound.ENTITY_BREEZE_WIND_BURST, 1.2f, 0.7f);
        Fx.sound(start, Sound.ITEM_FIRECHARGE_USE, 1.2f, 0.6f);
        ctx.repeat(steps, 1, (task, i) -> {
            if (gone || !me.isValid()) return;
            Location at = start.clone().add(end.toVector().subtract(start.toVector()).multiply((i + 1.0) / steps));
            at.setYaw(start.getYaw());
            at.setPitch(start.getPitch());
            Location prev = me.getLocation();
            ctx.teleport(me, at);
            me.setFallDistance(0);
            Fx.line(prev.clone().add(0, 0.6, 0), at.clone().add(0, 0.6, 0), 0.35, FLAME, 1.3f);
            Fx.particle(at.clone().add(0, 0.5, 0), Particle.FLAME, 10, 0.3, 0.03);
            Fx.particle(at.clone().add(0, 0.5, 0), Particle.LARGE_SMOKE, 3, 0.3, 0.02);
            ToolsA.fade(at.clone().add(0, 0.8, 0), FLAME, SOOT, 1.6f, 6, 0.35);
            // burning footprints left on the way
            if (i % 2 == 1) ToolsA.decal(ctx, ToolsA.floor(ctx, at.clone().add(0, 0.5, 0)), SCORCH.createBlockData(), 0.9f, 50, false);
        }).then(() -> {
            if (gone || !me.isValid()) return;
            me.setVelocity(new Vector());
            blast(me.getLocation().add(0, 0.5, 0), p.num("charge_radius"), p.num("charge_damage"), Hit.Kind.ULTIMATE, 0, p.num("charge_lift"), true);
            ToolsA.aura(ctx, SOOT, 40);
        });
    }
}
