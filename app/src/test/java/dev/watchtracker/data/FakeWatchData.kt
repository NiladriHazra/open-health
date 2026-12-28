package dev.watchtracker.data

import dev.watchtracker.domain.DailyActivity
import dev.watchtracker.domain.HrSample
import dev.watchtracker.domain.RawHealthData
import dev.watchtracker.domain.SleepSession
import dev.watchtracker.domain.SleepStage
import dev.watchtracker.domain.StageSpan
import dev.watchtracker.domain.TimedValue
import dev.watchtracker.domain.Workout
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** Realistic synthetic watch data for unit tests and debug-build QA screenshots. Not in release builds. */
object FakeWatchData {

    fun load(days: Int, zone: ZoneId, now: Instant = Instant.now()): RawHealthData {
        val random = Random(42)
        val today = now.atZone(zone).toLocalDate()
        val heartRate = mutableListOf<HrSample>()
        val hrv = mutableListOf<TimedValue>()
        val sleep = mutableListOf<SleepSession>()
        val workouts = mutableListOf<Workout>()
        val spo2 = mutableListOf<TimedValue>()
        val respiratory = mutableListOf<TimedValue>()
        val activity = mutableMapOf<LocalDate, DailyActivity>()

        for (offset in days downTo 0) {
            val date = today.minusDays(offset.toLong())
            // A slow wave plus noise makes some weeks fresher than others.
            val freshness = sin(offset / 4.0) * 0.6 + random.nextDouble(-0.5, 0.5)
            val nightRhr = (56 - freshness * 3 + random.nextDouble(-1.0, 1.0)).roundToInt()

            // Night ending on `date`.
            val bedtime = date.minusDays(1).atTime(22, 45).atZone(zone).toInstant()
                .plusSeconds(random.nextLong(0, 100 * 60))
            val sleepMinutes = (420 + freshness * 40 + random.nextInt(-45, 45)).toLong().coerceIn(300, 540)
            val wake = bedtime.plusSeconds(sleepMinutes * 60)
            if (wake.isBefore(now)) {
                sleep += SleepSession(bedtime, wake, stagesFor(bedtime, wake, random))
                var t = bedtime
                while (t < wake) {
                    heartRate += HrSample(t, nightRhr + random.nextInt(0, 7))
                    t = t.plusSeconds(5 * 60)
                }
                val mid = bedtime.plusSeconds(sleepMinutes * 30)
                hrv += TimedValue(mid, 62 + freshness * 12 + random.nextDouble(-4.0, 4.0))
                spo2 += TimedValue(mid, 96.0 + random.nextDouble(-1.2, 1.5))
                respiratory += TimedValue(mid, 14.4 + random.nextDouble(-0.8, 0.8))
            }

            // Daytime background HR every 10 minutes.
            var t = wake
            val bedNext = date.atTime(22, 45).atZone(zone).toInstant()
            var hr = 78.0
            while (t < bedNext && t < now) {
                hr = (hr + random.nextDouble(-6.0, 6.0)).coerceIn(62.0, 108.0)
                heartRate += HrSample(t, hr.roundToInt())
                t = t.plusSeconds(10 * 60)
            }

            // Workouts on roughly four days a week.
            if (random.nextDouble() < 0.6) {
                val run = random.nextBoolean()
                val start = date.atTime(if (run) 7 else 18, random.nextInt(0, 50)).atZone(zone).toInstant()
                val minutes = if (run) random.nextLong(28, 55) else random.nextLong(40, 70)
                val end = start.plusSeconds(minutes * 60)
                if (end.isBefore(now)) {
                    workouts += Workout(start, end, if (run) "Running" else "Strength training", null)
                    var w = start
                    var effort = if (run) 120.0 else 100.0
                    while (w < end) {
                        val target = if (run) 158.0 + freshness * 6 else 128.0
                        effort += (target - effort) * 0.2 + random.nextDouble(-5.0, 5.0)
                        heartRate += HrSample(w, effort.roundToInt())
                        w = w.plusSeconds(60)
                    }
                }
            }

            val dayFraction = if (date == today) {
                ((now.epochSecond - date.atStartOfDay(zone).toEpochSecond()) / 86400.0).coerceIn(0.0, 1.0)
            } else {
                1.0
            }
            activity[date] = DailyActivity(
                steps = (random.nextInt(5500, 12500) * dayFraction).toLong(),
                activeKcal = random.nextDouble(320.0, 780.0) * dayFraction,
                totalKcal = random.nextDouble(2100.0, 2700.0) * dayFraction,
            )
        }

        return RawHealthData(
            zone = zone,
            heartRate = heartRate.filter { it.time.isBefore(now) }.sortedBy { it.time },
            // Samsung doesn't share resting HR; the app derives it from overnight HR, so the demo does too.
            restingHr = emptyList(),
            hrv = hrv,
            sleep = sleep,
            workouts = workouts,
            spo2 = spo2,
            respiratoryRate = respiratory,
            activity = activity,
        )
    }

    /** ~90-minute cycles: more deep sleep early in the night, more REM late. */
    private fun stagesFor(start: Instant, end: Instant, random: Random): List<StageSpan> {
        val spans = mutableListOf<StageSpan>()
        var t = start
        fun add(stage: SleepStage, minutes: Int) {
            if (t >= end) return
            val next = t.plusSeconds(minutes * 60L).let { if (it > end) end else it }
            spans += StageSpan(t, next, stage)
            t = next
        }
        add(SleepStage.AWAKE, random.nextInt(4, 14))
        var cycle = 0
        while (t < end) {
            val deep = (35 - cycle * 8).coerceAtLeast(4) + random.nextInt(-4, 5)
            val rem = (10 + cycle * 7).coerceAtMost(38) + random.nextInt(-4, 5)
            add(SleepStage.LIGHT, 22 + random.nextInt(0, 12))
            add(SleepStage.DEEP, deep)
            add(SleepStage.LIGHT, 14 + random.nextInt(0, 10))
            add(SleepStage.REM, rem)
            if (random.nextDouble() < 0.5) add(SleepStage.AWAKE, random.nextInt(1, 6))
            cycle++
        }
        return spans
    }
}
