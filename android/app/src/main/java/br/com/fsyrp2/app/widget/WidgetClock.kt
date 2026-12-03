package br.com.fsyrp2.app.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import br.com.fsyrp2.app.security.KeystoreSessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * Relógio dos widgets: redesenha sozinho quando uma atividade começa ou termina, a cada 15 min
 * durante uma atividade (barra de andamento) e à meia-noite (contagem). Só lê o snapshot salvo,
 * sem rede. Alarme inexato e sem acordar o aparelho: com a tela apagada, o redesenho espera
 * a tela acender. Sem nenhum widget na tela, nada é agendado.
 */
object WidgetClock {
    private const val ACTION_TICK = "br.com.fsyrp2.app.widget.ACTION_WIDGET_TICK"

    private val receivers = listOf(
        NextActivityWidgetReceiver::class.java,
        DayAgendaWidgetReceiver::class.java,
        AnnouncementsWidgetReceiver::class.java,
        EventCalendarWidgetReceiver::class.java,
        CompanyWidgetReceiver::class.java,
        FsyHighlightsWidgetProvider::class.java,
    )

    fun hasWidgets(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context) ?: return false
        return receivers.any { runCatching { manager.getAppWidgetIds(ComponentName(context, it)).isNotEmpty() }.getOrDefault(false) }
    }

    fun scheduleNext(context: Context, now: Instant = Instant.now()) {
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = tickIntent(context)
        if (!hasWidgets(context)) {
            alarm.cancel(pending)
            return
        }
        val snapshot = KeystoreSessionStore(context).loadWidgetSnapshot()
        val items = snapshot?.let { WidgetModel.activities(it) }.orEmpty()
        val at = WidgetModel.nextRedraw(items, now).toEpochMilli().coerceAtLeast(System.currentTimeMillis() + 60_000)
        runCatching { alarm.setAndAllowWhileIdle(AlarmManager.RTC, at, pending) }
    }

    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(tickIntent(context))
    }

    private fun tickIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            4207,
            Intent(context, WidgetTickReceiver::class.java).setAction(ACTION_TICK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}

/** Recebe o tique do relógio e redesenha todos os widgets (que agendam o próximo). */
class WidgetTickReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                FsyWidgetManager.updateAllWidgets(context.applicationContext)
            } finally {
                pending.finish()
            }
        }
    }
}

/** Botão "Atualizar" dos widgets: busca agenda, avisos e companhia agora. */
class RefreshWidgetsAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        FsyWidgetManager.requestRefresh(context)
    }
}

internal fun enqueueWidgetRefresh(context: Context) {
    val request = OneTimeWorkRequestBuilder<WidgetSyncWorker>()
        .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        .setConstraints(androidx.work.Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .build()
    WorkManager.getInstance(context).enqueueUniqueWork("fsy_rp2_widget_refresh_now", ExistingWorkPolicy.REPLACE, request)
}
