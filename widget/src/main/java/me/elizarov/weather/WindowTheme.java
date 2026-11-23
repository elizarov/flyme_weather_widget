package me.elizarov.weather;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;

/** Native windows follow system day/night; widget contrast may independently follow the wallpaper. */
final class WindowTheme {
    static final int ACCENT = 0xff45aea1;
    private static final String PALETTE_CHANGED = "action_aicy_color_change";
    private static final String WALLPAPER_COLOR = "wallpaper_recommend_color";

    static final class Palette {
        final boolean dark;
        final int ink, muted, panel, surface, selected, webBackground;

        Palette(boolean dark) {
            this.dark = dark;
            ink = dark ? 0xf2ffffff : 0xf2000000;
            muted = dark ? 0xb3ffffff : 0xb3000000;
            panel = dark ? 0xff2f343c : 0xffcdd7e2;
            surface = dark ? 0xff20252c : 0xffe3e9f0;
            selected = dark ? 0xff5b6370 : Color.WHITE;
            webBackground = dark ? 0xff20252c : Color.WHITE;
        }

        int style() {
            return dark ? R.style.WeatherSettingsDialog : R.style.WeatherSettingsDialogLight;
        }
    }

    static Palette current(Context context) {
        int night = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        boolean dark = night == Configuration.UI_MODE_NIGHT_YES
                || (night == Configuration.UI_MODE_NIGHT_UNDEFINED && WidgetRenderer.lightText(context));
        return new Palette(dark);
    }

    static GradientDrawable shape(Context context, int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius * context.getResources().getDisplayMetrics().density);
        return drawable;
    }

    static RippleDrawable action(Context context, Palette palette, boolean selectable) {
        StateListDrawable states = new StateListDrawable();
        if (selectable) states.addState(new int[]{android.R.attr.state_selected}, shape(context, palette.selected, 4));
        states.addState(new int[0], shape(context, palette.surface, 4));
        return new RippleDrawable(ColorStateList.valueOf(0x4445aea1), states, null);
    }

    /** Recolour existing controls without changing input, selection, focus, scroll or listeners. */
    static void apply(View view, Palette palette) {
        // Web content is themed by WebSettings, never by traversing WebView's internal views.
        if (view instanceof WebView) return;
        if (view instanceof TextView) {
            TextView text = (TextView) view;
            text.setTextColor(Boolean.TRUE.equals(view.getTag(R.id.theme_secondary)) ? palette.muted : palette.ink);
        }
        if (view instanceof EditText) {
            EditText edit = (EditText) view;
            edit.setHintTextColor(palette.muted);
            edit.setHighlightColor(0x6645aea1);
            background(edit, shape(view.getContext(), palette.surface, 4));
            if (edit.getTextCursorDrawable() != null) edit.getTextCursorDrawable().mutate().setTint(ACCENT);
        }
        if (view instanceof ImageView) ((ImageView) view).setColorFilter(palette.ink);
        Object actionTag = view.getTag(R.id.theme_action);
        if (actionTag instanceof Boolean || (view instanceof Button && !(view instanceof CompoundButton)))
            background(view, action(view.getContext(), palette, Boolean.TRUE.equals(actionTag)));
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) apply(group.getChildAt(i), palette);
        }
    }

    private static void background(View view, Drawable drawable) {
        int start = view.getPaddingStart(), top = view.getPaddingTop();
        int end = view.getPaddingEnd(), bottom = view.getPaddingBottom();
        view.setBackground(drawable);
        view.setPaddingRelative(start, top, end, bottom);
    }

    /** Observes OEM colour signals as well as standard Android configuration changes. */
    static final class Observer {
        private final Context context;
        private final Runnable changed;
        private boolean started;
        private final BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                if (started) changed.run();
            }
        };
        private final ContentObserver color = new ContentObserver(new Handler(Looper.getMainLooper())) {
            @Override public void onChange(boolean selfChange) {
                if (started) changed.run();
            }
        };

        Observer(Context context, Runnable changed) {
            this.context = context;
            this.changed = changed;
        }

        void start() {
            if (started) return;
            IntentFilter filter = new IntentFilter(Intent.ACTION_CONFIGURATION_CHANGED);
            filter.addAction(PALETTE_CHANGED);
            // Flyme sends its palette broadcast from another UID. No broadcast extras are trusted.
            if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            else context.registerReceiver(receiver, filter);
            context.getContentResolver().registerContentObserver(Settings.Global.getUriFor(WALLPAPER_COLOR), false, color);
            started = true;
            changed.run();
        }

        void stop() {
            if (!started) return;
            started = false;
            context.unregisterReceiver(receiver);
            context.getContentResolver().unregisterContentObserver(color);
        }
    }
}
