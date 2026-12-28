package com.desifit.desi_fit

// A restart of the app does not reset Android's cumulative counter. Attribute
// the increment (never the whole baseline) to the sensor event's local day.
internal fun counterDelta(previous: Int, count: Int, rebooted: Boolean): Int =
    if (rebooted || count < previous) count else count - previous
