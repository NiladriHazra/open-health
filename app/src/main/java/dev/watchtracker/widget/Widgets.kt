package dev.watchtracker.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.ContentScale
import androidx.glance.layout.fillMaxSize
import dev.watchtracker.MainActivity
import dev.watchtracker.data.GoalStore
import dev.watchtracker.domain.GoalMetric
import dev.watchtracker.notify.AlertNotifier
import java.time.LocalDate

/**
 * Opens the app, at [target] when given (a Home detail such as "SLEEP", or "ATOM"). Each target gets
 * its own action string so launchers don't merge the pending intents of different widgets.
 */
internal fun openApp(context: Context, target: String? = null): Action = actionStartActivity(
    Intent(context, MainActivity::class.java)
        .setAction("dev.watchtracker.widget.OPEN_${target ?: "HOME"}")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .apply { target?.let { putExtra(AlertNotifier.EXTRA_OPEN, it) } },
)

/** The whole widget as one drawn image, sized to the widget, opening the app on tap. */
@Composable
internal fun DrawnWidget(description: String, open: Action, draw: (Context, Float, Float) -> Bitmap) {
    val context = LocalContext.current
    val size = LocalSize.current
    Image(
        provider = ImageProvider(draw(context, size.width.value, size.height.value)),
        contentDescription = description,
        contentScale = ContentScale.FillBounds,
        modifier = GlanceModifier.fillMaxSize().clickable(open),
    )
}

/** Today's snapshot only; an older one would show yesterday's steps and strain as today's. */
internal fun WidgetSnapshot.forToday(): WidgetSnapshot? = takeIf { it.date == LocalDate.now() }

/** What a widget says while there's no snapshot for today yet. */
internal fun waitingLine(context: Context): String =
    if (WidgetSync.load(context) == null) "Launch Open Health once to sync your watch" else "Launch Open Health to catch up on today"

/** The user's steps goal if they set one with Atom, else 10,000. */
internal fun stepGoal(context: Context): Int =
    GoalStore(context).load().firstOrNull { it.metric == GoalMetric.STEPS }?.target?.toInt()?.takeIf { it > 0 } ?: 10_000

/** Shared receiver: every widget keeps the 15-minute background refresh scheduled. */
abstract class OpenWatchReceiver : GlanceAppWidgetReceiver() {
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetSync.schedule(context)
    }
}

// Today: Strain, Recovery and Sleep rings ---------------------------------------------------------

class TodayWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val style = WidgetSync.style(context)
        provideContent {
            val snapshot = WidgetSync.currentDay(context)
            val waiting = if (snapshot == null) waitingLine(context) else ""
            DrawnWidget("Strain, recovery and sleep", openApp(context)) { ctx, w, h ->
                if (snapshot == null) Ink(ctx, w, h, style).calm("Today", Tints.strain, waiting)
                else WidgetArt.today(ctx, w, h, snapshot, style)
            }
        }
    }
}

class TodayWidgetReceiver : OpenWatchReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()
}

// Recovery: one big ring --------------------------------------------------------------------------

class RecoveryWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val style = WidgetSync.style(context)
        provideContent {
            val snapshot = WidgetSync.currentDay(context)
            val waiting = if (snapshot == null) waitingLine(context) else ""
            DrawnWidget("Recovery", openApp(context, "RECOVERY")) { ctx, w, h ->
                if (snapshot == null) Ink(ctx, w, h, style).calm("Recovery", Tints.recovery, waiting)
                else WidgetArt.recovery(ctx, w, h, snapshot, style)
            }
        }
    }
}

class RecoveryWidgetReceiver : OpenWatchReceiver() {
    override val glanceAppWidget: GlanceAppWidget = RecoveryWidget()
}

// Stats: steps, resting HR, HRV and sleep -------------------------------------------------------------

class StatsWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val style = WidgetSync.style(context)
        val goal = stepGoal(context)
        provideContent {
            val snapshot = WidgetSync.currentDay(context)
            val waiting = if (snapshot == null) waitingLine(context) else ""
            DrawnWidget("Steps, resting heart rate, HRV and sleep", openApp(context)) { ctx, w, h ->
                if (snapshot == null) Ink(ctx, w, h, style).calm("Daily stats", Tints.hrv, waiting)
                else WidgetArt.stats(ctx, w, h, snapshot, style, goal)
            }
        }
    }
}

class StatsWidgetReceiver : OpenWatchReceiver() {
    override val glanceAppWidget: GlanceAppWidget = StatsWidget()
}
