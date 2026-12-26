package com.desifit.desi_fit

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import java.io.File

class MainActivity : FlutterActivity() {
    override fun onResume() {
        super.onResume()
        if (StepCounterService.enabled(this)) StepCounterService.start(this)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 721 && StepCounterService.allowed(this)) {
            StepCounterService.prefs(this).edit().putBoolean("enabled", true).apply()
            if (!StepCounterService.start(this)) {
                StepCounterService.prefs(this).edit().putBoolean("enabled", false).apply()
            }
        }
    }
    private val updateChannel = "com.desifit.desi_fit/app_update"

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "desifit/steps")
            .setMethodCallHandler { call, result ->
                val prefs = StepCounterService.prefs(this)
                when (call.method) {
                    "session" -> {
                        StepSync.session(applicationContext, call.argument("owner"),
                            call.argument("origin"), call.argument("token"))
                        result.success(null)
                    }
                    "enable" -> {
                        if (!StepCounterService.allowed(this)) {
                            requestPermissions(arrayOf("android.permission.ACTIVITY_RECOGNITION"), 721)
                        } else {
                            prefs.edit().putBoolean("enabled", true).apply()
                            if (!StepCounterService.start(this)) {
                                prefs.edit().putBoolean("enabled", false).apply()
                            }
                        }
                        result.success(null)
                    }
                    "read" -> {
                        val day = call.arguments as? String
                        val data = StepSync.read(applicationContext, day)
                        data["enabled"] = StepCounterService.enabled(this)
                        data["supported"] = StepCounterService.sensor(this) != null
                        result.success(data)
                    }
                    else -> result.notImplemented()
                }
            }
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, updateChannel)
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "canRequestPackageInstalls" -> result.success(
                        Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                            packageManager.canRequestPackageInstalls(),
                    )
                    "openInstallUnknownAppsSettings" -> {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:$packageName"),
                                ),
                            )
                        }
                        result.success(null)
                    }
                    "cleanupDownloadedApks" -> {
                        File(filesDir, "ota_update").listFiles()
                            ?.filter { it.extension.equals("apk", ignoreCase = true) }
                            ?.forEach { it.delete() }
                        result.success(null)
                    }
                    else -> result.notImplemented()
                }
            }
    }
}
