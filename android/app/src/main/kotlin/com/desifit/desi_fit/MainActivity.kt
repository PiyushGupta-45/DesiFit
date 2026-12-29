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
        StepCounterService.start(this)
        StepRecording.refresh(applicationContext)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 721 && StepCounterService.allowed(this)) {
            StepCounterService.enable(this)
        }
    }
    private val updateChannel = "com.desifit.desi_fit/app_update"

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "desifit/steps")
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "session" -> {
                        StepSync.session(applicationContext, call.argument("owner"),
                            call.argument("origin"), call.argument("token"))
                        if (call.argument<String>("owner") == null) {
                            StepRecording.stop(applicationContext)
                            stopService(Intent(this, StepCounterService::class.java))
                        } else {
                            StepCounterService.start(this)
                            StepRecording.refresh(applicationContext)
                        }
                        result.success(null)
                    }
                    "enable" -> {
                        if (!StepCounterService.allowed(this)) {
                            requestPermissions(arrayOf("android.permission.ACTIVITY_RECOGNITION"), 721)
                        } else {
                            StepCounterService.enable(this)
                        }
                        result.success(null)
                    }
                    "read" -> {
                        val day = call.arguments as? String
                        val data = StepSync.read(applicationContext, day)
                        val requested = StepCounterService.enabled(this)
                        if (requested && hasWindowFocus()) StepCounterService.start(this)
                        data["requested"] = requested
                        data["enabled"] = requested && StepCounterService.registered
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
