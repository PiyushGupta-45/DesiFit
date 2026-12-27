import static com.desifit.desi_fit.StepCounterDeltaKt.counterDelta;

// Run with the release Kotlin classes and kotlin-stdlib.jar on the Java classpath.
class StepCounterDeltaTest {
    static void check(int previous, int count, boolean gapAcrossDays, int expected) {
        int actual = counterDelta(previous, count, gapAcrossDays);
        if (actual != expected) throw new AssertionError(actual + " != " + expected);
    }

    public static void main(String[] args) {
        check(4200, 4200, false, 0);
        check(4200, 4217, false, 17); // First batch after midnight, listener still active
        check(4217, 4223, false, 6);
        check(4223, 3, true, 3);      // Reboot resets the hardware counter
        check(4200, 4217, true, 1);   // Interrupted across dates, unknown split
        check(4200, 4200, true, 0);
        System.out.println("Step counter checks passed");
    }
}
