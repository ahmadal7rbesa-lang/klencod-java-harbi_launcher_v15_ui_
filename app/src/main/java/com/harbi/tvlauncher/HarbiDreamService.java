package com.harbi.tvlauncher;

import android.service.dreams.DreamService;
import android.view.KeyEvent;

/**
 * Android TV screensaver (Daydream): clock, prayer times and adhkar.
 * Select it from the receiver's screensaver settings; the launcher also
 * shows the same screen after an idle period on its own.
 */
public class HarbiDreamService extends DreamService {

    private ScreensaverView view;

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(true);
        setFullscreen(true);
        view = new ScreensaverView(this);
        view.setFocusable(true);
        view.setFocusableInTouchMode(true);
        view.setOnClickListener(v -> finish());
        view.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                finish();
                return true;
            }
            return false;
        });
        setContentView(view);
        view.requestFocus();
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        if (view != null) {
            view.start();
            view.requestFocus();
        }
    }

    @Override
    public void onDreamingStopped() {
        if (view != null) view.stop();
        super.onDreamingStopped();
    }

    @Override
    public void onDetachedFromWindow() {
        if (view != null) view.stop();
        super.onDetachedFromWindow();
    }
}
