package dev.watchtracker.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import dev.watchtracker.ui.theme.Palette

/**
 * Atom marks the words that matter with `**double asterisks**`. This turns them into bold text in
 * Atom's accent colour (no background) and drops the markers, so no stray asterisks ever reach
 * the screen. Unpaired markers are removed too.
 */
fun emphasized(text: String, ink: Color): AnnotatedString = buildAnnotatedString {
    val parts = text.split("**")
    // An odd number of markers leaves the last one unpaired: treat it as plain text.
    val paired = if (parts.size % 2 == 1) parts.size else parts.size - 1
    parts.forEachIndexed { i, part ->
        val clean = part.replace("*", "")
        if (i % 2 == 1 && i < paired) {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = ink)) { append(clean) }
        } else {
            append(clean)
        }
    }
}

/** [emphasized] in Atom's accent: bold blue words, the same in chat and on every card. */
@Composable
@ReadOnlyComposable
fun emphasized(text: String): AnnotatedString = emphasized(text, Palette.accent)

/** Plain text with any markers removed, for one-line labels that can't carry styling. */
fun String.withoutMarkers(): String = replace("**", "").replace("*", "")
