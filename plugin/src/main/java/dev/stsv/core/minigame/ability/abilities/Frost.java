package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Projectile;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 빙결술사 (frost): an icicle staff; everything it touches slows, then stops.
 * <ul>
 *   <li>passive 서리: every hit chills (slower for a moment); a second hit while chilled chills harder (the slow
 *       stacks to its cap), frost creeping up the target's legs</li>
 *   <li>active 얼음 창: a long lance of ice flies straight and fast, through the first enemies it meets, freezing each</li>
 *   <li>ultimate 얼음 감옥: a circle where you look frosts over (warning); then the ground snows over, ice spikes burst
 *       up round its edge, everyone inside is shut in a cage of real ice; a moment later the cages burst for damage
 *       and a long slow</li>
 * </ul>
 * Colour language: pale sky blue, white frost, a deep glacier blue for shadows.
 */
public final class Frost extends Ability {

    private static final int ICE = 0x7FD4FF, WHITE = 0xF2FBFF, DEEP = 0x2F6FB0;

    /** The chill on each target: how many stacks, until when. */
    private record Chill(int stacks, long until) {}

    private final Map<UUID, Chill> chills = new HashMap<>();
    private boolean gone;

    @Override
    public void end() {
        gone = true;
        chills.clear();
    }

    // ------------------------------------------------------------------------------------------
    // The staff: a sliver of ice; the passive chill
    // ------------------------------------------------------------------------------------------

    @Override
    public void swing() {
        Fx.soundVaried(ctx.player().getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.45f, 1.9f);
    }

    @Override
    public void bolt(Projectile shot) {
        Fx.soundVaried(ctx.player().getEyeLocation(), Sound.ENTITY_PLAYER_HURT_FREEZE, 0.25f, 1.8f);
        shot.look(at -> ctx.block(at, Material.PACKED_ICE.createBlockData(), 0.2f, true)).spin(40)
                .trail(at -> {
                    Fx.dust(at, ICE, 0.8f, 1, 0.03);
                    Fx.particle(at, Particle.SNOWFLAKE, 1, 0.03, 0.005);
                })
                .onEnd(at -> {
                    Fx.particle(at, Particle.ITEM_SNOWBALL, 5, 0.1, 0.05);
                    Fx.dust(at, WHITE, 0.7f, 4, 0.12);
                });
    }

    @Override
    public void dealt(Hit hit) {
        if (hit.kind() == Hit.Kind.ZONE) return;
        LivingEntity t = hit.victim();
        chill(t);
        if (hit.basic()) {
            Location at = Ctx.middle(t);
            Fx.sound(at, Sound.BLOCK_GLASS_HIT, 0.6f, 1.7f);
            Fx.sound(at, Sound.BLOCK_AMETHYST_CLUSTER_HIT, 0.4f, 2f);
            Fx.particle(at, Particle.SNOWFLAKE, 6, 0.25, 0.03);
            Fx.dust(at, WHITE, 0.9f, 5, 0.25);
        }
    }

    /** One more stack of chill: slower by a step for a while, up to the cap. */
    private void chill(LivingEntity t) {
        long now = ctx.now();
        Chill c = chills.get(t.getUniqueId());
        int max = Math.max(1, (int) Math.round(p.num("chill_max") / p.num("chill_slow")));
        int stacks = c != null && c.until > now ? Math.min(max, c.stacks + 1) : 1;
        int ticks = p.ticks("chill_seconds");
        chills.put(t.getUniqueId(), new Chill(stacks, now + ticks));
        ctx.slow(t, ticks, stacks * p.num("chill_slow") / 100.0);
        // the frost climbs higher with each stack
        Location feet = t.getLocation();
        Fx.ring(feet.clone().add(0, 0.1, 0), 0.55, 10, stacks >= max ? WHITE : ICE, 1f);
        for (int k = 0; k < stacks; k++) Fx.particle(feet.clone().add(0, 0.3 + 0.45 * k, 0), Particle.SNOWFLAKE, 3, 0.25, 0.01);
        if (stacks >= max) Fx.sound(feet, Sound.BLOCK_POWDER_SNOW_STEP, 0.8f, 0.7f);
    }

    // ------------------------------------------------------------------------------------------
    // 얼음 창: a lance of ice through the line
    // ------------------------------------------------------------------------------------------

    @Override
    public Result active() {
        Player me = ctx.player();
        Location eye = me.getEyeLocation();
        Vector dir = eye.getDirection();
        Location from = eye.clone().add(dir.clone().multiply(0.8)).add(0, -0.2, 0);
        // the wind-up: frost gathers to a point at the staff's tip with a rising crackle
        Fx.sound(eye, Sound.BLOCK_GLASS_PLACE, 1f, 0.6f);
        Fx.sound(eye, Sound.ENTITY_PLAYER_HURT_FREEZE, 0.8f, 0.7f);
        Fx.sound(eye, Sound.ITEM_TRIDENT_THROW, 1f, 0.6f);
        Fx.particle(from, Particle.SNOWFLAKE, 16, 0.3, 0.08);
        Fx.ring(from, 0.6, 12, ICE, 1.2f);
        float len = 2.4f;
        BlockDisplay[] shine = new BlockDisplay[1];
        ctx.projectile(from, dir).speed(p.num("lance_speed")).radius(0.5).range(p.num("lance_range"))
                .pierce(p.integer("lance_targets") - 1)
                .look(at -> {
                    BlockDisplay body = ctx.block(at, Material.PACKED_ICE.createBlockData(), 1, true);
                    body.setTransformation(new Transformation(new Vector3f(-0.15f, -0.15f, -len / 2), new Quaternionf(), new Vector3f(0.3f, 0.3f, len),
                            new Quaternionf()));
                    shine[0] = ctx.block(at, Material.BLUE_ICE.createBlockData(), 1, true);
                    shine[0].setTransformation(new Transformation(new Vector3f(-0.09f, -0.09f, len / 2 - 0.1f), new Quaternionf(),
                            new Vector3f(0.18f, 0.18f, 0.7f), new Quaternionf()));
                    return body;
                })
                .trail(at -> {
                    if (shine[0] != null && shine[0].isValid()) shine[0].teleport(at);
                    Fx.dust(at, WHITE, 1.1f, 2, 0.08);
                    Fx.dust(at.clone().subtract(at.getDirection().multiply(1.4)), ICE, 1.4f, 3, 0.12);
                    Fx.particle(at, Particle.SNOWFLAKE, 2, 0.1, 0.01);
                    if (ctx.now() % 2 == 0) Fx.particle(at, Particle.END_ROD, 1, 0.05, 0.01);
                })
                .onHit((t, at) -> {
                    ctx.damageShot(t, p.num("lance_damage"), Hit.Kind.ACTIVE);
                    ctx.freeze(t, p.ticks("lance_freeze"));
                    Location m = Ctx.middle(t);
                    Fx.sound(m, Sound.BLOCK_GLASS_BREAK, 1f, 1.3f);
                    Fx.sound(m, Sound.ITEM_TRIDENT_HIT, 0.9f, 1.2f);
                    Fx.sound(m, Sound.BLOCK_POWDER_SNOW_BREAK, 1f, 0.6f);
                    Fx.particle(m, Particle.FLASH, 1, 0, 0, ICE);
                    m.getWorld().spawnParticle(Particle.BLOCK, m, 24, 0.3, 0.4, 0.3, 0, Material.ICE.createBlockData());
                    Fx.burst(m, ICE, 14, 0.1);
                    Fx.hitStop(ctx, t, 2, null);
                    if (t instanceof Player tp) tp.playSound(tp, Sound.ENTITY_PLAYER_HURT_FREEZE, 1f, 0.6f);
                })
                .onEnd(at -> {
                    if (shine[0] != null && shine[0].isValid()) shine[0].remove();
                    Fx.sound(at, Sound.BLOCK_GLASS_BREAK, 0.8f, 1.6f);
                    at.getWorld().spawnParticle(Particle.BLOCK, at, 16, 0.25, 0.25, 0.25, 0, Material.PACKED_ICE.createBlockData());
                    Fx.particle(at, Particle.SNOWFLAKE, 12, 0.3, 0.06);
                })
                .launch();
        return Result.ok();
    }

    // ------------------------------------------------------------------------------------------
    // 얼음 감옥: frost, spikes, cages, the burst
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        Player me = ctx.player();
        Location c = ToolsA.ground(ctx, p.num("prison_range"));
        double r = p.num("prison_radius");
        Fx.sound(me.getLocation(), Sound.ENTITY_PLAYER_HURT_FREEZE, 1.2f, 0.5f);
        Fx.sound(c, Sound.BLOCK_POWDER_SNOW_FALL, 1.5f, 0.5f);
        Fx.sound(c, Sound.BLOCK_BEACON_DEACTIVATE, 1f, 1.6f);
        // the warning: a whirl of snow over the circle
        ctx.repeat(p.ticks("prison_warning"), 2, (task, i) -> {
            double a = i * 0.5;
            for (int k = 0; k < 3; k++) {
                double b = a + k * Math.PI * 2 / 3, rr = r * (1 - (i % 10) / 12.0);
                Fx.particle(c.clone().add(Math.cos(b) * rr, 0.3 + (i % 5) * 0.3, Math.sin(b) * rr), Particle.SNOWFLAKE, 2, 0.1, 0.02);
            }
        });
        ctx.telegraph(Shape.circle(r), c, p.ticks("prison_warning")).color(ICE).then(() -> {
            if (!gone) shut(c, r);
        });
        return Result.ok();
    }

    private void shut(Location c, double r) {
        int hold = p.ticks("prison_seconds");
        snow(c, r, hold + 30);
        spikes(c, r, hold);
        Fx.sound(c, Sound.BLOCK_GLASS_PLACE, 1.6f, 0.5f);
        Fx.sound(c, Sound.ENTITY_PLAYER_HURT_FREEZE, 1.5f, 0.6f);
        Fx.sound(c, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 1.2f, 0.5f);
        Fx.shockwave(c.clone().add(0, 0.1, 0), r, ICE);
        Fx.particle(c.clone().add(0, 1, 0), Particle.SNOWFLAKE, 60, r * 0.4, 0.05);
        Fx.shakeAround(c, r + 3, ctx.audience());
        List<LivingEntity> caught = ctx.enemiesIn(Shape.circle(r), c);
        for (LivingEntity t : caught) {
            int got = ctx.freeze(t, hold);
            if (got > 0) cage(t, got);
            Fx.particle(Ctx.middle(t), Particle.FLASH, 1, 0, 0, WHITE);
            if (t instanceof Player tp) tp.playSound(tp, Sound.BLOCK_GLASS_PLACE, 1f, 0.5f);
        }
        ctx.later(hold, () -> {
            if (gone) return;
            Fx.sound(c, Sound.BLOCK_GLASS_BREAK, 2f, 0.6f);
            Fx.sound(c, Sound.BLOCK_GLASS_BREAK, 1.5f, 1.1f);
            Fx.sound(c, Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 1.6f);
            for (LivingEntity t : caught) {
                if (!t.isValid() || !ctx.isEnemy(t)) continue;
                Location m = Ctx.middle(t);
                ctx.damage(t, p.num("prison_damage"), Hit.Kind.ULTIMATE);
                ctx.slow(t, p.ticks("prison_slow_seconds"), p.num("prison_slow") / 100.0);
                m.getWorld().spawnParticle(Particle.BLOCK, m, 50, 0.5, 0.7, 0.5, 0, Material.ICE.createBlockData());
                Fx.burst(m, ICE, 20, 0.15);
                Fx.particle(m, Particle.SNOWFLAKE, 30, 0.4, 0.12);
                Fx.hitStop(ctx, t, 3, null);
            }
        });
    }

    /** Real ice round a frozen target (feet and head on every side, a lid), melting when the freeze ends. */
    private void cage(LivingEntity t, int ticks) {
        Block feet = t.getLocation().getBlock();
        // stood in the middle of its block, so the walls close round it and never into it
        Location mid = feet.getLocation().add(0.5, 0, 0.5);
        mid.setYaw(t.getLocation().getYaw());
        mid.setPitch(t.getLocation().getPitch());
        if (t.getLocation().getY() - feet.getY() < 0.2) ctx.teleport(t, mid.add(0, t.getLocation().getY() - feet.getY(), 0));
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (int dy = 0; dy <= 2; dy++)
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++) {
                    boolean side = dx != 0 || dz != 0;
                    if (dy < 2 && !side || dy == 2 && side && (dx != 0 && dz != 0)) continue;
                    ctx.tempBlock(feet.getRelative(dx, dy, dz), rnd.nextInt(4) == 0 ? Material.PACKED_ICE.createBlockData() : Material.ICE.createBlockData(), ticks);
                }
    }

    /** A thin snow over the circle (only on air above a floor), for the frozen look. */
    private void snow(Location c, double r, int ticks) {
        BlockData snow = Material.SNOW.createBlockData();
        int ir = (int) Math.ceil(r);
        for (int dx = -ir; dx <= ir; dx++)
            for (int dz = -ir; dz <= ir; dz++) {
                if (dx * dx + dz * dz > r * r) continue;
                Location at = ToolsA.floor(ctx, c.clone().add(dx, 1.5, dz));
                Block b = at.getBlock();
                if (b.getType().isAir() && b.getRelative(0, -1, 0).getType().isSolid()) ctx.tempBlock(b, snow, ticks - (dx * dx + dz * dz));
            }
    }

    /** Ice spikes bursting up, leaning out, round the circle's edge. */
    private void spikes(Location c, double r, int hold) {
        int n = 10;
        List<BlockDisplay> made = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n + ThreadLocalRandom.current().nextDouble(0.3);
            Location at = ToolsA.floor(ctx, c.clone().add(Math.cos(a) * r, 1, Math.sin(a) * r));
            float h = (float) (1.6 + ThreadLocalRandom.current().nextDouble(1.2)), w = 0.45f;
            Quaternionf lean = new Quaternionf().rotateY((float) (-a - Math.PI / 2)).rotateX((float) Math.toRadians(-20));
            BlockDisplay s = ctx.track(ctx.block(at, i % 3 == 0 ? Material.BLUE_ICE.createBlockData() : Material.PACKED_ICE.createBlockData(), 1, true), hold + 12);
            s.setTransformation(new Transformation(new Vector3f(-w / 2, -0.4f, -w / 2), lean, new Vector3f(w, 0.01f, w), new Quaternionf()));
            made.add(s);
            Fx.particle(at.clone().add(0, 0.4, 0), Particle.SNOWFLAKE, 6, 0.2, 0.08);
            final float height = h;
            ctx.later(1 + i % 3, () -> {
                if (!s.isValid()) return;
                s.setInterpolationDelay(0);
                s.setInterpolationDuration(3);
                s.setTransformation(new Transformation(new Vector3f(-w / 2, -0.4f, -w / 2), lean, new Vector3f(w, height, w), new Quaternionf()));
            });
        }
        ctx.later(hold, () -> {
            for (BlockDisplay s : made) {
                if (!s.isValid()) continue;
                Transformation t = s.getTransformation();
                s.setInterpolationDelay(0);
                s.setInterpolationDuration(8);
                s.setTransformation(new Transformation(t.getTranslation(), t.getLeftRotation(), new Vector3f(0.05f, 0.01f, 0.05f), new Quaternionf()));
                s.getWorld().spawnParticle(Particle.BLOCK, s.getLocation().add(0, 0.8, 0), 8, 0.2, 0.5, 0.2, 0, Material.PACKED_ICE.createBlockData());
            }
        });
        Fx.dust(c.clone().add(0, 0.2, 0), DEEP, 1.6f, 20, r * 0.4);
    }
}
