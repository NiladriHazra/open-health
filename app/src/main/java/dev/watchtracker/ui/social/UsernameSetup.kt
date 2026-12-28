package dev.watchtracker.ui.social

import dev.watchtracker.ui.liquid.ownRow
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.social.SocialRepository
import dev.watchtracker.domain.social.Suggestion
import dev.watchtracker.domain.social.Usernames
import dev.watchtracker.ui.atom.AtomColor
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.atom.AtomMotion
import dev.watchtracker.ui.buddies.CircleIcon
import dev.watchtracker.ui.buddies.PickChip
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * First visit after signing in: pick a @username (checked as you type), a name and your Atom's
 * colour. Friends find you by the username; all three can change later.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UsernameSetup(suggestion: Suggestion?, onBack: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val repo = remember { SocialRepository.get(context) }
    val scope = rememberCoroutineScope()
    BackHandler(onBack = onBack)
    var username by rememberSaveable { mutableStateOf(suggestion?.username.orEmpty()) }
    var name by rememberSaveable { mutableStateOf(suggestion?.name.orEmpty()) }
    var color by rememberSaveable { mutableStateOf(AtomColor.forId(suggestion?.username ?: "me").name) }
    var status by remember { mutableStateOf<String?>(null) }
    var available by remember { mutableStateOf(false) }
    var ideas by remember { mutableStateOf<List<String>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    val normalized = Usernames.normalize(username)

    LaunchedEffect(normalized) {
        available = false
        ideas = emptyList()
        val local = Usernames.problem(normalized)
        if (local != null) { status = if (normalized.isEmpty()) null else Usernames.explain(local); return@LaunchedEffect }
        status = "Checking"
        delay(400)
        repo.check(normalized).onSuccess { (ok, problem, more) ->
            available = ok
            ideas = more
            status = if (ok) "Available" else Usernames.explain(problem)
        }.onFailure { status = it.message }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { CircleIcon(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack) }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp)) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                PersonAtom(color, 96.dp, expression = if (available) AtomExpression.EXCITED else AtomExpression.CURIOUS, motion = if (available) AtomMotion.BOUNCE else AtomMotion.IDLE)
            }
            Spacer(Modifier.height(18.dp))
            Text("Pick your username", style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 30.sp, lineHeight = 34.sp), color = Palette.textPrimary)
            Text("Friends find you by it. You can change it later", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            Spacer(Modifier.height(18.dp))
            SoftField(
                username, { username = it.take(24) }, "username", prefix = "@", keyboard = KeyboardType.Email,
                border = when { available -> Palette.good; status != null && status != "Checking" && normalized.isNotEmpty() -> Palette.critical.copy(alpha = 0.6f); else -> null },
            )
            status?.let {
                Text(it, Modifier.padding(start = 6.dp, top = 6.dp), style = MaterialTheme.typography.bodySmall, color = if (available) Palette.good else Palette.textSecondary)
            }
            if (ideas.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ideas.forEach { idea -> PickChip("@$idea", false) { username = idea } }
                }
            }
            Spacer(Modifier.height(22.dp))
            Text("Your name", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            Spacer(Modifier.height(8.dp))
            SoftField(name, { name = it.take(40) }, "What friends call you", capitalization = KeyboardCapitalization.Words)
            Spacer(Modifier.height(22.dp))
            Text("Your Atom", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            Spacer(Modifier.height(10.dp))
            ColorPicker(color) { color = it }
            Spacer(Modifier.height(24.dp))
        }
        Column(Modifier.padding(horizontal = 22.dp, vertical = 12.dp)) {
            PillButton("Continue", Modifier.ownRow(), busy = busy, enabled = available && name.isNotBlank()) {
                busy = true
                scope.launch {
                    repo.claim(normalized, name.trim(), color).onSuccess { onDone() }.onFailure { status = it.message }
                    busy = false
                }
            }
            Text(
                "Only friends you accept ever see your health data",
                Modifier.fillMaxWidth().padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = Palette.textMuted, textAlign = TextAlign.Center,
            )
        }
    }
}
