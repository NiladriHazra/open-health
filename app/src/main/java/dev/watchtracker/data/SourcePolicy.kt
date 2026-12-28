package dev.watchtracker.data

import android.content.Context
import androidx.core.content.edit
import dev.watchtracker.domain.SourceCategory

/**
 * Which app's data wins, per category. Several apps can write to Health Connect at once (a Galaxy
 * Watch through Samsung Health, a scale app, Strava); for each category and each day the app
 * highest in that category's list that has data is used, and the others are ignored for that
 * day, so nothing is counted twice.
 *
 * Apps not listed rank below every listed app (they only fill gaps); apps in [Policy.disabled]
 * are never used.
 */
object SourcePolicy {

    data class Policy(
        /** Ordered package names per category, most trusted first. */
        val ranking: Map<SourceCategory, List<String>> = emptyMap(),
        val disabled: Set<String> = emptySet(),
        /** False while the ranking is the automatic one, so it can keep adapting to new apps. */
        val customised: Boolean = false,
        val metricOrder: Map<SourceMetric, List<String>> = emptyMap(),
        val hidden: Map<SourceMetric, Set<String>> = emptyMap(),
    ) {
        /** Rank of [pkg] in [category]: 0 is best; unlisted apps come after all listed ones. */
        fun rank(category: SourceCategory, pkg: String): Int {
            val list = ranking[category].orEmpty()
            val i = list.indexOf(pkg)
            return if (i >= 0) i else list.size + UNLISTED_OFFSET
        }

        fun allows(pkg: String): Boolean = pkg !in disabled

        /** Overlay just one metric, retaining the setup choice and legacy app-wide exclusions. */
        fun forMetric(metric: SourceMetric): Policy {
            val priority = metricOrder[metric].orEmpty()
            val ignored = hidden[metric].orEmpty()
            if (priority.isEmpty() && ignored.isEmpty()) return this
            val merged = (priority + ranking[metric.category].orEmpty()).distinct()
            return copy(ranking = ranking + (metric.category to merged), disabled = disabled + ignored)
        }

        fun ordered(metric: SourceMetric, packages: Set<String>): List<String> {
            val policy = forMetric(metric)
            return packages.sortedWith(compareBy({ policy.rank(metric.category, it) }, { it }))
        }

        /** Save visible rows without clearing preferences for temporarily absent or hidden writers. */
        fun reorder(metric: SourceMetric, packages: List<String>): Policy {
            val ordered = (packages + metricOrder[metric].orEmpty()).distinct()
            return copy(metricOrder = metricOrder + (metric to ordered))
        }

        fun showing(metric: SourceMetric, packages: Set<String>, visible: Set<String>): Policy {
            val ignored = (hidden[metric].orEmpty() - packages) + (packages - visible)
            return copy(hidden = if (ignored.isEmpty()) hidden - metric else hidden + (metric to ignored))
        }

        /**
         * Same ranking with [source]'s apps moved to the top of every watch category. Body
         * composition and nutrition keep dedicated apps (scales, food loggers) first.
         */
        fun preferring(source: DataSource, origin: String? = null): Policy =
            preferring(if (source == DataSource.HEALTH_CONNECT) setOfNotNull(origin) else source.packages)

        private fun preferring(packages: Set<String>): Policy = copy(
            ranking = SourceCategory.entries.associateWith { cat ->
                val list = ranking[cat].orEmpty()
                if (cat == SourceCategory.BODY || cat == SourceCategory.NUTRITION) list
                else packages.toList() + list.filterNot { it in packages }
            },
        )
    }

    const val SAMSUNG = "com.sec.android.app.shealth"
    const val FITBIT = "com.fitbit.FitbitMobile"
    const val GOOGLE_FIT = "com.google.android.apps.fitness"
    private const val UNLISTED_OFFSET = 1000

    /** Watch makers first: these measure the body directly and continuously. */
    private val WEARABLES = listOf(SAMSUNG, FITBIT, GOOGLE_FIT)

    private const val PREFS = "source_policy"
    private const val KEY_DISABLED = "disabled"
    private const val KEY_CUSTOM = "customised"

    fun load(context: Context): Policy {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return Policy(
            ranking = SourceCategory.entries.mapNotNull { cat ->
                prefs.getString(cat.name, null)?.takeIf { it.isNotEmpty() }?.let { cat to it.split(SEP) }
            }.toMap(),
            disabled = prefs.getString(KEY_DISABLED, null)?.takeIf { it.isNotEmpty() }?.split(SEP)?.toSet().orEmpty(),
            customised = prefs.getBoolean(KEY_CUSTOM, false),
            metricOrder = SourceMetric.entries.mapNotNull { metric ->
                prefs.getString("order_${metric.name}", null)?.takeIf { it.isNotEmpty() }
                    ?.let { metric to it.split(SEP).distinct() }
            }.toMap(),
            hidden = SourceMetric.entries.mapNotNull { metric ->
                prefs.getString("hidden_${metric.name}", null)?.takeIf { it.isNotEmpty() }
                    ?.let { metric to it.split(SEP).toSet() }
            }.toMap(),
        )
    }

    fun save(context: Context, policy: Policy) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            SourceCategory.entries.forEach { cat -> putString(cat.name, policy.ranking[cat].orEmpty().joinToString(SEP)) }
            SourceMetric.entries.forEach { metric ->
                putString("order_${metric.name}", policy.metricOrder[metric]?.joinToString(SEP))
                putString("hidden_${metric.name}", policy.hidden[metric]?.joinToString(SEP))
            }
            putString(KEY_DISABLED, policy.disabled.joinToString(SEP))
            putBoolean(KEY_CUSTOM, policy.customised)
        }
    }

    /**
     * The automatic ranking for the apps that actually wrote data. Wearable apps lead for watch
     * measurements (heart, sleep, activity, workouts, vitals); dedicated apps (smart scales, food
     * loggers, running apps) lead for body composition and nutrition, where they're usually the
     * deliberate source.
     */
    fun detected(originsByCategory: Map<SourceCategory, Set<String>>): Policy = Policy(
        ranking = SourceCategory.entries.associateWith { cat ->
            val present = originsByCategory[cat].orEmpty()
            val wearables = WEARABLES.filter { it in present }
            val others = present.filterNot { it in WEARABLES }.sorted()
            when (cat) {
                SourceCategory.BODY, SourceCategory.NUTRITION -> others + wearables
                else -> wearables + others
            }
        },
    )

    /**
     * The policy to apply right now: the user's own ranking if they edited it, otherwise the
     * automatic one with [preferred] (the app picked in setup) on top.
     */
    fun effective(context: Context, originsByCategory: Map<SourceCategory, Set<String>>, preferred: DataSource?): Policy {
        val saved = load(context)
        if (saved.customised) return saved
        val auto = detected(originsByCategory).copy(disabled = saved.disabled, metricOrder = saved.metricOrder, hidden = saved.hidden)
        return if (preferred != null) auto.preferring(preferred, if (preferred == DataSource.HEALTH_CONNECT) SettingsStore(context).watchOrigin else null) else auto
    }

    private const val SEP = "\n"
}
