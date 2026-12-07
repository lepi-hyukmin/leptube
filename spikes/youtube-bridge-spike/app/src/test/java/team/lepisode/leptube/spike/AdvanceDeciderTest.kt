package team.lepisode.leptube.spike

import org.junit.Assert.assertEquals
import org.junit.Test

class AdvanceDeciderTest {
    private fun snap(key: String, durationMs: Long, positionMs: Long, playing: Boolean = true) =
        PlayerSnapshot(
            trackKey = key,
            title = key,
            mediaId = null,
            durationMs = durationMs,
            positionMs = positionMs,
            isPlaying = playing,
        )

    // v1을 열고 settle 시간이 지난 뒤 k1을 우리 곡으로 등록해 둔 판단기
    private fun deciderPlayingOurTrack(durationMs: Long = 200_000): AdvanceDecider {
        val decider = AdvanceDecider()
        decider.onLaunched("v1", null, 0)
        assertEquals(AdvanceAction.None, decider.decide(snap("k1", durationMs, 100_000), listOf("v2"), false, 5_000))
        return decider
    }

    @Test
    fun 대기열이_비면_아무것도_하지_않는다() {
        assertEquals(AdvanceAction.None, AdvanceDecider().decide(snap("a", 200_000, 199_500), emptyList(), false, 0))
    }

    @Test
    fun 재생_중인_곡이_없고_대기열이_있으면_첫_곡을_연다() {
        assertEquals(
            AdvanceAction.Launch("v1", LaunchReason.NO_PLAYER),
            AdvanceDecider().decide(null, listOf("v1", "v2"), false, 0),
        )
    }

    @Test
    fun 곡을_연_직후에는_판단을_보류한다() {
        val decider = AdvanceDecider()
        decider.onLaunched("v1", "old", 10_000)
        assertEquals(AdvanceAction.None, decider.decide(snap("old", 200_000, 199_900), listOf("v2"), false, 12_000))
    }

    @Test
    fun 끝나기_1초_전이면_다음_곡을_연다() {
        val decider = deciderPlayingOurTrack()
        assertEquals(
            AdvanceAction.Launch("v2", LaunchReason.NEAR_END),
            decider.decide(snap("k1", 200_000, 199_000), listOf("v2"), false, 6_000),
        )
    }

    @Test
    fun 끝나기_1초_전보다_이르면_열지_않는다() {
        val decider = deciderPlayingOurTrack()
        assertEquals(AdvanceAction.None, decider.decide(snap("k1", 200_000, 198_999), listOf("v2"), false, 6_000))
    }

    @Test
    fun 같은_곡에서는_다음_곡을_한_번만_연다() {
        val decider = deciderPlayingOurTrack()
        assertEquals(
            AdvanceAction.Launch("v2", LaunchReason.NEAR_END),
            decider.decide(snap("k1", 200_000, 199_000), listOf("v2"), false, 6_000),
        )
        assertEquals(AdvanceAction.None, decider.decide(snap("k1", 200_000, 199_250), listOf("v2"), false, 6_250))
    }

    @Test
    fun 자동재생_곡이면_바로_다음_곡을_연다() {
        val decider = AdvanceDecider()
        decider.onLaunched("v1", null, 0)
        assertEquals(AdvanceAction.None, decider.decide(snap("k1", 200_000, 100_000), emptyList(), false, 5_000))
        assertEquals(
            AdvanceAction.Launch("v2", LaunchReason.AUTOPLAY),
            decider.decide(snap("autoplay", 300_000, 5_000), listOf("v2"), false, 400_000),
        )
    }

    @Test
    fun 일시정지_중에는_곡이_추가돼도_열지_않는다() {
        assertEquals(
            AdvanceAction.None,
            AdvanceDecider().decide(snap("autoplay", 300_000, 5_000, playing = false), listOf("v2"), true, 0),
        )
    }

    @Test
    fun 길이를_모르면_끝나기_전_판단을_하지_않는다() {
        val decider = AdvanceDecider()
        decider.onLaunched("v1", null, 0)
        assertEquals(AdvanceAction.None, decider.decide(snap("k1", 0, 50_000), listOf("v2"), false, 5_000))
        assertEquals(AdvanceAction.None, decider.decide(snap("k1", 0, 50_000), listOf("v2"), false, 6_000))
    }

    @Test
    fun 곡을_연_뒤_곡_정보가_없으면_기다린다() {
        val decider = AdvanceDecider()
        decider.onLaunched("v1", null, 0)
        assertEquals(AdvanceAction.None, decider.decide(null, listOf("v2"), false, 5_000))
        assertEquals(AdvanceAction.None, decider.decide(null, listOf("v2"), false, 14_999))
    }

    @Test
    fun 곡을_연_뒤_15초가_지나도_곡_정보가_없으면_다음_곡을_연다() {
        val decider = AdvanceDecider()
        decider.onLaunched("v1", null, 0)
        assertEquals(
            AdvanceAction.Launch("v2", LaunchReason.LAUNCH_UNCONFIRMED),
            decider.decide(null, listOf("v2"), false, 15_000),
        )
    }

    @Test
    fun 곡을_연_뒤_이전_곡이_계속_보이면_우리_곡으로_등록하지_않는다() {
        val decider = AdvanceDecider()
        decider.onLaunched("v2", "k1", 0)
        assertEquals(AdvanceAction.None, decider.decide(snap("k1", 200_000, 199_500), listOf("v3"), false, 4_000))
        assertEquals(null, decider.confirmedTrackKey)
        assertEquals(AdvanceAction.None, decider.decide(snap("k2", 200_000, 1_000), listOf("v3"), false, 5_000))
        assertEquals("k2", decider.confirmedTrackKey)
    }

    @Test
    fun 곡을_연_뒤_15초가_지나면_보이는_곡을_우리_곡으로_등록한다() {
        val decider = AdvanceDecider()
        decider.onLaunched("v2", "k1", 0)
        assertEquals(AdvanceAction.None, decider.decide(snap("k1", 200_000, 100_000), listOf("v3"), false, 15_000))
        assertEquals("k1", decider.confirmedTrackKey)
    }

    @Test
    fun 우리_곡이_끝나서_멈추면_다음_곡을_연다() {
        val decider = deciderPlayingOurTrack()
        assertEquals(
            AdvanceAction.Launch("v2", LaunchReason.ENDED),
            decider.decide(snap("k1", 200_000, 200_000, playing = false), listOf("v2"), false, 6_000),
        )
    }
}
