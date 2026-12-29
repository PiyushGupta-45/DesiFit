package com.desifit.desi_fit

// A restart of the app does not reset Android's cumulative counter. Attribute
// the increment (never the whole baseline) to the sensor event's local day.
internal fun counterDelta(previous: Int, count: Int, rebooted: Boolean): Int =
    if (rebooted || count < previous) count else count - previous

// The two sources observe the same walk. Both start at a common checkpoint.
internal fun mergedSteps(native: Int, baseline: Int, recorded: Int): Int =
    maxOf(native, baseline + recorded)
