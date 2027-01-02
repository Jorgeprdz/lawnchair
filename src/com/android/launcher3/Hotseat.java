/*
 * Copyright (C) 2011 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Modifications copyright 2025 Lawnchair
 */

package com.android.launcher3;

import static android.view.View.MeasureSpec.makeMeasureSpec;

import static com.android.launcher3.LauncherAnimUtils.VIEW_TRANSLATE_X;
import static com.android.launcher3.util.MultiTranslateDelegate.INDEX_BUBBLE_ADJUSTMENT_ANIM;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.ViewDebug;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.IntDef;
import androidx.annotation.Nullable;

import com.android.launcher3.accessibility.DragAndDropAccessibilityDelegate;
import com.android.launcher3.celllayout.CellLayoutLayoutParams;
import com.android.launcher3.graphics.OneUiGlassBackground;
import com.android.launcher3.graphics.SamsungGlassBlur;
import com.android.launcher3.graphics.WallpaperBackdropView;
import com.android.launcher3.pageindicators.PageIndicatorDots;
import com.android.launcher3.util.HorizontalInsettableView;
import com.android.launcher3.util.MultiPropertyFactory;
import com.android.launcher3.util.MultiPropertyFactory.MultiProperty;
import com.android.launcher3.util.MultiTranslateDelegate;
import com.android.launcher3.util.MultiValueAlpha;
import com.android.launcher3.views.ActivityContext;

import com.example.liquidglass.GlassMaterial;
import com.example.liquidglass.LiquidGlassView;

import java.io.PrintWriter;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

import com.android.launcher3.folder.FolderIcon;

import app.lawnchair.hotseat.DisabledHotseat;
import app.lawnchair.hotseat.HotseatMode;
import app.lawnchair.hotseat.HotseatPagedView;
import app.lawnchair.hotseat.LawnchairHotseat;
import app.lawnchair.oneui.OneUiGlassPreferences;
import app.lawnchair.oneui.OneUiGlassStyle;
import app.lawnchair.oneui.OneUiSearchBarPosition;
import app.lawnchair.preferences.PreferenceManager;
import app.lawnchair.preferences2.PreferenceCacheExtensionsKt;
import app.lawnchair.preferences2.PreferenceManager2;

/**
 * View class that represents the bottom dock of the home screen.
 * Hosts a {@link app.lawnchair.hotseat.HotseatPagedView} of icon grids plus an optional QSB.
 */
public class Hotseat extends FrameLayout implements Insettable {

    public static final int ALPHA_CHANNEL_TASKBAR_ALIGNMENT = 0;
    public static final int ALPHA_CHANNEL_PREVIEW_RENDERER = 1;
    public static final int ALPHA_CHANNEL_TASKBAR_STASH = 2;
    public static final int ALPHA_CHANNEL_ASSISTANT_VISIBILITY = 3;
    public static final int ALPHA_CHANNEL_CHANNELS_COUNT = 4;

    @Retention(RetentionPolicy.RUNTIME)
    @IntDef({ALPHA_CHANNEL_TASKBAR_ALIGNMENT, ALPHA_CHANNEL_PREVIEW_RENDERER,
            ALPHA_CHANNEL_TASKBAR_STASH, ALPHA_CHANNEL_ASSISTANT_VISIBILITY})
    public @interface HotseatQsbAlphaId {
    }

    public static final int ICONS_TRANSLATION_X_NAV_BAR_ALIGNMENT = 0;
    public static final int ICONS_TRANSLATION_X_CHANNELS_COUNT = 1;

    @Retention(RetentionPolicy.RUNTIME)
    @IntDef({ICONS_TRANSLATION_X_NAV_BAR_ALIGNMENT})
    public @interface IconsTranslationX {
    }

    // Ratio of empty space, qsb should take up to appear visually centered.
    public static final float QSB_CENTER_FACTOR = .325f;
    private static final int BUBBLE_BAR_ADJUSTMENT_ANIMATION_DURATION_MS = 250;
    private static final int DOCK_PAGE_INDICATOR_HEIGHT_DP = 8;

    @ViewDebug.ExportedProperty(category = "launcher")
    private boolean mHasVerticalHotseat;
    private Workspace<?> mWorkspace;
    private boolean mSendTouchToWorkspace;
    private boolean mSendTouchToPager;
    private final MultiValueAlpha mIconsAlphaChannels;
    private final MultiValueAlpha mQsbAlphaChannels;

    private @Nullable MultiProperty mQsbTranslationX;

    private final MultiPropertyFactory mIconsTranslationXFactory;

    private final View mQsb;
    private View mGlassSurface;
    private final WallpaperBackdropView mWallpaperBackdrop;
    private final FrameLayout mIconsContainer;
    private final HotseatPagedView mPagedView;
    private final PageIndicatorDots mPageIndicator;
    private final int mPageIndicatorHeight;

    private final ActivityContext mActivity;

    private final Rect mDockContents = new Rect();
    private final Rect mDockItem = new Rect();
    private WallpaperBackdropView mPreviewWall;
    private int mPreviewTransparency = -1;
    private int mPreviewBlur = -1;
    private int mGlassInsetLeft;
    private int mGlassInsetTop;
    private int mGlassInsetRight;
    private int mGlassInsetBottom;
    private float mGlassCornerRadius;
    private int mGlassColor;
    private int mGlassStyle = OneUiGlassStyle.OFF;
    private int mGlassIntensity = Integer.MIN_VALUE;
    private int mGlassNightMode = Integer.MIN_VALUE;

    PreferenceManager2 preferenceManager2;
    PreferenceManager preferenceManager;

    public Hotseat(Context context) {
        this(context, null);
    }

    public Hotseat(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public Hotseat(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
        mActivity = ActivityContext.lookupContext(context);

        mGlassSurface = createGlassSurface(context, false);
        mGlassSurface.setVisibility(GONE);

        mWallpaperBackdrop = new WallpaperBackdropView(context);
        mWallpaperBackdrop.setClickable(false);
        mWallpaperBackdrop.setFocusable(false);
        mWallpaperBackdrop.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        mWallpaperBackdrop.setInvalidationTarget(mGlassSurface);
        mWallpaperBackdrop.setVisibility(GONE);
        addView(mWallpaperBackdrop, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        addView(mGlassSurface, new LayoutParams(1, 1));
        OneUiGlassPreferences.Surface.DOCK.observe(this, this::updateGlassSurface);

        preferenceManager2 = PreferenceManager2.getInstance(context);
        preferenceManager = PreferenceManager.getInstance(context);
        HotseatMode hotseatMode = PreferenceCacheExtensionsKt.firstCached(preferenceManager2.getHotseatMode());
        var hotseatEnabled = PreferenceCacheExtensionsKt.firstCached(preferenceManager2.isHotseatEnabled());

        if (!hotseatEnabled) {
            hotseatMode = DisabledHotseat.INSTANCE;
        }

        if (!hotseatMode.isAvailable(context)) {
            // The current hotseat mode is not available,
            // setting the hotseat mode to one that is always available
            hotseatMode = LawnchairHotseat.INSTANCE;
            com.patrykmichalik.opto.core.PreferenceExtensionsKt.setBlocking(preferenceManager2.getHotseatMode(), hotseatMode);
        }
        if (hotseatMode != app.lawnchair.hotseat.PixelSearchHotseat.INSTANCE
                && mActivity instanceof Launcher) {
            app.lawnchair.qsb.PixelSearchQsbFragment.release(context);
        }
        int layoutId = hotseatMode.getLayoutResourceId();

        mIconsContainer = new FrameLayout(context);
        mIconsContainer.setLayoutParams(new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        mIconsContainer.setClipChildren(false);
        mIconsContainer.setClipToPadding(false);
        addView(mIconsContainer);

        mPagedView = new HotseatPagedView(context);
        mPagedView.setLayoutParams(new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        mIconsContainer.addView(mPagedView);

        mPageIndicatorHeight = Math.round(
                DOCK_PAGE_INDICATOR_HEIGHT_DP * getResources().getDisplayMetrics().density);
        mPageIndicator = new PageIndicatorDots(context);
        LayoutParams indicatorLp = new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, mPageIndicatorHeight);
        indicatorLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        mPageIndicator.setLayoutParams(indicatorLp);
        mPageIndicator.setVisibility(GONE);
        mIconsContainer.addView(mPageIndicator);
        mPagedView.setPageIndicator(mPageIndicator);

        if (Flags.enableQsbOnHotseat()
                && hotseatMode != app.lawnchair.hotseat.PixelSearchHotseat.INSTANCE) {
            mQsb = LayoutInflater.from(context).inflate(R.layout.qsb_container_hotseat, this,
                    false);
        } else {
            mQsb = LayoutInflater.from(context).inflate(layoutId, this,
                    false);
        }

        addView(mQsb);

        // Create an initial page so alpha/translation channels have a target during construction.
        mPagedView.resetPages(false, null, mActivity.getDeviceProfile());

        mIconsAlphaChannels = new MultiValueAlpha(mIconsContainer, ALPHA_CHANNEL_CHANNELS_COUNT);
        mIconsAlphaChannels.setUpdateVisibility(true);
        if (mQsb instanceof Reorderable qsbReorderable) {
            mQsbTranslationX = qsbReorderable.getTranslateDelegate()
                    .getTranslationX(MultiTranslateDelegate.INDEX_NAV_BAR_ANIM);
        }
        mIconsTranslationXFactory = new MultiPropertyFactory<>(mIconsContainer,
                VIEW_TRANSLATE_X, ICONS_TRANSLATION_X_CHANNELS_COUNT, Float::sum);
        mQsbAlphaChannels = new MultiValueAlpha(mQsb, ALPHA_CHANNEL_CHANNELS_COUNT);
        mQsbAlphaChannels.setUpdateVisibility(true);

        setUpBackground();
        setClipChildren(false);
        setClipToPadding(false);
    }

    private int getBackgroundMode() {
        int mode = PreferenceCacheExtensionsKt.firstCached(
                preferenceManager2.getHotseatBackgroundMode());
        if (mode < OneUiGlassStyle.OFF || mode > OneUiGlassStyle.FROSTY) {
            mode = preferenceManager.getHotseatBG().get()
                    ? OneUiGlassStyle.SOLID
                    : OneUiGlassStyle.OFF;
        }
        return OneUiGlassPreferences.resolveDockStyle(getContext(), mode);
    }

    private final java.util.function.Consumer<Boolean> mBlurEnabledListener =
            enabled -> setUpBackground();
    private android.view.WindowManager mBlurWindowManager;

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (android.os.Build.VERSION.SDK_INT >= 31
                && OneUiGlassStyle.isGlass(getBackgroundMode())) {
            mBlurWindowManager = getContext().getSystemService(android.view.WindowManager.class);
            if (mBlurWindowManager != null) {
                mBlurWindowManager.addCrossWindowBlurEnabledListener(mBlurEnabledListener);
            }
        }
        setUpBackground();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (android.os.Build.VERSION.SDK_INT >= 31 && mBlurWindowManager != null) {
            mBlurWindowManager.removeCrossWindowBlurEnabledListener(mBlurEnabledListener);
            mBlurWindowManager = null;
        }
        SamsungGlassBlur.clear(mGlassSurface);
        mGlassSurface.setBackground(null);
        mGlassSurface.setVisibility(GONE);
        if (getBackground() != null) getBackground().setVisible(false, false);
        setBackground(null);
        super.onDetachedFromWindow();
    }

    private void setUpBackground() {
        if (getBackground() != null) getBackground().setVisible(false, false);
        int mode = getBackgroundMode();
        if (mode == OneUiGlassStyle.OFF) {
            disableGlassSurface();
            setBackground(null);
            return;
        }

        var bgColor = PreferenceCacheExtensionsKt.firstCached(
                preferenceManager2.getHotseatBackgroundColor());
        var transparency = preferenceManager.getHotseatBGAlpha().get();
        var alphaValue = (transparency * 255) / 100;
        var baseColor = bgColor.getColorPreferenceEntry().getLightColor().invoke(getContext());
        var finalColor = Color.argb(alphaValue, Color.red(baseColor), Color.green(baseColor),
                Color.blue(baseColor));
        int insetHorizontalLeft = preferenceManager.getHotseatBGHorizontalInsetLeft().get();
        int insetHorizontalRight = preferenceManager.getHotseatBGHorizontalInsetRight().get();
        int insetVerticalTop = preferenceManager.getHotseatBGVerticalInsetTop().get();
        int insetVerticalBottom = preferenceManager.getHotseatBGVerticalInsetBottom().get();
        float cornerRadiusDp = PreferenceCacheExtensionsKt.firstCached(
                preferenceManager2.getHotseatBackgroundCornerRadius());
        float cornerRadius = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                cornerRadiusDp,
                getResources().getDisplayMetrics());

        if (OneUiGlassStyle.isGlass(mode)) {
            setBackground(null);
            mGlassInsetLeft = insetHorizontalLeft;
            mGlassInsetRight = insetHorizontalRight;
            mGlassInsetTop = insetVerticalTop;
            mGlassInsetBottom = insetVerticalBottom;
            mGlassCornerRadius = cornerRadius;
            mGlassColor = finalColor;
            mGlassStyle = mode;
            mWallpaperBackdrop.setVisibility(GONE);
            updateGlassSurface();
            requestLayout();
            return;
        }

        disableGlassSurface();
        GradientDrawable background = new GradientDrawable();
        background.setColor(finalColor);
        background.setCornerRadius(cornerRadius);
        InsetDrawable bg = new InsetDrawable(background,
                insetHorizontalLeft, insetVerticalTop, insetHorizontalRight, insetVerticalBottom);
        setBackground(bg);
    }

    /** Re-reads dock glass preferences without recreating Launcher or its hosted widgets. */
    public void refreshGlassPreferences() {
        if (!isAttachedToWindow()) return;
        setUpBackground();
        invalidate();
    }

    private void updateGlassSurface() {
        if (!OneUiGlassStyle.isGlass(mGlassStyle)) {
            disableGlassSurface();
            return;
        }
        ensureGlassSurfaceRenderer(OneUiGlassStyle.OFF);
        applyGlassClip(mGlassSurface);
        if (mPreviewTransparency >= 0) {
            // Window blur samples the settings window, not the preview behind the dock.
            // Blur just the cached wallpaper crop and keep the icons sharp.
            mWallpaperBackdrop.setVisibility(VISIBLE);
            mWallpaperBackdrop.configureGlassBlur(mPreviewBlur * 3f, mGlassCornerRadius,
                    0, 0, 0, 0, true);
            int alpha = 255 - (mPreviewTransparency * 255 + 50) / 100;
            mGlassSurface.setBackgroundColor((mGlassColor & 0x00ffffff) | (alpha << 24));
        } else {
            SamsungGlassBlur.applySurface(mGlassSurface, OneUiGlassPreferences.Surface.DOCK,
                    mGlassColor, mGlassCornerRadius);
        }
        mGlassSurface.setVisibility(VISIBLE);
        mGlassIntensity = OneUiGlassPreferences.Surface.DOCK.blur(getContext());
        mGlassNightMode = getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
    }

    private void refreshGlassSurfaceIfNeeded() {
        if (!OneUiGlassStyle.isGlass(mGlassStyle) || mGlassSurface.getVisibility() != VISIBLE) {
            return;
        }
        int intensity = OneUiGlassPreferences.Surface.DOCK.blur(getContext());
        int nightMode = getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        if (intensity != mGlassIntensity || nightMode != mGlassNightMode) updateGlassSurface();
    }

    private void disableGlassSurface() {
        SamsungGlassBlur.clear(mGlassSurface);
        mGlassSurface.setBackground(null);
        mGlassSurface.setVisibility(GONE);
        mWallpaperBackdrop.clearGlassBlur();
        mWallpaperBackdrop.setVisibility(GONE);
        mGlassStyle = OneUiGlassStyle.OFF;
        mGlassIntensity = Integer.MIN_VALUE;
        mGlassNightMode = Integer.MIN_VALUE;
    }

    private static boolean usesGpuWallpaperBlur(int style) {
        return android.os.Build.VERSION.SDK_INT >= 31
                && OneUiGlassStyle.usesDockBackdropView(style);
    }

    private static boolean usesLiquidGlassRenderer(int style) {
        return android.os.Build.VERSION.SDK_INT >= 33
                && OneUiGlassStyle.usesLiquidGlassRenderer(style);
    }

    private static View createGlassSurface(Context context, boolean liquidGlass) {
        View surface = liquidGlass ? new LiquidGlassView(context) : new View(context);
        surface.setClickable(false);
        surface.setFocusable(false);
        surface.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return surface;
    }

    /** Keep LiquidGlassView's own lens renderer out of Frosty and Crystal surfaces. */
    private void ensureGlassSurfaceRenderer(int style) {
        boolean needsLiquidRenderer = usesLiquidGlassRenderer(style);
        if ((mGlassSurface instanceof LiquidGlassView) == needsLiquidRenderer) return;

        int childIndex = indexOfChild(mGlassSurface);
        LayoutParams layoutParams = (LayoutParams) mGlassSurface.getLayoutParams();
        SamsungGlassBlur.clear(mGlassSurface);
        removeView(mGlassSurface);
        mGlassSurface = createGlassSurface(getContext(), needsLiquidRenderer);
        mWallpaperBackdrop.setInvalidationTarget(mGlassSurface);
        addView(mGlassSurface, childIndex, layoutParams);
    }

    private void configureWallpaperBackdrop(int intensity) {
        boolean frosty = mGlassStyle == OneUiGlassStyle.FROSTY;
        float strength = Math.max(0f, Math.min(100, intensity)) / 100f;
        float density = getResources().getDisplayMetrics().density;
        float radiusDp = frosty ? 16f + 14f * strength : 8f + 8f * strength;
        float blurRadius = usesLiquidGlassRenderer(mGlassStyle) ? 0f : radiusDp * density;
        // Hotseat fills the launcher root. Keep the wallpaper mirror clipped to the dock so its
        // full-screen snapshot cannot paint over Workspace or cover its touch targets.
        if (frosty) {
            // The mirror uses exactly the overlay bounds. Avoid applying its insets twice.
            mWallpaperBackdrop.configureGlassBlur(blurRadius, mGlassCornerRadius, 0, 0, 0, 0, true);
            return;
        }
        mWallpaperBackdrop.configureGlassBlur(blurRadius, mGlassCornerRadius,
                mGlassInsetLeft, mGlassInsetTop, mGlassInsetRight, mGlassInsetBottom,
                true);
    }

    private void configureLiquidGlass(LiquidGlassView glass, int intensity) {
        boolean dark = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        float strength = Math.max(0f, Math.min(100, intensity)) / 100f;
        float density = getResources().getDisplayMetrics().density;

        glass.setBackdropSource(mWallpaperBackdrop);
        glass.setEnableDynamicBackground(false);
        glass.setEnableBackdropBlur(true);
        glass.setEnableAdaptiveTint(false);
        glass.setEnableEdgeHighlight(true);
        glass.setEdgeHighlightOpacity(13f);
        glass.setEnableChromaticDispersion(true);
        glass.setDispersionStrength(0.05f);
        glass.setMaterial(GlassMaterial.CLEAR);
        glass.setOverLight(!dark);
        glass.setCornerRadius(mGlassCornerRadius);
        glass.setBlurAmount(strength * 0.36f);
        glass.setSaturation(100f);
        glass.setBevelWidth(15f * density);
        glass.setRefractionHeight(34f * density);
        glass.setRefractionOutward(false);
        glass.setRefractionNoFold(false);
        glass.setRefractionFalloff(0f);
        glass.setEdgeSoftness(3f * density);
        glass.setGlassTint(resolveLiquidGlassTint(dark), strength * 0.10f);
    }

    private int resolveLiquidGlassTint(boolean dark) {
        float blend = dark ? 0.04f : 0.08f;
        int target = dark ? Color.BLACK : Color.WHITE;
        return Color.rgb(
                Math.round(Color.red(mGlassColor)
                        + (Color.red(target) - Color.red(mGlassColor)) * blend),
                Math.round(Color.green(mGlassColor)
                        + (Color.green(target) - Color.green(mGlassColor)) * blend),
                Math.round(Color.blue(mGlassColor)
                        + (Color.blue(target) - Color.blue(mGlassColor)) * blend));
    }

    private Drawable createGlassOverlay(int intensity) {
        boolean dark = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        float strength = Math.max(0f, Math.min(100, intensity)) / 100f;
        if (mGlassStyle == OneUiGlassStyle.FROSTY) {
            return OneUiGlassBackground.createFrostyBackdropOverlay(
                    this, mGlassColor, mGlassCornerRadius, intensity);
        }
        float blend = dark ? 0.05f : 0.10f;
        int sourceR = Color.red(mGlassColor);
        int sourceG = Color.green(mGlassColor);
        int sourceB = Color.blue(mGlassColor);
        int target = Color.rgb(
                Math.min(255, sourceR + Math.round((255 - sourceR) * 0.10f)),
                Math.min(255, sourceG + Math.round((255 - sourceG) * 0.04f)),
                Math.max(0, sourceB - Math.round(sourceB * 0.06f)));
        int tint = Color.rgb(
                Math.round(Color.red(mGlassColor)
                        + (Color.red(target) - Color.red(mGlassColor)) * blend),
                Math.round(Color.green(mGlassColor)
                        + (Color.green(target) - Color.green(mGlassColor)) * blend),
                Math.round(Color.blue(mGlassColor)
                        + (Color.blue(target) - Color.blue(mGlassColor)) * blend));
        int alpha = Math.round((0.04f + 0.08f * strength) * 255f);
        GradientDrawable overlay = new GradientDrawable();
        overlay.setColor(Color.argb(alpha, Color.red(tint), Color.green(tint), Color.blue(tint)));
        overlay.setCornerRadius(mGlassCornerRadius);
        return overlay;
    }

    public boolean hasFrostedDock() {
        return usesFloatingDock(mActivity.getDeviceProfile());
    }

    private boolean usesFloatingDock(DeviceProfile dp) {
        return mGlassStyle == OneUiGlassStyle.FROSTY && !dp.isVerticalBarLayout()
                && !dp.isQsbInline;
    }

    private int dockMargin(int width) {
        return Math.max(0, Math.round(width * 0.014f));
    }

    private int dockPadding() {
        return Math.round(8f * getResources().getDisplayMetrics().density);
    }

    /** Applies unsaved controls only to the renderer owned by the settings screen. */
    public void previewDock(int left, int top, int right, int bottom, float radiusDp,
            int transparency, int blur) {
        if (mPreviewWall == null) {
            ViewGroup root = mActivity.getDragLayer();
            mPreviewWall = new WallpaperBackdropView(getContext());
            mPreviewWall.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            mPreviewWall.setPreviewRoot(root);
            root.addView(mPreviewWall, 0);
            mWallpaperBackdrop.setPreviewRoot(root);
            SamsungGlassBlur.clear(mGlassSurface);
        }
        if (!OneUiGlassStyle.isGlass(mGlassStyle)) return;
        mGlassInsetLeft = left;
        mGlassInsetTop = top;
        mGlassInsetRight = right;
        mGlassInsetBottom = bottom;
        mGlassCornerRadius = radiusDp * getResources().getDisplayMetrics().density;
        mPreviewTransparency = transparency;
        mPreviewBlur = blur;
        updateGlassSurface();
        requestLayout();
    }

    // Use the artwork, not the much larger touch targets, as the limit of the capsule.
    private void getDockContentBounds(Rect bounds) {
        bounds.setEmpty();
        CellLayout page = mPagedView.getCurrentCellLayout();
        if (page != null) {
            ShortcutAndWidgetContainer icons = page.getShortcutsAndWidgets();
            for (int i = 0; i < icons.getChildCount(); i++) {
                View child = icons.getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                if (child instanceof BubbleTextView icon) {
                    icon.getIconBounds(mDockItem);
                    // Launcher wraps the visible icon in transparent normalization padding.
                    int inset = Math.round(mDockItem.width()
                            * (1f - com.android.launcher3.icons.IconNormalizer.ICON_VISIBLE_AREA_FACTOR) / 2f);
                    mDockItem.inset(inset, inset);
                    if (icon.getText().length() > 0 && icon.getCurrentTextColor() >>> 24 != 0
                            && icon.getTextSize() > 0 && icon.getLayout() != null
                            && icon.getLayout().getLineCount() > 0) {
                        android.text.Layout label = icon.getLayout();
                        int line = label.getLineCount() - 1;
                        mDockItem.union((int) label.getLineLeft(0) + icon.getPaddingLeft(),
                                icon.getBaseline() + label.getLineAscent(0),
                                (int) Math.ceil(label.getLineRight(0)) + icon.getPaddingLeft(),
                                icon.getBaseline() + label.getLineBottom(line) - label.getLineBaseline(0));
                    }
                } else {
                    int size = Math.min(mActivity.getDeviceProfile().iconSizePx, child.getWidth());
                    int x = (child.getWidth() - size) / 2;
                    mDockItem.set(x, child.getPaddingTop(), x + size, child.getPaddingTop() + size);
                }
                offsetDescendantRectToMyCoords(child, mDockItem);
                bounds.union(mDockItem);
            }
        }
        if (mQsb.getParent() == this && mQsb.getVisibility() == VISIBLE) {
            bounds.union(mQsb.getLeft(), mQsb.getTop(), mQsb.getRight(), mQsb.getBottom());
        }
        if (mPageIndicator.getVisibility() == VISIBLE) {
            mDockItem.set(0, 0, mPageIndicator.getWidth(), mPageIndicator.getHeight());
            offsetDescendantRectToMyCoords(mPageIndicator, mDockItem);
            bounds.union(mDockItem);
        }
    }

    private static int shrink(int available, int percent) {
        return Math.round(Math.max(0, available) * Math.min(100, Math.max(0, percent)) / 100f);
    }

    private void layoutGlassSurface(int width, int height) {
        if (mGlassSurface.getVisibility() != VISIBLE) return;
        int margin = usesFloatingDock(mActivity.getDeviceProfile()) ? dockMargin(width) : 0;
        int top = mQsb.getParent() == this ? 0 : Math.max(0, mIconsContainer.getTop() - dockPadding());
        getDockContentBounds(mDockContents);
        int left = margin;
        int right = width - margin;
        int bottom = height;
        if (!mDockContents.isEmpty()) {
            left += shrink(mDockContents.left - left, mGlassInsetLeft);
            top += shrink(mDockContents.top - top, mGlassInsetTop);
            right -= shrink(right - mDockContents.right, mGlassInsetRight);
            bottom -= shrink(bottom - mDockContents.bottom, mGlassInsetBottom);
        }
        mGlassSurface.layout(left, top, right, bottom);
        if (mPreviewWall != null || mGlassStyle == OneUiGlassStyle.FROSTY) {
            mWallpaperBackdrop.layout(left, top, right, bottom);
        }
        applyGlassClip(mGlassSurface);
    }

    /** Every layer of the material must share the same rounded clip; otherwise the rectangular
     * backdrop leaks out behind the rounded tint/edge layers. */
    private void applyGlassClip(View view) {
        if (view == null) return;
        final float radius = mGlassCornerRadius;
        view.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline outline) {
                outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
            }
        });
        view.setClipToOutline(true);
        view.invalidateOutline();
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        refreshGlassSurfaceIfNeeded();
        super.dispatchDraw(canvas);
    }

    /** Provides translation X for hotseat icons for the channel. */
    public MultiProperty getIconsTranslationX(@IconsTranslationX int channelId) {
        return mIconsTranslationXFactory.get(channelId);
    }

    /** Provides translation X for hotseat Qsb. */
    @Nullable
    public MultiProperty getQsbTranslationX() {
        return mQsbTranslationX;
    }

    public HotseatPagedView getPagedView() {
        return mPagedView;
    }

    /** Returns the CellLayout for the given dock page. */
    @Nullable
    public CellLayout getPageAt(int page) {
        return mPagedView.getPageAt(page);
    }

    /** Returns the currently visible dock page layout. */
    @Nullable
    public CellLayout getCurrentPageLayout() {
        return mPagedView.getCurrentCellLayout();
    }

    /** Returns all dock page layouts. */
    public CellLayout[] getPageLayouts() {
        int count = mPagedView.getPageCount();
        CellLayout[] pages = new CellLayout[count];
        for (int i = 0; i < count; i++) {
            pages[i] = mPagedView.getPageAt(i);
        }
        return pages;
    }

    /** Whether {@code layout} is one of this hotseat's page CellLayouts. */
    public boolean isHotseatPage(View layout) {
        if (!(layout instanceof CellLayout)) {
            return false;
        }
        return layout.getParent() == mPagedView;
    }

    /**
     * Lawnchair: Icon swipe gesture feature -- mirrors
     * {@link Workspace#isTouchOnIconWithSwipeGesture}, so touch controllers back off a dock
     * icon's own swipe gesture (e.g. a cover-mode folder) the same way they already do for one
     * on the workspace. {@code dragLayerX}/{@code dragLayerY} are in the activity's drag layer
     * coordinate space.
     */
    public boolean isTouchOnIconWithSwipeGesture(float dragLayerX, float dragLayerY, boolean vertical) {
        for (CellLayout page : getPageLayouts()) {
            if (page == null) {
                continue;
            }
            float[] coord = new float[]{dragLayerX, dragLayerY};
            mActivity.getDragLayer().mapCoordInSelfToDescendant(page, coord);
            if (!Utilities.pointInView(page, coord[0], coord[1], 0)) {
                continue;
            }
            View touchedIcon = Workspace.findIconInCellLayout(page, coord[0], coord[1]);
            if (touchedIcon instanceof BubbleTextView bubbleTextView) {
                return vertical
                        ? bubbleTextView.hasConfiguredVerticalIconSwipeGesture()
                        : bubbleTextView.hasConfiguredHorizontalIconSwipeGesture();
            }
            if (touchedIcon instanceof FolderIcon folderIcon && vertical) {
                return folderIcon.hasConfiguredVerticalIconSwipeGesture();
            }
            return false;
        }
        return false;
    }

    /**
     * Returns orientation specific cell X given invariant order in the hotseat
     */
    public int getCellXFromOrder(int rank) {
        if (mHasVerticalHotseat) {
            return 0;
        }
        DeviceProfile dp = mActivity.getDeviceProfile();
        int numColumns = dp.numShownHotseatIcons;
        int localRank = getLocalRank(rank, dp);
        return localRank % numColumns;
    }

    /**
     * Returns orientation specific cell Y given invariant order in the hotseat
     */
    public int getCellYFromOrder(int rank) {
        if (mHasVerticalHotseat) {
            CellLayout page = getCurrentPageLayout();
            int countY = page != null ? page.getCountY() : mActivity.getDeviceProfile().numShownHotseatIcons;
            return countY - (rank + 1);
        }
        DeviceProfile dp = mActivity.getDeviceProfile();
        int numColumns = dp.numShownHotseatIcons;
        int localRank = getLocalRank(rank, dp);
        return localRank / numColumns;
    }

    /** Returns the dock page index for a global hotseat rank. */
    public int getPageFromOrder(int rank) {
        if (mHasVerticalHotseat) {
            return 0;
        }
        DeviceProfile dp = mActivity.getDeviceProfile();
        int slotsPerPage = Math.max(1, dp.numShownHotseatIcons * dp.numHotseatRows);
        return rank / slotsPerPage;
    }

    private static int getLocalRank(int rank, DeviceProfile dp) {
        int slotsPerPage = Math.max(1, dp.numShownHotseatIcons * dp.numHotseatRows);
        return rank % slotsPerPage;
    }

    boolean isHasVerticalHotseat() {
        return mHasVerticalHotseat;
    }

    public void resetLayout(boolean hasVerticalHotseat) {
        ActivityContext activityContext = ActivityContext.lookupContext(getContext());
        boolean bubbleBarEnabled = activityContext.isBubbleBarEnabled();
        boolean hasBubbles = activityContext.hasBubbles();
        mHasVerticalHotseat = hasVerticalHotseat;
        DeviceProfile dp = mActivity.getDeviceProfile();

        mPagedView.resetPages(hasVerticalHotseat, mWorkspace, dp);

        if (bubbleBarEnabled) {
            for (CellLayout page : getPageLayouts()) {
                if (dp.shouldAdjustHotseatForBubbleBar(getContext(), hasBubbles)) {
                    page.getShortcutsAndWidgets().setTranslationProvider(
                            cellX -> dp.getHotseatAdjustedTranslation(getContext(), cellX));
                } else {
                    page.getShortcutsAndWidgets().setTranslationProvider(null);
                }
            }
            if (mQsb instanceof HorizontalInsettableView) {
                HorizontalInsettableView insettableQsb = (HorizontalInsettableView) mQsb;
                if (dp.shouldAdjustHotseatForBubbleBar(getContext(), hasBubbles)) {
                    final float insetFraction = (float) dp.iconSizePx / dp.hotseatQsbWidth;
                    mQsb.post(() -> insettableQsb.setHorizontalInsets(insetFraction));
                } else {
                    insettableQsb.setHorizontalInsets(0);
                }
            }
        }
    }

    /**
     * Adjust the hotseat icons for the bubble bar.
     */
    public void adjustForBubbleBar(boolean isBubbleBarVisible) {
        DeviceProfile dp = mActivity.getDeviceProfile();
        boolean shouldAdjust = isBubbleBarVisible
                && dp.shouldAdjustHotseatOrQsbForBubbleBar(getContext());
        boolean shouldAdjustHotseat = shouldAdjust
                && dp.shouldAlignBubbleBarWithHotseat();
        AnimatorSet animatorSet = new AnimatorSet();
        for (CellLayout page : getPageLayouts()) {
            ShortcutAndWidgetContainer icons = page.getShortcutsAndWidgets();
            if (shouldAdjustHotseat) {
                icons.setTranslationProvider(
                        cellX -> dp.getHotseatAdjustedTranslation(getContext(), cellX));
            } else {
                icons.setTranslationProvider(null);
            }
            for (int i = 0; i < icons.getChildCount(); i++) {
                View child = icons.getChildAt(i);
                if (child.getLayoutParams() instanceof CellLayoutLayoutParams lp) {
                    float tx = shouldAdjustHotseat
                            ? dp.getHotseatAdjustedTranslation(getContext(), lp.getCellX()) : 0;
                    if (child instanceof Reorderable) {
                        MultiTranslateDelegate mtd = ((Reorderable) child).getTranslateDelegate();
                        animatorSet.play(
                                mtd.getTranslationX(INDEX_BUBBLE_ADJUSTMENT_ANIM).animateToValue(tx));
                    } else {
                        animatorSet.play(ObjectAnimator.ofFloat(child, VIEW_TRANSLATE_X, tx));
                    }
                }
            }
        }
        boolean shouldAdjustQsb =
                shouldAdjustHotseat || (shouldAdjust && dp.shouldAlignBubbleBarWithQSB());
        if (mQsb instanceof HorizontalInsettableView horizontalInsettableQsb) {
            final float currentInsetFraction = horizontalInsettableQsb.getHorizontalInsets();
            final float targetInsetFraction = shouldAdjustQsb
                    ? (float) dp.iconSizePx / dp.hotseatQsbWidth : 0;
            ValueAnimator qsbAnimator =
                    ValueAnimator.ofFloat(currentInsetFraction, targetInsetFraction);
            qsbAnimator.addUpdateListener(animation -> {
                float insetFraction = (float) animation.getAnimatedValue();
                horizontalInsettableQsb.setHorizontalInsets(insetFraction);
            });
            animatorSet.play(qsbAnimator);
        }
        animatorSet.setDuration(BUBBLE_BAR_ADJUSTMENT_ANIMATION_DURATION_MS).start();
    }

    @Override
    public void setInsets(Rect insets) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) getLayoutParams();
        DeviceProfile grid = mActivity.getDeviceProfile();

        if (grid.isVerticalBarLayout()) {
            mQsb.setVisibility(View.GONE);
            mPageIndicator.setVisibility(GONE);
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            if (grid.isSeascape()) {
                lp.gravity = Gravity.LEFT;
                lp.width = grid.hotseatBarSizePx + insets.left;
            } else {
                lp.gravity = Gravity.RIGHT;
                lp.width = grid.hotseatBarSizePx + insets.right;
            }
        } else {
            mQsb.setVisibility(View.VISIBLE);
            lp.gravity = Gravity.BOTTOM;
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.height = grid.hotseatBarSizePx;
        }

        Rect padding = grid.getHotseatLayoutPadding(getContext());
        setPadding(padding.left, padding.top, padding.right, padding.bottom);
        setLayoutParams(lp);
        InsettableFrameLayout.dispatchInsets(this, insets);
    }

    public void setWorkspace(Workspace<?> w) {
        mWorkspace = w;
        for (CellLayout page : getPageLayouts()) {
            page.setCellLayoutContainer(w);
        }
    }

    /** Extra height belongs to the search bar, never to the widget's weighted space. */
    static final class SearchHeader extends LinearLayout {
        final int searchHeight;

        SearchHeader(View widget, View search, int height) {
            super(widget.getContext());
            searchHeight = height;
            setOrientation(VERTICAL);
            addView(widget, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
            addView(search, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, height));
        }
    }

    /** The first page owns the bar in this mode, including its touch and scroll bounds. */
    public View withSearchBelowWidget(View widget) {
        DeviceProfile dp = mActivity.getDeviceProfile();
        if (!dp.hasSearchBelowSummary()) {
            return widget;
        }

        // A preview can bind the model again with a new first page and the same hotseat.
        if (mQsb.getParent() instanceof ViewGroup owner) {
            owner.removeView(mQsb);
        }
        return new SearchHeader(widget, mQsb, dp.getHotseatProfile().getQsbHeight());
    }

    private boolean isTouchOnQsb(MotionEvent ev) {
        if (mQsb == null || mQsb.getParent() != this || mQsb.getVisibility() != VISIBLE) {
            return false;
        }
        float x = ev.getX();
        float y = ev.getY();
        return x >= mQsb.getLeft() && x < mQsb.getRight()
                && y >= mQsb.getTop() && y < mQsb.getBottom();
    }

    private MotionEvent obtainPagerEvent(MotionEvent ev) {
        MotionEvent pagerEv = MotionEvent.obtain(ev);
        pagerEv.offsetLocation(-mIconsContainer.getLeft() - mPagedView.getLeft(),
                -mIconsContainer.getTop() - mPagedView.getTop());
        return pagerEv;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        int yThreshold = getMeasuredHeight() - getPaddingBottom();
        if (ev.getY() > yThreshold || isTouchOnQsb(ev)) {
            return false;
        }

        // Multi-page dock: own the icon-band stream and dispatch it to the pager so empty
        // pages can still scroll (same pattern as single-page workspace forwarding).
        if (mPagedView.isPagingEnabled()) {
            final int action = ev.getAction() & MotionEvent.ACTION_MASK;
            if (action == MotionEvent.ACTION_DOWN) {
                mSendTouchToPager = true;
                mSendTouchToWorkspace = false;
            }
            return mSendTouchToPager;
        }

        // Single-page dock: forward horizontal swipes to workspace.
        if (mWorkspace != null) {
            mSendTouchToWorkspace = mWorkspace.onInterceptTouchEvent(ev);
            return mSendTouchToWorkspace;
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (mSendTouchToPager) {
            MotionEvent pagerEv = obtainPagerEvent(event);
            boolean handled = mPagedView.dispatchTouchEvent(pagerEv);
            pagerEv.recycle();
            final int action = event.getAction() & MotionEvent.ACTION_MASK;
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                mSendTouchToPager = false;
            }
            return handled;
        }
        if (mSendTouchToWorkspace) {
            final int action = event.getAction();
            switch (action & MotionEvent.ACTION_MASK) {
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    mSendTouchToWorkspace = false;
            }
            return mWorkspace.onTouchEvent(event);
        }
        return false;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int widthSize = MeasureSpec.getSize(widthMeasureSpec);
        int heightSize = MeasureSpec.getSize(heightMeasureSpec);
        setMeasuredDimension(widthSize, heightSize);

        int paddingLeft = getPaddingLeft();
        int paddingRight = getPaddingRight();
        int paddingTop = getPaddingTop();
        int paddingBottom = getPaddingBottom();



        DeviceProfile dp = mActivity.getDeviceProfile();
        boolean showIndicator = mPagedView.isPagingEnabled() && !dp.isVerticalBarLayout();
        int indicatorSpace = showIndicator ? mPageIndicatorHeight : 0;

        int pagerWidth = widthSize - paddingLeft - paddingRight;
        int pagerHeight = heightSize - paddingTop - paddingBottom;
        mIconsContainer.measure(
                makeMeasureSpec(Math.max(0, pagerWidth), MeasureSpec.EXACTLY),
                makeMeasureSpec(Math.max(0, pagerHeight), MeasureSpec.EXACTLY));

        int pageHeight = Math.max(0, pagerHeight - indicatorSpace);
        mPagedView.measure(
                makeMeasureSpec(Math.max(0, pagerWidth), MeasureSpec.EXACTLY),
                makeMeasureSpec(pageHeight, MeasureSpec.EXACTLY));

        if (showIndicator) {
            mPageIndicator.measure(
                    makeMeasureSpec(Math.max(0, pagerWidth), MeasureSpec.EXACTLY),
                    makeMeasureSpec(mPageIndicatorHeight, MeasureSpec.EXACTLY));
        }

        int width;
        if (dp.isQsbInline) {
            width = dp.hotseatQsbWidth;
        } else {
            width = mPagedView.getMeasuredWidth();
        }

        if (usesFloatingDock(dp)) {
            int margin = dockMargin(widthSize);
            width = Math.min(width, widthSize - 2 * (margin + dockPadding()));
        }
        if (mQsb.getParent() != this) return;
        mQsb.measure(makeMeasureSpec(Math.max(0, width), MeasureSpec.EXACTLY),
                makeMeasureSpec(dp.getHotseatProfile().getQsbHeight(), MeasureSpec.EXACTLY));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int width = r - l;
        int height = b - t;
        int paddingLeft = getPaddingLeft();
        int paddingRight = getPaddingRight();
        int paddingTop = getPaddingTop();
        int paddingBottom = getPaddingBottom();

        DeviceProfile dp = mActivity.getDeviceProfile();
        int qsbHeight = dp.getHotseatProfile().getQsbHeight();
        int position = PreferenceCacheExtensionsKt.firstCached(
                preferenceManager2.getHotseatQsbPosition());
        boolean inDock = mQsb.getParent() == this;
        boolean qsbAtTop = inDock && !dp.isQsbInline
                && position == OneUiSearchBarPosition.ABOVE_DOCK;
        int qsbTop;
        int qsbBottom;
        if (dp.isQsbInline) {
            qsbTop = height - dp.getQsbOffsetY() - qsbHeight;
            qsbBottom = qsbTop + qsbHeight;
        } else if (qsbAtTop) {
            qsbTop = paddingTop;
            qsbBottom = qsbTop + qsbHeight;
        } else {
            qsbBottom = height - dp.getQsbOffsetY();
            qsbTop = qsbBottom - qsbHeight;
        }
        if (qsbAtTop && usesFloatingDock(dp) && mQsb.getVisibility() == VISIBLE) {
            int shift = Math.max(0, Math.min(dockPadding() - qsbTop,
                    height - paddingBottom - qsbBottom - dp.hotseatBorderSpace
                            - dp.iconSizePx));
            qsbTop += shift;
            qsbBottom += shift;
        }
        int iconTop = paddingTop;
        int iconBottom = Math.max(iconTop, height - paddingBottom);
        if (qsbAtTop) {
            iconTop = qsbBottom + dp.hotseatBorderSpace;
            qsbBottom = iconTop - 12;
            qsbTop = qsbBottom - qsbHeight;
        } else if (inDock && !dp.isQsbInline && mQsb.getVisibility() == VISIBLE) {
            // The profile already reserves space for the lower bar in paddingBottom.
            // Keep it above system gestures, even if the cell includes extra vertical padding.
            int bottomSpace = Math.max(dp.getQsbOffsetY(), dp.getInsets().bottom + dockPadding());
            int rowHeight = dp.hotseatCellHeightPx * dp.numHotseatRows;
            qsbBottom = Math.max(iconTop + qsbHeight, height - bottomSpace);
            qsbTop = qsbBottom - qsbHeight;
            int gap = Math.max(0, Math.min(dp.hotseatBorderSpace, qsbTop - iconTop - rowHeight));
            iconBottom = qsbTop - gap;
        } else if (!inDock) {
            // Keep the icons near the bottom when the bar belongs to the first page.
            iconBottom = Math.max(iconTop, height - dp.hotseatBarBottomSpacePx);
            iconTop = Math.max(iconTop, iconBottom - dp.hotseatCellHeightPx * dp.numHotseatRows);
        }
        iconBottom = Math.max(iconTop, iconBottom);
        mIconsContainer.layout(paddingLeft, iconTop, width - paddingRight, iconBottom);

        int containerWidth = mIconsContainer.getWidth();
        int containerHeight = mIconsContainer.getHeight();
        boolean showIndicator = mPagedView.isPagingEnabled() && !dp.isVerticalBarLayout();
        int indicatorSpace = showIndicator ? mPageIndicatorHeight : 0;

        mPagedView.layout(0, 0, containerWidth, Math.max(0, containerHeight - indicatorSpace));

        if (showIndicator) {
            int indicatorTop = containerHeight - mPageIndicatorHeight;
            mPageIndicator.layout(0, indicatorTop, containerWidth,
                    indicatorTop + mPageIndicatorHeight);
            mPageIndicator.setVisibility(VISIBLE);
        } else {
            mPageIndicator.setVisibility(GONE);
        }

        int qsbMeasuredWidth = mQsb.getMeasuredWidth();
        int left;
        if (dp.isQsbInline) {
            int qsbSpace = dp.hotseatBorderSpace;
            left = Utilities.isRtl(getResources()) ? r - getPaddingRight() + qsbSpace
                    : l + getPaddingLeft() - qsbMeasuredWidth - qsbSpace;
        } else {
            left = (width - qsbMeasuredWidth) / 2;
        }
        int right = left + qsbMeasuredWidth;

        // Offset only the widget after laying out the icon row. Pixel Search has transparent
        // padding and the visible icon artwork starts below the cell's top edge.
        if (qsbAtTop
                && mQsb.getVisibility() == VISIBLE) {
            int offsetDp = PreferenceCacheExtensionsKt.firstCached(
                    preferenceManager2.getDockSearchOffset());
            int offset = Math.round(offsetDp * getResources().getDisplayMetrics().density);
            int shift = Math.min(offset, Math.max(0, height - paddingBottom - qsbBottom));
            qsbTop += shift;
            qsbBottom += shift;
        }
        if (inDock) {
            mQsb.layout(left, qsbTop, right, qsbBottom);
            mQsb.setTranslationY(0f);
        }

        // The QSB may intentionally extend below the measured hotseat bounds. Keep the
        // Frosty/Liquid surface continuous with the search bar instead of clipping it at the
        // icon band. This uses the actual QSB geometry and therefore preserves all dock sliders.
        int surfaceHeight = inDock ? Math.max(height, qsbBottom) : height;
        if (mGlassStyle != OneUiGlassStyle.FROSTY) {
            mWallpaperBackdrop.layout(0, 0, width, surfaceHeight);
        }
        if (usesGpuWallpaperBlur(mGlassStyle) && mWallpaperBackdrop.getVisibility() == VISIBLE) {
            configureWallpaperBackdrop(OneUiGlassPreferences.getDockIntensity(
                    getContext(), mGlassStyle));
        }
        layoutGlassSurface(width, surfaceHeight);
    }

    /**
     * Sets the alpha value of the specified alpha channel of just our ShortcutAndWidgetContainer.
     */
    public void setIconsAlpha(float alpha, @HotseatQsbAlphaId int channelId) {
        getIconsAlpha(channelId).setValue(alpha);
    }

    /**
     * Sets the alpha value of just our QSB.
     */
    public void setQsbAlpha(float alpha, @HotseatQsbAlphaId int channelId) {
        getQsbAlpha(channelId).setValue(alpha);
    }

    /** Returns the alpha channel for ShortcutAndWidgetContainer */
    public MultiProperty getIconsAlpha(@HotseatQsbAlphaId int channelId) {
        return mIconsAlphaChannels.get(channelId);
    }

    /** Returns the alpha channel for Qsb */
    public MultiProperty getQsbAlpha(@HotseatQsbAlphaId int channelId) {
        return mQsbAlphaChannels.get(channelId);
    }

    /**
     * Returns the QSB inside hotseat
     */
    public View getQsb() {
        return mQsb;
    }

    /** Delegates to the current page's shortcuts container. */
    @Nullable
    public ShortcutAndWidgetContainer getShortcutsAndWidgets() {
        CellLayout page = getCurrentPageLayout();
        return page != null ? page.getShortcutsAndWidgets() : null;
    }

    /** Delegates accessibility drag helper to the current page. */
    @Nullable
    public DragAndDropAccessibilityDelegate getDragAndDropAccessibilityDelegate() {
        CellLayout page = getCurrentPageLayout();
        return page != null ? page.getDragAndDropAccessibilityDelegate() : null;
    }

    /** Dumps the Hotseat internal state */
    public void dump(String prefix, PrintWriter writer) {
        writer.println(prefix + "Hotseat:");
        writer.println(prefix + "\tpages: " + mPagedView.getPageCount()
                + " pagingEnabled=" + mPagedView.isPagingEnabled());
        mIconsAlphaChannels.dump(
                prefix + "\t",
                writer,
                "mIconsAlphaChannels",
                "ALPHA_CHANNEL_TASKBAR_ALIGNMENT",
                "ALPHA_CHANNEL_PREVIEW_RENDERER",
                "ALPHA_CHANNEL_TASKBAR_STASH");
        mQsbAlphaChannels.dump(
                prefix + "\t",
                writer,
                "mQsbAlphaChannels",
                "ALPHA_CHANNEL_TASKBAR_ALIGNMENT",
                "ALPHA_CHANNEL_PREVIEW_RENDERER",
                "ALPHA_CHANNEL_TASKBAR_STASH"
        );
    }

}
