/*
 * Copyright 2026 Lawnchair
 * Licensed under the Apache License, Version 2.0
 */
package com.android.launcher3.allapps;

import android.content.res.Configuration;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.view.View;
import android.view.ViewGroup;

import com.android.launcher3.Launcher;
import com.android.launcher3.graphics.OneUiGlassProfile;
import com.android.launcher3.graphics.WallpaperBackdropView;

import com.android.launcher3.views.BaseDragLayer;

import java.util.Arrays;

import app.lawnchair.oneui.OneUiGlassPreferences;
import app.lawnchair.oneui.OneUiGlassStyle;

/** Layer order: cached wallpaper, live workspace and hotseat, scrim material, sharp apps. */
final class DrawerBackdrop {
    private static final int STEPS = 24;
    private final Launcher launcher;
    private final WallpaperBackdropView wallpaper;
    private final RenderEffect[] effects = new RenderEffect[STEPS + 1];
    private int step;
    private int intensity;
    private float maxRadius;

    DrawerBackdrop(Launcher launcher) {
        this.launcher = launcher;
        wallpaper = new WallpaperBackdropView(launcher);
        wallpaper.setVisibility(View.INVISIBLE);
        wallpaper.setSourceListener(() -> {
            // A service can expose colors without providing pixels. Only draw the active image.
            wallpaper.setVisibility(isActive() && wallpaper.hasWallpaperImage()
                    ? View.VISIBLE : View.INVISIBLE);
            launcher.getAppsView().refreshDrawerTint();
        });
        wallpaper.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        ViewGroup parent = (ViewGroup) launcher.getWorkspace().getParent();
        parent.addView(wallpaper, parent.indexOfChild(launcher.getWorkspace()),
                new BaseDragLayer.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    boolean isActive() {
        return step > 0;
    }

    void setProgress(float progress) {
        int next = Math.round(Math.max(0f, Math.min(1f, progress)) * STEPS);
        // Ignore a transient zero while All Apps is still the settled foreground state.
        if (next == 0 && step > 0 && launcher.isInState(com.android.launcher3.LauncherState.ALL_APPS)
                && !launcher.getStateManager().isInTransition()) return;
        if (step == next) return;
        if (step == 0) {
            int strength = OneUiGlassPreferences.Surface.DRAWER.blur(launcher);
            if (strength != intensity) {
                intensity = strength;
                Arrays.fill(effects, null);
                float density = launcher.getResources().getDisplayMetrics().density;
                boolean night = (launcher.getResources().getConfiguration().uiMode
                        & Configuration.UI_MODE_NIGHT_MASK)
                        == Configuration.UI_MODE_NIGHT_YES;
                OneUiGlassProfile profile = OneUiGlassProfile.create(
                        OneUiGlassStyle.FROSTY, intensity, night);
                maxRadius = profile.radiusDp * density * 0.46f * (float) Math.sqrt(intensity / 100f);
            }
            if (intensity == 0) {
                // Own the transition at zero too, so the depth controller cannot re-enable blur.
                step = next;
                launcher.getWorkspace().setRenderEffect(null);
                launcher.getHotseat().setRenderEffect(null);
                return;
            }
            if (wallpaper.hasWallpaperImage()) wallpaper.setVisibility(View.VISIBLE);
        }
        step = next;
        float radius = maxRadius * step / STEPS;
        if (intensity == 0) return;
        if (step > 0 && effects[step] == null) {
            effects[step] = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP);
        }
        // Index zero restores the live home and its original wallpaper surface.
        launcher.getWorkspace().setRenderEffect(effects[step]);
        launcher.getHotseat().setRenderEffect(effects[step]);
        wallpaper.setAlpha(Math.min(1f, 4f * step / STEPS));
        wallpaper.setRenderEffect(effects[step]);
        if (step == 0) wallpaper.setVisibility(View.INVISIBLE);
        if (step == STEPS || step == 0) {
            android.util.Log.i("DrawerBackdrop", "step=" + step + "/" + STEPS
                    + " wallpaper=" + wallpaper.isShown() + " strength=" + intensity);
        }
    }
}
