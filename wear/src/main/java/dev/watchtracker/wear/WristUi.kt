package dev.watchtracker.wear

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text

private val ink = Color(0xFFF9F9FE)
private val quiet = Color(0xFFBCBFCA)
private val graphite = Color(0xFF202126)
private val sunrise = Color(0xFFFF9566)

@Composable
internal fun WatchHeading(status: String, active: Boolean) {
    Column(Modifier.fillMaxWidth(.88f).padding(vertical = 3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Image(
                painterResource(R.mipmap.ic_launcher_foreground), null,
                Modifier.size(22.dp).clip(CircleShape).graphicsLayer { scaleX = 1.5f; scaleY = 1.5f },
            )
            Text(stringResource(R.string.app_name), fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                color = ink, textAlign = TextAlign.Center)
        }
        Text(if (active) status else "Tracking off", textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall, color = if (active) sunrise else quiet)
    }
}

internal enum class WristMark { SETS, STACK, PHONE, SAVED }

/** Small, text-free illustrations drawn at the watch's native density. */
@Composable
internal fun WristSymbol(mark: WristMark, modifier: Modifier = Modifier) {
    Spacer(modifier.drawWithCache {
        val u = size.minDimension / 32f
        val gold = Brush.verticalGradient(listOf(Color(0xFFFFDCAC), sunrise, Color(0xFFD94C16)))
        val paper = Brush.verticalGradient(listOf(Color(0xFFE5EBFF), Color(0xFF889CF4)), 10*u, 28*u)
        val steel = Brush.verticalGradient(listOf(Color.White, Color(0xFF9A9DA7)), 14*u, 18*u)
        val mint = Brush.verticalGradient(listOf(Color(0xFFABF7D2), Color(0xFF46C696)))
        onDrawBehind {
            when (mark) {
                WristMark.SETS -> {
                    drawRoundRect(steel, Offset(0f, 14*u), Size(32*u, 4*u), CornerRadius(u))
                    for (x in floatArrayOf(6f,21f)) {
                        drawRoundRect(gold, Offset(x*u,5*u), Size(5*u,22*u), CornerRadius(2*u))
                        drawLine(Color.White.copy(.38f), Offset((x+1)*u,7*u), Offset((x+1)*u,21*u), u, StrokeCap.Round)
                    }
                    for (x in floatArrayOf(2f,27f)) {
                        drawRoundRect(gold, Offset(x*u,9*u), Size(3*u,14*u), CornerRadius(1.2f*u))
                    }
                }
                WristMark.STACK -> {
                    drawRoundRect(Color(0xFF5966A7), Offset(7*u,3*u), Size(18*u,12*u), CornerRadius(3*u))
                    drawRoundRect(Color(0xFF919FD8), Offset(4*u,7*u), Size(24*u,14*u), CornerRadius(3*u))
                    drawRoundRect(graphite, Offset(u,10*u), Size(30*u,20*u), CornerRadius(5*u))
                    drawRoundRect(paper, Offset(2*u,11*u), Size(28*u,18*u), CornerRadius(4*u))
                    for (y in floatArrayOf(17f,22f)) {
                        drawLine(Color(0xFF3A477D), Offset(8*u,y*u), Offset((if(y==17f)23f else 18f)*u,y*u), 2*u, StrokeCap.Round)
                    }
                }
                WristMark.PHONE -> {
                    drawRoundRect(gold, Offset(7*u,u), Size(18*u,30*u), CornerRadius(5*u))
                    drawRoundRect(graphite, Offset(9*u,3*u), Size(14*u,26*u), CornerRadius(3*u))
                    drawLine(sunrise, Offset(14*u,26*u), Offset(18*u,26*u), 1.5f*u, StrokeCap.Round)
                    drawLine(ink, Offset(13*u,14*u), Offset(19*u,14*u), 2*u, StrokeCap.Round)
                    drawLine(ink, Offset(16*u,11*u), Offset(16*u,17*u), 2*u, StrokeCap.Round)
                }
                WristMark.SAVED -> {
                    drawCircle(mint, 14*u)
                    drawLine(graphite, Offset(9*u,16*u), Offset(14*u,21*u), 2.8f*u, StrokeCap.Round)
                    drawLine(graphite, Offset(14*u,21*u), Offset(23*u,11*u), 2.8f*u, StrokeCap.Round)
                }
            }
        }
    })
}

@Composable
internal fun WatchTile(mark: WristMark, title: String, detail: String, open: () -> Unit) {
    FilledTonalButton(
        onClick = open, modifier = Modifier.fillMaxWidth(),
        icon = { WristSymbol(mark, Modifier.size(23.dp)) },
        label = { Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) },
        secondaryLabel = { Text(detail, style = MaterialTheme.typography.bodySmall) },
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = graphite, contentColor = ink, secondaryContentColor = quiet,
        ),
        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 5.dp),
    )
}

@Composable
internal fun WatchMessage(mark: WristMark, title: String, hint: String?) {
    Column(Modifier.fillMaxWidth(.91f), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)) {
        WristSymbol(mark, Modifier.size(24.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, color = ink, textAlign = TextAlign.Center)
        if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall,
            color = quiet, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun WatchAction(label: String, enabled: Boolean = true, primary: Boolean = false, click: () -> Unit) {
    FilledTonalButton(
        onClick = click, enabled = enabled, modifier = Modifier.fillMaxWidth(.72f).heightIn(min = 46.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        label = { Text(label, Modifier.fillMaxWidth(), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center) },
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = if (primary) sunrise else graphite, contentColor = if (primary) Color.Black else ink,
        ),
    )
}
