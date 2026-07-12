/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.overlay;

import android.content.Context;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.os.Build;

import java.util.List;

/** Detect active media playback so overlays do not interrupt music/video. */
public final class InboxMediaGuard {

    private InboxMediaGuard() {}

    /** True when music or other media is actively playing on the device. */
    public static boolean isPlaybackActive(Context context) {
        AudioManager am = context.getSystemService(AudioManager.class);
        if (am == null) {
            return false;
        }
        if (am.isMusicActive()) {
            return true;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            List<AudioPlaybackConfiguration> configs = am.getActivePlaybackConfigurations();
            for (AudioPlaybackConfiguration config : configs) {
                if (config != null && config.isActive()) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Skip overlay windows while media is playing — they can mute playback on some devices. */
    public static boolean shouldAvoidOverlay(Context context) {
        return isPlaybackActive(context);
    }

    /** Do not cancel shade notifications while media is playing (may be the player control). */
    public static boolean shouldDeferNotificationCancel(Context context) {
        return isPlaybackActive(context);
    }
}
