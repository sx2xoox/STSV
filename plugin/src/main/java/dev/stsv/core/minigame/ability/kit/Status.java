package dev.stsv.core.minigame.ability.kit;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Crowd control and marks on everyone in a match, with diminishing returns on the hard kinds ({@link Diminishing}).
 *
 * <ul>
 *   <li>stun: cannot move, attack or use skills (stars over the head)</li>
 *   <li>freeze: a stun that looks like ice / stopped time</li>
 *   <li>root: cannot move or jump; can still attack and use skills (vines at the feet)</li>
 *   <li>knock-up: thrown up, cannot act until it lands or the time is over</li>
 *   <li>slow: slower by a fraction (soft: no diminishing, the strongest one counts)</li>
 *   <li>silence: no skills (soft)</li>
 *   <li>mark: a named tag an ability puts on a target and reads back (soft, nothing else)</li>
 * </ul>
 * Movement is taken away with transient attribute modifiers in the stsv:ability_ namespace (gone on a relog or crash,
 * and stripped by the match on the way out), so nothing outlives the match.
 */
public final class Status {

    public static final NamespacedKey MOVE = new NamespacedKey("stsv", "ability_cc_move");
    public static final NamespacedKey JUMP = new NamespacedKey("stsv", "ability_cc_jump");

    public enum Hard { STUN, FREEZE, ROOT, KNOCKUP }

    private static final class State {
        final Diminishing dr = new Diminishing();
        Hard hard;
        long hardUntil;
        long slowUntil, silenceUntil;
        double slow;
        final Map<String, Long> marks = new HashMap<>();
        double appliedMove = Double.NaN;
        boolean appliedJump;
    }

    private final Map<UUID, State> states = new HashMap<>();
    private final Map<UUID, LivingEntity> who = new HashMap<>();
    private long now;

    private State of(LivingEntity e) {
        who.put(e.getUniqueId(), e);
        return states.computeIfAbsent(e.getUniqueId(), k -> new State());
    }

    /**
     * A hard CC: returns how many ticks it really lasts (0: resisted by diminishing returns). A knock-up also throws
     * the target up by power (blocks a tick).
     */
    public int hard(LivingEntity t, Hard kind, int ticks) {
        State s = of(t);
        long end = s.dr.apply(now, ticks);
        int got = (int) Math.max(0, end - now);
        if (got <= 0) return 0;
        if (s.hard == null || s.hardUntil <= now || kind != Hard.ROOT) s.hard = kind;
        s.hardUntil = end;
        if (kind != Hard.ROOT && kind != Hard.KNOCKUP) t.setVelocity(new Vector(0, Math.min(0, t.getVelocity().getY()), 0));
        return got;
    }

    public int stun(LivingEntity t, int ticks) {
        return hard(t, Hard.STUN, ticks);
    }

    public int freeze(LivingEntity t, int ticks) {
        return hard(t, Hard.FREEZE, ticks);
    }

    public int root(LivingEntity t, int ticks) {
        return hard(t, Hard.ROOT, ticks);
    }

    public int knockUp(LivingEntity t, double power, int ticks) {
        int got = hard(t, Hard.KNOCKUP, ticks);
        double f = got <= 0 ? 0.4 : 1;          // resisted: a little hop only
        t.setVelocity(t.getVelocity().setY(power * f));
        return got;
    }

    /** Slower by fraction (0.3 = 30 % slower) for ticks; the strongest slow running wins. */
    public void slow(LivingEntity t, int ticks, double fraction) {
        State s = of(t);
        if (s.slowUntil <= now || fraction >= s.slow) {
            s.slow = Math.clamp(fraction, 0, 0.9);
        }
        s.slowUntil = Math.max(s.slowUntil, now + ticks);
    }

    public void silence(LivingEntity t, int ticks) {
        State s = of(t);
        s.silenceUntil = Math.max(s.silenceUntil, now + Math.min(ticks, Diminishing.MAX_TICKS));
    }

    public void mark(LivingEntity t, String key, int ticks) {
        of(t).marks.put(key, now + ticks);
    }

    public boolean marked(LivingEntity t, String key) {
        State s = states.get(t.getUniqueId());
        Long u = s == null ? null : s.marks.get(key);
        return u != null && u > now;
    }

    public void unmark(LivingEntity t, String key) {
        State s = states.get(t.getUniqueId());
        if (s != null) s.marks.remove(key);
    }

    private Hard hardNow(UUID id) {
        State s = states.get(id);
        return s == null || s.hardUntil <= now ? null : s.hard;
    }

    public boolean canMove(LivingEntity t) {
        return hardNow(t.getUniqueId()) == null;
    }

    /** Attack and use the weapon. */
    public boolean canAct(LivingEntity t) {
        Hard h = hardNow(t.getUniqueId());
        return h == null || h == Hard.ROOT;
    }

    public boolean canCast(LivingEntity t) {
        State s = states.get(t.getUniqueId());
        return canAct(t) && (s == null || s.silenceUntil <= now);
    }

    public boolean hardCc(LivingEntity t) {
        return hardNow(t.getUniqueId()) != null;
    }

    /** Ticks left of the hard CC on t (0 = none). */
    public int hardLeft(LivingEntity t) {
        State s = states.get(t.getUniqueId());
        return s == null ? 0 : (int) Math.max(0, s.hardUntil - now);
    }

    /** Ends every CC on t (a cleanse, a rewind). Diminishing stays. */
    public void cleanse(LivingEntity t) {
        State s = states.get(t.getUniqueId());
        if (s == null) return;
        s.dr.clear(now);
        s.hardUntil = now;
        s.slowUntil = now;
        s.silenceUntil = now;
        apply(t, s);
    }

    /** Once a tick (the match calls it): modifiers in place, the looks of each state. */
    public void tick(long tick) {
        now = tick;
        for (Iterator<Map.Entry<UUID, State>> it = states.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, State> e = it.next();
            LivingEntity t = who.get(e.getKey());
            if (t == null || !t.isValid()) {
                it.remove();
                who.remove(e.getKey());
                continue;
            }
            State s = e.getValue();
            apply(t, s);
            if (tick % 4 == 0) looks(t, s);
        }
    }

    private void apply(LivingEntity t, State s) {
        Hard h = s.hardUntil > now ? s.hard : null;
        double move = h != null && h != Hard.KNOCKUP ? -1 : s.slowUntil > now ? -s.slow : 0;
        boolean jump = h == Hard.STUN || h == Hard.FREEZE || h == Hard.ROOT;
        if (move != s.appliedMove) {
            set(t, Attribute.MOVEMENT_SPEED, MOVE, move);
            s.appliedMove = move;
        }
        if (jump != s.appliedJump) {
            set(t, Attribute.JUMP_STRENGTH, JUMP, jump ? -1 : 0);
            s.appliedJump = jump;
        }
        if (h == Hard.STUN || h == Hard.FREEZE) {
            Vector v = t.getVelocity();
            if (Math.abs(v.getX()) + Math.abs(v.getZ()) > 0.02) t.setVelocity(new Vector(0, Math.min(v.getY(), 0), 0));
        }
    }

    private static void set(LivingEntity t, Attribute a, NamespacedKey key, double v) {
        AttributeInstance in = t.getAttribute(a);
        if (in == null) return;
        in.removeModifier(key);
        if (v != 0) in.addTransientModifier(new AttributeModifier(key, v, AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.ANY));
    }

    private void looks(LivingEntity t, State s) {
        Hard h = s.hardUntil > now ? s.hard : null;
        Location head = t.getLocation().add(0, t.getHeight() + 0.35, 0);
        if (h == Hard.STUN || h == Hard.KNOCKUP) {
            double a = now * 0.5;
            for (int i = 0; i < 3; i++) {
                double b = a + i * Math.PI * 2 / 3;
                t.getWorld().spawnParticle(Particle.DUST, head.clone().add(Math.cos(b) * 0.45, 0, Math.sin(b) * 0.45), 1, 0, 0, 0, 0,
                        new Particle.DustOptions(Color.fromRGB(0xFFE066), 0.9f));
            }
        } else if (h == Hard.FREEZE) {
            t.getWorld().spawnParticle(Particle.SNOWFLAKE, t.getLocation().add(0, 1, 0), 2, 0.3, 0.5, 0.3, 0);
        } else if (h == Hard.ROOT) {
            t.getWorld().spawnParticle(Particle.DUST, t.getLocation().add(0, 0.15, 0), 4, 0.35, 0.05, 0.35, 0,
                    new Particle.DustOptions(Color.fromRGB(0x4E8A2E), 1.1f));
        }
        if (s.slowUntil > now && h == null) {
            t.getWorld().spawnParticle(Particle.DUST, t.getLocation().add(0, 0.1, 0), 1, 0.25, 0.02, 0.25, 0,
                    new Particle.DustOptions(Color.fromRGB(0x9FC7E8), 0.8f));
        }
        if (s.silenceUntil > now) {
            t.getWorld().spawnParticle(Particle.SMOKE, head, 2, 0.15, 0.05, 0.15, 0);
        }
    }

    /** Takes every modifier off t and forgets it (out of the match). */
    public void forget(LivingEntity t) {
        set(t, Attribute.MOVEMENT_SPEED, MOVE, 0);
        set(t, Attribute.JUMP_STRENGTH, JUMP, 0);
        states.remove(t.getUniqueId());
        who.remove(t.getUniqueId());
    }

    public void forgetAll() {
        for (LivingEntity t : who.values()) if (t.isValid()) {
            set(t, Attribute.MOVEMENT_SPEED, MOVE, 0);
            set(t, Attribute.JUMP_STRENGTH, JUMP, 0);
        }
        states.clear();
        who.clear();
    }

    /** Players only: a stunned player cannot use what is in their hand either (the match asks this). */
    public boolean blocked(Player p) {
        return !canAct(p);
    }
}
