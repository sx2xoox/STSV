package dev.stsv.core.minigame.ability.kit;

import dev.stsv.core.minigame.ability.kit.Vfx.Kind;
import dev.stsv.core.minigame.ability.kit.Vfx.V;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.util.Vector;

/** {@link Vfx} drawn into a fighter's world: particles and sounds there, later through the fighter's ctx (gone with them). */
public final class VfxWorld implements Vfx.Sink {

    private final Ctx ctx;
    private final World w;

    public VfxWorld(Ctx ctx) {
        this.ctx = ctx;
        this.w = ctx.world();
    }

    /** The fighter's world for one active's effects: every shape drawn through it shares {@link Vfx#ACTIVE_BUDGET} a tick. */
    public static Vfx.Sink active(Ctx ctx) {
        return Vfx.capped(new VfxWorld(ctx), Vfx.ACTIVE_BUDGET);
    }

    /** The fighter's world for one ultimate's effects: every shape drawn through it shares {@link Vfx#ULT_BUDGET} a tick. */
    public static Vfx.Sink ult(Ctx ctx) {
        return Vfx.capped(new VfxWorld(ctx), Vfx.ULT_BUDGET);
    }

    public static V v(Location l) {
        return new V(l.getX(), l.getY(), l.getZ());
    }

    public static V v(Vector d) {
        return new V(d.getX(), d.getY(), d.getZ());
    }

    @Override
    public void dust(V at, int from, int to, float size) {
        if (from == to) w.spawnParticle(Particle.DUST, at.x(), at.y(), at.z(), 1, 0, 0, 0, 0, Fx.dust(from, size));
        else w.spawnParticle(Particle.DUST_COLOR_TRANSITION, at.x(), at.y(), at.z(), 1, 0, 0, 0, 0,
                new Particle.DustTransition(Color.fromRGB(from & 0xFFFFFF), Color.fromRGB(to & 0xFFFFFF), size));
    }

    @Override
    public void spawn(Kind kind, V at, int count, double spread, double speed, int rgb) {
        Fx.particle(new Location(w, at.x(), at.y(), at.z()), particle(kind), count, spread, speed, rgb);
    }

    static Particle particle(Kind k) {
        return switch (k) {
            case SWEEP -> Particle.SWEEP_ATTACK;
            case CRIT -> Particle.CRIT;
            case MAGIC_CRIT -> Particle.ENCHANTED_HIT;
            case FLASH -> Particle.FLASH;
            case END_ROD -> Particle.END_ROD;
            case FLAME -> Particle.FLAME;
            case SMALL_FLAME -> Particle.SMALL_FLAME;
            case SOUL_FLAME -> Particle.SOUL_FIRE_FLAME;
            case SNOWFLAKE -> Particle.SNOWFLAKE;
            case SPARK -> Particle.ELECTRIC_SPARK;
            case CLOUD -> Particle.CLOUD;
            case POOF -> Particle.POOF;
            case SMOKE -> Particle.SMOKE;
            case PORTAL -> Particle.PORTAL;
            case REVERSE_PORTAL -> Particle.REVERSE_PORTAL;
            case WITCH -> Particle.WITCH;
            case GUST -> Particle.SMALL_GUST;
            case WAX_OFF -> Particle.WAX_OFF;
            case FIREWORK -> Particle.FIREWORK;
            case LAVA -> Particle.LAVA;
            case DRAGON_BREATH -> Particle.DRAGON_BREATH;
            case GLOW -> Particle.GLOW;
            case SCRAPE -> Particle.SCRAPE;
            case NOTE -> Particle.NOTE;
            case LARGE_SMOKE -> Particle.LARGE_SMOKE;
            case EXPLOSION -> Particle.EXPLOSION;
            case SONIC_BOOM -> Particle.SONIC_BOOM;
            case SOUL -> Particle.SOUL;
            case TOTEM -> Particle.TOTEM_OF_UNDYING;
            case CAMPFIRE_SMOKE -> Particle.CAMPFIRE_COSY_SMOKE;
            case WHITE_SMOKE -> Particle.WHITE_SMOKE;
            case DUST_PLUME -> Particle.DUST_PLUME;
        };
    }

    @Override
    public void crumbs(V at, int count, double spread, int rgb) {
        Block b = w.getBlockAt((int) Math.floor(at.x()), (int) Math.floor(at.y() - 0.4), (int) Math.floor(at.z()));
        if (!b.isPassable()) w.spawnParticle(Particle.BLOCK, at.x(), at.y() + 0.1, at.z(), count, spread, 0.05, spread, 0.15, b.getBlockData());
        else w.spawnParticle(Particle.DUST, at.x(), at.y(), at.z(), count, spread, 0.05, spread, 0, Fx.dust(rgb, 1.0f));
    }

    @Override
    public void sound(V at, String key, float volume, float pitch) {
        w.playSound(new Location(w, at.x(), at.y(), at.z()), key, SoundCategory.PLAYERS, volume, pitch);
    }

    @Override
    public void trail(V at, V to, int rgb, int ticks) {
        w.spawnParticle(Particle.TRAIL, at.x(), at.y(), at.z(), 1, 0, 0, 0, 0,
                new Particle.Trail(new Location(w, to.x(), to.y(), to.z()), Color.fromRGB(rgb & 0xFFFFFF), Math.max(1, ticks)));
    }

    @Override
    public void fling(Kind kind, V at, V vel, int rgb) {
        Particle p = particle(kind);
        Class<?> type = p.getDataType();
        // count 0: the offsets are the direction, speed its multiplier
        if (type == Void.class) w.spawnParticle(p, at.x(), at.y(), at.z(), 0, vel.x(), vel.y(), vel.z(), 1);
        else if (type == Color.class) w.spawnParticle(p, at.x(), at.y(), at.z(), 0, vel.x(), vel.y(), vel.z(), 1, Color.fromRGB(rgb & 0xFFFFFF));
        else spawn(kind, at, 1, 0, vel.len(), rgb);
    }

    @Override
    public long now() {
        return ctx.now();
    }

    @Override
    public void later(int ticks, Runnable r) {
        if (ticks <= 0) r.run();
        else ctx.later(ticks, r);
    }
}
