package com.desifit.desi_fit

import android.app.*
import android.content.*
import android.hardware.*
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log

private const val RECOVER = "com.desifit.desi_fit.RECOVER_STEPS"

class StepBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        StepCounterService.start(context, retryOnFailure = intent.action != RECOVER)
    }
}

class StepCounterService : Service(), SensorEventListener {
    private val handler = Handler(Looper.getMainLooper())
    private val retry = Runnable { registerSensor() }
    private var registered = false
    private var receivedCounter = false

    companion object {
        private const val TAG = "DesiFitSteps"
        private var running = false
        fun prefs(c: Context) = c.getSharedPreferences("steps", Context.MODE_PRIVATE)
        fun allowed(c: Context) = Build.VERSION.SDK_INT < 29 ||
            c.checkSelfPermission("android.permission.ACTIVITY_RECOGNITION") == 0
        fun enabled(c: Context): Boolean {
            if (!allowed(c)) return false
            val store = prefs(c)
            if (store.contains("trackingRequested")) return store.getBoolean("trackingRequested", false)
            // Earlier versions wrote false only on a failed service/sensor start.
            // Never enable a fresh install without a prior tracking request.
            if (!store.contains("enabled")) return false
            store.edit().putBoolean("trackingRequested", true).remove("enabled").apply()
            return true
        }

        fun enable(c: Context) {
            prefs(c).edit().putBoolean("trackingRequested", true).remove("enabled").apply()
            start(c)
        }
        fun sensor(c: Context): Sensor? {
            val manager = c.getSystemService(Context.SENSOR_SERVICE) as SensorManager
            return manager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
                ?: manager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
        }
        fun start(c: Context, retryOnFailure: Boolean = true) {
            if (!enabled(c) || running) return
            try {
                val intent = Intent(c, StepCounterService::class.java)
                if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(intent)
                else c.startService(intent)
            } catch (error: RuntimeException) {
                Log.w(TAG, "Step service start deferred", error)
                if (retryOnFailure) scheduleRecovery(c)
            }
        }

        private fun scheduleRecovery(c: Context) {
            if (!enabled(c)) return
            val intent = PendingIntent.getBroadcast(c, 10102,
                Intent(c, StepBootReceiver::class.java).setAction(RECOVER), PendingIntent.FLAG_IMMUTABLE)
            val alarms = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + 60_000L, intent)
        }
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!enabled(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        val channel = "step_counter_channel"
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(channel, "Step tracking", NotificationManager.IMPORTANCE_LOW))
            Notification.Builder(this, channel)
        } else Notification.Builder(this)
        startForeground(10101, builder.setContentTitle("DesiFit")
            .setContentText("Counting steps in the background")
            .setSmallIcon(applicationInfo.icon)
            .setContentIntent(PendingIntent.getActivity(this, 0,
                Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .setOngoing(true).build())
        running = true
        registerSensor()
        return START_STICKY
    }

    private fun registerSensor() {
        handler.removeCallbacks(retry)
        if (!enabled(this)) {
            stopSelf()
            return
        }
        if (registered) return
        val manager = getSystemService(SENSOR_SERVICE) as SensorManager
        try {
            for (type in intArrayOf(Sensor.TYPE_STEP_COUNTER, Sensor.TYPE_STEP_DETECTOR)) {
                val sensor = manager.getDefaultSensor(type) ?: continue
                if (manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)) {
                    registered = true
                    return
                }
            }
        } catch (error: RuntimeException) {
            Log.w(TAG, "Step sensor temporarily unavailable", error)
        }
        handler.postDelayed(retry, 30_000L)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        scheduleRecovery(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        val store = prefs(this)
        // A batched event can arrive after midnight for a step taken yesterday.
        val age = (android.os.SystemClock.elapsedRealtimeNanos() - event.timestamp) / 1_000_000
        val day = StepSync.day(System.currentTimeMillis() - age.coerceAtLeast(0))
        val editor = store.edit()
        val delta = if (event.sensor.type == Sensor.TYPE_STEP_COUNTER) {
            val count = event.values[0].toInt()
            val previous = store.getInt("last", count)
            val previousDay = store.getString("lastDay", null)
            editor.putInt("last", count).putString("lastDay", day)
            val gapAcrossDays = !receivedCounter && previousDay != null && day != previousDay
            receivedCounter = true
            counterDelta(previous, count, gapAcrossDays)
        } else {
            // A future counter registration must not count detector events twice.
            editor.remove("last").remove("lastDay")
            1
        }
        StepSync.record(this, day, delta)
        editor.apply()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    override fun onDestroy() {
        running = false
        handler.removeCallbacks(retry)
        (getSystemService(SENSOR_SERVICE) as SensorManager).unregisterListener(this)
        scheduleRecovery(this)
        super.onDestroy()
    }
}

