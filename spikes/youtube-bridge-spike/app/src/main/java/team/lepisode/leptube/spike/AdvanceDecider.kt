package team.lepisode.leptube.spike

sealed interface AdvanceAction {
    data object None : AdvanceAction
    data class Launch(val videoId: String) : AdvanceAction
}

/** 유튜브 앱 상태와 대기열을 보고 다음 곡을 지금 열어야 하는지 판단한다. */
class AdvanceDecider(
    private val nearEndMs: Long = 1_000,
    private val settleMs: Long = 3_000,
) {
    private var launchedVideoId: String? = null
    private var launchedAtMs: Long? = null
    private var ourTrackKey: String? = null
    private var advancedFromTrackKey: String? = null

    /** 호출 측이 Launch를 실행했으면 반드시 불러 "연 곡"과 시각을 기록한다. */
    fun onLaunched(videoId: String, nowElapsedMs: Long) {
        launchedVideoId = videoId
        launchedAtMs = nowElapsedMs
        ourTrackKey = null
    }

    fun decide(snapshot: PlayerSnapshot?, queue: List<String>, paused: Boolean, nowElapsedMs: Long): AdvanceAction {
        val settling = launchedAtMs?.let { nowElapsedMs - it < settleMs } ?: false

        // 곡을 연 뒤 settle 시간이 지나고 처음 보이는 곡을 우리가 연 곡으로 기억한다. 대기열이 비어도 기록해야 이후 자동재생 곡을 구분할 수 있다.
        if (!settling && snapshot != null && launchedVideoId != null && ourTrackKey == null) {
            ourTrackKey = snapshot.trackKey
        }

        if (queue.isEmpty() || paused) return AdvanceAction.None
        if (settling) return AdvanceAction.None
        if (snapshot == null) return AdvanceAction.Launch(queue.first())

        // 우리가 연 곡이 아니면 유튜브 자동재생 곡이므로 바로 대기열 곡으로 바꾼다.
        if (snapshot.trackKey != ourTrackKey) return AdvanceAction.Launch(queue.first())

        val nearEnd = snapshot.isPlaying &&
            snapshot.durationMs > 0 &&
            snapshot.durationMs - snapshot.positionMs <= nearEndMs
        if (nearEnd && advancedFromTrackKey != snapshot.trackKey) {
            advancedFromTrackKey = snapshot.trackKey
            return AdvanceAction.Launch(queue.first())
        }
        return AdvanceAction.None
    }
}
