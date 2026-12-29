package com.desifit.desi_fit

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import com.it_nomads.fluttersecurestorage.FlutterSecureStorage
import com.it_nomads.fluttersecurestorage.FlutterSecureStorageConfig
import com.it_nomads.fluttersecurestorage.SecurePreferencesCallback
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

// The service and activity share a process. Never persist bearer tokens here.
object StepSync {
    private val dateKey = Regex("""\d{4}-\d{2}-\d{2}""")
    private val worker = Executors.newSingleThreadScheduledExecutor()
    private var task: ScheduledFuture<*>? = null
    private var upload: Runnable? = null
    private var retrySeconds = 5L
    private val cloud = mutableMapOf<String, Int>()
    private val ownCounts = mutableMapOf<String, Int>()
    private var generation = 0
    private var restore = true
    private var restoringSession = false
    private var historyChanged = false

    // A boot receiver or sticky restart can run before Flutter exists. Read
    // the same encrypted login as AuthState, without duplicating credentials.
    @Synchronized
    fun resume(c: Context, attempt: Int = 0) {
        if (upload != null || restoringSession) return
        val owner = StepCounterService.prefs(c).getString("owner", null)
        if (owner.isNullOrEmpty()) return
        restoringSession = true
        val id = generation
        fun finish(token: String?, origin: String?) {
            synchronized(this) {
                if (generation != id) return
                restoringSession = false
                if (token != null && origin != null) {
                    session(c, owner, origin, token)
                } else if (attempt < 3) {
                    worker.schedule({
                        synchronized(this) {
                            if (generation == id) resume(c, attempt + 1)
                        }
                    }, 30L, TimeUnit.SECONDS)
                }
            }
        }
        worker.execute {
            try {
                val origin = c.assets.open("flutter_assets/config/app.env").bufferedReader().useLines { lines ->
                    lines.map { it.trim() }.first { it.startsWith("API_ORIGIN=") }
                        .substringAfter('=').trim().trimEnd('/')
                }
                require(origin.startsWith("https://"))
                val storage = FlutterSecureStorage(c)
                val config = FlutterSecureStorageConfig(mapOf<String, Any>(
                    "resetOnError" to "false", "migrateOnAlgorithmChange" to "false"))
                storage.initialize(config, object : SecurePreferencesCallback<Void> {
                    override fun onSuccess(result: Void?) {
                        val token = runCatching {
                            val jwt = storage.read(storage.addPrefixToKey("jwt_token")) ?: return@runCatching null
                            val payload = Base64.decode(jwt.split('.')[1], Base64.URL_SAFE or Base64.NO_WRAP)
                            // Only select the local queue. The server authenticates every request.
                            jwt.takeIf { JSONObject(String(payload, Charsets.UTF_8)).getString("sub") == owner }
                        }.getOrNull()
                        finish(token, origin)
                    }
                    override fun onError(error: Exception) = finish(null, null)
                })
            } catch (_: Exception) {
                finish(null, null)
            }
        }
    }

    fun day(time: Long = System.currentTimeMillis()) =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(time))

    private fun local(c: Context, owner: String) =
        c.getSharedPreferences("steps_$owner", Context.MODE_PRIVATE)

    @Synchronized
    fun session(c: Context, owner: String?, origin: String?, token: String?) {
        task?.cancel(false)
        task = null
        upload = null
        retrySeconds = 5L
        restoringSession = false
        generation++
        cloud.clear()
        ownCounts.clear()
        restore = true
        val sensor = StepCounterService.prefs(c)
        val old = sensor.getString("owner", null)
        val edit = sensor.edit()
        if (owner == null || token == null) {
            edit.putString("owner", "").remove("last").apply()
            return
        }
        val store = local(c, owner)
        if (old == null) {
            // Import the previous version's unsynced date keys once.
            val migration = store.edit()
            for ((key, value) in sensor.all) {
                if (dateKey.matches(key) && value is Int) {
                    migration.putInt(key, value)
                    edit.remove(key)
                }
            }
            if (!migration.commit()) return
        } else if (old != owner) edit.remove("last")
        edit.putString("owner", owner).apply()
        if (origin.isNullOrEmpty()) return
        val device = store.getString("device", null) ?: UUID.randomUUID().toString()
            .replace("-", "").also { store.edit().putString("device", it).apply() }
        val id = generation
        val endpoint = "$origin/api/v1/steps/$device"
        upload = Runnable {
            var failed = false
            try {
                sync(store, endpoint, token, id)
            } catch (_: Exception) {
                // A failed, malformed or timed-out response never acknowledges a day.
                failed = true
            }
            synchronized(this) {
                if (generation != id) return@Runnable
                task = null
                if (!failed) retrySeconds = 5L
                if (restore || store.all.keys.any(dateKey::matches)) {
                    scheduleUpload(retrySeconds)
                    if (failed) retrySeconds = (retrySeconds * 2).coerceAtMost(300L)
                }
            }
        }
        scheduleUpload(0L)
    }

    // Called under the StepSync lock. Coalesce walks into five-second batches
    // and leave no recurring timer running after the queue has drained.
    private fun scheduleUpload(delaySeconds: Long = 5L) {
        val job = upload ?: return
        if (task == null) task = worker.schedule(job, delaySeconds, TimeUnit.SECONDS)
    }

    @Synchronized
    fun checkpoint(c: Context, owner: String, date: String): Int {
        val store = local(c, owner)
        val base = ownCounts[date] ?: if (store.getString("active", null) == date)
            store.getInt("base", 0) else 0
        return maxOf(base, store.getInt(date, 0))
    }

    @Synchronized
    fun reconcile(c: Context, owner: String, date: String, baseline: Int, recorded: Int) {
        if (StepCounterService.prefs(c).getString("owner", null) != owner) return
        val store = local(c, owner)
        val current = checkpoint(c, owner, date)
        val native = store.getInt("native_$date", current)
        val total = mergedSteps(native, baseline, recorded)
        if (total <= current) return
        store.edit().putInt("native_$date", native).putInt(date, total).apply()
        historyChanged = true
        scheduleUpload()
    }

    @Synchronized
    fun record(c: Context, date: String, delta: Int) {
        val owner = StepCounterService.prefs(c).getString("owner", null)
        if (owner == null) {
            val legacy = StepCounterService.prefs(c)
            legacy.edit().putInt(date, legacy.getInt(date, 0) + delta).apply()
            return
        }
        if (owner.isEmpty() || delta <= 0) return
        val store = local(c, owner)
        val current = checkpoint(c, owner, date)
        val native = store.getInt("native_$date", current) + delta
        val edit = store.edit()
        if (native < current) {
            edit.putInt("native_$date", native).apply()
            return
        }
        edit.remove("native_$date")
        if (native == current) {
            edit.apply()
            return
        }
        edit.putInt(date, native).apply()
        scheduleUpload()
    }

    @Synchronized
    fun read(c: Context, key: String?): MutableMap<String, Any?> {
        val result = mutableMapOf<String, Any?>()
        result["restoring"] = restore
        val owner = StepCounterService.prefs(c).getString("owner", null) ?: return result
        val store = local(c, owner)
        val active = store.getString("active", null)
        val today = day()
        if (active != null && active != today) {
            store.edit().remove("active").remove("base").remove("total").apply()
        }
        val keys = if (key == null || historyChanged) cloud.keys + store.all.keys.filter(dateKey::matches) + today
            else setOf(key)
        historyChanged = false
        for (date in keys) {
            val current = active == date && date == today
            val base = ownCounts[date] ?: if (current) store.getInt("base", 0) else 0
            val total = cloud[date] ?: if (current) store.getInt("total", 0) else 0
            result[date] = total + (store.getInt(date, base) - base).coerceAtLeast(0)
        }
        return result
    }

    private fun sync(store: SharedPreferences, endpoint: String, token: String, id: Int) {
        val pending = synchronized(this) {
            if (id != generation) return
            store.all.filterKeys(dateKey::matches).entries.take(31).associate { it.key to it.value as Int }
        }
        if (pending.isNotEmpty()) {
            val reply = request(endpoint, token, JSONObject(pending))
            accept(store, reply, pending, id)
        }
        if (synchronized(this) { id == generation && restore }) {
            accept(store, request(endpoint, token, null), emptyMap(), id)
        }
    }

    @Synchronized
    private fun accept(store: SharedPreferences, days: JSONObject, sent: Map<String, Int>, id: Int) {
        if (id != generation) return
        val edit = store.edit()
        val today = day()
        for (date in days.keys()) {
            if (!dateKey.matches(date)) continue
            val row = days.getJSONObject(date)
            val own = row.getInt("own")
            val total = row.getInt("total")
            if (own < (sent[date] ?: 0) || total < own) continue
            cloud[date] = total
            ownCounts[date] = own
            // Retain only today's checkpoint for offline increments after a restart.
            if (date == today) {
                edit.putString("active", today).putInt("base", own).putInt("total", total)
            }
            if (sent.containsKey(date) && store.getInt(date, -1) == sent[date]) edit.remove(date)
        }
        edit.apply()
        if (sent.isEmpty()) restore = false
    }

    private fun request(endpoint: String, token: String, body: JSONObject?): JSONObject {
        val conn = URL(endpoint).openConnection() as HttpURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 10000
            conn.readTimeout = 15000
            conn.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                conn.requestMethod = "PUT"
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            check(conn.responseCode == 200)
            return JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).getJSONObject("days")
        } finally {
            conn.disconnect()
        }
    }
}
