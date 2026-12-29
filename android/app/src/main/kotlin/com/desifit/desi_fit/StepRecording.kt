package com.desifit.desi_fit

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.fitness.FitnessLocal
import com.google.android.gms.fitness.LocalRecordingClient
import com.google.android.gms.fitness.data.LocalDataType
import com.google.android.gms.fitness.data.LocalField
import com.google.android.gms.fitness.request.LocalDataReadRequest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

// Play services records on-device even when the launcher removes our process.
// Use local-day windows, not a rolling 24-hour total.
object StepRecording {
    private val type = LocalDataType.TYPE_STEP_COUNT_DELTA
    private val handler = Handler(Looper.getMainLooper())
    private const val TAG = "DesiFitRecording"
    private var generation = 0
    private var activeOwner: String? = null

    fun stop(c: Context) {
        generation++
        activeOwner = null
        handler.removeCallbacksAndMessages(null)
        val prefs = StepCounterService.prefs(c)
        if (!prefs.contains("recordingOwner")) return
        prefs.edit().remove("recordingOwner").remove("recordingStart")
            .remove("recordingBase").remove("lastReadDay").apply()
        FitnessLocal.getLocalRecordingClient(c).unsubscribe(type)
    }

    fun refresh(c: Context) {
        try {
            subscribe(c)
        } catch (error: RuntimeException) {
            Log.w(TAG, "Recording unavailable, retaining hardware sensor", error)
        }
    }

    private fun subscribe(c: Context) {
        if (!StepCounterService.enabled(c)) return
        val prefs = StepCounterService.prefs(c)
        val owner = prefs.getString("owner", null)?.takeIf { it.isNotEmpty() } ?: return
        val version = LocalRecordingClient.LOCAL_RECORDING_CLIENT_MIN_VERSION_CODE
        if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(c, version)
            != ConnectionResult.SUCCESS) return
        val client = FitnessLocal.getLocalRecordingClient(c)
        val id = ++generation
        handler.removeCallbacksAndMessages(null)
        if (activeOwner == owner) {
            read(c, client, owner, id)
            return
        }
        val start = System.currentTimeMillis()
        val base = StepSync.checkpoint(c, owner, StepSync.day(start))
        client.subscribe(type).addOnSuccessListener {
            if (generation != id || prefs.getString("owner", null) != owner) return@addOnSuccessListener
            if (prefs.getString("recordingOwner", null) != owner) {
                prefs.edit().putString("recordingOwner", owner)
                    .putLong("recordingStart", start).putInt("recordingBase", base)
                    .remove("lastReadDay").apply()
            }
            activeOwner = owner
            Log.i(TAG, "On-device recording subscribed")
            read(c, client, owner, id)
        }.addOnFailureListener {
            Log.w(TAG, "Recording unavailable, retaining hardware sensor", it)
        }
    }

    private fun read(c: Context, client: LocalRecordingClient, owner: String, id: Int,
                     retry: Boolean = true) {
        if (id != generation || !StepCounterService.allowed(c)) return
        try {
            queryDays(c, client, owner, id)
        } catch (error: RuntimeException) {
            Log.w(TAG, "Local recording read unavailable", error)
        }
        if (retry) handler.postDelayed({ read(c, client, owner, id, false) }, 30_000L)
    }

    private fun queryDays(c: Context, client: LocalRecordingClient, owner: String, id: Int) {
        val prefs = StepCounterService.prefs(c)
        val start = prefs.getLong("recordingStart", 0L)
        if (start <= 0L) return
        val zone = ZoneId.systemDefault()
        val now = Instant.now()
        val today = now.atZone(zone).toLocalDate()
        val first = Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
        val last = prefs.getString("lastReadDay", null)?.let { LocalDate.parse(it) } ?: first
        val begin = maxOf(first, minOf(today, last), today.minusDays(9))
        if (begin > today) return
        var remaining = (today.toEpochDay() - begin.toEpochDay() + 1).toInt()
        for (index in 0 until remaining) {
            val date = begin.plusDays(index.toLong())
            val from = maxOf(start, date.atStartOfDay(zone).toInstant().toEpochMilli())
            val until = minOf(now.toEpochMilli(), date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
            if (until - from < 1000) continue
            val request = LocalDataReadRequest.Builder().aggregate(type)
                .bucketByTime(1, TimeUnit.DAYS)
                .setTimeRange(from, until, TimeUnit.MILLISECONDS).build()
            client.readData(request).addOnSuccessListener { response ->
                if (id != generation || prefs.getString("owner", null) != owner) return@addOnSuccessListener
                val steps = response.buckets.flatMap { it.dataSets }.flatMap { it.dataPoints }.sumOf {
                    it.getValue(LocalField.FIELD_STEPS).asInt()
                }
                val baseline = if (date == first) prefs.getInt("recordingBase", 0) else 0
                StepSync.reconcile(c, owner, date.toString(), baseline, steps)
                if (--remaining == 0) {
                    prefs.edit().putString("lastReadDay", today.toString()).apply()
                    Log.i(TAG, "Local step history reconciled")
                }
            }.addOnFailureListener { Log.w(TAG, "Could not read step history", it) }
        }
    }
}
