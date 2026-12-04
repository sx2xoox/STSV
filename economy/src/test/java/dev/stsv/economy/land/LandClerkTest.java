package dev.stsv.economy.land;

import dev.stsv.economy.dock.DockClerks;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.persistence.PersistentDataContainer;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Land protection and the 터미널 · 하역장 clerks: they stand on the server's land, so a player without the land bypass
 * (anyone but an op) had the right-click stopped by {@link LandModule#onEntityInteract} before the clerk heard it. Only
 * an entity carrying the clerk's mark is let through; any other mannequin or armor stand is still protected.
 */
class LandClerkTest {

    private static final NamespacedKey CLERK = new NamespacedKey("economy", "dock_clerk");

    private static PersistentDataContainer pdc(Map<NamespacedKey, Object> values) {
        return (PersistentDataContainer) Proxy.newProxyInstance(PersistentDataContainer.class.getClassLoader(),
                new Class<?>[]{PersistentDataContainer.class}, (proxy, m, args) -> switch (m.getName()) {
                    case "get" -> values.get((NamespacedKey) args[0]);
                    case "has" -> values.containsKey((NamespacedKey) args[0]);
                    case "isEmpty" -> values.isEmpty();
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> throw new UnsupportedOperationException(m.getName());
                });
    }

    private static <T extends Entity> T entity(Class<T> type, Map<NamespacedKey, Object> tags) {
        PersistentDataContainer c = pdc(tags);
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, m, args) -> switch (m.getName()) {
            case "getPersistentDataContainer" -> c;
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> type.getSimpleName();
            default -> throw new UnsupportedOperationException(m.getName());
        }));
    }

    @Test
    void theClerksAreFreeToTalkToOnAnyLand() {
        assertTrue(LandModule.freeToTouch(entity(Mannequin.class, Map.of(CLERK, "t:qa터미널"))), "a terminal clerk");
        assertTrue(LandModule.freeToTouch(entity(Mannequin.class, Map.of(CLERK, "d:부두"))), "a dock clerk");
        assertTrue(DockClerks.isClerk(entity(Mannequin.class, Map.of(CLERK, "t:x"))));
    }

    @Test
    void nothingElseIsLetThrough() {
        assertFalse(LandModule.freeToTouch(entity(Mannequin.class, new HashMap<>())), "someone's own mannequin");
        assertFalse(LandModule.freeToTouch(entity(ArmorStand.class, new HashMap<>())), "an armor stand");
        assertFalse(LandModule.freeToTouch(entity(Mannequin.class, Map.of(CLERK, "x"))), "a mark that is not a clerk's");
        assertFalse(LandModule.freeToTouch(entity(Mannequin.class, Map.of(CLERK, "t:"))), "a mark without a name");
        assertFalse(LandModule.freeToTouch(entity(Mannequin.class, Map.of(new NamespacedKey("economy", "other"), "t:x"))), "another mark");
        assertFalse(DockClerks.isClerk(null));
    }
}
