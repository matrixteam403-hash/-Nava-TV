package tv.nava.home;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.net.Uri;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.PathInterpolator;
import java.text.SimpleDateFormat;
import java.util.*;

public final class MainActivity extends Activity {
    private final List<App> apps = new ArrayList<>();
    private final java.util.Map<String, Drawable> iconCache = new java.util.HashMap<>();
    private final java.util.Map<String, String> labelCache = new java.util.HashMap<>();
    private final List<String> favorites = new ArrayList<>();
    private SharedPreferences prefs;
    private Home home;

    private static final class App {
        final String label, pkg;
        final Drawable icon;
        final Intent launch;
        final boolean system;
        App(String label, String pkg, Drawable icon, Intent launch, boolean system) {
            this.label = label;
            this.pkg = pkg;
            this.icon = icon;
            this.launch = launch;
            this.system = system;
        }
    }

    private static final int IMMERSIVE_UI =
            View.SYSTEM_UI_FLAG_FULLSCREEN
            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;

    private void applyImmersiveMode() {
        getWindow().getDecorView().setSystemUiVisibility(IMMERSIVE_UI);
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        // System bars can come back after a dialog/app switch; re-assert full screen.
        if (hasFocus) applyImmersiveMode();
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("nava", MODE_PRIVATE);
        for (String pkg : prefs.getString("favorites", "").split(",")) {
            if (!pkg.isEmpty() && !favorites.contains(pkg)) favorites.add(pkg);
        }
        home = new Home();
        setContentView(home);
        applyImmersiveMode();
    }

    @Override protected void onResume() {
        super.onResume();
        apps.clear();
        Set<String> seen = new HashSet<>();
        for (String category : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            Intent query = new Intent(Intent.ACTION_MAIN).addCategory(category);
            for (ResolveInfo info : getPackageManager().queryIntentActivities(query, 0)) {
                String pkg = info.activityInfo.packageName;
                if (pkg.equals(getPackageName()) || pkg.equals("com.gathin.tvhome") || !seen.add(pkg)) continue;
                Intent launch = new Intent(Intent.ACTION_MAIN).addCategory(category)
                        .setClassName(pkg, info.activityInfo.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                boolean system = (info.activityInfo.applicationInfo.flags
                        & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0;
                Drawable icon = iconCache.get(pkg);
                if (icon == null) {
                    icon = info.loadIcon(getPackageManager());
                    iconCache.put(pkg, icon);
                }
                String label = labelCache.get(pkg);
                if (label == null) {
                    CharSequence labelText = info.loadLabel(getPackageManager());
                    label = labelText == null ? pkg : labelText.toString();
                    labelCache.put(pkg, label);
                }
                apps.add(new App(label, pkg, icon, launch, system));
            }
        }
        iconCache.keySet().retainAll(seen);
        labelCache.keySet().retainAll(seen);
        sortApps();
        home.selected = home.clamp(home.selected, apps.size() - 1);
        home.manageSelected = home.clamp(home.manageSelected, Math.max(0, apps.size() - 1));
        home.storeSelected = home.clamp(home.storeSelected, Math.max(0, apps.size() - 1));
        home.updateAppScroll(false);
        home.lastInteraction = SystemClock.uptimeMillis();
        home.versionCache.clear();
        home.networkLabel = null;
        home.networkCheckedAt = 0;
        if (apps.isEmpty()) home.zone = 0;
    }

    @Override protected void onPause() {
        super.onPause();
        // Never launch a queued app from the background (Android blocks that silently).
        home.cancelLaunchHome();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        home.cancelLaunchHome();
        home.showScreen(0);
        home.zone = apps.isEmpty() ? 0 : 2;
        home.action = 0;
        home.row = 2;
        home.key = 0;
        home.result = 0;
        home.nav = 0;
        home.quick = 0;
        home.storeMarket = false;
        home.manageZone = 0;
        home.manageAction = 0;
        home.lastInteraction = SystemClock.uptimeMillis();
        home.invalidate();
    }

    private void sortApps() {
        List<String> preferred = Arrays.asList("com.netflix.ninja", "com.hulu.livingroomplus",
                "com.amazon.amazonvideo.livingroom", "com.disney.disneyplus", "com.wbd.stream",
                "com.peacocktv.peacockandroid", "com.cbs.ott", "com.apple.atve.androidtv.appletv",
                "com.google.android.youtube.tv");
        Map<String, Integer> rank = new HashMap<>();
        for (int i = 0; i < favorites.size(); i++) rank.put(favorites.get(i), i);
        for (int i = 0; i < preferred.size(); i++) rank.putIfAbsent(preferred.get(i), 100 + i);
        apps.sort(Comparator.comparingInt((App app) -> rank.getOrDefault(app.pkg, 200))
                .thenComparing(app -> app.label, String.CASE_INSENSITIVE_ORDER));
    }

            private boolean open(Intent intent) {
            try {
                startActivity(intent);
                return true;
            } catch (android.content.ActivityNotFoundException | SecurityException unavailable) {
                // A package-targeted intent fails when that app was removed: retry without the package.
                if (intent.getPackage() != null) {
                    try {
                        startActivity(new Intent(intent).setPackage(null));
                        return true;
                    } catch (Throwable stillUnavailable) { /* show the message below */ }
                }
                android.widget.Toast.makeText(this, "This action is unavailable on this TV", android.widget.Toast.LENGTH_SHORT).show();
                return false;
            }
        }

    private final class Home extends View {
        private static final float APP_PITCH = 117f;
        private static final int APP_SCROLL_DURATION_MS = 180;
        private static final int SCREEN_FADE_MS = 240;
        private static final int NOTICE_FADE_MS = 160;
        private static final int IDLE_TIMEOUT_MS = 180000;
        private float appScroll;
        private float appScrollTarget;
        private ValueAnimator appScrollAnimator;
        private final PathInterpolator focusEasing = new PathInterpolator(.2f, .8f, .25f, 1f);
        private final PathInterpolator fadeEasing = new PathInterpolator(.4f, 0f, .2f, 1f);
        private final RectF focusFrom = new RectF();
        private final RectF focusTarget = new RectF();
        private final RectF focusBounds = new RectF();
        private int focusGroup = -1;
        private long focusStarted;
        private final Paint paint = new Paint(3);
        private final Handler handler = new Handler(Looper.getMainLooper());
        private final Typeface regular = Typeface.create("sans-serif", Typeface.NORMAL);
        private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        private final Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);
        private final String[] tabs = {"Home", "Store", "Search", "Settings", "Apps"};
        private final String[] tiles = {"Wi-Fi", "Region", "Language", "Appearance", "Cursor",
                "Screensaver", "Playlist", "Sound", "About", "Power"};
        private final Typeface light = Typeface.create("sans-serif-light", Typeface.NORMAL);
        private final ConnectivityManager connectivity = getSystemService(ConnectivityManager.class);
        private final String[][] keyboards = {
                {"1234567890", "qwertyuiop", "asdfghjkl@", "zxcvbnm-_.", " "},
                {"1234567890", "йцукенгшщз", "фывапролдж", "ячсмитьбю.", " "},
                {"1234567890", "!?@#$%&*+=", "()[]{}<>:/", "ёхъэ;,-_.'", " "},
                {"1234567890", "ضصثقفغعهخح", "شسیبلاتنمک", "ظطزرذدپوژ", "گچیآأئءؤ "}
        };
        private final String[] keyboardNames = {"EN", "RU", "SYM", "FA"};
        private final java.util.Map<String, String> versionCache = new java.util.HashMap<>();
        private int manageSelected, manageAction, manageZone;
        private boolean persianDate = prefs.getBoolean("persianDate", true);
        private long lastInteraction = SystemClock.uptimeMillis();
        private final String[] actionNames = {"Open", "Clear cache", "Clear all data", "Force stop", "Uninstall"};
        private final int[] keyboardActionWidths = {79,79,79,126,79,105};
        private int keyboardMode;
        private final AudioManager audio = getSystemService(AudioManager.class);
        private static final int VOLUME_POLL_MS = 100;
        private static final int VOLUME_MOTION_MS = 140;
        private int volumePercent;
        private float volumeFrom;
        private long volumeChangedAt;
        private final Runnable volumePoll = this::pollVolume;

        private int readVolumePercent() {
            if (audio == null) return 0;
            int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            if (max == 0 || audio.isStreamMute(AudioManager.STREAM_MUSIC)) return 0;
            return Math.round(100f * audio.getStreamVolume(AudioManager.STREAM_MUSIC) / max);
        }

        private float displayedVolume() {
            float blend = progress(volumeChangedAt, VOLUME_MOTION_MS);
            return volumeFrom + (volumePercent - volumeFrom) * blend;
        }

        private void updateVolume() {
            int next = readVolumePercent();
            if (next == volumePercent) return;
            volumeFrom = displayedVolume();
            volumePercent = next;
            volumeChangedAt = SystemClock.uptimeMillis();
            invalidate();
        }

        private void pollVolume() {
            if (screen != 2 || !isAttachedToWindow() || getWindowVisibility() != VISIBLE) return;
            updateVolume();
            handler.postDelayed(volumePoll,VOLUME_POLL_MS);
        }

        private void watchVolume() {
            handler.removeCallbacks(volumePoll);
            if (screen != 2 || !isAttachedToWindow() || getWindowVisibility() != VISIBLE) return;
            volumeFrom = volumePercent = readVolumePercent();
            volumeChangedAt = 0;
            handler.postDelayed(volumePoll,VOLUME_POLL_MS);
        }

        private final Runnable tick = this::refreshClock;

        private static final String VERSION_NAME = "1.5.0";

        private void refreshClock() {
            if (screen == 0 && SystemClock.uptimeMillis() - lastInteraction > IDLE_TIMEOUT_MS) {
                clockReturnScreen = 0;
                showScreen(4);
            } else {
                invalidate();
            }
            handler.postDelayed(tick, 15000);
        }
        private boolean dark = prefs.getBoolean("dark", false);
        private boolean caps;
        private int regionIndex = Math.min(2, Math.max(0, prefs.getInt("region", 0)));
        private final String[] regions = {"United States", "United Arab Emirates", "United Kingdom"};
        private String playlist = prefs.getString("playlist", "");
        private int selected, zone = 2, nav, action, screen, quick, row = 2, key, result;
        private String query = "";
        private Canvas canvas;
        private final Bitmap[] backdrops = new Bitmap[2];
        private final float[] paletteFrom = new float[2];
        private final float[] palette = new float[2];
        private int paletteTarget = -1;
        private long paletteStarted;
        private App heroApp, outgoingHero;
        private long heroStarted, screenStarted, noticeUntil;
        private int screenFrom = 0;
        private final long[] pressStarted = new long[2];
        private App pressApp;
        private static final int APPEARANCE_DURATION_MS = 240;
        private Bitmap previousAppearance;
        private long appearanceStarted;
        private String notice = "";
        private long noticeStarted;
        private int storeSelected;
        private boolean storeMarket;
        private int clockReturnScreen;
        private RenderNode blurred;
        private int blurKey = -1;
        private float scale;

        Home() {
            super(MainActivity.this);
            setFocusableInTouchMode(true);
            requestFocus();
            setContentDescription("Nava TV launcher");
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            handler.removeCallbacks(tick);
            handler.post(tick);
            watchVolume();
            if (!hasFocus()) requestFocus();
        }

        @Override protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            // Stop the 15s tick chain while another app covers the launcher, then restart it.
            handler.removeCallbacks(tick);
            if (visibility == VISIBLE) handler.post(tick);
            watchVolume();
        }

        @Override protected void onDetachedFromWindow() {
            handler.removeCallbacks(tick);
            handler.removeCallbacks(volumePoll);
            handler.removeCallbacks(launchTask);
            pressApp = null;
            launchIntent = null;
            updateAppScroll(false);
            super.onDetachedFromWindow();
        }

        private int color(String hex) { return Color.parseColor(hex); }
        private int fg() { return color(dark ? "#F1F1FC" : "#1D202D"); }
        private int secondary() { return color(dark ? "#BCBED9" : "#53576D"); }
        private int accent() { return color(dark ? "#AFB9FF" : "#444EC3"); }
        // Filled accent (buttons/badges) needs a deeper tone than the ring accent in dark mode.
        private int accentSolid() { return color(dark ? "#5B63CC" : "#444EC3"); }
        // One shared sheet colour for Store, Apps and Quick Settings so every page matches.
        private int surface() { return color(dark ? "#F5282843" : "#F6ECE6F3"); }
        private int chip() { return color(dark ? "#7034354E" : "#8CFFFFFF"); }
        private int chipEdge() { return color(dark ? "#3A6E79A6" : "#B8FFFFFF"); }
        private int hairline() { return color(dark ? "#40FFFFFF" : "#D2FFFFFF"); }
        private int tint(int base, int alpha) {
            return Color.argb(alpha, Color.red(base), Color.green(base), Color.blue(base));
        }

        private void rect(float x, float y, float w, float h, float r, int c) {
            paint.setShader(null);
            paint.setAlpha(255);
            paint.setColor(c);
            canvas.drawRoundRect(x, y, x+w, y+h, r, r, paint);
        }

        /** Like rect(), but keeps the shader already set on the paint (gradients), then clears it. */
        private void rectShader(float x, float y, float w, float h, float r, int fallback) {
            paint.setStyle(Paint.Style.FILL);
            paint.setAlpha(255);
            paint.setColor(fallback);
            canvas.drawRoundRect(x, y, x+w, y+h, r, r, paint);
            paint.setShader(null);
        }

        private void outline(float x, float y, float w, float h, float r, int c, float width) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(width);
            rect(x, y, w, h, r, c);
            paint.setStyle(Paint.Style.FILL);
        }

        private void text(String s, float x, float y, float size, int c, Typeface face) {
            paint.setShader(null);
            paint.setAlpha(255);
            paint.setStyle(Paint.Style.FILL);
            paint.setTypeface(face);
            paint.setTextSize(size);
            paint.setColor(c);
            canvas.drawText(s, x, y, paint);
        }

        private void center(String s, float x, float y, float size, int c, Typeface face) {
            paint.setTypeface(face);
            paint.setTextSize(size);
            text(s, x - paint.measureText(s)/2, y, size, c, face);
        }

        private void right(String s, float xRight, float y, float size, int c, Typeface face) {
            paint.setTypeface(face);
            paint.setTextSize(size);
            text(s, xRight - paint.measureText(s), y, size, c, face);
        }

        /** Draws at maxSize, shrinking only when the string is wider than maxWidth. */
        private void fitted(String s, float x, float y, float maxSize, float maxWidth, int c, Typeface face) {
            paint.setTypeface(face);
            paint.setTextSize(maxSize);
            float width = paint.measureText(s);
            float size = width > maxWidth && width > 0 ? Math.max(18f, maxSize * maxWidth / width) : maxSize;
            text(s, x, y, size, c, face);
        }

        private void focus(float x, float y, float w, float h, float r) {
            outline(x - 2, y - 2, w + 4, h + 4, r + 2, accent(), 1.8f);
            outline(x, y, w, h, r, color("#BFFFFFFF"), 1);
        }

        private RectF movingFocus(int group, float x, float y, float w, float h) {
            long now = SystemClock.uptimeMillis();
            float fraction = Math.min(1f, (now - focusStarted) / (float) APP_SCROLL_DURATION_MS);
            float eased = focusEasing.getInterpolation(fraction);
            if (fraction == 1f) focusBounds.set(focusTarget);
            else focusBounds.set(
                    focusFrom.left + (focusTarget.left - focusFrom.left) * eased,
                    focusFrom.top + (focusTarget.top - focusFrom.top) * eased,
                    focusFrom.right + (focusTarget.right - focusFrom.right) * eased,
                    focusFrom.bottom + (focusTarget.bottom - focusFrom.bottom) * eased);
            if (group != focusGroup || !ValueAnimator.areAnimatorsEnabled()) {
                focusGroup = group;
                focusBounds.set(x, y, x+w, y+h);
                focusFrom.set(focusBounds);
                focusTarget.set(focusBounds);
            } else if (focusTarget.left != x || focusTarget.top != y
                    || focusTarget.right != x+w || focusTarget.bottom != y+h) {
                focusFrom.set(focusBounds);
                focusTarget.set(x, y, x+w, y+h);
                focusStarted = now;
            }
            if (!focusBounds.equals(focusTarget)) postInvalidateOnAnimation();
            return focusBounds;
        }

        private void drawMovingFocus(int group, float x, float y, float w, float h, float radius) {
            RectF bounds = movingFocus(group, x, y, w, h);
            focus(bounds.left, bounds.top, bounds.width(), bounds.height(), radius);
        }

        private App current() {
            if (apps.isEmpty()) return null;
            return apps.get(Math.max(0, Math.min(selected, apps.size()-1)));
        }
        private String jalali() {
            Calendar c = Calendar.getInstance();
            int gy = c.get(Calendar.YEAR), gm = c.get(Calendar.MONTH) + 1, gd = c.get(Calendar.DAY_OF_MONTH);
            int[] gdm = {0,31,59,90,120,151,181,212,243,273,304,334};
            int gy2 = gm > 2 ? gy + 1 : gy;
            int days = 355666 + 365*gy + (gy2+3)/4 - (gy2+99)/100 + (gy2+399)/400 + gd + gdm[gm-1];
            int jy = -1595 + 33*(days/12053); days %= 12053;
            jy += 4*(days/1461); days %= 1461;
            if (days > 365) { jy += (days-1)/365; days = (days-1)%365; }
            int jm, jd;
            if (days < 186) { jm = 1 + days/31; jd = 1 + days%31; }
            else { jm = 7 + (days-186)/30; jd = 1 + (days-186)%30; }
            String[] names = {"", "Farvardin", "Ordibehesht", "Khordad", "Tir", "Mordad", "Shahrivar",
                    "Mehr", "Aban", "Azar", "Dey", "Bahman", "Esfand"};
            return names[jm] + " " + jd + ", " + jy;
        }

        private long jalaliCheckedAt = -1;
        private String jalaliLabel = "";

        // A UTC-day bucket would keep yesterday's date for hours in +03:30 and similar zones;
        // a short TTL is timezone-proof and still costs one Calendar per minute, not per frame.
        private String dateLine(String millisPattern) {
            if (!persianDate) return clock(millisPattern);
            long now = System.currentTimeMillis();
            if (jalaliLabel.isEmpty() || now < jalaliCheckedAt || now - jalaliCheckedAt > 60000L) {
                jalaliLabel = jalali();
                jalaliCheckedAt = now;
            }
            return jalaliLabel;
        }

        private String todayLabel(String millisPattern) {
            return "•  " + dateLine(millisPattern);
        }

        // Formatting on every frame allocates; one cached string per pattern and minute is enough.
        private final java.util.Map<String, String> clockCache = new java.util.HashMap<>();
        private long clockMinute = -1;

        private String clock(String pattern) {
            long minute = System.currentTimeMillis() / 60000L;
            if (minute != clockMinute) {
                clockMinute = minute;
                clockCache.clear();
            }
            String cached = clockCache.get(pattern);
            if (cached != null) return cached;
            String value = new SimpleDateFormat(pattern, Locale.US).format(new Date());
            clockCache.put(pattern, value);
            return value;
        }

        @Override protected void onDraw(Canvas target) {
            canvas = target;
            scale = Math.min(getWidth()/1100f, getHeight()/619f);
            target.drawColor(color(dark ? "#17182A" : "#E7E4F5"));
            target.save();
            target.translate((getWidth()-1100*scale)/2, (getHeight()-619*scale)/2);
            target.scale(scale, scale);
            target.clipRect(0, 0, 1100, 619);
            boolean leaving = screenFrom != screen && screenFrom != 0;
            boolean fadingOut = leaving && ValueAnimator.areAnimatorsEnabled()
                    && SystemClock.uptimeMillis() - screenStarted < SCREEN_FADE_MS;
            // 1) backdrop: search blurs the home beneath it, every other screen gets the plain home.
            //    While search fades out the blur must stay, otherwise the wallpaper pops back sharp.
            boolean blurredBase = screen == 1 || (fadingOut && screenFrom == 1);
            if (blurredBase && android.os.Build.VERSION.SDK_INT >= 31 && canvas.isHardwareAccelerated()) {
                int frameKey = Objects.hash(selected, dark, favorites, regionIndex, apps.size());
                if (blurred == null || blurKey != frameKey) {
                    blurred = new RenderNode("Search backdrop");
                    blurred.setPosition(0, 0, 1100, 619);
                    canvas = blurred.beginRecording();
                    drawHome();
                    blurred.endRecording();
                    blurred.setRenderEffect(RenderEffect.createBlurEffect(12, 12, Shader.TileMode.CLAMP));
                    canvas = target;
                    blurKey = frameKey;
                }
                canvas.drawRenderNode(blurred);
            } else {
                // Always draw home underneath: the idle clock crossfades over it instead of
                // appearing out of a flat window colour.
                drawHome();
            }

            // 2) outgoing screen fades out under the incoming one (matched durations = true crossfade)
            if (fadingOut) {
                float exit = 1 - progress(screenStarted, SCREEN_FADE_MS, fadeEasing);
                if (exit > .002f) {
                    int exitAlpha = Math.round(255 * exit);
                    if (screenFrom == 1) {
                        rect(0,0,1100,619,0,Color.argb(Math.round(102 * exit), dark ? 13 : 68,
                                dark ? 16 : 83, dark ? 39 : 103));
                        canvas.saveLayerAlpha(0, 0, 1100, 619, exitAlpha);
                        canvas.save(); canvas.translate(0, -10 * (1 - exit)); drawSearch(); canvas.restore();
                        canvas.restore();
                    } else if (screenFrom == 2) {
                        canvas.saveLayerAlpha(0, 0, 1100, 619, exitAlpha);
                        canvas.save(); canvas.translate(344 * (1 - exit), 0); drawSettings(); canvas.restore();
                        canvas.restore();
                    } else if (screenFrom == 3) {
                        canvas.saveLayerAlpha(0, 0, 1100, 619, exitAlpha);
                        canvas.save(); canvas.translate(34 * (1 - exit), 0); drawStore(); canvas.restore();
                        canvas.restore();
                    } else if (screenFrom == 5) {
                        canvas.saveLayerAlpha(0, 0, 1100, 619, exitAlpha);
                        canvas.save(); canvas.translate(34 * (1 - exit), 0); drawManage(); canvas.restore();
                        canvas.restore();
                    } else if (screenFrom == 4) {
                        canvas.saveLayerAlpha(0, 0, 1100, 619, exitAlpha);
                        canvas.save(); canvas.translate(0, -16 * (1 - exit)); drawIdleClock(); canvas.restore();
                        canvas.restore();
                    }
                }
            }

            // 3) incoming screen slides and fades in
            float entrance = progress(screenStarted, SCREEN_FADE_MS, fadeEasing);
            int enterAlpha = Math.round(255 * Math.min(1f, entrance));
            if (screen == 1) {
                rect(0,0,1100,619,0,Color.argb(Math.round(102 * entrance), dark ? 13 : 68,
                        dark ? 16 : 83, dark ? 39 : 103));
                canvas.saveLayerAlpha(0, 0, 1100, 619, enterAlpha);
                canvas.save(); canvas.translate(0, 13 * (1 - entrance)); drawSearch(); canvas.restore();
                canvas.restore();
            }
            if (screen == 2) {
                canvas.saveLayerAlpha(0, 0, 1100, 619, enterAlpha);
                canvas.save(); canvas.translate(344 * (1 - entrance), 0); drawSettings(); canvas.restore();
                canvas.restore();
            }
            if (screen == 3) {
                canvas.saveLayerAlpha(0, 0, 1100, 619, enterAlpha);
                canvas.save(); canvas.translate(34 * (1 - entrance), 0); drawStore(); canvas.restore();
                canvas.restore();
            }
            if (screen == 4) {
                canvas.saveLayerAlpha(0, 0, 1100, 619, enterAlpha);
                canvas.save(); canvas.translate(0, 16 * (1 - entrance)); drawIdleClock(); canvas.restore();
                canvas.restore();
            }
            if (screen == 5) {
                canvas.saveLayerAlpha(0, 0, 1100, 619, enterAlpha);
                canvas.save(); canvas.translate(34 * (1 - entrance), 0); drawManage(); canvas.restore();
                canvas.restore();
            }
            drawLaunchPulse();
            drawAppearanceTransition();
            target.restore();
        }

        private void drawAppearanceTransition() {
            if (previousAppearance == null) return;
            if (!ValueAnimator.areAnimatorsEnabled()) {
                previousAppearance = null;
                return;
            }
            float remaining = 1 - progress(appearanceStarted, APPEARANCE_DURATION_MS, fadeEasing);
            if (remaining <= .002f) {
                previousAppearance = null;
                return;
            }
            paint.setShader(null);
            paint.setColor(Color.WHITE);
            paint.setAlpha(Math.round(255 * remaining));
            canvas.drawBitmap(previousAppearance, 0, 0, paint);
            paint.setAlpha(255);
        }

        private void toggleAppearance() {
            if (ValueAnimator.areAnimatorsEnabled() && canvas != null) {
                Bitmap snapshot = Bitmap.createBitmap(1100, 619, Bitmap.Config.ARGB_8888);
                Canvas savedCanvas = canvas;
                try {
                    canvas = new Canvas(snapshot);
                    drawHome();
                    drawSettings();
                } finally {
                    canvas = savedCanvas;
                }
                previousAppearance = snapshot;
                appearanceStarted = SystemClock.uptimeMillis();
            }
            dark = !dark;
            prefs.edit().putBoolean("dark",dark).apply();
            int next = dark ? 1 : 0;
            Arrays.fill(palette, 0);
            palette[next] = 1;
            System.arraycopy(palette, 0, paletteFrom, 0, palette.length);
            paletteTarget = next;
            paletteStarted = 0;
        }

        private float progress(long started, int duration) {
            return progress(started, duration, focusEasing);
        }

        private float progress(long started, int duration, android.view.animation.Interpolator easing) {
            if (!ValueAnimator.areAnimatorsEnabled()) return 1;
            float elapsed = Math.min(1f, (SystemClock.uptimeMillis() - started) / (float) duration);
            if (elapsed < 1) postInvalidateOnAnimation();
            return easing.getInterpolation(elapsed);
        }

        private void showScreen(int next) {
            screenFrom = screen;
            screen = next;
            previousAppearance = null;
            screenStarted = SystemClock.uptimeMillis();
            watchVolume();
            focusGroup = -1;
            invalidate();
        }

        private void background() {
            int next = dark || screen == 4 ? 1 : 0;
            if (paletteTarget == -1) palette[next] = 1;
            if (next != paletteTarget) {
                System.arraycopy(palette, 0, paletteFrom, 0, palette.length);
                paletteTarget = next;
                paletteStarted = SystemClock.uptimeMillis();
            }
            float blend = progress(paletteStarted, 280);
            float total = 0;
            for (int i = 0; i < palette.length; i++) {
                float weight = paletteFrom[i] * (1 - blend) + (i == paletteTarget ? blend : 0);
                palette[i] = weight;
                if (weight <= 0) continue;
                total += weight;
                Bitmap image = backdrop(i);
                paint.setShader(null);
                paint.setColor(Color.WHITE);
                paint.setAlpha(Math.round(255 * weight / total));
                canvas.drawBitmap(image, null, new Rect(0,0,1100,619), paint);
            }
            paint.setAlpha(255);
        }

        private Bitmap backdrop(int key) {
            Bitmap backdrop = backdrops[key];
            if (backdrop != null) return backdrop;
            if (key == 0) {
                try (java.io.InputStream image = getAssets().open("background.png")) {
                    backdrop = BitmapFactory.decodeStream(image);
                    if (backdrop != null) {
                        backdrops[key] = backdrop;
                        return backdrop;
                    }
                } catch (java.io.IOException unavailable) {
                    android.util.Log.w("NavaTV", "Could not load wallpaper", unavailable);
                }
            }
            boolean night = key == 1;
            Canvas target = canvas;
            backdrop = Bitmap.createBitmap(1100, 619, Bitmap.Config.ARGB_8888);
            canvas = new Canvas(backdrop);
            backdrops[key] = backdrop;
            paint.setShader(new LinearGradient(0, 580, 1100, 25,
                    night ? new int[]{color("#363D70"), color("#292543"), color("#603C5E")}
                         : new int[]{color("#D9E3F9"), color("#E3D9EF"), color("#F1D897")},
                    null, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, 1100, 619, paint);
            paint.setShader(new RadialGradient(965, 584, 545,
                    night ? color("#445B3D6C") : color("#E6FFF0D9"), Color.TRANSPARENT, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, 1100, 619, paint);
            paint.setShader(null);
            Path silk = new Path();
            silk.moveTo(-10, 370);
            silk.cubicTo(300, 335, 470, 508, 1120, 366);
            silk.lineTo(1120, 520);
            silk.cubicTo(780, 548, 360, 437, -10, 472);
            silk.close();
            paint.setColor(color(night ? "#205A80DE" : "#35FFFFFF"));
            canvas.drawPath(silk, paint);
            curve(-12, 370, 265, 335, 540, 502, 1120, 366, night);
            curve(-10, 472, 382, 414, 624, 470, 1120, 250, night);
            curve(370, 209, 680, -155, 686, 230, 1110, 178, night);
            curve(600, 530, 764, 309, 796, 201, 1124, 253, night);
            canvas = target;
            return backdrop;
        }

        private void curve(float x, float y, float a, float b, float c, float d, float endX, float endY, boolean night) {
            Path line = new Path();
            line.moveTo(x,y);
            line.cubicTo(a,b,c,d,endX,endY);
            paint.setColor(color(night ? "#467D8BC9" : "#ACFFFFFF"));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2);
            canvas.drawPath(line, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        private void drawNavigation() {
            paint.setShader(new LinearGradient(337,26,763,62,
                    color(dark ? "#B22A2C4B" : "#76FFFFFF"),
                    color(dark ? "#93232541" : "#47FFFFFF"),Shader.TileMode.CLAMP));
            rectShader(337,26,426,36,18,Color.WHITE);
            outline(337,26,426,36,18,color(dark ? "#557F8BC5" : "#B0FFFFFF"),1);
            if (zone==0 && screen==0) {
                RectF active = movingFocus(0,341 + nav*84,30,80,28);
                rect(active.left,active.top,active.width(),active.height(),14,
                        color(dark ? "#74606B9C" : "#AFFAFAFF"));
                outline(active.left,active.top,active.width(),active.height(),14,
                        color(dark ? "#667C8ACB" : "#B4FFFFFF"),1);
            } else {
                rect(341,30,80,28,14,color(dark ? "#74606B9C" : "#AFFAFAFF"));
            }
            for (int i=0; i<tabs.length; i++) {
                float midpoint = 381+i*84;
                int ink = i==(zone==0 && screen==0 ? nav : 0) ? fg() : secondary();
                paint.setTypeface(medium);
                paint.setTextSize(12);
                float labelX = midpoint - (paint.measureText(tabs[i])+16)/2 + 16;
                drawNavIcon(i,labelX-16,39,ink);
                text(tabs[i],labelX,48,12,ink,medium);
            }
        }

        private void drawNavIcon(int tab, float x, float y, int color) {
            canvas.save();
            canvas.translate(x,y);
            paint.setColor(color);
            paint.setStrokeWidth(1.05f);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStyle(Paint.Style.STROKE);
            if (tab==0) {
                Path house = new Path();
                house.moveTo(0.7f,5); house.lineTo(5.5f,0.8f); house.lineTo(10.3f,5);
                house.lineTo(10.3f,9.6f); house.lineTo(7,9.6f); house.lineTo(7,6.5f);
                house.lineTo(4,6.5f); house.lineTo(4,9.6f); house.lineTo(.7f,9.6f);
                house.close();
                canvas.drawPath(house,paint);
            } else if (tab==1) {
                canvas.drawRoundRect(1.8f,3.4f,9.2f,9.6f,1,1,paint);
                canvas.drawArc(3.7f,.8f,7.3f,6.4f,180,180,false,paint);
                canvas.drawLine(5.5f,5.2f,5.5f,7.4f,paint);
                canvas.drawLine(4.4f,6.3f,6.6f,6.3f,paint);
            } else if (tab==2) {
                canvas.drawCircle(4.6f,4.5f,3.5f,paint);
                canvas.drawLine(7.2f,7.1f,10.1f,10,paint);
            } else if (tab==4) {
                canvas.drawRect(1,1,4.6f,4.6f,paint);
                canvas.drawRect(6.4f,1,10,4.6f,paint);
                canvas.drawRect(1,6.4f,4.6f,10,paint);
                canvas.drawRect(6.4f,6.4f,10,10,paint);
            } else {
                canvas.drawLine(.9f,3,10.1f,3,paint);
                canvas.drawLine(.9f,7.8f,10.1f,7.8f,paint);
                canvas.drawLine(6.6f,1.6f,6.6f,4.4f,paint);
                canvas.drawLine(4,6.4f,4,9.2f,paint);
            }
            paint.setStyle(Paint.Style.FILL);
            canvas.restore();
        }

        private void drawHome() {
            background();
            String time = clock("HH:mm");
            paint.setTypeface(medium);
            paint.setTextSize(14);
            float timeLeft = 1032 - paint.measureText(time);
            text(time, timeLeft, 48, 14, fg(), medium);
            right(todayLabel("EEE, MMM d"), timeLeft - 12, 48, 11, secondary(), medium);
            drawNavigation();
            App app = current();
            if (app != null) {
                if (heroApp == null || !heroApp.pkg.equals(app.pkg)) {
                    outgoingHero = heroApp;
                    heroStarted = SystemClock.uptimeMillis();
                }
                heroApp = app;
                float reveal = outgoingHero == null ? 1 : progress(heroStarted, 220);
                if (reveal < 1) drawHero(outgoingHero, 1-reveal, -7*reveal);
                drawHero(app, reveal, 9*(1-reveal));
                button("Open", 69, 286, 87, 37, true, zone==1 && action==0);
                button(favorites.contains(app.pkg) ? "★  Remove favorite" : "☆  Add to favorites",
                        166, 286, 151, 37, false, zone==1 && action==1);

            }
            text("Apps", 69, 384, 16, fg(), bold);
            text(regions[regionIndex], 115, 384, 11, secondary(), regular);
            canvas.save();
            canvas.clipRect(0, 389, 1100, 536);
            RectF appFocus = zone==2 && screen==0 && !apps.isEmpty()
                    ? movingFocus(2, 64 + selected*APP_PITCH, 394, 108, 108) : null;
            int first = Math.max(0, (int) (appScroll / APP_PITCH) - 1);
            for (int i = first; i < Math.min(apps.size(), first + 11); i++) {
                float x = 69 + i * APP_PITCH - appScroll;
                float distance = appFocus == null ? APP_PITCH : Math.abs(64 + i*APP_PITCH - appFocus.left);
                float emphasis = Math.max(0, 1 - distance / APP_PITCH);
                float size = 98 + 10 * emphasis;
                float inset = (98-size)/2f;
                drawIcon(apps.get(i), x+inset, 399+inset, size, 25 + 4*emphasis);
                center(shorten(apps.get(i).label, 15), x+49, 518, 12, fg(), medium);
            }
            if (appFocus != null) {
                outline(appFocus.left-appScroll, appFocus.top, appFocus.width(), appFocus.height(),
                        29, accent(), 1.5f);
            }
            canvas.restore();
            long noticeLeft = noticeUntil - SystemClock.uptimeMillis();
            if (noticeLeft > 0 && screen == 0) {
                float appear = progress(noticeStarted, NOTICE_FADE_MS);
                float disappear = Math.min(1f, noticeLeft / 300f);
                int noticeAlpha = Math.round(255 * Math.min(appear, disappear));
                float lift = 4 * (1 - appear);
                paint.setTypeface(medium);
                paint.setTextSize(12);
                float width = paint.measureText(notice) + 42;
                canvas.saveLayerAlpha(0, 52, 1100, 118, noticeAlpha);
                rect(550-width/2, 72 - lift, width, 28, 14, color(dark ? "#EA222540" : "#EEFFFFFF"));
                center(notice, 550, 90 - lift, 12, fg(), medium);
                canvas.restore();
                postInvalidateOnAnimation();
            }
        }

        private void drawHero(App app, float opacity, float offset) {
            if (opacity <= 0) return;
            canvas.save();
            if (opacity < 1) canvas.saveLayerAlpha(38, 66, 1050, 357, Math.round(255*opacity));
            canvas.translate(0, offset);
            text(category(app), 69, 140, 11, accent(), bold);
            fitted(shorten(app.label, 31), 66, 188, 46, 676, fg(), bold);
            text(regions[regionIndex] + "  •  TV app", 69, 216, 12, secondary(), regular);
            text(description(app), 69, 242, 13, secondary(), regular);
            drawIcon(app, 774, 98, 218, 58);
            if (opacity < 1) canvas.restore();
            canvas.restore();
        }

        private void drawStore() {
            rect(0,0,1100,619,0,surface());
            text("Store",69,68,31,fg(),bold);
            text(apps.size() + (apps.size()==1 ? " installed app" : " installed apps"),166,68,13,secondary(),regular);
            text("Back to Home",956,66,13,secondary(),medium);
            if (apps.isEmpty()) {
                text("No apps installed yet",69,320,16,secondary(),regular);
                return;
            }
            App app = apps.get(Math.min(storeSelected, apps.size()-1));
            drawIcon(app,69,101,123,31);
            text(category(app),218,130,11,accent(),bold);
            fitted(shorten(app.label, 36),216,169,36,830,fg(),bold);
            text(description(app),218,195,13,secondary(),regular);
            text("Press OK to open",218,220,12,accent(),medium);
            text("Apps",69,269,16,fg(),bold);
            int pageStart = (storeSelected / 18) * 18;
            for (int i = pageStart; i < Math.min(apps.size(), pageStart+18); i++) {
                int position = i-pageStart;
                int x = 69 + (position%9)*110;
                int y = 284 + (position/9)*130;
                drawIcon(apps.get(i), x, y, 90, 23);
                center(shorten(apps.get(i).label,13),x+45,y+108,11,fg(),medium);
            }
            int position = storeSelected-pageStart;
            if (!storeMarket) drawMovingFocus(6,69 + (position%9)*110,284 + (position/9)*130,90,90,23);
            rect(69,554,138,34,17,chip());
            outline(69,554,138,34,17,chipEdge(),1);
            center("Google Play",138,576,12,fg(),medium);
            if (storeMarket) drawMovingFocus(6,69,554,138,34,17);
        }

        private void drawIdleClock() {
            background();
            text(clock("HH:mm"), 78, 500, 112, Color.WHITE, regular);
            text(dateLine("EEEE, MMMM d"), 84, 548, 21, color("#CFD2EB"), medium);
        }

        private String category(App app) {
            String pkg = app.pkg;
            if (pkg.contains("netflix") || pkg.contains("youtube") || pkg.contains("stremio")
                    || pkg.contains("amazonvideo") || pkg.contains("disney") || pkg.contains("osn")) return "MOVIES & TV";
            return "APPS";
        }

        private String description(App app) {
            if (app.pkg.contains("netflix")) return "Series, films and documentaries you can watch anytime.";
            if (app.pkg.contains("disney")) return "Disney, Pixar, Marvel, Star Wars and National Geographic.";
            if (app.pkg.contains("amazonvideo")) return "Movies, series and Amazon Originals.";
            if (app.pkg.contains("youtube")) return "Videos, music and live streams.";
            return "Open " + app.label + " on your TV.";
        }

        private String shorten(String s, int max) {
            if (s.length() <= max) return s;
            int end = max - 1;
            // Never split a surrogate pair (emoji in an app label would render as garbage).
            if (end > 0 && Character.isHighSurrogate(s.charAt(end - 1))) end--;
            return s.substring(0, Math.max(0, end)) + "…";
        }

        private void drawIcon(App app, float x, float y, float size, float radius) {
            paint.setShadowLayer(size/10f, 0, size/15f, 0x40000000);
            rect(x,y,size,size,radius,color(dark ? "#252744" : "#F6F5FC"));
            paint.clearShadowLayer();
            canvas.save();
            Path clip = new Path();
            clip.addRoundRect(x,y,x+size,y+size,radius,radius,Path.Direction.CW);
            canvas.clipPath(clip);
            if (app.pkg.equals("com.netflix.ninja")) {
                rect(x,y,size,size,radius,color("#141419"));
                center("N", x+size/2f, y+size*.78f, size*.78f, color("#E50914"), bold);
            } else if (app.pkg.equals("com.google.android.youtube.tv")) {
                rect(x,y,size,size,radius,Color.WHITE);
                rect(x+size*.14f,y+size*.25f,size*.72f,size*.5f,size*.14f,color("#FF0033"));
                Path play = new Path();
                play.moveTo(x+size*.43f,y+size*.36f);
                play.lineTo(x+size*.43f,y+size*.64f);
                play.lineTo(x+size*.65f,y+size*.5f);
                play.close();
                paint.setColor(Color.WHITE);
                canvas.drawPath(play,paint);
            } else {
                app.icon.setBounds((int)(x+size*.1f),(int)(y+size*.1f),
                        (int)(x+size*.9f),(int)(y+size*.9f));
                app.icon.draw(canvas);
            }
            canvas.restore();
        }

        private void button(String label, float x, float y, float w, float h, boolean primary, boolean active) {
            rect(x,y,w,h,h/2, primary ? fg() : chip());
            if (!primary) outline(x,y,w,h,h/2,chipEdge(),1);
            center(label,x+w/2,y+h/2+4,12,primary ? (dark ? color("#202134") : Color.WHITE) : fg(),bold);
            if (active && screen==0) drawMovingFocus(1,x,y,w,h,h/2);
        }

        // Only real label matches: the old filler showed unrelated movie apps under a query
        // that matched one app, so "net" listed Disney+ as a result.
        private List<App> matches() {
            List<App> found = new ArrayList<>();
            String term = query.trim().toLowerCase(Locale.ROOT);
            if (term.isEmpty()) return found;
            for (App app : apps) {
                if (found.size() == 3) break;
                if (app.label.toLowerCase(Locale.ROOT).contains(term)) found.add(app);
            }
            return found;
        }

        private void searchPanel(int y, int height) {
            rect(252,y,596,height,18,color(dark ? "#EB262A45" : "#DCF2EDF7"));
            outline(252,y,596,height,18,color(dark ? "#526773AA" : "#B8FFFFFF"),1);
        }

        private float actionKeyX(int index) {
            float x = 263;
            for (int i = 0; i < index; i++) x += keyboardActionWidths[i] + 5.6f;
            return x;
        }

        private void drawSearch() {
            searchPanel(61,55);
            outline(274,82,10,10,5,fg(),1.5f);
            paint.setColor(fg());
            paint.setStrokeWidth(1.5f);
            canvas.drawLine(282,90,286,95,paint);
            text(query.isEmpty() ? "Search apps or the web" : shorten(query, 48),302,96,19,
                    query.isEmpty() ? secondary() : fg(),medium);
            rect(795,80,35,18,5,color(dark ? "#734B5578" : "#ACFFFFFF"));
            center("Back",812.5f,92,8,secondary(),bold);

            searchPanel(125,232);
            text("R E S U L T S",271,148,8,secondary(),bold);
            List<App> found = matches();
            if (query.trim().isEmpty()) text("Enter an app name or search term",271,181,13,secondary(),regular);
            int rowCount = Math.min(4, found.size() + (query.trim().isEmpty() ? 0 : 1));
            if (row==0 && rowCount > 0) {
                int shown = Math.min(result, rowCount - 1);
                RectF selectedResult = movingFocus(3,262,157 + shown*48,576,44);
                rect(selectedResult.left,selectedResult.top,selectedResult.width(),selectedResult.height(),12,
                        tint(accent(), dark ? 64 : 46));
                focus(selectedResult.left,selectedResult.top,selectedResult.width(),selectedResult.height(),12);
            }
            for (int i=0; i<rowCount; i++) {
                int y=162+i*48;
                App app=i<found.size()?found.get(i):null;
                drawSearchBadge(app,y);
                boolean youtube = app!=null && app.pkg.equals("com.google.android.youtube.tv");
                String label = app==null ? "Search the web for “"+query+"”"
                        : youtube ? "Search “"+query+"” in YouTube" : "Open "+app.label;
                text(shorten(label, 65),344,y+15,14,fg(),bold);
                text(app==null ? "Opens in the browser" : youtube ? "Search inside the app" : "Opens the installed TV app",
                        344,y+29,10,secondary(),regular);
            }

            searchPanel(368,222);
            String mode = keyboardNames[keyboardMode];
            if (caps) mode = mode + "+";
            int letterRows = 4;
            String[] actions = {"Shift", mode, "<<", "Space", "Del", "Done"};
            for (int r=0; r<letterRows; r++) {
                int count = Math.min(10, keyboards[keyboardMode][r].length());
                for (int k=0; k<count; k++) {
                    float x=263+k*58.1f, w=52.5f, y=378+r*41.4f;
                    String label=String.valueOf(keyboards[keyboardMode][r].charAt(k));
                    if (label.equals(" ")) label="·";
                    if (caps) label=label.toUpperCase(Locale.ROOT);
                    int fill=color(dark ? "#76444E75" : "#DFFFFFFF");
                    rect(x,y,w,36,9,fill);
                    center(label,x+w/2,y+23,15,fg(),bold);
                }
            }
            for (int k=0; k<actions.length; k++) {
                float x=actionKeyX(k), w=keyboardActionWidths[k], y=378+4*41.4f;
                boolean done=k==5;
                int fill=done ? fg() : color(dark ? "#76444E75" : "#A8FFFFFF");
                rect(x,y,w,36,9,fill);
                center(actions[k],x+w/2,y+23,12,done ? (dark ? color("#222540") : Color.WHITE) : fg(),bold);
            }
            if (row==-1) drawMovingFocus(8,795,80,35,18,5);
            if (row>0) {
                float x=row==5 ? actionKeyX(key) : 263+key*58.1f;
                float w=row==5 ? keyboardActionWidths[key] : 52.5f;
                RectF highlight = movingFocus(4,x,378+(row-1)*41.4f,w,36);
                rect(highlight.left,highlight.top,highlight.width(),highlight.height(),9,
                        tint(accent(), dark ? 96 : 72));
                focus(highlight.left,highlight.top,highlight.width(),highlight.height(),9);
            }
        }

        private void drawSearchBadge(App app, int y) {
            if (app==null) {
                paint.setShader(new LinearGradient(267,y,331,y+34,accentSolid(),
                        color(dark ? "#3A4288" : "#2E3499"),Shader.TileMode.CLAMP));
                rectShader(267,y,64,34,8,accentSolid());
                center("Web",299,y+22,12,Color.WHITE,bold);
                return;
            }
            boolean netflix = app.pkg.equals("com.netflix.ninja");
            boolean youtube = app.pkg.equals("com.google.android.youtube.tv");
            int background = netflix ? color("#141419")
                    : youtube ? Color.WHITE : color(dark ? "#252744" : "#F6F5FC");
            rect(267,y,64,34,8,background);
            if (netflix || youtube) {
                canvas.save();
                canvas.clipRect(281,y,317,y+34);
                drawIcon(app,282,y,34,0);
                canvas.restore();
            } else {
                int width = app.icon.getIntrinsicWidth();
                int height = app.icon.getIntrinsicHeight();
                float scale = width > 0 && height > 0 ? 28f / Math.max(width,height) : 1;
                int iconWidth = width > 0 && height > 0 ? Math.max(1,Math.round(width*scale)) : 28;
                int iconHeight = width > 0 && height > 0 ? Math.max(1,Math.round(height*scale)) : 28;
                int left = 299-iconWidth/2;
                int top = y+17-iconHeight/2;
                app.icon.setBounds(left,top,left+iconWidth,top+iconHeight);
                app.icon.draw(canvas);
            }
        }

        private String networkLabel;
        private long networkCheckedAt;

        // getNetworkCapabilities() is a binder call; once a second is plenty for a tile label.
        private String networkStatus() {
            long now = SystemClock.uptimeMillis();
            if (networkLabel != null && now - networkCheckedAt < 1000) return networkLabel;
            networkCheckedAt = now;
            if (connectivity == null) return networkLabel = "Network settings";
            android.net.Network active = connectivity.getActiveNetwork();
            NetworkCapabilities network = active == null ? null : connectivity.getNetworkCapabilities(active);
            if (network == null) return networkLabel = "Disconnected";
            if (network.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return networkLabel = "Connected";
            if (network.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return networkLabel = "Ethernet";
            return networkLabel = "Network settings";
        }

        private String[] quickValues(String networkStatus, int shownVolume) {
            return new String[]{networkStatus, regions[regionIndex], "System language",
                    dark ? "Dark" : "Light", "Accessibility", "Preview clock",
                    playlist.isEmpty() ? "Add IPTV URL" : "IPTV configured", shownVolume + "% volume", "Version " + VERSION_NAME, "Power options"};
        }

        private void drawSettings() {
            int panelTint = surface();
            rect(756,18,319,582,24,panelTint);
            if (!dark) {
                paint.setShader(new RadialGradient(819,247,200,
                        new int[]{color("#C78DD3F9"),color("#648FCBFE"),Color.TRANSPARENT},
                        new float[]{0,.53f,1},Shader.TileMode.CLAMP));
                rectShader(756,18,319,582,24,Color.WHITE);
                paint.setShader(new RadialGradient(1080,390,145,color("#66F7A5CC"),
                        Color.TRANSPARENT,Shader.TileMode.CLAMP));
                rectShader(756,18,319,582,24,Color.WHITE);
            }
            outline(756,18,319,582,24,color(dark ? "#32FFFFFF" : "#D2FFFFFF"),1);
            text(clock("HH:mm"),777,77,44,fg(),light);
            text(dateLine("EEEE, MMMM d"),777,99,12,secondary(),regular);

            String status = networkStatus();
            boolean wifi = status.equals("Connected");
            int tileFill = color(dark ? "#68434D6D" : "#A8FFFFFF");
            for (int i=0; i<tiles.length; i++) {
                rect(777+(i%2)*143,121+(i/2)*64,134,57,15,
                        i==0 && wifi ? accentSolid() : tileFill);
            }
            rect(777,455,277,55,15,tileFill);
            RectF highlight = quick==10 ? movingFocus(5,777,455,277,55)
                    : movingFocus(5,777+(quick%2)*143,121+(quick/2)*64,134,57);

            float fillPercent = displayedVolume();
            int percent = Math.round(fillPercent);
            int track = color(dark ? "#151728" : "#1D202B");
            rect(817,479,182,8,4,track);
            if (fillPercent>0) rect(817,479,182*fillPercent/100f,8,4,color(dark ? "#B1BEFF" : "#F6F7FF"));

            String[] values = quickValues(status, percent);
            for (int i=0; i<tiles.length; i++) {
                int x=777+(i%2)*143, y=121+(i/2)*64;
                boolean connectedTile = i==0 && wifi;
                int main = connectedTile ? Color.WHITE : fg();
                int detail = connectedTile ? color("#ECEFFF") : secondary();
                drawSettingIcon(i,x+11,y+11,main);
                text(tiles[i],x+11,y+37,12,main,bold);
                text(values[i],x+11,y+50,10,detail,regular);
            }
            drawSettingIcon(7,792,477,fg());
            center(Integer.toString(percent),1033,487,11,fg(),bold);
            outline(highlight.left-2.6f,highlight.top-2.6f,highlight.width()+5.2f,highlight.height()+5.2f,
                    18,accent(),1.8f);
            outline(highlight.left-.8f,highlight.top-.8f,highlight.width()+1.6f,highlight.height()+1.6f,
                    16,hairline(),1f);
            text(VERSION_NAME,777,576,10,secondary(),regular);
            text("Back to close",982,576,10,secondary(),regular);
        }

        private void drawSettingIcon(int icon, float x, float y, int ink) {
            canvas.save();
            canvas.translate(x,y);
            paint.setColor(ink);
            paint.setStrokeWidth(1.3f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStyle(Paint.Style.STROKE);
            switch (icon) {
                case 0:
                    canvas.drawArc(-1,2,14,14,218,104,false,paint);
                    canvas.drawArc(1.8f,5,11.2f,13.2f,215,110,false,paint);
                    canvas.drawArc(4,8,9,12,215,110,false,paint);
                    canvas.drawPoint(6.5f,11.4f,paint);
                    break;
                case 1:
                    iconPath(3,7,6.5f,12,10,7);
                    canvas.drawArc(2,1,11,10,165,210,false,paint);
                    canvas.drawCircle(6.5f,5.3f,1.4f,paint);
                    break;
                case 2:
                    canvas.drawCircle(6.5f,6.5f,5.9f,paint);
                    canvas.drawOval(4,0.6f,9,12.4f,paint);
                    canvas.drawLine(.8f,6.5f,12.2f,6.5f,paint);
                    break;
                case 3:
                    canvas.drawCircle(6.5f,6.5f,5.8f,paint);
                    paint.setStyle(Paint.Style.FILL);
                    canvas.drawArc(.7f,.7f,12.3f,12.3f,-90,180,true,paint);
                    break;
                case 4:
                    iconPath(2,1,10.8f,7.2f,7.2f,7.7f,9.4f,11.2f,7.6f,12.1f,5.3f,8.6f,2.8f,11,2,1);
                    break;
                case 5:
                    canvas.drawArc(1,0.6f,12.6f,12.2f,25,235,false,paint);
                    canvas.drawArc(4,-1,14,9.9f,38,126,false,paint);
                    break;
                case 6:
                    for (int yLine=3; yLine<=11; yLine+=4) {
                        canvas.drawPoint(1.5f,yLine,paint);
                        canvas.drawLine(4,yLine,12,yLine,paint);
                    }
                    break;
                case 7:
                    iconPath(1,5,3.6f,5,6.6f,2.4f,6.6f,10.6f,3.6f,8,1,8,1,5);
                    canvas.drawArc(4,2.4f,12.2f,10.6f,-50,100,false,paint);
                    break;
                case 8:
                    canvas.drawCircle(6.5f,6.5f,5.9f,paint);
                    canvas.drawPoint(6.5f,3.5f,paint);
                    canvas.drawLine(6.5f,5.5f,6.5f,9.5f,paint);
                    break;
                case 9:
                    canvas.drawArc(1,2,12,12.5f,-51,282,false,paint);
                    canvas.drawLine(6.5f,.8f,6.5f,6.5f,paint);
                    break;
                default: break;
            }
            paint.setStyle(Paint.Style.FILL);
            canvas.restore();
        }

        private void iconPath(float... points) {
            Path path = new Path();
            path.moveTo(points[0],points[1]);
            for (int i=2; i<points.length; i+=2) path.lineTo(points[i],points[i+1]);
            canvas.drawPath(path,paint);
        }

        private void drawManage() {
            rect(0,0,1100,619,0,surface());
            text("Apps",69,68,31,fg(),bold);
            text(apps.size() + " installed",166,68,13,secondary(),regular);
            text("Back to Home",956,66,13,secondary(),medium);
            if (apps.isEmpty()) {
                text("No apps installed yet",69,320,16,secondary(),regular);
                return;
            }
            App app = manageApp();
            drawIcon(app,69,96,118,30);
            text(app.system ? "SYSTEM APP" : category(app),216,120,11,accent(),bold);
            fitted(shorten(app.label,30),214,156,32,840,fg(),bold);
            text(description(app),216,180,13,secondary(),regular);
            text(app.pkg + "  ·  v" + appVersion(app.pkg),216,198,10,secondary(),regular);

            String[] actions = actionLabels();
            for (int i=0; i<actionNames.length; i++) {
                float x=69+i*193, y=236, w=181, h=38;
                boolean primary=i==0, danger=i==3;
                rect(x,y,w,h,19, primary ? fg() : chip());
                if (!primary) outline(x,y,w,h,19,chipEdge(),1);
                int ink = primary ? (dark ? color("#202134") : Color.WHITE)
                        : app.system && danger ? secondary()
                        : danger ? color(dark ? "#F2A0A6" : "#B23A48")
                        : fg();
                center(actions[i],x+w/2,y+24,12,ink,bold);
            }
            if (manageZone==0) drawMovingFocus(11,69+manageAction*193,236,181,38,19);
            text("OK picks the action  ·  DOWN enters the app grid  ·  BACK returns Home",69,296,9,secondary(),regular);
            text("All apps",69,322,16,fg(),bold);
            text(apps.size()+(apps.size()==1?" app":" apps"),129,322,11,secondary(),regular);
            int pageStart=(manageSelected/18)*18;
            for (int i=pageStart;i<Math.min(apps.size(),pageStart+18);i++) {
                int position=i-pageStart;
                int x=69+(position%9)*110, y=334+(position/9)*130;
                drawIcon(apps.get(i),x,y,90,23);
                center(shorten(apps.get(i).label,13),x+45,y+106,11,fg(),medium);
            }
            if (manageZone==1) {
                int position=manageSelected-pageStart;
                drawMovingFocus(11,69+(position%9)*110,334+(position/9)*130,90,90,23);
            }
        }

        private void manageKey(int x,int y,boolean ok) {
            if (manageZone==0) {
                if (x!=0) manageAction=clamp(manageAction+x, actionNames.length-1);
                if (y>0 && !apps.isEmpty()) { manageZone=1; focusGroup=-1; }
                if (ok) runManageAction();
            } else if (!apps.isEmpty()) {
                int columns=9;
                int rows=(apps.size()-1)/columns+1;
                int index=manageSelected, row=index/columns, column=index%columns;
                if (x!=0) {
                    int target = index + x;
                    int rowStart = row*columns;
                    if (target >= rowStart && target < Math.min(rowStart+columns, apps.size())) index = target;
                }
                else if (y<0) {
                    if (row==0) { manageZone=0; focusGroup=-1; }
                    else index=(row-1)*columns+column;
                } else if (y>0 && row<rows-1) index=Math.min((row+1)*columns+column, apps.size()-1);
                if (index!=manageSelected) {
                    if (index/18!=manageSelected/18) focusGroup=-1;
                    manageSelected=index;
                }
                if (ok) { manageZone=0; focusGroup=-1; manageAction=0; }
            }
            invalidate();
        }

        boolean handle(int code) {
            lastInteraction = SystemClock.uptimeMillis();
            if (code==KeyEvent.KEYCODE_BACK) {
                if (launchIntent != null) { cancelLaunch(); return true; }
                if (screen == 4) showScreen(clockReturnScreen);
                else if (screen != 0) showScreen(0);
            } else {
                int x = code==KeyEvent.KEYCODE_DPAD_LEFT ? -1 : code==KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
                int y = code==KeyEvent.KEYCODE_DPAD_UP ? -1 : code==KeyEvent.KEYCODE_DPAD_DOWN ? 1 : 0;
                boolean ok=code==KeyEvent.KEYCODE_DPAD_CENTER || code==KeyEvent.KEYCODE_ENTER || code==KeyEvent.KEYCODE_BUTTON_A;
                if(x==0 && y==0 && !ok) return false;
                if(screen==1) searchKey(x,y,ok);
                else if(screen==2) settingsKey(x,y,ok);
                else if(screen==3) {
                    if (ok && storeMarket) {
                        // Cheap TVs often have no Play Store app; fall back to the web store.
                        if (!open(new Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=video&c=apps")))) {
                            open(new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps")));
                        }
                    } else if (ok && !apps.isEmpty()) {
                        openApp(apps.get(Math.min(storeSelected, apps.size()-1)));
                    } else if (storeMarket) {
                        if (y < 0 || x != 0) storeMarket = false;
                    } else if (y > 0 && storeSelected + 9 >= apps.size()) {
                        storeMarket = true;
                    } else {
                        int before = storeSelected;
                        int rowStart = (before / 9) * 9;
                        if (x != 0) {
                            int target = before + x;
                            if (target >= rowStart && target < Math.min(rowStart + 9, apps.size())) {
                                storeSelected = target;
                            }
                        } else if (y != 0) {
                            int target = before + 9*y;
                            if (target >= 0 && target < apps.size()) storeSelected = target;
                        }
                        if (before / 18 != storeSelected / 18) focusGroup = -1;
                    }
                } else if (screen==4) showScreen(clockReturnScreen);
                else if(screen==5) manageKey(x,y,ok);
                else homeKey(x,y,ok);
            }
            invalidate();
            return true;
        }

        private int clamp(int value,int max) { return Math.max(0,Math.min(value,max)); }

        private App manageApp() {
            if (apps.isEmpty()) return null;
            return apps.get(Math.min(manageSelected, apps.size()-1));
        }

        private String[] actionLabels() {
            boolean system = manageApp() != null && manageApp().system;
            return new String[]{"Open", "Clear cache", "Clear all data", "Force stop",
                    system ? "Uninstall..." : "Uninstall"};
        }

        private void toast(String message) {
            android.widget.Toast.makeText(MainActivity.this, message, android.widget.Toast.LENGTH_SHORT).show();
        }

        private void clearCache(App app) {
            int[] result = wipe(app, false);
            if (result[0] > 0 && result[1] == 0) toast("Cache cleared for " + app.label);
            else if (result[0] > 0) toast("Cache partly cleared for " + app.label);
            else storageFallback(app, "cache");
        }

        private void clearAllData(App app) {
            new AlertDialog.Builder(MainActivity.this)
                    .setTitle("Clear all data for " + app.label + "?")
                    .setMessage("Settings, accounts and saved files of this app will be removed from this TV. This cannot be undone.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Clear data", (dialog, which) -> {
                        int[] result = wipe(app, true);
                        if (result[0] > 0 && result[1] == 0) toast("Data cleared for " + app.label);
                        else if (result[0] > 0) toast("Data partly cleared for " + app.label);
                        else storageFallback(app, "data");
                    }).show();
        }

        // Returns {deleted, failed} counts, deleting recursively so nested
        // cache/database directories are actually removed, not just top-level files.
        private int[] wipe(App app, boolean includeAll) {
            int[] result = new int[2];
            List<String> dirs = new ArrayList<>(Arrays.asList("cache", "code_cache"));
            if (includeAll) dirs.addAll(Arrays.asList("shared_prefs", "databases", "files"));
            for (String dir : dirs) {
                java.io.File[] children = new java.io.File(appDir(app), dir).listFiles();
                if (children == null) continue;
                for (java.io.File child : children) remove(child, result);
            }
            return result;
        }

        private void storageFallback(App app, String what) {
            new AlertDialog.Builder(MainActivity.this)
                    .setTitle("Can't clear " + what + " here")
                    .setMessage("Android only lets a system-privileged launcher wipe another app's storage. "
                            + "Open the system App info page to clear it there.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Open App info", (dialog, which) -> {
                        try {
                            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:" + app.pkg)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                        } catch (Throwable unavailable) {
                            toast("App info is not available on this TV");
                        }
                    }).show();
        }

        private void remove(java.io.File file, int[] result) {
            java.io.File[] children = file.isDirectory() ? file.listFiles() : null;
            if (children != null) {
                for (java.io.File child : children) remove(child, result);
            }
            try {
                if (file.delete()) result[0]++;
                else result[1]++;
            } catch (Throwable denied) {
                result[1]++;
            }
        }

        private java.io.File appDir(App app) {
            return new java.io.File("/data/data/" + app.pkg);
        }

        private void forceStop(App app) {
            try {
                android.app.ActivityManager am = getSystemService(android.app.ActivityManager.class);
                java.lang.reflect.Method kill = android.app.ActivityManager.class
                        .getMethod("forceStopPackage", String.class);
                kill.invoke(am, app.pkg);
                toast(app.label + " stopped");
            } catch (Throwable denied) {
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("Can't force stop here")
                        .setMessage("Android needs system privileges to force-stop another app. Open App info?")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Open App info", (d, w) -> {
                            try {
                                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.parse("package:" + app.pkg)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                            } catch (Throwable no) { toast("Not available on this TV"); }
                        }).show();
            }
        }

        private String appVersion(String pkg) {
            String cached = versionCache.get(pkg);
            if (cached != null) return cached;
            String version = "?";
            try {
                String name = getPackageManager().getPackageInfo(pkg, 0).versionName;
                if (name != null && !name.isEmpty()) version = name;
            } catch (Throwable unknown) { /* keep the placeholder */ }
            if (!"?".equals(version)) versionCache.put(pkg, version);
            return version;
        }

        private void confirmUninstall(App app) {
            new AlertDialog.Builder(MainActivity.this).setTitle("Uninstall " + app.label + "?")
                    .setMessage("The app and its data will be removed from this TV.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Uninstall", (dialog, which) -> uninstall(app))
                    .show();
        }

        private void uninstall(App app) {
            try {
                startActivity(new Intent(Intent.ACTION_UNINSTALL_PACKAGE, Uri.parse("package:" + app.pkg))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Throwable hidden) {
                try {
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + app.pkg)));
                } catch (Throwable unavailable) {
                    toast("Uninstall is not available on this TV");
                }
            }
        }

        private void runManageAction() {
            App app = manageApp();
            if (app == null) return;
            switch (manageAction) {
                case 0: openApp(app); break;
                case 1: clearCache(app); break;
                case 2: clearAllData(app); break;
                case 3: forceStop(app); break;
                case 4:
                    if (app.system) toast("System apps cannot be uninstalled");
                    else confirmUninstall(app);
                    break;
                default: break;
            }
        }

        private void updateAppScroll(boolean animate) {
            float target = Math.max(0, selected - 7) * APP_PITCH;
            if (animate && target == appScrollTarget) return;
            appScrollTarget = target;
            if (appScrollAnimator != null) appScrollAnimator.cancel();
            if (!animate || !ValueAnimator.areAnimatorsEnabled() || target == appScroll) {
                appScroll = target;
                invalidate();
                return;
            }
            appScrollAnimator = ValueAnimator.ofFloat(appScroll, target);
            appScrollAnimator.setDuration(APP_SCROLL_DURATION_MS);
            appScrollAnimator.setInterpolator(focusEasing);
            appScrollAnimator.addUpdateListener(animation -> {
                appScroll = (float) animation.getAnimatedValue();
                invalidate();
            });
            appScrollAnimator.start();
        }

        private void homeKey(int x,int y,boolean ok) {
            if(y!=0) {
                // With no apps there is no button row or app row: keep focus on the tabs
                if (apps.isEmpty()) zone = 0;
                else {
                    zone=clamp(zone+y,2);
                    if(zone==1) action=0;
                }
            }
            if(x!=0) {
                if(zone==0) nav=clamp(nav+x,4);
                if(zone==1) action=clamp(action+x,1);
                if (zone == 2) {
                    selected = clamp(selected + x, apps.size() - 1);
                    updateAppScroll(true);
                }
            }
            if(!ok) return;
            App app=current();
            if(zone==0) {
                if(nav==0) zone = apps.isEmpty() ? 0 : 2;
                if(nav==1) { storeSelected=selected; storeMarket=false; showScreen(3); }
                if(nav==2) { showScreen(1); row=2; key=0; result=0; }
                if(nav==3) { showScreen(2); quick=0; }
                if(nav==4) { manageSelected=selected; manageAction=0; manageZone=0; showScreen(5); }
            } else if(app!=null) {
                if(zone==2 || action==0) openApp(app);
                else {
                    boolean added = !favorites.remove(app.pkg);
                    if (added) favorites.add(0,app.pkg);
                    notice = app.label + (added ? " added to favorites" : " removed from favorites");
                    noticeStarted = SystemClock.uptimeMillis();
                    noticeUntil = noticeStarted + 2200;
                    handler.postDelayed(this::invalidate, 2200);
                    prefs.edit().putString("favorites",String.join(",",favorites)).apply();
                    sortApps();
                    selected=Math.max(0, apps.indexOf(app));
                    updateAppScroll(true);
                }
            }
        }

        private int rowKeyMax() {
            if (row==5) return 5;
            if (row>=1 && row<=4) return Math.min(9, keyboards[keyboardMode][row-1].length()-1);
            return 0;
        }

        private void searchKey(int x,int y,boolean ok) {
            List<App> found=matches();
            if (y!=0) {
                if (row==0) {
                    if (y==1) { if (result < found.size()) result++; else row=1; }
                    else if (result > 0) result--;
                    else row=-1;
                } else if (row==-1) {
                    if (y==1) { row=0; result=0; }
                } else if (row>=1 && row<=4) {
                    if (y==1) row=5;
                    else if (row==1) {
                        if (query.trim().isEmpty()) row=-1;
                        else { row=0; result=found.size(); }
                    } else row--;
                    key = clamp(key, rowKeyMax());
                } else if (row==5) {
                    if (y==-1) { row=4; key = clamp(key, rowKeyMax()); }
                }
            }
            if (row>=1) key = clamp(key, rowKeyMax());
            if (x!=0) key = clamp(key+x, rowKeyMax());
            if(!ok) return;
            if (row==-1) {
                showScreen(0);
            } else if(row==0) {
                if (query.trim().isEmpty()) {
                    toast("Type something to search");
                } else if(result>=found.size()) open(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://www.google.com/search?q="+Uri.encode(query))));
                else {
                    App app=found.get(result);
                    if(app.pkg.equals("com.google.android.youtube.tv")) open(new Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://www.youtube.com/results?search_query="+Uri.encode(query))).setPackage(app.pkg));
                    else openApp(app);
                }
            } else if(row==5) {
                if(key==0) caps=!caps;
                if(key==1) {
                    keyboardMode=(keyboardMode+1)%keyboards.length;
                    key=clamp(key, rowKeyMax());
                }
                if(key==2) {
                    if (query.length()>=2) query=query.substring(0,query.length()-2);
                    else query="";
                }
                if(key==3 && query.length()<80) query+=" ";
                if(key==4 && !query.isEmpty()) query=query.substring(0,query.length()-1);
                if(key==5 && !query.trim().isEmpty()) row=0;
                result=0;
            }
            if(query.length()<80 && row>=1 && row<=4
                    && key<keyboards[keyboardMode][row-1].length()) {
                char typed=keyboards[keyboardMode][row-1].charAt(key);
                if(caps) typed=Character.toUpperCase(typed);
                query+=typed;
                result=0;
            }
            if (row==0 && result>matches().size()) result=matches().size();
        }

        private void settingsKey(int x,int y,boolean ok) {
            if(y!=0) quick=clamp(quick+2*y,10);
            if(x!=0 && quick==10) {
                if (audio != null) audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,x,0);
                updateVolume();
            }
            else if(x!=0) quick=(quick/2)*2+clamp(quick%2+x,1);
            if(!ok) return;
            invalidate();
            switch(quick) {
                case 0: openWiFi(); break;
                case 1:
                    new AlertDialog.Builder(MainActivity.this).setTitle("Region")
                            .setSingleChoiceItems(regions,regionIndex,(dialog,i)-> {
                                regionIndex=i;
                                prefs.edit().putInt("region",i).apply();
                                dialog.dismiss();
                                invalidate();
                            }).show();
                    break;
                case 2: open(new Intent(Settings.ACTION_LOCALE_SETTINGS)); break;
                case 3: toggleAppearance(); break;
                case 4: open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); break;
                case 5:
                    new AlertDialog.Builder(MainActivity.this).setTitle("Screensaver")
                            .setItems(new String[]{"Preview clock", "System settings"}, (dialog, choice) -> {
                                if (choice == 0) {
                                    clockReturnScreen = 2;
                                    showScreen(4);
                                } else open(new Intent(Settings.ACTION_DREAM_SETTINGS));
                            }).show();
                    break;
                case 6: playPlaylist(); break;
                case 7: quick=10; break;
                case 8:
                    new AlertDialog.Builder(MainActivity.this).setTitle("Nava TV")
                            .setItems(new String[]{"Version " + VERSION_NAME,
                                    persianDate ? "Date: Persian → switch to Gregorian" : "Date: Gregorian → switch to Persian"},
                                    (dialog, choice) -> {
                                        if (choice == 1) {
                                            persianDate = !persianDate;
                                            prefs.edit().putBoolean("persianDate", persianDate).apply();
                                            invalidate();
                                        }
                                    }).show();
                    break;
                case 9: new AlertDialog.Builder(MainActivity.this).setTitle("Power")
                        .setMessage("Use the power button on your TV remote.").setPositiveButton("OK",null).show(); break;
                default: break;
            }
        }

        private final Runnable launchTask = this::finishLaunch;
        private Intent launchIntent;

        private void finishLaunch() {
            pressApp = null;
            Intent intent = launchIntent;
            launchIntent = null;
            if (intent != null) open(intent);
            invalidate();
        }

        private void openApp(App app) {
            if (app == null) return;
            if (launchIntent != null) return; // a launch is already in flight
            if (!ValueAnimator.areAnimatorsEnabled()) { open(app.launch); return; }
            pressApp = app;
            launchIntent = app.launch;
            pressStarted[0] = SystemClock.uptimeMillis();
            invalidate();
            handler.postDelayed(launchTask, 120);
        }

        void cancelLaunchHome() { cancelLaunch(); }

        private void cancelLaunch() {
            handler.removeCallbacks(launchTask);
            pressApp = null;
            launchIntent = null;
            invalidate();
        }

        private void drawLaunchPulse() {
            if (pressApp == null) return;
            long now = SystemClock.uptimeMillis();
            float e = (now - pressStarted[0]) / 130f;
            if (e >= 1) { pressApp = null; return; }
            paint.setShader(null);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(dark ? Color.WHITE : color("#0C0D18"));
            paint.setAlpha(Math.round(34 * (1 - e)));
            canvas.drawRect(0, 0, 1100, 619, paint);
            paint.setAlpha(255);
            postInvalidateOnAnimation();
        }

        private void openWiFi() {
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                if (tryStart(new Intent(Settings.Panel.ACTION_WIFI).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))) return;
                if (tryStart(new Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))) return;
            }
            open(new Intent(Settings.ACTION_WIFI_SETTINGS));
        }

        private boolean tryStart(Intent intent) {
            try {
                startActivity(intent);
                return true;
            } catch (Throwable unavailable) {
                return false;
            }
        }

        private void playPlaylist() {
            if (playlist.isEmpty()) {
                editPlaylist();
                return;
            }
            Uri uri = Uri.parse(playlist);
            String[] types = {"application/x-mpegURL", "application/vnd.apple.mpegurl", "video/*", "*/*"};
            String[] players = {"org.videolan.vlc", "com.mxtech.videoplayer.ad", "com.mxtech.videoplayer.pro"};
            for (String type : types) {
                Intent view = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, type)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                for (String pkg : players) {
                    try {
                        startActivity(new Intent(view).setPackage(pkg));
                        return;
                    } catch (Throwable unavailable) { /* try next */ }
                }
                try {
                    startActivity(view);
                    return;
                } catch (Throwable none) { /* try next MIME */ }
            }
            toast("Install VLC on this TV to play the playlist");
        }

        private void editPlaylist() {
            android.widget.EditText field=new android.widget.EditText(MainActivity.this);
            field.setSingleLine(true);
            field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
            field.setHint("https://");
            field.setText(playlist);
            new AlertDialog.Builder(MainActivity.this).setTitle("IPTV playlist").setView(field)
                    .setNegativeButton("Cancel",null).setPositiveButton("Save",(dialog,which)-> {
                        String value=field.getText().toString().trim();
                        // A pasted host without a scheme is the common case; complete it.
                        if (!value.isEmpty() && !value.matches("(?i)^[a-z][a-z0-9+.-]*://.*")) {
                            value = "https://" + value;
                        }
                        Uri parsed=Uri.parse(value);
                        String scheme=parsed.getScheme();
                        if(!value.isEmpty() && (!("https".equals(scheme) || "http".equals(scheme)) || parsed.getHost()==null)) {
                            android.widget.Toast.makeText(MainActivity.this,"Enter a full HTTP or HTTPS URL",android.widget.Toast.LENGTH_SHORT).show();
                            return;
                        }
                        playlist=value;
                        prefs.edit().putString("playlist",playlist).apply();
                        invalidate();
                    }).show();
        }
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            home.lastInteraction = android.os.SystemClock.uptimeMillis();
            home.quick = 0;
            home.showScreen(2);
            return true;
        }
        if (home.handle(keyCode)) return true;
        return super.onKeyDown(keyCode,event);
    }

    @Override public void onBackPressed() { home.handle(KeyEvent.KEYCODE_BACK); }
}
