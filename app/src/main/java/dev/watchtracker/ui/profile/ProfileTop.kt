package dev.watchtracker.ui.profile

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.BioAge
import dev.watchtracker.domain.EnergyScore
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.atom.AtomColor
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.atom.AtomMotion
import dev.watchtracker.ui.components.CardTheme
import dev.watchtracker.ui.components.CardThemes
import dev.watchtracker.ui.components.PillButton
import dev.watchtracker.ui.components.PixelGlyph
import dev.watchtracker.ui.components.SquircleRing
import dev.watchtracker.ui.components.ThemedTile
import dev.watchtracker.ui.components.grain
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.pixelPattern
import dev.watchtracker.ui.connectors.BrandLogo
import dev.watchtracker.ui.theme.Condensed
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import java.util.Locale
import kotlin.math.abs

private val Younger = Color(0xFF34A27C)
private val Older = Color(0xFFE88A47)

/**
 * The member card: a vivid pixel-pattern card with the avatar, name, body facts, focus chips and
 * three running stats, with Atom playing among the tiles. Tapping it edits the profile.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun IdentityCard(
    name: String,
    facts: List<String>,
    chips: List<String>,
    stats: List<Pair<String, String>>,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
    theme: CardTheme = CardThemes.atom,
    /** The Google account photo; the name's initial stands in without one. */
    photo: androidx.compose.ui.graphics.ImageBitmap? = null,
) {
    val shape = RoundedCornerShape(28.dp)
    Box(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(theme.fill)
            .grain(0.12f)
            .clickable(role = Role.Button, onClickLabel = "Edit profile", onClick = onEdit),
    ) {
        Canvas(Modifier.matchParentSize()) { pixelPattern(theme, 1) }
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Row {
                Column(Modifier.weight(1f)) {
                    Box(
                        Modifier.size(54.dp).clip(RoundedCornerShape(16.dp)).background(theme.ink),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (photo != null) {
                            androidx.compose.foundation.Image(
                                photo,
                                null,
                                Modifier.matchParentSize(),
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            )
                        } else {
                            Text(
                                name.trim().firstOrNull()?.uppercase() ?: "Y",
                                style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 26.sp),
                                color = theme.fill,
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        name,
                        style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 30.sp, letterSpacing = (-0.6).sp, lineHeight = 32.sp),
                        color = theme.ink,
                        maxLines = 1,
                    )
                    Text(
                        facts.joinToString("  ·  ").ifEmpty { "Tap to tell Atom about you" },
                        Modifier.padding(top = 2.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = theme.ink.copy(alpha = 0.72f),
                    )
                }
                Atom(
                    Modifier.padding(top = 6.dp),
                    size = 78.dp,
                    color = AtomColor.LEMON,
                    expression = AtomExpression.HAPPY,
                    motion = AtomMotion.BOB,
                    appear = false,
                )
            }
            if (chips.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    chips.forEach { chip ->
                        Text(
                            chip,
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(theme.ink.copy(alpha = 0.1f))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = theme.ink,
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(theme.ink.copy(alpha = 0.12f)))
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth()) {
                stats.forEach { (value, label) ->
                    Column(Modifier.weight(1f)) {
                        Text(value, style = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.SemiBold, fontSize = 22.sp), color = theme.ink, maxLines = 1)
                        Text(label, style = MaterialTheme.typography.labelSmall, color = theme.ink.copy(alpha = 0.65f), maxLines = 1)
                    }
                }
            }
        }
    }
}

/** One 30-day average: glyph, value, label and a thin bar for where it sits on its scale. */
internal data class MiniStat(val theme: CardTheme, val value: String, val label: String, val fraction: Float, val color: Color)

/**
 * Biological age and energy side by side, then whichever 30-day averages exist. Before a score
 * can be computed its half shows how many tracked nights it still needs, never a blank.
 */
@Composable
internal fun ScoresCard(
    bio: BioAge?,
    realAge: Int,
    energy: EnergyScore?,
    nights: Int,
    stats: List<MiniStat>,
    modifier: Modifier = Modifier,
) {
    ProfileCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                Column(Modifier.weight(1.25f)) {
                    Label(CardThemes.recovery, "Biological age")
                    Spacer(Modifier.height(8.dp))
                    if (bio == null) {
                        Unlock(nights, BIO_NIGHTS, CardThemes.recovery.fill, "Real age $realAge")
                    } else {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                "%.1f".format(Locale.US, bio.biological),
                                style = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.SemiBold, fontSize = 44.sp, lineHeight = 46.sp),
                                color = Palette.textPrimary,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("vs ${bio.chronological}", Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                        }
                        val delta = bio.delta
                        val tint = if (delta <= 0) Younger else Older
                        Text(
                            when {
                                abs(delta) < 0.5 -> "Right on your age"
                                delta < 0 -> "%.1f yrs younger".format(Locale.US, -delta)
                                else -> "%.1f yrs older".format(Locale.US, delta)
                            },
                            Modifier
                                .padding(top = 2.dp)
                                .clip(RoundedCornerShape(50))
                                .background(tint.copy(alpha = 0.16f))
                                .padding(horizontal = 10.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = tint,
                            maxLines = 1,
                        )
                    }
                }
                Box(Modifier.padding(horizontal = 14.dp).width(1.dp).fillMaxHeight().background(Palette.divider))
                Column(Modifier.weight(1f)) {
                    Label(CardThemes.goals, "Energy")
                    Spacer(Modifier.height(8.dp))
                    if (energy == null) {
                        Unlock(nights, ENERGY_NIGHTS, CardThemes.goals.fill, "From your sleep")
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SquircleRing(energy.score / 100f, CardThemes.goals.deep, size = 56.dp, stroke = 5.dp) {
                                Text("${energy.score}", style = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.SemiBold, fontSize = 20.sp), color = Palette.textPrimary)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (energy.source == dev.watchtracker.domain.EnergySource.SAMSUNG) "From Samsung Health" else energy.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = Palette.textSecondary,
                            maxLines = 1,
                        )
                    }
                }
            }
            if (stats.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.divider))
                Spacer(Modifier.height(14.dp))
                Text("Last 30 days", style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    stats.forEach { s -> MiniStatView(s, Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** Nights a score needs before it means anything. */
internal const val BIO_NIGHTS = 3
internal const val ENERGY_NIGHTS = 1

@Composable
private fun Label(theme: CardTheme, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(theme.fill.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) { PixelGlyph(theme.glyph, theme.fill, size = 11.dp) }
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary, maxLines = 1)
    }
}

/** "1 of 3 nights" with a segmented bar: what a score is waiting for. */
@Composable
private fun Unlock(nights: Int, needed: Int, color: Color, hint: String) {
    val done = nights.coerceIn(0, needed)
    Text(
        "—",
        style = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.SemiBold, fontSize = 44.sp, lineHeight = 46.sp),
        color = Palette.textPrimary,
        maxLines = 1,
    )
    // One quiet line: how many tracked nights the score is waiting on, else what it is based on.
    Text(
        if (needed > 1 && done > 0) "$done of $needed nights" else hint,
        style = MaterialTheme.typography.labelSmall,
        color = if (done > 0) color else Palette.textMuted,
        maxLines = 1,
    )
}

@Composable
private fun MiniStatView(s: MiniStat, modifier: Modifier) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(s.theme.fill.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) { PixelGlyph(s.theme.glyph, s.theme.fill, size = 11.dp) }
            Spacer(Modifier.width(6.dp))
            Text(s.label, style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary, maxLines = 1)
        }
        Spacer(Modifier.height(6.dp))
        Text(s.value, style = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.SemiBold, fontSize = 24.sp), color = Palette.textPrimary, maxLines = 1)
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Palette.track)) {
            Box(Modifier.fillMaxWidth(s.fraction.coerceIn(0.02f, 1f)).height(4.dp).clip(RoundedCornerShape(2.dp)).background(s.color))
        }
    }
}

/**
 * Before any scores exist: one calm card instead of rows of empty rings. Points to Connectors
 * until the watch app is sharing, then says the first night is on its way.
 */
@Composable
internal fun WaitingCard(sharing: Boolean, onConnect: () -> Unit, modifier: Modifier = Modifier) {
    ThemedTile(CardThemes.sleep, modifier.fillMaxWidth(), seed = 2, pattern = true) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Atom(
                size = 58.dp,
                color = AtomColor.LAVENDER,
                expression = if (sharing) AtomExpression.HAPPY else AtomExpression.SLEEPY,
                motion = if (sharing) AtomMotion.BOB else AtomMotion.DOZE,
                appear = false,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                if (sharing) "Your first scores are on the way" else "Waiting for your watch",
                style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 22.sp, letterSpacing = (-0.3).sp),
                color = Palette.textPrimary,
            )
            Text(
                if (sharing) {
                    "Scores fill in after your first night."
                } else {
                    "Connect your watch to see your scores."
                },
                Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = Palette.textSecondary,
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(CardThemes.recovery to "Recovery", CardThemes.sleep to "Sleep", CardThemes.strain to "Strain", CardThemes.goals to "Energy").forEach { (t, label) ->
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(t.fill.copy(alpha = 0.14f))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PixelGlyph(t.glyph, t.fill, size = 10.dp)
                        Spacer(Modifier.width(4.dp))
                        Text(label, style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary)
                    }
                }
            }
            if (!sharing) {
                Spacer(Modifier.height(16.dp))
                PillButton("Connect your watch", onConnect)
            }
        }
    }
}

/** Body stats before any scale data or height: one prompt instead of empty tiles. */
@Composable
internal fun BodyPrompt(onAdd: () -> Unit, modifier: Modifier = Modifier) {
    val theme = CardThemes.stress
    ProfileCard(modifier.fillMaxWidth(), onClick = onAdd) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(theme.fill.copy(alpha = 0.18f)).hairline(RoundedCornerShape(12.dp), strength = 0.5f),
                contentAlignment = Alignment.Center,
            ) { PixelGlyph(theme.glyph, theme.fill, size = 18.dp) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Add your height and weight", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                Text(
                    "More appears when your scale syncs.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.textSecondary,
                )
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Palette.textMuted, modifier = Modifier.size(18.dp))
        }
    }
}
