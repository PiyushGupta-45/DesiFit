package com.desifit.desi_fit

// The counter is cumulative since boot. Only an interrupted registration
// spanning two dates leaves the first delta without a reliable day.
internal fun counterDelta(previous: Int, count: Int, gapAcrossDays: Boolean): Int =
    when {
        count < previous -> count
        gapAcrossDays -> (count - previous).coerceAtMost(1)
        else -> count - previous
    }
