package dev.stsv.core.minigame.ability;

import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Everything of the rest of the server that would change a fight, kept off match players. Attribute modifiers of other
 * systems (장신구 move speed, the 지게's and the vehicles' speeds, anything else) are taken off when a player enters and
 * whenever one comes back (once a second), and put back when they leave; the match's own (namespace stsv, key starting
 * ability_) are the only ones a fighter has. All of these are transient, so a crash or relog clears them anyway and
 * their owners put them back on login.
 */
final class Suspend {

    /** The match's own modifier keys start with this (stsv:ability_...). */
    static final String OWN = "ability_";

    private final Map<UUID, List<Saved>> stash = new HashMap<>();

    private record Saved(Attribute attribute, AttributeModifier modifier) {}

    static boolean own(NamespacedKey k) {
        return k.getNamespace().equals("stsv") && k.getKey().startsWith(OWN);
    }

    /**
     * The game's own modifiers (minecraft:sprinting, its potion effects ...) stay: taking minecraft:sprinting off once
     * a second is what made every sprint in a match die within a second.
     */
    static boolean vanilla(NamespacedKey k) {
        return k.getNamespace().equals(NamespacedKey.MINECRAFT);
    }

    /** Takes every foreign modifier off p (stashed to give back). */
    void strip(Player p) {
        List<Saved> saved = stash.computeIfAbsent(p.getUniqueId(), k -> new ArrayList<>());
        for (Attribute a : Registry.ATTRIBUTE) {
            AttributeInstance in = p.getAttribute(a);
            if (in == null) continue;
            for (AttributeModifier m : new ArrayList<>(in.getModifiers())) {
                if (own(m.getKey()) || vanilla(m.getKey())) continue;
                in.removeModifier(m);
                saved.removeIf(s -> s.attribute == a && s.modifier.getKey().equals(m.getKey()));
                saved.add(new Saved(a, m));
            }
        }
    }

    /** Takes the match's own off and gives the stashed ones back. */
    void restore(Player p) {
        for (Attribute a : Registry.ATTRIBUTE) {
            AttributeInstance in = p.getAttribute(a);
            if (in == null) continue;
            for (AttributeModifier m : new ArrayList<>(in.getModifiers())) if (own(m.getKey())) in.removeModifier(m);
        }
        List<Saved> saved = stash.remove(p.getUniqueId());
        if (saved == null) return;
        for (Saved s : saved) {
            AttributeInstance in = p.getAttribute(s.attribute);
            if (in != null && in.getModifier(s.modifier.getKey()) == null) in.addTransientModifier(s.modifier);
        }
    }

    void forget(UUID id) {
        stash.remove(id);
    }
}
