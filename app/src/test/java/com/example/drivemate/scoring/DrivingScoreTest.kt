package com.example.drivemate.scoring

import org.junit.Assert.*
import org.junit.Test

class DrivingScoreTest {

    @Test
    fun gradeFor_returnsCorrectGrades() {
        assertEquals(StyleGrade.A, DrivingScore.gradeFor(0.1))
        assertEquals(StyleGrade.B, DrivingScore.gradeFor(0.3))
        assertEquals(StyleGrade.C, DrivingScore.gradeFor(0.7))
        assertEquals(StyleGrade.D, DrivingScore.gradeFor(1.5))
        assertEquals(StyleGrade.F, DrivingScore.gradeFor(2.0))
    }

    @Test
    fun baselineGrade_requiresEnoughDistance() {
        assertNull(DrivingScore.baselineGrade(10f, 0.1f, 0))
        assertNull(DrivingScore.baselineGrade(4f, 1f, 0))

        assertEquals(
            StyleGrade.A,
            DrivingScore.baselineGrade(10f, 1f, 0)
        )
    }

    @Test
    fun aggregatedReport_requiresFiveKilometers() {
        assertNull(
            DrivingScore.aggregatedReport(
                StyleStats(events = 0, km = 4.9)
            )
        )

        val report = DrivingScore.aggregatedReport(
            StyleStats(events = 0, km = 5.0)
        )

        assertNotNull(report)
        assertEquals(StyleGrade.A, report!!.grade)
    }

    @Test
    fun distanceRank_returnsCorrectRank() {
        assertEquals("stats_rank_none", DistanceRank.key(0f))
        assertEquals("rank_poczatkujacy", DistanceRank.key(1f))
        assertEquals("rank_niedzielny", DistanceRank.key(51f))
        assertEquals("rank_baby_driver", DistanceRank.key(101f))
        assertEquals("rank_kubica", DistanceRank.key(501f))
    }

    @Test
    fun harshEventDetector_respectsSpeedThresholdAndCooldown() {
        val detector = HarshEventDetector()

        assertFalse(detector.onSample(1_000_000_000L, 4f, 0f, 2f))

        assertTrue(detector.onSample(2_000_000_000L, 4f, 0f, 10f))

        assertFalse(detector.onSample(3_000_000_000L, 4f, 0f, 10f))

        assertTrue(detector.onSample(5_000_000_000L, 4f, 0f, 10f))
    }
}
