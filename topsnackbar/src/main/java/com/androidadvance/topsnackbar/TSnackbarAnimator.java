package com.androidadvance.topsnackbar;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ValueAnimator;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

/**
 * Encapsulates the "slide expand / collapse" animation for a TSnackbar view.
 * Owns the running AnimatorSet so a new expand/collapse cancels the previous one,
 * preventing two sets from fighting over the same LayoutParams during show/dismiss races.
 */
final class TSnackbarAnimator {

    // Expand (show): width slides open, then height grows with a gentle bounce.
    private static final int ANIM_EXPAND_WIDTH_MS = 180;
    private static final int ANIM_EXPAND_HEIGHT_MS = 120;
    // Collapse (dismiss): height shrinks, then width closes.
    private static final int ANIM_COLLAPSE_HEIGHT_MS = 160;
    private static final int ANIM_COLLAPSE_WIDTH_MS = 200;

    /** Resolves the X position for a given width (keeps the bar horizontally centered). */
    interface PositionResolver {
        int centerX(int width);
    }

    private AnimatorSet mCurrentAnimator;

    /** Cancels any expand/collapse currently in progress. */
    void cancel() {
        if (mCurrentAnimator != null) {
            mCurrentAnimator.cancel();
            mCurrentAnimator = null;
        }
    }

    /** Width slides open to targetWidth, then height grows to targetHeight. */
    void expand(final View view, final int minWidth, final int targetWidth,
                final int minHeight, final int targetHeight, final float displayY,
                final PositionResolver pos, final Runnable onShown) {
        cancel();
        final ViewGroup.LayoutParams lp = view.getLayoutParams();
        lp.height = minHeight;

        ValueAnimator widthAnimator = ValueAnimator.ofInt(minWidth, targetWidth)
                .setDuration(ANIM_EXPAND_WIDTH_MS);
        // Decelerate (no overshoot) so the width never exceeds the parent bounds.
        widthAnimator.setInterpolator(new DecelerateInterpolator());
        widthAnimator.addUpdateListener(animation -> {
            int width = (Integer) animation.getAnimatedValue();
            lp.width = width;
            view.setX(pos.centerX(width));
            if (width >= targetWidth) {
                view.setY(displayY);
            }
            view.requestLayout();
        });

        ValueAnimator heightAnimator = ValueAnimator.ofInt(minHeight, targetHeight)
                .setDuration(ANIM_EXPAND_HEIGHT_MS);
        // Gentle bounce only on the vertical grow.
        heightAnimator.setInterpolator(new OvershootInterpolator(1.2f));
        heightAnimator.addUpdateListener(animation -> {
            lp.height = (Integer) animation.getAnimatedValue();
            view.requestLayout();
        });

        AnimatorSet set = new AnimatorSet();
        set.playSequentially(widthAnimator, heightAnimator);
        set.addListener(new EndListener() {
            @Override
            void onEnd() {
                onShown.run();
            }
        });
        mCurrentAnimator = set;
        set.start();
    }

    /** Height shrinks, then width closes; on natural end the view resets to the collapsed pill. */
    void collapse(final View view, final int currentWidth, final int minWidth,
                  final int currentHeight, final int minHeight,
                  final PositionResolver pos, final Runnable onHidden) {
        cancel();
        final ViewGroup.LayoutParams lp = view.getLayoutParams();

        ValueAnimator heightAnimator = ValueAnimator.ofInt(currentHeight, minHeight)
                .setDuration(ANIM_COLLAPSE_HEIGHT_MS);
        heightAnimator.addUpdateListener(animation -> {
            lp.height = (Integer) animation.getAnimatedValue();
            view.requestLayout();
        });

        ValueAnimator widthAnimator = ValueAnimator.ofInt(currentWidth, minWidth)
                .setDuration(ANIM_COLLAPSE_WIDTH_MS);
        widthAnimator.addUpdateListener(animation -> {
            int width = (Integer) animation.getAnimatedValue();
            lp.width = width;
            view.setX(pos.centerX(width));
            view.requestLayout();
        });

        AnimatorSet set = new AnimatorSet();
        set.setInterpolator(new AccelerateDecelerateInterpolator());
        set.playSequentially(heightAnimator, widthAnimator);
        set.addListener(new EndListener() {
            @Override
            void onEnd() {
                onHidden.run();
                lp.width = minWidth;
                view.setX(0);
                view.setVisibility(View.INVISIBLE);
            }
        });
        mCurrentAnimator = set;
        set.start();
    }

    /** Clears the running-animator reference on end and forwards only natural completions. */
    private abstract class EndListener extends AnimatorListenerAdapter {
        private boolean cancelled;

        @Override
        public void onAnimationCancel(Animator animation) {
            cancelled = true;
        }

        @Override
        public void onAnimationEnd(Animator animation) {
            mCurrentAnimator = null;
            if (!cancelled) {
                onEnd();
            }
        }

        abstract void onEnd();
    }
}
