package team.lepisode.leptube.spike

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/** 대기열을 들고 250ms마다 다음 곡을 열지 판단하는 포그라운드 서비스. 서버 명령은 adb 브로드캐스트로 흉내 낸다. */
class SpikeService : Service() {
    companion object {
        const val EXTRA_IDS = "ids"
        const val EXTRA_DELAYED_ADD = "delayedAddId"
        private const val PREFIX = "team.lepisode.leptube.spike."
        const val ACTION_ADD = PREFIX + "ADD"
        const val ACTION_ADD_FIRST = PREFIX + "ADD_FIRST"
        const val ACTION_PAUSE = PREFIX + "PAUSE"
        const val ACTION_RESUME = PREFIX + "RESUME"
        const val ACTION_SKIP = PREFIX + "SKIP"
        const val ACTION_VOLUME = PREFIX + "VOLUME"
        private const val CHANNEL_ID = "spike"
        private const val TICK_MS = 250L
        private const val DELAYED_ADD_MS = 30_000L

        @Volatile
        var queueView: List<String> = emptyList()
            private set
    }

    private val handler = Handler(Looper.getMainLooper())
    private val queue = ArrayDeque<String>()
    private val decider = AdvanceDecider()
    private lateinit var watcher: YoutubeWatcher
    private var paused = false
    private var lastTrackKey: String? = null
    private var lastPlaying: Boolean? = null
    private var lastLaunchedId: String? = null
    private var lastConfirmedKey: String? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private val tick = object : Runnable {
        override fun run() {
            step()
            handler.postDelayed(this, TICK_MS)
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_ADD -> intent.getStringExtra("id")?.let { addLast(it, "adb") }
                ACTION_ADD_FIRST -> intent.getStringExtra("id")?.let {
                    queue.addFirst(it)
                    SpikeLog.log("우선예약: $it")
                    publishQueue()
                }
                ACTION_PAUSE -> {
                    paused = true
                    watcher.pause()
                }
                ACTION_RESUME -> {
                    paused = false
                    watcher.play()
                }
                ACTION_SKIP -> skip()
                ACTION_VOLUME -> setVolume(intent.getIntExtra("level", -1))
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startAsForeground()
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "leptube:spike")
            .apply { acquire() }
        watcher = YoutubeWatcher(this)
        watcher.start { }
        val filter = IntentFilter().apply {
            listOf(ACTION_ADD, ACTION_ADD_FIRST, ACTION_PAUSE, ACTION_RESUME, ACTION_SKIP, ACTION_VOLUME).forEach(::addAction)
        }
        ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        handler.post(tick)
        SpikeLog.log("시험 서비스 시작")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.getStringArrayListExtra(EXTRA_IDS)?.let { ids ->
            queue.clear()
            queue.addAll(ids)
            paused = false
            SpikeLog.log("대기열 설정: $ids")
            publishQueue()
        }
        intent?.getStringExtra(EXTRA_DELAYED_ADD)?.let { id ->
            SpikeLog.log("30초 뒤 대기열에 추가 예약: $id")
            handler.postDelayed({ addLast(id, "30초 예약") }, DELAYED_ADD_MS)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        watcher.stop()
        unregisterReceiver(receiver)
        wakeLock?.release()
        queueView = emptyList()
        SpikeLog.log("시험 서비스 중지")
        super.onDestroy()
    }

    private fun step() {
        val now = SystemClock.elapsedRealtime()
        val snapshot = watcher.current(now)
        logChanges(snapshot)
        val action = decider.decide(snapshot, queue.toList(), paused, now)
        logConfirmation(snapshot)
        if (action is AdvanceAction.Launch) {
            SpikeLog.log("다음 곡 열기 판단: ${action.reason} (지금 곡: ${snapshot?.title ?: "없음"}, ${snapshot?.positionMs}/${snapshot?.durationMs}ms)")
            launchFirst(snapshot)
        }
    }

    private fun launchFirst(current: PlayerSnapshot?) {
        val id = queue.removeFirstOrNull() ?: return
        publishQueue()
        YoutubeLauncher.launch(this, id)
        lastLaunchedId = id
        decider.onLaunched(id, current?.trackKey, SystemClock.elapsedRealtime())
    }

    /** 연 곡이 실제로 유튜브에 떴는지 로그로 남긴다. 안드로이드 12는 백그라운드 열기를 막아도 예외를 내지 않아서 이 로그로만 구분할 수 있다. */
    private fun logConfirmation(snapshot: PlayerSnapshot?) {
        val confirmed = decider.confirmedTrackKey
        if (confirmed != null && confirmed != lastConfirmedKey) {
            val idMatch = when (snapshot?.mediaId) {
                null -> "mediaId 없음"
                lastLaunchedId -> "mediaId 일치"
                else -> "mediaId 불일치(${snapshot.mediaId})"
            }
            SpikeLog.log("우리 곡 확인: \"${snapshot?.title}\" key=$confirmed 연 ID=$lastLaunchedId ($idMatch)")
        }
        lastConfirmedKey = confirmed
    }

    private fun skip() {
        if (queue.isNotEmpty()) {
            SpikeLog.log("건너뛰기: 대기열 첫 곡 열기")
            launchFirst(watcher.current(SystemClock.elapsedRealtime()))
        } else {
            SpikeLog.log("건너뛰기: 대기열 비어 있어 유튜브 다음 곡")
            watcher.skipToNext()
        }
    }

    private fun addLast(id: String, source: String) {
        queue.addLast(id)
        SpikeLog.log("대기열 추가($source): $id")
        publishQueue()
    }

    private fun setVolume(level: Int) {
        if (level !in 0..100) {
            SpikeLog.log("볼륨 값이 잘못됨: $level (0~100)")
            return
        }
        val audio = getSystemService(AudioManager::class.java)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val target = Math.round(max * level / 100f)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        SpikeLog.log("볼륨 $level% → $target/$max")
    }

    private fun logChanges(snapshot: PlayerSnapshot?) {
        if (snapshot?.trackKey != lastTrackKey) {
            lastTrackKey = snapshot?.trackKey
            if (snapshot == null) {
                SpikeLog.log("곡 정보 없음")
            } else {
                SpikeLog.log("곡 바뀜: \"${snapshot.title}\" 길이=${snapshot.durationMs}ms key=${snapshot.trackKey}")
                SpikeLog.log("메타데이터: ${watcher.dumpMetadata()}")
            }
        }
        if (snapshot?.isPlaying != lastPlaying) {
            lastPlaying = snapshot?.isPlaying
            SpikeLog.log("재생 상태: ${if (snapshot?.isPlaying == true) "재생 중" else "멈춤"} 위치=${snapshot?.positionMs}ms")
        }
    }

    private fun publishQueue() {
        queueView = queue.toList()
    }

    private fun startAsForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "재생 시험", NotificationManager.IMPORTANCE_LOW))
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("leptube 재생 시험 중")
            .setOngoing(true)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, 1, notification, type)
    }
}
