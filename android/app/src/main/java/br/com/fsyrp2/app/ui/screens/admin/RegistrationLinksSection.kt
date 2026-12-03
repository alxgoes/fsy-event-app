package br.com.fsyrp2.app.ui.screens.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import br.com.fsyrp2.app.model.RegistrationLinkAccountDto
import br.com.fsyrp2.app.model.RegistrationLinkConfirmedDto
import br.com.fsyrp2.app.model.RegistrationLinkPersonDto
import br.com.fsyrp2.app.model.RegistrationLinkSuggestionDto
import br.com.fsyrp2.app.model.RegistrationLinksDto
import br.com.fsyrp2.app.network.FriendlyErrors
import br.com.fsyrp2.app.state.FsyAppState
import br.com.fsyrp2.app.ui.components.FsyButton
import br.com.fsyrp2.app.ui.components.FsyOutlinedButton
import br.com.fsyrp2.app.ui.components.FsySectionCard
import br.com.fsyrp2.app.ui.components.FsyTextButton
import br.com.fsyrp2.app.ui.icons.FsyIcons
import br.com.fsyrp2.app.ui.theme.FsyPalette
import kotlinx.coroutines.launch

private fun birth(iso: String?): String? =
    iso?.takeIf { Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(it) }?.split("-")?.let { (y, m, d) -> "$d/$m/$y" }

private fun registrationLines(r: RegistrationLinkPersonDto): List<String> = listOfNotNull(
    listOf(r.roleCategory, r.status).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { null },
    listOfNotNull(birth(r.birthDate)?.let { "Nascimento $it" }, r.sex?.removePrefix("Sexo ")).joinToString(" · ").ifBlank { null },
    listOfNotNull(r.stakeName, r.wardName).joinToString(" · ").ifBlank { null },
    r.email,
)

private fun accountLines(a: RegistrationLinkAccountDto): List<String> = listOfNotNull(
    listOfNotNull(if (a.role == "consultor") "Consultor(a)" else "Jovem", a.companyName).joinToString(" · "),
    a.email,
    a.stake,
)

@Composable
private fun PersonBox(title: String, name: String, lines: List<String>, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/**
 * Vínculos entre inscrições da planilha e contas do portal (mesmo contrato do site).
 * O app só sugere pares parecidos; quem decide é a gestão.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RegistrationLinksSection(appState: FsyAppState, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<RegistrationLinksDto?>(null) }
    var loading by remember { mutableStateOf(true) }
    var busyKey by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var toUnlink by remember { mutableStateOf<RegistrationLinkConfirmedDto?>(null) }

    fun reload() {
        scope.launch {
            loading = true
            error = null
            try {
                data = appState.apiClient.fetchRegistrationLinks(appState.withValidSession())
            } catch (e: Exception) {
                error = FriendlyErrors.of(e, "Não foi possível carregar os vínculos.")
            } finally {
                loading = false
            }
        }
    }
    LaunchedEffect(Unit) { reload() }

    fun decide(s: RegistrationLinkSuggestionDto, decision: String) {
        val key = "${s.registration.dedupKey}|${s.account.profileId}"
        busyKey = key
        message = null
        error = null
        scope.launch {
            try {
                appState.apiClient.decideRegistrationLink(appState.withValidSession(), s.registration.dedupKey, s.account.profileId, decision)
                message = if (decision == "confirmar") "${s.account.fullName} vinculado(a) à inscrição." else "Sugestão recusada. Ela não aparece mais."
                reload()
            } catch (e: Exception) {
                error = FriendlyErrors.of(e, "Não foi possível registrar a decisão.")
            } finally {
                busyKey = null
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            FsySectionCard {
                Text("Contas para vincular", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Comparamos o nome de cada inscrito com as contas criadas no portal. Confirme só quando for a mesma pessoa: a inscrição e a conta viram um só perfil, e o sexo, a estaca e o telefone da planilha completam a conta.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (loading && data == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        error?.let { e -> item { Text(e, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) } }
        message?.let { m -> item { Text(m, color = FsyPalette.Success, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold) } }

        val current = data
        if (current != null) {
            if (current.suggestions.isEmpty()) {
                item {
                    Text(
                        buildString {
                            append("Nenhuma sugestão pendente.")
                            if (current.unmatchedRegistrations > 0) append(" ${current.unmatchedRegistrations} inscrição(ões) ainda sem conta parecida no portal.")
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(current.suggestions, key = { "${it.registration.dedupKey}|${it.account.profileId}" }) { s ->
                val key = "${s.registration.dedupKey}|${s.account.profileId}"
                FsySectionCard {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            if (s.score >= 80) "Muito parecido" else "Parecido",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (s.score >= 80) FsyPalette.Success else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        s.reasons.forEach { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    Spacer(Modifier.size(8.dp))
                    PersonBox("Inscrição (planilha)", s.registration.fullName, registrationLines(s.registration))
                    Spacer(Modifier.size(6.dp))
                    PersonBox("Conta no portal", s.account.fullName, accountLines(s.account))
                    Spacer(Modifier.size(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FsyButton(
                            onClick = { decide(s, "confirmar") },
                            enabled = busyKey != key,
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                        ) {
                            Icon(FsyIcons.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("É a mesma pessoa")
                        }
                        FsyOutlinedButton(
                            onClick = { decide(s, "recusar") },
                            enabled = busyKey != key,
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                        ) { Text("Não é a mesma pessoa") }
                    }
                }
            }
            item {
                Text(
                    "Vinculados (${current.confirmed.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            items(current.confirmed, key = { "ok-${it.account.profileId}" }) { c ->
                FsySectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(c.registration.fullName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                "Conta: ${c.account.fullName}" + (c.account.email?.let { " · $it" } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        FsyTextButton(onClick = { toUnlink = c }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) { Text("Desfazer") }
                    }
                }
            }
        }
    }

    toUnlink?.let { c ->
        AlertDialog(
            onDismissRequest = { toUnlink = null },
            title = { Text("Desfazer vínculo?") },
            text = { Text("A inscrição de ${c.registration.fullName} deixa de estar ligada à conta de ${c.account.fullName}.") },
            confirmButton = {
                FsyButton(onClick = {
                    val target = c
                    toUnlink = null
                    scope.launch {
                        try {
                            appState.apiClient.unlinkRegistration(appState.withValidSession(), target.account.profileId)
                            message = "Vínculo desfeito."
                            reload()
                        } catch (e: Exception) {
                            error = FriendlyErrors.of(e, "Não foi possível desfazer o vínculo.")
                        }
                    }
                }) { Text("Desfazer") }
            },
            dismissButton = { FsyTextButton(onClick = { toUnlink = null }) { Text("Cancelar") } },
        )
    }
}
