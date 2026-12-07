package team.lepisode.leptube.spike

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper

/** 유튜브 앱의 미디어 세션을 읽고 일시정지·재개·다음을 보낸다. 알림 접근 권한이 있어야 동작한다. */
class YoutubeWatcher(private val context: Context) {
    private val sessionManager = context.getSystemService(MediaSessionManager::class.java)
    private val listenerComponent = ComponentName(context, YoutubeListenerService::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var controller: MediaController? = null
    private var onChange: ((PlayerSnapshot?) -> Unit)? = null

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { attach(it) }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = notifyChange()
        override fun onPlaybackStateChanged(state: PlaybackState?) = notifyChange()
        override fun onSessionDestroyed() {
            SpikeLog.log("유튜브 미디어 세션 종료")
            detach()
            notifyChange()
        }
    }

    fun start(onChange: (PlayerSnapshot?) -> Unit) {
        this.onChange = onChange
        try {
            sessionManager.addOnActiveSessionsChangedListener(sessionsListener, listenerComponent, handler)
            attach(sessionManager.getActiveSessions(listenerComponent))
        } catch (e: SecurityException) {
            SpikeLog.log("알림 접근 권한이 없어 유튜브 상태를 읽을 수 없음: ${e.message}")
        }
    }

    fun stop() {
        runCatching { sessionManager.removeOnActiveSessionsChangedListener(sessionsListener) }
        detach()
        onChange = null
    }

    fun current(nowElapsedMs: Long): PlayerSnapshot? {
        val c = controller ?: return null
        val metadata = c.metadata ?: return null
        val state = c.playbackState
        val title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
        val durationMs = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION)
        val mediaId = metadata.getString(MediaMetadata.METADATA_KEY_MEDIA_ID)
        val isPlaying = state?.state == PlaybackState.STATE_PLAYING
        val positionMs = PositionEstimator.estimate(
            position = state?.position ?: 0,
            lastUpdateElapsedMs = state?.lastPositionUpdateTime ?: nowElapsedMs,
            speed = state?.playbackSpeed ?: 1f,
            isPlaying = isPlaying,
            nowElapsedMs = nowElapsedMs,
        )
        return PlayerSnapshot(
            trackKey = mediaId ?: "$title|$durationMs",
            title = title,
            mediaId = mediaId,
            durationMs = durationMs,
            positionMs = positionMs,
            isPlaying = isPlaying,
        )
    }

    fun pause() = send("일시정지") { it.pause() }
    fun play() = send("재개") { it.play() }
    fun skipToNext() = send("다음") { it.skipToNext() }

    /** 메타데이터와 extras의 모든 키·값. 추천 곡의 영상 ID를 얻을 수 있는지(T9) 확인하는 용도. */
    fun dumpMetadata(): String {
        val c = controller ?: return "(세션 없음)"
        // 유튜브가 넣은 Bundle을 풀다 BadParcelableException 등이 나도 서비스가 죽지 않도록 부분마다 따로 감싼다.
        val parts = mutableListOf<String>()
        parts += safely("metadata") {
            val md = c.metadata ?: return@safely listOf("metadata 없음")
            md.keySet().map { key ->
                val value = md.getText(key)?.toString()
                    ?: md.getLong(key).takeIf { it != 0L }?.toString()
                    ?: md.getBitmap(key)?.let { "bitmap ${it.width}x${it.height}" }
                    ?: "?"
                "$key=$value"
            }
        }
        parts += safely("extras") { c.extras?.let { b -> b.keySet().map { "extras.$it=${b.get(it)}" } } ?: emptyList() }
        parts += safely("state.extras") {
            c.playbackState?.extras?.let { b -> b.keySet().map { "state.extras.$it=${b.get(it)}" } } ?: emptyList()
        }
        parts += safely("queue") { listOf("queueTitle=${c.queueTitle}", "queueSize=${c.queue?.size}") }
        return parts.joinToString(", ")
    }

    private fun safely(label: String, block: () -> List<String>): List<String> =
        try {
            block()
        } catch (e: Exception) {
            listOf("($label 덤프 실패: ${e.javaClass.simpleName} ${e.message})")
        }

    private fun send(label: String, action: (MediaController.TransportControls) -> Unit) {
        val c = controller
        if (c == null) {
            SpikeLog.log("$label 실패: 유튜브 세션 없음")
            return
        }
        action(c.transportControls)
        SpikeLog.log("유튜브에 $label 보냄")
    }

    private fun attach(controllers: List<MediaController>?) {
        val youtube = controllers?.firstOrNull { it.packageName == YOUTUBE_PACKAGE }
        if (youtube?.sessionToken == controller?.sessionToken) return
        detach()
        controller = youtube
        youtube?.registerCallback(callback, handler)
        SpikeLog.log(if (youtube != null) "유튜브 미디어 세션 연결" else "유튜브 미디어 세션 없음")
        notifyChange()
    }

    private fun detach() {
        controller?.unregisterCallback(callback)
        controller = null
    }

    private fun notifyChange() {
        onChange?.invoke(current(android.os.SystemClock.elapsedRealtime()))
    }
}
