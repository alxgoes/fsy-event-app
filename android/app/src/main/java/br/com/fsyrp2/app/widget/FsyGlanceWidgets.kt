package br.com.fsyrp2.app.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import br.com.fsyrp2.app.MainActivity
import br.com.fsyrp2.app.R
import br.com.fsyrp2.app.data.EventCalendar
import br.com.fsyrp2.app.data.EventPhase
import br.com.fsyrp2.app.model.ScheduleItem
import br.com.fsyrp2.app.model.WidgetActivitySummaryDto
import br.com.fsyrp2.app.model.WidgetSnapshotDto
import br.com.fsyrp2.app.network.PortalApiClient
import br.com.fsyrp2.app.security.KeystoreSessionStore
import java.util.concurrent.TimeUnit

/*
 * Widgets FSY na tela inicial.
 *
 * Conteúdo vivo: o relógio (WidgetClock) redesenha a cada início/fim de atividade, a cada
 * 15 min durante uma atividade e à meia-noite, só a partir do snapshot salvo (sem rede).
 * Rede: app aberto, WorkManager periódico, botão "Atualizar" e push de aviso novo.
 * Aparência: claro/escuro do SISTEMA (o launcher desenha fora do app); raio de canto do sistema.
 * Privacidade: agenda filtrada jovem × equipe; avisos só com título; companhia sem telefone nem
 * quarto (o "local de reunião" é a sala da companhia). Nada de saúde ou gestão. Ao sair da conta
 * o snapshot é limpo e os widgets pedem para entrar no app.
 */

internal object WColors {
    val paper = ColorProvider(day = Color(0xFFFAF8F5), night = Color(0xFF121B2B))
    val card = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFF1A2538))
    val ink = ColorProvider(day = Color(0xFF0F172A), night = Color(0xFFF1F5F9))
    val muted = ColorProvider(day = Color(0xFF475569), night = Color(0xFFB8C3D3))
    val primary = ColorProvider(day = Color(0xFF005E7C), night = Color(0xFF7DE3F4))
    val sun = ColorProvider(day = Color(0xFFFFE48A), night = Color(0xFF3B3316))
    val onSun = ColorProvider(day = Color(0xFF0F172A), night = Color(0xFFFFE48A))
    val nowBg = ColorProvider(day = Color(0xFFD9EFF6), night = Color(0xFF00455C))
    val onNow = ColorProvider(day = Color(0xFF003F55), night = Color(0xFFCDF6FD))
    val urgentBg = ColorProvider(day = Color(0xFFFDECEC), night = Color(0xFF5B1414))
    val onUrgent = ColorProvider(day = Color(0xFF7F1D1D), night = Color(0xFFFECACA))
}

internal val DAY_PILLS = listOf(
    Triple("dia1", "Sáb", "06"),
    Triple("dia2", "Dom", "07"),
    Triple("dia3", "Seg", "08"),
    Triple("dia4", "Ter", "09"),
    Triple("dia5", "Qua", "10"),
)

object FsyWidgetManager {
    private const val WORK_NAME = "fsy_rp2_widget_periodic_sync"

    suspend fun updateAllWidgets(context: Context) {
        try {
            NextActivityWidget().updateAll(context)
            EventCalendarWidget().updateAll(context)
            DayAgendaWidget().updateAll(context)
            AnnouncementsWidget().updateAll(context)
            CompanyWidget().updateAll(context)
        } catch (_: Exception) {
            // Ignora falha caso nenhum widget esteja fixado na tela inicial
        }
        runCatching { FsyHighlightsWidgetProvider.updateAll(context) }
        // Próximo redesenho sem rede: início/fim de atividade, andamento e meia-noite.
        runCatching { WidgetClock.scheduleNext(context) }
    }

    /** Busca agenda, avisos e companhia agora (botão "Atualizar" e aviso novo por push). */
    fun requestRefresh(context: Context) = enqueueWidgetRefresh(context)

    fun schedulePeriodicSync(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<WidgetSyncWorker>(30, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun cancelPeriodicSync(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }
}

class WidgetSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val keyStore = KeystoreSessionStore(applicationContext)
        val session = keyStore.loadSession() ?: run {
            FsyWidgetManager.updateAllWidgets(applicationContext)
            return Result.success()
        }
        return try {
            val api = PortalApiClient()
            val validSession = br.com.fsyrp2.app.security.SessionTokens.valid(keyStore, api, session.userId)
            val profile = runCatching { api.fetchCurrentProfile(validSession) }.getOrNull()
            val items = br.com.fsyrp2.app.model.ScheduleVisibility.visibleTo(api.fetchSchedule(validSession), profile?.roleEnum)
            val previous = keyStore.loadWidgetSnapshot()?.takeIf { it.userId == session.userId }
            val announcements = runCatching { api.fetchAnnouncements(validSession) }.getOrNull()
            val company = profile?.companyId?.let { cid -> runCatching { api.fetchCompany(validSession, cid) }.getOrNull() }
            val snapshot = WidgetModel.snapshot(
                userId = session.userId,
                isStaff = profile?.roleEnum?.isStaff == true,
                schedule = items,
                announcements = announcements,
                readIds = keyStore.loadReadAnnouncementIds(session.userId).orEmpty(),
                company = company,
                previous = previous,
            )
            if (keyStore.loadSession()?.userId != session.userId) return Result.success()
            keyStore.saveWidgetSnapshot(snapshot)
            FsyWidgetManager.updateAllWidgets(applicationContext)
            Result.success()
        } catch (_: br.com.fsyrp2.app.security.SessionTokens.SessionEndedException) {
            keyStore.clearWidgetSnapshot()
            FsyWidgetManager.updateAllWidgets(applicationContext)
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

class NextActivityWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NextActivityWidget()
}

class EventCalendarWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = EventCalendarWidget()
}

class DayAgendaWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DayAgendaWidget()
}

class AnnouncementsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AnnouncementsWidget()
}

class CompanyWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CompanyWidget()
}

// --- Dados compartilhados (somente agenda pública do snapshot) --------------------------

internal fun loadWidgetSchedule(context: Context): List<ScheduleItem>? =
    KeystoreSessionStore(context).loadWidgetSnapshot()?.let { WidgetModel.activities(it) }

internal fun linkIntent(context: Context, uri: String): Intent =
    Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_VIEW
        data = Uri.parse(uri)
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }

internal fun openAgendaIntent(context: Context): Intent =
    Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_VIEW
        data = Uri.parse("fsyrp2://agenda")
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }

internal fun countdownLabel(): String {
    val moment = EventCalendar.moment(emptyList())
    val days = EventCalendar.daysUntilStart()
    return when (moment.phase) {
        EventPhase.BEFORE -> when {
            days <= 0 -> "Começa hoje"
            days == 1 -> "Falta 1 dia"
            else -> "Faltam $days dias"
        }
        EventPhase.DURING -> "Sessão em andamento"
        EventPhase.AFTER -> "Sessão concluída"
    }
}

