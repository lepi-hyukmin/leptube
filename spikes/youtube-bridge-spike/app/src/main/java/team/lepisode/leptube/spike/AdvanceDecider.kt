package team.lepisode.leptube.spike

sealed interface AdvanceAction {
    data object None : AdvanceAction
    data class Launch(val videoId: String, val reason: LaunchReason) : AdvanceAction
}

enum class LaunchReason {
    /** 유튜브에 재생 중인 곡이 없다. */
    NO_PLAYER,
    /** 우리 곡이 끝나기 직전이다. */
    NEAR_END,
    /** 우리 곡이 끝나 멈췄다(끝나기 직전 구간을 놓친 경우). */
    ENDED,
    /** 우리가 연 곡이 아닌 유튜브 자동재생 곡이 나오고 있다. */
    AUTOPLAY,
    /** 곡을 열었지만 확인 제한 시간 안에 유튜브에 아무 곡도 보이지 않았다. */
    LAUNCH_UNCONFIRMED,
}

/** 유튜브 앱 상태와 대기열을 보고 다음 곡을 지금 열어야 하는지 판단한다. */
class AdvanceDecider(
    private val nearEndMs: Long = 1_000,
    private val settleMs: Long = 3_000,
    private val confirmTimeoutMs: Long = 15_000,
) {
    private var launchedVideoId: String? = null
    private var launchedAtMs: Long? = null
    private var preLaunchTrackKey: String? = null
    private var ourTrackKey: String? = null
    private var advancedFromTrackKey: String? = null

    /** 우리가 연 곡으로 확인된 곡의 키. 아직 확인 전이면 null. */
    val confirmedTrackKey: String?
        get() = ourTrackKey

    /**
     * 호출 측이 Launch를 실행했으면 반드시 불러 "연 곡"과 시각을 기록한다.
     * preLaunchTrackKey: 열기 직전에 유튜브에 보이던 곡의 키(없으면 null). 이 곡이 계속 보이는 동안은 우리 곡으로 등록하지 않는다.
     */
    fun onLaunched(videoId: String, preLaunchTrackKey: String?, nowElapsedMs: Long) {
        launchedVideoId = videoId
        launchedAtMs = nowElapsedMs
        this.preLaunchTrackKey = preLaunchTrackKey
        ourTrackKey = null
    }

    fun decide(snapshot: PlayerSnapshot?, queue: List<String>, paused: Boolean, nowElapsedMs: Long): AdvanceAction {
        val launchedAt = launchedAtMs
        val sinceLaunch = launchedAt?.let { nowElapsedMs - it }
        val settling = sinceLaunch != null && sinceLaunch < settleMs
        val unconfirmed = launchedVideoId != null && ourTrackKey == null

        // 연 곡 확인: settle 뒤 열기 전과 다른 곡이 보이면 우리 곡이다. 제한 시간이 지나면 지금 보이는 곡을 우리 곡으로 본다.
        // 대기열이 비어 있어도 기록해야 이후 자동재생 곡을 구분할 수 있다.
        if (unconfirmed && !settling && snapshot != null &&
            (snapshot.trackKey != preLaunchTrackKey || sinceLaunch!! >= confirmTimeoutMs)
        ) {
            ourTrackKey = snapshot.trackKey
        }

        if (queue.isEmpty() || paused) return AdvanceAction.None
        if (settling) return AdvanceAction.None

        if (launchedVideoId != null && ourTrackKey == null) {
            // 아직 연 곡이 확인되지 않았다. 제한 시간까지는 기다리고, 그래도 아무 곡도 없으면 다음 곡으로 넘어간다.
            if (sinceLaunch!! < confirmTimeoutMs) return AdvanceAction.None
            if (snapshot == null) return AdvanceAction.Launch(queue.first(), LaunchReason.LAUNCH_UNCONFIRMED)
        }

        if (snapshot == null) return AdvanceAction.Launch(queue.first(), LaunchReason.NO_PLAYER)

        // 우리가 연 곡이 아니면 유튜브 자동재생 곡이므로 바로 대기열 곡으로 바꾼다.
        if (snapshot.trackKey != ourTrackKey) return AdvanceAction.Launch(queue.first(), LaunchReason.AUTOPLAY)

        val remainingMs = snapshot.durationMs - snapshot.positionMs
        if (snapshot.durationMs > 0 && remainingMs <= nearEndMs && advancedFromTrackKey != snapshot.trackKey) {
            advancedFromTrackKey = snapshot.trackKey
            return AdvanceAction.Launch(
                queue.first(),
                if (snapshot.isPlaying) LaunchReason.NEAR_END else LaunchReason.ENDED,
            )
        }
        return AdvanceAction.None
    }
}
