package io.nomh.guard;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Comandos por adb (broadcast explicito):
 *
 *   adb shell am broadcast -n io.nomh.guard/.CmdReceiver -a io.nomh.guard.SYNC
 *   adb shell am broadcast -n io.nomh.guard/.CmdReceiver -a io.nomh.guard.STATUS
 *   adb shell am broadcast -n io.nomh.guard/.CmdReceiver -a io.nomh.guard.CONFIG --es base <url>
 *
 * Tudo que fala rede (download e consulta ao adbd local) roda em thread propria: o Android
 * lanca NetworkOnMainThreadException se um socket for aberto na thread principal.
 *
 * Resultado em: logcat -s NomhGuard  e  /sdcard/Android/data/io.nomh.guard/files/status.txt
 */
public class CmdReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(final Context context, Intent intent) {
        String action = intent.getAction();
        if (action == null) return;
        final Context ctx = context.getApplicationContext();

        if ("io.nomh.guard.CONFIG".equals(action)) {
            String base = intent.getStringExtra("base");
            if (base != null && base.length() > 8) {
                if (!base.endsWith("/")) base = base + "/";
                Guard.prefs(ctx).edit().putString("base", base).apply();
                Log.i(Guard.TAG, "origem alterada para " + base);
            }
            SyncJobService.schedulePeriodic(ctx);
            SyncJobService.syncNow(ctx);
            return;
        }

        if ("io.nomh.guard.STATUS".equals(action)) {
            final String saida = Guard.status(ctx);
            final String origem = Guard.base(ctx);
            new Thread(new Runnable() {
                public void run() {
                    int regras = Guard.rulesCount(ctx);
                    Log.i(Guard.TAG, "status: " + saida + " | origem=" + origem
                            + " | regras agora=" + regras
                            + (Guard.LAST_ERROR.length() == 0 ? "" : " | aviso=" + Guard.LAST_ERROR));
                }
            }, "nomh-status").start();
            return;
        }

        // io.nomh.guard.SYNC (padrao)
        SyncJobService.schedulePeriodic(ctx);
        new Thread(new Runnable() {
            public void run() {
                Guard.sync(ctx);
            }
        }, "nomh-cmd").start();
    }
}
