"""Audit vertical scroll affordances on a disposable Pixel emulator with synthetic accounts.

Install the debug app and test APK built with -PreviewScreens on a clean emulator. Run from the repo root:
python3 app/src/debug/review_scroll.py ~/OpenHealthReview --batch pages
Each run uses a fresh --batch. Capture labels describe visible content only.
"""

import argparse
import json
import pathlib
import re
import secrets
import subprocess
import tempfile

import review_onboarding as setup


def routes():
    for name, args in setup.dashboard():
        # Lowercase file labels only. The Android intent key is case-sensitive.
        yield ("manual-activity" if name == "manualActivity" else name), "TodayPreviewActivity", args
    for key in ("HEALTH", "BODY", "WEEKLY", "ACTIVITIES"):
        yield key.lower(), "TodayPreviewActivity", ["--es", "detail", key]
    yield "atom-visuals", "OnboardingReviewActivity", ["--es", "stage", "visuals"]
    yield "editor", "TodayPreviewActivity", ["--ez", "editor", "true"]
    for state in ("empty", "low", "unpleasant", "neutral", "pleasant", "high", "feelings", "selected", "causes", "tagged", "saved", "settings"):
        yield "mood-" + state, "TodayPreviewActivity", ["--es", "reviewMood", state]
    for state in ("live", "first", "second", "breakdown", "breakdownmixed", "breakdownunknown", "breakdownmissing", "finding", "matches", "imported", "keypad", "plates", "removed", "added", "settings", "paired",
                  "filtered", "split", "adjusted", "applied", "effort5", "effort6", "effort7", "summary", "custom", "named",
                  "equipment", "muscles", "template", "edit", "library", "equipmentScroll", "equipmentPicked",
                  "equipped", "biceps", "forearms", "created", "confirm", "inprogress", "alldone", "complete",
                  "warmup", "warming", "fulltemplate", "warmed", "squats", "keyboard",
                  "reston", "restoff", "workmenu", "watchcontrols", "worksettings", "predevice", "prewatch", "presource", "worksource",
                  "watchending", "watchack", "watchabsent", "presettings", "restpicker", "restchanged",
                  "restsaved", "paused", "setwarm", "setmenu", "setnormal", "smith", "smithmenu",
                  "barinput", "barsix", "baradded", "fullworkout", "exerciseoptions", "linked", "linkedmenu", "unlink",
                  "superset", "supersetpicked", "supersetcreated", "addmenu", "addlibrary", "lunge", "lungepicked", "lungeadded", "groups",
                  "groupspicked", "groupresults", "equipmentresults", "replace", "replacepicked", "replaced", "copylibrary",
                  "copypicked", "copied", "reorder", "reordered", "swapped", "templates", "templatemenu", "newtemplate", "coretemplate", "ending", "fullending", "duplicated"):
        yield "lift-" + state.lower(), "TodayPreviewActivity", ["--es", "reviewWorkout", state]
    for state in ("history", "favorites", "favorites-empty", "recipes", "recipes-empty", "empty",
                  "custom", "create", "create-filled", "ingredients", "macro", "photos",
                  "macro-illustrations", "macro-006", "macro-006-logged", "macro-207", "macro-207-logged",
                  "ingredients-cheese", "ingredients-tomato", "ingredient-amount", "ingredient-adjusted",
                  "recipe-empty", "recipe-avocado", "recipe-salad", "recipe-burgers"):
        yield "food-" + state, "TodayPreviewActivity", ["--es", "reviewFood", "food-" + state]
    for state in ("level", "beginner", "space", "small", "equipment", "smith", "goal", "strength", "method",
                  "guided", "time", "long", "muscles", "effort", "generating", "draft"):
        yield "builder-" + state, "TodayPreviewActivity", ["--es", "reviewBuilder", state]
    for state in ("SUMMARY", "STAGES", "NEED", "HR", "HRV", "RR", "SPO2", "DENSE_STAGES", "DENSE_NEED", "DENSE_HR", "DENSE_HRV", "DENSE_RR", "DENSE_SPO2", "DENSE_STAGES_PRESS", "DENSE_RR_PRESS"):
        yield "night-" + state.lower(), "TodayPreviewActivity", ["--es", "reviewNight", state]
    for state in ("LIST", "CREATE", "DATE", "DATE_SELECTED", "FILLED", "CREATED", "SORT", "SORT_ALPHA", "ALPHA", "OFF", "EDIT"):
        yield "checkin-" + state.lower(), "TodayPreviewActivity", ["--es", "reviewCheckIn", state]
    for state in ("SETTINGS", "ZONES", "ZONE_METHOD", "ZONE_CUSTOM", "ZONE_RESERVE", "ZONE_MANUAL", "ZONE_THRESHOLD",
                  "ACCOUNT", "DELETE", "DELETE_ERROR", "LOGOUT", "SIGNED_OUT", "RELOADED",
                  "LIGHT", "DARK", "SYSTEM", "WIDGETS", "SHORTCUTS", "CUSTOMIZE", "GOALS", "WINDOW", "PERIOD",
                  "PERIOD_TWO", "TWO_YEARS", "SAVED", "RESOURCES", "RELOAD", "CONFIRM"):
        yield "settings-" + state.lower(), "TodayPreviewActivity", ["--es", "reviewSettings", state]
    for route in ("sleepclock", "sleepmanual", "sleeptimeline", "sleepnap", "sleepnapedit", "sleeptrends",
                  "sleeptrendsend", "sleepdip", "sleepstart", "sleepbalance", "timeasleep", "timeanalysis", "sleepcalculation", "sleepperformance", "scoreanalysis"):
        yield "rest-" + route, "TodayPreviewActivity", ["--es", "reviewSleepFlow", route]
    for state in ("ON", "OFF", "GUARDIAN", "FRIEND", "GHOST", "PERSONALITY", "WELCOME", "EMPTY_SIDEBAR", "THREAD",
                  "ADVANCED", "DATA", "DATA_BUSY", "ATTACH", "PHOTOS", "MANY", "PDF", "SENT", "DRAFT", "FOLLOW", "RETRY", "STEPS", "REPLY", "ANSWER"):
        yield "atom-" + state.lower(), "TodayPreviewActivity", ["--es", "reviewAtom", state]
    yield "sidebar", "TodayPreviewActivity", ["--ez", "coach", "true", "--ez", "sidebar", "true"]
    yield "memories", "TodayPreviewActivity", ["--ez", "intelligence", "true", "--ez", "memories", "true"]
    for state in ("JOURNAL", "MENU", "CUSTOMIZE", "LIFESTYLE", "ENABLED", "ADDED", "PINS", "DEFAULTS", "DEFAULTS_SET",
                  "NEW", "SYMBOL", "NAMED", "CUSTOM", "PIN", "PIN_SELECTED", "PINNED", "PRESSURE", "PRESSURE_SAVED", "FILES_EMPTY", "FILES", "FILES_OPEN"):
        yield "tags-" + state.lower(), "TodayPreviewActivity", ["--es", "reviewTags", state]
    for state in ("limit-overview", "limit-basic", "limit-list", "limit-confirm", "targets", "empty", "all", "core", "core-set", "sugar", "limit", "limit-added", "cholesterol",
                  "cholesterol-added", "intent", "additional", "percent", "grams", "history",
                  "intent-menu", "intent-limit", "intent-saved", "intent-overview", "sugar-edited", "sugar-saved",
                  "settings", "settings-end"):
        yield "food-goal-" + state, "TodayPreviewActivity", ["--es", "reviewFood", "food-goal-" + state]
    for item in ("ALCOHOL", "CAFFEINE", "WATER"):
        stages = ["EMPTY", "ADD", "SAVED"]
        if item == "CAFFEINE":
            stages.extend(["GUIDE", "ADJUSTED", "TIMED", "COLLAPSED"])
        if item == "ALCOHOL":
            stages.extend(["DOUBLE", "TIME", "EDIT", "SETTINGS", "INTENT", "LIMIT", "NIGHT", "PROGRESS", "HALF", "HALF_SAVED", "PRESET", "PRESET_CHANGED", "TIME_CHANGED", "TIMED", "TARGET", "LIMIT_EMPTY", "LIMIT_TYPED"])
        for stage in stages:
            yield f"intake-{item.lower()}-{stage.lower()}", "TodayPreviewActivity", ["--es", "reviewIntake", f"{item}_{stage}"]
    for state in ("set", "unset"):
        yield "goals-" + state, "TodayPreviewActivity", ["--es", "reviewGoals", state]
    for page, state in enumerate(("intro", "factors", "reveal", "estimate", "finish")):
        yield "age-" + state, "TodayPreviewActivity", ["--ei", "reviewAge", str(page)]
    for state in ("level", "info"):
        yield "confidence-" + state, "TodayPreviewActivity", ["--es", "reviewConfidence", state]
    for section in ("map", "trends"):
        yield "profile-" + section, "TodayPreviewActivity", ["--es", "bodyReview", section]
    yield "barcode", "TodayPreviewActivity", ["--ez", "barcode", "true"]
    yield "alcohol-options", "TodayPreviewActivity", ["--ez", "alcoholOptions", "true"]
    for screen in ("home", "quick", "paused"):
        yield "ongoing-" + screen, "TodayPreviewActivity", ["--es", "reviewOngoing", screen,
            "--ez", "quick", "true" if screen == "quick" else "false"]
    for action in ("GENERATE", "TEMPLATES"):
        yield "workout-" + action.lower(), "TodayPreviewActivity", ["--ei", "tab", "2", "--es", "workoutShortcut", action]
    for stage in ("calendar", "logs", "symptoms", "flow", "history", "setup", "contraception",
                  "setup-mode", "setup-length", "setup-period", "setup-past", "setup-atom", "setup-ready",
                  "home-period", "home-flow", "home-summary", "home-methods", "home-pill", "home-trends",
                  "contraception-pill", "logs-before", "logs-after", "setup-past-previous", "setup-atom-on", "setup-complete", "setup-connect", "home-loading", "home-follicular", "setup-access", "temperature", "temperature-detail"):
        yield "cycle-" + stage, "TodayPreviewActivity", ["--es", "reviewCycle", stage]
    for catalog in ("history", "facts"):
        yield "catalog-" + catalog, "TodayPreviewActivity", ["--es", "catalog", catalog]
    for state in ("EMPTY", "LIST", "ADD", "OLDER", "CURRENT", "DETAIL", "MENU", "REMOVE", "REMOVED", "EDIT",
                  "CHANGED", "UPDATED", "MANUAL", "PINS", "PIN_SELECTED", "PINNED", "PRESSURE", "PRESSURE_SAVED", "FILES_EMPTY", "FILES", "FILES_OPEN"):
        yield "records-" + state.lower(), "TodayPreviewActivity", ["--es", "reviewRecords", state]
    for state in ("fitnessstrength", "fitnessmenu", "fitnessfrequency", "strengthprogress", "fitnesscardio",
                  "cardiofocus", "focusfilter", "focuswalk", "focusfiltered", "vo2single", "vo2trend",
                  "vo2reference", "vo2referenceempty", "vo2referencemen", "vo2range", "vo2flat", "vo2singlerange", "vo2analysis", "vo2guide", "exerciseabout", "exerciseguide", "priornone", "priorsets", "historypreview", "historyworkouts", "historylifts"):
        yield "training-" + state, "TodayPreviewActivity", ["--es", "reviewFitness", state]
    for state in ("manage", "off", "intro", "instructions", "sensors", "source", "share", "access", "denied", "empty", "failed", "log", "day", "meals", "coverage", "single", "overlap", "nodata", "nofood",
                  "meal", "gaps", "overnight", "events", "cluster", "contributors", "trends", "blank",
                  "patterns", "patterns-open", "patterns-start", "patterns-progress", "patterns-reached", "patterns-reached-open", "patterns-reached-compare", "patterns-reached-blank", "patterns-sparse", "patterns-empty", "dexcom", "dexcom-local",
                  "dexcom-signed-out", "dexcom-unavailable", "dexcom-browser", "dexcom-waiting", "dexcom-preview", "dexcom-offline",
                  "dexcom-expired", "dexcom-disabled", "dexcom-missing", "dexcom-manage", "dexcom-no-browser", "dexcom-failed"):
        yield "cgm-" + state, "TodayPreviewActivity", ["--es", "glucose", "cgm-" + state]
    for state in ("activitypicker", "activitypicked", "activitylog", "activityenergy", "activityenergy200", "activityfilled",
                  "activityhard", "activitysaved", "statusintro", "statusactive", "statussick", "statusperiod",
                  "statusunlimited", "statuskept", "activitydetail", "activityzones", "activitysplits",
                  "activityimpact", "activityeffort", "activityrecovery", "activityshort", "activitynext"):
        yield "activity-" + state, "TodayPreviewActivity", ["--es", "reviewActivity", state]
    for state in ("REGULAR", "TIME", "TIME_CHANGED", "TIME_SAVED", "TYPES", "SMART_SELECTED", "SMART", "NEEDED", "OFF",
                  "GUIDE", "GUIDE_SETUP", "SHORTCUT", "METHOD", "AUTOMATIC", "ANALYZING", "INSUFFICIENT", "ESTIMATE", "MANUAL"):
        yield "alarm-" + state.lower(), "TodayPreviewActivity", ["--es", "reviewSleepSettings", state]
    for state in ("empty", "typed", "loading", "missing", "ready", "review", "removed", "scan", "multi", "manual", "digits", "batch", "pair", "cookies", "cookies-menu", "cookies-added", "trends",
                  "energy-history", "energy-sparse"):
        yield "food-log-" + state, "TodayPreviewActivity", ["--es", "reviewFood", "food-log-" + state]
    for state in ("ONLINE_STRAVA", "ONLINE_GOOGLE", "ONLINE_DEXCOM", "ONLINE_DEXCOM_MULTIPLE", "ONLINE_DEXCOM_INACTIVE", "ONLINE_DEXCOM_PENDING", "ONLINE_EXIST", "LIST", "ENERGY", "VISIBILITY", "HIDE_SELECTED", "HIDDEN", "SLEEP", "ORDER", "REORDERED", "SAVED", "APPS", "EMPTY"):
        yield "sources-" + state.lower(), "TodayPreviewActivity", ["--es", "reviewSource", state]
    for state in ("templategrid", "templateoptions", "templatepins", "templatepinadded", "templatepinned", "templatelist",
                  "templateadvanced", "templateexclude", "templateexcludechecked", "templateexcluded"):
        yield "routine-" + state, "TodayPreviewActivity", ["--es", "reviewTemplate", state]
    for state in ("confirm", "calculating", "result", "empty"):
        yield "food-estimate-" + state, "TodayPreviewActivity", ["--es", "reviewFood", "food-estimate-" + state]
    for state in ("overview", "overview-meal", "overview-data", "overview-setup", "overview-contributors",
                  "overview-glucose", "overview-glucose-sparse", "overview-glucose-empty", "overview-glucose-settings",
                  "health-settings", "health-copy", "overview-glucose-conflict", "cgm", "cgm-hidden", "pepper", "minerals", "selected", "added", "meal", "empty", "goals", "previous"):
        yield "food-detail-" + state, "TodayPreviewActivity", ["--es", "reviewFood", "food-detail-" + state]
    for state in ("habits", "smoking", "drinks", "one", "partial", "confidence", "sleep-empty", "sleep", "weight",
                  "readings-list", "readings-pinned", "preparing", "history-empty", "history", "history-year", "history-comparison",
                  "history-what-if", "history-what-if-same", "history-what-if-higher", "history-what-if-missing"):
        yield "bio-" + state, "TodayPreviewActivity", ["--es", "reviewBiology", state]
    for state in ("shareoverview", "sharenutrition", "sharecustom", "sharevertical", "sharefields", "sharefiltered", "shareresult",
                  "calendarstrain", "calendarstress", "calendarpicked"):
        yield "present-" + state, "TodayPreviewActivity", ["--es", "reviewShare", state]
    for state in ("DISCONNECTED", "CONNECTED", "CONFIRMED", "MULTIPLE", "WEIGHT", "WEIGHT_ENTRY", "WEIGHT_NEXT",
                  "WEIGHT_LB", "WEIGHT_SAVED", "REPS", "DURATION", "SET_TYPE", "REST_OFF"):
        yield "transfer-" + state.lower(), "TodayPreviewActivity", ["--es", "reviewTransfer", state]
    for state in ("supportbug", "supporttyped", "supportphotos", "supportattached", "supportreview", "supportplain", "supportretry", "supportguest", "supportreceipt", "supportselected", "supportfeature",
                  "supportfaq", "supportresources", "supportstrain", "supportcalculations", "supportcalculationsother", "supportstart"):
        yield "help-" + state, "TodayPreviewActivity", ["--es", "reviewSupport", state]
    for state in ("DETAIL", "MENU", "PHOTO", "DATE_REVIEW", "DATE", "DATE_CHANGED", "DATE_SAVED", "SUMMARY",
                  "FAVORITE", "FAVORITED", "COVER", "COVER_MENU", "COVER_PHOTO", "CONTRIBUTIONS", "FACTORS", "SENSOR",
                  "NUTRITION", "SENSOR_ONE", "SENSOR_COMPARE", "SENSOR_TIMELINE", "TIMELINE", "COVERAGE", "GOAL_HISTORY", "GOAL_TOTAL"):
        yield "meal-" + state.lower(), "TodayPreviewActivity", ["--es", "reviewMeal", state]
    for state in ("NIGHTTIME", "DAYTIME", "DAYTIME_SAVED", "DRINKS"):
        yield "tags-" + state.lower(), "TodayPreviewActivity", ["--es", "reviewTags", state]
    for state in ("base", "menu", "cheese", "cheese-more", "cheese-added", "amount", "gram", "110", "recipe-menu", "picker", "tomato", "tomato-added"):
        yield "food-draft-" + state, "TodayPreviewActivity", ["--es", "reviewFood", "food-draft-" + state]
    for state in ("homeorder", "homecards", "homegallery", "homecardio", "homeadded", "keepstatus", "keepcustom", "keepchanged",
                  "keepselected", "homeweather", "homeweatherdetail", "homeweathercity", "homeweatherpick",
                  "homeweathergap", "homeweatherempty", "homeweathererror", "homeweatherguest", "homeweathernight", "homeweathersnow", "homemorning", "homewalk", "homefree", "homeevening", "homeweek", "homeoverview", "homeempty", "homefoodquick", "homefoodlogged", "homefoodsummary", "homerecordready", "homenightsync", "homenightcomplete", "homenightempty", "homenightfailed", "homenightanswered", "homevitals", "hometimeline", "homerecord", "homepressure", "homerecordsdone", "homecycle", "homecyclelogged", "homecategories", "homeflowtimeline", "homeshareprompt", "homebeta", "homebetadismissed", "homebetaplan"):
        yield "layout-" + state, "TodayPreviewActivity", ["--es", "reviewHomeLayout", state]
    for state in ("manual", "query", "picked", "mixed", "label", "energy", "fat", "cholesterol", "serving", "doubled",
                  "reviewed", "import", "processing", "photo-review", "icon", "icons", "changed", "capture", "ingredients"):
        yield "food-catalog-" + state, "TodayPreviewActivity", ["--es", "reviewFood", "food-catalog-" + state]
    for state in ("INTRO", "EXAMPLES", "PERSONALITY", "GUARDIAN", "CALENDARS", "GOOGLE", "ICLOUD", "CONNECTED",
                  "MANAGE", "DISCONNECT", "FREE_TIME", "DENIED", "EMPTY"):
        yield "setup-" + state.lower(), "TodayPreviewActivity", ["--es", "reviewAtomSetup", state]
    for state in ("status", "status-empty", "overview", "fat", "empty", "summary", "updated", "edit",
                  "score", "score-empty", "score-overview", "glucose", "glucose-empty", "confirm", "balance", "weekly", "total", "trends", "trends-empty"):
        yield "food-plan-" + state, "TodayPreviewActivity", ["--es", "reviewFood", "food-plan-" + state]
    for state in ("custommanage", "customabout", "customedit", "customremove", "customremoved", "generatedpreview",
                  "restsetplan", "restsetedit", "restsetfive", "restsetsaved", "durationplan", "durationinput", "durationreps", "durationchanged", "distanceunits", "distancekm", "distancemi", "distancepending"):
        yield "training-" + state, "TodayPreviewActivity", ["--es", "reviewWorkout", "detail-" + state]
    for stage, steps in (("night", ("INITIAL", "ANSWERED")), ("alerts", ("INITIAL",)), ("pricing", ("INITIAL", "WELCOME", "ALL")), ("complete", ("INITIAL",)),
                         ("privacy", ("INITIAL", "HEALTH", "GOOGLE", "ATOM", "SYNC", "FRIENDS", "WEATHER", "SUPPORT", "SERVICES")),
                         ("slides", ("INITIAL", "NO_ACCOUNT", "ERROR")), ("update", ("INITIAL", "MULTIPLE")),
                         ("profile", ("INTRO", "PRIVACY", "BASICS", "BIRTH", "BIRTH_EMPTY", "EDIT", "EXTRA_FITNESS", "DONE", "MEAL_SCAN", "MEAL_REVIEW", "WIND_DOWN_PREVIEW", "GUIDE_START", "STRAIN", "PREPARE"))):
        for step in steps:
            args = ["--es", "stage", stage]
            if stage == "slides":
                args += ["--ei", "page", "8"]
            if step != "INITIAL":
                args += ["--es", "step", step]
            yield f"join-{stage}-{step.lower()}", "OnboardingReviewActivity", args
    for state in ("IMPORT_MENU", "IMPORTING", "IMPORT_QUEUE", "READY", "LAB_FILTER", "IMAGING", "MEDICATION",
                  "PANEL", "PANEL_VALUES", "PIN_LIST", "SOURCE_PAGES", "SOURCE_COMPARE"):
        yield "records-" + state.lower(), "TodayPreviewActivity", ["--es", "reviewRecords", state]
    for state in ("summaryhome", "summarysheet", "summarylist", "summaryfilter", "summarypicked", "summarydistance",
                  "titlemenu", "titleedit", "titlesaved", "titleshare", "periodmonth", "periodyear", "periodpicker", "periodprior", "periodpicked", "periodsaved"):
        yield "activity-" + state, "TodayPreviewActivity", ["--es", "reviewActivity", state]
    for state in ("CONTEXT_MENU", "CONTEXT", "CONTEXT_DRAFT", "CONTEXT_WAIT", "CONTEXT_ANSWER", "QUICK_START",
                  "QUICK_WAIT", "QUICK_TRACE", "QUICK_ANSWER", "QUICK_END",
                  "INTERVIEW_START", "INTERVIEW_TURN", "INTERVIEW_STEPS", "INTERVIEW_RETRY", "HYDRATION_CHECK", "WORKOUT_REPLY", "FOOD_REPLY"):
        yield "atom-" + state.lower(), "TodayPreviewActivity", ["--es", "reviewAtom", state]
    for style in ("LIGHT", "GLASS", "TEXTURE", "CLEAR",
                  "LIGHT_TODAY", "LIGHT_PARTIAL_TODAY", "LIGHT_EMPTY_TODAY",
                  "LIGHT_STRESS", "LIGHT_PARTIAL_STRESS", "LIGHT_EMPTY_STRESS",
                  "LIGHT_BANK", "LIGHT_ENERGY", "LIGHT_EMPTY_ENERGY", "LIGHT_GOALS", "LIGHT_ACTIVITY", "LIGHT_QUICK",
                  "LIGHT_WIDE_NET", "LIGHT_WIDE_MACROS", "TEXTURE_WIDE_NET", "GLASS_EMPTY_ENERGY", "CLEAR_PARTIAL_ACTIVITY"):
        yield "widget-" + style.lower(), "TodayPreviewActivity", ["--es", "reviewSettings", "PIN_" + style]
    yield "present-sharesaved", "TodayPreviewActivity", ["--es", "reviewShare", "sharesaved"]
    for state in ("FEEDBACK", "FEEDBACK_REASON", "FEEDBACK_SAVED", "QUICK_MENU", "QUICK_PHOTOS", "QUICK_CAPTION", "QUICK_SENT", "QUICK_FEEDBACK", "QUICK_TONE", "QUICK_NOTE",
                  "QUICK_CORRECTED", "QUICK_FEEDBACK_SAVED", "ONE_PHOTO", "ONE_SENT", "VOICE_ACTIVE", "VOICE_TRANSCRIBING", "VOICE_TEXT", "VOICE_DENIED"):
        yield "atom-" + state.lower(), "TodayPreviewActivity", ["--es", "reviewAtom", state]
    for state in ("recapweek", "recapmonth", "recapyear", "recappartial", "recapsparse", "recapempty", "energy", "energyday", "energygaps", "energyevents", "energylogged", "strain", "calibration", "calibrationready", "stress", "recovery", "netcard", "net", "nettotal", "strainzones", "strainhistory", "recoverytrends", "stresschart", "stresslevels", "insightsrecovery", "insightssleep", "insightsunlocked"):
        yield "metric-" + state, "TodayPreviewActivity", ["--es", "reviewMetric", state]
    for state in ("HISTORY", "HISTORY_MENU", "HISTORY_DELETE", "HISTORY_AFTER", "HISTORY_EDIT", "QUICK_HISTORY",
                  "QUICK_COPY", "SEARCH_REMINDER", "CHECK_INS"):
        yield "atom-" + state.lower(), "TodayPreviewActivity", ["--es", "reviewAtom", state]
    for glucose in ("setup", "readings", "failed", "empty"):
        yield "glucose-" + glucose, "TodayPreviewActivity", ["--es", "glucose", glucose]
    yield "personality", "TodayPreviewActivity", ["--ez", "coach", "true", "--ez", "personality", "true"]
    yield "tour", "OnboardingReviewActivity", ["--es", "stage", "tour"]
    for name, args in setup.scenarios():
        yield name, "OnboardingReviewActivity", args


def adb(*args):
    return subprocess.check_output(["adb", "-e", *args], text=True, timeout=180)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("out", type=pathlib.Path)
    parser.add_argument("--batch", required=True)
    parser.add_argument("--theme", choices=["light", "dark", "both"], default="both")
    parser.add_argument("--only", nargs="+")
    parser.add_argument("--runner-package", default="dev.watchtracker.test")
    parser.add_argument("--dry-run", action="store_true")
    args = parser.parse_args()
    if not re.fullmatch("[a-zA-Z0-9_-]+", args.batch):
        parser.error("invalid batch")
    if not re.fullmatch("dev[.]watchtracker[.][a-z]+", args.runner_package):
        parser.error("invalid runner")
    cases = {name: (activity, params) for name, activity, params in routes()}
    names = ["manual-activity" if name.lower() == "manualactivity" else name for name in args.only] if args.only else list(cases)
    if len(set(names)) != len(names) or not set(names) <= set(cases):
        parser.error("duplicate or unknown route")
    themes = ["light", "dark"] if args.theme == "both" else [args.theme]
    lines = []
    for name in names:
        activity, params = cases[name]
        for mode in themes:
            dark = str(mode == "dark").lower()
            lines.append(f"{mode}-{name}\t{activity}\t{' '.join(params)} --ez dark {dark}\n")
    if args.dry_run:
        print("".join(lines), end="")
        return
    if adb("shell", "getprop", "ro.kernel.qemu").strip() != "1":
        parser.error("emulator required")
    runner = args.runner_package + "/dev.watchtracker.ScreenReviewInstrumentation"
    # Other test APKs can also target this app. Never pick an arbitrary instrumentation.
    installed = adb("shell", "pm", "list", "instrumentation").splitlines()
    if f"instrumentation:{runner} (target=dev.watchtracker)" not in installed:
        parser.error("install the test APK built with -PreviewScreens or set --runner-package")
    # A reused batch name in another output directory must never retrieve stale frames.
    session = "scroll_" + secrets.token_hex(12)
    folder = args.out / ("review-" + args.batch)
    folder.mkdir(parents=True, exist_ok=False)
    root = "/sdcard/Android/data/dev.watchtracker/files/"
    with tempfile.TemporaryDirectory() as temp:
        spec = pathlib.Path(temp) / (session + ".tsv")
        spec.write_text("".join(lines))
        adb("push", str(spec), root + spec.name)
    command = ["adb", "-e", "shell", "am", "instrument", "-w", "-e", "batch", session, runner]
    # am instrument can exit 0 even when Android killed the instrumented process.
    with subprocess.Popen(command, stdout=subprocess.PIPE, text=True) as process:
        success = False
        for line in process.stdout:
            print(line, end="", flush=True)
            if line.strip() == "INSTRUMENTATION_CODE: -1":
                success = True
        if process.wait() or not success:
            raise SystemExit("Review runner did not complete. No batch certified.")
    adb("pull", root + "review-" + session + "/.", str(folder))
    report = ["# Android emulator scroll review", "",
              "A forward action ran until the accessibility tree offered no more forward movement. "
              "A single frame without an action can also mean an inaccessible scroller. "
              "Pickers, nested controls and horizontal pages need separate interaction checks.", "",
              "| Preview | Result | Frames | Horizontal scroll regions | Adjustable controls |",
              "| --- | --- | --- | --- | --- |"]
    errors = []
    for line in lines:
        name, activity, arguments = line.rstrip("\n").split("\t")
        path = folder / (name + ".json")
        record = json.loads(path.read_text()) if path.exists() else {}
        if record and (record.get("batch"), record.get("case"), record.get("activity"), record.get("arguments")) != (
                session, name, activity, arguments):
            record = {"status": "mismatched preview"}
        frames = record.get("frames", [])
        if any(frame.get("image") != f"{name}-{index}.png" for index, frame in enumerate(frames)):
            record, frames = {"status": "mismatched frame"}, []
        links = " ".join(f"[{i}]({frame['image']})" for i, frame in enumerate(frames, 1))
        status = record.get("status", "unverified")
        if status not in ("forward exhausted", "no forward action") or not frames or not all(
                (folder / frame["image"]).is_file() for frame in frames):
            errors.append(name)
        report.append(f"| {name} | {status} | {links} | {record.get('horizontal', '—')} | {record.get('adjustable', '—')} |")
    (folder / "Review.md").write_text("\n".join(report) + "\n")
    if errors:
        raise SystemExit("Inspect incomplete previews: " + ", ".join(errors))


if __name__ == "__main__":
    main()
