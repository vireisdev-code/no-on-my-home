package io.nomh.guard;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Baixa lists/ips.txt e lists/cidrs.txt do repositorio, monta um script sh e aplica com
 * `su 0 sh <script>` numa cadeia de iptables propria (NOMH) pendurada em OUTPUT e FORWARD.
 *
 * A execucao como root passa pelo adbd local (127.0.0.1:5555): um app nao consegue chamar `su`
 * direto porque o Android usa no_new_privs (o setuid do su e ignorado). O adbd roda como `shell`,
 * e o shell pode `su 0`. Ver AdbLocal.
 *
 * Idempotente: a cada execucao a cadeia e limpa e repovoada; nunca mexe nas regras do Android.
 * Download ruim ou lista vazia NAO altera as regras (o bloqueio anterior fica).
 */
final class Guard {
    static final String TAG = "NomhGuard";
    static final String CHAIN = "NOMH";
    static final String DEF_BASE = "https://raw.githubusercontent.com/vireisdev-code/no-on-my-home/main/";
    private static final String[] FILES = {"lists/ips.txt", "lists/cidrs.txt"};
    private static final Pattern TARGET = Pattern.compile("^(\\d{1,3}\\.){3}\\d{1,3}(/\\d{1,2})?$");
    private static final String[] SU = {"/system/xbin/su", "/system/bin/su", "su"};

    /** Porta do adbd local (o adbd roda como shell, que pode usar su 0). */
    static volatile int ADB_PORT = 5555;

    /** Ultimo erro de consulta/aplicacao (diagnostico no log e na tela). */
    static volatile String LAST_ERROR = "";

    private Guard() {
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("guard", Context.MODE_PRIVATE);
    }

    /** Diretorio que o shell do adbd consegue ler (o script e executado por ele). */
    static File dir(Context c) {
        File d = c.getExternalFilesDir(null);
        if (d == null) d = c.getCacheDir();
        if (!d.exists()) d.mkdirs();
        return d;
    }

    static String base(Context c) {
        return prefs(c).getString("base", DEF_BASE);
    }

    static final class Result {
        final boolean ok;
        final String message;
        final int rules;

        Result(boolean ok, String message, int rules) {
            this.ok = ok;
            this.message = message;
            this.rules = rules;
        }

        public String toString() {
            return (ok ? "OK" : "ERRO") + " | " + message + " | regras=" + rules;
        }
    }

    /** Baixa, valida e aplica. Grava o estado para consulta e devolve o resultado. */
    static synchronized Result sync(Context c) {
        long t0 = System.currentTimeMillis();
        List<String> targets = new ArrayList<String>();
        StringBuilder canon = new StringBuilder();
        String origin = base(c);
        try {
            for (String f : FILES) {
                String body = fetch(origin + f);
                String[] lines = body.split("\n");
                for (int i = 0; i < lines.length; i++) {
                    String line = lines[i].trim();
                    if (line.length() == 0 || line.charAt(0) == '#') continue;
                    if (!TARGET.matcher(line).matches()) continue;
                    if (!targets.contains(line)) {
                        targets.add(line);
                        canon.append(line).append('\n');
                    }
                }
            }
        } catch (Exception e) {
            return save(c, new Result(false, "download: " + e, rulesCount(c)), t0);
        }
        if (targets.isEmpty()) {
            return save(c, new Result(false, "lista vazia ou invalida - regras preservadas", rulesCount(c)), t0);
        }
        try {
            File script = new File(dir(c), "apply.sh");
            StringBuilder sb = new StringBuilder();
            sb.append("#!/system/bin/sh\n");
            sb.append("iptables -w -N ").append(CHAIN).append(" 2>/dev/null || iptables -w -F ")
              .append(CHAIN).append(" 2>/dev/null\n");
            for (int i = 0; i < targets.size(); i++) {
                sb.append("iptables -w -A ").append(CHAIN).append(" -d ")
                  .append(targets.get(i)).append(" -j DROP\n");
            }
            sb.append("iptables -w -C OUTPUT -j ").append(CHAIN)
              .append(" 2>/dev/null || iptables -w -I OUTPUT 1 -j ").append(CHAIN).append("\n");
            sb.append("iptables -w -C FORWARD -j ").append(CHAIN)
              .append(" 2>/dev/null || iptables -w -I FORWARD 1 -j ").append(CHAIN).append("\n");
            sb.append("iptables -w -S ").append(CHAIN).append(" | wc -l\n");
            write(script, sb.toString());

            String out = runRoot(script.getAbsolutePath());
            int rules = parseCount(out);
            if (rules < targets.size()) {
                return save(c, new Result(false, "aplicou " + rules + " de " + targets.size()
                        + " regras: " + lastLine(out), rules), t0);
            }
            prefs(c).edit().putString("sha", sha256(canon.toString())).apply();
            return save(c, new Result(true, targets.size() + " destinos de " + origin, rules), t0);
        } catch (Exception e) {
            return save(c, new Result(false, "aplicar: " + e, rulesCount(c)), t0);
        }
    }

    private static Result save(Context c, Result r, long t0) {
        long ms = System.currentTimeMillis() - t0;
        SharedPreferences.Editor e = prefs(c).edit();
        e.putBoolean("ok", r.ok)
         .putString("msg", r.message)
         .putInt("rules", r.rules)
         .putLong("when", System.currentTimeMillis())
         .putLong("ms", ms)
         .apply();
        Log.i(TAG, r.toString());
        String human = "ultima sync: " + new java.util.Date() + "\n"
                + "resultado: " + r.toString() + "\n"
                + "origem: " + base(c) + "\n"
                + "sha da lista: " + prefs(c).getString("sha", "-") + "\n"
                + "duracao: " + ms + " ms\n";
        File dir = dir(c);
        try {
            write(new File(dir, "status.txt"), human);
        } catch (Exception ignored) {
        }
        return r;
    }

    static String status(Context c) {
        SharedPreferences p = prefs(c);
        long when = p.getLong("when", 0);
        if (when == 0) return "nunca sincronizou";
        return (p.getBoolean("ok", false) ? "OK" : "ERRO") + " | " + p.getString("msg", "")
                + " | regras=" + p.getInt("rules", 0) + " | " + new java.util.Date(when);
    }

    /** Quantas regras a cadeia tem agora (pergunta ao kernel via su). */
    static int rulesCount(Context c) {
        try {
            File f = new File(dir(c), "count.sh");
            write(f, "#!/system/bin/sh\niptables -w -S " + CHAIN + " 2>/dev/null | wc -l\n");
            String out = runRoot(f.getAbsolutePath());
            int n = parseCount(out);
            LAST_ERROR = (n == 0) ? ("consulta devolveu 0; saida=[" + out.trim() + "]") : "";
            return n;
        } catch (Exception e) {
            LAST_ERROR = "rulesCount: " + e;
            Log.w(TAG, LAST_ERROR);
            return 0;
        }
    }

    static String fetch(String url) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(15000);
        h.setReadTimeout(20000);
        h.setInstanceFollowRedirects(true);
        h.setRequestProperty("User-Agent", "NOMH-Guard/1.0 (+github.com/vireisdev-code/no-on-my-home)");
        h.setRequestProperty("Cache-Control", "no-cache");
        int code = h.getResponseCode();
        if (code != 200) throw new Exception("HTTP " + code + " em " + url);
        InputStream in = h.getInputStream();
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n;
        while ((n = in.read(b)) > 0) buf.write(b, 0, n);
        in.close();
        return new String(buf.toByteArray(), StandardCharsets.UTF_8);
    }

    /**
     * Executa o script como root.
     *
     * Caminho preferido: adbd local (127.0.0.1) -> `su 0 sh <script>`, porque o adbd roda como
     * `shell` e o `su` aceita shell. Um app nao consegue `su` direto (no_new_privs ignora o setuid).
     * Fallback: execucao direta de su (aparelhos onde o app e permitido).
     */
    static String runRoot(String scriptPath) throws Exception {
        IOException adbFail = null;
        try {
            AdbLocal adb = AdbLocal.open(ADB_PORT, 3);
            try {
                return adb.shell("su 0 sh '" + scriptPath.replace("'", "'\\''") + "'");
            } finally {
                adb.close();
            }
        } catch (IOException e) {
            adbFail = e;
        }
        Exception last = adbFail;
        for (int i = 0; i < SU.length; i++) {
            String su = SU[i];
            try {
                ProcessBuilder pb = new ProcessBuilder(su, "0", "sh", scriptPath);
                pb.redirectErrorStream(true);
                Process p = pb.start();
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                InputStream in = p.getInputStream();
                byte[] b = new byte[4096];
                long deadline = System.currentTimeMillis() + 45000;
                int n;
                while ((n = in.read(b)) > 0) {
                    out.write(b, 0, n);
                    if (System.currentTimeMillis() > deadline) p.destroy();
                }
                p.waitFor(15, TimeUnit.SECONDS);
                String text = new String(out.toByteArray(), StandardCharsets.UTF_8);
                if (p.exitValue() == 0 || text.length() > 0) return text;
                last = new Exception("su " + su + " sem saida (exit " + p.exitValue() + ")");
            } catch (Exception e) {
                last = e;
            }
        }
        throw (last == null ? new Exception("su indisponivel") : last);
    }

    private static int parseCount(String out) {
        int last = 0;
        String[] lines = out.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.length() > 0 && line.matches("\\d+")) last = Integer.parseInt(line);
        }
        return last;
    }

    private static String lastLine(String s) {
        String[] l = s.trim().split("\n");
        return l.length == 0 ? s : l[l.length - 1];
    }

    private static String sha256(String s) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] d = md.digest(s.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < d.length; i++) sb.append(String.format("%02x", d[i]));
        return sb.toString();
    }

    static void write(File f, String content) throws Exception {
        OutputStream o = new FileOutputStream(f);
        try {
            o.write(content.getBytes(StandardCharsets.UTF_8));
        } finally {
            o.close();
        }
    }
}
