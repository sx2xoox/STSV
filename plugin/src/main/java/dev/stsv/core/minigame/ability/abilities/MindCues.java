package dev.stsv.core.minigame.ability.abilities;

import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.util.Text;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Collection;

/**
 * The mind-game abilities' signs (도박사 · 변장술사 · 저주술사 · 거울술사 · 흡혈귀): short floating words a victim reads in
 * the middle of a fight (the die's face, the banned move, the stolen skill), owned by the ability's ctx so they never
 * outlive it. Kept here so the five read the same way.
 */
final class MindCues {

    private MindCues() {}

    /**
     * A floating sign (MiniMessage) at at for ticks: everyone sees it, or only viewers when given. Bold, lit, a dark
     * plate behind so it reads against the sky; see-through when through is set (a mark seen through walls).
     */
    static TextDisplay sign(Ctx ctx, Location at, String miniMessage, float scale, int ticks, Collection<Player> viewers, boolean through) {
        TextDisplay d = at.getWorld().spawn(at, TextDisplay.class, t -> {
            t.setPersistent(false);
            if (viewers != null) t.setVisibleByDefault(false);
            t.text(Text.mm(miniMessage));
            t.setBillboard(Display.Billboard.CENTER);
            t.setShadowed(true);
            t.setSeeThrough(through);
            t.setBackgroundColor(Color.fromARGB(110, 12, 8, 16));
            t.setBrightness(new Display.Brightness(15, 15));
            t.setTeleportDuration(1);
            t.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(scale), new Quaternionf()));
        });
        if (viewers != null) for (Player v : viewers) v.showEntity(ctx.host().plugin(), d);
        return ctx.track(d, ticks);
    }

    /** Keeps a display over someone's head (height above their feet) every tick while both are there. */
    static void follow(Ctx ctx, Display d, Entity over, double height, int ticks) {
        ctx.repeat(ticks, 1, (task, i) -> {
            if (!d.isValid() || !over.isValid()) {
                task.cancel();
                return;
            }
            d.teleport(over.getLocation().add(0, over.getHeight() + height, 0));
        });
    }

    /** A pop-in: from nothing to scale over a few ticks (call right after spawning). */
    static void pop(Ctx ctx, Display d, float scale) {
        Transformation t = d.getTransformation();
        d.setTransformation(new Transformation(t.getTranslation(), t.getLeftRotation(), new Vector3f(0.01f), t.getRightRotation()));
        ctx.later(1, () -> {
            if (!d.isValid()) return;
            d.setInterpolationDelay(0);
            d.setInterpolationDuration(4);
            d.setTransformation(new Transformation(t.getTranslation(), t.getLeftRotation(), new Vector3f(scale), t.getRightRotation()));
        });
    }
}
