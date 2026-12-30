package home.phonelock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

/** When the low-battery alert fires, and when it may fire again. */
public class BatteryTest {
    private static final int ALERT_AT = 15;

    private boolean alerted;

    /** Feeds one battery reading through the same steps as the receiver; returns 1 if it alerts, else 0. */
    private int reading(int level, boolean charging) {
        if (Battery.rearms(level, ALERT_AT)) {
            alerted = false;
            return 0;
        }
        if (!Battery.alertDue(level, ALERT_AT, charging, alerted)) return 0;

        alerted = true;
        return 1;
    }

    @Test
    public void aChargerThatKeepsCuttingOutAlertsOnce() {
        int alerts = 0;
        for (int level = 15; level > 5; level--) {
            alerts += reading(level, false);
            alerts += reading(level, true);
        }
        assertEquals(1, alerts);
    }

    @Test
    public void aRealChargeAllowsTheNextAlert() {
        assertEquals(1, reading(15, false));
        assertEquals(0, reading(20, true));
        assertEquals("20% is not clearly above 15%", 0, reading(15, false));

        assertEquals(0, reading(21, true));
        assertEquals(1, reading(15, false));
    }

    @Test
    public void lowWhileChargingWaitsUntilTheChargerIsOff() {
        assertEquals(0, reading(10, true));
        assertEquals(1, reading(10, false));
    }

    @Test
    public void neverAlertsWhenTurnedOff() {
        assertFalse(Battery.alertDue(1, 0, false, false));
    }
}
