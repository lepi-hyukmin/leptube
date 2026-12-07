package team.lepisode.leptube.spike

object PositionEstimator {
    /** 미디어 세션의 위치는 마지막 갱신 시점 값이라, 재생 중이면 흐른 시간만큼 더해 지금 위치를 추정한다. */
    fun estimate(position: Long, lastUpdateElapsedMs: Long, speed: Float, isPlaying: Boolean, nowElapsedMs: Long): Long {
        // 갱신 시각을 모르면(0 이하) 흐른 시간을 알 수 없으므로 보정하지 않는다.
        val estimated = if (isPlaying && lastUpdateElapsedMs > 0) position + ((nowElapsedMs - lastUpdateElapsedMs) * speed).toLong() else position
        return estimated.coerceAtLeast(0)
    }
}
