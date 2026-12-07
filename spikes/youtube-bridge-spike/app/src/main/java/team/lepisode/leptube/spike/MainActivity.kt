package team.lepisode.leptube.spike

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var permissionStatus: TextView
    private lateinit var queueStatus: TextView
    private lateinit var logView: TextView
    private lateinit var idsInput: EditText

    private val refresh = object : Runnable {
        override fun run() {
            renderStatus()
            handler.postDelayed(this, 1_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        permissionStatus = findViewById(R.id.permissionStatus)
        queueStatus = findViewById(R.id.queueStatus)
        logView = findViewById(R.id.logView)
        idsInput = findViewById(R.id.idsInput)

        findViewById<Button>(R.id.notificationAccessButton).setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        findViewById<Button>(R.id.overlayButton).setOnClickListener {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        findViewById<Button>(R.id.batteryButton).setOnClickListener {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        }
        findViewById<Button>(R.id.startButton).setOnClickListener {
            val ids = parseIds()
            if (ids.isEmpty()) {
                SpikeLog.log("영상 ID를 한 줄에 하나씩 입력하세요")
                return@setOnClickListener
            }
            startSpike(Intent(this, SpikeService::class.java).putStringArrayListExtra(SpikeService.EXTRA_IDS, ArrayList(ids)))
        }
        findViewById<Button>(R.id.stopButton).setOnClickListener {
            stopService(Intent(this, SpikeService::class.java))
        }
        findViewById<Button>(R.id.delayedAddButton).setOnClickListener {
            val id = parseIds().firstOrNull()
            if (id == null) {
                SpikeLog.log("추가할 영상 ID를 첫 줄에 입력하세요")
                return@setOnClickListener
            }
            startSpike(Intent(this, SpikeService::class.java).putExtra(SpikeService.EXTRA_DELAYED_ADD, id))
        }

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        }
    }

    override fun onResume() {
        super.onResume()
        handler.post(refresh)
    }

    override fun onPause() {
        handler.removeCallbacks(refresh)
        super.onPause()
    }

    private fun startSpike(intent: Intent) {
        ContextCompat.startForegroundService(this, intent)
    }

    /** 줄마다 영상 ID 또는 유튜브 링크를 받아 11자리 영상 ID로 바꾼다. */
    private fun parseIds(): List<String> {
        val linkPattern = Regex("(?:v=|youtu\\.be/|shorts/)([A-Za-z0-9_-]{11})")
        val idPattern = Regex("^[A-Za-z0-9_-]{11}$")
        return idsInput.text.lines().map(String::trim).mapNotNull { line ->
            linkPattern.find(line)?.groupValues?.get(1) ?: line.takeIf { idPattern.matches(it) }
        }
    }

    private fun renderStatus() {
        val listener = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        val overlay = Settings.canDrawOverlays(this)
        val battery = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        permissionStatus.text = "알림 접근 ${mark(listener)}   다른 앱 위에 표시 ${mark(overlay)}   배터리 예외 ${mark(battery)}"
        queueStatus.text = "대기열: ${SpikeService.queueView.ifEmpty { listOf("(비어 있음)") }.joinToString(", ")}"
        logView.text = SpikeLog.lines.asReversed().joinToString("\n")
    }

    private fun mark(ok: Boolean) = if (ok) "O" else "X"
}
