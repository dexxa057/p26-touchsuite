package com.zinwa.p26touch;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Mutually-authenticated TCP loopback IPC client talking to p26-touchd on 127.0.0.1:26026.
 * Both participants prove knowledge of the DUMP-provisioned 256-bit secret via SHA-256 nonces
 * before any state or event is accepted.
 */
public final class IpcClient {
    public interface Listener {
        default void onConnected(boolean connected, int kbdW, int kbdH, int overrideMode, int profile, boolean swapYz) {}
        default void onGlideStart(int x, int y) {}
        default void onGlideMove(int x, int y, int dtMs) {}
        default void onGlideEnd(int x, int y) {}
        default void onGlideEnd(int x,int y,boolean guarded) { onGlideEnd(x,y); }
        default void onGlideCancel() {}
        default void onFlickStart(int token) {}
        default void onFlickEnd(int token,int column) {}
        default void onFlickUp(int column) {}
        default void onToggleSymbols() {}
        default void onWordDeleteStep(int delta) {}
        default void onWordDeleteEnd() {}
        default void onModeChanged(int overrideMode, int profile) {}
        default void onCtrlAction(char key) {}
        default void onSpeedKey(char key, boolean fromHold) {}
        default void onFnHoldChanged(boolean active) {}
        default void onFnKey(int linuxScanCode) {}
        default void onCursorTrackpadMode(boolean active) {}
        default void onCursorStep(int dxSteps, int dySteps, boolean select) {}
        default void onPullDigitPreview(int col) {}
        default void onPullDigitCommit(int col) {}
        default void onVizTouch(int slot, int x, int y, int major, boolean down) {}
        default void onVizKey(int linuxKeyCode, boolean down) {}
    }

    private static final int PORT = 26026;
    private static final IpcClient INSTANCE = new IpcClient();

    public static IpcClient get() {
        return INSTANCE;
    }

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final LinkedBlockingQueue<String> txQueue = new LinkedBlockingQueue<>(256);
    private final SecureRandom rng = new SecureRandom();
    private final Object wakeLock = new Object();

    private volatile Context appContext;
    private volatile boolean connected = false;
    private volatile boolean shizukuInstance;
    private volatile int kbdW = 3232;
    private volatile int kbdH = 906;
    private volatile int confirmedOverrideMode = 0;
    private volatile int desiredOverrideMode = -1;
    private volatile int profile = 0;
    private volatile boolean swapYz = true;

    private volatile String lastImeCmd = null;
    private volatile String lastProfileCmd = null;
    private volatile String lastOverrideCmd = null;
    private volatile String lastCfgCmd = null;

    private IpcClient() {
        Thread rxThread = new Thread(this::connectionLoop, "p26-ipc-rx");
        rxThread.setDaemon(true);
        rxThread.start();
    }

    public void init(Context ctx) {
        if (ctx != null && this.appContext == null) {
            this.appContext = Prefs.storageContext(ctx.getApplicationContext());
        }
    }

    public void onSecretUpdated() {
        synchronized (wakeLock) {
            wakeLock.notifyAll();
        }
    }

    public void addListener(Listener l) {
        if (!listeners.contains(l)) listeners.add(l);
        l.onConnected(connected, kbdW, kbdH, getEffectiveOverrideMode(), profile, swapYz);
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }

    public boolean isConnected() { return connected; }
    boolean fromShizuku() { return connected && shizukuInstance; }
    boolean requestShizukuRestart() {
        return fromShizuku() && txQueue.offer("SHIZUKU_RESTART\n");
    }
    public int getKbdW() { return kbdW; }
    public int getKbdH() { return kbdH; }
    public int getConfirmedOverrideMode() { return confirmedOverrideMode; }
    public int getEffectiveOverrideMode() {
        return (!connected && desiredOverrideMode >= 0) ? desiredOverrideMode : confirmedOverrideMode;
    }
    public int getOverrideMode() { return getEffectiveOverrideMode(); }
    public int getProfile() { return profile; }
    public boolean getDaemonSwapYz() { return connected && swapYz; }

    public synchronized void sendImeState(boolean active, boolean glideEnabled, boolean sensitive) {
        String cmd = "IME " + (active ? 1 : 0) + " " + (glideEnabled ? 1 : 0) + " " + (sensitive ? 1 : 0) + "\n";
        lastImeCmd = cmd;
        if (connected) txQueue.offer(cmd);
    }

    public void sendProfile(int prof) {
        String cmd = "PROFILE " + prof + "\n";
        lastProfileCmd = cmd;
        if (connected) txQueue.offer(cmd);
    }

    public void sendOverride(int ovr) {
        desiredOverrideMode = ovr;
        String cmd = "OVERRIDE " + ovr + "\n";
        lastOverrideCmd = cmd;
        if (connected) txQueue.offer(cmd);
    }

    public void sendShift(boolean shiftActive) {
        if (connected) txQueue.offer("SHIFT " + (shiftActive ? 1 : 0) + "\n");
    }

    public void sendLed(int brightness) {
        if (connected) txQueue.offer("LED " + brightness + "\n");
    }

    public void sendConfig(boolean swapYzFlag, float scrollGain, int lockoutMs,
                           boolean speedKeyHold, boolean enterFn, boolean viz) {
        sendConfig(swapYzFlag, scrollGain, lockoutMs, speedKeyHold, enterFn, true, viz);
    }

    public void sendConfig(boolean swapYzFlag, float scrollGain, int lockoutMs,
                           boolean speedKeyHold, boolean enterFn, boolean spaceCursor, boolean viz) {
        sendConfig(swapYzFlag, scrollGain, lockoutMs, speedKeyHold, enterFn, spaceCursor, true, true, viz);
    }

    public void sendConfig(boolean swapYzFlag, float scrollGain, int lockoutMs,
                           boolean speedKeyHold, boolean enterFn, boolean spaceCursor,
                           boolean pullDigit, boolean wordDelete, boolean viz) {
        String cmd = "CFG swap_yz=" + (swapYzFlag ? 1 : 0)
                + " scroll_gain=" + scrollGain
                + " lockout_ms=" + lockoutMs
                + " speedkey=" + (speedKeyHold ? 1 : 0)
                + " enter_fn=" + (enterFn ? 1 : 0)
                + " space_cursor=" + (spaceCursor ? 1 : 0)
                + " pull_digit=" + (pullDigit ? 1 : 0)
                + " word_delete=" + (wordDelete ? 1 : 0)
                + " viz=" + (viz ? 1 : 0) + "\n";
        lastCfgCmd = cmd;
        if (connected) txQueue.offer(cmd);
    }

    private String randomHex16() {
        byte[] b = new byte[16];
        rng.nextBytes(b);
        StringBuilder sb = new StringBuilder(32);
        for (byte v : b) {
            sb.append(Character.forDigit((v >> 4) & 0xF, 16));
            sb.append(Character.forDigit(v & 0xF, 16));
        }
        return sb.toString();
    }

    private static String sha256Hex(String input) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] dig = md.digest(input.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder(64);
        for (byte v : dig) {
            sb.append(Character.forDigit((v >> 4) & 0xF, 16));
            sb.append(Character.forDigit(v & 0xF, 16));
        }
        return sb.toString();
    }

    private static boolean ctEquals(String a, String b) {
        if (a == null || b == null || a.length() != b.length()) return false;
        int diff = 0;
        for (int i = 0; i < a.length(); i++) {
            diff |= (a.charAt(i) ^ b.charAt(i));
        }
        return diff == 0;
    }

    private void connectionLoop() {
        while (true) {
            Socket sock = null;
            Thread writer = null;
            try {
                sock = new Socket();
                sock.connect(new InetSocketAddress("127.0.0.1", PORT), 1000);
                sock.setTcpNoDelay(true);
                sock.setKeepAlive(true);
                sock.setSoTimeout(2500);

                final OutputStream out = sock.getOutputStream();
                BufferedReader br = new BufferedReader(new InputStreamReader(sock.getInputStream(), StandardCharsets.UTF_8));

                // Step 1: Receive CHALLENGE <server_nonce>
                String challengeLine = br.readLine();
                if (challengeLine == null || !challengeLine.startsWith("CHALLENGE ")) {
                    throw new SecurityException("Missing CHALLENGE");
                }
                String serverNonce = challengeLine.substring(10).trim();
                if (serverNonce.length() < 16) {
                    throw new SecurityException("Invalid server nonce");
                }

                // Step 2: Send AUTH <client_nonce> <c2s_mac> (triggers daemon secret broadcast if secret missing/stale)
                String secret = Prefs.getIpcSecret(appContext);
                String clientNonce = randomHex16();
                String c2s = (secret.length() == 64)
                        ? sha256Hex(secret + ":" + serverNonce + ":" + clientNonce + ":c2s")
                        : "0000000000000000000000000000000000000000000000000000000000000000";
                out.write(("AUTH " + clientNonce + " " + c2s + "\n").getBytes(StandardCharsets.UTF_8));
                out.flush();

                // Step 3: Verify mutual AUTH_OK <s2c_mac> from daemon BEFORE trusting the connection!
                String authResp = br.readLine();
                if (authResp == null || !authResp.startsWith("AUTH_OK ") || secret.length() != 64) {
                    throw new SecurityException("Mutual auth failed");
                }
                String serverMac = authResp.substring(8).trim();
                String expectedServerMac = sha256Hex(secret + ":" + clientNonce + ":" + serverNonce + ":s2c");
                if (!ctEquals(serverMac, expectedServerMac)) {
                    throw new SecurityException("Server MAC mismatch");
                }

                sock.setSoTimeout(0);

                // Serialize the initial state with editor changes. A focus event
                // arriving as we reconnect must reach this writer exactly in order.
                synchronized (this) {
                    txQueue.clear();
                    txQueue.offer("F_TRACK 1\n");
                    if (lastImeCmd != null) txQueue.offer(lastImeCmd);
                    if (lastCfgCmd != null) txQueue.offer(lastCfgCmd);
                    if (lastProfileCmd != null) txQueue.offer(lastProfileCmd);
                    if (lastOverrideCmd != null) txQueue.offer(lastOverrideCmd);
                    connected = true;
                }

                writer = new Thread(() -> {
                    try {
                        while (!Thread.currentThread().isInterrupted()) {
                            String msg = txQueue.take();
                            out.write(msg.getBytes(StandardCharsets.UTF_8));
                            out.flush();
                        }
                    } catch (Exception ignored) {
                    }
                }, "p26-ipc-tx");
                writer.setDaemon(true);
                writer.start();

                notifyConnected(true);

                String line;
                while ((line = br.readLine()) != null) {
                    dispatchLine(line);
                }
            } catch (Exception ignored) {
            } finally {
                boolean wasConnected = connected;
                connected = false;
                shizukuInstance = false;
                if (writer != null) writer.interrupt();
                if (sock != null) {
                    try { sock.close(); } catch (Exception ignored) {}
                }
                if (wasConnected) notifyConnected(false);
            }

            synchronized (wakeLock) {
                try {
                    wakeLock.wait(800);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }
    }

    private void notifyConnected(final boolean state) {
        mainHandler.post(() -> {
            for (Listener l : listeners) {
                l.onConnected(state, kbdW, kbdH, getEffectiveOverrideMode(), profile, swapYz);
            }
        });
    }

    private void dispatchLine(final String line) {
        if (line.isEmpty()) return;
        final String[] p = line.split(" ");
        final String op = p[0];
        mainHandler.post(() -> {
            try {
                switch (op) {
                    case "HELLO":
                        if (p.length >= 6) {
                            kbdW = Integer.parseInt(p[1]);
                            kbdH = Integer.parseInt(p[2]);
                            confirmedOverrideMode = Integer.parseInt(p[3]);
                            if (desiredOverrideMode == confirmedOverrideMode) desiredOverrideMode = -1;
                            profile = Integer.parseInt(p[4]);
                            swapYz = Integer.parseInt(p[5]) != 0;
                            shizukuInstance = p.length >= 7 && "1".equals(p[6]);
                            for (Listener l : listeners) {
                                l.onConnected(true, kbdW, kbdH, confirmedOverrideMode, profile, swapYz);
                            }
                        }
                        break;
                    case "G_START":
                        if (p.length >= 3) {
                            int x = Integer.parseInt(p[1]), y = Integer.parseInt(p[2]);
                            for (Listener l : listeners) l.onGlideStart(x, y);
                        }
                        break;
                    case "G_MOVE":
                        if (p.length >= 4) {
                            int x = Integer.parseInt(p[1]), y = Integer.parseInt(p[2]), dt = Integer.parseInt(p[3]);
                            for (Listener l : listeners) l.onGlideMove(x, y, dt);
                        }
                        break;
                    case "G_END":
                        if (p.length >= 3) {
                            int x = Integer.parseInt(p[1]), y = Integer.parseInt(p[2]);
                            for (Listener l : listeners) l.onGlideEnd(x,y,p.length>=4 && "1".equals(p[3]));
                        }
                        break;
                    case "G_CANCEL":
                        for (Listener l : listeners) l.onGlideCancel();
                        break;
                    case "F_BEGIN":
                        if(p.length==2) {
                            int token=Integer.parseInt(p[1]);
                            for(Listener l:listeners)l.onFlickStart(token);
                        }
                        break;
                    case "FLICK":
                        if (p.length >= 2) {
                            int col = Integer.parseInt(p[1]);
                            if(p.length>=3) {
                                int token=Integer.parseInt(p[2]);
                                for(Listener l:listeners)l.onFlickEnd(token,col);
                            } else for (Listener l : listeners) l.onFlickUp(col);
                        }
                        break;
                    case "SYM":
                        for (Listener l : listeners) l.onToggleSymbols();
                        break;
                    case "WDEL":
                        if (p.length >= 2) {
                            int d = Integer.parseInt(p[1]);
                            for (Listener l : listeners) l.onWordDeleteStep(d);
                        }
                        break;
                    case "WDEL_END":
                        for (Listener l : listeners) l.onWordDeleteEnd();
                        break;
                    case "MODE":
                        if (p.length >= 3) {
                            confirmedOverrideMode = Integer.parseInt(p[1]);
                            if (desiredOverrideMode == confirmedOverrideMode) desiredOverrideMode = -1;
                            profile = Integer.parseInt(p[2]);
                            for (Listener l : listeners) l.onModeChanged(confirmedOverrideMode, profile);
                        }
                        break;
                    case "CTRL":
                        if (p.length >= 2 && !p[1].isEmpty()) {
                            char ch = p[1].charAt(0);
                            for (Listener l : listeners) l.onCtrlAction(ch);
                        }
                        break;
                    case "SPEEDKEY":
                        if (p.length >= 2 && !p[1].isEmpty()) {
                            char ch = p[1].charAt(0);
                            for (Listener l : listeners) l.onSpeedKey(ch, false);
                        }
                        break;
                    case "SPEEDKEY_HOLD":
                        if (p.length >= 2 && !p[1].isEmpty()) {
                            char ch = p[1].charAt(0);
                            for (Listener l : listeners) l.onSpeedKey(ch, true);
                        }
                        break;
                    case "FN_HOLD":
                        if (p.length >= 2) {
                            boolean act = Integer.parseInt(p[1]) != 0;
                            for (Listener l : listeners) l.onFnHoldChanged(act);
                        }
                        break;
                    case "FN_KEY":
                        if (p.length >= 2) {
                            int sc = Integer.parseInt(p[1]);
                            for (Listener l : listeners) l.onFnKey(sc);
                        }
                        break;
                    case "CURSOR_MODE":
                        if (p.length >= 2) {
                            boolean act = Integer.parseInt(p[1]) != 0;
                            for (Listener l : listeners) l.onCursorTrackpadMode(act);
                        }
                        break;
                    case "CURSOR_STEP":
                        if (p.length >= 4) {
                            int sx = Integer.parseInt(p[1]);
                            int sy = Integer.parseInt(p[2]);
                            boolean sel = Integer.parseInt(p[3]) != 0;
                            for (Listener l : listeners) l.onCursorStep(sx, sy, sel);
                        }
                        break;
                    case "PULL_PREVIEW":
                        if (p.length >= 2) {
                            int col = Integer.parseInt(p[1]);
                            for (Listener l : listeners) l.onPullDigitPreview(col);
                        }
                        break;
                    case "PULL_DIGIT":
                        if (p.length >= 2) {
                            int col = Integer.parseInt(p[1]);
                            for (Listener l : listeners) l.onPullDigitCommit(col);
                        }
                        break;
                    case "VIZ":
                        if (p.length >= 6) {
                            int s = Integer.parseInt(p[1]), x = Integer.parseInt(p[2]), y = Integer.parseInt(p[3]);
                            int maj = Integer.parseInt(p[4]);
                            boolean dn = Integer.parseInt(p[5]) != 0;
                            for (Listener l : listeners) l.onVizTouch(s, x, y, maj, dn);
                        }
                        break;
                    case "VIZ_KEY":
                        if (p.length >= 3) {
                            int kc = Integer.parseInt(p[1]);
                            boolean dn = Integer.parseInt(p[2]) != 0;
                            for (Listener l : listeners) l.onVizKey(kc, dn);
                        }
                        break;
                }
            } catch (Exception ignored) {
            }
        });
    }
}
