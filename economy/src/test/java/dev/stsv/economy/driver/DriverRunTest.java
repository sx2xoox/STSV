package dev.stsv.economy.driver;

import dev.stsv.economy.dock.Dock;
import dev.stsv.economy.dock.DockLayout;
import dev.stsv.economy.dock.Payday;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A run's timing (the real round trip x the driver's time) and what it pays (the dock's pay without 장신구 x the share). */
class DriverRunTest {

    @Test
    void aRunTakesTheRoundTripTimesTheDriversTime() {
        DriverSpec s = DriverSpecTest.spec();
        // a 1톤 (8 blocks/s) to a dock 7,000 blocks away: 14,000 / 8 = 1,750 s + 3 minutes handling = 1,930 s
        long round = s.roundTripMillis(7000, 8);
        assertEquals(1_930_000, round);
        DriverSpec.Grade c = s.grades().get("C");
        double time = s.timeMultiplier(4, c, c.mid(), 0, List.of(), 7000, false, false);
        assertEquals(1.688, time, 1e-9);
        long len = DriverSpec.runMillis(round, time);
        assertEquals(Math.round(1_930_000 * 1.688), len);
        long started = 1_000_000, eta = started + len;
        // it sells half way and is back at the end
        assertEquals(started + len / 2, DriverRun.sellAt(started, eta));
        DriverRun r = new DriverRun(0, UUID.randomUUID(), 1, 2, "stsv:light_truck", 4, "dock", "본사", "서해", 9, 7000, started,
                DriverRun.sellAt(started, eta), eta, 0.448, time, DriverRun.Status.RUNNING, 0, 0);
        assertEquals(r.sell(), r.nextAt());
        DriverRun sold = r.sold(179_200, 2);
        assertEquals(DriverRun.Status.ARRIVED, sold.status());
        assertEquals(eta, sold.nextAt());
        assertEquals(179_200, sold.paid());
        DriverRun forced = r.dueNow(started + 10);
        assertEquals(started + 10, forced.sell());
        assertEquals(started + 10, forced.eta());
        assertEquals(DriverRun.Status.RETURNED, sold.ended(DriverRun.Status.RETURNED).status());
        assertTrue(!DriverRun.Status.RETURNED.open() && DriverRun.Status.ARRIVED.open());
    }

    @Test
    void theOwnerGetsTheSharesOfWhatDrivingItThereWouldPay() {
        DriverSpec s = DriverSpecTest.spec();
        DriverSpec.Grade c = s.grades().get("C");
        // promised 400,000, the dock's road pays +10%: driving it yourself 440,000 (without anyone's 장신구)
        long dockPay = Payday.of(400_000, 1.1, 0).total();
        assertEquals(440_000, dockPay);
        double factor = s.payFactor(s.ratio(4, c, c.mid(), 0), List.of(), false);
        assertEquals(197_120, DriverSpec.share(dockPay, factor));
        // a 흥정꾼 gets 6% more on top of the share
        assertEquals(Math.round(440_000 * 0.448 * 1.06), DriverSpec.share(dockPay, s.payFactor(0.448, List.of(DriverSpec.Pick.of("haggler")), false)));
        // no cap: a share over 100% pays more than the dock
        assertEquals(604_560, DriverSpec.share(dockPay, 1.374));
        assertEquals(0, DriverSpec.share(dockPay, -1));
    }

    @Test
    void theCarParkHasSixBaysBetweenItsLines() {
        // a terminal facing south (+z): its right hand is -x
        Dock t = new Dock("본사", DockLayout.Kind.TERMINAL, "world", 100, 64, 200, 0, "", 0);
        List<double[]> bays = DriverModule.parkingBays(t);
        assertEquals(6, bays.size());
        for (int i = 0; i < bays.size(); i++) {
            double[] b = bays.get(i);
            assertEquals(64, b[1], 1e-9, "on the apron");
            assertEquals(200.5 + 23, b[2], 1e-9, "the middle of the painted bays (z 20 ~ 26)");
            assertEquals(100.5 + 10 - 4 * i, b[0], 1e-9, "half way between two lines");
        }
    }
}
