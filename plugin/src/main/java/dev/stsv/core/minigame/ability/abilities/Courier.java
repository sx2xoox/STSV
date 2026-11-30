package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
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
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Cast;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;


/**
 * 택배 기사 (courier): a parcel on a pole for a hammer; always in a hurry, and nothing stands in the way of a delivery.
 * <ul>
 *   <li>passive 배송 중: always a little faster; after a few seconds of running, faster still (a dust trail shows it)</li>
 *   <li>active 돌진: a shoulder charge straight ahead; the first one in the way takes the parcel: damage, a short stun,
 *       thrown back in a burst of torn cardboard</li>
 *   <li>ultimate 당일 배송: an express charge at once (farther, a heavy hit that knocks up); then for a while the charge
 *       is nearly always ready, hits harder and the courier is faster, parcels tumbling off behind</li>
 * </ul>
 * Colour language: packing-tape gold, kraft brown, white paper. The skills are drawn with the stage (display sprites:
 * {@link CourierLooks}); particles are only torn cardboard and dust.
 */
public final class Courier extends Ability {

    private static final int TAPE = 0xE0B84C, KRAFT = 0xB07A45, PAPER = 0xF4EEDC;
    private static final NamespacedKey RUSH = new NamespacedKey("stsv", "ability_courier_rush");
    private static final NamespacedKey SAMEDAY = new NamespacedKey("stsv", "ability_courier_sameday");
    private static final Material BOX = CourierLooks.BOX;

    private int running;
    private double rushApplied = -1;
    private long sameDayUntil = Long.MIN_VALUE;
    private boolean dashing;

    // ------------------------------------------------------------------------------------------
    // Passive: 배송 중
    // ------------------------------------------------------------------------------------------

    @Override
    public void start() {
        rush(p.num("walk_speed"));
    }

    @Override
    public void tick(long now) {
        Player me = ctx.player();
        running = me.isSprinting() ? running + 1 : 0;
        boolean full = running >= p.ticks("run_seconds");
        rush(full ? p.num("run_speed") : p.num("walk_speed"));
        if (full && running == p.ticks("run_seconds")) {
            Fx.sound(me.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.6f, 1.6f);
            Fx.sound(me.getLocation(), Sound.ENTITY_BREEZE_SLIDE, 0.4f, 1.4f);
            Fx.sound(me.getLocation(), "courier.dash", 0.35f, 1.5f);
            ctx.cast(Limits.Tier.BASIC).play(Place.at(VfxWorld.v(me.getLocation())), CourierLooks.rush(ctx.spec().palette()));
        }
        // at full speed: gold speed lines streaming off the shoulders (a puff off the heels)
        if (full && now % 4 == 0) {
            ctx.cast(Limits.Tier.BASIC).play(Place.facing(VfxWorld.v(me.getLocation()), VfxWorld.v(me.getLocation().getDirection())), CourierLooks.speed(ctx.spec().palette()));
            Fx.particle(me.getLocation().add(0, 0.1, 0), Particle.CLOUD, 1, 0.1, 0.01);
        }
        if (now < sameDayUntil) sameDay(now);
        else if (sameDayUntil != Long.MIN_VALUE) {
            sameDayUntil = Long.MIN_VALUE;
            attr(SAMEDAY, 0);
            Fx.sound(me.getLocation(), Sound.BLOCK_PISTON_CONTRACT, 0.7f, 0.8f);
            Fx.particle(me.getLocation().add(0, 0.5, 0), Particle.POOF, 10, 0.3, 0.02);
        }
    }

    private void rush(double percent) {
        if (percent == rushApplied) return;
        rushApplied = percent;
        attr(RUSH, percent / 100.0);
    }

    private void attr(NamespacedKey key, double v) {
        AttributeInstance a = ctx.player().getAttribute(Attribute.MOVEMENT_SPEED);
        if (a == null) return;
        a.removeModifier(key);
        if (v != 0) a.addTransientModifier(new AttributeModifier(key, v, AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.ANY));
    }

    @Override
    public void end() {
        attr(RUSH, 0);
        attr(SAMEDAY, 0);
    }

    // ------------------------------------------------------------------------------------------
    // The parcel hammer
    // ------------------------------------------------------------------------------------------

    @Override
    public void swing() {
        Player me = ctx.player();
        Fx.soundVaried(me.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.5f, 0.65f);
        Fx.soundVaried(me.getLocation(), Sound.ITEM_BUNDLE_INSERT, 0.4f, 0.7f);
    }

    /** Torn cardboard and paper flying. */
    private static void scraps(Location at, int n, double spread) {
        at.getWorld().spawnParticle(Particle.ITEM, at, n, spread, spread, spread, 0.12, new ItemStack(Material.PAPER));
        at.getWorld().spawnParticle(Particle.BLOCK, at, n, spread, spread, spread, 0, BOX.createBlockData());
        Fx.dust(at, TAPE, 1.0f, n / 3 + 1, spread);
    }

    @Override
    public void dealt(Hit hit) {
        if (!hit.basic()) return;
        LivingEntity t = hit.victim();
        Location at = Ctx.middle(t);
        scraps(at, 8, 0.25);
        Fx.soundVaried(at, Sound.ENTITY_ZOMBIE_ATTACK_WOODEN_DOOR, 0.45f, 1.5f);
        Fx.soundVaried(at, Sound.BLOCK_WOOL_FALL, 1f, 0.6f);
        Fx.sound(at, "courier.crash", 0.45f, 1.35f);
        // a heavy parcel's thud: a small gold burst at the body, the floor's dust puffing at their feet
        ToolsB.facing(ToolsB.pop(ctx, at, "ability_fx_courier_pow", Material.GOLD_NUGGET, new org.joml.Quaternionf(), 0.15f, 0.55f, 2, 5));
        ToolsB.crack(t.getLocation(), 6, 0.3);
        // the thump of a heavy parcel: a beat of stillness, then a short shove
        Vector away = t.getLocation().toVector().subtract(ctx.player().getLocation().toVector()).setY(0);
        if (away.lengthSquared() > 1e-6) away.normalize();
        Fx.hitStop(ctx, t, 2, away.multiply(0.5).setY(0.28));
    }

    // ------------------------------------------------------------------------------------------
    // Active: 돌진
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        if (dashing) return Result.fail("돌진 중");
        return charge(false);
    }

    /** The shoulder charge; express: the same-day delivery's opening charge (longer, a heavier hit that knocks up). */
    private Result charge(boolean express) {
        Player me = ctx.player();
        Vector dir = me.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 1e-6) return Result.fail("앞을 보세요");
        dir.normalize();
        int ticks = Math.max(2, p.ticks("dash_seconds"));
        double sp = p.num("dash_distance") * (express ? 1.4 : 1) / ticks;
        dashing = true;
        Location start = me.getLocation();
        Fx.sound(start, Sound.BLOCK_PISTON_EXTEND, 0.9f, 0.7f);
        Fx.sound(start, Sound.ENTITY_BREEZE_WIND_BURST, 0.7f, 1.2f);
        Fx.sound(start, Sound.ITEM_ARMOR_EQUIP_LEATHER, 1f, 0.7f);
        Fx.sound(start, "courier.dash", 1f, 1f);
        // the push-off: a ring of air behind the shoulder, the floor's dust kicked back
        Cast fx = ctx.cast(express ? Limits.Tier.ULTIMATE : Limits.Tier.ACTIVE);
        Palette pal = ctx.spec().palette();
        Vector d = dir.clone();
        V way = VfxWorld.v(d);
        fx.play(Place.facing(VfxWorld.v(start), way), CourierLooks.push(pal, ctx.now()));
        // the charge rides on the courier: a shock cone on the shoulder, a tail of light (gone when the charge ends)
        boolean[] over = {false};
        fx.follow(() -> over[0] || !me.isValid() ? null : Place.facing(VfxWorld.v(me.getLocation()), way), CourierLooks.charge(pal, ticks + 2, express));
        Fx.particle(start.clone().add(0, 0.2, 0), Particle.CLOUD, 4, 0.3, 0.05);
        ctx.repeat(ticks + 1, 1, (task, i) -> {
            if (!me.isValid()) {
                task.cancel();
                return;
            }
            Location here = me.getLocation();
            LivingEntity hit = null;
            for (LivingEntity t : ctx.enemiesNear(here.clone().add(d.clone().multiply(0.9)).add(0, 1, 0), 1.6)) {
                hit = t;
                break;
            }
            if (hit != null) {
                task.cancel();
                over[0] = true;
                crash(hit, d, express, fx, pal);
                return;
            }
            if (i >= ticks) return;
            ctx.dash(d.clone().multiply(sp).setY(((org.bukkit.entity.Entity) me).isOnGround() ? 0.05 : Math.min(0, me.getVelocity().getY())));
        }).then(() -> {
            dashing = false;
            over[0] = true;
            if (me.isValid() && me.getLocation().distanceSquared(start) > 1)
                fx.play(Place.facing(VfxWorld.v(start), way), CourierLooks.wake(pal, me.getLocation().toVector().subtract(start.toVector()).setY(0).length()));
            if (me.isValid()) me.setVelocity(me.getVelocity().multiply(0.3));
        });
        if (!express && ctx.now() < sameDayUntil) ctx.later(1, () -> ctx.cooldown((int) Math.round(ctx.spec().cooldownTicks() * (1 - p.num("sameday_cooldown") / 100.0))));
        return Result.ok();
    }

    /** The parcel lands: damage, a stun, a throw, the box bursting. */
    private void crash(LivingEntity t, Vector d, boolean express, Cast fx, Palette pal) {
        Player me = ctx.player();
        Location at = Ctx.middle(t);
        if (express) ctx.damage(t, p.num("sameday_damage"), Hit.Kind.ULTIMATE);
        else ctx.damage(t, p.num("dash_damage") + (ctx.now() < sameDayUntil ? p.num("sameday_bonus") : 0), Hit.Kind.ACTIVE);
        Fx.sound(at, Sound.ENTITY_ZOMBIE_BREAK_WOODEN_DOOR, 0.8f, 1.3f);
        Fx.sound(at, Sound.ENTITY_PLAYER_ATTACK_KNOCKBACK, 1f, 0.7f);
        Fx.sound(at, Sound.BLOCK_BARREL_CLOSE, 1f, 0.6f);
        Fx.sound(at, "courier.crash", 1.2f, 1f);
        // the crash: a big gold POW facing everyone on a jagged star, parcels knocked flying (torn cardboard for garnish)
        fx.play(Place.facing(VfxWorld.v(at), VfxWorld.v(d)), CourierLooks.crash(pal, express, ctx.now()));
        scraps(at, 8, 0.45);
        Fx.shakeAround(at, 4, ctx.others());
        Fx.hitStop(ctx, t, 4, d.clone().multiply(p.num("dash_knock")).setY(express ? 0.9 : 0.4));
        // dazed where they land (a stun now would hold them in place instead of letting them fly)
        ctx.later(9, () -> {
            if (!t.isValid() || !ctx.isEnemy(t)) return;
            int got = ctx.stun(t, p.ticks("dash_stun"));
            // dazed: gold sparks circling the head while it lasts
            fx.follow(() -> t.isValid() ? Place.at(VfxWorld.v(t.getLocation()).up(t.getHeight() + 0.25)) : null, CourierLooks.dazed(pal, got));
        });
        // the courier stops short on the spot (no bounce back)
        me.setVelocity(me.getVelocity().multiply(0.2));
    }

    // ------------------------------------------------------------------------------------------
    // Ultimate: 당일 배송
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        sameDayUntil = ctx.now() + p.ticks("sameday_seconds");
        attr(SAMEDAY, p.num("sameday_speed") / 100.0);
        Location at = me.getLocation();
        Fx.sound(at, Sound.ITEM_GOAT_HORN_SOUND_1, 1.2f, 1.3f);
        Fx.sound(at, Sound.ENTITY_MINECART_RIDING, 0.9f, 1.4f);
        Fx.sound(at, Sound.BLOCK_PISTON_EXTEND, 1f, 0.6f);
        Fx.sound(at, "courier.horn", 1.4f, 1f);
        // the signature: the horn's blast rolling out, and the courier glowing gold all day, then off at once
        // (a stack of parcels bursts off the courier's back with it)
        Cast fx = ctx.cast(Limits.Tier.ULTIMATE);
        Palette pal = ctx.spec().palette();
        fx.play(Place.at(VfxWorld.v(at)), CourierLooks.horn(pal, ctx.now()));
        fx.follow(() -> me.isValid() && ctx.now() < sameDayUntil ? Place.at(VfxWorld.v(me.getLocation())) : null, Looks.aura(pal, 0.9, p.ticks("sameday_seconds")));
        if (!dashing) charge(true);
        ctx.later(1, () -> ctx.cooldown(0));
        return Result.ok();
    }

    /** Every tick of the same-day delivery: wheels and parcels tumbling off behind. */
    private void sameDay(long now) {
        Player me = ctx.player();
        Location at = me.getLocation();
        if (now % 7 == 0) Fx.soundVaried(at, Sound.BLOCK_GRINDSTONE_USE, 0.25f, 1.7f);
        if (now % 12 == 0 && me.getLocation().getDirection().setY(0).lengthSquared() > 0) {
            Location drop = at.clone().add(0, 0.3, 0).subtract(at.getDirection().setY(0).normalize().multiply(0.8));
            V back = VfxWorld.v(at.getDirection().setY(0).normalize().multiply(-0.06));
            ctx.cast(Limits.Tier.BASIC).play(Place.at(VfxWorld.v(drop)), CourierLooks.parcels(new V(0, 0, 0), back, 1, 0.42, now));
            Fx.sound(drop, Sound.BLOCK_WOOL_PLACE, 0.4f, 0.8f);
        }
    }
}
