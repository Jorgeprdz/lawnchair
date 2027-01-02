/*
 * Copyright (C) 2026 Lawnchair
 * Licensed under the Apache License, Version 2.0
 */
package com.android.launcher3.folder;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.util.AttributeSet;
import android.util.Log;
import android.view.View;
import android.widget.FrameLayout;

import com.android.launcher3.graphics.OneUiGlassBackground;
import com.android.launcher3.graphics.OneUiFrostedBackdropView;
import com.android.launcher3.graphics.SamsungGlassBlur;

import app.lawnchair.oneui.OneUiGlassPreferences;
import app.lawnchair.oneui.OneUiGlassStyle;

/** FolderIcon wrapper with a blur surface bounded to the preview instead of the whole icon cell. */
public class OneUiFolderIcon extends FolderIcon {
    private static final String TAG = "OneUiFolderBackdrop";
    private static final long BACKDROP_POSITION_REFRESH_DELAY_MS = 120;

    private View mGlassSurface;
    private boolean mNativeGlassActive;
    private boolean mSamsungPreview;
    private int mLastMode = Integer.MIN_VALUE;
    private int mLastIntensity = Integer.MIN_VALUE;
    private int mLastColor = Integer.MIN_VALUE;
    private int mLastNightMode = Integer.MIN_VALUE;
    private float mLastCorner = Float.NaN;
    private boolean mLastNative;
    private final int[] mWindowLocation = new int[2];
    private int mLastWindowX = Integer.MIN_VALUE;
    private int mLastWindowY = Integer.MIN_VALUE;
    private final Runnable mRefreshBackdropPosition = () -> {
        if (mGlassSurface instanceof OneUiFrostedBackdropView frostedBackdrop) {
            frostedBackdrop.refreshBackdropPosition();
        }
    };

    public OneUiFolderIcon(Context context) {
        super(context);
        installGlassBackground(context);
    }

    public OneUiFolderIcon(Context context, AttributeSet attrs) {
        super(context, attrs);
        installGlassBackground(context);
    }

    private void installGlassBackground(Context context) {
        setFolderBackground(new OneUiPreviewBackground(context));
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        ensureGlassSurface();
        OneUiGlassPreferences.Surface.FOLDER.observe(this, this::invalidate);
    }

    private void ensureGlassSurface() {
        if (mGlassSurface != null) return;
        mGlassSurface = new OneUiFrostedBackdropView(getContext());
        mGlassSurface.setClickable(false);
        mGlassSurface.setFocusable(false);
        mGlassSurface.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        mGlassSurface.setVisibility(GONE);
        addView(mGlassSurface, 0, new FrameLayout.LayoutParams(1, 1));
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        updateGlassSurface();
        super.dispatchDraw(canvas);
    }

    boolean isNativeGlassActive() {
        return mNativeGlassActive;
    }

    @Override
    protected boolean drawChild(Canvas canvas, View child, long drawingTime) {
        // FolderIcon suppresses its preview after dispatching children. Mirror its flag for
        // the material child only, leaving icon state and the leave-behind lifecycle intact.
        if (child == mGlassSurface && !getIconVisible()) return false;
        return super.drawChild(canvas, child, drawingTime);
    }

    private void updateGlassSurface() {
        ensureGlassSurface();
        int mode = OneUiGlassPreferences.getFolderMode(getContext());
        if (!OneUiGlassStyle.isGlass(mode)) {
            mSamsungPreview = false;
            mNativeGlassActive = false;
            SamsungGlassBlur.clear(mGlassSurface);
            mGlassSurface.setBackground(null);
            mGlassSurface.setVisibility(GONE);
            mLastMode = Integer.MIN_VALUE;
            mLastNightMode = Integer.MIN_VALUE;
            return;
        }

        PreviewBackground preview = getFolderBackground();
        int left = preview.getOffsetX();
        int top = preview.getOffsetY();
        int diameter = Math.max(1, preview.getScaledRadius() * 2);
        FrameLayout.LayoutParams surfaceParams = (FrameLayout.LayoutParams)
                mGlassSurface.getLayoutParams();
        if (surfaceParams.width != diameter || surfaceParams.height != diameter) {
            surfaceParams.width = diameter;
            surfaceParams.height = diameter;
            mGlassSurface.setLayoutParams(surfaceParams);
        }
        ((OneUiFrostedBackdropView) mGlassSurface).layoutSurface(
                left, top, left + diameter, top + diameter);

        float corner;
        if (isLargeFolder()) {
            corner = OneUiGlassPreferences.isLargeFolderCircular(getContext())
                    ? diameter / 2f
                    : diameter * 0.16f;
        } else {
            corner = diameter / 2f;
        }

        int color = preview.getBgColor();
        if (isLargeFolder() && mInfo != null && mInfo.container ==
                com.android.launcher3.LauncherSettings.Favorites.CONTAINER_DESKTOP) {
            if (!mSamsungPreview) {
                ((OneUiFrostedBackdropView) mGlassSurface).clearGlass();
                mGlassSurface.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
                mGlassSurface.setClipToOutline(true);
                mSamsungPreview = true;
            }
            mNativeGlassActive = true;
            SamsungGlassBlur.applySurface(mGlassSurface, OneUiGlassPreferences.Surface.FOLDER,
                    color, corner);
            mGlassSurface.setVisibility(VISIBLE);
            return;
        }
        if (mSamsungPreview) {
            SamsungGlassBlur.clear(mGlassSurface);
            mGlassSurface.setBackground(null);
            mGlassSurface.setClipToOutline(false);
            mSamsungPreview = false;
            mLastIntensity = Integer.MIN_VALUE;
        }
        int intensity = (mode == OneUiGlassStyle.FROSTY
                || mode == OneUiGlassStyle.LIQUID_GLASS)
                ? OneUiGlassPreferences.getDrawerBlurIntensity(getContext())
                : OneUiGlassPreferences.getFolderIntensity(getContext(), mode);
        int nightMode = getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        boolean wallpaperBackdrop = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    && OneUiGlassStyle.usesWallpaperSnapshotForFolder(mode);
        if (wallpaperBackdrop) refreshBackdropPositionAfterMove();
        boolean nativeBlur;
        if (wallpaperBackdrop) {
            SamsungGlassBlur.clear(mGlassSurface);
            ((OneUiFrostedBackdropView) mGlassSurface).configure(color, corner, intensity);
            nativeBlur = false;
        } else if (mode == OneUiGlassStyle.LIQUID_GLASS
                || mode == OneUiGlassStyle.FROSTY) {
            ((OneUiFrostedBackdropView) mGlassSurface).clearGlass();
            nativeBlur = SamsungGlassBlur.apply(mGlassSurface,
                    mode == OneUiGlassStyle.LIQUID_GLASS ? OneUiGlassStyle.FROSTY : mode,
                    intensity, color, corner);
        } else {
            ((OneUiFrostedBackdropView) mGlassSurface).clearGlass();
            nativeBlur = SamsungGlassBlur.apply(mGlassSurface,
                    mode == OneUiGlassStyle.LIQUID_GLASS ? OneUiGlassStyle.FROSTY : mode,
                    intensity, color, corner);
        }
        mNativeGlassActive = nativeBlur || mode == OneUiGlassStyle.FROSTY;

        if (mode != mLastMode || intensity != mLastIntensity || color != mLastColor
                || nightMode != mLastNightMode || Math.abs(corner - mLastCorner) >= 0.5f
                || (nativeBlur || wallpaperBackdrop) != mLastNative) {
            if (!wallpaperBackdrop) {
                Drawable material = nativeBlur && (mode == OneUiGlassStyle.FROSTY
                        || mode == OneUiGlassStyle.LIQUID_GLASS)
                        ? OneUiGlassBackground.createFrostyBackdropOverlay(
                                mGlassSurface, color, corner, intensity)
                        : nativeBlur
                        ? OneUiGlassBackground.createFolderOverlay(mGlassSurface, color, corner)
                        : OneUiGlassBackground.createFolder(mGlassSurface, color, corner);
                mGlassSurface.setBackground(material);
            }
            mLastMode = mode;
            mLastIntensity = intensity;
            mLastColor = color;
            mLastNightMode = nightMode;
            mLastCorner = corner;
            mLastNative = nativeBlur || wallpaperBackdrop;
        }
        mGlassSurface.setVisibility(VISIBLE);
    }

    /**
     * WallpaperBackdropView maps the root wallpaper into its own display list using its window
     * position. Workspace paging moves FolderIcon through parent transforms without changing the
     * surface size, so refresh that display list once after the page transition settles.
     */
    private void refreshBackdropPositionAfterMove() {
        getLocationInWindow(mWindowLocation);
        int x = mWindowLocation[0];
        int y = mWindowLocation[1];
        if (x == mLastWindowX && y == mLastWindowY) return;

        Log.d(TAG, "folder moved " + mLastWindowX + "," + mLastWindowY + " -> " + x + "," + y);
        mLastWindowX = x;
        mLastWindowY = y;
        removeCallbacks(mRefreshBackdropPosition);
        postDelayed(mRefreshBackdropPosition, BACKDROP_POSITION_REFRESH_DELAY_MS);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(mRefreshBackdropPosition);
        mLastWindowX = Integer.MIN_VALUE;
        mLastWindowY = Integer.MIN_VALUE;
        if (mGlassSurface != null) SamsungGlassBlur.clear(mGlassSurface);
        super.onDetachedFromWindow();
    }
}
