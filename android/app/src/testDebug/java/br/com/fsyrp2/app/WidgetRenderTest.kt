package br.com.fsyrp2.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.compose
import androidx.test.core.app.ApplicationProvider
import br.com.fsyrp2.app.data.EventCalendar
import br.com.fsyrp2.app.model.Announcement
import br.com.fsyrp2.app.model.Company
import br.com.fsyrp2.app.model.ScheduleItem
import br.com.fsyrp2.app.widget.AnnouncementsWidget
import br.com.fsyrp2.app.widget.CompanyWidget
import br.com.fsyrp2.app.widget.DayAgendaWidget
import br.com.fsyrp2.app.widget.EventCalendarWidget
import br.com.fsyrp2.app.widget.NextActivityWidget
import br.com.fsyrp2.app.widget.WidgetModel
import br.com.fsyrp2.app.widget.WidgetTestHooks
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.ZonedDateTime

/** Desenha cada widget com dados fictícios em horários diferentes e salva PNGs para revisão. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h851dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalGlanceApi::class)
class WidgetRenderTest {
    private val out = File("build/outputs/visual-qa/widgets").apply { mkdirs() }
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun at(day: Int, h: Int, m: Int = 0) = ZonedDateTime.of(2027, 2, day, h, m, 0, 0, EventCalendar.TIME_ZONE).toInstant()

    private val schedule = listOf(
        ScheduleItem("a", "dia3", title = "Café da manhã", startTime = "07:00", endTime = "07:45", location = "Restaurante", category = "Alimentação"),
        ScheduleItem("b", "dia3", title = "Devocional da companhia", startTime = "08:00", endTime = "08:45", location = "Sala Jacarandá", category = "Espiritual"),
        ScheduleItem("c", "dia3", title = "Oficina de música", startTime = "09:00", endTime = "10:30", location = "Salão Ipê", category = "Atividade"),
        ScheduleItem("d", "dia3", title = "Aula: Alegrar-se em Cristo", startTime = "10:45", endTime = "12:00", location = "Auditório", category = "Espiritual"),
        ScheduleItem("e", "dia3", title = "Almoço", startTime = "12:00", endTime = "13:00", location = "Restaurante", category = "Alimentação"),
        ScheduleItem("f", "dia3", title = "Show de talentos", startTime = "19:30", endTime = "21:00", location = "Auditório", category = "Show"),
        ScheduleItem("g", "dia4", title = "Café da manhã", startTime = "07:00", endTime = "07:45", location = "Restaurante", category = "Alimentação"),
        ScheduleItem("h", "dia1", title = "Check-in", startTime = "08:00", endTime = "11:00", location = "Recepção", category = "Logística"),
    )
    private val notices = listOf(
        Announcement("n1", "Mudança: aula da tarde no Auditório", "corpo", priority = "urgent", createdAt = "2027-02-08T11:40:00Z"),
        Announcement("n2", "Fotos do primeiro dia já estão no app", "corpo", createdAt = "2027-02-08T09:10:00Z"),
        Announcement("n3", "Levem garrafinha de água", "corpo", createdAt = "2027-02-07T20:00:00Z"),
    )
    private val company = Company("c1", "Companhia 2 · Alma", motto = "Firmes e constantes na fé!", colorHex = "#FFE48A", room = "Sala Jacarandá", counselors = listOf("Ana Souza", "Pedro Lima"))

    private fun snapshot() = WidgetModel.snapshot("u1", false, schedule, notices, readIds = setOf("n3"), company = company)

    @After fun reset() {
        WidgetTestHooks.snapshot = null
        WidgetTestHooks.now = null
    }

    private fun render(widget: GlanceAppWidget, w: Int, h: Int, name: String) {
        val remote = runBlocking { widget.compose(context, size = DpSize(w.dp, h.dp)) }
        val density = context.resources.displayMetrics.density
        val wPx = (w * density).toInt()
        val hPx = (h * density).toInt()
        val parent = FrameLayout(context)
        val view = remote.apply(context, parent)
        parent.addView(view, FrameLayout.LayoutParams(wPx, hPx))
        parent.measure(View.MeasureSpec.makeMeasureSpec(wPx, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(hPx, View.MeasureSpec.EXACTLY))
        parent.layout(0, 0, wPx, hPx)
        val pad = (12 * density).toInt()
        val bmp = Bitmap.createBitmap(wPx + pad * 2, hPx + pad * 2, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(0xFF3B5B4A.toInt()) // "papel de parede" para ver o contorno
        canvas.translate(pad.toFloat(), pad.toFloat())
        parent.draw(canvas)
        FileOutputStream(File(out, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(view.width > 0)
    }

    private fun all(prefix: String) {
        render(NextActivityWidget(), 320, 170, "$prefix-agora-4x2")
        render(NextActivityWidget(), 150, 150, "$prefix-agora-2x2")
        render(NextActivityWidget(), 150, 70, "$prefix-agora-2x1")
        render(DayAgendaWidget(), 320, 260, "$prefix-agenda-4x3")
        render(AnnouncementsWidget(), 320, 190, "$prefix-avisos-4x2")
        render(EventCalendarWidget(), 320, 130, "$prefix-contagem-4x1")
        render(CompanyWidget(), 320, 130, "$prefix-companhia-4x1")
    }

    @Test fun duranteAtividade() {
        WidgetTestHooks.snapshot = snapshot()
        WidgetTestHooks.now = at(8, 9, 50)
        all("durante")
    }

    @Test fun noite() {
        WidgetTestHooks.snapshot = snapshot()
        WidgetTestHooks.now = at(8, 22, 10)
        render(NextActivityWidget(), 320, 170, "noite-agora-4x2")
        render(DayAgendaWidget(), 320, 260, "noite-agenda-4x3")
    }

    @Test fun antesDoEvento() {
        WidgetTestHooks.snapshot = snapshot()
        WidgetTestHooks.now = at(1, 15, 0)
        render(NextActivityWidget(), 320, 170, "antes-agora-4x2")
        render(EventCalendarWidget(), 320, 130, "antes-contagem-4x1")
        render(DayAgendaWidget(), 320, 260, "antes-agenda-4x3")
    }

    @Config(qualifiers = "+night")
    @Test fun escuro() {
        WidgetTestHooks.snapshot = snapshot()
        WidgetTestHooks.now = at(8, 9, 50)
        render(DayAgendaWidget(), 320, 260, "escuro-agenda-4x3")
        render(AnnouncementsWidget(), 320, 190, "escuro-avisos-4x2")
    }
}
