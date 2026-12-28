package dev.watchtracker.domain.watch

/** Whether Samsung Health hands a Galaxy Watch 7 feature to Health Connect. */
enum class Sharing(val label: String) {
    /** Samsung Health writes it to Health Connect. */
    SHARED("Synced to Health Connect"),

    /** Health Connect has the type, but Samsung doesn't document writing it; other apps may. */
    TYPE_ONLY("Health Connect type, not written by Samsung"),

    /** Stays inside Samsung Health (some types readable only via Samsung's partner-only Data SDK). */
    SAMSUNG_ONLY("Kept in Samsung Health"),
}

/** How this app covers the feature. */
enum class Coverage(val label: String) {
    READ("Read from Health Connect"),
    COMPUTED("Computed in the app"),
    MANUAL("Logged by hand"),
    NOT_OFFERED("Not offered"),
}

data class WatchFeature(
    val name: String,
    val group: String,
    val sharing: Sharing,
    /** The Health Connect record that carries it, when one exists. */
    val record: String?,
    val coverage: Set<Coverage>,
    /** What the app shows instead, or why it doesn't. */
    val ours: String,
)

/**
 * Galaxy Watch 7 (One UI 8 Watch) features and how we match each one. Kept in step with
 * docs/galaxy-watch-7.md, which carries the sources.
 */
object WatchParity {
    val features: List<WatchFeature> = listOf(
        WatchFeature("Energy Score", "Scores", Sharing.SAMSUNG_ONLY, null, setOf(Coverage.COMPUTED), "Energy score from sleep, sleeping heart rate, HRV and recent load."),
        WatchFeature("AGEs Index", "Scores", Sharing.SAMSUNG_ONLY, null, setOf(Coverage.NOT_OFFERED), "Needs the watch's skin autofluorescence LEDs; no app can estimate it from heart rate."),
        WatchFeature("Antioxidant Index", "Scores", Sharing.SAMSUNG_ONLY, null, setOf(Coverage.NOT_OFFERED), "A carotenoid reading from the BioActive sensor; there's no shared data to work from."),
        WatchFeature("Vascular Load", "Scores", Sharing.SAMSUNG_ONLY, null, setOf(Coverage.COMPUTED), "Not reproduced. We show the overnight heart rate dip, a related and published signal."),
        WatchFeature("Body composition (BIA)", "Body", Sharing.SHARED, "Weight, BodyFat, BasalMetabolicRate, Height", setOf(Coverage.READ, Coverage.COMPUTED), "Weight, body fat and BMR are read; fat mass, lean mass and BMI are derived. Skeletal muscle stays in Samsung Health."),
        WatchFeature("Sleep stages", "Sleep", Sharing.SHARED, "SleepSession", setOf(Coverage.READ, Coverage.COMPUTED), "Stages are read; sleep performance is our own score, since Samsung's sleep score isn't shared."),
        WatchFeature("Sleep apnea", "Sleep", Sharing.SAMSUNG_ONLY, null, setOf(Coverage.NOT_OFFERED), "A regulated medical feature in Samsung Health Monitor; we never imitate it."),
        WatchFeature("Bedtime guidance", "Sleep", Sharing.SAMSUNG_ONLY, null, setOf(Coverage.COMPUTED), "Suggested bedtime from your usual wake time, sleep need and recent sleep debt."),
        WatchFeature("Stress", "Vitals", Sharing.SAMSUNG_ONLY, "HeartRate, HeartRateVariabilityRmssd", setOf(Coverage.COMPUTED), "Stress is computed from heart rate against your own baseline."),
        WatchFeature("HRV", "Vitals", Sharing.TYPE_ONLY, "HeartRateVariabilityRmssd", setOf(Coverage.READ), "Read when any app writes it; Samsung's mapping doesn't list HRV."),
        WatchFeature("Blood oxygen", "Vitals", Sharing.SHARED, "OxygenSaturation", setOf(Coverage.READ), "Read and shown overnight."),
        WatchFeature("Skin temperature", "Vitals", Sharing.TYPE_ONLY, "SkinTemperature", setOf(Coverage.READ), "Read when present; Samsung's Health Connect mapping doesn't list it."),
        WatchFeature("ECG", "Vitals", Sharing.SAMSUNG_ONLY, null, setOf(Coverage.NOT_OFFERED), "Regulated medical feature; stays in Samsung Health Monitor."),
        WatchFeature("Blood pressure", "Vitals", Sharing.SHARED, "BloodPressure", setOf(Coverage.READ), "Read when Samsung Health Monitor shares to Samsung Health; needs monthly cuff calibration."),
        WatchFeature("Irregular heart rhythm", "Vitals", Sharing.SAMSUNG_ONLY, null, setOf(Coverage.NOT_OFFERED), "Regulated medical feature; we never infer rhythm problems."),
        WatchFeature("Cycle tracking", "Other", Sharing.TYPE_ONLY, "MenstruationPeriod, MenstruationFlow, OvulationTest, CervicalMucus, BasalBodyTemperature", setOf(Coverage.READ, Coverage.MANUAL, Coverage.COMPUTED), "Read from any app that shares cycle data, plus manual logging and our own predictions."),
        WatchFeature("Running coach and workouts", "Other", Sharing.SHARED, "ExerciseSession, Distance, Speed, Power, Vo2Max", setOf(Coverage.READ, Coverage.COMPUTED), "Workouts, routes, zones and strain are read and scored; the coaching plan itself isn't shared."),
        WatchFeature("Mindfulness", "Other", Sharing.SAMSUNG_ONLY, "MindfulnessSession", setOf(Coverage.NOT_OFFERED), "Samsung doesn't share sessions; a manual log is a candidate for later."),
        WatchFeature("Nutrition", "Other", Sharing.SHARED, "Nutrition", setOf(Coverage.READ), "Calories and macros are read."),
        WatchFeature("Water", "Other", Sharing.TYPE_ONLY, "Hydration", setOf(Coverage.READ), "Read when any app writes it; Samsung's mapping doesn't list water intake, so manual entry is planned."),
    )
}
