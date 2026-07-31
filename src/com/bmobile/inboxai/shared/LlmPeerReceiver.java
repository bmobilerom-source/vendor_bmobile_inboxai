/*
 * Copyright (C) 2026 BMobile
 */
package com.bmobile.inboxai.shared;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.bmobile.inboxai.security.InboxAccessGuard;

/** Unloads inbox LLM weights when Study Helper needs RAM; imports shared tutor models. */
public class LlmPeerReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) {
            return;
        }
        if (!InboxAccessGuard.allowTutorPeer(context)) {
            return;
        }
        if (BMobileAiLlmCoordinator.ACTION_UNLOAD_PEER.equals(intent.getAction())) {
            BMobileAiLlmCoordinator.unloadLocal(context);
            return;
        }
        if (BMobileAiLlmCoordinator.ACTION_SYNC_SHARED_MODEL.equals(intent.getAction())) {
            int mode = intent.getIntExtra(BMobileAiLlmCoordinator.EXTRA_TARGET_MODE,
                    BMobileAiLlmCoordinator.SHARED_LOW_RAM_MODE);
            SharedModelImporter.ensureFromTutor(context, mode);
        }
    }
}
