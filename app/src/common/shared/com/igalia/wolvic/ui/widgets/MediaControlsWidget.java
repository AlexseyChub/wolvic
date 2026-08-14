/* -*- Mode: Java; c-basic-offset: 4; tab-width: 4; indent-tabs-mode: nil; -*-
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package com.igalia.wolvic.ui.widgets;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.databinding.DataBindingUtil;

import com.igalia.wolvic.R;
import com.igalia.wolvic.browser.Media;
import com.igalia.wolvic.browser.api.WMediaSession;
import com.igalia.wolvic.browser.api.WSession;
import com.igalia.wolvic.databinding.MediaControlsBinding;
import com.igalia.wolvic.ui.views.MediaSeekBar;
import com.igalia.wolvic.ui.views.VolumeControl;
import com.igalia.wolvic.ui.widgets.menus.VideoProjectionMenuWidget;

public class MediaControlsWidget extends UIWidget implements WMediaSession.Delegate {

    private MediaControlsBinding mBinding;
    private Media mMedia;
    private Runnable mBackHandler;
    private Rect mOffsetViewBounds;
    private VideoProjectionMenuWidget mProjectionMenu;
    static long VOLUME_SLIDER_CHECK_DELAY = 1000;
    private Handler mVolumeCtrlHandler = new Handler(Looper.getMainLooper());
    private boolean mHideVolumeSlider = false;
    private Runnable mVolumeCtrlRunnable;
    private double mEstimatedTime;
    private long mLastEstimateTick;
    private final Runnable mPositionTicker = new Runnable() {
        @Override
        public void run() {
            if (mMedia == null) {
                return;
            }
            final long now = SystemClock.elapsedRealtime();
            if (mLastEstimateTick == 0) {
                mLastEstimateTick = now;
            }
            if (mMedia.isPlaying()) {
                mEstimatedTime += (now - mLastEstimateTick) / 1000.0;
            }
            mLastEstimateTick = now;
            final double duration = mMedia.getDuration();
            if (duration > 0) {
                mEstimatedTime = Math.min(mEstimatedTime, duration);
                mBinding.mediaControlSeekBar.setDuration(duration);
            }
            mBinding.mediaControlSeekBar.setSeekable(isCurrentMediaSeekable());
            mBinding.mediaControlSeekBar.setCurrentTime(mEstimatedTime);
            postDelayed(this, 250);
        }
    };

    public MediaControlsWidget(Context aContext) {
        super(aContext);
        initialize();
    }

    public MediaControlsWidget(Context aContext, AttributeSet aAttrs) {
        super(aContext, aAttrs);
        initialize();
    }

    public MediaControlsWidget(Context aContext, AttributeSet aAttrs, int aDefStyle) {
        super(aContext, aAttrs, aDefStyle);
        initialize();
    }

    private void initialize() {
        updateUI();
    }

    private void updateUI() {
        removeAllViews();

        LayoutInflater inflater = LayoutInflater.from(getContext());
        mBinding = DataBindingUtil.inflate(inflater, R.layout.media_controls, this, true);
        mBinding.setPlaying(true);
        mBinding.setMuted(false);

        mOffsetViewBounds = new Rect();

        mVolumeCtrlRunnable = () -> {
            if ((mHideVolumeSlider) && (mBinding.volumeControl.getVisibility() == View.VISIBLE)) {
                mBinding.volumeControl.setVisibility(View.INVISIBLE);
                stopVolumeCtrlHandler();
            }
        };

        mBinding.mediaPlayButton.setOnClickListener(v -> {
            if (mMedia.isEnded()) {
                mMedia.seek(0);
                mMedia.play();
            } else if (mMedia.isPlaying()) {
                mMedia.pause();
            } else {
                mMedia.play();
            }

            mBinding.mediaPlayButton.requestFocusFromTouch();
        });

        mBinding.mediaSeekBackwardButton.setOnClickListener(v -> seekBackward());

        mBinding.mediaSeekForwardButton.setOnClickListener(v -> seekForward());

        mBinding.mediaProjectionButton.setOnClickListener(v -> {
            mBinding.mediaProjectionButton.dismissTooltip();
            WidgetPlacement placement = mProjectionMenu.getPlacement();
            placement.parentHandle = this.getHandle();
            placement.worldWidth = 0.5f;
            placement.parentAnchorX = 0.65f;
            placement.parentAnchorY = 0.4f;
            placement.cylinder = false;
            if (mProjectionMenu.isVisible()) {
                mProjectionMenu.hide(KEEP_WIDGET);

            } else {
                mProjectionMenu.show(REQUEST_FOCUS);
            }
            mWidgetManager.updateWidget(mProjectionMenu);
        });

        mBinding.mediaVolumeButton.setOnClickListener(v -> {
            if (mMedia.isMuted()) {
                mMedia.setMuted(false);
            } else {
                mMedia.setMuted(true);
                mBinding.volumeControl.setVolume(0);
            }
            mBinding.setMuted(mMedia.isMuted());
            mBinding.mediaVolumeButton.requestFocusFromTouch();
        });

        mBinding.mediaBackButton.setOnClickListener(v -> {
            if (mBackHandler != null) {
                mBackHandler.run();
            }
            mBinding.mediaBackButton.requestFocusFromTouch();
        });

        mBinding.mediaControlSeekBar.getLeftTextView().setOnClickListener(v -> {
            mMedia.seek(0);
        });

        mBinding.mediaControlSeekBar.getRightTextView().setOnClickListener(v -> {
            mMedia.seek(mMedia.getDuration());
        });

        mBinding.mediaControlSeekBar.setDelegate(new MediaSeekBar.Delegate() {
            @Override
            public void onSeekDragStart() {
                mBinding.mediaControlSeekLabel.setVisibility(View.VISIBLE);
                mBinding.mediaControlSeekBar.requestFocusFromTouch();
            }

            @Override
            public void onSeek(double aTargetTime) {
                mMedia.seek(aTargetTime);
                mEstimatedTime = aTargetTime;
                mLastEstimateTick = SystemClock.elapsedRealtime();
            }

            @Override
            public void onSeekDragEnd() {
                mBinding.mediaControlSeekLabel.setVisibility(View.GONE);
            }

            @Override
            public void onSeekHoverStart() {
                mBinding.mediaControlSeekLabel.setVisibility(View.VISIBLE);
            }

            @Override
            public void onSeekHoverEnd() {
                mBinding.mediaControlSeekLabel.setVisibility(View.GONE);
            }

            @Override
            public void onSeekPreview(String aText, double aRatio) {
                final int padding = WidgetPlacement.dpDimension(getContext(), R.dimen.media_controls_seek_bar_padding);
                mBinding.mediaControlSeekLabel.setText(aText);
                View childView = mBinding.mediaControlSeekBar.getSeekBarView();
                childView.getDrawingRect(mOffsetViewBounds);
                MediaControlsWidget.this.offsetDescendantRectToMyCoords(childView, mOffsetViewBounds);

                FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) mBinding.mediaControlSeekLabel.getLayoutParams();
                params.setMarginStart(mOffsetViewBounds.left + padding +
                        (int) (aRatio * (mOffsetViewBounds.width() - 2 * padding)) -
                        mBinding.mediaControlSeekLabel.getMeasuredWidth() / 2);
                mBinding.mediaControlSeekLabel.setLayoutParams(params);

                if (aRatio < 0 || aRatio > 1) {
                    mBinding.mediaControlSeekLabel.setVisibility(View.GONE);
                } else {
                    mBinding.mediaControlSeekLabel.setVisibility(View.VISIBLE);
                }
            }
        });


        mBinding.volumeControl.setDelegate(new VolumeControl.Delegate() {

            @Override
            public void onVolumeChange(double aVolume) {
                mMedia.setVolume(aVolume);
                if (mMedia.isMuted()) {
                    mMedia.setMuted(false);
                }
                mBinding.volumeControl.requestFocusFromTouch();
            }

            @Override
            public void onSeekBarActionCancelled() {
                mHideVolumeSlider = true;
                startVolumeCtrlHandler();
            }
        });


        this.setOnHoverListener((v, event) -> {
            if (mMedia == null) {
                return false;
            }
           /*this handles the case where the user
              holds the volume slider up/down past the volume control
              control then hovers, which wont be picked up by the
              volume control hover listener.  in this case the widget itself
              needs to handle this case
            */
            if ((event.getX() < 0) || (event.getY() < 0)) {
                mHideVolumeSlider = true;
                startVolumeCtrlHandler();
            }

            return false;
        });
        mBinding.mediaVolumeButton.setOnHoverListener((v, event) -> {
            // Only show the volume control when it's supported
            if (!mMedia.canCtrlVolume()) {
                return false;
            }

            float startY = v.getY();
            float maxY = startY + v.getHeight();
            //for this we only hide on the left side of volume button or outside y area of button
            if ((event.getX() <= 0) || (event.getX() >= v.getWidth()) || (!(event.getY() > startY && event.getY() < maxY))) {
                mHideVolumeSlider = true;
                startVolumeCtrlHandler();
            } else {
                mBinding.volumeControl.setVisibility(View.VISIBLE);
                mHideVolumeSlider = false;
                stopVolumeCtrlHandler();
            }
            return false;
        });

        mBinding.volumeControl.setOnHoverListener((v, event) -> {
            float startY = 0;
            float maxY = startY + v.getHeight();
            if ((event.getX() > 0 && event.getX() < v.getWidth()) && (event.getY() > startY && event.getY() < maxY)) {
                mHideVolumeSlider = false;
                stopVolumeCtrlHandler();
            }
            //for this we only hide on the right side of volume button or outside y area of button
            else if ((event.getX() <= 0) || (event.getX() >= v.getWidth()) || (!(event.getY() > startY && event.getY() < maxY))) {
                mHideVolumeSlider = true;
                startVolumeCtrlHandler();
            }
            return false;
        });
    }

    private void seekForward() {
        if (mMedia == null) {
            return;
        }
        double t = mMedia.getCurrentTime() + 30;
        if (mMedia.getDuration() > 0) {
            t = Math.min(mMedia.getDuration(), t);
        }
        mMedia.seek(t);
        mEstimatedTime = t;
        mBinding.mediaSeekForwardButton.requestFocusFromTouch();
    }

    private void seekBackward() {
        if (mMedia == null) {
            return;
        }
        final double target = Math.max(0, mEstimatedTime - 10.0f);
        mMedia.seek(target);
        mEstimatedTime = target;
        mBinding.mediaSeekBackwardButton.requestFocusFromTouch();
    }

    private boolean isCurrentMediaSeekable() {
        if (mMedia == null) {
            return false;
        }

        // Gecko may omit SEEK_TO for a directly opened MP4 even though it
        // reports a finite duration and seekTo() works. Treat finite media as
        // seekable so the VR controls do not incorrectly label it as LIVE.
        final double duration = mMedia.getDuration();
        return mMedia.canSeek()
                || (duration > 0 && !Double.isInfinite(duration) && !Double.isNaN(duration));
    }

    @Override
    public void handleHoverEvent(MotionEvent aEvent) {
        if (mMedia == null) {
            return;
        }

        if (aEvent.getAction() == MotionEvent.ACTION_SCROLL) {
            setVisible(true);

            final float aX = aEvent.getAxisValue(MotionEvent.AXIS_HSCROLL);
            final float aY = aEvent.getAxisValue(MotionEvent.AXIS_VSCROLL);

            if (aX > 0) {
                seekForward();
            } else {
                seekBackward();
            }
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);

        updateUI();
    }

    @Override
    protected void initializeWidgetPlacement(WidgetPlacement aPlacement) {
        Context context = getContext();
        aPlacement.worldWidth = WidgetPlacement.floatDimension(getContext(), R.dimen.media_controls_world_width);
        aPlacement.width = WidgetPlacement.dpDimension(context, R.dimen.media_controls_container_width);
        aPlacement.height = WidgetPlacement.dpDimension(context, R.dimen.media_controls_container_height);
        aPlacement.translationY = WidgetPlacement.unitFromMeters(getContext(), R.dimen.settings_world_y) -
                WidgetPlacement.unitFromMeters(getContext(), R.dimen.window_world_y);
        aPlacement.translationZ = WidgetPlacement.unitFromMeters(context, R.dimen.media_controls_world_z);
        aPlacement.anchorX = 0.45f;
        aPlacement.anchorY = 0.5f;
        aPlacement.parentAnchorX = 0.5f;
        aPlacement.parentAnchorY = 0.0f;
        aPlacement.cylinder = false;
    }

    public void setParentWidget(int aHandle) {
        mWidgetPlacement.parentHandle = aHandle;
    }

    public void setProjectionMenuWidget(VideoProjectionMenuWidget aWidget) {
        mProjectionMenu = aWidget;
    }

    public void setBackHandler(Runnable aRunnable) {
        mBackHandler = aRunnable;
    }

    public void dismissDetachedTooltips() {
        mBinding.mediaProjectionButton.dismissTooltip();
    }

    @Override
    public void releaseWidget() {
        removeCallbacks(mPositionTicker);
        super.releaseWidget();
    }

    public void setMedia(Media aMedia) {
        if (mMedia != null && mMedia == aMedia) {
            return;
        }
        if (mMedia != null) {
            mMedia.removeMediaListener(this);
        }
        mMedia = aMedia;
        boolean enabled = mMedia != null;
        mBinding.mediaPlayButton.setEnabled(enabled);
        mBinding.mediaVolumeButton.setEnabled(enabled);
        mBinding.mediaSeekForwardButton.setEnabled(enabled);
        mBinding.mediaSeekBackwardButton.setEnabled(enabled);
        mBinding.mediaControlSeekBar.setEnabled(enabled);

        if (mMedia == null) {
            return;
        }

        mBinding.mediaControlSeekBar.setCurrentTime(mMedia.getCurrentTime());
        mEstimatedTime = mMedia.getCurrentTime();
        mLastEstimateTick = SystemClock.elapsedRealtime();
        mBinding.mediaControlSeekBar.setDuration(mMedia.getDuration());
        mBinding.setPlaying(mMedia.isPlaying());
        mBinding.mediaControlSeekBar.setSeekable(isCurrentMediaSeekable());

        // Some Gecko media sessions publish their finite duration shortly after
        // the controls are attached. Refresh without requiring an initial seek.
        postDelayed(this::refreshSeekBarState, 250);
        postDelayed(this::refreshSeekBarState, 1000);
        removeCallbacks(mPositionTicker);
        post(mPositionTicker);

        mMedia.addMediaListener(this);
    }

    private void refreshSeekBarState() {
        if (mMedia == null) {
            return;
        }
        mBinding.mediaControlSeekBar.setDuration(mMedia.getDuration());
        mBinding.mediaControlSeekBar.setCurrentTime(mMedia.getCurrentTime());
        mBinding.mediaControlSeekBar.setSeekable(isCurrentMediaSeekable());
    }

    public void setProjectionSelectorEnabled(boolean aEnabled) {
        mBinding.mediaProjectionButton.setEnabled(aEnabled);
    }

    private void startVolumeCtrlHandler() {
        mVolumeCtrlHandler.postDelayed(mVolumeCtrlRunnable, VOLUME_SLIDER_CHECK_DELAY);
    }

    public void stopVolumeCtrlHandler() {
        mVolumeCtrlHandler.removeCallbacks(mVolumeCtrlRunnable);
    }

    @Override
    public void onActivated(@NonNull WSession session, @NonNull WMediaSession mediaSession) {

    }

    @Override
    public void onDeactivated(@NonNull WSession session, @NonNull WMediaSession mediaSession) {

    }

    @Override
    public void onMetadata(@NonNull WSession session, @NonNull WMediaSession mediaSession, @NonNull WMediaSession.Metadata meta) {

    }

    @Override
    public void onFeatures(@NonNull WSession session, @NonNull WMediaSession mediaSession, long features) {
        mBinding.mediaControlSeekBar.setSeekable(isCurrentMediaSeekable());
    }

    @Override
    public void onPlay(@NonNull WSession session, @NonNull WMediaSession mediaSession) {
        mBinding.setPlaying(true);
    }

    @Override
    public void onPause(@NonNull WSession session, @NonNull WMediaSession mediaSession) {
        mBinding.setPlaying(false);
    }

    @Override
    public void onStop(@NonNull WSession session, @NonNull WMediaSession mediaSession) {

    }

    @Override
    public void onPositionState(@NonNull WSession session, @NonNull WMediaSession mediaSession, @NonNull WMediaSession.PositionState state) {
        mEstimatedTime = state.position;
        mLastEstimateTick = SystemClock.elapsedRealtime();
        mBinding.mediaControlSeekBar.setSeekable(isCurrentMediaSeekable());
        mBinding.mediaControlSeekBar.setDuration(mMedia.getDuration());
        mBinding.mediaControlSeekBar.setCurrentTime(state.position);
    }

    @Override
    public void onFullscreen(@NonNull WSession session, @NonNull WMediaSession mediaSession, boolean enabled, @Nullable WMediaSession.ElementMetadata meta) {

    }

    /*

    @Override
    public void onVolumeChange(MediaElement mediaElement, double volume, boolean muted) {
        if (!mBinding.mediaVolumeButton.isEnabled()) {
            return;
        }
        mBinding.setMuted(muted);
        mBinding.volumeControl.setVolume(volume);
        mBinding.volumeControl.setMuted(muted);
    }

    @Override
    public void onLoadProgress(MediaElement mediaElement, MediaElement.LoadProgressInfo progressInfo) {
        if (progressInfo.buffered != null) {
            mBinding.mediaControlSeekBar.setBuffered(progressInfo.buffered[progressInfo.buffered.length - 1].end);
        }
    }

     */
}
