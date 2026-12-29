import static com.desifit.desi_fit.StepCounterDeltaKt.counterDelta;
import static com.desifit.desi_fit.StepCounterDeltaKt.mergedSteps;

// Run with the release Kotlin classes and kotlin-stdlib.jar on the Java classpath.
class StepCounterDeltaTest {
    static void check(int previous, int count, boolean rebooted, int expected) {
        int actual = counterDelta(previous, count, rebooted);
        if (actual != expected) throw new AssertionError(actual + " != " + expected);
    }

    public static void main(String[] args) {
        check(4200, 4200, false, 0);
        check(4200, 4217, false, 17); // First batch after midnight, listener still active
        check(4217, 4223, false, 6);
        check(4223, 3, true, 3);      // Reboot resets the hardware counter
        check(4200, 4572, false, 372); // First batch after a service restart
        check(12, 84, true, 84);       // New boot already exceeded yesterday's value
        check(4200, 3, false, 3);      // Sensor reset without a boot event
        check(4200, 0, true, 0);
        if (mergedSteps(114, 100, 14) != 114) throw new AssertionError("Duplicate overlap");
        if (mergedSteps(114, 100, 50) != 150) throw new AssertionError("Missed gap");
        if (mergedSteps(150, 100, 14) != 150) throw new AssertionError("Late batch");
        if (mergedSteps(2, 0, 5) != 5) throw new AssertionError("New day");
        System.out.println("Step counter checks passed");
    }
}
