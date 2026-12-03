package br.com.fsyrp2.app.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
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
import androidx.glance.text.FontFamily
import androidx.glance.text.FontStyle
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import br.com.fsyrp2.app.R
import br.com.fsyrp2.app.data.EventCalendar
import br.com.fsyrp2.app.model.WidgetSnapshotDto
import br.com.fsyrp2.app.security.KeystoreSessionStore
import br.com.fsyrp2.app.ui.components.FsyFormat
import java.time.Instant
import java.time.format.DateTimeFormatter

// --- Cores fixas (sobre o azul oficial) ---------------------------------------------------

private val White = ColorProvider(Color.White)
private val WhiteSoft = ColorProvider(Color(0xEBFFFFFF))
private val WhiteTrack = ColorProvider(Color(0x40FFFFFF))
private val Sun = ColorProvider(Color(0xFFFFE48A))
private val InkFixed = ColorProvider(Color(0xFF0F172A))
private val CoralDot = ColorProvider(Color(0xFFFC4E6D))
private val HHMM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/** Cor da categoria (a mesma da agenda do app e do site). */
private fun categoryColor(category: String, staffOnly: Boolean): Color = when {
    staffOnly -> Color(0xFF94A3B8)
    category == "Espiritual" -> Color(0xFF007DA5)
    category == "Alimentação" -> Color(0xFF93C742)
    category == "Show" || category == "Baile" -> Color(0xFFFC4E6D)
    category == "Atividade" -> Color(0xFFF68D2E)
    category == "Logística" -> Color(0xFF01B6D1)
    else -> Color(0xFFFFB81C)
}

private fun TimedItem.staffOnly() = br.com.fsyrp2.app.model.ScheduleVisibility.isStaffOnly(item)
private fun TimedItem.startLabel() = start.format(HHMM)
private fun TimedItem.endLabel() = end.format(HHMM)
private fun agendaLink(id: String?) = br.com.fsyrp2.app.security.DeepLinkParser.buildTabUrl(br.com.fsyrp2.app.model.AppTab.AGENDA, id)
private fun noticeLink(id: String?) = br.com.fsyrp2.app.security.DeepLinkParser.buildTabUrl(br.com.fsyrp2.app.model.AppTab.AVISOS, id)

/** Só para testes: snapshot e relógio fixos (o armazenamento real usa o Keystore). */
object WidgetTestHooks {
    @Volatile var snapshot: WidgetSnapshotDto? = null
    @Volatile var now: Instant? = null
}

private fun loadSnapshot(context: Context): WidgetSnapshotDto? =
    WidgetTestHooks.snapshot ?: KeystoreSessionStore(context).loadWidgetSnapshot()

private fun widgetNow(): Instant = WidgetTestHooks.now ?: Instant.now()

// --- Peças --------------------------------------------------------------------------------

@Composable
private fun BlueFrame(open: Intent, description: String, content: @Composable () -> Unit) {
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(R.dimen.fsy_widget_radius)
            .background(ImageProvider(R.drawable.fsy_widget_bg_now))
            .clickable(actionStartActivity(open))
            .semantics { contentDescription = description }
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) { content() }
}

@Composable
private fun PaperFrame(open: Intent, description: String, content: @Composable () -> Unit) {
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(R.dimen.fsy_widget_radius)
            .background(WColors.paper)
            .clickable(actionStartActivity(open))
            .semantics { contentDescription = description }
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) { content() }
}

/** Cabeçalho: templo, nome e o botão "Atualizar" (alvo de 40 dp). */
@Composable
private fun Header(title: String, onBlue: Boolean, refresh: Boolean = true, badge: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = GlanceModifier.fillMaxWidth()) {
        Image(
            provider = ImageProvider(R.drawable.fsy_official_temple_only),
            contentDescription = null,
            modifier = GlanceModifier.size(width = 12.dp, height = 24.dp).cornerRadius(6.dp),
        )
        Spacer(GlanceModifier.width(8.dp))
        if (badge != null) {
            Box(
                modifier = GlanceModifier.cornerRadius(999.dp).background(Sun).padding(horizontal = 8.dp, vertical = 2.dp),
            ) { Text(badge, style = TextStyle(color = InkFixed, fontSize = 11.sp, fontWeight = FontWeight.Bold), maxLines = 1) }
            Spacer(GlanceModifier.width(6.dp))
        }
        Text(
            title,
            style = TextStyle(color = if (onBlue) WhiteSoft else WColors.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
            modifier = GlanceModifier.defaultWeight(),
        )
        if (refresh) {
            Box(
                modifier = GlanceModifier
                    .size(36.dp)
                    .cornerRadius(18.dp)
                    .clickable(actionRunCallback<RefreshWidgetsAction>())
                    .semantics { contentDescription = "Atualizar" },
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.fsy_widget_ic_refresh),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(if (onBlue) WhiteSoft else WColors.muted),
                    modifier = GlanceModifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun Pill(text: String, bg: ColorProvider, fg: ColorProvider) {
    Box(modifier = GlanceModifier.cornerRadius(999.dp).background(bg).padding(horizontal = 9.dp, vertical = 3.dp)) {
        Text(text, style = TextStyle(color = fg, fontSize = 11.sp, fontWeight = FontWeight.Bold), maxLines = 1)
    }
}

@Composable
private fun DayPills(activeDay: String?, onBlue: Boolean) {
    Row(modifier = GlanceModifier.fillMaxWidth()) {
        DAY_PILLS.forEachIndexed { i, (key, wd, num) ->
            val on = key == activeDay
            Box(
                modifier = GlanceModifier
                    .defaultWeight()
                    .cornerRadius(10.dp)
                    .background(if (on) Sun else if (onBlue) WhiteTrack else WColors.card)
                    .padding(vertical = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "$wd $num",
                    style = TextStyle(color = if (on) InkFixed else if (onBlue) White else WColors.ink, fontSize = 12.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium),
                    maxLines = 1,
                )
            }
            if (i < DAY_PILLS.lastIndex) Spacer(GlanceModifier.width(4.dp))
        }
    }
}

// --- 1. FSY · Agora ----------------------------------------------------------------------

class NextActivityWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(DpSize(110.dp, 50.dp), DpSize(110.dp, 110.dp), DpSize(250.dp, 50.dp), DpSize(250.dp, 110.dp), DpSize(250.dp, 180.dp))
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = loadSnapshot(context)
        val items = snapshot?.let { WidgetModel.activities(it) }
        val state = WidgetModel.now(items.orEmpty(), widgetNow())
        provideContent {
            GlanceTheme {
                val size = LocalSize.current
                val tiny = size.height < 100.dp
                val wide = size.width >= 200.dp
                val tall = size.height >= 170.dp
                val description = when (state) {
                    is NowState.Live -> "Agora: ${state.current.item.title}, até ${state.current.endLabel()}"
                    is NowState.Gap -> "A seguir às ${state.next.startLabel()}: ${state.next.item.title}"
                    is NowState.Night -> "Amanhã às ${state.next.startLabel()}: ${state.next.item.title}"
                    is NowState.Before -> "Faltam ${state.days} dias para o FSY"
                    NowState.After -> "FSY concluído"
                }
                val open = when (state) {
                    is NowState.Live -> linkIntent(context, agendaLink(state.current.item.id))
                    is NowState.Gap -> linkIntent(context, agendaLink(state.next.item.id))
                    is NowState.Night -> linkIntent(context, agendaLink(state.next.item.id))
                    else -> openAgendaIntent(context)
                }
                BlueFrame(open, description) {
                    Column(modifier = GlanceModifier.fillMaxSize()) {
                        if (!tiny) {
                            Header(
                                when (state) {
                                    is NowState.Live, is NowState.Gap -> "Hoje no FSY"
                                    is NowState.Night -> "Amanhã no FSY"
                                    else -> "FSY Ribeirão Preto 2"
                                },
                                onBlue = true,
                                refresh = wide,
                            )
                            Spacer(GlanceModifier.height(2.dp))
                        }
                        when {
                            items == null -> BeforeContent(EventCalendar.daysUntilStart(widgetNow()), null, tiny, wide, tall, signedOut = true)
                            else -> when (state) {
                                is NowState.Live -> LiveContent(context, state, tiny, showNext = wide && size.height >= 160.dp)
                                is NowState.Gap -> UpcomingContent(
                                    label = if (state.firstOfDay) "Hoje às ${state.next.startLabel()}" else "Livre até ${state.next.startLabel()}",
                                    next = state.next, tiny = tiny,
                                )
                                is NowState.Night -> UpcomingContent(label = "Boa noite! Amanhã às ${state.next.startLabel()}", next = state.next, tiny = tiny)
                                is NowState.Before -> BeforeContent(state.days, state.first, tiny, wide, tall, signedOut = false)
                                NowState.After -> AfterContent(tiny)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveContent(context: Context, state: NowState.Live, tiny: Boolean, showNext: Boolean) {
    val cur = state.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Pill("AGORA", Sun, InkFixed)
        Spacer(GlanceModifier.width(6.dp))
        Text(
            if (cur.staffOnly()) "Só equipe" else cur.item.normalizedCategory,
            style = TextStyle(color = WhiteSoft, fontSize = 12.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
        )
    }
    Spacer(GlanceModifier.height(3.dp))
    Text(
        cur.item.title,
        style = TextStyle(color = White, fontSize = if (tiny) 15.sp else 18.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif),
        maxLines = if (tiny) 1 else 2,
    )
    if (!tiny) {
        Text(
            listOfNotNull(cur.item.location.takeIf { it.isNotBlank() }, "até ${cur.endLabel()}").joinToString(" · "),
            style = TextStyle(color = WhiteSoft, fontSize = 13.sp),
            maxLines = 1,
        )
        Spacer(GlanceModifier.height(5.dp))
        LinearProgressIndicator(
            progress = state.progress,
            modifier = GlanceModifier.fillMaxWidth().height(5.dp).cornerRadius(3.dp),
            color = Sun,
            backgroundColor = WhiteTrack,
        )
    }
    val next = state.next
    if (showNext && next != null) {
        Spacer(GlanceModifier.height(6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = GlanceModifier
                .fillMaxWidth()
                .clickable(actionStartActivity(linkIntent(context, agendaLink(next.item.id)))),
        ) {
            Text("A seguir", style = TextStyle(color = Sun, fontSize = 11.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            Spacer(GlanceModifier.width(8.dp))
            Text(next.startLabel(), style = TextStyle(color = White, fontSize = 13.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            Spacer(GlanceModifier.width(8.dp))
            Text(next.item.title, style = TextStyle(color = White, fontSize = 13.sp), maxLines = 1, modifier = GlanceModifier.defaultWeight())
        }
    }
}

@Composable
private fun UpcomingContent(label: String, next: TimedItem, tiny: Boolean) {
    Text(label, style = TextStyle(color = Sun, fontSize = 13.sp, fontWeight = FontWeight.Bold), maxLines = 1)
    Spacer(GlanceModifier.height(2.dp))
    Text(
        next.item.title,
        style = TextStyle(color = White, fontSize = if (tiny) 15.sp else 18.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif),
        maxLines = if (tiny) 1 else 2,
    )
    if (!tiny && next.item.location.isNotBlank()) {
        Text(next.item.location, style = TextStyle(color = WhiteSoft, fontSize = 13.sp), maxLines = 1)
    }
}

@Composable
private fun BeforeContent(days: Int, first: TimedItem?, tiny: Boolean, wide: Boolean, tall: Boolean, signedOut: Boolean) {
    val big = when {
        days <= 0 -> "Hoje!"
        days == 1 -> "Amanhã!"
        else -> "$days"
    }
    Row(verticalAlignment = Alignment.Bottom) {
        Text(big, style = TextStyle(color = White, fontSize = if (tiny) 24.sp else 40.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        if (days > 1) {
            Spacer(GlanceModifier.width(6.dp))
            Text("dias para o FSY", style = TextStyle(color = WhiteSoft, fontSize = if (tiny) 12.sp else 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
        }
    }
    if (!tiny) {
        Text(
            when {
                signedOut -> "Entre no app para ver sua agenda"
                days <= 1 && first != null -> "Chegada às ${first.startLabel()} · Ipê Park Hotel"
                else -> "06 a 10 de fevereiro · Ipê Park Hotel"
            },
            style = TextStyle(color = WhiteSoft, fontSize = 13.sp),
            maxLines = 1,
        )
        if (wide && tall) {
            Spacer(GlanceModifier.height(2.dp))
            Text("Alegrar-se em Cristo", style = TextStyle(color = Sun, fontSize = 14.sp, fontStyle = FontStyle.Italic, fontFamily = FontFamily.Serif), maxLines = 1)
            Spacer(GlanceModifier.height(6.dp))
            DayPills(activeDay = null, onBlue = true)
        }
    }
}

@Composable
private fun AfterContent(tiny: Boolean) {
    Text("Obrigado por viver o FSY!", style = TextStyle(color = White, fontSize = if (tiny) 15.sp else 18.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif), maxLines = 2)
    if (!tiny) Text("Alegrar-se em Cristo · Filipenses 4:4", style = TextStyle(color = WhiteSoft, fontSize = 13.sp), maxLines = 1)
}

// --- 2. Agenda do dia --------------------------------------------------------------------

class DayAgendaWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(DpSize(180.dp, 110.dp), DpSize(250.dp, 110.dp), DpSize(250.dp, 200.dp))
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = loadSnapshot(context)
        val items = snapshot?.let { WidgetModel.activities(it) }
        val view = items?.let { WidgetModel.agenda(it, widgetNow()) }
        provideContent {
            GlanceTheme {
                val wide = LocalSize.current.width >= 230.dp
                val height = LocalSize.current.height
                val description = when {
                    items == null -> "Agenda do dia. Entre no app para ver."
                    view == null -> "Agenda do FSY"
                    else -> "Agenda ${view.badge.lowercase()}, ${view.heading}, ${view.items.size} atividades"
                }
                PaperFrame(openAgendaIntent(context), description) {
                    Column(modifier = GlanceModifier.fillMaxSize()) {
                        Header(view?.heading ?: "Agenda do FSY", onBlue = false, badge = view?.badge)
                        Spacer(GlanceModifier.height(6.dp))
                        when {
                            items == null -> Text("Entre no app para ver a agenda", style = TextStyle(color = WColors.muted, fontSize = 13.sp))
                            view == null -> Text("Que semana! A programação continua no app.", style = TextStyle(color = WColors.muted, fontSize = 13.sp), maxLines = 2)
                            else -> {
                                val upcoming = view.items.filter { it.item.id !in view.pastIds }
                                val past = view.items.size - upcoming.size
                                if (upcoming.isEmpty()) {
                                    Text("As atividades deste dia terminaram.", style = TextStyle(color = WColors.muted, fontSize = 13.sp))
                                } else {
                                    // Quantas linhas cabem (cabeçalho ~42 dp; linha ~ 40/50 dp); o resto vira "+N no app".
                                    val rowH = if (wide) 50 else 40
                                    val fit = (((height.value - 64f) / rowH).toInt()).coerceIn(1, 8)
                                    val shown = upcoming.take(fit)
                                    shown.forEach { t -> AgendaRow(context, t, isCurrent = t.item.id == view.currentId, wide = wide) }
                                    val more = upcoming.size - shown.size
                                    val footer = listOfNotNull(
                                        if (more > 0) "+$more mais tarde" else null,
                                        if (past > 0) (if (past == 1) "1 já passou" else "$past já passaram") else null,
                                    ).joinToString(" · ")
                                    if (footer.isNotEmpty()) {
                                        Text(footer, style = TextStyle(color = WColors.primary, fontSize = 11.sp, fontWeight = FontWeight.Medium), modifier = GlanceModifier.padding(start = 4.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AgendaRow(context: Context, t: TimedItem, isCurrent: Boolean, wide: Boolean) {
    Column(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 4.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = GlanceModifier
                .fillMaxWidth()
                .cornerRadius(12.dp)
                .background(if (isCurrent) WColors.sun else WColors.card)
                .clickable(actionStartActivity(linkIntent(context, agendaLink(t.item.id))))
                .padding(end = 8.dp),
        ) {
            Box(
                modifier = GlanceModifier
                    .width(5.dp)
                    .height(if (wide && t.item.location.isNotBlank()) 44.dp else 34.dp)
                    .background(ColorProvider(categoryColor(t.item.normalizedCategory, t.staffOnly()))),
            ) {}
            Spacer(GlanceModifier.width(8.dp))
            Text(
                t.startLabel(),
                style = TextStyle(color = if (isCurrent) WColors.onSun else WColors.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold),
                modifier = GlanceModifier.width(42.dp),
                maxLines = 1,
            )
            Column(modifier = GlanceModifier.defaultWeight().padding(vertical = 4.dp)) {
                Text(
                    t.item.title,
                    style = TextStyle(color = if (isCurrent) WColors.onSun else WColors.ink, fontSize = 13.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
                if (wide && t.item.location.isNotBlank()) {
                    Text(t.item.location, style = TextStyle(color = if (isCurrent) WColors.onSun else WColors.muted, fontSize = 11.sp), maxLines = 1)
                }
            }
            if (isCurrent) Pill("agora", ColorProvider(Color(0xFF005E7C)), White)
            else if (t.staffOnly()) Pill("equipe", WColors.card, WColors.muted)
        }
    }
}

// --- 3. Avisos ---------------------------------------------------------------------------

class AnnouncementsWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(DpSize(110.dp, 50.dp), DpSize(110.dp, 110.dp), DpSize(250.dp, 110.dp), DpSize(250.dp, 180.dp))
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = loadSnapshot(context)
        val unread = snapshot?.unreadAnnouncementCount
        val list = snapshot?.announcements.orEmpty()
        val urgentUnread = list.count { it.isUrgent && !it.isRead }
        val now = widgetNow()
        val description = when {
            snapshot == null -> "Avisos. Entre no app para ver."
            unread == null -> "Avisos. Abra o app para atualizar."
            unread == 0 -> "Avisos: tudo em dia"
            else -> "$unread avisos novos" + if (urgentUnread > 0) ", $urgentUnread urgentes" else ""
        }
        provideContent {
            GlanceTheme {
                val size = LocalSize.current
                val tiny = size.height < 100.dp
                val rows = when {
                    tiny -> 0
                    size.height >= 220.dp -> 3
                    size.height >= 150.dp -> 2
                    else -> 1
                }
                PaperFrame(linkIntent(context, noticeLink(null)), description) {
                    Column(modifier = GlanceModifier.fillMaxSize()) {
                        if (!tiny) {
                            Header("Avisos", onBlue = false, refresh = size.width >= 200.dp)
                            Spacer(GlanceModifier.height(4.dp))
                        }
                        when {
                            snapshot == null -> Text("Entre no app para ver os avisos", style = TextStyle(color = WColors.muted, fontSize = 13.sp))
                            unread == null -> Text("Abra o app para atualizar", style = TextStyle(color = WColors.muted, fontSize = 13.sp))
                            else -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (unread > 0) {
                                        Text(unread.toString(), style = TextStyle(color = WColors.primary, fontSize = if (tiny) 22.sp else 28.sp, fontWeight = FontWeight.Bold))
                                        Spacer(GlanceModifier.width(6.dp))
                                        Text(if (unread == 1) "novo" else "novos", style = TextStyle(color = WColors.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium))
                                    } else {
                                        Text("Tudo em dia", style = TextStyle(color = WColors.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold))
                                    }
                                    if (urgentUnread > 0) {
                                        Spacer(GlanceModifier.width(8.dp))
                                        Pill(if (urgentUnread == 1) "1 urgente" else "$urgentUnread urgentes", WColors.urgentBg, WColors.onUrgent)
                                    }
                                }
                                list.take(rows).forEach { n ->
                                    Spacer(GlanceModifier.height(5.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = GlanceModifier
                                            .fillMaxWidth()
                                            .cornerRadius(12.dp)
                                            .background(if (n.isUrgent) WColors.urgentBg else WColors.card)
                                            .clickable(actionStartActivity(linkIntent(context, noticeLink(n.id))))
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                    ) {
                                        if (!n.isRead) {
                                            Box(modifier = GlanceModifier.size(8.dp).cornerRadius(4.dp).background(CoralDot)) {}
                                            Spacer(GlanceModifier.width(6.dp))
                                        }
                                        Text(
                                            n.title,
                                            style = TextStyle(
                                                color = if (n.isUrgent) WColors.onUrgent else WColors.ink,
                                                fontSize = 13.sp,
                                                fontWeight = if (n.isRead) FontWeight.Normal else FontWeight.Bold,
                                            ),
                                            maxLines = 1,
                                            modifier = GlanceModifier.defaultWeight(),
                                        )
                                        FsyFormat.relative(n.createdAt, now)?.let {
                                            Spacer(GlanceModifier.width(6.dp))
                                            Text(it, style = TextStyle(color = WColors.muted, fontSize = 11.sp), maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// --- 4. Contagem -------------------------------------------------------------------------

class EventCalendarWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(DpSize(110.dp, 50.dp), DpSize(110.dp, 110.dp), DpSize(250.dp, 110.dp))
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val now = widgetNow()
        val today = EventCalendar.dayKey(now)
        val activeDay = EventCalendar.DAY_DATES.entries.firstOrNull { it.value.toString() == today && it.key != "dia0" }?.key
        val dayNumber = activeDay?.removePrefix("dia")?.toIntOrNull()
        val days = EventCalendar.daysUntilStart(now)
        val after = now.isAfter(EventCalendar.PARTICIPANTS_END.toInstant())
        val headline = when {
            dayNumber != null -> "Dia $dayNumber de 5"
            after -> "Obrigado!"
            days <= 0 -> "É hoje!"
            days == 1 -> "Amanhã!"
            else -> "$days dias"
        }
        provideContent {
            GlanceTheme {
                val size = LocalSize.current
                val tiny = size.height < 100.dp
                val wide = size.width >= 200.dp
                BlueFrame(openAgendaIntent(context), "$headline. FSY de 6 a 10 de fevereiro de 2027, Ipê Park Hotel") {
                    Column(modifier = GlanceModifier.fillMaxSize()) {
                        if (size.height >= 150.dp) {
                            Header("FSY Ribeirão Preto 2", onBlue = true, refresh = false)
                            Spacer(GlanceModifier.height(2.dp))
                        }
                        Text(headline, style = TextStyle(color = White, fontSize = if (tiny) 22.sp else 30.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                        if (!tiny) {
                            Text(
                                when {
                                    dayNumber != null -> EventCalendar.DAY_LABELS[activeDay].orEmpty() + " · Alegrar-se em Cristo"
                                    after -> "Alegrar-se em Cristo · Filipenses 4:4"
                                    days > 1 -> "para o FSY · 06 a 10 fev"
                                    else -> "06 a 10 de fevereiro · Ipê Park Hotel"
                                },
                                style = TextStyle(color = WhiteSoft, fontSize = 12.sp),
                                maxLines = 1,
                            )
                            if (wide) {
                                Spacer(GlanceModifier.height(8.dp))
                                DayPills(activeDay = activeDay, onBlue = true)
                            }
                        }
                    }
                }
            }
        }
    }
}

// --- 5. Minha companhia ------------------------------------------------------------------

class CompanyWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(DpSize(110.dp, 50.dp), DpSize(110.dp, 110.dp), DpSize(250.dp, 110.dp))
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = loadSnapshot(context)
        val company = snapshot?.company
        val base = company?.colorHex?.let { hex ->
            runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrNull()
        } ?: Color(0xFF007DA5)
        // Texto escuro em cores claras (ex.: amarelo), branco nas escuras: contraste sempre legível.
        val light = base.luminance() > 0.45f
        val fg = ColorProvider(if (light) Color(0xFF0F172A) else Color.White)
        val fgSoft = ColorProvider(if (light) Color(0xCC0F172A) else Color(0xE6FFFFFF))
        val description = when {
            snapshot == null -> "Minha companhia. Entre no app."
            company == null -> "Minha companhia: ainda não definida"
            else -> "Minha companhia: ${company.name}" + (company.meetingPlace?.let { ". Reunião: $it" } ?: "")
        }
        provideContent {
            GlanceTheme {
                val size = LocalSize.current
                val tiny = size.height < 100.dp
                Box(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .appWidgetBackground()
                        .cornerRadius(R.dimen.fsy_widget_radius)
                        .background(if (company != null) ColorProvider(base) else WColors.paper)
                        .clickable(actionStartActivity(linkIntent(context, "fsyrp2://inicio")))
                        .semantics { contentDescription = description }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Column(modifier = GlanceModifier.fillMaxSize()) {
                        if (company == null) {
                            Header("Minha companhia", onBlue = false, refresh = false)
                            Spacer(GlanceModifier.height(4.dp))
                            Text(
                                if (snapshot == null) "Entre no app para ver sua companhia" else "Sua companhia aparece aqui quando for definida.",
                                style = TextStyle(color = WColors.muted, fontSize = 13.sp),
                                maxLines = 3,
                            )
                        } else {
                            if (!tiny) Text("Minha companhia", style = TextStyle(color = fgSoft, fontSize = 12.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                            Text(company.name, style = TextStyle(color = fg, fontSize = if (tiny) 16.sp else 20.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif), maxLines = 1)
                            if (!tiny) {
                                company.motto?.let {
                                    Text("“$it”", style = TextStyle(color = fgSoft, fontSize = 13.sp, fontStyle = FontStyle.Italic, fontFamily = FontFamily.Serif), maxLines = 1)
                                }
                                Spacer(GlanceModifier.height(4.dp))
                                if (company.counselorFirstNames.isNotEmpty()) {
                                    Text("Consultores: ${WidgetModel.joinNames(company.counselorFirstNames)}", style = TextStyle(color = fg, fontSize = 13.sp), maxLines = 1)
                                }
                                company.meetingPlace?.let {
                                    Text("Reunião: $it", style = TextStyle(color = fg, fontSize = 13.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
