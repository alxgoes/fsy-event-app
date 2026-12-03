package br.com.fsyrp2.app.widget

import br.com.fsyrp2.app.data.EventCalendar
import br.com.fsyrp2.app.model.Announcement
import br.com.fsyrp2.app.model.Company
import br.com.fsyrp2.app.model.ScheduleItem
import br.com.fsyrp2.app.model.ScheduleVisibility
import br.com.fsyrp2.app.model.WidgetActivitySummaryDto
import br.com.fsyrp2.app.model.WidgetAnnouncementDto
import br.com.fsyrp2.app.model.WidgetCompanyDto
import br.com.fsyrp2.app.model.WidgetSnapshotDto
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/*
 * Lógica dos widgets, sem Android: o que mostrar agora e quando redesenhar.
 * Tudo no fuso do evento (America/Sao_Paulo), igual à agenda do app.
 */

/** Uma atividade com início e fim já resolvidos. */
data class TimedItem(val item: ScheduleItem, val start: ZonedDateTime, val end: ZonedDateTime)

sealed interface NowState {
    /** Antes do evento: [days] dias até a primeira atividade ([first]). */
    data class Before(val days: Int, val first: TimedItem?) : NowState
    /** Atividade em andamento, com andamento de 0 a 1 e a próxima. */
    data class Live(val current: TimedItem, val progress: Float, val next: TimedItem?) : NowState
    /** Intervalo no mesmo dia. [firstOfDay] = o dia ainda não começou (ex.: 06:30, café às 07:00). */
    data class Gap(val next: TimedItem, val firstOfDay: Boolean) : NowState
    /** Acabaram as atividades de hoje; a próxima é amanhã. */
    data class Night(val next: TimedItem) : NowState
    data object After : NowState
}

/** O que o widget de agenda mostra: um dia, já com quem é atual e quem já passou. */
data class AgendaView(
    val dayKey: String,
    val heading: String,
    /** "Hoje", "Amanhã" ou "Prévia". */
    val badge: String,
    val items: List<TimedItem>,
    val currentId: String?,
    val pastIds: Set<String>,
)

object WidgetModel {
    private val QUIET_START: LocalTime = LocalTime.of(23, 0)
    private val QUIET_END: LocalTime = LocalTime.of(6, 30)
    private val LIVE_TICK: Duration = Duration.ofMinutes(15)

    /** Agenda do snapshot com o filtro jovem × equipe reaplicado (defesa em profundidade). */
    fun activities(snapshot: WidgetSnapshotDto): List<ScheduleItem> {
        val items = snapshot.activities.map { it.toScheduleItem() }
        return if (snapshot.isStaff) items else items.filterNot { ScheduleVisibility.isStaffOnly(it) }
    }

    fun timeline(items: List<ScheduleItem>): List<TimedItem> =
        items.mapNotNull { item ->
            val start = EventCalendar.startOf(item) ?: return@mapNotNull null
            val end = EventCalendar.effectiveEndOf(item, items) ?: return@mapNotNull null
            TimedItem(item, start, end)
        }.sortedWith(compareBy({ it.start }, { it.item.title }))

    fun now(items: List<ScheduleItem>, now: Instant = Instant.now()): NowState {
        val list = timeline(items)
        val zNow = now.atZone(EventCalendar.TIME_ZONE)
        val today = zNow.toLocalDate()
        val live = list.lastOrNull { !it.start.isAfter(zNow) && it.end.isAfter(zNow) }
        val next = list.firstOrNull { it.start.isAfter(zNow) }
        if (live != null) {
            val total = Duration.between(live.start, live.end).toMinutes().coerceAtLeast(1)
            val done = Duration.between(live.start, zNow).toMinutes()
            return NowState.Live(live, (done.toFloat() / total).coerceIn(0f, 1f), next)
        }
        if (next == null) {
            return if (now.isBefore(EventCalendar.PARTICIPANTS_START.toInstant())) NowState.Before(EventCalendar.daysUntilStart(now), null)
            else NowState.After
        }
        val nextDate = next.start.toLocalDate()
        val startedToday = list.any { it.start.toLocalDate() == today && !it.start.isAfter(zNow) }
        return when {
            nextDate == today -> NowState.Gap(next, firstOfDay = !startedToday)
            // Véspera com atividades hoje (ex.: equipe no Dia Zero): é noite, não contagem.
            nextDate == today.plusDays(1) && startedToday -> NowState.Night(next)
            else -> NowState.Before(ChronoUnit.DAYS.between(today, nextDate).toInt(), next)
        }
    }

    fun agenda(items: List<ScheduleItem>, now: Instant = Instant.now()): AgendaView? {
        val list = timeline(items)
        val zNow = now.atZone(EventCalendar.TIME_ZONE)
        val state = now(items, now)
        val (dayKey, badge) = when (state) {
            is NowState.Live -> state.current.item.day to "Hoje"
            is NowState.Gap -> state.next.item.day to "Hoje"
            is NowState.Night -> state.next.item.day to "Amanhã"
            is NowState.Before -> (state.first?.item?.day ?: return null) to (if (state.days <= 1) "Amanhã" else "Prévia")
            NowState.After -> return null
        }
        val day = list.filter { it.item.day == dayKey }
        val current = (state as? NowState.Live)?.current?.item?.id
        return AgendaView(
            dayKey = dayKey,
            heading = EventCalendar.DAY_LABELS[dayKey] ?: "Agenda",
            badge = badge,
            items = day,
            currentId = current,
            pastIds = day.filter { !it.end.isAfter(zNow) }.map { it.item.id }.toSet(),
        )
    }

    /**
     * Próximo momento em que o conteúdo muda: início/fim de atividade, a cada 15 min durante uma
     * atividade (barra de andamento) e a meia-noite (contagem). Sem tiques entre 23h e 6h30.
     */
    fun nextRedraw(items: List<ScheduleItem>, now: Instant = Instant.now()): Instant {
        val list = timeline(items)
        val zNow = now.atZone(EventCalendar.TIME_ZONE)
        val boundaries = list.flatMap { listOf(it.start, it.end) }.filter { it.isAfter(zNow) }.map { it.toInstant() }
        val midnight = zNow.toLocalDate().plusDays(1).atStartOfDay(EventCalendar.TIME_ZONE).toInstant()
        var candidate = (boundaries + midnight).min()
        if (now(items, now) is NowState.Live) candidate = minOf(candidate, now.plus(LIVE_TICK))
        val local = candidate.atZone(EventCalendar.TIME_ZONE).toLocalTime()
        val quiet = !local.isBefore(QUIET_START) || local.isBefore(QUIET_END)
        val isBoundary = candidate in boundaries || candidate == midnight
        if (quiet && !isBoundary) {
            val wake = candidate.atZone(EventCalendar.TIME_ZONE).let { z ->
                val d = if (z.toLocalTime().isBefore(QUIET_END)) z.toLocalDate() else z.toLocalDate().plusDays(1)
                d.atTime(QUIET_END).atZone(EventCalendar.TIME_ZONE).toInstant()
            }
            candidate = wake
        }
        return candidate
    }

    // --- Montagem do snapshot (usado pelo app aberto e pelo atualizador em segundo plano) ---

    fun snapshot(
        userId: String,
        isStaff: Boolean,
        schedule: List<ScheduleItem>,
        announcements: List<Announcement>?,
        readIds: Set<String>,
        company: Company?,
        previous: WidgetSnapshotDto? = null,
    ): WidgetSnapshotDto {
        val visible = if (isStaff) schedule else schedule.filterNot { ScheduleVisibility.isStaffOnly(it) }
        val sorted = announcements?.sortedByDescending { it.createdAt }
        return WidgetSnapshotDto(
            userId = userId,
            companyName = company?.name ?: previous?.companyName,
            updatedAtEpochMs = System.currentTimeMillis(),
            // Contrato: sem leitura nova, contagens ficam nulas (não reapresentar número antigo como atual).
            visibleAnnouncementCount = announcements?.size,
            urgentAnnouncementCount = announcements?.count { it.isUrgent },
            unreadAnnouncementCount = announcements?.count { it.id !in readIds },
            announcements = sorted?.take(5)?.map {
                WidgetAnnouncementDto(it.id, it.title, it.isUrgent, it.createdAt, it.id in readIds)
            } ?: previous?.announcements.orEmpty(),
            isStaff = isStaff,
            company = company?.let { companyFor(it) } ?: previous?.company,
            activities = visible.map {
                WidgetActivitySummaryDto(
                    id = it.id,
                    dayKey = it.dayKey,
                    startTime = it.startTime,
                    endTime = it.endTime,
                    title = it.title,
                    location = it.location,
                    category = it.normalizedCategory,
                )
            },
        )
    }

    fun companyFor(company: Company): WidgetCompanyDto = WidgetCompanyDto(
        name = company.name,
        colorHex = company.color ?: company.colorHex,
        motto = company.motto?.takeIf { it.isNotBlank() },
        counselorFirstNames = company.counselors.mapNotNull { n -> n.trim().split(Regex("\\s+")).firstOrNull()?.takeIf { it.isNotBlank() } },
        meetingPlace = company.room?.takeIf { it.isNotBlank() },
    )

    /** Amarra em português: "Ana", "Ana e Pedro", "Ana, Pedro e Lia". */
    fun joinNames(names: List<String>): String = when (names.size) {
        0 -> ""
        1 -> names[0]
        else -> names.dropLast(1).joinToString(", ") + " e " + names.last()
    }
}

private fun WidgetActivitySummaryDto.toScheduleItem() = ScheduleItem(
    id = id,
    day = dayKey,
    startTime = startTime,
    endTime = endTime,
    title = title,
    location = location.orEmpty(),
    category = category,
)
