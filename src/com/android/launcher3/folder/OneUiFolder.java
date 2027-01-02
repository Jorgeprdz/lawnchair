/*
 * Copyright (C) 2026 Lawnchair
 * Licensed under the Apache License, Version 2.0
 */
package com.android.launcher3.folder;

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

    static boolean ownsBackdrop(Launcher launcher) {
        return getOpen(launcher) instanceof OneUiFolder panel && panel.mShade != null;
    }

    static void onRevealFinished(Launcher launcher) {
        if (getOpen(launcher) instanceof OneUiFolder panel) {
            panel.postOnAnimation(() -> {
                if (panel.mShade == null || !panel.isAttachedToWindow()) return;
                panel.applyEffect(launcher);
                android.util.Log.i("FolderBackdrop", "open-end blur=" + panel.mAppliedBlur
                        + " workspace=" + (launcher.getWorkspace().isHardwareAccelerated() && panel.mEffect != null)
                        + " hotseat=" + (launcher.getHotseat().isHardwareAccelerated() && panel.mEffect != null)
                        + " wallpaper=" + (panel.mWallpaper.isShown() ? "mirror" : "window")
                        + " panelAlpha=" + panel.getBackground().getAlpha());
            });
        }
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
        mShade = new View(launcher);
        mShade.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        mWallpaper = new WallpaperBackdropView(launcher);
        mWallpaper.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        mWallpaper.setVisibility(INVISIBLE);
        parent.addView(mWallpaper, parent.indexOfChild(workspace), fullScreen());
        // A non-interactive sibling below the folder preserves outside-tap handling.
        parent.addView(mShade, parent.indexOfChild(this), fullScreen());
        mWallpaper.setSourceListener(this::refreshBackdrop);
        refreshBackdrop();
    }

    private void refreshBackdrop() {
        if (mShade == null || !(mActivityContext instanceof Launcher launcher)) return;
        int strength = OPEN.blur(getContext());
        if (mAppliedBlur != strength) {
            // The independent open-folder slider starts at 90%, corresponding to 40 dp.
            float radius = (40f * strength / 90f) * getResources().getDisplayMetrics().density;
            mEffect = radius == 0 ? null :
                    RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP);
            applyEffect(launcher);
            mAppliedBlur = strength;
        }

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
        mAppliedBlur = -1;
    }

    @Override
    protected void onDetachedFromWindow() {
        finishCloseBackdropBlur();
        super.onDetachedFromWindow();
    }
}
