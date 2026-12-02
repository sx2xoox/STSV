package dev.stsv.economy.driver;

import dev.stsv.core.STSVPlugin;
import dev.stsv.core.util.Lang;
import dev.stsv.core.util.Text;
import dev.stsv.core.vehicle.Hauled;
import dev.stsv.core.vehicle.VehicleModule;
import dev.stsv.core.vehicle.VehicleSpec;
import dev.stsv.economy.EcoPlugin;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 조수석 (README "직원", docs/plans/5세대_최종안.md 1.3 · 5세대_기획안.md 1.6): while an owner drives their own 4th or 5th
 * generation vehicle themselves, one of their idle drivers sits beside them (a mannequin of their face in the first free
 * passenger seat, carried with the car as a bus's passengers are). The driver's trait works on the owner's own trip
 * (drivers.yml co-driver.effects: 냉장 · 위험물 전문 cut the contract load's losses, 금고 전문 takes the checkpoint's cargo
 * check, 레이서 pulls away harder, 흥정꾼 gets more at the dock), and it earns half a run's 경력 for every sale at a dock with it
 * aboard. It gets out when the owner leaves the wheel, the vehicle goes, or they log out; then it is idle again. A driver
 * on a run cannot sit here and one sitting here cannot be sent on a run.
 */
final class CoDrivers {

    private final DriverModule module;
    private final EcoPlugin eco;
    /** by owner: who sits beside them */
    private final Map<UUID, Seat> seats = new HashMap<>();
    /** by vehicle: the driver who got out of it last, for a sale made soon after (selling, the owner leaves the cab) */
    private final Map<Long, Recent> recent = new HashMap<>();
    private long ticks;

    private static final class Seat {
        final long driver, vehicle;
        final Mannequin guest;
        long nextLine;
        int lastLine = -1;

        Seat(long driver, long vehicle, Mannequin guest) {
            this.driver = driver;
            this.vehicle = vehicle;
            this.guest = guest;
        }
    }

    private record Recent(long driver, UUID owner, long until) {}

    CoDrivers(DriverModule module, EcoPlugin eco) {
        this.module = module;
        this.eco = eco;
    }

    private VehicleModule vm() {
        return STSVPlugin.get().vehicles();
    }

    /** Whether this driver sits in someone's 조수석 now. */
    boolean seated(long driver) {
        for (Seat s : seats.values()) if (s.driver == driver) return true;
        return false;
    }

    /** The driver beside this owner now, or null. */
    Driver of(UUID owner) {
        Seat s = seats.get(owner);
        return s == null ? null : module.driverOf(s.driver);
    }

    /** Seats one of the owner's idle drivers beside them (they sit at the wheel of their own vehicle): null, or why not (a message key). */
    String seat(Player p, long driverId) {
        VehicleModule vm = vm();
        Driver d = module.driverOf(driverId);
        if (vm == null || d == null || !d.owner().equals(p.getUniqueId())) return "driver.why-not-yours";
        Seat now = seats.get(p.getUniqueId());
        if (now != null && now.driver == driverId) return "driver.co-already";
        if (d.busy() || module.pending(d.id())) return "driver.why-driver-busy";
        VehicleModule.Driven dv = vm.drivenBy(p);
        if (dv == null) return "driver.co-not-driving";
        Hauled h = vm.hauled(dv.id());
        if (h == null || !p.getUniqueId().equals(h.owner())) return "driver.co-not-yours";
        VehicleSpec spec = vm.specOf(dv.itemKey());
        if (spec == null || spec.water() != null || !module.spec().drives(spec.generation())) return "driver.co-generation";
        if (now != null) leave(p.getUniqueId(), false);
        List<Integer> free = vm.freeSeats(dv.id());
        if (free.isEmpty()) return "driver.co-full";
        Mannequin m = DriverScenes.mannequin(p.getLocation(), d.skin(), Lang.raw("driver.co-name", "name", d.name()), eco.getLogger());
        m.setCustomNameVisible(false);   // in the cab: the name is on the owner's bar
        if (!vm.seatGuest(dv.id(), free.getFirst(), m)) {
            m.remove();
            return "driver.co-full";
        }
        Seat s = new Seat(d.id(), dv.id(), m);
        s.nextLine = DriverRide.nextLine(System.currentTimeMillis(), module.ride().buddyMinutes(), ThreadLocalRandom.current().nextDouble());
        seats.put(p.getUniqueId(), s);
        recent.remove(dv.id());
        vm.launchAssist(dv.id(), module.ride().coEffect(d.traits, "racer"));
        String effects = effectWords(d);
        p.sendMessage(Lang.msg(effects.isEmpty() ? "driver.co-seated-plain" : "driver.co-seated", "name", d.name(), "effects", effects));
        p.playSound(p.getLocation(), Sound.BLOCK_IRON_DOOR_CLOSE, 0.5f, 1.3f);
        return null;
    }

    /** What this driver does from the 조수석, in words ("신선 감소 −50% · 출발 가속 +15%"), "" when nothing. */
    String effectWords(Driver d) {
        DriverRide r = module.ride();
        List<String> out = new ArrayList<>();
        for (String t : DriverRide.CO_TRAITS) {
            double v = r.coEffect(d.traits, t);
            if (v <= 0) continue;
            String key = switch (t) {
                case "cold" -> "driver.co-eff-cold";
                case "hazard" -> "driver.co-eff-hazard";
                case "vault" -> "driver.co-eff-vault";
                case "racer" -> "driver.co-eff-racer";
                default -> "driver.co-eff-haggler";
            };
            out.add(Lang.raw(key, "pct", Math.round(v * 100)));
        }
        if (d.traits.stream().anyMatch(pk -> pk.id().equals("buddy"))) out.add(Lang.raw("driver.co-eff-buddy"));
        return String.join(" · ", out);
    }

    /** The owner's driver gets out (they left the wheel, the vehicle went, they asked): idle again. */
    void leave(UUID owner, boolean tell) {
        Seat s = seats.remove(owner);
        if (s == null) return;
        VehicleModule vm = vm();
        if (vm != null) {
            if (s.guest.isValid()) vm.unseatGuest(s.vehicle, s.guest);
            vm.launchAssist(s.vehicle, 0);
        }
        if (s.guest.isValid()) s.guest.remove();
        recent.put(s.vehicle, new Recent(s.driver, owner, System.currentTimeMillis() + module.ride().graceMillis()));
        Player p = Bukkit.getPlayer(owner);
        Driver d = module.driverOf(s.driver);
        if (tell && p != null && d != null) p.sendMessage(Lang.msg("driver.co-left", "name", d.name()));
    }

    /** Every tick: every half second each one beside its owner is looked at (still driving that vehicle, still seated); 말동무 talk. */
    void tick(long now) {
        ticks++;
        if (ticks % 10 != 0) return;
        recent.values().removeIf(r -> r.until() < now);
        VehicleModule vm = vm();
        for (Map.Entry<UUID, Seat> e : List.copyOf(seats.entrySet())) {
            Seat s = e.getValue();
            Player p = Bukkit.getPlayer(e.getKey());
            Driver d = module.driverOf(s.driver);
            VehicleModule.Driven dv = p == null || vm == null ? null : vm.drivenBy(p);
            boolean ok = d != null && !d.busy() && dv != null && dv.id() == s.vehicle && s.guest.isValid() && vm.seatOfGuest(s.vehicle, s.guest) >= 0;
            if (!ok) {
                leave(e.getKey(), p != null && d != null);
                continue;
            }
            if (now >= s.nextLine && d.traits.stream().anyMatch(pk -> pk.id().equals("buddy"))) {
                List<String> lines = module.ride().buddyLines();
                int i = DriverRide.pick(lines.size(), s.lastLine, ThreadLocalRandom.current().nextDouble());
                if (i >= 0) {
                    s.lastLine = i;
                    p.sendMessage(Lang.msg("driver.co-says", "name", d.name(), "line", lines.get(i)));
                }
            }
            if (now >= s.nextLine) s.nextLine = DriverRide.nextLine(now, module.ride().buddyMinutes(), ThreadLocalRandom.current().nextDouble());
        }
    }

    /** The driver in this vehicle's 조수석 now (its owner at the wheel), or null. */
    private Driver aboard(long vehicle) {
        for (Seat s : seats.values()) if (s.vehicle == vehicle) return module.driverOf(s.driver);
        return null;
    }

    /** The driver aboard, or the one who got out of it within the grace (the owner sold it themselves), or null. */
    private Driver aboardOrJustOut(long vehicle, UUID seller) {
        Driver d = aboard(vehicle);
        if (d != null) return seller == null || d.owner().equals(seller) ? d : null;
        Recent r = recent.get(vehicle);
        if (r == null || r.until() < System.currentTimeMillis() || (seller != null && !r.owner().equals(seller))) return null;
        return module.driverOf(r.driver());
    }

    /** A contract load's loss cut on this vehicle (cold: 냉장 전문, hazard: 위험물 전문), 0 = none. */
    double cut(long vehicle, String kind) {
        Driver d = aboard(vehicle);
        return d == null ? 0 : module.ride().coEffect(d.traits, kind);
    }

    /** The name of the 금고 전문 beside the owner of this vehicle (they take the checkpoint's cargo check), or null. */
    String inspector(long vehicle) {
        Driver d = aboard(vehicle);
        return d != null && module.ride().coEffect(d.traits, "vault") > 0 ? d.name() : null;
    }

    /** 흥정꾼's share more on what the owner gets selling this vehicle's load themselves (0 = none). */
    double pay(long vehicle, UUID seller) {
        Driver d = aboardOrJustOut(vehicle, seller);
        return d == null ? 0 : module.ride().coEffect(d.traits, "haggler");
    }

    /** A sale at a dock the owner made with this driver beside them: its share of a run's 경력. */
    Driver sold(long vehicle, UUID seller) {
        Driver d = aboardOrJustOut(vehicle, seller);
        if (d != null && aboard(vehicle) == null) recent.remove(vehicle);   // counted once
        return d;
    }

    /** The owner's bar: "조수석: 김씨 아저씨" (null: nobody). */
    Component bar(Player p) {
        Driver d = of(p.getUniqueId());
        return d == null ? null : Text.mm(Lang.raw("driver.co-bar", "name", d.name()));
    }

    void removeAll() {
        for (UUID u : List.copyOf(seats.keySet())) leave(u, false);
    }
}
