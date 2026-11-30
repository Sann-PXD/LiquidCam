package com.liquidcam

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color as AColor
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Catat crash ke file; pada pembukaan berikutnya isinya ditampilkan di layar
        val crashLog = File(filesDir, "crash.txt")
        val oldCrash: String? = try { if (crashLog.exists()) crashLog.readText() else null } catch (e: Exception) { null }
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try { crashLog.writeText(Log.getStackTraceString(e)) } catch (x: Throwable) { }
            prev?.uncaughtException(t, e)
        }

        enableEdgeToEdge(SystemBarStyle.dark(AColor.TRANSPARENT), SystemBarStyle.dark(AColor.TRANSPARENT))
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            var crash by remember { mutableStateOf(oldCrash) }
            val report = crash
            var ok by remember { mutableStateOf(granted()) }
            val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { ok = granted() }
            LaunchedEffect(Unit) {
                if (!ok) ask.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO, Manifest.permission.ACCESS_FINE_LOCATION))
            }
            if (report != null) {
                CrashView(report) {
                    try { crashLog.delete() } catch (e: Exception) { }
                    crash = null
                }
            } else if (ok) {
                val scope = rememberCoroutineScope()
                val cam = remember { Cam(this@MainActivity, this@MainActivity, scope).also { it.start() } }
                CamScreen(cam)
            } else Box(Modifier.fillMaxSize().background(BG), Alignment.Center) { Text("Izin kamera diperlukan", color = W) }
        }
    }

    private fun granted() = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
}
