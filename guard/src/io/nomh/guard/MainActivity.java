package io.nomh.guard;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Tela minima: mostra o estado, quantas regras estao ativas e um botao para sincronizar. */
public class MainActivity extends Activity {
    private TextView status;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);
        root.setGravity(Gravity.START);

        TextView title = new TextView(this);
        title.setText("NOMH Guard");
        title.setTextSize(22);
        root.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        status = new TextView(this);
        status.setTextSize(14);
        status.setPadding(0, pad / 2, 0, pad / 2);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(status);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        Button sync = new Button(this);
        sync.setText("Sincronizar agora");
        sync.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                status.setText("sincronizando...");
                new Thread(new Runnable() {
                    public void run() {
                        Guard.sync(getApplicationContext());
                        show();
                    }
                }, "nomh-ui").start();
            }
        });
        root.addView(sync, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(root);
        SyncJobService.schedulePeriodic(this);
        show();
    }

    /** Estado + contagem de regras: a contagem abre socket, entao roda fora da thread da UI. */
    private void show() {
        final String saida = Guard.status(this);
        final String origem = Guard.base(this);
        new Thread(new Runnable() {
            public void run() {
                final int regras = Guard.rulesCount(MainActivity.this);
                final String erro = Guard.LAST_ERROR;
                runOnUiThread(new Runnable() {
                    public void run() {
                        status.setText("estado: " + saida
                                + "\n\norigem da lista: " + origem
                                + "\nregras ativas agora: " + regras
                                + (erro.length() == 0 ? "" : "\n\naviso: " + erro)
                                + "\n\no bloqueio e reaplicado no boot e a cada 1 hora.");
                    }
                });
            }
        }, "nomh-ui-rules").start();
    }
}
