package team.lepisode.leptube.spike

import org.junit.Assert.assertEquals
import org.junit.Test

class PositionEstimatorTest {
    @Test
    fun 재생_중이면_경과_시간만큼_위치를_더한다() {
        assertEquals(12_500L, PositionEstimator.estimate(10_000, 1_000, 1f, true, 3_500))
    }

    @Test
    fun 일시정지면_위치를_그대로_둔다() {
        assertEquals(10_000L, PositionEstimator.estimate(10_000, 1_000, 1f, false, 3_500))
    }

    @Test
    fun 음수가_되면_0으로_한다() {
        assertEquals(0L, PositionEstimator.estimate(-5, 0, 1f, false, 0))
    }

    @Test
    fun 갱신_시각을_모르면_위치를_그대로_둔다() {
        assertEquals(10_000L, PositionEstimator.estimate(10_000, 0, 1f, true, 50_000))
    }
}
