/*
 * Copyright (C) 2026 Lawnchair
 * Licensed under the Apache License, Version 2.0
 */
package com.android.launcher3.folder;

import android.animation.AnimatorSet;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

import com.android.launcher3.Launcher;
import com.android.launcher3.graphics.SamsungGlassBlur;
import com.android.launcher3.graphics.WallpaperBackdropView;
import com.android.launcher3.views.BaseDragLayer;

import app.lawnchair.oneui.OneUiGlassPreferences.Surface;

/** The folder draws only its content. Its backdrop is a sibling behind the workspace. */
public class OneUiFolder extends Folder {
    private static final Surface OPEN = Surface.OPEN_FOLDER;
    private WallpaperBackdropView mWallpaper;
    private View mShade;
    private int mAppliedBlur = -1;
    private RenderEffect mEffect;

    private float mReveal;
    private final RenderEffect[] mSteps = new RenderEffect[41];

    public static boolean ownsBackdrop(Launcher launcher) {
        // getOpen() stops returning the panel as soon as closing starts.
        ViewGroup layer = launcher.getDragLayer();
        for (int i = layer.getChildCount() - 1; i >= 0; i--) {
            if (layer.getChildAt(i) instanceof OneUiFolder panel && panel.mShade != null) {
                return true;
            }
        }
        return false;
    }

    void syncBackdrop(AnimatorSet set, boolean opening) {
        if (mShade == null) return;
        long duration = set.getTotalDuration();
        ValueAnimator reveal = ValueAnimator.ofFloat(mReveal, opening ? 1f : 0f);
        reveal.setDuration(duration < 0 ? 300 : duration);
        reveal.setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f));
        reveal.addUpdateListener(frame -> {
            if (mShade == null) return;
            mReveal = (float) frame.getAnimatedValue();
            refreshBackdrop();
        });
        set.playTogether(reveal);
    }

    private void applyEffect(Launcher launcher) {
        launcher.getWorkspace().setRenderEffect(mEffect);
        launcher.getHotseat().setRenderEffect(mEffect);
        mWallpaper.setRenderEffect(mEffect);
    }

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

    public OneUiFolder(Context context, AttributeSet attrs) {
        super(context, attrs);
        OPEN.observe(this, this::refreshBackdrop);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        setOutlineProvider(null);
        setClipToOutline(false);
        setElevation(0f);
        setTranslationZ(0f);
        setStateListAnimator(null);
        setOutlineAmbientShadowColor(Color.TRANSPARENT);
        setOutlineSpotShadowColor(Color.TRANSPARENT);
        // Keep the drawable used by Folder for bounds but detach the View's own background.
        setBackground(null);
        setForeground(null);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        // Folder retains its GradientDrawable for the reveal animator and layout bounds.
        getBackground().setAlpha(0);
        super.dispatchDraw(canvas);
    }

    private static BaseDragLayer.LayoutParams fullScreen() {
        return new BaseDragLayer.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    void prepareOpenBackdropBlur() {
        if (!(mActivityContext instanceof Launcher launcher) || mShade != null) return;
        View workspace = launcher.getWorkspace();
        ViewGroup parent = (ViewGroup) workspace.getParent();
        SamsungGlassBlur.clear(this);
        setElevation(0f);
        setTranslationZ(0f);
        setClipToOutline(false);
        mShade = new View(launcher);
        mShade.setAlpha(0f);
        mShade.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        mWallpaper = new WallpaperBackdropView(launcher);
        mWallpaper.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        mWallpaper.setVisibility(INVISIBLE);
        parent.addView(mWallpaper, parent.indexOfChild(workspace), fullScreen());
        // A non-interactive sibling below the folder preserves outside-tap handling.
        BaseDragLayer.LayoutParams shadeParams = fullScreen();
        shadeParams.ignoreInsets = true;
        parent.addView(mShade, parent.indexOfChild(this), shadeParams);
        mWallpaper.setSourceListener(this::refreshBackdrop);
        refreshBackdrop();
    }

    private void refreshBackdrop() {
        if (mShade == null || !(mActivityContext instanceof Launcher launcher)) return;
        int strength = OPEN.blur(getContext());
        int step = Math.round(mReveal * (mSteps.length - 1));
        if (mAppliedBlur != strength) {
            java.util.Arrays.fill(mSteps, null);
            mAppliedBlur = strength;
        }
        if (step > 0 && strength > 0 && mSteps[step] == null) {
            float radius = (40f * strength / 90f) * getResources().getDisplayMetrics().density
                    * step / (mSteps.length - 1);
            mSteps[step] = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP);
        }
        if (mEffect != mSteps[step]) {
            mEffect = mSteps[step];
            applyEffect(launcher);
        }
        mShade.setAlpha(mReveal);
        mWallpaper.setAlpha(Math.min(1f, mReveal * 4f));

        // A layered Samsung wallpaper can expose colors alone. In that case let the
        // compositor sample the live window below the workspace instead of a stale bitmap.
        boolean mirror = strength > 0 && mWallpaper.hasWallpaperImage();
        mWallpaper.setVisibility(mirror ? VISIBLE : INVISIBLE);
        if (mirror) {
            SamsungGlassBlur.clear(mShade);
            mShade.setBackgroundColor(Color.argb(OPEN.alpha(getContext()), 0, 0, 0));
        } else {
            SamsungGlassBlur.applySurface(mShade, OPEN, Color.BLACK, 0f);
        }
    }

    void finishCloseBackdropBlur() {
        if (mShade == null) return;
        mWallpaper.setSourceListener(null);
        mWallpaper.setRenderEffect(null);
        SamsungGlassBlur.clear(mShade);
        if (mActivityContext instanceof Launcher launcher) {
            launcher.getWorkspace().setRenderEffect(null);
            launcher.getHotseat().setRenderEffect(null);
            android.util.Log.i("FolderBackdrop", "closed: effects cleared");
        }
        ViewGroup parent = (ViewGroup) mShade.getParent();
        if (parent != null) {
            parent.removeView(mShade);
            parent.removeView(mWallpaper);
        }
        mShade = null;
        mWallpaper = null;
        mEffect = null;
        mReveal = 0f;
        mAppliedBlur = -1;
    }

    @Override
    protected void onDetachedFromWindow() {
        finishCloseBackdropBlur();
        super.onDetachedFromWindow();
    }
}
