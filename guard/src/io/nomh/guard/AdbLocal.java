package io.nomh.guard;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Cliente ADB minimo para falar com o adbd do PROPRIO aparelho em 127.0.0.1:5555.
 *
 * Por que isso e necessario: o Android marca os apps com `no_new_privs`, entao o bit setuid do
 * `su` e ignorado pelo kernel e um app NAO consegue virar root executando `su` direto
 * (a saida e "su: not allowed"). Ja o adbd roda como `shell`, que pode usar `su 0`.
 * Este cliente abre um socket para o adbd local e roda `shell:su 0 sh <script>`.
 *
 * Protocolo: CNXN -> OPEN("shell:<cmd>\0") -> WRTE/OKAY (ack de cada um) -> CLSE.
 * Sem RSA porque neste firmware `ro.adb.secure` e vazio (ADB sem autenticacao). Se o aparelho
 * exigir chave, o adbd responde AUTH e devolvemos erro explicativo.
 */
final class AdbLocal implements Closeable {
    private static final int CNXN = 0x4e584e43, AUTH = 0x48545541, OPEN = 0x4e45504f,
            OKAY = 0x59414b4f, WRTE = 0x45545257, CLSE = 0x45534c43;
    private static final int VERSION = 0x01000001, MAX_DATA = 256 * 1024;

    private final Socket socket;
    private final InputStream in;
    private final OutputStream out;
    private int nextLocalId = 1;

    private AdbLocal(Socket socket) throws IOException {
        this.socket = socket;
        this.in = socket.getInputStream();
        this.out = socket.getOutputStream();
        send(CNXN, VERSION, MAX_DATA, "host::\0".getBytes(StandardCharsets.UTF_8));
        // espera o CNXN do adbd (ou AUTH, se ele exigir chave)
        for (int i = 0; i < 8; i++) {
            Message m = read();
            if (m.command == CNXN) return;
            if (m.command == AUTH) throw new IOException("adbd exige chave (ro.adb.secure=1): ADB sem autenticacao indisponivel");
        }
        throw new IOException("adbd nao respondeu o handshake");
    }

    static AdbLocal open(int port, int attempts) throws IOException {
        IOException last = null;
        for (int i = 0; i < attempts; i++) {
            Socket s = new Socket();
            try {
                s.connect(new InetSocketAddress("127.0.0.1", port), 3000);
                s.setSoTimeout(30000);
                return new AdbLocal(s);
            } catch (IOException e) {
                last = e;
                try {
                    s.close();
                } catch (IOException ignored) {
                }
                if (i + 1 < attempts) {
                    try {
                        Thread.sleep(1500);
                    } catch (InterruptedException ignored) {
                    }
                }
            }
        }
        throw (last == null ? new IOException("sem adbd em 127.0.0.1:" + port) : last);
    }

    /** Roda um comando no shell do aparelho e devolve stdout+stderr juntos. */
    String shell(String command) throws IOException {
        int local = nextLocalId++;
        send(OPEN, local, 0, ("shell:" + command + "\0").getBytes(StandardCharsets.UTF_8));
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        while (true) {
            Message m = read();
            if (m.arg1 != local) continue;
            if (m.command == OKAY) {
                continue;
            } else if (m.command == WRTE) {
                result.write(m.data);
                send(OKAY, local, m.arg0, null);
            } else if (m.command == CLSE) {
                send(CLSE, local, m.arg0, null);
                return new String(result.toByteArray(), StandardCharsets.UTF_8);
            }
        }
    }

    @Override
    public void close() {
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }

    private static final class Message {
        int command, arg0, arg1;
        byte[] data = new byte[0];
    }

    private Message read() throws IOException {
        byte[] header = new byte[24];
        readFully(header);
        ByteBuffer b = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        Message m = new Message();
        m.command = b.getInt();
        m.arg0 = b.getInt();
        m.arg1 = b.getInt();
        int length = b.getInt();
        b.getInt();                                     // checksum (o adbd novo nao confere)
        int magic = b.getInt();
        if ((m.command ^ 0xffffffff) != magic) throw new IOException("mensagem ADB invalida");
        if (length < 0 || length > 1024 * 1024) throw new IOException("mensagem ADB grande demais");
        m.data = new byte[length];
        readFully(m.data);
        return m;
    }

    private void readFully(byte[] buf) throws IOException {
        int off = 0;
        while (off < buf.length) {
            int n = in.read(buf, off, buf.length - off);
            if (n < 0) throw new IOException("adbd fechou a conexao");
            off += n;
        }
    }

    private void send(int command, int arg0, int arg1, byte[] data) throws IOException {
        int length = data == null ? 0 : data.length;
        int sum = 0;
        if (data != null) for (int i = 0; i < data.length; i++) sum += data[i] & 0xff;
        ByteBuffer b = ByteBuffer.allocate(24 + length).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(command).putInt(arg0).putInt(arg1).putInt(length).putInt(sum).putInt(command ^ 0xffffffff);
        if (data != null) b.put(data);
        out.write(b.array());
        out.flush();
    }
}
