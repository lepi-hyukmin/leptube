package team.lepisode.leptube.spike

object PositionEstimator {
    /** 미디어 세션의 위치는 마지막 갱신 시점 값이라, 재생 중이면 흐른 시간만큼 더해 지금 위치를 추정한다. */
    fun estimate(position: Long, lastUpdateElapsedMs: Long, speed: Float, isPlaying: Boolean, nowElapsedMs: Long): Long {
        val estimated = if (isPlaying) position + ((nowElapsedMs - lastUpdateElapsedMs) * speed).toLong() else position
        return estimated.coerceAtLeast(0)
    }
}
