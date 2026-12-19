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
import android.graphics.drawable.ColorDrawable;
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
 *     <li>Transparent floating header ({@code direct_thread_header}) with a compact 38dp glass
 *     circle behind the back button ({@code header_left_button}).</li>
 *     <li>Right action buttons ({@code header_right_buttons}) styled like iOS 26: the first icon
 *     (Blend) gets its own compact 38dp glass circle, and the Call + Video buttons share a single
 *     unified horizontal glass pill — zero overlapping circles.</li>
 *     <li>Soft smoked glass capsule on the bottom message composer
 *     ({@code row_thread_composer_controls_container}) with a delicate specular hairline.</li>
 * </ul>
 */
final class DirectThreadGlass {
    private static final long SCAN_INTERVAL_MS = 400L;
    private static final float CIRCLE_DIAMETER_DP = 38f;
    private static final float PILL_HEIGHT_DP = 38f;
    private static final float BUTTON_STROKE_DP = 0.65f;
    private static final float COMPOSER_STROKE_DP = 0.6f;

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

    private static Paint newFillPaint() {
        return new Paint(Paint.ANTI_ALIAS_FLAG);
    }

    private static Paint newRimPaint(float strokeWidth) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(strokeWidth);
        return p;
    }

    private static LinearGradient glassRimShader(float x0, float y0, float x1, float y1, boolean dark) {
        int topRim = dark ? 0x3AFFFFFF : 0x66FFFFFF;
        int midRim = dark ? 0x0EFFFFFF : 0x1A000000;
        int botRim = dark ? 0x22FFFFFF : 0x26000000;
        return new LinearGradient(
                x0, y0, x1, y1,
                new int[]{topRim, midRim, botRim},
                new float[]{0f, 0.52f, 1f},
                Shader.TileMode.CLAMP
        );
    }

    /** Fixed-diameter compact iOS 26 glass circle centered on its host view. */
    static final class GlassCircleDrawable extends Drawable {
        private final float radius;
        private final float strokeWidth;
        private boolean dark;
        private float lastCx = Float.NaN, lastCy = Float.NaN;
        private boolean lastDark;
        private final Paint fillPaint = newFillPaint();
        private final Paint rimPaint;

        GlassCircleDrawable(float density, boolean dark) {
            this.strokeWidth = Math.max(1f, BUTTON_STROKE_DP * density);
            this.radius = (CIRCLE_DIAMETER_DP * density) * 0.5f;
            this.dark = dark;
            this.rimPaint = newRimPaint(strokeWidth);
        }

        void setDark(boolean dark) {
            if (this.dark == dark) return;
            this.dark = dark;
            lastCx = Float.NaN;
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
            if (cx != lastCx || cy != lastCy || dark != lastDark) {
                lastCx = cx;
                lastCy = cy;
                lastDark = dark;
                fillPaint.setColor(dark ? 0xA61E2025 : 0xB8FFFFFF);
                rimPaint.setShader(glassRimShader(cx - radius, cy - radius, cx + radius, cy + radius, dark));
            }
            canvas.drawCircle(cx, cy, radius, fillPaint);
            canvas.drawCircle(cx, cy, radius - strokeWidth * 0.5f, rimPaint);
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

    /**
     * iOS 26 right action-button glass layout: draws a single compact circle behind the first
     * button (Blend) and a single unified horizontal pill behind the remaining buttons
     * (Phone + Video). Prevents giant overlapping circles.
     */
    static final class RightButtonsGlassDrawable extends Drawable {
        private final WeakReference<ViewGroup> hostRef;
        private final float density;
        private final float strokeWidth;
        private final float pillHalfH;
        private final float gapPx;
        private boolean dark;
        private final RectF groupRect = new RectF();
        private final Paint fillPaint = newFillPaint();
        private final Paint rimPaint;

        RightButtonsGlassDrawable(ViewGroup host, float density, boolean dark) {
            this.hostRef = new WeakReference<>(host);
            this.density = density;
            this.strokeWidth = Math.max(1f, BUTTON_STROKE_DP * density);
            this.pillHalfH = (PILL_HEIGHT_DP * density) * 0.5f;
            this.gapPx = 4f * density;
            this.dark = dark;
            this.rimPaint = newRimPaint(strokeWidth);
        }

        void setDark(boolean dark) {
            if (this.dark == dark) return;
            this.dark = dark;
            invalidateSelf();
        }

        @Override
        public void draw(Canvas canvas) {
            ViewGroup host = hostRef.get();
            if (host == null) return;
            ArrayList<View> visible = new ArrayList<>();
            for (int i = 0; i < host.getChildCount(); i++) {
                View child = host.getChildAt(i);
                if (child.getVisibility() == View.VISIBLE && child.getWidth() > 0 && child.getHeight() > 0) {
                    visible.add(child);
                }
            }
            if (visible.isEmpty()) return;

            fillPaint.setColor(dark ? 0xA61E2025 : 0xB8FFFFFF);
            if (visible.size() >= 3) {
                // First button (Blend) gets its own compact circle.
                drawCircleAround(canvas, visible.get(0));
                // Remaining buttons (Call + Video) share one unified pill.
                View firstGrouped = visible.get(1);
                View lastGrouped = visible.get(visible.size() - 1);
                float left = Math.max(
                        (visible.get(0).getLeft() + visible.get(0).getRight()) * 0.5f + pillHalfH + gapPx,
                        (firstGrouped.getLeft() + firstGrouped.getRight()) * 0.5f - pillHalfH - 2f * density
                );
                float right = (lastGrouped.getLeft() + lastGrouped.getRight()) * 0.5f + pillHalfH + 2f * density;
                float cy = (firstGrouped.getTop() + firstGrouped.getBottom()) * 0.5f;
                drawPill(canvas, left, cy - pillHalfH, right, cy + pillHalfH);
            } else if (visible.size() == 2) {
                View first = visible.get(0);
                View second = visible.get(1);
                float left = (first.getLeft() + first.getRight()) * 0.5f - pillHalfH - 2f * density;
                float right = (second.getLeft() + second.getRight()) * 0.5f + pillHalfH + 2f * density;
                float cy = (first.getTop() + first.getBottom()) * 0.5f;
                drawPill(canvas, left, cy - pillHalfH, right, cy + pillHalfH);
            } else {
                drawCircleAround(canvas, visible.get(0));
            }
        }

        private void drawCircleAround(Canvas canvas, View v) {
            float cx = (v.getLeft() + v.getRight()) * 0.5f;
            float cy = (v.getTop() + v.getBottom()) * 0.5f;
            rimPaint.setShader(glassRimShader(cx - pillHalfH, cy - pillHalfH, cx + pillHalfH, cy + pillHalfH, dark));
            canvas.drawCircle(cx, cy, pillHalfH, fillPaint);
            canvas.drawCircle(cx, cy, pillHalfH - strokeWidth * 0.5f, rimPaint);
        }

        private void drawPill(Canvas canvas, float left, float top, float right, float bottom) {
            groupRect.set(left, top, right, bottom);
            float r = groupRect.height() * 0.5f;
            rimPaint.setShader(glassRimShader(left, top, left, bottom, dark));
            canvas.drawRoundRect(groupRect, r, r, fillPaint);
            float inset = strokeWidth * 0.5f;
            groupRect.inset(inset, inset);
            canvas.drawRoundRect(groupRect, r - inset, r - inset, rimPaint);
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

    /** Soft smoked iOS 26 glass capsule drawable for the DM message composer bar. */
    static final class GlassPillDrawable extends Drawable {
        private final float strokeWidth;
        private final float sideInset;
        private boolean dark;
        private final RectF rect = new RectF();
        private int lastW = -1, lastH = -1;
        private boolean lastDark;
        private final Paint fillPaint = newFillPaint();
        private final Paint rimPaint;

        GlassPillDrawable(float density, boolean dark) {
            this.strokeWidth = Math.max(1f, COMPOSER_STROKE_DP * density);
            this.sideInset = 2f * density;
            this.dark = dark;
            this.rimPaint = newRimPaint(strokeWidth);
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
            rect.set(b.left + sideInset + inset, b.top + inset, b.right - sideInset - inset, b.bottom - inset);
            float radius = rect.height() * 0.5f;
            if (b.width() != lastW || b.height() != lastH || dark != lastDark) {
                lastW = b.width();
                lastH = b.height();
                lastDark = dark;
                fillPaint.setColor(dark ? 0xBD202227 : 0xCCF5F6F8);
                int topRim = dark ? 0x2EFFFFFF : 0x62FFFFFF;
                int botRim = dark ? 0x0EFFFFFF : 0x18000000;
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
        private final IdentityHashMap<View, SavedView> saved = new IdentityHashMap<>();
        private GlassCircleDrawable leftCircle;
        private RightButtonsGlassDrawable rightGroup;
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
            // Clear opaque background on the immediate header wrapper so messages don't hard-clip.
            ViewParent p = header.getParent();
            if (p instanceof ViewGroup) {
                ViewGroup parent = (ViewGroup) p;
                saveOnce(parent);
                parent.setClipChildren(false);
                parent.setClipToPadding(false);
                if (parent.getBackground() instanceof ColorDrawable) {
                    parent.setBackgroundColor(Color.TRANSPARENT);
                }
            }

            if (ids.leftButton != 0) {
                View left = header.findViewById(ids.leftButton);
                if (left != null && left.getVisibility() == View.VISIBLE) {
                    saveOnce(left);
                    unclipParents(left, 2);
                    if (leftCircle == null) {
                        leftCircle = new GlassCircleDrawable(density, dark);
                    } else {
                        leftCircle.setDark(dark);
                    }
                    if (left.getBackground() != leftCircle) {
                        left.setBackground(leftCircle);
                    }
                }
            }

            if (ids.rightButtons != 0) {
                View right = header.findViewById(ids.rightButtons);
                if (right instanceof ViewGroup) {
                    ViewGroup rg = (ViewGroup) right;
                    saveOnce(rg);
                    rg.setClipChildren(false);
                    rg.setClipToPadding(false);
                    // Clear any per-child backgrounds from prior passes so no double rings appear.
                    for (int i = 0; i < rg.getChildCount(); i++) {
                        View child = rg.getChildAt(i);
                        if (child.getBackground() instanceof GlassCircleDrawable) {
                            child.setBackground(null);
                        }
                    }
                    if (rightGroup == null) {
                        rightGroup = new RightButtonsGlassDrawable(rg, density, dark);
                    } else {
                        rightGroup.setDark(dark);
                    }
                    if (rg.getBackground() != rightGroup) {
                        rg.setBackground(rightGroup);
                    } else {
                        rightGroup.invalidateSelf();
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
            if (leftCircle != null) leftCircle.setDark(dark);
            if (rightGroup != null) rightGroup.setDark(dark);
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
            leftCircle = null;
            rightGroup = null;
            composerPill = null;
            activeHeader = null;
        }

        private boolean isDark() {
            int mode = activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            return mode == Configuration.UI_MODE_NIGHT_YES;
        }
    }
}
