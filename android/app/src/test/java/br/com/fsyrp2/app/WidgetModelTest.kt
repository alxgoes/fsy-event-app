package br.com.fsyrp2.app

import br.com.fsyrp2.app.data.EventCalendar
import br.com.fsyrp2.app.model.Announcement
import br.com.fsyrp2.app.model.Company
import br.com.fsyrp2.app.model.ScheduleItem
import br.com.fsyrp2.app.widget.NowState
import br.com.fsyrp2.app.widget.WidgetModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZonedDateTime

/** Widgets: o conteúdo muda sozinho com a hora (dados fictícios). */
class WidgetModelTest {
    private fun at(day: Int, h: Int, m: Int = 0): Instant =
        ZonedDateTime.of(2027, 2, day, h, m, 0, 0, EventCalendar.TIME_ZONE).toInstant()

    private fun item(id: String, day: String, start: String, end: String, category: String = "Atividade", title: String = "Atividade $id") =
        ScheduleItem(id = id, day = day, title = title, startTime = start, endTime = end, category = category)

    private val schedule = listOf(
        item("a", "dia1", "08:00", "09:00", "Logística", "Check-in"),
        item("b", "dia1", "10:00", "11:00", "Espiritual", "Devocional"),
        item("c", "dia1", "20:00", "21:00", "Atividade", "Noite da companhia"),
        item("d", "dia2", "07:00", "07:45", "Alimentação", "Café"),
        item("e", "dia2", "09:00", "10:00", "Equipe", "Reunião da equipe"),
        item("z", "dia0", "09:00", "10:00", "Equipe", "Treinamento"),
    )

    @Test fun antesDoEvento_contagemEmDias() {
        val youth = schedule.filterNot { br.com.fsyrp2.app.model.ScheduleVisibility.isStaffOnly(it) }
        val s = WidgetModel.now(youth, at(1, 10)) // 01/02 → 06/02
        assertTrue(s is NowState.Before)
        assertEquals(5, (s as NowState.Before).days)
        assertEquals("a", s.first?.item?.id)
        // Equipe começa no Dia Zero (05/02): um dia a menos.
        assertEquals(4, (WidgetModel.now(schedule, at(1, 10)) as NowState.Before).days)
    }

    @Test fun durante_atividade_mostraAndamentoEProxima() {
        val s = WidgetModel.now(schedule, at(6, 10, 30))
        assertTrue(s is NowState.Live)
        s as NowState.Live
        assertEquals("b", s.current.item.id)
        assertEquals(0.5f, s.progress, 0.01f)
        assertEquals("c", s.next?.item?.id)
    }

    @Test fun intervalo_noMesmoDia() {
        val s = WidgetModel.now(schedule, at(6, 9, 30))
        assertTrue(s is NowState.Gap)
        assertEquals("b", (s as NowState.Gap).next.item.id)
        assertFalse(s.firstOfDay)
    }

    @Test fun cedinho_antesDaPrimeiraDoDia() {
        val s = WidgetModel.now(schedule, at(7, 6, 0))
        assertTrue(s is NowState.Gap && s.firstOfDay)
    }

    @Test fun noite_agendaPassaParaAmanha() {
        val now = at(6, 22, 0)
        assertTrue(WidgetModel.now(schedule, now) is NowState.Night)
        val view = WidgetModel.agenda(schedule, now)!!
        assertEquals("dia2", view.dayKey)
        assertEquals("Amanhã", view.badge)
    }

    @Test fun duranteODia_agendaMarcaPassadasEAtual() {
        val view = WidgetModel.agenda(schedule, at(6, 10, 15))!!
        assertEquals("dia1", view.dayKey)
        assertEquals("Hoje", view.badge)
        assertEquals("b", view.currentId)
        assertEquals(setOf("a"), view.pastIds)
    }

    @Test fun depoisDoEvento() {
        assertEquals(NowState.After, WidgetModel.now(schedule, at(11, 9)))
        assertNull(WidgetModel.agenda(schedule, at(11, 9)))
    }

    @Test fun jovemNuncaRecebeAtividadeDaEquipe() {
        val snap = WidgetModel.snapshot("u", isStaff = false, schedule = schedule, announcements = null, readIds = emptySet(), company = null)
        val ids = WidgetModel.activities(snap).map { it.id }
        assertFalse("e" in ids)
        assertFalse("z" in ids)
        // Mesmo que um snapshot antigo traga, o widget filtra de novo.
        val leaked = snap.copy(activities = WidgetModel.snapshot("u", true, schedule, null, emptySet(), null).activities)
        assertFalse(WidgetModel.activities(leaked).any { it.id == "e" || it.id == "z" })
        val staff = WidgetModel.snapshot("u", isStaff = true, schedule = schedule, announcements = null, readIds = emptySet(), company = null)
        assertTrue(WidgetModel.activities(staff).any { it.id == "e" })
    }

    @Test fun redesenha_naProximaFronteira_eACada15MinDuranteAtividade() {
        assertEquals(at(6, 10, 0), WidgetModel.nextRedraw(schedule, at(6, 9, 30)))
        assertEquals(at(6, 10, 45), WidgetModel.nextRedraw(schedule, at(6, 10, 30)))
        // Antes do evento: só à meia-noite.
        assertEquals(at(2, 0, 0), WidgetModel.nextRedraw(schedule, at(1, 15)))
    }

    @Test fun avisos_naoLidos_eSoTitulo() {
        val list = listOf(
            Announcement(id = "1", title = "Mudança de sala", content = "corpo", priority = "urgent", createdAt = "2027-02-06T10:00:00Z"),
            Announcement(id = "2", title = "Bem-vindos", content = "corpo", createdAt = "2027-02-06T08:00:00Z"),
        )
        val snap = WidgetModel.snapshot("u", false, schedule, list, readIds = setOf("2"), company = null)
        assertEquals(1, snap.unreadAnnouncementCount)
        assertEquals("1", snap.announcements.first().id)
        assertTrue(snap.announcements.first().isUrgent)
        assertTrue(snap.announcements.last().isRead)
    }

    @Test fun companhia_semDadosSensiveis_eComLocalDeReuniao() {
        val c = Company(id = "c1", name = "Néfi", motto = "Firmes", colorHex = "#FFE48A", room = "Sala Jacarandá", counselors = listOf("Ana Souza", "Pedro Lima"))
        val dto = WidgetModel.companyFor(c)
        assertEquals(listOf("Ana", "Pedro"), dto.counselorFirstNames)
        assertEquals("Sala Jacarandá", dto.meetingPlace)
        assertEquals("Ana e Pedro", WidgetModel.joinNames(dto.counselorFirstNames))
        assertEquals("Ana, Pedro e Lia", WidgetModel.joinNames(listOf("Ana", "Pedro", "Lia")))
    }
}
