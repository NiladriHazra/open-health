# Galaxy Watch 7 feature parity

What the Galaxy Watch 7 (One UI 8 Watch, Samsung Health 2026) measures, whether Samsung Health
hands it to Health Connect, and how this app covers it. Researched October 2026. The same
table lives in code as `domain/watch/WatchParity.kt`.

## How Samsung shares data

- Samsung Health syncs with Health Connect in both directions once the user turns it on in
  Samsung Health, Settings, Health Connect. Samsung's own mapping lists these types: steps,
  blood glucose, blood oxygen, blood pressure, exercise (session, calories, distance, heart
  rate, power, speed, VO2 max), heart rate, nutrition, sleep session and stages, weight, body
  fat, basal metabolic rate and height. Activity tracker data is explicitly not synced, and the
  synced scope can change between Samsung Health versions. [1]
- Several scores are only reachable through the **Samsung Health Data SDK**, a separate,
  partner-gated API (apply to the Samsung Health developer program; approval is manual). Its
  read-only types include Energy Score, skin temperature, sleep (with sleep score), irregular
  heart rhythm notifications and sleep apnea (both added in SDK 1.1.0, March 2026). AGEs,
  Antioxidant Index, Vascular Load, cycle tracking, ECG and bedtime guidance are not in it. [2][3]
- Health Connect itself supports cycle types (menstruation, flow, ovulation test, cervical mucus,
  basal body temperature, intermenstrual bleeding, sexual activity) and skin temperature, but
  Samsung's mapping does not list them, and Samsung stores cycle data encrypted on the phone. [4][5]
  Other apps (Fitbit, Flo, Clue, Natural Cycles) do write cycle data to Health Connect.

## Feature table

| Feature | Watch 7 | Shared to Health Connect? | Record type | Our plan |
|---|---|---|---|---|
| Energy Score | Yes | No (Data SDK only) | none | Compute our own (`EnergyModel`) |
| AGEs Index | Yes | No | none | Not offered, see below |
| Antioxidant Index | One UI 8 Watch, Labs | No | none | Not offered, see below |
| Vascular Load | One UI 8 Watch, Labs | No | none | Not reproduced; show nocturnal HR dip instead (`NocturnalDip`) |
| Body composition (BIA) | Yes | Partly: weight, body fat, BMR, height | Weight, BodyFat, BasalMetabolicRate, Height | Read; derive fat mass, lean mass, BMI; skeletal muscle stays in Samsung Health, manual entry later |
| Sleep stages | Yes | Yes | SleepSession (stages) | Read |
| Sleep score | Yes | No (Data SDK only) | none | Compute our own (sleep performance) |
| Sleep apnea | Yes (Health Monitor) | No (Data SDK only) | none | Not offered: regulated medical feature |
| Bedtime guidance | One UI 8 Watch | No | none | Compute our own (`BedtimeGuide`) |
| Stress | Yes | No | none | Compute our own from heart rate |
| HRV | Measured | Not in Samsung's mapping | HeartRateVariabilityRmssd | Read when any app writes it |
| Blood oxygen | Yes | Yes | OxygenSaturation | Read |
| Skin temperature | Yes (overnight) | Not in Samsung's mapping | SkinTemperature | Read when present |
| ECG | Yes (Health Monitor) | No | none | Not offered: regulated medical feature |
| Blood pressure | Yes (Health Monitor, cuff calibration every 28 days) | Yes, once Health Monitor shares to Samsung Health | BloodPressure | Read |
| Irregular heart rhythm | Yes (Health Monitor) | No (Data SDK only) | none | Not offered: regulated medical feature |
| Cycle tracking | Yes (with skin temperature) | Not in Samsung's mapping | MenstruationPeriod, MenstruationFlow, OvulationTest, CervicalMucus, BasalBodyTemperature, IntermenstrualBleeding, SexualActivity | Read from any app, manual logging, compute our own predictions |
| Running coach and workouts | One UI 8 Watch | Workouts yes, coaching plan no | ExerciseSession, Distance, Speed, Power, Vo2Max | Read and score workouts |
| Mindfulness | Yes | No | MindfulnessSession exists, Samsung doesn't write it | Manual log is a candidate for later |
| Nutrition | Yes | Yes | Nutrition | Read |
| Water | Yes | Not in Samsung's mapping | Hydration | Read when any app writes it; manual entry planned |

## Plan per feature

**Energy Score.** Samsung's score combines sleep, sleeping heart rate and HRV. [6] We already
compute an equivalent from the same inputs relative to the user's own baseline. Never label
it as Samsung's score.

**AGEs Index.** Measured by skin autofluorescence: the BioActive sensor shines UV and violet
light and reads the fluorescence of advanced glycation end products in the skin. [7] Nothing
in heart rate, sleep or activity data predicts AGEs, so any number we produced would be
invented. Not offered. Biological age (`BioAgeModel`) covers the "how am I ageing" question
with published effect sizes instead.

**Antioxidant Index.** A five-second thumb reading of skin carotenoids, still a Labs feature. [6]
Optical data only, never shared. Not offered.

**Vascular Load.** Samsung estimates load on the vascular system during sleep from pulse-wave
shape. [6] Health Connect carries heart rate, not the PPG waveform, so it can't be reproduced.
We show the **nocturnal heart rate dip** (awake versus sleeping heart rate), which is published
and meaningful: a dip under 10% ("non-dipping") is linked to higher cardiovascular risk and
mortality (Ben-Dov et al., Hypertension 2007). It is labelled as its own metric, never as
vascular load.

**Body composition.** Weight, body fat, BMR and height arrive through Health Connect. [1][8]
Fat mass, lean mass and BMI are derived. Skeletal muscle and body water from the watch are not
in Samsung's mapping. Sex-aware body fat ranges come from `Personalise.bodyFatBands`.

**Sleep.** Stages are read. Samsung's sleep score is only in the Data SDK, so we keep our own
sleep performance score. Sleep apnea is a regulated feature and is never imitated.

**Bedtime guidance.** Samsung keeps it in Samsung Health. `BedtimeGuide` anchors on the user's
habitual wake time (circular mean of the last two weeks), subtracts the sleep need from
`Personalise.sleepNeed`, 15 minutes to fall asleep and a quarter of last week's sleep debt,
capped at 45 minutes.

**Stress and HRV.** Stress is computed from heart rate against the user's baseline. HRV is read
when any app writes it.

**SpO2, skin temperature, blood pressure.** Read when present. Blood pressure requires the
user to calibrate with a cuff every 28 days in Samsung Health Monitor. [9]

**ECG and irregular heart rhythm.** Regulated medical features (users must be 22 or older). [9]
Never inferred or imitated.

**Cycle tracking.** Samsung's cycle tracker uses period logs plus overnight skin temperature
and keeps the data on the phone. [5] We read the Health Connect cycle types from any app that
writes them, let the user log periods, flow, symptoms and mood locally, and compute:

- period and cycle length (median of the last six plausible cycles), regularity (FIGO 2018:
  longest minus shortest cycle 7 days or less);
- today's phase and cycle day;
- next period with a range from the cycle-length spread and a confidence level;
- fertile window: the five days before ovulation plus the day after (Wilcox et al., NEJM 1995),
  with ovulation 14 days before the next period, or pinned by a positive LH test or a basal
  temperature shift (the "three over six" rule);
- how resting heart rate, HRV, skin temperature and recovery differ between the luteal and
  follicular phases.

Predictions are shown as estimates and never as contraception or medical advice.

**Running coach.** Workouts and their metrics are read and scored. The coaching plan is not
shared.

**Mindfulness, water.** Not shared by Samsung. Hydration is read when another app writes it.
Manual logging is a candidate for later.

## Sources

1. Samsung Developers, "Accessing Samsung Health Data through Health Connect".
   https://developer.samsung.com/health/blog/en/accessing-samsung-health-data-through-health-connect
2. Samsung Health Data SDK, data types.
   https://developer.samsung.com/health/data/guide/features/data-types.html
3. Samsung Health Data SDK, release notes.
   https://developer.samsung.com/health/data/release-note.html
4. Google, "Learn about Health Connect" (data types). https://support.google.com/android/answer/13770320
5. Samsung, "Track your menstrual cycle with Samsung Health".
   https://www.samsung.com/ca/support/apps-services/track-your-menstrual-cycle-with-samsung-health/
6. SamMobile, "Galaxy Watch 7 One UI 8 Watch update reaches the USA" and One UI 8 Watch feature announcement.
   https://www.sammobile.com/news/galaxy-watch-7-one-ui-8-watch-update-reaches-usa/ ,
   https://www.sammobile.com/news/samsung-one-ui-8-watch-features-announced/
7. Wareable, "Samsung Galaxy Watch AGEs Index explained".
   https://www.wareable.com/features/samsung-galaxy-watch-ages-index-explained
8. Samsung Developers, "Reading Body Composition Data with Galaxy Watch via Health Connect API".
   https://developer.samsung.com/health/blog/en/2022/12/21/reading-body-composition-data-with-galaxy-watch-via-health-connect-api
9. Samsung, "Samsung Health Monitor". https://www.samsung.com/apps/samsung-health-monitor
