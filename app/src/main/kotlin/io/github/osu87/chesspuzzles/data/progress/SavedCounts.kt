package io.github.osu87.chesspuzzles.data.progress

import io.github.osu87.chesspuzzles.core.model.PuzzleAttempt
import io.github.osu87.chesspuzzles.core.stats.PeriodCounts
import io.github.osu87.chesspuzzles.core.stats.StatsDefaults
import io.github.osu87.chesspuzzles.core.stats.periodCounts
import java.time.DayOfWeek
import java.time.ZoneId
import java.util.TreeMap

/** The three tables of [PeriodCounts], with the fixed words stored for them. */
enum class PeriodKind(val code: String) {
    DAY("day"),
    WEEK("week"),
    MONTH("month"),
    ;

    companion object {
        fun of(code: String): PeriodKind = entries.firstOrNull { it.code == code } ?: error("unknown period kind: $code")
    }
}

/**
 * What the counts are computed with. Only [zone] normally changes (the phone moves to another time
 * zone); the other two are the [StatsDefaults].
 */
data class CountsBasis(
    val zone: ZoneId,
    val firstDayOfWeek: DayOfWeek = StatsDefaults.FIRST_DAY_OF_WEEK,
    val includeReviews: Boolean = StatsDefaults.COUNTS_INCLUDE_REVIEWS,
) {
    fun toEntity() = CountsBasisEntity(zone = zone.id, firstDayOfWeek = firstDayOfWeek.name, includeReviews = includeReviews)

    /** Whether counts saved with [entity] were computed with this basis. */
    fun matches(entity: CountsBasisEntity?): Boolean = entity == toEntity()
}

/** Add [delta] (positive or negative) to the count of one period. */
data class CountChange(val kind: PeriodKind, val period: String, val delta: Int)

/**
 * The saved daily, weekly and monthly counts: the pure part. The counts are always what
 * `core.stats.periodCounts` gives for all the attempts, so they can be rebuilt at any time
 * ([rebuild]); between rebuilds every attempt write changes them by [changes].
 *
 * Time zones: the counts are saved for one [CountsBasis.zone], stored next to them. When the
 * phone's zone is different, the next write (or the statistics screen opening) rebuilds them all
 * in the new zone, so past puzzles are then counted by the new zone's days, the same as the live
 * numbers on the screen.
 */
object SavedCounts {

    /** The counts of all [attempts], from scratch. */
    fun rebuild(attempts: List<PuzzleAttempt>, basis: CountsBasis): PeriodCounts =
        periodCounts(attempts, basis.zone, basis.firstDayOfWeek, basis.includeReviews)

    /**
     * What to change when the attempt [removed] is replaced by [added]: either may be null (a new
     * attempt has nothing removed). Periods whose count stays the same are left out.
     */
    fun changes(removed: PuzzleAttempt?, added: PuzzleAttempt?, basis: CountsBasis): List<CountChange> {
        val deltas = LinkedHashMap<Pair<PeriodKind, String>, Int>()
        fun add(attempt: PuzzleAttempt?, sign: Int) {
            if (attempt == null) return
            for ((kind, table) in tables(rebuild(listOf(attempt), basis))) {
                for ((period, count) in table) {
                    val key = kind to period
                    deltas[key] = (deltas[key] ?: 0) + sign * count
                }
            }
        }
        add(removed, -1)
        add(added, +1)
        return deltas.filterValues { it != 0 }.map { (key, delta) -> CountChange(key.first, key.second, delta) }
    }

    /** [counts] after [changes]. A count that reaches 0 disappears, as in [rebuild]. */
    fun apply(counts: PeriodCounts, changes: List<CountChange>): PeriodCounts {
        val tables = PeriodKind.entries.associateWith { kind -> TreeMap(table(counts, kind)) }
        for (change in changes) {
            val table = tables.getValue(change.kind)
            val next = (table[change.period] ?: 0) + change.delta
            if (next > 0) table[change.period] = next else table.remove(change.period)
        }
        return PeriodCounts(tables.getValue(PeriodKind.DAY), tables.getValue(PeriodKind.WEEK), tables.getValue(PeriodKind.MONTH))
    }

    /** The rows to store for [counts]. */
    fun rows(counts: PeriodCounts): List<PeriodCountEntity> =
        tables(counts).flatMap { (kind, table) -> table.map { (period, n) -> PeriodCountEntity(kind.code, period, n) } }

    /** The counts the stored [rows] say. */
    fun fromRows(rows: List<PeriodCountEntity>): PeriodCounts {
        val tables = PeriodKind.entries.associateWith { TreeMap<String, Int>() }
        for (row in rows) tables.getValue(PeriodKind.of(row.kind))[row.period] = row.puzzles
        return PeriodCounts(tables.getValue(PeriodKind.DAY), tables.getValue(PeriodKind.WEEK), tables.getValue(PeriodKind.MONTH))
    }

    private fun table(counts: PeriodCounts, kind: PeriodKind): Map<String, Int> = when (kind) {
        PeriodKind.DAY -> counts.daily
        PeriodKind.WEEK -> counts.weekly
        PeriodKind.MONTH -> counts.monthly
    }

    private fun tables(counts: PeriodCounts): List<Pair<PeriodKind, Map<String, Int>>> =
        PeriodKind.entries.map { it to table(counts, it) }
}
