package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Result;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.concurrent.ThreadLocalRandom;

/**
 * 택배 기사 (courier): a parcel on a pole for a hammer; always in a hurry, and nothing stands in the way of a delivery.
 * <ul>
 *   <li>passive 배송 중: always a little faster; after a few seconds of running, faster still (a dust trail shows it)</li>
 *   <li>active 돌진: a shoulder charge straight ahead; the first one in the way takes the parcel: damage, a short stun,
 *       thrown back in a burst of torn cardboard</li>
 *   <li>ultimate 당일 배송: for a while the charge is nearly always ready and the courier is faster, rolling along with a
 *       trail of parcels tumbling off behind</li>
 * </ul>
 * Colour language: packing-tape gold, kraft brown, white paper.
 */
public final class Courier extends Ability {

    private static final int TAPE = 0xE0B84C, KRAFT = 0xB07A45, PAPER = 0xF4EEDC;
    private static final NamespacedKey RUSH = new NamespacedKey("stsv", "ability_courier_rush");
    private static final NamespacedKey SAMEDAY = new NamespacedKey("stsv", "ability_courier_sameday");
    private static final Material BOX = Material.PACKED_MUD, STRIP = Material.YELLOW_WOOL;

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
            ToolsB.shock(ctx, me.getLocation().add(0, 0.1, 0), 0.2, 1.1, 3, TAPE, KRAFT, 0.9f);
        }
        if (full && now % 3 == 0) {
            Location feet = me.getLocation().add(0, 0.1, 0);
            Fx.dust(feet, KRAFT, 1.1f, 2, 0.15);
            Fx.particle(feet, Particle.CLOUD, 1, 0.1, 0.01);
            // at full speed: gold speed lines streaming off the shoulders
            Vector back = me.getLocation().getDirection().setY(0);
            if (back.lengthSquared() > 1e-6) {
                back.normalize().multiply(-0.45);
                Vector side = new Vector(-back.getZ(), 0, back.getX()).multiply(0.75);
                for (int k = -1; k <= 1; k += 2) {
                    Location a = me.getLocation().add(0, 1.2, 0).add(side.clone().multiply(k));
                    ToolsB.fade(a.clone().add(back), TAPE, PAPER, 0.7f, 1, 0.02);
                    ToolsB.fade(a.clone().add(back.clone().multiply(2)), TAPE, PAPER, 0.5f, 1, 0.02);
                }
            }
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
        Fx.slash(me, KRAFT, 2.0, true);
        Fx.slash(me, TAPE, 1.7, false);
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

    /** A parcel: a kraft box with a band of tape round it (two displays, posed together by {@link #pose}). */
    private BlockDisplay[] parcel(Location at, float size, int life) {
        BlockDisplay[] box = {ctx.track(ctx.block(at, BOX.createBlockData(), size, false), life), ctx.track(ctx.block(at, STRIP.createBlockData(), 1, false), life)};
        pose(box, size, new Quaternionf(), 0);
        return box;
    }

    /** Both displays of a parcel turned by rot about its middle, at size (over ticks: 0 = at once). */
    private static void pose(BlockDisplay[] box, float size, Quaternionf rot, int ticks) {
        Vector3f[] sizes = {new Vector3f(size), new Vector3f(size * 1.06f, size * 1.06f, size * 0.24f)};
        for (int i = 0; i < 2; i++) {
            BlockDisplay b = box[i];
            if (!b.isValid()) continue;
            if (ticks > 0) {
                b.setInterpolationDelay(0);
                b.setInterpolationDuration(ticks);
            }
            Vector3f shift = new Quaternionf(rot).transform(new Vector3f(sizes[i]).mul(-0.5f));
            b.setTransformation(new Transformation(shift, new Quaternionf(rot), sizes[i], new Quaternionf()));
        }
    }

    /** A parcel tumbling along a throw: a turn while it flies, then gone. */
    private void tumble(BlockDisplay[] box, float size, Location from, Vector fly, double up, int ticks) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        Quaternionf end = new Quaternionf().rotateXYZ((float) r.nextDouble(-3, 3), (float) r.nextDouble(-3, 3), (float) r.nextDouble(-3, 3));
        ctx.later(1, () -> pose(box, size, end, ticks));
        Location ground = ctx.standAt(from);
        double floor = (ground != null ? ground.getY() : from.getY() - 3) + size / 2;
        ctx.repeat(ticks, 1, (task, i) -> {
            Location to = from.clone().add(fly.clone().multiply(i)).add(0, up * i - 0.02 * i * i, 0);
            to.setY(Math.max(floor, to.getY()));
            for (BlockDisplay b : box) if (b.isValid()) b.teleport(to);
        }).then(() -> pose(box, 0.01f, end, 4));
    }

    // ------------------------------------------------------------------------------------------
    // Active: 돌진
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        if (dashing) return Result.fail("돌진 중");
        Player me = ctx.player();
        Vector dir = me.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 1e-6) return Result.fail("앞을 보세요");
        dir.normalize();
        int ticks = Math.max(2, p.ticks("dash_seconds"));
        double sp = p.num("dash_distance") / ticks;
        dashing = true;
        Location start = me.getLocation();
        Fx.sound(start, Sound.BLOCK_PISTON_EXTEND, 0.9f, 0.7f);
        Fx.sound(start, Sound.ENTITY_BREEZE_WIND_BURST, 0.7f, 1.2f);
        Fx.sound(start, Sound.ITEM_ARMOR_EQUIP_LEATHER, 1f, 0.7f);
        Fx.sound(start, "courier.dash", 1f, 1f);
        // the push-off: the floor's dust kicked back, a ring of kraft dust, gold streaks
        Fx.particle(start.clone().add(0, 0.2, 0), Particle.CLOUD, 14, 0.3, 0.06);
        ToolsB.crack(start, 14, 0.35);
        ToolsB.ringModel(ctx, start.clone().add(0, 0.06, 0), "ability_fx_courier_ring", Material.YELLOW_CARPET, 0.3, 1.4, 4, 9);
        Vector d = dir.clone();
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
                crash(hit, d);
                return;
            }
            if (i >= ticks) return;
            ctx.dash(d.clone().multiply(sp).setY(((org.bukkit.entity.Entity) me).isOnGround() ? 0.05 : Math.min(0, me.getVelocity().getY())));
            Location behind = here.clone().add(0, 1, 0).subtract(d.clone().multiply(0.6));
            Fx.dust(behind, TAPE, 1.4f, 3, 0.25);
            Fx.dust(behind, PAPER, 0.8f, 2, 0.35);
            Fx.particle(here.clone().add(0, 0.1, 0), Particle.CLOUD, 2, 0.2, 0.02);
            // travel: speed lines along the charge, and the shoulder's leading edge lit gold
            Vector side = new Vector(-d.getZ(), 0, d.getX());
            for (int k = -1; k <= 1; k++) {
                Location a = here.clone().add(0, 0.6 + 0.45 * (k + 1), 0).add(side.clone().multiply(0.5 * k));
                Fx.line(a.clone().subtract(d.clone().multiply(1.8)), a.clone().subtract(d.clone().multiply(0.6)), 0.4, k == 0 ? PAPER : TAPE, 0.6f);
            }
            ToolsB.fade(here.clone().add(d.clone().multiply(0.8)).add(0, 1.1, 0), PAPER, TAPE, 1.0f, 2, 0.2);
        }).then(() -> {
            dashing = false;
            if (me.isValid()) me.setVelocity(me.getVelocity().multiply(0.3));
        });
        if (ctx.now() < sameDayUntil) ctx.later(1, () -> ctx.cooldown((int) Math.round(ctx.spec().cooldownTicks() * (1 - p.num("sameday_cooldown") / 100.0))));
        return Result.ok();
    }

    /** The parcel lands: damage, a stun, a throw, the box bursting. */
    private void crash(LivingEntity t, Vector d) {
        Player me = ctx.player();
        Location at = Ctx.middle(t);
        ctx.damage(t, p.num("dash_damage"), Hit.Kind.ACTIVE);
        Fx.sound(at, Sound.ENTITY_ZOMBIE_BREAK_WOODEN_DOOR, 0.8f, 1.3f);
        Fx.sound(at, Sound.ENTITY_PLAYER_ATTACK_KNOCKBACK, 1f, 0.7f);
        Fx.sound(at, Sound.BLOCK_BARREL_CLOSE, 1f, 0.6f);
        Fx.sound(at, "courier.crash", 1.2f, 1f);
        // the crash in layers: a gold flash and a big burst facing everyone, a ring of dust over the floor, torn
        // cardboard and real floor chunks flying, then paper scraps hanging in the air
        Fx.particle(at, Particle.FLASH, 1, 0, 0, TAPE);
        Fx.particle(at, Particle.EXPLOSION, 1, 0, 0);
        ToolsB.facing(ToolsB.pop(ctx, at, "ability_fx_courier_pow", Material.GOLD_NUGGET, new org.joml.Quaternionf(), 0.3f, 1.5f, 3, 8));
        scraps(at, 24, 0.45);
        ctx.later(1, () -> {
            ToolsB.ringModel(ctx, t.getLocation().add(0, 0.06, 0), "ability_fx_courier_ring", Material.YELLOW_CARPET, 0.5, 2.6, 5, 12);
            ToolsB.shock(ctx, at.clone().subtract(0, 0.7, 0), 0.4, 2.8, 5, TAPE, KRAFT, 1.3f);
        });
        ToolsB.crack(t.getLocation(), 24, 0.6);
        ToolsB.chunks(ctx, t.getLocation(), null, 3, 0.3, 14);
        ToolsB.chunks(ctx, t.getLocation(), BOX.createBlockData(), 2, 0.35, 14);
        ToolsB.motes(ctx, at, PAPER, KRAFT, 0.6, 30);
        Fx.shake(me);
        Fx.shakeAround(at, 4, ctx.audience());
        Fx.hitStop(ctx, t, 4, d.clone().multiply(p.num("dash_knock")).setY(0.4));
        // dazed where they land (a stun now would hold them in place instead of letting them fly)
        ctx.later(9, () -> {
            if (!t.isValid() || !ctx.isEnemy(t)) return;
            int got = ctx.stun(t, p.ticks("dash_stun"));
            // dazed: little gold stars circling the head while it lasts
            ctx.repeat(Math.max(1, got / 2), 2, (task, i) -> {
                if (!t.isValid()) return;
                for (int k = 0; k < 3; k++) {
                    double a = i * 0.7 + k * Math.PI * 2 / 3;
                    Fx.dust(t.getLocation().add(Math.cos(a) * 0.45, t.getHeight() + 0.25, Math.sin(a) * 0.45), k == 0 ? PAPER : TAPE, 0.8f, 1, 0);
                }
            });
        });
        me.setVelocity(d.clone().multiply(-0.25).setY(0.2));
        // a parcel pops off the impact and tumbles
        tumble(parcel(at.clone().add(0, 0.6, 0), 0.6f, 20), 0.6f, at.clone().add(0, 0.6, 0), d.clone().multiply(0.14), 0.16, 14);
    }

    // ------------------------------------------------------------------------------------------
    // Ultimate: 당일 배송
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        sameDayUntil = ctx.now() + p.ticks("sameday_seconds");
        attr(SAMEDAY, p.num("sameday_speed") / 100.0);
        int left = ctx.cooldown();
        if (left > 0) ctx.cooldown((int) Math.round(left * (1 - p.num("sameday_cooldown") / 100.0)));
        Location at = me.getLocation();
        Fx.sound(at, Sound.ITEM_GOAT_HORN_SOUND_1, 1.2f, 1.3f);
        Fx.sound(at, Sound.ENTITY_MINECART_RIDING, 0.9f, 1.4f);
        Fx.sound(at, Sound.BLOCK_PISTON_EXTEND, 1f, 0.6f);
        Fx.sound(at, "courier.horn", 1.4f, 1f);
        // the signature: a gold flash for everyone near, a big ring of kraft dust, the courier glowing gold all day
        ToolsB.flash(ctx, at, 8, TAPE);
        Fx.shockwave(at, 2.5, TAPE);
        ToolsB.ringModel(ctx, at.clone().add(0, 0.06, 0), "ability_fx_courier_ring", Material.YELLOW_CARPET, 0.5, 3.5, 6, 14);
        ToolsB.shock(ctx, at.clone().add(0, 0.2, 0), 0.5, 4.0, 6, TAPE, PAPER, 1.4f);
        ToolsB.crack(at, 24, 0.8);
        ToolsB.aura(ctx, me, TAPE, PAPER, p.ticks("sameday_seconds"));
        Fx.shake(me);
        scraps(at.clone().add(0, 1, 0), 30, 0.6);
        // a stack of parcels bursts off the courier's back as they set off
        for (int k = 0; k < 4; k++) {
            ThreadLocalRandom r = ThreadLocalRandom.current();
            Location from = at.clone().add(0, 2.2 + k * 0.5, 0);
            Vector fly = new Vector(r.nextDouble(-1, 1), 0, r.nextDouble(-1, 1)).normalize().multiply(0.13);
            tumble(parcel(from, 0.5f, 26), 0.5f, from, fly, 0.12, 20);
        }
        return Result.ok();
    }

    /** Every tick of the same-day delivery: wheels and parcels tumbling off behind. */
    private void sameDay(long now) {
        Player me = ctx.player();
        Location at = me.getLocation();
        if (now % 2 == 0) {
            Fx.dust(at.clone().add(0, 0.15, 0), TAPE, 1.2f, 2, 0.25);
            Fx.particle(at.clone().add(0, 0.1, 0), Particle.CRIT, 1, 0.2, 0.05);
        }
        if (now % 7 == 0) Fx.soundVaried(at, Sound.BLOCK_GRINDSTONE_USE, 0.25f, 1.7f);
        if (now % 12 == 0 && me.getLocation().getDirection().setY(0).lengthSquared() > 0) {
            Location drop = at.clone().add(0, 0.3, 0).subtract(at.getDirection().setY(0).normalize().multiply(0.8));
            Vector back = at.getDirection().setY(0).normalize().multiply(-0.06);
            tumble(parcel(drop, 0.42f, 30), 0.42f, drop, back, 0.05, 22);
            Fx.sound(drop, Sound.BLOCK_WOOL_PLACE, 0.4f, 0.8f);
        }
    }
}
