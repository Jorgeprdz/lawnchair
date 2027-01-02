/*
 * Copyright (C) 2026 Lawnchair
 * Licensed under the Apache License, Version 2.0
 */
package com.android.launcher3.graphics;

import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.ParcelFileDescriptor;

import java.io.IOException;
import java.util.WeakHashMap;

import static com.android.launcher3.util.Executors.UI_HELPER_EXECUTOR;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewOutlineProvider;

import androidx.annotation.Nullable;


/** Mirrors the current system image, never a live service's preview icon or a history entry. */
public final class WallpaperBackdropView extends View {
    private final Paint mSnapshotPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect mSnapshotBounds = new Rect();
    private @Nullable View mInvalidationTarget;
    private float mBlurRadiusPx;
    private float mCornerRadiusPx;
    private int mInsetLeft;
    private int mInsetTop;
    private int mInsetRight;
    private int mInsetBottom;
    private final int[] mViewLocation = new int[2];
    private final int[] mRootLocation = new int[2];
    private final ViewOutlineProvider mGlassOutlineProvider = new ViewOutlineProvider() {
        @Override
        public void getOutline(View view, Outline outline) {
            int right = Math.max(mInsetLeft, view.getWidth() - mInsetRight);
            int bottom = Math.max(mInsetTop, view.getHeight() - mInsetBottom);
            outline.setRoundRect(mInsetLeft, mInsetTop, right, bottom, mCornerRadiusPx);
        }
    };
    // Workspace, folder and hotseat mirrors share one decoded system image in this process.
    private static final WeakHashMap<WallpaperBackdropView, Boolean> sMirrors = new WeakHashMap<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    // In Settings the launcher is rendered at device size inside a smaller window.
    // Sample both the plain and frosted wallpaper in the simulated phone's coordinates.
    private android.view.ViewGroup mPreviewRoot;

    public void setPreviewRoot(android.view.ViewGroup previewRoot) {
        mPreviewRoot = previewRoot;
    }

    private static Bitmap sImage;
    private static int sGeneration;
    private static int sImageId = -1;
    private static boolean sRegistered;
    private static final WallpaperManager.OnColorsChangedListener COLORS = (colors, which) -> {
        if ((which & WallpaperManager.FLAG_SYSTEM) != 0 && !sMirrors.isEmpty()) {
            checkSource(sMirrors.keySet().iterator().next().getContext());
        }
    };

    public WallpaperBackdropView(Context context) {
        super(context);
        setWillNotDraw(false);
        setOutlineProvider(mGlassOutlineProvider);
        setClipToOutline(true);
    }

    /**
     * Applies the Android GPU blur to a stable bitmap-backed wallpaper view and clips it to the
     * dock shape. On Android 13+, LiquidGlass samples this ordinary bitmap content and adds its
     * refraction shader; this avoids trying to record Samsung's special wallpaper drawable.
     */
    public void configureGlassBlur(float blurRadiusPx, float cornerRadiusPx,
            int insetLeft, int insetTop, int insetRight, int insetBottom,
            boolean clipToDockShape) {
        mCornerRadiusPx = Math.max(0f, cornerRadiusPx);
        mInsetLeft = Math.max(0, insetLeft);
        mInsetTop = Math.max(0, insetTop);
        mInsetRight = Math.max(0, insetRight);
        mInsetBottom = Math.max(0, insetBottom);
        setClipToOutline(clipToDockShape);
        if (Float.compare(mBlurRadiusPx, blurRadiusPx) != 0) {
            mBlurRadiusPx = Math.max(0f, blurRadiusPx);
            setRenderEffect(mBlurRadiusPx > 0f
                    ? RenderEffect.createBlurEffect(mBlurRadiusPx, mBlurRadiusPx,
                            Shader.TileMode.CLAMP)
                    : null);
        }
        invalidateOutline();
        invalidate();
    }

    public void clearGlassBlur() {
        if (mBlurRadiusPx == 0f) return;
        mBlurRadiusPx = 0f;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) setRenderEffect(null);
        invalidate();
    }

    public void setInvalidationTarget(@Nullable View target) {
        mInvalidationTarget = target;
    }

    public void refreshForBackdropPositionChange() {
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        boolean first = sMirrors.isEmpty();
        sMirrors.put(this, true);
        if (first) {
            WallpaperManager manager = getContext().getSystemService(WallpaperManager.class);
            if (manager == null) return;
            try {
                manager.addOnColorsChangedListener(COLORS, MAIN);
                sRegistered = true;
            } catch (RuntimeException ignored) {
                // A subsequent attachment can still validate the system ID.
            }
            checkSource(getContext());
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        sMirrors.remove(this);
        if (sMirrors.isEmpty()) {
            sGeneration++;
            if (sRegistered) {
                getContext().getSystemService(WallpaperManager.class)
                        .removeOnColorsChangedListener(COLORS);
                sRegistered = false;
            }
        }
        super.onDetachedFromWindow();
    }

    /** Allows the drawer to refresh its material when the shared wallpaper changes. */
    private Runnable mSourceListener;

    public void setSourceListener(@Nullable Runnable listener) {
        mSourceListener = listener;
        if (listener != null) listener.run();
    }

    public boolean hasWallpaperImage() {
        return sImage != null;
    }

    private static void publish(int id, Bitmap image) {
        sImageId = id;
        sImage = image;
        for (WallpaperBackdropView mirror : sMirrors.keySet()) {
            mirror.invalidate();
            if (mirror.mSourceListener != null) mirror.mSourceListener.run();
            if (mirror.mInvalidationTarget != null) mirror.mInvalidationTarget.invalidate();
        }
    }

    private static void checkSource(Context context) {
        WallpaperManager manager = context.getApplicationContext()
                .getSystemService(WallpaperManager.class);
        int generation = ++sGeneration;
        int cachedId = sImageId;
        UI_HELPER_EXECUTOR.execute(() -> {
            int flag = WallpaperManager.FLAG_SYSTEM;
            try {
                int id = manager.getWallpaperId(flag);
                if (id > 0 && id == cachedId) return;
                MAIN.post(() -> {
                    if (generation == sGeneration) publish(-1, null);
                });
                if (id <= 0) return;
                // Samsung can publish a system image for a layered service. A null descriptor
                // means we have no pixels. Never substitute a default image or a previous file.
                try (ParcelFileDescriptor file = manager.getWallpaperFile(flag)) {
                    if (file == null) return;
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    // Only one decode. A descriptor supplied by a wallpaper service may be
                    // non-seekable, so a bounds pass can consume the input.
                    opts.inSampleSize = 2;
                    Bitmap decoded = BitmapFactory.decodeFileDescriptor(
                            file.getFileDescriptor(), null, opts);
                    int current = manager.getWallpaperId(flag);
                    if (decoded == null || current != id) return;
                    MAIN.post(() -> {
                        if (generation == sGeneration) publish(id, decoded);
                    });
                }
            } catch (IOException | RuntimeException | OutOfMemoryError error) {
                MAIN.post(() -> {
                    if (generation == sGeneration) publish(-1, null);
                });
            }
        });
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        View root = mPreviewRoot != null ? mPreviewRoot : getRootView();
        if (sImage == null || root.getWidth() <= 0 || root.getHeight() <= 0) return;
        int left;
        int top;
        if (mPreviewRoot != null) {
            mSnapshotBounds.set(0, 0, getWidth(), getHeight());
            mPreviewRoot.offsetDescendantRectToMyCoords(this, mSnapshotBounds);
            left = mSnapshotBounds.left;
            top = mSnapshotBounds.top;
        } else {
            getLocationInWindow(mViewLocation);
            root.getLocationInWindow(mRootLocation);
            left = mViewLocation[0] - mRootLocation[0];
            top = mViewLocation[1] - mRootLocation[1];
        }
        float scale = Math.max((float) root.getWidth() / sImage.getWidth(),
                (float) root.getHeight() / sImage.getHeight());
        int w = Math.round(sImage.getWidth() * scale);
        int h = Math.round(sImage.getHeight() * scale);
        int x = (root.getWidth() - w) / 2 - left;
        int y = (root.getHeight() - h) / 2 - top;
        mSnapshotBounds.set(x, y, x + w, y + h);
        canvas.drawBitmap(sImage, null, mSnapshotBounds, mSnapshotPaint);
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        if (mInvalidationTarget != null) mInvalidationTarget.invalidate();
    }
}
