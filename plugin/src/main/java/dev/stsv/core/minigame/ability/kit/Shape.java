package dev.stsv.core.minigame.ability.kit;

import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

/**
 * Where an area or telegraph is, round its centre (a location: for cones and lines the start). Judged with
 * {@link Shapes} on the ground plane with a height band.
 */
public sealed interface Shape {

    boolean contains(Location center, Location at, double halfWidth);

    default boolean contains(Location center, LivingEntity e) {
        return contains(center, e.getLocation(), e.getWidth() / 2);
    }

    /** Points along its edge for drawing (every step blocks). */
    void outline(Location center, double step, java.util.function.Consumer<Location> point);

    /** Its size for a ground decal (the circle's radius, the line's length). */
    double reach();

    static Shape circle(double r) {
        return new Circle(r);
    }

    static Shape ring(double inner, double outer) {
        return new Ring(inner, outer);
    }

    /** A cone along dir (only its x, z count), half angle in degrees. */
    static Shape cone(Vector dir, double halfAngle, double length) {
        return new Cone(dir.clone().setY(0), halfAngle, length);
    }

    /** A line from the centre along dir (x, z) of length, half width w. */
    static Shape line(Vector dir, double length, double w) {
        return new Line(dir.clone().setY(0), length, w);
    }

    record Circle(double r) implements Shape {
        public boolean contains(Location c, Location at, double hw) {
            return Shapes.inHeight(c.getY(), at.getY()) && Shapes.inCircle(c.getX(), c.getZ(), r, at.getX(), at.getZ(), hw);
        }

        public void outline(Location c, double step, java.util.function.Consumer<Location> point) {
            int n = Math.max(8, (int) Math.ceil(2 * Math.PI * r / step));
            for (int i = 0; i < n; i++) {
                double a = 2 * Math.PI * i / n;
                point.accept(c.clone().add(Math.cos(a) * r, 0, Math.sin(a) * r));
            }
        }

        public double reach() {
            return r;
        }
    }

    record Ring(double inner, double outer) implements Shape {
        public boolean contains(Location c, Location at, double hw) {
            return Shapes.inHeight(c.getY(), at.getY()) && Shapes.inRing(c.getX(), c.getZ(), inner, outer, at.getX(), at.getZ(), hw);
        }

        public void outline(Location c, double step, java.util.function.Consumer<Location> point) {
            new Circle(inner).outline(c, step, point);
            new Circle(outer).outline(c, step, point);
        }

        public double reach() {
            return outer;
        }
    }

    record Cone(Vector dir, double half, double length) implements Shape {
        public boolean contains(Location c, Location at, double hw) {
            return Shapes.inHeight(c.getY(), at.getY()) && Shapes.inCone(c.getX(), c.getZ(), dir.getX(), dir.getZ(), half, length, at.getX(), at.getZ(), hw);
        }

        public void outline(Location c, double step, java.util.function.Consumer<Location> point) {
            double base = Math.atan2(dir.getZ(), dir.getX()), h = Math.toRadians(half);
            for (double t = 0; t <= length; t += step) {
                point.accept(c.clone().add(Math.cos(base - h) * t, 0, Math.sin(base - h) * t));
                point.accept(c.clone().add(Math.cos(base + h) * t, 0, Math.sin(base + h) * t));
            }
            int n = Math.max(4, (int) Math.ceil(2 * h * length / step));
            for (int i = 0; i <= n; i++) {
                double a = base - h + 2 * h * i / n;
                point.accept(c.clone().add(Math.cos(a) * length, 0, Math.sin(a) * length));
            }
        }

        public double reach() {
            return length;
        }
    }

    record Line(Vector dir, double length, double w) implements Shape {
        Vector unit() {
            return dir.lengthSquared() < 1e-9 ? new Vector(0, 0, 1) : dir.clone().normalize();
        }

        public boolean contains(Location c, Location at, double hw) {
            Vector u = unit();
            return Shapes.inHeight(c.getY(), at.getY())
                    && Shapes.onLine(c.getX(), c.getZ(), c.getX() + u.getX() * length, c.getZ() + u.getZ() * length, w, at.getX(), at.getZ(), hw);
        }

        public void outline(Location c, double step, java.util.function.Consumer<Location> point) {
            Vector u = unit(), side = new Vector(-u.getZ(), 0, u.getX()).multiply(w);
            for (double t = 0; t <= length; t += step) {
                Location m = c.clone().add(u.clone().multiply(t));
                point.accept(m.clone().add(side));
                point.accept(m.clone().subtract(side));
            }
        }

        public double reach() {
            return length;
        }
    }
}
