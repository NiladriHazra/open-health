"""Capture production Compose layouts with synthetic state. No sign-in or hardware writes.

Example: python3 app/src/debug/review_onboarding.py /tmp/preview --only slides-0 profile-body watch-done
Use a disposable emulator with the debug APK installed. Animation timing is adjustable.
The PNG files are emulator captures with simulated data, not verified parity or sync results.
"""
import argparse
import pathlib
import subprocess
import time

COMPONENT = "dev.watchtracker/.OnboardingReviewActivity"
TODAY = "dev.watchtracker/.TodayPreviewActivity"


def dashboard():
    for i, name in enumerate(("today", "food", "fitness", "biology", "journal", "settings")):
        yield name, ["--ei", "tab", str(i)]
    for name in ("coach", "intelligence", "quick", "manualActivity"):
        yield name, ["--ez", name, "true"]
    for name in ("STRAIN", "SLEEP", "RECOVERY", "STRESS", "ENERGY"):
        yield name.lower(), ["--es", "detail", name]
    yield "past-meals", ["--ez", "pastDay", "true", "--ez", "sampleMeals", "true"]
    yield "sleep-empty", ["--es", "detail", "SLEEP", "--ez", "missingSleep", "true"]


def scenarios():
    for page in range(9):
        yield f"slides-{page}", ["--es", "stage", "slides", "--ei", "page", str(page)]
    yield "reply-visuals", ["--es", "stage", "visuals"]
    yield "pricing", ["--es", "stage", "pricing"]
    yield "privacy", ["--es", "stage", "privacy"]
    yield "profile-complete", ["--es", "stage", "complete"]
    for group, options in (("pricing", ("ALL", "WELCOME")), ("privacy", ("HEALTH", "GOOGLE", "ATOM", "SYNC", "FRIENDS", "WEATHER", "SUPPORT", "SERVICES"))):
        for option in options:
            yield f"{group}-{option.lower()}", ["--es", "stage", group, "--es", "step", option]
    for state in ("BUSY", "ERROR", "NO_ACCOUNT"):
        yield f"signin-{state.lower()}", ["--es", "stage", "slides", "--ei", "page", "8", "--es", "step", state]
    for name, steps in (
        ("profile", "INTRO PRIVACY NAME_EMPTY NAME WELCOME BASICS SEX BIRTH_EMPTY BIRTH UNITS BODY FOCUS_EMPTY FOCUS "
                    "EXTRA_FOCUS EXTRA_FOCUS_CHECKED WELLBEING_BARRIERS WELLBEING_BARRIERS_CHECKED "
                    "SLEEP_PRIORITIES SLEEP_PRIORITIES_CHECKED SLEEP_GOAL WIND_DOWN FITNESS_PRIORITIES "
                    "FITNESS_PRIORITIES_CHECKED FITNESS_GOAL STRESS_GOAL STEPS_GOAL CYCLE DONE PREPARE STRAIN "
                    "RECOVERY SLEEP FIRST_NIGHT HABITS READINESS NIGHT BEDTIME ROUTE EFFORT LIFTS"),
        ("source", "LOADING INSTALL MISSING ERROR ACCESS READY"),
        ("watch", "PICK HEALTH_CONNECT UPDATE ACCESS SOURCE_APP WATCH SHARING WAITING WAITING_SLOW READ_FAILED DONE SYNCING SYNC_FAILED CHECK_FAILED"),
    ):
        for step in steps.split():
            yield f"{name}-{step.lower()}", ["--es", "stage", name, "--es", "step", step]
    yield "profile-units-imperial", ["--es", "stage", "profile", "--es", "step", "UNITS", "--ez", "imperial", "true"]
    yield "profile-imperial", ["--es", "stage", "profile", "--es", "step", "BODY", "--ez", "imperial", "true"]
    for provider in ("FITBIT", "GOOGLE_FIT", "OTHER"):
        for stage, step in (("source", "ACCESS"), ("watch", "SHARING"), ("watch", "DONE")):
            yield f"{stage}-{provider.lower()}-{step.lower()}", [
                "--es", "stage", stage, "--es", "step", step, "--es", "provider", provider,
            ]

    yield "macros", ["--es", "stage", "macros"]
    yield "food-icon", ["--es", "stage", "food-icon"]
    yield "account", ["--es", "stage", "account"]
    for step in ("INPUT", "PASTED", "BUSY", "REVIEW"):
        yield f"recipe-{step.lower()}", ["--es", "stage", "recipe", "--es", "step", step]


def adb(*args):
    return subprocess.check_output(["adb", "-e", *args], timeout=40)


def check_focus(component):
    activity = component.split("/.")[-1].encode()
    for _ in range(6):
        windows = adb("shell", "dumpsys", "window").splitlines()
        if any(b"mCurrentFocus=" in w and b"dev.watchtracker/" in w and activity in w for w in windows):
            return
        time.sleep(.25)
    raise SystemExit("Review activity is not in front. Stopped without saving the screen.")


def capture(component):
    # Cold Compose startup can briefly show only system bars over a solid launch window.
    # Keep the emulator in the foreground and retry that frame without saving it.
    for _ in range(5):
        check_focus(component)
        screen = adb("exec-out", "screencap", "-p")
        check_focus(component)
        if not screen.startswith(b"\x89PNG\r\n\x1a\n"):
            raise SystemExit("Invalid screencap data")
        if len(screen) > 32000:
            return screen
        time.sleep(1)
    raise SystemExit("Preview still looks empty. Stopped without saving the screen.")


def main():
    setup = dict(scenarios())
    states = {**setup, **dict(dashboard())}
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("out", type=pathlib.Path)
    parser.add_argument("--only", nargs="+", choices=states, default=list(setup))
    parser.add_argument("--theme", choices=["light", "dark", "both"], default="both")
    parser.add_argument("--settle", type=float, default=1.5)
    parser.add_argument("--dry-run", action="store_true")
    args = parser.parse_args()
    for theme in ("light", "dark") if args.theme == "both" else (args.theme,):
        for name in args.only:
            component = COMPONENT if name in setup else TODAY
            path = args.out / theme / (name + ".png")
            opts = [*states[name], "--ez", "dark", str(theme == "dark").lower()]
            if args.dry_run:
                print(path, component, *opts)
                continue
            path.parent.mkdir(exist_ok=True, parents=True)
            if path.exists():
                raise SystemExit(f"{path} exists. Choose a new capture directory.")
            result = adb("shell", "am", "start", "-W", "--activity-clear-top", "--activity-no-history",
                         "-n", component, *opts)
            if b"Status: ok" not in result or b"Warning:" in result:
                raise SystemExit("Could not start a new review activity.")
            time.sleep(args.settle)
            path.write_bytes(capture(component))
            print(path, flush=True)


if __name__ == "__main__":
    main()
