package com.desifit.desi_fit

import android.app.*
import android.content.*
import android.hardware.*
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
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
    private val bootId by lazy {
        Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, -1)
    }

    companion object {
        private const val TAG = "DesiFitSteps"
        private var running = false
        var registered = false
            private set
        fun canScheduleExact(c: Context) = Build.VERSION.SDK_INT < 31 ||
            c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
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
        fun start(c: Context, retryOnFailure: Boolean = true, renew: Boolean = false) {
            if (!enabled(c) || (running && !renew) || prefs(c).getString("owner", null) == "") return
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
            if (!enabled(c) || prefs(c).getString("owner", null) == "") return
            val intent = PendingIntent.getBroadcast(c, 10102,
                Intent(c, StepBootReceiver::class.java).setAction(RECOVER), PendingIntent.FLAG_IMMUTABLE)
            val alarms = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            if (canScheduleExact(c)) {
                try {
                    alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                        SystemClock.elapsedRealtime() + 750L, intent)
                    return
                } catch (_: SecurityException) {
                    // Special access can be revoked between checking and scheduling.
                }
            }
            alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + 5_000L, intent)
        }
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!enabled(this) || prefs(this).getString("owner", null) == "") {
            stopSelf()
            return START_NOT_STICKY
        }
        val channel = "step_counter_channel"
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(channel, "Step tracking", NotificationManager.IMPORTANCE_LOW))
            Notification.Builder(this, channel)
        } else Notification.Builder(this)
        val notification = builder.setContentTitle("DesiFit")
            .setContentText("Connecting to step sensor")
            .setSmallIcon(R.drawable.ic_steps)
            .setContentIntent(PendingIntent.getActivity(this, 0,
                Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .setOnlyAlertOnce(true).setOngoing(true)
        try {
            startForeground(10101, notification.build())
        } catch (error: RuntimeException) {
            Log.w(TAG, "Android blocked foreground tracking", error)
            stopSelf()
            return START_NOT_STICKY
        }
        notificationBuilder = notification
        running = true
        StepSync.resume(applicationContext)
        registerSensor()
        return START_STICKY
    }

    private lateinit var notificationBuilder: Notification.Builder

    private fun registerSensor() {
        handler.removeCallbacks(retry)
        if (!enabled(this)) {
            stopSelf()
            return
        }
        if (registered) {
            showStatus()
            return
        }
        val manager = getSystemService(SENSOR_SERVICE) as SensorManager
        for (type in intArrayOf(Sensor.TYPE_STEP_COUNTER, Sensor.TYPE_STEP_DETECTOR)) {
            try {
                val sensor = manager.getDefaultSensor(type) ?: continue
                if (manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)) {
                    registered = true
                    break
                }
            } catch (error: RuntimeException) {
                Log.w(TAG, "Sensor $type unavailable", error)
            }
        }
        showStatus()
        if (!registered) handler.postDelayed(retry, 30_000L)
    }

    private fun showStatus() {
        val text = if (registered) "Step sensor connected" else "Sensor unavailable • retrying"
        getSystemService(NotificationManager::class.java).notify(10101,
            notificationBuilder.setContentText(text).build())
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        start(applicationContext, retryOnFailure = false, renew = true)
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
            val rebooted = store.contains("last") && bootId >= 0 &&
                store.getInt("counterBoot", bootId) != bootId
            editor.putInt("last", count).putInt("counterBoot", bootId)
            counterDelta(previous, count, rebooted)
        } else {
            // A future counter registration must not count detector events twice.
            editor.remove("last").remove("counterBoot")
            1
        }
        StepSync.record(this, day, delta)
        editor.apply()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    override fun onDestroy() {
        val recover = running
        running = false
        registered = false
        handler.removeCallbacks(retry)
        (getSystemService(SENSOR_SERVICE) as SensorManager).unregisterListener(this)
        super.onDestroy()
        if (recover) {
            start(applicationContext, retryOnFailure = false)
            scheduleRecovery(applicationContext)
        }
    }
}

