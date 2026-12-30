/*
 * Copyright (C) 2026 Lawnchair
 * Licensed under the Apache License, Version 2.0
 */
package com.android.launcher3.folder;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.LinearLayout;

import com.android.launcher3.R;
import com.android.launcher3.Launcher;
import com.android.launcher3.graphics.OneUiGlassBackground;
import com.android.launcher3.graphics.OneUiFrostedBackdropView;
import com.android.launcher3.graphics.SamsungGlassBlur;
import com.android.launcher3.graphics.PathWrapper;

import app.lawnchair.oneui.OneUiGlassPreferences;
import app.lawnchair.oneui.OneUiGlassStyle;
import app.lawnchair.util.LawnchairUtilsKt;

/** Open Folder wrapper adding the same shared glass material used by the dock. */
public class OneUiFolder extends Folder {
    private PathWrapper mOneUiClipPath;
    private final Paint mOpenFolderVeilPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Rect mEmptyBackdropClip = new android.graphics.Rect();
    private Drawable mGlass;
    private int mLastGlassMode = Integer.MIN_VALUE;
    private int mLastGlassIntensity = Integer.MIN_VALUE;
    private int mLastGlassColor = Integer.MIN_VALUE;
    private int mLastNightMode = Integer.MIN_VALUE;
    private boolean mLastNativeBlur;
    private OneUiFrostedBackdropView mFrostyBackdrop;
    private boolean mOpenBackdropBlurApplied;

    private final android.graphics.RectF mRevealBounds = new android.graphics.RectF();
    private final android.graphics.Path mPanelPath = new android.graphics.Path();

    float getOpenPanelRadius() {
        return 28f * getResources().getDisplayMetrics().density;
    }

    com.android.launcher3.graphics.ShapeDelegate getPanelShape(
            com.android.launcher3.graphics.ShapeDelegate preview) {
        // The reveal starts in the scaled preview's coordinates. Preserve its radius ratio.
        if (preview instanceof com.android.launcher3.graphics.ShapeDelegate.RoundedSquare rounded
                && rounded.getRadiusRatio() > 0f) return preview;
        return new com.android.launcher3.graphics.ShapeDelegate.RoundedSquare(0.32f);
    }

    private float getActiveFolderRadius() {
        return mOneUiClipPath == null ? getOpenPanelRadius() : mOneUiClipPath.getCornerRadius();
    }

    public OneUiFolder(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public void draw(Canvas canvas) {
        // Hide the legacy animated drawable before View.draw() paints it; otherwise closing a
        // glass folder flashes a large white rectangle for one frame.
        int mode = OneUiGlassPreferences.getFolderMode(getContext());
        Drawable solid = super.getBackground();
        if (solid != null) {
            solid.setAlpha(mode == OneUiGlassStyle.SOLID
                    ? LawnchairUtilsKt.getFolderBackgroundAlpha(getContext()) : 0);
        }
        float radius = getActiveFolderRadius();
        int save = canvas.save();
        if (mOneUiClipPath != null) {
            canvas.clipPath(mOneUiClipPath.getPath());
        } else {
            mPanelPath.rewind();
            mPanelPath.addRoundRect(0, 0, getWidth(), getHeight(), radius, radius,
                    android.graphics.Path.Direction.CW);
            canvas.clipPath(mPanelPath);
        }
        super.draw(canvas);
        canvas.restoreToCount(save);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                float radius = getActiveFolderRadius();
                if (mOneUiClipPath != null) {
                    outline.setRoundRect(Math.round(mRevealBounds.left), Math.round(mRevealBounds.top),
                            Math.round(mRevealBounds.right), Math.round(mRevealBounds.bottom), radius);
                } else {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
                }
            }
        });
        setClipToOutline(true);
        mFrostyBackdrop = new OneUiFrostedBackdropView(getContext());
        mFrostyBackdrop.setVisibility(View.GONE);
        ViewOutlineProvider glassOutline = new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                float radius = getActiveFolderRadius();
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        };
        mFrostyBackdrop.setOutlineProvider(glassOutline);
        mFrostyBackdrop.setClipToOutline(true);
        // Keep this child out of LinearLayout measurement; it is laid over the folder bounds
        // immediately before dispatchDraw so the existing folder content keeps its geometry.
        addView(mFrostyBackdrop, 0, new LinearLayout.LayoutParams(0, 0));
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        resetBackdropLayout();
    }

    private void resetBackdropLayout() {
        if (mFrostyBackdrop == null) return;
        // layoutSurface() temporarily measures and lays out the backdrop to the folder's full
        // bounds for manual drawing. This view lives in a LinearLayout with zero-size params, so
        // restore both its measured size and bounds before the parent's next layout pass.
        int zero = MeasureSpec.makeMeasureSpec(0, MeasureSpec.EXACTLY);
        mFrostyBackdrop.measure(zero, zero);
        mFrostyBackdrop.layout(0, 0, 0, 0);
    }

    @Override
    public void setClipPath(PathWrapper clipPath) {
        mOneUiClipPath = clipPath;
        if (clipPath != null) clipPath.getPath().computeBounds(mRevealBounds, true);
        invalidateOutline();
        super.setClipPath(clipPath);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        // The depth blur is installed before the opening animator starts and removed after the
        // closing animator ends.  Do not install/remove it from dispatchDraw: doing so makes the
        // first frame a different composition and produces the visible two-step transition.
        int mode = OneUiGlassPreferences.getFolderMode(getContext());
        Drawable solid = super.getBackground();
        int solidAlpha = LawnchairUtilsKt.getFolderBackgroundAlpha(getContext());
        solid.setAlpha(mode == OneUiGlassStyle.SOLID ? solidAlpha : 0);

        if (OneUiGlassStyle.isGlass(mode)) {
            int baseColor = LawnchairUtilsKt.resolveFolderBackgroundColor(getContext());
            int glassTint = OneUiGlassStyle.neutralizeGlassTint(baseColor);
            int glassColor = Color.argb(solidAlpha,
                    Color.red(glassTint), Color.green(glassTint), Color.blue(glassTint));
            // The reveal clips the whole material. Keep its resting geometry stable across frames.
            float corners = getOpenPanelRadius();
            int intensity = OneUiGlassPreferences.getFolderIntensity(getContext(), mode);
            int nightMode = getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK;
            boolean wallpaperBackdrop = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    && OneUiGlassStyle.usesWallpaperSnapshotForFolder(mode);
            if (wallpaperBackdrop && mFrostyBackdrop != null) {
                if (mGlass != null) {
                    mGlass.setVisible(false, false);
                    mGlass = null;
                }
                mFrostyBackdrop.layoutSurface(0, 0, getWidth(), getHeight());
                mFrostyBackdrop.configure(glassColor, corners,
                        OneUiGlassPreferences.getFolderIntensity(getContext(), mode));
                mFrostyBackdrop.setVisibility(View.VISIBLE);
                int backdropSave = canvas.save();
                if (mOneUiClipPath != null) canvas.clipPath(mOneUiClipPath.getPath());
                mFrostyBackdrop.draw(canvas);
                canvas.restoreToCount(backdropSave);
                drawOpenFolderVeil(canvas, glassTint, mode, intensity);
                resetBackdropLayout();
                // It was drawn above with the folder's animation clip; suppress the normal child
                // pass to avoid drawing the full-screen wallpaper twice.
                mFrostyBackdrop.setClipBounds(mEmptyBackdropClip);
                super.dispatchDraw(canvas);
                mFrostyBackdrop.setClipBounds(null);
                return;
            } else if (mFrostyBackdrop != null) {
                mFrostyBackdrop.clearGlass();
                mFrostyBackdrop.setVisibility(View.GONE);
            }
            boolean nativeBlur;
            if (mode == OneUiGlassStyle.FROSTY) {
                nativeBlur = SamsungGlassBlur.apply(this, mode, Math.min(60, intensity),
                        glassColor, corners);
            } else {
                nativeBlur = SamsungGlassBlur.apply(this, mode, intensity, glassColor, corners);
            }

            if (mGlass == null || mode != mLastGlassMode || intensity != mLastGlassIntensity
                    || glassColor != mLastGlassColor
                    || nightMode != mLastNightMode || nativeBlur != mLastNativeBlur) {
                if (mGlass != null) mGlass.setVisible(false, false);
                mGlass = nativeBlur && (mode == OneUiGlassStyle.FROSTY
                        || mode == OneUiGlassStyle.LIQUID_GLASS)
                        ? OneUiGlassBackground.createFrostyBackdropOverlay(
                                this, glassColor, corners, intensity)
                        : nativeBlur
                        ? OneUiGlassBackground.createFolderOverlay(this, glassColor, corners)
                        : OneUiGlassBackground.createFolder(this, glassColor, corners);
                mLastGlassColor = glassColor;
                mLastGlassMode = mode;
                mLastGlassIntensity = intensity;
                mLastNightMode = nightMode;
                mLastNativeBlur = nativeBlur;
            }
            mGlass.setBounds(0, 0, getWidth(), getHeight());
            int save = canvas.save();
            if (mOneUiClipPath != null) canvas.clipPath(mOneUiClipPath.getPath());
            mGlass.draw(canvas);
            canvas.restoreToCount(save);
            drawOpenFolderVeil(canvas, glassTint, mode, intensity);
        } else {
            if (mFrostyBackdrop != null) {
                mFrostyBackdrop.clearGlass();
                mFrostyBackdrop.setVisibility(View.GONE);
            }
            SamsungGlassBlur.clear(this);
            if (mGlass != null) mGlass.setVisible(false, false);
            mGlass = null;
            mLastGlassColor = Integer.MIN_VALUE;
            mLastGlassMode = Integer.MIN_VALUE;
            mLastGlassIntensity = Integer.MIN_VALUE;
            mLastNightMode = Integer.MIN_VALUE;
            mLastNativeBlur = false;
        }

        super.dispatchDraw(canvas);
    }

    /** Enables the launcher backdrop before the first opening-animation frame is rendered. */
    void prepareOpenBackdropBlur() {
        applyOpenBackdropBlur();
    }

    /** Keeps the blur through the close animation and releases it only after the folder is gone. */
    void finishCloseBackdropBlur() {
        clearOpenBackdropBlur();
    }

    private void applyOpenBackdropBlur() {
        if (mOpenBackdropBlurApplied || !(mActivityContext instanceof Launcher launcher)) return;
        float radius = 18f * getResources().getDisplayMetrics().density;
        RenderEffect effect = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP);
        for (View target : launcher.getDepthBlurTargets()) {
            if (target != this) target.setRenderEffect(effect);
        }
        mOpenBackdropBlurApplied = true;
    }

    private void clearOpenBackdropBlur() {
        if (!mOpenBackdropBlurApplied || !(mActivityContext instanceof Launcher launcher)) return;
        for (View target : launcher.getDepthBlurTargets()) target.setRenderEffect(null);
        mOpenBackdropBlurApplied = false;
    }

    private void drawOpenFolderVeil(Canvas canvas, int color, int mode, int intensity) {
        int alpha = OneUiGlassStyle.openFolderVeilAlpha(mode, intensity);
        if (alpha <= 0) return;
        mOpenFolderVeilPaint.setColor(Color.argb(alpha,
                Color.red(color), Color.green(color), Color.blue(color)));
        int save = canvas.save();
        if (mOneUiClipPath != null) canvas.clipPath(mOneUiClipPath.getPath());
        float radius = getActiveFolderRadius();
        canvas.drawRoundRect(0, 0, getWidth(), getHeight(), radius, radius,
                mOpenFolderVeilPaint);
        canvas.restoreToCount(save);
    }

    @Override
    protected void onDetachedFromWindow() {
        SamsungGlassBlur.clear(this);
        super.onDetachedFromWindow();
    }
}
