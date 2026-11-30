package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.Fx;
import dev.stsv.core.minigame.ability.kit.Hit;
import dev.stsv.core.minigame.ability.kit.Projectile;
import dev.stsv.core.minigame.ability.kit.Result;
import dev.stsv.core.minigame.ability.kit.Shape;
import dev.stsv.core.minigame.ability.kit.Vfx.Palette;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import dev.stsv.core.minigame.ability.kit.VfxWorld;
import dev.stsv.core.minigame.ability.kit.stage.Limits;
import dev.stsv.core.minigame.ability.kit.stage.Place;
import dev.stsv.core.minigame.ability.kit.stage.Sprite;
import dev.stsv.core.minigame.ability.kit.stage.StagePlayer.Cast;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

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
 *   <li>ultimate 얼음 감옥: at once, every enemy within reach of the caster is frozen in a cage of real ice (built
 *       round them only); a moment later the cages burst for damage and a long slow</li>
 * </ul>
 * Colour language: pale sky blue, white frost, a deep glacier blue for shadows. The skills are drawn with the stage
 * (display sprites: {@link FrostLooks}): a lance of packed ice inside a blade of cold light, the pack's icicles
 * erupting out of the floor round whatever it freezes, cages breaking in stars of ice. Particles are only snow.
 */
public final class Frost extends Ability {

    private static final int ICE = 0x7FD4FF, WHITE = 0xF2FBFF, DEEP = 0x2F6FB0;
    // materials, not block data: block data needs a running server (the content tests build abilities without one)
    private static final Material CLEAR = Material.ICE, PACKED = Material.PACKED_ICE;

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

    /** The passive, readable: cold mist always falling off the staff's crystal, a glint now and then. */
    @Override
    public void tick(long now) {
        if (now % 5 != 0) return;
        Location head = ToolsA.held(ctx.player(), 2.15, 0.45, 0.25);
        ToolsA.fade(head, WHITE, ICE, 0.7f, 1, 0.08);
        if (now % 20 == 0) Fx.particle(head, Particle.SNOWFLAKE, 1, 0.05, 0.005);
        if (now % 35 == 0) Fx.particle(head, Particle.END_ROD, 1, 0.05, 0.005);
    }

    /** Frost on a player's screen (the powder-snow overlay; never enough to freeze them for real). */
    private static void rime(LivingEntity t, int level) {
        if (t instanceof Player tp) tp.setFreezeTicks(Math.min(120, Math.max(tp.getFreezeTicks(), level)));
    }

    @Override
    public void swing() {
        Fx.soundVaried(ctx.player().getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.45f, 1.9f);
    }

    @Override
    public void bolt(Projectile shot) {
        Fx.soundVaried(ctx.player().getEyeLocation(), Sound.ENTITY_PLAYER_HURT_FREEZE, 0.25f, 1.8f);
        Location tip = ctx.player().getEyeLocation().add(ctx.player().getEyeLocation().getDirection().multiply(0.7));
        ToolsA.fade(tip, WHITE, ICE, 0.8f, 3, 0.06);
        shot.look(at -> ctx.block(at, PACKED.createBlockData(), 0.2f, true)).spin(40)
                .trail(at -> {
                    Fx.dust(at, ICE, 0.8f, 1, 0.03);
                    ToolsA.fade(at, WHITE, DEEP, 0.7f, 1, 0.03);
                    Fx.particle(at, Particle.SNOWFLAKE, 1, 0.03, 0.005);
                })
                .onEnd(at -> {
                    Fx.particle(at, Particle.ITEM_SNOWBALL, 5, 0.1, 0.05);
                    Fx.dust(at, WHITE, 0.7f, 4, 0.12);
                    ToolsA.crumbs(at, CLEAR.createBlockData(), 4, 0.08, 0.08);
                    Fx.ring(at, 0.3, 6, WHITE, 0.6f);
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
            Fx.sound(at, "frost.shatter", 0.3f, 1.6f);
            Fx.particle(at, Particle.SNOWFLAKE, 6, 0.25, 0.03);
            Fx.dust(at, WHITE, 0.9f, 5, 0.25);
            ToolsA.crumbs(at, CLEAR.createBlockData(), 6, 0.15, 0.15);
            ToolsA.fade(at, WHITE, ICE, 1f, 3, 0.2);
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
        // the frost climbs higher with each stack: a ring of rime, a crown of ice up the legs
        Location feet = t.getLocation();
        ctx.cast(Limits.Tier.BASIC).play(Place.at(VfxWorld.v(feet)), FrostLooks.chill(ctx.spec().palette(), stacks, stacks >= max));
        Fx.particle(feet.clone().add(0, 0.5, 0), Particle.SNOWFLAKE, 3, 0.25, 0.01);
        rime(t, 40 + 25 * stacks);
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
        Fx.sound(eye, "frost.charge", 0.8f, 1.3f);
        Fx.sound(eye, "frost.cast", 1.1f, 1f);
        Palette pal = ctx.spec().palette();
        Cast cast = ctx.cast(Limits.Tier.ACTIVE);
        cast.play(Place.look(VfxWorld.v(from), VfxWorld.v(dir)), FrostLooks.lanceCast(pal));
        double speed = p.num("lance_speed"), range = p.num("lance_range");
        ctx.projectile(from, dir).speed(speed).radius(0.5).range(range)
                .pierce(p.integer("lance_targets") - 1)
                .ride(cast, FrostLooks.lance(pal, (int) Math.ceil(range / speed) + 2))
                .trail(at -> {
                    if (ctx.now() % 2 == 0) Fx.particle(at, Particle.SNOWFLAKE, 1, 0.12, 0.01);
                })
                .onHit((t, at) -> {
                    ctx.damageShot(t, p.num("lance_damage"), Hit.Kind.ACTIVE);
                    ctx.freeze(t, p.ticks("lance_freeze"));
                    Location m = Ctx.middle(t);
                    Fx.sound(m, Sound.BLOCK_GLASS_BREAK, 1f, 1.3f);
                    Fx.sound(m, Sound.ITEM_TRIDENT_HIT, 0.9f, 1.2f);
                    Fx.sound(m, Sound.BLOCK_POWDER_SNOW_BREAK, 1f, 0.6f);
                    m.getWorld().spawnParticle(Particle.BLOCK, m, 6, 0.3, 0.4, 0.3, 0, Material.ICE.createBlockData());
                    cast.play(Place.facing(VfxWorld.v(m), VfxWorld.v(at.getDirection()).mul(-1)),
                            FrostLooks.lanceHit(pal, m.getY() - t.getLocation().getY(), p.ticks("lance_freeze") + 14, ctx.now() + t.getEntityId()));
                    Fx.sound(m, "frost.shatter", 1.1f, 1f);
                    Fx.hitStop(ctx, t, 2, null);
                    rime(t, 110);
                    if (t instanceof Player tp) tp.playSound(tp, Sound.ENTITY_PLAYER_HURT_FREEZE, 1f, 0.6f);
                })
                .onEnd(at -> {
                    Fx.sound(at, Sound.BLOCK_GLASS_BREAK, 0.8f, 1.6f);
                    Fx.sound(at, "frost.shatter", 0.7f, 1.2f);
                    at.getWorld().spawnParticle(Particle.BLOCK, at, 6, 0.25, 0.25, 0.25, 0, PACKED.createBlockData());
                    if (!gone) cast.play(Place.look(VfxWorld.v(at), VfxWorld.v(at.getDirection()).mul(-1)), FrostLooks.lanceEnd(pal, ctx.now()));
                })
                .launch();
        return Result.ok();
    }

    // ------------------------------------------------------------------------------------------
    // 얼음 감옥: the ring of frost, cages, the burst
    // ------------------------------------------------------------------------------------------

    @Override
    public Result ultimate() {
        if (!gone) shut(ctx.player().getLocation(), p.num("prison_radius"));
        return Result.ok();
    }

    private void shut(Location c, double r) {
        int hold = p.ticks("prison_seconds");
        // at once: the cold bursts out of the caster, one ring of frost racing to the reach, everyone in it caged
        Fx.sound(c, Sound.BLOCK_GLASS_PLACE, 1.6f, 0.5f);
        Fx.sound(c, Sound.ENTITY_PLAYER_HURT_FREEZE, 1.5f, 0.6f);
        Fx.sound(c, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 1.2f, 0.5f);
        Fx.sound(c, "frost.prison", 2f, 1f);
        Palette pal = ctx.spec().palette();
        Cast cast = ctx.cast(Limits.Tier.ULTIMATE);
        cast.play(Place.at(VfxWorld.v(c)), FrostLooks.prison(pal, r, ctx.now()));
        Fx.particle(c.clone().add(0, 1, 0), Particle.SNOWFLAKE, 12, 0.6, 0.1);
        List<LivingEntity> caught = ctx.enemiesIn(Shape.circle(r), c);
        for (int i = 0; i < caught.size(); i++) {
            LivingEntity t = caught.get(i);
            int got = ctx.freeze(t, hold);
            if (got > 0) cage(t, got);
            cast.play(Place.at(VfxWorld.v(t.getLocation())), Sprite.delayed(FrostLooks.cage(pal, hold, ctx.now() + i), 2 + i % 3));
            rime(t, 120);
            if (t instanceof Player tp) tp.playSound(tp, Sound.BLOCK_GLASS_PLACE, 1f, 0.5f);
        }
        ctx.later(hold, () -> {
            if (gone) return;
            Fx.sound(c, Sound.BLOCK_GLASS_BREAK, 2f, 0.6f);
            Fx.sound(c, Sound.BLOCK_GLASS_BREAK, 1.5f, 1.1f);
            Fx.sound(c, Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 1.6f);
            Fx.sound(c, "frost.shatter", 2f, 0.7f);
            int k = 0;
            // the cages break: a second strike, its own budget
            Cast breaking = ctx.cast(Limits.Tier.ULTIMATE);
            for (LivingEntity t : caught) {
                if (!t.isValid() || !ctx.isEnemy(t)) continue;
                Location m = Ctx.middle(t);
                ctx.damage(t, p.num("prison_damage"), Hit.Kind.ULTIMATE);
                ctx.slow(t, p.ticks("prison_slow_seconds"), p.num("prison_slow") / 100.0);
                m.getWorld().spawnParticle(Particle.BLOCK, m, 8, 0.5, 0.7, 0.5, 0, CLEAR.createBlockData());
                breaking.play(Place.at(VfxWorld.v(m)), Sprite.delayed(FrostLooks.shatter(pal, m.getY() - t.getLocation().getY(), ctx.now() + k), k++ % 3));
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
}
