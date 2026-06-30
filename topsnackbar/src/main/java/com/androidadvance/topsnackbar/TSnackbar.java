package com.androidadvance.topsnackbar;

import android.animation.Animator;
import android.animation.AnimatorSet;
import android.animation.ValueAnimator;
import android.annotation.TargetApi;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.VectorDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.DisplayMetrics;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.Animation;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.animation.TranslateAnimation;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toolbar;

import androidx.annotation.ColorInt;
import androidx.annotation.DrawableRes;
import androidx.annotation.IntDef;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.ViewPropertyAnimatorListenerAdapter;

import com.google.android.material.behavior.SwipeDismissBehavior;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;


public final class TSnackbar {

    public static abstract class Callback {

        public static final int DISMISS_EVENT_SWIPE = 0;

        public static final int DISMISS_EVENT_ACTION = 1;

        public static final int DISMISS_EVENT_TIMEOUT = 2;

        public static final int DISMISS_EVENT_MANUAL = 3;

        public static final int DISMISS_EVENT_CONSECUTIVE = 4;

        public static final int SHOW_EVENT_MANUAL = 0;

        public static final int SHOW_EVENT_ANIMATION = 1;

        @IntDef({
                DISMISS_EVENT_SWIPE, DISMISS_EVENT_ACTION, DISMISS_EVENT_TIMEOUT,
                DISMISS_EVENT_MANUAL, DISMISS_EVENT_CONSECUTIVE
        })

        @Retention(RetentionPolicy.SOURCE)
        public @interface DismissEvent {

        }

        @IntDef({SHOW_EVENT_MANUAL, SHOW_EVENT_ANIMATION})
        @Retention(RetentionPolicy.SOURCE)
        public @interface ShowEvent {

        }

        public void onDismissed(TSnackbar snackbar, @DismissEvent int event) {

        }

        public void onShown(TSnackbar snackbar) {

        }
    }

    /**
     * Listener invoked when a timer set through {@link #setTimer(int)} reaches zero.
     */
    public interface OnTimerListener {
        void onTimerExpired();
    }

    /**
     * Listener for the optional cancel / submit button layer added via
     * {@link #setButtonLayout(OnButtonClicked)}.
     */
    public interface OnButtonClicked {
        void onSubmit();

        void onCancel();
    }

    @IntDef({LENGTH_INDEFINITE, LENGTH_SHORT, LENGTH_LONG})
    @Retention(RetentionPolicy.SOURCE)
    public @interface Duration {
    }

    public static final int LENGTH_INDEFINITE = -2;

    public static final int LENGTH_SHORT = -1;

    public static final int LENGTH_LONG = 0;

    private static final int ANIMATION_DURATION = 250;
    private static final int ANIMATION_FADE_DURATION = 180;
    // Expand (show): width slides open, then height grows with a gentle bounce.
    private static final int ANIM_EXPAND_WIDTH_MS = 180;
    private static final int ANIM_EXPAND_HEIGHT_MS = 120;
    // Collapse (dismiss): height shrinks, then width closes.
    private static final int ANIM_COLLAPSE_HEIGHT_MS = 160;
    private static final int ANIM_COLLAPSE_WIDTH_MS = 200;

    // Minimum "pill" size the bar collapses to / expands from.
    private static final int TI_MINIMUM_WIDTH = 150;
    private static final int TI_MINIMUM_HEIGHT = 40;

    // Off-screen / on-screen vertical anchors used by the slide animation.
    private static final float TI_DISPLAY_Y_POS = 0f;
    private static final float TI_UNDISPLAY_Y_POS = -400f;

    public static final int TSNACBAR_TIMER_NONE = -1;
    private static final int ONE_SECOND_MS = 1000;

    private static final Handler sHandler;
    private static final int MSG_SHOW = 0;
    private static final int MSG_DISMISS = 1;

    static {
        sHandler = new Handler(Looper.getMainLooper(), new Handler.Callback() {
            @Override
            public boolean handleMessage(Message message) {
                switch (message.what) {
                    case MSG_SHOW:
                        if (message.arg1 == Callback.SHOW_EVENT_ANIMATION) {
                            ((TSnackbar) message.obj).showView(message.arg1);
                        } else {
                            ((TSnackbar) message.obj).showView();
                        }
                        return true;
                    case MSG_DISMISS:
                        ((TSnackbar) message.obj).hideView(message.arg1);
                        return true;
                }
                return false;
            }
        });
    }

    private final ViewGroup mParent;
    private final Context mContext;
    private final SnackbarLayout mView;
    private int mDuration;
    private Callback mCallback;

    private CharSequence mMessage = "";

    // Dynamically computed expansion width (parent width minus side margins).
    private int mSideMargin = 0;
    private int mTargetHeight = 0;
    // On-screen vertical anchor (defaults to the layout's top margin).
    private float mDisplayY = TI_DISPLAY_Y_POS;

    // Timer support.
    private int mTimerTimeMs = TSNACBAR_TIMER_NONE;
    private OnTimerListener mOnTimerListener;
    private Handler mTimerHandler;
    private Runnable mTimerTick;

    private TSnackbar(ViewGroup parent) {
        mParent = parent;
        mContext = parent.getContext();
        LayoutInflater inflater = LayoutInflater.from(mContext);
        mView = (SnackbarLayout) inflater.inflate(R.layout.tsnackbar_layout, mParent, false);
    }

    @NonNull
    public static TSnackbar make(@NonNull View view, @NonNull CharSequence text, @Duration int duration) {
        TSnackbar snackbar = new TSnackbar(findSuitableParent(view));
        snackbar.setText(text);
        snackbar.setDuration(duration);

        ViewGroup.LayoutParams lp = snackbar.mView.getLayoutParams();
        if (lp instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
            snackbar.mSideMargin = mlp.leftMargin;
            snackbar.mDisplayY = mlp.topMargin;
        }
        return snackbar;
    }

    @NonNull
    public static TSnackbar make(@NonNull View view, @StringRes int resId, @Duration int duration) {
        return make(view, view.getResources()
                .getText(resId), duration);
    }

    private static ViewGroup findSuitableParent(View view) {
        ViewGroup fallback = null;
        do {
            if (view instanceof CoordinatorLayout) {
                return (ViewGroup) view;
            } else if (view instanceof FrameLayout) {
                if (view.getId() == android.R.id.content) {
                    return (ViewGroup) view;
                } else {
                    fallback = (ViewGroup) view;
                }
            } else if (view instanceof androidx.appcompat.widget.Toolbar || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP && view instanceof Toolbar  )) {
                /*
                    If we return the toolbar here, the toast will be attached inside the toolbar.
                    So we need to find a some sibling ViewGroup to the toolbar that comes after the toolbar
                    If we don't find such view, the toast will be attached to the root activity view
                 */
                if (view.getParent() instanceof ViewGroup) {
                    ViewGroup parent = (ViewGroup) view.getParent();

                    // check if there's something else beside toolbar
                    if (parent.getChildCount() > 1) {
                        int childrenCnt = parent.getChildCount();
                        int toolbarIdx;
                        for (int i = 0; i < childrenCnt; i++) {
                            // find the index of toolbar in the layout (most likely 0, but who knows)
                            if (parent.getChildAt(i) == view) {
                                toolbarIdx = i;
                                // check if there's something else after the toolbar in the layout
                                if (toolbarIdx < childrenCnt - 1) {
                                    //try to find some ViewGroup where you can attach the toast
                                    while (i < childrenCnt) {
                                        i++;
                                        View v = parent.getChildAt(i);
                                        if (v instanceof ViewGroup) return (ViewGroup) v;
                                    }
                                }
                                break;
                            }
                        }
                    }
                }

//                return (ViewGroup) view;
            }

            if (view != null) {
                final ViewParent parent = view.getParent();
                view = parent instanceof View ? (View) parent : null;
            }
        } while (view != null);

        return fallback;
    }

    /**
     * @deprecated Use {@link #setIconLeft(int, float)}
     */
    @Deprecated
    public TSnackbar addIcon(int resource_id, int size) {
        final TextView tv = mView.getMessageView();

        tv.setCompoundDrawablesWithIntrinsicBounds(new BitmapDrawable(mContext.getResources(), Bitmap.createScaledBitmap(((BitmapDrawable) (ResourcesCompat.getDrawable(mContext.getResources(), resource_id, null))).getBitmap(), size, size, true)), null, null, null);

        return this;
    }

    public TSnackbar setIconPadding(int padding) {
        final TextView tv = mView.getMessageView();
        tv.setCompoundDrawablePadding(padding);
        return this;
    }

    public TSnackbar setIconLeft(@DrawableRes int drawableRes, float sizeDp) {
        final TextView tv = mView.getMessageView();
        Drawable drawable = ContextCompat.getDrawable(mContext, drawableRes);
        if (drawable != null) {
            drawable = fitDrawable(drawable, (int) convertDpToPixel(sizeDp, mContext));
        } else {
            throw new IllegalArgumentException("resource_id is not a valid drawable!");
        }
        final Drawable[] compoundDrawables = tv.getCompoundDrawables();
        tv.setCompoundDrawables(drawable, compoundDrawables[1], compoundDrawables[2], compoundDrawables[3]);
        return this;
    }

    public TSnackbar setIconRight(@DrawableRes int drawableRes, float sizeDp) {
        final TextView tv = mView.getMessageView();
        Drawable drawable = ContextCompat.getDrawable(mContext, drawableRes);
        if (drawable != null) {
            drawable = fitDrawable(drawable, (int) convertDpToPixel(sizeDp, mContext));
        } else {
            throw new IllegalArgumentException("resource_id is not a valid drawable!");
        }
        final Drawable[] compoundDrawables = tv.getCompoundDrawables();
        tv.setCompoundDrawables(compoundDrawables[0], compoundDrawables[1], drawable, compoundDrawables[3]);
        return this;
    }

    /**
     * Overrides the max width of this snackbar's layout. This is typically not necessary; the snackbar
     * width will be according to Google's Material guidelines. Specifically, the max width will be
     * <p>
     * To allow the snackbar to have a width equal to the parent view, set a value <= 0.
     *
     * @param maxWidth the max width in pixels
     * @return this TSnackbar
     */
    public TSnackbar setMaxWidth(int maxWidth) {
        mView.mMaxWidth = maxWidth;

        return this;
    }

    private Drawable fitDrawable(Drawable drawable, int sizePx) {
        if (drawable.getIntrinsicWidth() != sizePx || drawable.getIntrinsicHeight() != sizePx) {

            if (drawable instanceof BitmapDrawable) {

                drawable = new BitmapDrawable(mContext.getResources(), Bitmap.createScaledBitmap(getBitmap(drawable), sizePx, sizePx, true));
            }
        }
        drawable.setBounds(0, 0, sizePx, sizePx);

        return drawable;
    }

    private static float convertDpToPixel(float dp, Context context) {
        Resources resources = context.getResources();
        DisplayMetrics metrics = resources.getDisplayMetrics();
        float px = dp * ((float) metrics.densityDpi / DisplayMetrics.DENSITY_DEFAULT);
        return px;
    }

    @TargetApi(Build.VERSION_CODES.LOLLIPOP)
    private static Bitmap getBitmap(VectorDrawable vectorDrawable) {
        Bitmap bitmap = Bitmap.createBitmap(vectorDrawable.getIntrinsicWidth(),
                vectorDrawable.getIntrinsicHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        vectorDrawable.setBounds(0, 0, canvas.getWidth(), canvas.getHeight());
        vectorDrawable.draw(canvas);
        return bitmap;
    }

    private static Bitmap getBitmap(Drawable drawable) {
        if (drawable instanceof BitmapDrawable) {
            return ((BitmapDrawable) drawable).getBitmap();
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            if (drawable instanceof VectorDrawable) {
                return getBitmap((VectorDrawable) drawable);
            }
        }

        throw new IllegalArgumentException("unsupported drawable type");

    }

    @NonNull
    public TSnackbar setAction(@StringRes int resId, View.OnClickListener listener) {
        return setAction(mContext.getText(resId), listener);
    }

    @NonNull
    public TSnackbar setAction(CharSequence text, final View.OnClickListener listener) {
        return setAction(text, true, listener);
    }

    @NonNull
    public TSnackbar setAction(CharSequence text, final boolean shouldDismissOnClick, final View.OnClickListener listener) {
        final TextView tv = mView.getActionView();

        if (TextUtils.isEmpty(text) || listener == null) {
            tv.setVisibility(View.GONE);
            tv.setOnClickListener(null);
        } else {
            tv.setVisibility(View.VISIBLE);
            tv.setText(text);
            tv.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    listener.onClick(view);
                    if (shouldDismissOnClick) {
                        dispatchDismiss(Callback.DISMISS_EVENT_ACTION);
                    }
                }
            });
        }
        return this;
    }

    @NonNull
    public TSnackbar setActionTextColor(ColorStateList colors) {
        final TextView tv = mView.getActionView();
        tv.setTextColor(colors);
        return this;
    }

    @NonNull
    public TSnackbar setActionTextColor(@ColorInt int color) {
        final TextView tv = mView.getActionView();
        tv.setTextColor(color);
        return this;
    }


    @NonNull
    public TSnackbar setText(@NonNull CharSequence message) {
        final TextView tv = mView.getMessageView();
        mMessage = message;
        tv.setText(message);
        return this;
    }


    @NonNull
    public TSnackbar setText(@StringRes int resId) {
        return setText(mContext.getText(resId));
    }

    @NonNull
    public String getText() {
        return TextUtils.isEmpty(mMessage) ? "" : mMessage.toString();
    }

    @NonNull
    public TSnackbar setDuration(@Duration int duration) {
        mDuration = duration;
        return this;
    }

    @Duration
    public int getDuration() {
        return mDuration;
    }

    public TSnackbar setMarginTop(int marginTop) {
        ViewGroup.LayoutParams lp = mView.getLayoutParams();
        if (lp instanceof ViewGroup.MarginLayoutParams) {
            ((ViewGroup.MarginLayoutParams) lp).topMargin = marginTop;
            mView.setLayoutParams(lp);
        }
        return this;
    }

    // ----------------------------------------------------------------------------------------
    // Timer support (text countdown). Keeps the bar visible until the timer expires.
    // ----------------------------------------------------------------------------------------

    public TSnackbar setTimer(int timeMs) {
        return setTimer(timeMs, null);
    }

    public TSnackbar setTimer(int timeMs, final OnTimerListener onTimerListener) {
        mTimerTimeMs = timeMs;
        mOnTimerListener = onTimerListener;

        setDuration(LENGTH_INDEFINITE);

        final TextView tv = mView.getTimerText();
        tv.setVisibility(View.VISIBLE);
        updateTimerText();

        mTimerHandler = new Handler(mContext.getMainLooper());
        mTimerTick = new Runnable() {
            @Override
            public void run() {
                mTimerTimeMs -= ONE_SECOND_MS;
                if (mTimerTimeMs > 0) {
                    updateTimerText();
                    mTimerHandler.postDelayed(this, ONE_SECOND_MS);
                } else {
                    updateTimerText();
                    dismiss(Callback.DISMISS_EVENT_TIMEOUT);
                    if (mOnTimerListener != null) {
                        mOnTimerListener.onTimerExpired();
                    }
                    killTimer();
                }
            }
        };
        mTimerHandler.postDelayed(mTimerTick, ONE_SECOND_MS);

        return this;
    }

    public int getTimer() {
        return mTimerTimeMs;
    }

    public boolean hasTimer() {
        return mTimerTimeMs != TSNACBAR_TIMER_NONE;
    }

    public void killTimer() {
        if (!hasTimer()) {
            return;
        }
        mTimerTimeMs = TSNACBAR_TIMER_NONE;
        mOnTimerListener = null;
        if (mTimerHandler != null && mTimerTick != null) {
            mTimerHandler.removeCallbacks(mTimerTick);
        }
        mTimerHandler = null;
        mTimerTick = null;
    }

    private void updateTimerText() {
        int sec = Math.max(0, mTimerTimeMs / ONE_SECOND_MS);
        mView.getTimerText()
                .setText(sec + "s");
    }

    // ----------------------------------------------------------------------------------------
    // Optional bottom button layer (cancel / submit).
    // ----------------------------------------------------------------------------------------

    public TSnackbar setButtonLayout(final OnButtonClicked onButtonClicked) {
        final LinearLayout ll = mView.getButtonLayout();
        ll.setVisibility(View.VISIBLE);

        final Button cancelBtn = mView.getCancelBtn();
        final Button submitBtn = mView.getSubmitBtn();
        cancelBtn.setText(R.string.leaving_cancel);
        submitBtn.setText(R.string.leaving_immediately);

        cancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (onButtonClicked != null) {
                    onButtonClicked.onCancel();
                }
                dispatchDismiss(Callback.DISMISS_EVENT_ACTION);
            }
        });
        submitBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (onButtonClicked != null) {
                    onButtonClicked.onSubmit();
                }
                dispatchDismiss(Callback.DISMISS_EVENT_ACTION);
            }
        });
        return this;
    }

    @NonNull
    public View getView() {
        return mView;
    }

    /**
     * Shows the snackbar using the horizontal-expand / vertical-grow slide animation.
     */
    public void show() {
        SnackbarManager.getInstance()
                .show(mDuration, mManagerCallback, Callback.SHOW_EVENT_ANIMATION);
    }

    public void show(@Callback.ShowEvent int event) {
        SnackbarManager.getInstance()
                .show(mDuration, mManagerCallback, event);
    }

    /**
     * Shows the snackbar using the legacy "drop from top" animation.
     */
    public void showFromTop() {
        SnackbarManager.getInstance()
                .show(mDuration, mManagerCallback);
    }

    public void dismiss() {
        dispatchDismiss(Callback.DISMISS_EVENT_MANUAL);
    }

    public void dismiss(@Callback.DismissEvent int event) {
        dispatchDismiss(event);
    }

    private void dispatchDismiss(@Callback.DismissEvent int event) {
        SnackbarManager.getInstance()
                .dismiss(mManagerCallback, event);
    }

    @NonNull
    public TSnackbar setCallback(Callback callback) {
        mCallback = callback;
        return this;
    }

    public boolean isShown() {
        return SnackbarManager.getInstance()
                .isCurrent(mManagerCallback);
    }

    public boolean isShownOrQueued() {
        return SnackbarManager.getInstance()
                .isCurrentOrNext(mManagerCallback);
    }

    private final SnackbarManager.Callback mManagerCallback = new SnackbarManager.Callback() {
        @Override
        public void show() {
            sHandler.sendMessage(sHandler.obtainMessage(MSG_SHOW, TSnackbar.this));
        }

        @Override
        public void show(int event) {
            sHandler.sendMessage(sHandler.obtainMessage(MSG_SHOW, event, 0, TSnackbar.this));
        }

        @Override
        public void dismiss(int event) {
            sHandler.sendMessage(sHandler.obtainMessage(MSG_DISMISS, event, 0, TSnackbar.this));
        }
    };

    private void attachAndSetupBehavior() {
        if (mView.getParent() == null) {
            final ViewGroup.LayoutParams lp = mView.getLayoutParams();

            if (lp instanceof CoordinatorLayout.LayoutParams) {
                final Behavior behavior = new Behavior();
                behavior.setStartAlphaSwipeDistance(0.1f);
                behavior.setEndAlphaSwipeDistance(0.6f);
                behavior.setSwipeDirection(SwipeDismissBehavior.SWIPE_DIRECTION_START_TO_END);
                behavior.setListener(new SwipeDismissBehavior.OnDismissListener() {
                    @Override
                    public void onDismiss(View view) {
                        dispatchDismiss(Callback.DISMISS_EVENT_SWIPE);
                    }

                    @Override
                    public void onDragStateChanged(int state) {
                        switch (state) {
                            case SwipeDismissBehavior.STATE_DRAGGING:
                            case SwipeDismissBehavior.STATE_SETTLING:
                                SnackbarManager.getInstance()
                                        .cancelTimeout(mManagerCallback);
                                break;
                            case SwipeDismissBehavior.STATE_IDLE:
                                SnackbarManager.getInstance()
                                        .restoreTimeout(mManagerCallback);
                                break;
                        }
                    }
                });
                ((CoordinatorLayout.LayoutParams) lp).setBehavior(behavior);
            }
            mParent.addView(mView);
        }

        mView.setOnAttachStateChangeListener(new SnackbarLayout.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                if (isShownOrQueued()) {
                    sHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            onViewHidden(Callback.DISMISS_EVENT_MANUAL);
                        }
                    });
                }
            }
        });
    }

    // ----------------------------------------------------------------------------------------
    // Legacy "drop from top" animation.
    // ----------------------------------------------------------------------------------------

    final void showView() {
        attachAndSetupBehavior();

        if (ViewCompat.isLaidOut(mView)) {
            animateViewIn();
        } else {
            mView.setOnLayoutChangeListener(new SnackbarLayout.OnLayoutChangeListener() {
                @Override
                public void onLayoutInit(View view, int height) {
                }

                @Override
                public void onLayoutChange(View view, int left, int top, int right, int bottom) {
                    animateViewIn();
                    mView.setOnLayoutChangeListener(null);
                }
            });
        }
    }

    private void animateViewIn() {
        mView.setVisibility(View.VISIBLE);
        mView.setTranslationY(-mView.getHeight());
        ViewCompat.animate(mView)
                .translationY(0f)
                .setInterpolator(AnimationUtils.FAST_OUT_SLOW_IN_INTERPOLATOR)
                .setDuration(ANIMATION_DURATION)
                .setListener(new ViewPropertyAnimatorListenerAdapter() {
                    @Override
                    public void onAnimationStart(View view) {
                        mView.animateChildrenIn(ANIMATION_DURATION - ANIMATION_FADE_DURATION,
                                ANIMATION_FADE_DURATION);
                    }

                    @Override
                    public void onAnimationEnd(View view) {
                        if (mCallback != null) {
                            mCallback.onShown(TSnackbar.this);
                        }
                        SnackbarManager.getInstance()
                                .onShown(mManagerCallback);
                    }
                })
                .start();

    }

    private void animateViewOut(final int event) {
        ViewCompat.animate(mView)
                .translationY(-mView.getHeight())
                .setInterpolator(AnimationUtils.FAST_OUT_SLOW_IN_INTERPOLATOR)
                .setDuration(ANIMATION_DURATION)
                .setListener(new ViewPropertyAnimatorListenerAdapter() {
                    @Override
                    public void onAnimationStart(View view) {
                        mView.animateChildrenOut(0, ANIMATION_FADE_DURATION);
                    }

                    @Override
                    public void onAnimationEnd(View view) {
                        onViewHidden(event);
                    }
                })
                .start();

    }

    // ----------------------------------------------------------------------------------------
    // New "slide expand / collapse" animation.
    // ----------------------------------------------------------------------------------------

    final void showView(@Callback.ShowEvent int event) {
        mView.setVisibility(View.INVISIBLE);
        attachAndSetupBehavior();

        mView.setOnLayoutChangeListener(new SnackbarLayout.OnLayoutChangeListener() {
            @Override
            public void onLayoutInit(View view, int height) {
                mTargetHeight = height;
                initShowViewLayoutParams(view, height);
                mView.setVisibility(View.VISIBLE);
            }

            @Override
            public void onLayoutChange(View view, int left, int top, int right, int bottom) {
                startShowAnimation();
                mView.setOnLayoutChangeListener(null);
            }
        });
    }

    private int getScreenWidth() {
        int parentWidth = mParent.getWidth();
        if (parentWidth <= 0) {
            parentWidth = mContext.getResources()
                    .getDisplayMetrics().widthPixels;
        }
        return parentWidth - (mSideMargin * 2);
    }

    private int centerX(int width) {
        return mSideMargin + (getScreenWidth() - width) / 2;
    }

    private void initShowViewLayoutParams(View view, int height) {
        ViewGroup.LayoutParams params = view.getLayoutParams();
        params.width = TI_MINIMUM_WIDTH;
        params.height = height;
        view.setLayoutParams(params);
        view.setX(centerX(TI_MINIMUM_WIDTH));
        view.setY(TI_UNDISPLAY_Y_POS);
        view.requestLayout();
    }

    public int getLayoutHeight() {
        return mView.getLayoutHeight();
    }

    private void startShowAnimation() {
        final int screenWidth = getScreenWidth();
        final int targetHeight = mTargetHeight > 0 ? mTargetHeight : mView.getLayoutHeight();

        mView.getLayoutParams().height = TI_MINIMUM_HEIGHT;

        ValueAnimator widthAnimator = ValueAnimator
                .ofInt(TI_MINIMUM_WIDTH, screenWidth)
                .setDuration(ANIM_EXPAND_WIDTH_MS);
        // Decelerate (no overshoot) so the width never exceeds the parent bounds.
        widthAnimator.setInterpolator(new DecelerateInterpolator());
        widthAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                int width = (Integer) animation.getAnimatedValue();
                mView.getLayoutParams().width = width;
                mView.setX(centerX(width));
                if (width >= screenWidth) {
                    mView.setY(mDisplayY);
                }
                mView.requestLayout();
            }
        });

        ValueAnimator heightAnimator = ValueAnimator
                .ofInt(TI_MINIMUM_HEIGHT, targetHeight)
                .setDuration(ANIM_EXPAND_HEIGHT_MS);
        // Gentle bounce only on the vertical grow.
        heightAnimator.setInterpolator(new OvershootInterpolator(1.2f));
        heightAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                mView.getLayoutParams().height = (Integer) animation.getAnimatedValue();
                mView.requestLayout();
            }
        });

        AnimatorSet animatorSet = new AnimatorSet();
        animatorSet.playSequentially(widthAnimator, heightAnimator);
        animatorSet.addListener(new Animator.AnimatorListener() {
            @Override
            public void onAnimationStart(Animator animation) {
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (mCallback != null) {
                    mCallback.onShown(TSnackbar.this);
                }
                SnackbarManager.getInstance()
                        .onShown(mManagerCallback);
            }

            @Override
            public void onAnimationCancel(Animator animation) {
            }

            @Override
            public void onAnimationRepeat(Animator animation) {
            }
        });
        animatorSet.start();
    }

    private void startDismissAnimation(final int event) {
        dismissAnimateCollapse(mView, mView.getWidth(), TI_MINIMUM_WIDTH,
                mView.getHeight(), TI_MINIMUM_HEIGHT, event);
    }

    private void dismissAnimateCollapse(final View view, int currentWidth, final int newWidth,
                                        int currentHeight, int newHeight, final int event) {
        ValueAnimator heightAnimator = ValueAnimator
                .ofInt(currentHeight, newHeight)
                .setDuration(ANIM_COLLAPSE_HEIGHT_MS);
        heightAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                view.getLayoutParams().height = (Integer) animation.getAnimatedValue();
                view.requestLayout();
            }
        });

        ValueAnimator widthAnimator = ValueAnimator
                .ofInt(currentWidth, newWidth)
                .setDuration(ANIM_COLLAPSE_WIDTH_MS);
        widthAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                int width = (Integer) animation.getAnimatedValue();
                view.getLayoutParams().width = width;
                view.setX(centerX(width));
                view.requestLayout();
            }
        });

        AnimatorSet animatorSet = new AnimatorSet();
        animatorSet.setInterpolator(new AccelerateDecelerateInterpolator());
        animatorSet.playSequentially(heightAnimator, widthAnimator);
        animatorSet.addListener(new Animator.AnimatorListener() {
            @Override
            public void onAnimationStart(Animator animation) {
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                onViewHidden(event);
                view.getLayoutParams().width = TI_MINIMUM_WIDTH;
                view.setX(0);
                view.setVisibility(View.INVISIBLE);
            }

            @Override
            public void onAnimationCancel(Animator animation) {
            }

            @Override
            public void onAnimationRepeat(Animator animation) {
            }
        });
        animatorSet.start();
    }

    // Nudges the bar up slightly before collapsing, when it is not anchored at the top.
    private void animatePosition(final int event) {
        TranslateAnimation animate = new TranslateAnimation(0f, 0f, 0f, -35.0f);
        animate.setDuration(ANIMATION_DURATION);
        animate.setFillAfter(true);
        animate.setAnimationListener(new Animation.AnimationListener() {
            @Override
            public void onAnimationStart(Animation animation) {
            }

            @Override
            public void onAnimationEnd(Animation animation) {
                startDismissAnimation(event);
            }

            @Override
            public void onAnimationRepeat(Animation animation) {
            }
        });
        mView.startAnimation(animate);
    }

    final void hideView(int event) {
        if (mView.getVisibility() != View.VISIBLE || isBeingDragged()) {
            onViewHidden(event);
            return;
        }

        if (event == Callback.DISMISS_EVENT_TIMEOUT || event == Callback.DISMISS_EVENT_ACTION) {
            // collapse animation path
            float y = mView.getY();
            if (y == mDisplayY) {
                startDismissAnimation(event);
            } else {
                animatePosition(event);
            }
        } else {
            animateViewOut(event);
        }
    }

    private void onViewHidden(int event) {
        final ViewParent parent = mView.getParent();
        if (parent == null) {
            return;
        }

        SnackbarManager.getInstance()
                .onDismissed(mManagerCallback);

        if (mCallback != null) {
            mCallback.onDismissed(this, event);
        }

        if (parent instanceof ViewGroup) {
            ((ViewGroup) parent).removeView(mView);
        }
    }

    private boolean isBeingDragged() {
        final ViewGroup.LayoutParams lp = mView.getLayoutParams();

        if (lp instanceof CoordinatorLayout.LayoutParams) {
            final CoordinatorLayout.LayoutParams cllp = (CoordinatorLayout.LayoutParams) lp;
            final CoordinatorLayout.Behavior behavior = cllp.getBehavior();

            if (behavior instanceof SwipeDismissBehavior) {
                return ((SwipeDismissBehavior) behavior).getDragState()
                        != SwipeDismissBehavior.STATE_IDLE;
            }
        }
        return false;
    }

    public static class SnackbarLayout extends LinearLayout {
        private TextView mMessageView;
        private Button mActionView;
        private TextView mTimerText;
        private LinearLayout mButtonView;
        private Button mCancelBtn;
        private Button mSubmitBtn;

        private int mMaxWidth;
        private final int mMaxInlineActionWidth;

        private int mLayoutHeight = 0;

        interface OnLayoutChangeListener {
            void onLayoutInit(View view, int height);

            void onLayoutChange(View view, int left, int top, int right, int bottom);
        }

        interface OnAttachStateChangeListener {
            void onViewAttachedToWindow(View v);

            void onViewDetachedFromWindow(View v);
        }

        private OnLayoutChangeListener mOnLayoutChangeListener;
        private OnAttachStateChangeListener mOnAttachStateChangeListener;

        public SnackbarLayout(Context context) {
            this(context, null);
        }

        public SnackbarLayout(Context context, AttributeSet attrs) {
            super(context, attrs);
            TypedArray a = context.obtainStyledAttributes(attrs, R.styleable.SnackbarLayout);
            mMaxWidth = a.getDimensionPixelSize(R.styleable.SnackbarLayout_android_maxWidth, -1);
            mMaxInlineActionWidth = a.getDimensionPixelSize(
                    R.styleable.SnackbarLayout_maxActionInlineWidth, -1);
            if (a.hasValue(R.styleable.SnackbarLayout_elevation)) {
                ViewCompat.setElevation(this, a.getDimensionPixelSize(
                        R.styleable.SnackbarLayout_elevation, 0));
            }
            a.recycle();

            setClickable(true);


            LayoutInflater.from(context)
                    .inflate(R.layout.tsnackbar_layout_include, this);

            ViewCompat.setAccessibilityLiveRegion(this,
                    ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE);
        }

        @Override
        protected void onFinishInflate() {
            super.onFinishInflate();
            mMessageView = findViewById(R.id.snackbar_text);
            mActionView = findViewById(R.id.snackbar_action);
            mTimerText = findViewById(R.id.snackbar_timer_text);
            mButtonView = findViewById(R.id.snackbar_action_layout);
            mCancelBtn = findViewById(R.id.snackbar_action_cancel);
            mSubmitBtn = findViewById(R.id.snackbar_action_submit);
        }

        TextView getMessageView() {
            return mMessageView;
        }

        Button getActionView() {
            return mActionView;
        }

        TextView getTimerText() {
            return mTimerText;
        }

        LinearLayout getButtonLayout() {
            return mButtonView;
        }

        Button getCancelBtn() {
            return mCancelBtn;
        }

        Button getSubmitBtn() {
            return mSubmitBtn;
        }

        int getLayoutHeight() {
            return mLayoutHeight;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);

            if (mMaxWidth > 0 && getMeasuredWidth() > mMaxWidth) {
                widthMeasureSpec = MeasureSpec.makeMeasureSpec(mMaxWidth, MeasureSpec.EXACTLY);
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            }

            final int multiLineVPadding = getResources().getDimensionPixelSize(
                    R.dimen.design_snackbar_padding_vertical_2lines);
            final int singleLineVPadding = getResources().getDimensionPixelSize(
                    R.dimen.design_snackbar_padding_vertical);
            final boolean isMultiLine = mMessageView.getLayout()
                    .getLineCount() > 1;

            boolean remeasure = false;
            if (isMultiLine && mMaxInlineActionWidth > 0
                    && mActionView.getMeasuredWidth() > mMaxInlineActionWidth) {
                if (updateViewsWithinLayout(VERTICAL, multiLineVPadding,
                        multiLineVPadding - singleLineVPadding)) {
                    remeasure = true;
                }
            } else {
                final int messagePadding = isMultiLine ? multiLineVPadding : singleLineVPadding;
                if (updateViewsWithinLayout(HORIZONTAL, messagePadding, messagePadding)) {
                    remeasure = true;
                }
            }

            if (remeasure) {
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            }
        }

        void animateChildrenIn(int delay, int duration) {
            mMessageView.setAlpha(0f);
            ViewCompat.animate(mMessageView)
                    .alpha(1f)
                    .setDuration(duration)
                    .setStartDelay(delay)
                    .start();

            if (mActionView.getVisibility() == VISIBLE) {
                mActionView.setAlpha(0f);
                ViewCompat.animate(mActionView)
                        .alpha(1f)
                        .setDuration(duration)
                        .setStartDelay(delay)
                        .start();
            }
        }

        void animateChildrenOut(int delay, int duration) {
            mMessageView.setAlpha(1f);
            ViewCompat.animate(mMessageView)
                    .alpha(0f)
                    .setDuration(duration)
                    .setStartDelay(delay)
                    .start();

            if (mActionView.getVisibility() == VISIBLE) {
                mActionView.setAlpha(1f);
                ViewCompat.animate(mActionView)
                        .alpha(0f)
                        .setDuration(duration)
                        .setStartDelay(delay)
                        .start();
            }
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            if (mOnLayoutChangeListener != null) {
                mLayoutHeight = b - t;
                mOnLayoutChangeListener.onLayoutInit(this, mLayoutHeight);
                mOnLayoutChangeListener.onLayoutChange(this, l, t, r, b);
            }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (mOnAttachStateChangeListener != null) {
                mOnAttachStateChangeListener.onViewAttachedToWindow(this);
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            if (mOnAttachStateChangeListener != null) {
                mOnAttachStateChangeListener.onViewDetachedFromWindow(this);
            }
        }

        void setOnLayoutChangeListener(OnLayoutChangeListener onLayoutChangeListener) {
            mOnLayoutChangeListener = onLayoutChangeListener;
        }

        void setOnAttachStateChangeListener(OnAttachStateChangeListener listener) {
            mOnAttachStateChangeListener = listener;
        }

        private boolean updateViewsWithinLayout(final int orientation,
                                                final int messagePadTop, final int messagePadBottom) {
            boolean changed = false;
            if (orientation != getOrientation()) {
                setOrientation(orientation);
                changed = true;
            }
            if (mMessageView.getPaddingTop() != messagePadTop
                    || mMessageView.getPaddingBottom() != messagePadBottom) {
                updateTopBottomPadding(mMessageView, messagePadTop, messagePadBottom);
                changed = true;
            }
            return changed;
        }

        private static void updateTopBottomPadding(View view, int topPadding, int bottomPadding) {
            if (ViewCompat.isPaddingRelative(view)) {
                ViewCompat.setPaddingRelative(view,
                        ViewCompat.getPaddingStart(view), topPadding,
                        ViewCompat.getPaddingEnd(view), bottomPadding);
            } else {
                view.setPadding(view.getPaddingLeft(), topPadding,
                        view.getPaddingRight(), bottomPadding);
            }
        }
    }

    final class Behavior extends SwipeDismissBehavior<SnackbarLayout> {
        @Override
        public boolean canSwipeDismissView(@NonNull View child) {
            return child instanceof SnackbarLayout;
        }

        @Override
        public boolean onInterceptTouchEvent(CoordinatorLayout parent, @NonNull SnackbarLayout child,
                                             MotionEvent event) {


            if (parent.isPointInChildBounds(child, (int) event.getX(), (int) event.getY())) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        SnackbarManager.getInstance()
                                .cancelTimeout(mManagerCallback);
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        SnackbarManager.getInstance()
                                .restoreTimeout(mManagerCallback);
                        break;
                }
            }

            return super.onInterceptTouchEvent(parent, child, event);
        }
    }
}
