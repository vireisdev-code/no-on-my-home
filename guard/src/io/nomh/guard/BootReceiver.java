package io.nomh.guard;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * No boot: re-agenda o job periodico e aplica a lista imediatamente.
 * As regras de iptables vivem so em memoria, entao esse passo e o que faz o bloqueio
 * "resistir a reloads do aparelho".
 */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        Log.i(Guard.TAG, "boot/replace recebido: " + action);
        SyncJobService.schedulePeriodic(context);
        SyncJobService.syncNow(context);
    }
}
