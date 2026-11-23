package me.elizarov.weather;

import android.app.Activity;
import android.app.Dialog;
import android.app.Instrumentation;
import android.car.Car;
import android.car.hardware.property.CarPropertyManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.TextView;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** Emulator-only live UI checks using the OEM VHAL -> CarNightService path. */
final class LiveThemeChecks {
    private static final int MODE = 557871630;
    private static final String ORIGIN = "https://weather-theme.invalid/";
    private static final String PAGE = "<!doctype html><html><head><meta name='viewport' content='width=device-width'>"
            + "<style>html,body{margin:0;background:#fff;color:#000}main{height:4000px;padding:48px;font:32px sans-serif}</style>"
            + "</head><body><main>Local theme fixture</main><script>window.pageIdentity=Date.now()</script></body></html>";

    static String placement(Instrumentation test) throws Exception {
        Context context = test.getTargetContext();
        String qemu = (String) Class.forName("android.os.SystemProperties").getMethod("get", String.class)
                .invoke(null, "ro.kernel.qemu");
        require("1".equals(qemu), "placement test is emulator-only");
        Activity settings = launch(test, context, WeatherSettingsActivity.class, null);
        Activity browser = null;
        Instrumentation.ActivityMonitor monitor = test.addMonitor(WeatherBrowserActivity.class.getName(), null, false);
        try {
            main(test, () -> WeatherBrowserActivity.open(settings, ORIGIN + "from-settings"));
            browser = test.waitForMonitorWithTimeout(monitor, 10000);
            require(browser != null, "browser opened from settings");
            test.waitForIdleSync();
            Activity window = browser;
            int[] point = new int[2];
            main(test, () -> window.getWindow().getDecorView().getLocationOnScreen(point));
            require(point[0] >= 2560, "browser opened from settings stays on passenger side: x=" + point[0]);
            screenshot(test, "theme-browser-from-settings.png");
            return "PASS: settings open through widget passenger route; browser opened from settings stays above passenger widget, x=" + point[0];
        } finally {
            test.removeMonitor(monitor);
            Activity window = browser;
            main(test, () -> {
                if (window != null && !window.isDestroyed()) window.finishAndRemoveTask();
                if (!settings.isDestroyed()) settings.finishAndRemoveTask();
            });
        }
    }

    static String run(Instrumentation test) throws Exception {
        Context context = test.getTargetContext();
        String qemu = (String) Class.forName("android.os.SystemProperties").getMethod("get", String.class)
                .invoke(null, "ro.kernel.qemu");
        require("1".equals(qemu), "live theme test is emulator-only");
        CompletableFuture<Car> connected = new CompletableFuture<>();
        Car car = Car.createCar(context, null, 0, (ready, available) -> {
            if (available) connected.complete(ready);
        });
        CarPropertyManager manager = null;
        Integer original = null;
        Activity settings = null, browser = null;
        try {
            manager = (CarPropertyManager) connected.get(5, TimeUnit.SECONDS).getCarManager(Car.PROPERTY_SERVICE);
            original = manager.getIntProperty(MODE, 0);
            setMode(manager, context, false);
            settings = launch(test, context, WeatherSettingsActivity.class, null);
            settings(test, manager, context, settings);
            browser = launch(test, context, WeatherBrowserActivity.class, ORIGIN + "start");
            browser(test, manager, context, browser);

            Activity browserWindow = browser;
            main(test, browserWindow::finishAndRemoveTask);
            test.waitForIdleSync();
            // Settings was stopped behind the browser; its onStart must catch up with the system.
            settingsColors(test, settings, true);
            Activity settingsWindow = settings;
            main(test, settingsWindow::finishAndRemoveTask);
            test.waitForIdleSync();
            settings = null;
            browser = null;
            return "PASS: OEM day/night changes live settings and the same open About dialog; input/focus preserved; "
                    + "same WebView repaints light/dark/light, page/history/scroll and local request count preserved; "
                    + "background settings catches up; original mode restored; no weather API requests";
        } finally {
            Activity oldSettings = settings, oldBrowser = browser;
            main(test, () -> {
                if (oldBrowser != null && !oldBrowser.isDestroyed()) oldBrowser.finishAndRemoveTask();
                if (oldSettings != null && !oldSettings.isDestroyed()) oldSettings.finishAndRemoveTask();
            });
            try {
                if (manager != null && original != null) manager.setProperty(Integer.class, MODE, 0, original);
            } finally {
                if (car != null) car.disconnect();
            }
        }
    }

    private static Activity launch(Instrumentation test, Context context, Class<? extends Activity> type, String url) {
        Instrumentation.ActivityMonitor monitor = test.addMonitor(type.getName(), null, false);
        try {
            // Exercise the actual widget click route, including Flyme's passenger-area launch options.
            // A direct startActivitySync defaults to the driver area and is wrong for this stand.
            context.sendBroadcast(new Intent(context, SettingsLaunchReceiver.class).putExtra("url", url));
            Activity activity = test.waitForMonitorWithTimeout(monitor, 10000);
            require(activity != null, "window opened through widget click route");
            test.waitForIdleSync();
            main(test, () -> {
                View decor = activity.getWindow().getDecorView();
                int[] point = new int[2];
                decor.getLocationOnScreen(point);
                require(point[0] >= 2560, "window is on the passenger side above the widget: x=" + point[0]);
            });
            return activity;
        } finally {
            test.removeMonitor(monitor);
        }
    }

    private static void settings(Instrumentation test, CarPropertyManager manager, Context context, Activity activity) throws Exception {
        settingsColors(test, activity, false);
        screenshot(test, "theme-settings-day.png");
        View root = activity.getWindow().getDecorView();
        EditText query = root.findViewWithTag("search"), key = root.findViewWithTag("api_key");
        main(test, () -> {
            key.setText("unsaved-theme-check-key");
            query.setText("Санкт");
            query.requestFocus();
            query.setSelection(1, 3);
        });
        setMode(manager, context, true);
        settingsColors(test, activity, true);
        retained(test, activity, query, key);
        screenshot(test, "theme-settings-night.png");
        setMode(manager, context, false);
        settingsColors(test, activity, false);
        retained(test, activity, query, key);

        main(test, () -> root.findViewWithTag("about").performClick());
        test.waitForIdleSync();
        java.lang.reflect.Field field = WeatherSettingsActivity.class.getDeclaredField("aboutDialog");
        field.setAccessible(true);
        Dialog about = (Dialog) field.get(activity);
        View column = about.getWindow().getDecorView().findViewWithTag("about_popup");
        require(about.isShowing(), "About is open before theme change");
        setMode(manager, context, true);
        settingsColors(test, activity, true);
        aboutColors(test, field, activity, about, column, true);
        screenshot(test, "theme-about-night.png");
        setMode(manager, context, false);
        settingsColors(test, activity, false);
        aboutColors(test, field, activity, about, column, false);
        screenshot(test, "theme-about-day.png");
        main(test, about::dismiss);
        retained(test, activity, query, key);
    }

    private static void settingsColors(Instrumentation test, Activity activity, boolean dark) throws Exception {
        waitFor(() -> {
            AtomicReference<Boolean> matches = new AtomicReference<>(false);
            main(test, () -> {
                require(!activity.isDestroyed(), "settings Activity was not recreated");
                ViewGroup content = activity.findViewById(android.R.id.content);
                TextView title = content.findViewWithTag("settings_title");
                TextView hint = content.findViewWithTag("location_hint");
                WindowTheme.Palette colors = new WindowTheme.Palette(dark);
                matches.set(title.getCurrentTextColor() == colors.ink && hint.getCurrentTextColor() == colors.muted
                        && background(content.getChildAt(0)) == colors.panel);
            });
            return matches.get();
        }, "settings palette becomes " + (dark ? "night" : "day"));
    }

    private static void retained(Instrumentation test, Activity activity, EditText query, EditText key) {
        main(test, () -> {
            require(!activity.isDestroyed(), "same settings Activity");
            require(activity.getWindow().getDecorView().findViewWithTag("search") == query, "same query control");
            require("Санкт".contentEquals(query.getText()), "search text retained");
            require(query.hasFocus() && query.getSelectionStart() == 1 && query.getSelectionEnd() == 3, "focus and selection retained");
            require("unsaved-theme-check-key".contentEquals(key.getText()), "unsaved key retained");
        });
    }

    private static void aboutColors(Instrumentation test, java.lang.reflect.Field field, Activity activity,
                                    Dialog about, View column, boolean dark) throws Exception {
        require(field.get(activity) == about && about.isShowing(), "same About dialog remains open");
        main(test, () -> {
            WindowTheme.Palette colors = new WindowTheme.Palette(dark);
            TextView version = column.findViewWithTag("about_version");
            TextView updated = column.findViewWithTag("about_updated");
            require(background(column) == colors.panel && version.getCurrentTextColor() == colors.ink
                    && updated.getCurrentTextColor() == colors.muted, "About background and primary/secondary text repaint");
        });
    }

    @SuppressWarnings("deprecation")
    private static void browser(Instrumentation test, CarPropertyManager manager, Context context, Activity activity) throws Exception {
        WebView web = activity.getWindow().getDecorView().findViewWithTag("browser");
        AtomicInteger requests = new AtomicInteger();
        AtomicReference<String> finished = new AtomicReference<>("");
        main(test, () -> {
            web.stopLoading();
            web.setWebViewClient(new WebViewClient() {
                @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                    if (request.isForMainFrame()) requests.incrementAndGet();
                    return new WebResourceResponse("text/html", "UTF-8",
                            new ByteArrayInputStream(PAGE.getBytes(StandardCharsets.UTF_8)));
                }
                @Override public void onPageFinished(WebView view, String url) { finished.set(url); }
            });
            web.loadUrl(ORIGIN + "first");
        });
        waitFor(() -> (ORIGIN + "first").equals(finished.get()), "first local fixture loaded");
        main(test, () -> web.loadUrl(ORIGIN + "second"));
        waitFor(() -> (ORIGIN + "second").equals(finished.get()), "second local fixture loaded");
        main(test, () -> web.scrollTo(0, 400));
        Thread.sleep(200);
        int[] state = new int[3];
        main(test, () -> {
            state[0] = web.getScrollY();
            state[1] = web.copyBackForwardList().getSize();
            state[2] = web.copyBackForwardList().getCurrentIndex();
        });
        require(state[0] > 0 && state[1] >= 2, "fixture has scroll and navigation history");
        String identity = javascript(test, web, "String(window.pageIdentity)");
        int loaded = requests.get();
        for (boolean dark : new boolean[]{false, true, false}) {
            setMode(manager, context, dark);
            waitFor(() -> {
                AtomicReference<Boolean> matches = new AtomicReference<>(false);
                main(test, () -> matches.set(web.getSettings().getForceDark()
                        == (dark ? WebSettings.FORCE_DARK_ON : WebSettings.FORCE_DARK_OFF)));
                return matches.get();
            }, "WebView force-dark switches with system mode");
            waitFor(() -> webPixels(test, web, dark), "rendered web page becomes " + (dark ? "dark" : "light"));
            main(test, () -> {
                require(!activity.isDestroyed() && activity.getWindow().getDecorView().findViewWithTag("browser") == web,
                        "same browser Activity and WebView");
                require((ORIGIN + "second").equals(web.getUrl()), "current URL retained");
                require(web.getScrollY() == state[0], "page scroll retained");
                require(web.copyBackForwardList().getSize() == state[1]
                        && web.copyBackForwardList().getCurrentIndex() == state[2], "navigation history retained");
            });
            require(identity.equals(javascript(test, web, "String(window.pageIdentity)")), "DOM not reloaded");
            require(requests.get() == loaded, "theme change makes no page request");
            screenshot(test, dark ? "theme-browser-night.png" : "theme-browser-day.png");
        }
        // Return to settings after it missed a visible theme change in the background.
        setMode(manager, context, true);
    }

    private static boolean webPixels(Instrumentation test, WebView web, boolean dark) {
        int[] point = new int[2];
        main(test, () -> {
            web.getLocationOnScreen(point);
            point[0] += web.getWidth() * 3 / 4;
            point[1] += web.getHeight() / 2;
        });
        Bitmap bitmap = test.getUiAutomation().takeScreenshot();
        if (bitmap == null) return false; // SurfaceFlinger may be between frames during a theme transition.
        try {
            require(point[0] >= 0 && point[0] < bitmap.getWidth() && point[1] >= 0 && point[1] < bitmap.getHeight(),
                    "WebView sample is inside the captured display");
            int color = bitmap.getPixel(point[0], point[1]);
            int brightness = (Color.red(color) + Color.green(color) + Color.blue(color)) / 3;
            return dark ? brightness < 100 : brightness > 200;
        } finally { bitmap.recycle(); }
    }

    private static String javascript(Instrumentation test, WebView web, String script) throws Exception {
        CompletableFuture<String> result = new CompletableFuture<>();
        main(test, () -> web.evaluateJavascript(script, result::complete));
        return result.get(5, TimeUnit.SECONDS);
    }

    private static void setMode(CarPropertyManager manager, Context context, boolean night) throws Exception {
        manager.setProperty(Integer.class, MODE, 0, night ? 1 : 0);
        waitFor(() -> ((context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES) == night, "OEM changes Android day/night mode");
    }

    private static int background(View view) {
        return ((GradientDrawable) view.getBackground()).getColor().getDefaultColor();
    }

    private static void screenshot(Instrumentation test, String name) throws Exception {
        Bitmap bitmap = null;
        long until = SystemClock.elapsedRealtime() + 12000;
        while (bitmap == null) {
            bitmap = test.getUiAutomation().takeScreenshot();
            if (bitmap == null) {
                require(SystemClock.elapsedRealtime() < until, "screen capture becomes available after transition");
                Thread.sleep(100);
            }
        }
        try (FileOutputStream out = new FileOutputStream(new File(test.getTargetContext().getExternalFilesDir(null), name))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        } finally { if (bitmap != null) bitmap.recycle(); }
    }

    private static void main(Instrumentation test, Runnable action) {
        AtomicReference<Throwable> error = new AtomicReference<>();
        test.runOnMainSync(() -> {
            try { action.run(); }
            catch (Throwable failure) { error.set(failure); }
        });
        if (error.get() != null) throw new AssertionError("UI check failed", error.get());
    }

    private interface Condition { boolean get() throws Exception; }

    private static void waitFor(Condition condition, String reason) throws Exception {
        long until = SystemClock.elapsedRealtime() + 12000;
        while (!condition.get()) {
            require(SystemClock.elapsedRealtime() < until, reason);
            Thread.sleep(100);
        }
    }

    private static void require(boolean value, String why) {
        if (!value) throw new AssertionError(why);
    }
}
