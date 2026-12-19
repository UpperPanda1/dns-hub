package org.rafee_m.dnshub.domain.adguard

import java.util.Locale

// AdGuard's Parental control pause schedule: the model and its rules, pure Kotlin so they run in JVM tests (plan
// 2026-12-19-adguard-parental, Task 3; AdGuard plan §0.13 K1–K4). A pause is a time when Parental control is OFF
// (AdGuard's own word, F8): never call it "blocked time".
//
// Facts [live 2026-12-19, docs/API.md §3.4]: AdGuard stores the schedule as a list of days that it REPLACES whole
// with what is sent; at most 5 pauses a day; touching pauses overlap (boundaries inclusive); a day sent twice keeps
// only its first entry and an empty day is dropped, so the edits here never produce either. The website lets a pause
// cross midnight by saving it as two pauses on two days; End 00:00 is not offered.

/** A day of AdGuard's week, named as AdGuard writes it (`day_of_week`), Monday first as on the website. */
enum class AdGuardWeekday {
    MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY;

    /** The day after (Sunday → Monday). */
    val next: AdGuardWeekday get() = entries[(ordinal + 1) % entries.size]
}

/** A time of day, 00:00–23:59. Built with [of], which refuses anything else. */
data class AdGuardTimeOfDay(val hours: Int, val minutes: Int) : Comparable<AdGuardTimeOfDay> {

    /** Minutes since midnight, for comparing. */
    val minuteOfDay: Int get() = hours * 60 + minutes

    /** "09:05", as the website shows it (24-hour clock; `Locale.ROOT` so the digits are always 0–9). */
    val text: String get() = String.format(Locale.ROOT, "%02d:%02d", hours, minutes)

    override fun compareTo(other: AdGuardTimeOfDay) = minuteOfDay.compareTo(other.minuteOfDay)

    companion object {
        val MIDNIGHT = AdGuardTimeOfDay(0, 0)
        val LAST_MINUTE = AdGuardTimeOfDay(23, 59)

        /** `null` unless 0 ≤ [hours] ≤ 23 and 0 ≤ [minutes] ≤ 59 (AdGuard refuses the rest: 400 FIELD_WRONG_VALUE). */
        fun of(hours: Int, minutes: Int): AdGuardTimeOfDay? =
            AdGuardTimeOfDay(hours, minutes).takeIf { hours in 0..23 && minutes in 0..59 }
    }
}

/** One pause within one day. Stored pauses can have start == end (AdGuard accepts it); the app shows them as stored. */
data class AdGuardPause(val start: AdGuardTimeOfDay, val end: AdGuardTimeOfDay) {

    /** 00:00–23:59, which the website shows as "All day". */
    val isAllDay: Boolean get() = this == ALL_DAY

    /** Whether this and [other] overlap, boundaries included (AdGuard refuses touching pauses too). */
    fun overlaps(other: AdGuardPause): Boolean = start <= other.end && other.start <= end

    companion object {
        val ALL_DAY = AdGuardPause(AdGuardTimeOfDay.MIDNIGHT, AdGuardTimeOfDay.LAST_MINUTE)
    }
}

/** One day's pauses. A schedule is a `List<AdGuardScheduleDay>` holding only days with pauses, each day once. */
data class AdGuardScheduleDay(val day: AdGuardWeekday, val pauses: List<AdGuardPause>)

/** Most pauses AdGuard keeps on one day ("You've reached the limit of 5 periods per day"). */
const val ADGUARD_MAX_PAUSES_PER_DAY = 5

/** What [checkPause] found. */
sealed interface AdGuardPauseCheck {

    /**
     * The pause can be saved as [pieces]: one, or two when it goes into the next day ([intoNextDay]; the website says
     * "This pause goes into the next day. It will be saved as: …").
     */
    data class Ok(val pieces: List<Pair<AdGuardWeekday, AdGuardPause>>) : AdGuardPauseCheck {
        val intoNextDay: Boolean get() = pieces.size > 1
    }

    /** End 00:00 isn't allowed (the website doesn't offer it); a pause until midnight ends at 23:59. */
    data object EndsAtMidnight : AdGuardPauseCheck

    /** [day] already has 5 pauses (for a pause into the next day, this may be the next day). */
    data class DayFull(val day: AdGuardWeekday) : AdGuardPauseCheck

    /** The pause overlaps these stored pauses ("This pause overlaps with: Monday (09:00 – 12:00)"). */
    data class Overlaps(val with: List<Pair<AdGuardWeekday, AdGuardPause>>) : AdGuardPauseCheck
}

/**
 * Whether a pause from [start] to [end] on [day] fits [schedule]; [replacing] is the pause being edited on [day]
 * (left out of the checks), and [allDay] replaces the whole day (no overlap or limit check, as on the website).
 *
 * End ≤ Start means the pause goes into the next day: it becomes `start–23:59` on [day] and `00:00–end` on the next
 * day (start == end, too: the website treats that as the whole night). Each piece is checked against its own day:
 * overlaps (inclusive) and the limit of 5. Stored pauses never cross midnight (AdGuard stores two pieces), so the
 * previous day never reaches into [day].
 */
fun checkPause(
    schedule: List<AdGuardScheduleDay>,
    day: AdGuardWeekday,
    start: AdGuardTimeOfDay,
    end: AdGuardTimeOfDay,
    allDay: Boolean = false,
    replacing: AdGuardPause? = null,
): AdGuardPauseCheck {
    if (allDay) return AdGuardPauseCheck.Ok(listOf(day to AdGuardPause.ALL_DAY))
    if (end == AdGuardTimeOfDay.MIDNIGHT) return AdGuardPauseCheck.EndsAtMidnight

    val pieces = if (end > start) {
        listOf(day to AdGuardPause(start, end))
    } else {
        listOf(
            day to AdGuardPause(start, AdGuardTimeOfDay.LAST_MINUTE),
            day.next to AdGuardPause(AdGuardTimeOfDay.MIDNIGHT, end),
        )
    }

    val overlaps = pieces.flatMap { (pieceDay, piece) ->
        pausesOn(schedule, pieceDay, without = replacing.takeIf { pieceDay == day })
            .filter { it.overlaps(piece) }
            .map { pieceDay to it }
    }
    if (overlaps.isNotEmpty()) return AdGuardPauseCheck.Overlaps(overlaps)

    pieces.forEach { (pieceDay, _) ->
        val kept = pausesOn(schedule, pieceDay, without = replacing.takeIf { pieceDay == day })
        if (kept.size >= ADGUARD_MAX_PAUSES_PER_DAY) return AdGuardPauseCheck.DayFull(pieceDay)
    }
    return AdGuardPauseCheck.Ok(pieces)
}

/**
 * Adds a pause, as an edit for `editServerList`: it gets AdGuard's **fresh** schedule and returns the schedule to
 * store, or `null` when the pause no longer fits (it was checked against the page's older copy; the page then says
 * the schedule changed elsewhere).
 */
fun addPause(
    day: AdGuardWeekday,
    start: AdGuardTimeOfDay,
    end: AdGuardTimeOfDay,
    allDay: Boolean = false,
): (List<AdGuardScheduleDay>) -> List<AdGuardScheduleDay>? = { fresh ->
    when (val check = checkPause(fresh, day, start, end, allDay)) {
        is AdGuardPauseCheck.Ok -> fresh.withPieces(check.pieces, clearDay = day.takeIf { allDay })
        AdGuardPauseCheck.EndsAtMidnight, is AdGuardPauseCheck.DayFull, is AdGuardPauseCheck.Overlaps -> null
    }
}

/** Replaces [old] on [day] (found by value in the fresh schedule; `null` when it's gone) with a new pause. */
fun editPause(
    day: AdGuardWeekday,
    old: AdGuardPause,
    start: AdGuardTimeOfDay,
    end: AdGuardTimeOfDay,
    allDay: Boolean = false,
): (List<AdGuardScheduleDay>) -> List<AdGuardScheduleDay>? = { fresh ->
    if (old !in pausesOn(fresh, day)) {
        null
    } else {
        when (val check = checkPause(fresh, day, start, end, allDay, replacing = old)) {
            is AdGuardPauseCheck.Ok ->
                fresh.without(day, old).withPieces(check.pieces, clearDay = day.takeIf { allDay })
            AdGuardPauseCheck.EndsAtMidnight, is AdGuardPauseCheck.DayFull, is AdGuardPauseCheck.Overlaps -> null
        }
    }
}

/** Removes [pause] from [day]; `null` when the fresh schedule no longer has it. A day left with no pause is left out. */
fun removePause(day: AdGuardWeekday, pause: AdGuardPause): (List<AdGuardScheduleDay>) -> List<AdGuardScheduleDay>? =
    { fresh -> if (pause in pausesOn(fresh, day)) fresh.without(day, pause).normalized() else null }

/** All seven days, Monday first, each with its pauses (a free day has none): what the schedule page lists. */
fun adGuardWeek(schedule: List<AdGuardScheduleDay>): List<AdGuardScheduleDay> =
    AdGuardWeekday.entries.map { day -> AdGuardScheduleDay(day, pausesOn(schedule, day).sortedBy { it.start }) }

/** Whether [day] can take another pause: fewer than 5 and no all-day pause (the website hides "+" then). */
fun canAddPause(day: AdGuardScheduleDay): Boolean =
    day.pauses.size < ADGUARD_MAX_PAUSES_PER_DAY && day.pauses.none { it.isAllDay }

private fun pausesOn(
    schedule: List<AdGuardScheduleDay>,
    day: AdGuardWeekday,
    without: AdGuardPause? = null,
): List<AdGuardPause> {
    val pauses = schedule.filter { it.day == day }.flatMap { it.pauses }
    if (without == null) return pauses
    val index = pauses.indexOf(without)
    return if (index < 0) pauses else pauses.filterIndexed { i, _ -> i != index }
}

/** [this] without one copy of [pause] on [day]. */
private fun List<AdGuardScheduleDay>.without(day: AdGuardWeekday, pause: AdGuardPause): List<AdGuardScheduleDay> {
    var removed = false
    return map { entry ->
        if (entry.day != day || removed) return@map entry
        val index = entry.pauses.indexOf(pause)
        if (index < 0) return@map entry
        removed = true
        entry.copy(pauses = entry.pauses.filterIndexed { i, _ -> i != index })
    }
}

/** [this] with [pieces] added (and [clearDay]'s pauses dropped first, for All day), normalized. */
private fun List<AdGuardScheduleDay>.withPieces(
    pieces: List<Pair<AdGuardWeekday, AdGuardPause>>,
    clearDay: AdGuardWeekday?,
): List<AdGuardScheduleDay> {
    val byDay = AdGuardWeekday.entries.associateWith { day ->
        if (day == clearDay) mutableListOf() else pausesOn(this, day).toMutableList()
    }
    pieces.forEach { (day, pause) -> byDay.getValue(day) += pause }
    return byDay.map { (day, pauses) -> AdGuardScheduleDay(day, pauses) }.normalized()
}

/**
 * What is sent: days Monday → Sunday, each once, only days with pauses, each day's pauses by start time. Stored
 * pauses are kept as they are (even 05:00–05:00): this only orders, it never changes or drops a pause.
 */
private fun List<AdGuardScheduleDay>.normalized(): List<AdGuardScheduleDay> =
    AdGuardWeekday.entries.mapNotNull { day ->
        pausesOn(this, day).takeIf { it.isNotEmpty() }?.let { AdGuardScheduleDay(day, it.sortedBy { p -> p.start }) }
    }
