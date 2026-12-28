package dev.watchtracker;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import dev.watchtracker.ui.screens.LauncherStyle;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** Debug emulator only. Runs the two synthetic preview activities and scrolls vertical lists. */
public final class ScreenReviewInstrumentation extends Instrumentation {
    private UiAutomation ui;
    private File folder;
    private String batch;
    private static final String PKG = "dev.watchtracker";
    private static final String TODAY = "TodayPreviewActivity", SETUP = "OnboardingReviewActivity";

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        batch = args.getString("batch", "");
        start();
    }

    private String shell(String command) throws IOException {
        try (InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(command));
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
            return out.toString("UTF-8");
        }
    }

    private static boolean matchesComponent(String line, String component) {
        return line.contains(PKG + "/." + component + "}") || line.contains(PKG + "/." + component + " ")
                || line.contains(PKG + "/" + PKG + "." + component + "}")
                || line.contains(PKG + "/" + PKG + "." + component + " ");
    }

    // Window dumps may include several displays. Check the exact focused window,
    // not another activity belonging to the app or a system dialog on top of it.
    private boolean focused(String component) throws IOException {
        String windows = shell("dumpsys window displays");
        int focused = 0;
        for (String line : windows.split("\n")) {
            if (!line.contains("mCurrentFocus=Window{")) continue;
            if (!matchesComponent(line, component)) {
                // Compose menus have their own window title. Require the same resumed
                // preview AND an active accessibility root belonging to this package.
                if (!line.contains(" PopupWindow:") && !line.trim().endsWith(" Pop-Up Window}")) return false;
                AccessibilityNodeInfo root = ui.getRootInActiveWindow();
                if (root == null || !PKG.contentEquals(String.valueOf(root.getPackageName()))) return false;
                int resumed = 0;
                for (String activity : shell("dumpsys activity activities").split("\n")) {
                    if (!activity.trim().startsWith("topResumedActivity=")) continue;
                    if (!matchesComponent(activity, component)) return false;
                    resumed++;
                }
                if (resumed != 1) return false;
            }
            focused++;
        }
        return focused == 1;
    }

    private void requirePreview(String component) throws IOException {
        if (!focused(component)) throw new IOException("preview lost focus");
    }

    private boolean activeWindow(int id) {
        AccessibilityNodeInfo root = ui.getRootInActiveWindow();
        return root != null && root.getWindowId() == id && PKG.contentEquals(String.valueOf(root.getPackageName()));
    }

    private static final class ViewState {
        AccessibilityNodeInfo scroll;
        long area;
        int windowId = -1;
        int verticals;
        int horizontal;
        int adjustable;
        final List<String> names = new ArrayList<>();
        final Set<String> controls = new LinkedHashSet<>();
        void visit(AccessibilityNodeInfo n) { visit(n, false); }
        void visit(AccessibilityNodeInfo n, boolean insidePicker) {
            if (n == null || !n.isVisibleToUser()) return;
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            CharSequence label = n.getText() != null ? n.getText() : n.getContentDescription();
            if (label != null && label.length() > 0) {
                String s = label.toString().replaceAll("\\s+", " ");
                // Only the elapsed label next to the live activity changes while the sheet settles.
                String previous = names.isEmpty() ? "" : names.get(names.size() - 1);
                boolean timer = (previous.startsWith("Working…@") || previous.startsWith("Activity · "))
                        && s.matches("([0-9]+[.][0-9]s|[0-9]+m [0-9]+s)");
                names.add((timer ? "<elapsed>" : s) + "@" + r.top);
                if (n.isClickable()) controls.add(s);
            }
            List<AccessibilityAction> actions = n.getActionList();
            // A date/measurement wheel changes the answer when scrolled. Keep its visible
            // labels, but never use a slider or a child list of one to page through content.
            if (actions.contains(AccessibilityAction.ACTION_SET_PROGRESS)) {
                adjustable++;
                insidePicker = true;
            }
            boolean across = actions.contains(AccessibilityAction.ACTION_SCROLL_LEFT)
                    || actions.contains(AccessibilityAction.ACTION_SCROLL_RIGHT);
            if (across) horizontal++;
            boolean down = actions.contains(AccessibilityAction.ACTION_SCROLL_DOWN);
            boolean forward = actions.contains(AccessibilityAction.ACTION_SCROLL_FORWARD);
            boolean up = actions.contains(AccessibilityAction.ACTION_SCROLL_UP);
            if (!insidePicker && (down || up || (forward && !across))) verticals++;
            long size = (long)r.width() * r.height();
            if (!insidePicker && size > area && (down || (forward && !across))) {
                scroll = n;
                area = size;
            }
            for (int i = 0; i < n.getChildCount(); i++) visit(n.getChild(i), insidePicker);
        }
    }

    private ViewState read() {
        if (Build.VERSION.SDK_INT >= 34) ui.clearCache();
        AccessibilityNodeInfo root = ui.getRootInActiveWindow();
        ViewState state = new ViewState();
        if (root != null && PKG.contentEquals(String.valueOf(root.getPackageName()))) {
            state.windowId = root.getWindowId();
            state.visit(root);
        }
        return state;
    }

    // A sheet can expose a few labels before its list has slid into view.
    // Never count that transient state as a non-scrollable first frame.
    private ViewState settledFirstFrame() throws IOException {
        ViewState previous = read();
        // A cold process can spend several seconds on the blank launch window.
        // Begin the stability check only once Compose has published its first labels.
        for (int attempt = 0; previous.names.isEmpty() && attempt < 45; attempt++) {
            SystemClock.sleep(400);
            previous = read();
        }
        for (int attempt = 0; attempt < 14; attempt++) {
            SystemClock.sleep(300);
            ViewState current = read();
            if (!current.names.isEmpty() && current.windowId == previous.windowId
                    && current.names.equals(previous.names)
                    && current.verticals == previous.verticals && current.horizontal == previous.horizontal
                    && (current.scroll == null) == (previous.scroll == null)) {
                return current;
            }
            previous = current;
        }
        throw new IOException(previous.names.isEmpty() ? "no visible labels" : "preview did not settle");
    }

    private void inspect(String[] parts, JSONObject record) throws Exception {
        String name = parts[0], component = parts[1];
        if (!name.matches("(light|dark)-[a-z0-9_-]+") || !(TODAY.equals(component) || SETUP.equals(component))
                || !parts[2].matches("(--e[siz] [a-zA-Z]+ [a-zA-Z0-9_-]+ ?)+"))
            throw new IOException("invalid preview arguments");
        // A prior keyboard test can leave the emulator in focus-navigation mode.
        // Start each touch preview without hover cues covering the sheet title.
        setInTouchMode(true);
        String expected = PKG + "/." + component;
        String result = shell("am start -W --activity-no-animation --activity-clear-top --activity-no-history -n "
                + expected + " -a " + PKG + ".review." + batch + "." + name + " " + parts[2]);
        if (!result.contains("Status: ok") || result.contains("Warning:") || result.contains("Error:")
                || !Arrays.asList(result.split("\n")).contains("Activity: " + expected)) {
            throw new IOException("launch failed");
        }
        SystemClock.sleep(1000);
        // Brief splash and window transitions may temporarily have no focus.
        for (int retry = 0; !focused(component); retry++) {
            if (retry >= 3) throw new IOException("preview lost focus");
            SystemClock.sleep(400);
        }
        JSONArray frames = record.getJSONArray("frames");
        Set<String> seen = new HashSet<>();
        Set<String> controls = new LinkedHashSet<>();
        String status = "limit";
        int horizontal = 0, verticals = 0, adjustable = 0;
        for (int step = 0; step < 25; step++) {
            ViewState state = step == 0 ? settledFirstFrame() : read();
            for (int retry = 0; retry < 12 && state.names.isEmpty(); retry++) {
                SystemClock.sleep(350);
                state = read();
            }
            if (state.names.isEmpty()) { status = "no visible labels"; break; }
            if (seen.contains(state.names.toString())) {
                SystemClock.sleep(950);
                state = read();
                if (state.names.isEmpty() || seen.contains(state.names.toString())) {
                    status = "repeated position";
                    break;
                }
            }
            seen.add(state.names.toString());
            controls.addAll(state.controls);
            horizontal = Math.max(horizontal, state.horizontal);
            adjustable = Math.max(adjustable, state.adjustable);
            verticals = Math.max(verticals, state.verticals);
            String file = name + "-" + step + ".png";
            if (!activeWindow(state.windowId)) throw new IOException("preview lost focus");
            Bitmap bitmap = ui.takeScreenshot();
            if (bitmap == null) throw new IOException("empty capture");
            try {
                requirePreview(component);
                if (!activeWindow(state.windowId)) throw new IOException("preview lost focus");
                try (FileOutputStream stream = new FileOutputStream(new File(folder, file))) {
                    if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) throw new IOException("capture failed");
                }
            } finally { bitmap.recycle(); }
            frames.put(new JSONObject().put("image", file).put("labels", new JSONArray(state.names)));
            record.put("adjustable",adjustable).put("horizontal",horizontal).put("vertical",verticals).put("labelledControls",new JSONArray(controls));
            if (state.scroll == null) {
                status = step > 0 ? "forward exhausted" : "no forward action";
                break;
            }
            int action = state.scroll.getActionList().contains(AccessibilityAction.ACTION_SCROLL_DOWN)
                    ? AccessibilityAction.ACTION_SCROLL_DOWN.getId() : AccessibilityNodeInfo.ACTION_SCROLL_FORWARD;
            if (!state.scroll.performAction(action)) { status = "scroll rejected"; break; }
            SystemClock.sleep(1000);
        }
        record.put("status", status);
    }

    /** Exercise the actual package manager on this clean test AVD. Never start a real account. */
    // Exercise an actual Glasmio Dialog shell, not just the screen containing it.
    // Hiding an activity can first measure the old dialog at zero width or height.
    private void checkSheetWindow() throws IOException {
        var activity = startActivitySync(new Intent(getTargetContext(), TodayPreviewActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("glucose", "cgm-coverage"));
        try {
            long until = SystemClock.elapsedRealtime() + 20000;
            while (SystemClock.elapsedRealtime() < until) {
                var checked = new java.util.concurrent.atomic.AtomicBoolean();
                runOnMainSync(() -> {
                    for (var root : android.view.inspector.WindowInspector.getGlobalWindowViews()) {
                        if (root == activity.getWindow().getDecorView() || !root.hasWindowFocus()) continue;
                        var view = root.findViewById(android.R.id.content);
                        if (view == null || view.getWidth() == 0 || view.getHeight() == 0) continue;
                        int w = view.getWidth(), h = view.getHeight();
                        int exact = android.view.View.MeasureSpec.EXACTLY;
                        int width = android.view.View.MeasureSpec.makeMeasureSpec(w, exact);
                        int height = android.view.View.MeasureSpec.makeMeasureSpec(h, exact);
                        int zero = android.view.View.MeasureSpec.makeMeasureSpec(0, exact);
                        view.measure(zero, height);
                        view.measure(width, zero);
                        view.measure(zero, zero);
                        view.measure(width, height);
                        view.requestLayout();
                        checked.set(view.getMeasuredWidth() == w && view.getMeasuredHeight() == h);
                    }
                });
                if (checked.get()) {
                    waitForIdleSync();
                    if (!read().names.toString().contains("Meals and glucose"))
                        throw new IOException("missing sheet after window resize");
                    return;
                }
                SystemClock.sleep(160);
            }
            throw new IOException("no focused dialog window");
        } finally {
            runOnMainSync(activity::finish);
        }
    }

    private void checkLauncherIcons() throws IOException {
        var context = getTargetContext();
        var pm = context.getPackageManager();
        var initial = LauncherStyle.Companion.current(context);
        var intent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(PKG);
        try {
            for (var style : LauncherStyle.values()) {
                style.applyTo(context);
                var entries = pm.queryIntentActivities(intent, 0);
                if (entries.size() != 1 || !style.component(context).getClassName().equals(entries.get(0).activityInfo.name)
                        || !(PKG + ".MainActivity").equals(entries.get(0).activityInfo.targetActivity)
                        || entries.get(0).activityInfo.loadIcon(pm) == null) {
                    throw new IOException("unavailable launcher icon " + style);
                }
            }
        } finally {
            initial.applyTo(context);
        }
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            if (!batch.matches("[a-zA-Z0-9_-]+")) throw new IOException("missing batch");
            ui = getUiAutomation();
            if (!"1".equals(shell("getprop ro.kernel.qemu").trim())) throw new IOException("emulator required");
            if ((getTargetContext().getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0
                    || !PKG.equals(getTargetContext().getPackageName()))
                throw new IOException("debug Open Health required");
            if (getTargetContext().getSharedPreferences("profile", 0).contains("profile_json")
                    || new File(getTargetContext().getFilesDir(), "food_log.json").exists()
                    || !getTargetContext().getSharedPreferences("food_library", 0).getAll().isEmpty()
                    || new dev.watchtracker.data.auth.AccountStore(getTargetContext()).load() != null)
                throw new IOException("use a clean emulator without a profile, account or saved food");
            if (batch.equals("meal_persistence")) {
                MealPersistenceCheck.run(getTargetContext());
                result.putString("result", "preferences restored, edited meal logged once and duplicate prevented");
                finish(-1, result);
                return;
            }
            if (batch.equals("sheet_window")) {
                checkSheetWindow();
                result.putString("result", "dialog restored after zero width, zero height and empty window");
                finish(-1, result);
                return;
            }
            if (batch.equals("launcher_check")) {
                checkLauncherIcons();
                result.putString("result", "all launcher aliases resolved, original restored");
                finish(-1, result);
                return;
            }
            folder = new File(getTargetContext().getExternalFilesDir(null), "review-" + batch);
            if (!folder.mkdir()) throw new IOException("choose a new batch");
            File input = new File(getTargetContext().getExternalFilesDir(null), batch + ".tsv");
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(input), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String[] parts = line.split("\\t");
                    if (parts.length != 3 || !parts[0].matches("(light|dark)-[a-z0-9_-]+")) throw new IOException("bad case");
                    JSONObject record = new JSONObject().put("frames",new JSONArray())
                            .put("case",parts[0]).put("batch",batch).put("activity", parts[1]).put("arguments",parts[2]);
                    try { inspect(parts, record); }
                    catch (Exception error) {
                        String reason = error instanceof IOException ? error.getMessage() : error.getClass().getSimpleName();
                        record.put("status",reason == null ? "capture failed" : reason);
                    }
                    try (FileOutputStream out = new FileOutputStream(new File(folder,parts[0]+".json"))) {
                        out.write(record.toString().getBytes(StandardCharsets.UTF_8));
                    }
                    Bundle progress = new Bundle();
                    progress.putString("case", parts[0]+" "+record.getString("status")+" "+record.getJSONArray("frames").length());
                    sendStatus(1,progress);
                    // A lost focus invalidates this route. The next route must independently
                    // open and prove focus before a new frame can be written.
                }
            }
            result.putString("result","complete");
            finish(-1,result);
        } catch (Exception e) {
            result.putString("error",e.toString());
            finish(0,result);
        }
    }
}
