package dev.stsv.core.minigame.ability.kit;

import org.bukkit.Location;
import org.bukkit.util.Vector;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

/**
 * Walls that catch the kit's projectiles in flight (거울술사's 반사막): while one stands, an enemy's projectile that
 * enters it is swallowed (gone without its onEnd: no explosion at the wall) and handed to the wall's owner, who may send
 * something back. Every wall belongs to its owner's ctx: gone after its time, when its owner is out, or with the match.
 *
 * <pre>
 * Mirrors.wall(ctx, 40, at -> inFront(at), (shot, at) -> bounceBack(shot, at));
 * </pre>
 */
public final class Mirrors {

    private record Wall(Ctx ctx, UUID owner, Predicate<Location> inside, BiConsumer<Projectile, Location> caught) {}

    private static final List<Wall> WALLS = new CopyOnWriteArrayList<>();

    private Mirrors() {}

    /** A wall of ctx's owner for ticks: inside says where it is (asked as a projectile moves), caught what it does. */
    public static void wall(Ctx ctx, int ticks, Predicate<Location> inside, BiConsumer<Projectile, Location> caught) {
        Wall w = new Wall(ctx, ctx.owner(), inside, caught);
        WALLS.add(w);
        ctx.later(Math.max(1, ticks), () -> { }).then(() -> WALLS.remove(w));
    }

    /** Does a wall catch shot on its step from from along step? (Projectile asks; true: it is swallowed.) */
    static boolean catches(Projectile shot, Location from, Vector step) {
        if (WALLS.isEmpty()) return false;
        Ctx by = shot.owner();
        for (Wall w : WALLS) {
            if (w.owner.equals(by.owner()) || w.ctx.host() != by.host() || !w.ctx.host().isEnemy(w.owner, by.player())) continue;
            Location to = from.clone().add(step);
            if (w.inside.test(from) || w.inside.test(to)) {
                w.caught.accept(shot, to);
                return true;
            }
        }
        return false;
    }
}
