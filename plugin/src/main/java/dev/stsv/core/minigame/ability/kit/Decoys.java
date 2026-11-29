package dev.stsv.core.minigame.ability.kit;

import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * The match's clones ({@link Clone}): who owns each, and what a hit on it does. A decoy is a target for its owner's
 * enemies (their swings, bolts, projectiles and areas hit it), but a hit never hurts it: it goes to its owner's
 * callback (분신술사: it explodes). A stand-in is the other kind: a clone that shows a real player to some viewers
 * (환영술사), and a hit on it is a hit on that player.
 */
public final class Decoys {

    public record Decoy(UUID owner, LivingEntity entity, BiConsumer<LivingEntity, Hit.Kind> onHit) {}

    private final Map<UUID, Decoy> decoys = new HashMap<>();
    private final Map<UUID, LivingEntity> standIns = new HashMap<>();

    public void add(Decoy d) {
        decoys.put(d.entity().getUniqueId(), d);
    }

    public void standIn(Entity proxy, LivingEntity real) {
        standIns.put(proxy.getUniqueId(), real);
    }

    public Decoy decoy(Entity e) {
        return e == null ? null : decoys.get(e.getUniqueId());
    }

    /** The real entity a stand-in shows, or null. */
    public LivingEntity real(Entity e) {
        return e == null ? null : standIns.get(e.getUniqueId());
    }

    public void remove(Entity e) {
        decoys.remove(e.getUniqueId());
        standIns.remove(e.getUniqueId());
    }

    /** Every living decoy not owned by owner (their enemies' clones). */
    public List<LivingEntity> others(UUID owner) {
        List<LivingEntity> out = new ArrayList<>();
        decoys.values().removeIf(d -> !d.entity().isValid());
        standIns.values().removeIf(e -> !e.isValid());
        for (Decoy d : decoys.values()) if (!d.owner().equals(owner)) out.add(d.entity());
        return out;
    }

    public List<Decoy> of(UUID owner) {
        List<Decoy> out = new ArrayList<>();
        for (Decoy d : decoys.values()) if (d.owner().equals(owner) && d.entity().isValid()) out.add(d);
        return out;
    }

    public void clear() {
        decoys.clear();
        standIns.clear();
    }
}
