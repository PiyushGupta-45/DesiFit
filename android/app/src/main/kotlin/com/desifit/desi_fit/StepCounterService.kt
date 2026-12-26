package com.desifit.desi_fit

import android.app.*
import android.content.*
import android.hardware.*
import android.os.Build

class StepBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (StepCounterService.enabled(context)) StepCounterService.start(context)
    }
}

class StepCounterService : Service(), SensorEventListener {
    companion object {
        fun prefs(c: Context) = c.getSharedPreferences("steps", Context.MODE_PRIVATE)
        fun allowed(c: Context) = Build.VERSION.SDK_INT < 29 ||
            c.checkSelfPermission("android.permission.ACTIVITY_RECOGNITION") == 0
        fun enabled(c: Context) = prefs(c).getBoolean("enabled", false) && allowed(c)
        fun sensor(c: Context): Sensor? {
            val manager = c.getSystemService(Context.SENSOR_SERVICE) as SensorManager
            return manager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
                ?: manager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
        }
        fun start(c: Context): Boolean {
            if (!allowed(c) || sensor(c) == null) return false
            return try {
                val intent = Intent(c, StepCounterService::class.java)
                if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(intent)
                else c.startService(intent)
                true
            } catch (_: RuntimeException) { false }
        }
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val sensor = sensor(this)
        if (sensor == null || !enabled(this)) {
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
        if (!(getSystemService(SENSOR_SERVICE) as SensorManager)
                .registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)) {
            prefs(this).edit().putBoolean("enabled", false).apply()
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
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
            when {
                count < previous -> count
                previousDay != null && day != previousDay -> {
                    // Never carry an unobserved interval across midnight.
                    // A cumulative sensor cannot split that interval by date.
                    (count - previous).coerceAtMost(1)
                }
                else -> count - previous
            }
        } else 1
        StepSync.record(this, day, delta)
        editor.apply()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    override fun onDestroy() {
        (getSystemService(SENSOR_SERVICE) as SensorManager).unregisterListener(this)
        super.onDestroy()
    }
}

