package dev.stsv.core.minigame.ability.kit;

import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * An area effect of the kit: a {@link Shape} at a centre (fixed, or following something: a supplier asked every tick),
 * for a while, that every few ticks hands the owner's targets inside it to {@link #onTick} and draws itself.
 *
 * <pre>
 * ctx.area(Shape.ring(4.5, 5.5), () -> ctx.player().getLocation())
 *     .duration(80).every(10)
 *     .onTick((inside, i) -> inside.forEach(t -> ctx.damage(t, 1.5, Hit.Kind.ULTIMATE)))
 *     .draw((center, i) -> Fx.ring(center, 5, 40, 0xFF7A2F, 1.4f))
 *     .start();
 * </pre>
 */
public final class Area {

    private final Ctx ctx;
    private final Shape shape;
    private final Supplier<Location> center;
    private int duration = 20, every = 10, delay;
    private BiConsumer<List<LivingEntity>, Integer> onTick;
    private BiConsumer<Location, Long> draw;
    private Consumer<Location> onEnd;
    private Scheduler.Task task;
    private long age;

    Area(Ctx ctx, Shape shape, Supplier<Location> center) {
        this.ctx = ctx;
        this.shape = shape;
        this.center = center;
    }

    public Area duration(int ticks) {
        duration = ticks;
        return this;
    }

    /** How often (ticks) onTick gets the targets inside. */
    public Area every(int ticks) {
        every = Math.max(1, ticks);
        return this;
    }

    /** Ticks before its first onTick (it draws from the start). */
    public Area delay(int ticks) {
        delay = ticks;
        return this;
    }

    public Area onTick(BiConsumer<List<LivingEntity>, Integer> onTick) {
        this.onTick = onTick;
        return this;
    }

    /** Drawn every tick: the centre and the area's age in ticks. */
    public Area draw(BiConsumer<Location, Long> draw) {
        this.draw = draw;
        return this;
    }

    public Area onEnd(Consumer<Location> onEnd) {
        this.onEnd = onEnd;
        return this;
    }

    public Area start() {
        task = ctx.every(0, 1, (t, i) -> {
            Location c = center.get();
            if (c == null || age >= duration) {
                t.cancel();
                return;
            }
            if (draw != null) draw.accept(c, age);
            if (age >= delay && (age - delay) % every == 0 && onTick != null) onTick.accept(inside(c), (int) ((age - delay) / every));
            age++;
        }).then(() -> {
            if (onEnd != null) onEnd.accept(center.get());
        });
        return this;
    }

    public void stop() {
        if (task != null) task.cancel();
    }

    public List<LivingEntity> inside(Location c) {
        List<LivingEntity> out = new ArrayList<>();
        for (LivingEntity t : ctx.host().targetsOf(ctx.owner())) if (t.isValid() && shape.contains(c, t)) out.add(t);
        return out;
    }
}
