package dev.stsv.core.minigame.ability.kit;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * What the kit needs from the match it runs in (a real match or a practice room): the world, the clock, who is an enemy
 * of whom, the damage pipeline and the shared services. Abilities never see this: they use {@link Ctx}.
 */
public interface Host {

    Plugin plugin();

    World world();

    long now();

    /** Everyone owner may hit now: other players alive in the fight, practice dummies, other owners' clones. */
    List<LivingEntity> targetsOf(UUID owner);

    boolean isEnemy(UUID owner, Entity e);

    /** Ability damage through the match's pipeline (hooks, credit, the kill feed). by may be null. */
    void damage(LivingEntity by, LivingEntity target, double amount, Hit.Kind kind, String skill, boolean projectile);

    /** Heals a fighter (or a dummy) up to their maximum. */
    void heal(LivingEntity who, double amount);

    Scheduler scheduler();

    /** The match's display effects (sprite timelines, budgets). */
    dev.stsv.core.minigame.ability.kit.stage.StagePlayer stage();

    Status status();

    TempBlocks tempBlocks();

    Decoys decoys();

    Illusions illusions();

    /** Inside a time-stop field that is not owner's (projectiles and arrows hang there). */
    boolean frozen(Location at, UUID owner);

    /** A time-stop field: a sphere where everything but owner's things holds still. */
    void freezeField(UUID owner, Location center, double radius, int ticks);

    /** A teleport of the game's own (past the minigame world's guard). */
    boolean teleport(Entity e, Location to);

    /** Is this spot inside the arena's play area (not in a wall, not out of bounds)? */
    boolean inArena(Location at);

    /** Who sees the match's effects and telegraphs (fighters, spectators). */
    Collection<Player> audience();

    /** The fighter's ability (null if none, e.g. a dummy). */
    Ability abilityOf(UUID player);

    /** Ticks left of owner's active cooldown. */
    int cooldown(UUID owner);

    /** Sets owner's active cooldown (0: ready now). */
    void cooldown(UUID owner, int ticks);

    /** Adds to owner's ultimate gauge (0..100). */
    void gauge(UUID owner, double amount);

    /** Outline glow in about this colour (the nearest of the game's sixteen). */
    void glow(Entity e, org.bukkit.Color color);

    /** A message on a fighter's action bar line. */
    void flash(Player p, String miniMessage, int millis);
}
