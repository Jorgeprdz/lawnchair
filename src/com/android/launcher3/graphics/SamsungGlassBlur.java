/*
 * Copyright (C) 2026 Lawnchair
 * Licensed under the Apache License, Version 2.0
 */
package com.android.launcher3.graphics;

import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Build;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.WeakHashMap;

import app.lawnchair.oneui.OneUiGlassPreferences.Surface;
import app.lawnchair.oneui.OneUiGlassStyle;

/**
 * Samsung One UI backdrop blur bridge.
 *
 * <p>SemBlurInfo is part of Samsung's framework rather than the Android SDK, so this class resolves
 * it at runtime and fails closed on non-Samsung builds. Both Samsung's hidden_* entry points and
 * the older public names are tried; no Samsung classes are linked at compile time.</p>
 */
public final class SamsungGlassBlur {
    private static final String TAG = "SamsungGlassBlur";
    private static final String BLUR_INFO = "android.view.SemBlurInfo";
    private static final String BUILDER = "android.view.SemBlurInfo$Builder";
    private static final int BLUR_MODE_WINDOW = 0;

    private static final WeakHashMap<View, State> STATES = new WeakHashMap<>();

    private SamsungGlassBlur() { }

    private static final WeakHashMap<View, SurfaceState> SURFACES = new WeakHashMap<>();

    private record SurfaceState(Surface surface, int radius, int tint, float corner, boolean accepted) {}

    // Only the full-screen sibling may receive window blur while a folder is open.
    private static boolean isFolderContent(View view) {
        for (View node = view; node != null; ) {
            if (node instanceof com.android.launcher3.folder.OneUiFolder) {
                Log.i("FolderSurface", "blocked semSetBlurInfo on " + view.getClass().getSimpleName());
                return true;
            }
            node = node.getParent() instanceof View parent ? parent : null;
        }
        return false;
    }

    public static void applySurface(View view, Surface surface, int color, float cornerRadius) {
        if (isFolderContent(view)) return;
        int radius = surface.blur(view.getContext()) * 3;
        int alpha = surface.alpha(view.getContext());
        int tint = (color & 0x00ffffff) | (alpha << 24);
        SurfaceState old = SURFACES.get(view);
        boolean sameBlur = old != null && old.surface == surface && old.radius == radius
                && Math.abs(old.corner - cornerRadius) < 0.5f;
        if (sameBlur && old.tint == tint) return;

        if (view.getBackground() instanceof android.graphics.drawable.GradientDrawable background
                && old != null) {
            background.setColor(tint);
            background.setCornerRadius(cornerRadius);
        } else {
            android.graphics.drawable.GradientDrawable background =
                    new android.graphics.drawable.GradientDrawable();
            background.setColor(tint);
            background.setCornerRadius(cornerRadius);
            view.setBackground(background);
        }
        if (!view.isAttachedToWindow()) return;
        boolean accepted = sameBlur ? old.accepted : setWindowBlur(view, radius, cornerRadius);
        SURFACES.put(view, new SurfaceState(surface, radius, tint, cornerRadius, accepted));
        Log.i(TAG, "surface=" + surface + " radius=" + radius + " alpha=" + alpha
                + " accepted=" + accepted);
    }

    private static boolean setWindowBlur(View view, int radius, float cornerRadius) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false;
        if (radius == 0) return clearInternal(view);
        boolean active = false;
        try {
            Class<?> blurInfoClass = Class.forName(BLUR_INFO);
            Class<?> builderClass = Class.forName(BUILDER);
            Constructor<?> constructor = builderClass.getDeclaredConstructor(int.class);
            constructor.setAccessible(true);
            Object builder = constructor.newInstance(BLUR_MODE_WINDOW);

            invokeRequired(builderClass, builder,
                    new String[]{"setRadius", "hidden_setRadius"},
                    new Class<?>[]{int.class}, radius);

            invokeRequired(builderClass, builder,
                    new String[]{"setBackgroundColor", "hidden_setBackgroundColor"},
                    new Class<?>[]{int.class}, Color.TRANSPARENT);

            invokeRequired(builderClass, builder,
                    new String[]{"setBackgroundCornerRadius", "hidden_setBackgroundCornerRadius"},
                    new Class<?>[]{float.class}, Math.max(0f, cornerRadius));

            Object blurInfo = invokeRequired(builderClass, builder,
                    new String[]{"build", "hidden_build"}, new Class<?>[0]);

            Method apply = findMethod(View.class,
                    new String[]{"semSetBlurInfo", "hidden_semSetBlurInfo"}, blurInfoClass);
            Log.i("FolderSurface", "semSetBlurInfo target=" + view.getClass().getSimpleName());
            if (blurInfo == null || Boolean.FALSE.equals(apply.invoke(view, blurInfo))) {
                clearInternal(view);
            } else {
                active = true;
            }
        } catch (Exception | LinkageError error) {
            clearInternal(view);
            Log.d(TAG, "Samsung blur unavailable", error);
        }
        return active;
    }

    public static boolean apply(View view, int style, int intensityPercent, int sourceColor,
            float cornerRadius) {
        if (isFolderContent(view)) return false;
        if (view == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S
                || !OneUiGlassStyle.isGlass(style) || intensityPercent <= 0) {
            clear(view);
            return false;
        }

        // SemBlurInfo is a cross-window compositor effect.  On devices that report it disabled,
        // accepting the reflective call as "active" only paints a tinted surface and suppresses
        // our real wallpaper fallback.
        try {
            WindowManager wm = view.getContext().getSystemService(WindowManager.class);
            if (wm == null || !wm.isCrossWindowBlurEnabled()) {
                clear(view);
                return false;
            }
        } catch (RuntimeException | LinkageError unavailable) {
            clear(view);
            return false;
        }

        final int intensity = clamp(intensityPercent, 0, 100);
        final boolean dark = (view.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        State old = STATES.get(view);
        if (old != null && old.matches(style, intensity, sourceColor, cornerRadius, dark)) {
            return old.active;
        }

        boolean active = false;
        try {
            Class<?> blurInfoClass = Class.forName(BLUR_INFO);
            Class<?> builderClass = Class.forName(BUILDER);
            Constructor<?> constructor = builderClass.getDeclaredConstructor(int.class);
            constructor.setAccessible(true);
            Object builder = constructor.newInstance(BLUR_MODE_WINDOW);

            float density = view.getResources().getDisplayMetrics().density;
            float strength = intensity / 100f;

            // Preset first because Samsung presets also carry a radius; our material radius wins.
            invokeOptional(builderClass, builder,
                    new String[]{"setColorCurvePreset", "hidden_setColorCurvePreset"},
                    new Class<?>[]{int.class}, presetFor(style, dark));

            invokeRequired(builderClass, builder,
                    new String[]{"hidden_setRadius", "setRadius"},
                    new Class<?>[]{int.class}, radiusPx(style, strength, density, dark));

            invokeRequired(builderClass, builder,
                    new String[]{"hidden_setBackgroundColor", "setBackgroundColor"},
                    new Class<?>[]{int.class},
                    backgroundColor(style, strength, sourceColor, dark));

            invokeRequired(builderClass, builder,
                    new String[]{"hidden_setBackgroundCornerRadius", "setBackgroundCornerRadius"},
                    new Class<?>[]{float.class}, Math.max(0f, cornerRadius));

            Object blurInfo = invokeRequired(builderClass, builder,
                    new String[]{"hidden_build", "build"}, new Class<?>[0]);

            Method apply = findMethod(View.class,
                    new String[]{"hidden_semSetBlurInfo", "semSetBlurInfo"}, blurInfoClass);
            Log.i("FolderSurface", "semSetBlurInfo target=" + view.getClass().getSimpleName());
            apply.invoke(view, blurInfo);
            active = true;
        } catch (Throwable error) {
            clearInternal(view);
            Log.d(TAG, "Samsung backdrop blur unavailable; using renderer fallback", error);
        }

        STATES.put(view, new State(style, intensity, sourceColor, cornerRadius, dark, active));
        return active;
    }

    public static void clear(View view) {
        if (view == null) return;
        SurfaceState surface = SURFACES.remove(view);
        if (surface != null && surface.accepted && surface.radius > 0) clearInternal(view);
        State state = STATES.remove(view);
        if (state != null && state.active) clearInternal(view);
    }

    private static boolean clearInternal(View view) {
        try {
            Class<?> blurInfoClass = Class.forName(BLUR_INFO);
            Method apply = findMethod(View.class,
                    new String[]{"hidden_semSetBlurInfo", "semSetBlurInfo"}, blurInfoClass);
            return !Boolean.FALSE.equals(apply.invoke(view, new Object[]{null}));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static int presetFor(int style, boolean dark) {
        if (style == OneUiGlassStyle.CRYSTAL) return dark ? 116 : 101; // LOW / ULTRA_THIN
        if (style == OneUiGlassStyle.FROSTY) return dark ? 130 : 115; // HIGH / ULTRA_THICK
        return dark ? 123 : 108; // MEDIUM / REGULAR
    }

    private static int radiusPx(int style, float strength, float density, boolean dark) {
        final float dp;
        if (style == OneUiGlassStyle.CRYSTAL) {
            dp = 8f + 16f * strength;
        } else {
            dp = OneUiGlassProfile.create(style, Math.round(strength * 100f), dark).radiusDp;
        }
        // One UI's dock uses a broad backdrop blur rather than a faint translucent tint.
        // Keep the material transparent, but give the compositor enough radius to visibly
        // diffuse wallpaper detail behind dock and folder surfaces.
        return Math.max(1, Math.round(dp * density * 1.28f));
    }

    private static int backgroundColor(int style, float strength, int source, boolean dark) {
        int rgb = source;
        float alphaScale;
        if (style == OneUiGlassStyle.CRYSTAL) {
            alphaScale = 0.05f + 0.08f * strength;
        } else {
            OneUiGlassProfile profile = OneUiGlassProfile.create(style,
                    Math.round(strength * 100f), dark);
            rgb = blendRgb(source, dark ? Color.BLACK : Color.WHITE, profile.tintBlend);
            alphaScale = profile.tintAlphaScale;
        }
        int alpha = clamp(Math.round(Color.alpha(source) * alphaScale), 0, 255);
        int minimumAlpha = style == OneUiGlassStyle.FROSTY ? 82 : 56;
        alpha = Math.max(alpha, minimumAlpha);
        return Color.argb(alpha, Color.red(rgb), Color.green(rgb), Color.blue(rgb));
    }

    private static Object invokeRequired(Class<?> owner, Object target, String[] names,
            Class<?>[] types, Object... args) throws Exception {
        Method method = findMethod(owner, names, types);
        return method.invoke(target, args);
    }

    private static Object invokeOptional(Class<?> owner, Object target, String[] names,
            Class<?>[] types, Object... args) {
        try {
            return invokeRequired(owner, target, names, types, args);
        } catch (Throwable ignored) {
            return target;
        }
    }

    private static Method findMethod(Class<?> owner, String[] names, Class<?>... types)
            throws NoSuchMethodException {
        NoSuchMethodException last = null;
        for (String name : names) {
            try {
                Method method = owner.getDeclaredMethod(name, types);
                method.setAccessible(true);
                return method;
            } catch (NoSuchMethodException error) {
                last = error;
            }
            try {
                Method method = owner.getMethod(name, types);
                method.setAccessible(true);
                return method;
            } catch (NoSuchMethodException error) {
                last = error;
            }
        }
        throw last != null ? last : new NoSuchMethodException();
    }

    private static int blendRgb(int from, int to, float amount) {
        float t = Math.max(0f, Math.min(1f, amount));
        return Color.rgb(
                Math.round(Color.red(from) + (Color.red(to) - Color.red(from)) * t),
                Math.round(Color.green(from) + (Color.green(to) - Color.green(from)) * t),
                Math.round(Color.blue(from) + (Color.blue(to) - Color.blue(from)) * t));
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static final class State {
        final int style;
        final int intensity;
        final int color;
        final float corner;
        final boolean dark;
        final boolean active;

        State(int style, int intensity, int color, float corner, boolean dark, boolean active) {
            this.style = style;
            this.intensity = intensity;
            this.color = color;
            this.corner = corner;
            this.dark = dark;
            this.active = active;
        }

        boolean matches(int style, int intensity, int color, float corner, boolean dark) {
            return this.style == style && this.intensity == intensity && this.color == color
                    && this.dark == dark
                    && Math.abs(this.corner - corner) < 0.5f;
        }
    }
}
