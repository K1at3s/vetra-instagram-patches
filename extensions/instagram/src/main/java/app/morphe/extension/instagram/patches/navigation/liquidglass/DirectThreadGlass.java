package app.morphe.extension.instagram.patches.navigation.liquidglass;

import android.app.Activity;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Applies iOS 26 Liquid Glass styling to Instagram's DM thread screen:
 * <ul>
 *     <li>Transparent floating header ({@code direct_thread_header}) with circular glass pills
 *     behind the back button ({@code header_left_button}) and right action buttons
 *     ({@code header_right_buttons}: Blend, audio call, video call).</li>
 *     <li>Smoked translucent glass capsule on the bottom message composer
 *     ({@code row_thread_composer_controls_container}).</li>
 * </ul>
 * Every modified background is saved and restored when the feature is disabled so stock views
 * remain intact. Zero layout-margin or keyboard-inset changes are made.
 */
final class DirectThreadGlass {
    private static final long SCAN_INTERVAL_MS = 400L;
    private static final int CIRCLE_DIAMETER_DP = 40;
    private static final float BUTTON_STROKE_DP = 0.75f;
    private static final float COMPOSER_STROKE_DP = 0.85f;

    private static final WeakHashMap<Activity, Boolean> watched = new WeakHashMap<>();

    private DirectThreadGlass() {
    }

    /** Starts watching an activity's window for DM thread headers/composers. Safe to repeat. */
    static void watch(Activity activity) {
        if (activity == null || watched.containsKey(activity)) return;
        watched.put(activity, Boolean.TRUE);
        View decor = activity.getWindow().getDecorView();
        decor.getViewTreeObserver().addOnPreDrawListener(new Watcher(activity, decor));
    }

    private static final class Ids {
        final int header;
        final int leftButton;
        final int rightButtons;
        final int composerContainer;
        final int composerControls;
        final int composerTextarea;

        Ids(Activity activity) {
            Resources res = activity.getResources();
            String pkg = activity.getPackageName();
            header = id(res, pkg, "direct_thread_header");
            leftButton = id(res, pkg, "header_left_button");
            rightButtons = id(res, pkg, "header_right_buttons");
            composerContainer = id(res, pkg, "row_thread_composer_container");
            composerControls = id(res, pkg, "row_thread_composer_controls_container");
            composerTextarea = id(res, pkg, "row_thread_composer_textarea_container");
        }

        private static int id(Resources res, String pkg, String name) {
            int resId = res.getIdentifier(name, "id", pkg);
            return resId != 0 ? resId : res.getIdentifier(name, "id", "com.instagram.android");
        }
    }

    private static final class SavedView {
        final Drawable originalBackground;
        final boolean originalClipChildren;
        final boolean originalClipToPadding;

        SavedView(View view) {
            this.originalBackground = view.getBackground();
            if (view instanceof ViewGroup) {
                ViewGroup vg = (ViewGroup) view;
                this.originalClipChildren = vg.getClipChildren();
                this.originalClipToPadding = vg.getClipToPadding();
            } else {
                this.originalClipChildren = true;
                this.originalClipToPadding = true;
            }
        }
    }

    /** Translucent iOS 26 glass circle with a thin diagonal specular rim. */
    static final class GlassCircleDrawable extends Drawable {
        private final float diameter;
        private final float strokeWidth;
        private boolean dark;
        private int lastW = -1, lastH = -1;
        private boolean lastDark;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        GlassCircleDrawable(float density, boolean dark) {
            this.diameter = CIRCLE_DIAMETER_DP * density;
            this.strokeWidth = Math.max(1f, BUTTON_STROKE_DP * density);
            this.dark = dark;
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(strokeWidth);
        }

        void setDark(boolean dark) {
            if (this.dark == dark) return;
            this.dark = dark;
            lastW = -1;
            invalidateSelf();
        }

        boolean isDark() {
            return dark;
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            float cx = b.exactCenterX();
            float cy = b.exactCenterY();
            float r = Math.max(diameter * 0.5f, Math.min(b.width(), b.height()) * 0.5f - strokeWidth);
            if (b.width() != lastW || b.height() != lastH || dark != lastDark) {
                lastW = b.width();
                lastH = b.height();
                lastDark = dark;
                fillPaint.setColor(dark ? 0xB8181B21 : 0xCCFFFFFF);
                int topRim = dark ? 0x6EFFFFFF : 0x90FFFFFF;
                int midRim = dark ? 0x22FFFFFF : 0x28000000;
                int botRim = dark ? 0x45FFFFFF : 0x40000000;
                rimPaint.setShader(new LinearGradient(
                        cx - r, cy - r, cx + r, cy + r,
                        new int[]{topRim, midRim, botRim},
                        new float[]{0f, 0.5f, 1f},
                        Shader.TileMode.CLAMP
                ));
            }
            canvas.drawCircle(cx, cy, r, fillPaint);
            canvas.drawCircle(cx, cy, r - strokeWidth * 0.5f, rimPaint);
        }

        @Override
        public void setAlpha(int alpha) {
            fillPaint.setAlpha(alpha);
            rimPaint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            fillPaint.setColorFilter(colorFilter);
            rimPaint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /** Smoked iOS 26 glass capsule drawable for the DM message composer bar. */
    static final class GlassPillDrawable extends Drawable {
        private final float strokeWidth;
        private boolean dark;
        private final RectF rect = new RectF();
        private int lastW = -1, lastH = -1;
        private boolean lastDark;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        GlassPillDrawable(float density, boolean dark) {
            this.strokeWidth = Math.max(1f, COMPOSER_STROKE_DP * density);
            this.dark = dark;
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(strokeWidth);
        }

        void setDark(boolean dark) {
            if (this.dark == dark) return;
            this.dark = dark;
            lastW = -1;
            invalidateSelf();
        }

        boolean isDark() {
            return dark;
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            float inset = strokeWidth * 0.5f;
            rect.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);
            float radius = rect.height() * 0.5f;
            if (b.width() != lastW || b.height() != lastH || dark != lastDark) {
                lastW = b.width();
                lastH = b.height();
                lastDark = dark;
                fillPaint.setColor(dark ? 0xCC1C1F26 : 0xDCFFFFFF);
                int topRim = dark ? 0x5AFFFFFF : 0x88FFFFFF;
                int botRim = dark ? 0x28FFFFFF : 0x28000000;
                rimPaint.setShader(new LinearGradient(
                        rect.left, rect.top, rect.left, rect.bottom,
                        topRim, botRim, Shader.TileMode.CLAMP
                ));
            }
            canvas.drawRoundRect(rect, radius, radius, fillPaint);
            canvas.drawRoundRect(rect, radius, radius, rimPaint);
        }

        @Override
        public void setAlpha(int alpha) {
            fillPaint.setAlpha(alpha);
            rimPaint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            fillPaint.setColorFilter(colorFilter);
            rimPaint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    private static final class Watcher implements ViewTreeObserver.OnPreDrawListener {
        private final Activity activity;
        private final View decor;
        private final float density;
        private Ids ids;
        private long lastScanAt;
        private WeakReference<View> activeHeader;
        private WeakReference<View> activeComposer;
        private final IdentityHashMap<View, SavedView> saved = new IdentityHashMap<>();
        private final ArrayList<GlassCircleDrawable> circles = new ArrayList<>();
        private GlassPillDrawable composerPill;

        Watcher(Activity activity, View decor) {
            this.activity = activity;
            this.decor = decor;
            this.density = activity.getResources().getDisplayMetrics().density;
        }

        @Override
        public boolean onPreDraw() {
            try {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    decor.getViewTreeObserver().removeOnPreDrawListener(this);
                    restoreAll();
                    return true;
                }
                if (!LiquidGlassNavBar.dmGlass()) {
                    if (!saved.isEmpty()) restoreAll();
                    return true;
                }
                boolean dark = isDark();
                long now = SystemClock.uptimeMillis();
                View header = activeHeader != null ? activeHeader.get() : null;
                boolean headerLive = header != null && header.isAttachedToWindow() && header.isShown();
                if (!headerLive && !saved.isEmpty()) {
                    restoreAll();
                }
                if (!headerLive && now - lastScanAt >= SCAN_INTERVAL_MS) {
                    lastScanAt = now;
                    scanAndApply(dark);
                } else if (headerLive) {
                    syncTheme(dark);
                    if (now - lastScanAt >= SCAN_INTERVAL_MS) {
                        lastScanAt = now;
                        applyHeader(header, dark);
                        applyComposer(dark);
                    }
                }
            } catch (Throwable t) {
                decor.getViewTreeObserver().removeOnPreDrawListener(this);
                Log.e(LiquidGlassNavBar.TAG, "DM glass failed", t);
                restoreAll();
            }
            return true;
        }

        private void scanAndApply(boolean dark) {
            if (ids == null) ids = new Ids(activity);
            if (ids.header == 0) return;
            View header = decor.findViewById(ids.header);
            if (header == null || !header.isShown()) return;
            activeHeader = new WeakReference<>(header);
            applyHeader(header, dark);
            applyComposer(dark);
        }

        private void applyHeader(View header, boolean dark) {
            saveOnce(header);
            header.setBackgroundColor(Color.TRANSPARENT);
            if (header instanceof ViewGroup) {
                ((ViewGroup) header).setClipChildren(false);
                ((ViewGroup) header).setClipToPadding(false);
            }

            if (ids.leftButton != 0) {
                View left = header.findViewById(ids.leftButton);
                if (left != null && left.getVisibility() == View.VISIBLE) {
                    applyCircle(left, dark);
                }
            }
            if (ids.rightButtons != 0) {
                View right = header.findViewById(ids.rightButtons);
                if (right instanceof ViewGroup) {
                    ViewGroup rg = (ViewGroup) right;
                    saveOnce(rg);
                    rg.setClipChildren(false);
                    rg.setClipToPadding(false);
                    for (int i = 0; i < rg.getChildCount(); i++) {
                        View child = rg.getChildAt(i);
                        if (child.getVisibility() == View.VISIBLE && child.getWidth() > 0) {
                            applyCircle(child, dark);
                        }
                    }
                }
            }
        }

        private void applyComposer(boolean dark) {
            if (ids == null) return;
            if (ids.composerContainer != 0) {
                View outer = decor.findViewById(ids.composerContainer);
                if (outer != null && outer.isShown()) {
                    saveOnce(outer);
                    outer.setBackgroundColor(Color.TRANSPARENT);
                }
            }
            View target = ids.composerControls != 0 ? decor.findViewById(ids.composerControls) : null;
            if (target == null || !target.isShown()) {
                target = ids.composerTextarea != 0 ? decor.findViewById(ids.composerTextarea) : null;
            }
            if (target == null || !target.isShown()) return;
            activeComposer = new WeakReference<>(target);
            saveOnce(target);
            if (composerPill == null) {
                composerPill = new GlassPillDrawable(density, dark);
            } else {
                composerPill.setDark(dark);
            }
            if (target.getBackground() != composerPill) {
                target.setBackground(composerPill);
            }
        }

        private void applyCircle(View button, boolean dark) {
            saveOnce(button);
            unclipParents(button, 2);
            Drawable current = button.getBackground();
            if (current instanceof GlassCircleDrawable) {
                ((GlassCircleDrawable) current).setDark(dark);
                return;
            }
            GlassCircleDrawable circle = new GlassCircleDrawable(density, dark);
            button.setBackground(circle);
            circles.add(circle);
        }

        private void unclipParents(View view, int levels) {
            ViewParent p = view.getParent();
            for (int i = 0; i < levels && p instanceof ViewGroup; i++, p = p.getParent()) {
                ViewGroup g = (ViewGroup) p;
                saveOnce(g);
                g.setClipChildren(false);
                g.setClipToPadding(false);
            }
        }

        private void syncTheme(boolean dark) {
            for (int i = 0; i < circles.size(); i++) {
                circles.get(i).setDark(dark);
            }
            if (composerPill != null) composerPill.setDark(dark);
        }

        private void saveOnce(View view) {
            if (!saved.containsKey(view)) {
                saved.put(view, new SavedView(view));
            }
        }

        private void restoreAll() {
            for (Map.Entry<View, SavedView> entry : saved.entrySet()) {
                View v = entry.getKey();
                SavedView s = entry.getValue();
                if (v == null) continue;
                v.setBackground(s.originalBackground);
                if (v instanceof ViewGroup) {
                    ViewGroup vg = (ViewGroup) v;
                    vg.setClipChildren(s.originalClipChildren);
                    vg.setClipToPadding(s.originalClipToPadding);
                }
            }
            saved.clear();
            circles.clear();
            composerPill = null;
            activeHeader = null;
            activeComposer = null;
        }

        private boolean isDark() {
            int mode = activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            return mode == Configuration.UI_MODE_NIGHT_YES;
        }
    }
}
