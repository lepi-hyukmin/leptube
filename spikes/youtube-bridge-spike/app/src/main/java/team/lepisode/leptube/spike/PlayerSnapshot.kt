package team.lepisode.leptube.spike

/** 어느 한 순간의 유튜브 앱 재생 상태. */
data class PlayerSnapshot(
    /** 곡 구분용 키: mediaId가 있으면 mediaId, 없으면 "제목|길이". */
    val trackKey: String,
    val title: String,
    /** 미디어 세션이 주는 ID. 영상 ID인지는 실기기 시험으로 확인한다. */
    val mediaId: String?,
    /** 모르면 0 이하. */
    val durationMs: Long,
    /** PositionEstimator로 보정한 위치. */
    val positionMs: Long,
    val isPlaying: Boolean,
)
