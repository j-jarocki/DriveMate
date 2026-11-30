package com.example.drivemate.scoring

import kotlin.math.sqrt

enum class StyleGrade(val stringKey: String) {
    A("style_rank_a"), B("style_rank_b"), C("style_rank_c"), D("style_rank_d"), F("style_rank_f")
}

/** Skumulowane dane stylu jazdy ze wszystkich przejazdów (do zapisu np. w Room/SharedPreferences). */
data class StyleStats(val events: Int, val km: Double) {
    operator fun plus(trip: StyleStats) = StyleStats(events + trip.events, km + trip.km)
}

data class StyleReport(val eventsPerKm: Double, val grade: StyleGrade, val gradeUpperBound: Double?)

/**
 * Logika ocen wyciągnięta z DriveService/DriveActivity/StatsActivity (dziś zduplikowana w 3 miejscach)
 * - bez zależności od Androida, więc testowalna jednostkowo.
 */
object DrivingScore {
    const val MIN_KM_FOR_RANK = 5.0   // próg odblokowania rang (dziś zahardkodowany w wielu miejscach)
    const val MIN_TRIP_KM_BASELINE = 0.1

    private val bounds = listOf(0.2 to StyleGrade.A, 0.5 to StyleGrade.B, 1.0 to StyleGrade.C, 2.0 to StyleGrade.D)

    fun gradeFor(eventsPerKm: Double): StyleGrade =
        bounds.firstOrNull { eventsPerKm < it.first }?.second ?: StyleGrade.F

    /**
     * BASELINE: dokładne odtworzenie obecnego algorytmu z DriveService.saveFinalStats
     * (ocena ostatniego przejazdu, nadpisuje poprzednią). Służy jako punkt odniesienia w pracy (Etap 1).
     * Zwraca null, gdy obecny kod zostawia poprzednią ocenę bez zmian.
     */
    fun baselineGrade(totalKm: Float, tripKm: Float, penalties: Int): StyleGrade? {
        if (!(totalKm >= 5.0f && tripKm > 0.1f)) return null
        return gradeFor(penalties.toFloat().toDouble() / tripKm)
    }

    /**
     * PROPOZYCJA: ocena z agregatu wszystkich przejazdów. Krótki przejazd (np. 150 m z jednym zdarzeniem)
     * nie może już sam ustawić oceny F. Zwraca null, dopóki nie ma MIN_KM_FOR_RANK km danych.
     */
    fun aggregatedReport(stats: StyleStats): StyleReport? {
        if (stats.km < MIN_KM_FOR_RANK) return null
        val epk = stats.events / stats.km
        val grade = gradeFor(epk)
        return StyleReport(epk, grade, bounds.firstOrNull { epk < it.first }?.first)
    }
}

/** Rangi dystansowe - jedno źródło prawdy zamiast kopii `when` w 3 klasach. */
object DistanceRank {
    /** Zwraca klucz zasobu string (zgodny z obecnymi kluczami w SharedPreferences). */
    fun key(totalKm: Float): String = when {
        totalKm >= 501.0f -> "rank_kubica"
        totalKm >= 101.0f -> "rank_baby_driver"
        totalKm >= 51.0f -> "rank_niedzielny"
        totalKm >= 1.0f -> "rank_poczatkujacy"
        else -> "stats_rank_none"
    }

    /** (próg następnej rangi, klucz jej nazwy) albo null na najwyższym poziomie. */
    fun next(totalKm: Float): Pair<Float, String>? = when {
        totalKm < 51.0f -> 51.0f to "rank_niedzielny"
        totalKm < 101.0f -> 101.0f to "rank_baby_driver"
        totalKm < 501.0f -> 501.0f to "rank_kubica"
        else -> null
    }
}

/**
 * Detektor gwałtownych manewrów w układzie ŚWIATA (niezależny od ułożenia telefonu).
 * Wejście: przyspieszenie liniowe obrócone do układu świata (wschód/północ) oraz prędkość z GPS.
 * Różnice względem obecnego kodu: wielkość wektora poziomego zamiast osi X/Z telefonu,
 * ignorowanie próbek przy postoju, czas z zegara monotonicznego sensora.
 * Próg 3.0 m/s² to wartość startowa do KALIBRACJI na własnych przejazdach, nie ustalony standard.
 */
class HarshEventDetector(
    private val thresholdMs2: Float = 3.0f,
    private val cooldownNs: Long = 2_500_000_000L,
    private val minSpeedMs: Float = 3.0f,
) {
    private var lastEventNs: Long? = null

    fun onSample(timestampNs: Long, worldEast: Float, worldNorth: Float, speedMs: Float): Boolean {
        if (speedMs < minSpeedMs) return false
        val magnitude = sqrt(worldEast * worldEast + worldNorth * worldNorth)
        if (magnitude < thresholdMs2) return false
        val last = lastEventNs
        if (last != null && timestampNs - last < cooldownNs) return false
        lastEventNs = timestampNs
        return true
    }

    fun reset() { lastEventNs = null }
}
