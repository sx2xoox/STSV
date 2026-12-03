package dev.stsv.economy.event;

import org.junit.jupiter.api.Test;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 사건 (README "사건"): what running events do to the machines and the sea, and the arithmetic of /소식. */
class EventNewsTest {

    static final ZoneId KST = ZoneId.of("Asia/Seoul");

    static long t(int y, int mo, int d, int h, int mi) {
        return ZonedDateTime.of(y, mo, d, h, mi, 0, 0, KST).toInstant().toEpochMilli();
    }

    static ActiveEvent ev(String type, long from, long to, Map<String, String> p) {
        return new ActiveEvent(1, type, from, to, p);
    }

    @Test
    void harvestAndMiningBoomSpeedUpTheirJobsMachinesAndMultiplyCleanly() {
        ActiveEvent harvest = ev("harvest", 0, 100, Map.of("jobs", "[farmer, fisher]", "machine-speed", "1.3"));
        ActiveEvent boom = ev("mining_boom", 0, 100, Map.of("jobs", "[miner, blacksmith]", "machine-speed", "1.4"));
        ActiveEvent shortage = ev("shortage", 0, 100, Map.of("jobs", "cook", "dock-factor", "1.12"));   // names a job, but no machine-speed
        List<ActiveEvent> all = List.of(harvest, boom, shortage);
        assertEquals(1.3, EventNews.machineSpeed(all, 50, "farmer"), 1e-12);
        assertEquals(1.3, EventNews.machineSpeed(all, 50, "fisher"), 1e-12);
        assertEquals(1.4, EventNews.machineSpeed(all, 50, "miner"), 1e-12);
        assertEquals(1, EventNews.machineSpeed(all, 50, "cook"), 1e-12, "품귀 names the job only for the stock market");
        assertEquals(1, EventNews.machineSpeed(all, 50, null), 1e-12, "the press: no job");
        assertEquals(1, EventNews.machineSpeed(all, 100, "farmer"), 1e-12, "over");
        // two at once (an admin's): they multiply
        ActiveEvent more = ev("harvest", 0, 100, Map.of("jobs", "farmer", "machine-speed", "1.5"));
        assertEquals(1.95, EventNews.machineSpeed(List.of(harvest, more), 50, "farmer"), 1e-12);
        // 효과 2배 is gone: nothing sets job-effect any more
        assertEquals(1, EventNews.product(all, 50, "job-effect", "farmer"), 1e-12);
    }

    @Test
    void theTyphoonStopsTheSeaAndTheFullCatchDoublesIt() {
        ActiveEvent typhoon = ev("typhoon", 0, 100, Map.of("school-factor", "0"));
        ActiveEvent full = ev("full_catch", 100, 200, Map.of("school-factor", "2"));
        assertEquals(0, EventNews.schoolFactor(List.of(typhoon, full), 50), 1e-12);
        assertEquals(2, EventNews.schoolFactor(List.of(typhoon, full), 150), 1e-12);
        assertEquals(1, EventNews.schoolFactor(List.of(typhoon, full), 250), 1e-12);
        assertEquals(0, dev.stsv.economy.fishing.SeaEvents.extraRoom(1, 3));
        assertEquals(3, dev.stsv.economy.fishing.SeaEvents.extraRoom(2, 3), "만선: as many again as fish.yml allows");
        assertEquals(0, dev.stsv.economy.fishing.SeaEvents.extraRoom(0, 3), "태풍: none");
    }

    @Test
    void theFullCatchHelpsTheRodsAtSeaToo() {
        ActiveEvent typhoon = ev("typhoon", 0, 100, Map.of("school-factor", "0"));
        ActiveEvent full = ev("full_catch", 100, 200, Map.of("school-factor", "2", "rod-bite", "0.8", "rod-double", "0.15"));
        List<ActiveEvent> both = List.of(typhoon, full);
        assertEquals(1, EventNews.rodBite(both, 50), 1e-12, "태풍: the rods as usual");
        assertEquals(0, EventNews.rodDouble(both, 50), 1e-12);
        assertEquals(0.8, EventNews.rodBite(both, 150), 1e-12, "만선: bites a fifth sooner");
        assertEquals(0.15, EventNews.rodDouble(both, 150), 1e-12, "and now and then a second fish");
        assertEquals(1, EventNews.rodBite(both, 250), 1e-12, "over");
        assertEquals(0, EventNews.rodDouble(both, 250), 1e-12);
        // two at once (an admin's): the waits multiply, the second-fish chances combine (never above 1)
        ActiveEvent more = ev("full_catch", 100, 200, Map.of("rod-bite", "0.5", "rod-double", "0.5"));
        assertEquals(0.4, EventNews.rodBite(List.of(full, more), 150), 1e-12);
        assertEquals(1 - 0.85 * 0.5, EventNews.rodDouble(List.of(full, more), 150), 1e-12);
        assertEquals(0.1, EventNews.rodBite(List.of(ev("x", 0, 10, Map.of("rod-bite", "0.01"))), 5), 1e-12, "never quite instant");

        // the shipped 만선: a modest boost for the rods (the nets get twice the schools)
        var c = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(java.nio.file.Path.of(System.getProperty("stsv.content"))
                .resolve("economy/events.yml").toFile());
        List<String> problems = new java.util.ArrayList<>();
        var spec = EventSpec.parse(c, problems).get("full_catch");
        assertEquals(List.of(), problems);
        double bite = spec.number("rod-bite", 1), twice = spec.number("rod-double", 0);
        assertEquals(0.8, bite, 1e-9);
        assertEquals(0.15, twice, 1e-9);
        assertEquals(1, EventSpec.parse(c, problems).get("typhoon").number("rod-bite", 1), 1e-9, "태풍 leaves the rods alone");

        // where: the schools' seas (every ocean), never a river or water underground
        assertEquals(true, dev.stsv.economy.fishing.SeaEvents.sea("minecraft:deep_lukewarm_ocean", false, null));
        assertEquals(false, dev.stsv.economy.fishing.SeaEvents.sea("minecraft:river", false, null));
        assertEquals(false, dev.stsv.economy.fishing.SeaEvents.sea("minecraft:ocean", true, null), "underground water: no");
        assertEquals(false, dev.stsv.economy.fishing.SeaEvents.sea(null, false, null));
        // the hook's wait range scaled, at least a tick, in order
        org.junit.jupiter.api.Assertions.assertArrayEquals(new int[] {80, 480}, dev.stsv.economy.fishing.SeaEvents.scaleWait(new int[] {100, 600}, bite));
        org.junit.jupiter.api.Assertions.assertArrayEquals(new int[] {1, 1}, dev.stsv.economy.fishing.SeaEvents.scaleWait(new int[] {1, 1}, 0.1));
        // the module's switch: set by the running events, off elsewhere and once they stop
        dev.stsv.economy.fishing.SeaEvents.rod(bite, twice);
        assertEquals(0.8, dev.stsv.economy.fishing.SeaEvents.rodBite(true), 1e-12);
        assertEquals(1, dev.stsv.economy.fishing.SeaEvents.rodBite(false), 1e-12, "not at sea");
        assertEquals(0.15, dev.stsv.economy.fishing.SeaEvents.rodDouble(true), 1e-12);
        assertEquals(0, dev.stsv.economy.fishing.SeaEvents.rodDouble(false), 1e-12);
        dev.stsv.economy.fishing.SeaEvents.clear();
        assertEquals(1, dev.stsv.economy.fishing.SeaEvents.rodBite(true), 1e-12);
        assertEquals(0, dev.stsv.economy.fishing.SeaEvents.rodDouble(true), 1e-12);
    }

    @Test
    void theLogKeepsTheLastTenNewestFirst() {
        String log = "";
        for (int i = 1; i <= 12; i++) log = EventNews.appendLog(log, "사건 " + i, 10);
        List<String> lines = EventNews.lines(log);
        assertEquals(10, lines.size());
        assertEquals("사건 12", lines.getFirst());
        assertEquals("사건 3", lines.getLast());
        assertEquals(List.of("한 줄 둘째 줄"), EventNews.lines(EventNews.appendLog(null, "한 줄\n둘째 줄", 10)), "one line each");
    }

    @Test
    void theScheduleOfTheOtherGatherings() {
        // 장날 every 5 days (bus.yml market.every)
        assertEquals(0, EventNews.daysToMarket(d -> d % 5 == 0, 10, 30), "today");
        assertEquals(3, EventNews.daysToMarket(d -> d % 5 == 0, 12, 30));
        assertEquals(-1, EventNews.daysToMarket(d -> false, 12, 30));
        // 버스 대축제: Saturday (6) 20~21 o'clock. 2026-11-25 is a Wednesday
        assertEquals(t(2026, 11, 28, 20, 0), EventNews.nextWeekly(t(2026, 11, 25, 12, 0), KST, 6, 20, 21));
        assertEquals(t(2026, 11, 28, 20, 0), EventNews.nextWeekly(t(2026, 11, 28, 20, 30), KST, 6, 20, 21), "on now: this one");
        assertEquals(t(2026, 12, 5, 20, 0), EventNews.nextWeekly(t(2026, 11, 28, 21, 0), KST, 6, 20, 21), "just over: next week");
        // 낚시대회: every hour on the hour
        assertEquals(t(2026, 11, 25, 13, 0), EventNews.nextHour(t(2026, 11, 25, 12, 7), KST));
        assertEquals(t(2026, 11, 25, 13, 0), EventNews.nextHour(t(2026, 11, 25, 12, 0), KST));
    }
}
