package com.o2phud.app.shell;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * PServer returns only the first line for many commands. This runs a command through a tiny
 * shell wrapper that joins stdout lines with 0x1E, then splits them again in the app.
 */
public final class RootLines {
    private static final char SEP = '\u001e';
    private static final String SCRIPT_NAME = "o2p_root_lines.sh";
    private static final String SCRIPT =
            "#!/system/bin/sh\n" +
            "sh -c \"$1\" 2>/dev/null | tr '\\n' '\\036'\n" +
            "echo\n";

    private final PServerClient shell;
    private final File script;
    private boolean verified;

    public RootLines(Context context, PServerClient shell) {
        this.shell = shell;
        this.script = new File(context.getFilesDir(), SCRIPT_NAME);
    }

    public synchronized String run(String command) {
        if (shell == null || !shell.isAvailable()) return null;
        if (!ensureScript()) return null;
        String raw = shell.exec("sh " + shellQuote(script.getAbsolutePath()) + " " + shellQuote(command));
        if (raw == null) {
            // PServer can briefly fail while the system is busy (for example during an app
            // switch). Do not latch that failure forever; re-verify on the next call.
            verified = false;
            return null;
        }
        return raw.replace(SEP, '\n').trim();
    }

    private boolean ensureScript() {
        try {
            if (!script.exists() || script.length() == 0) {
                writeScript();
                verified = false;
            }
            if (verified) return true;
            if (checkScript()) {
                verified = true;
                return true;
            }
            // A transient failure or a truncated script should heal on the next attempt,
            // not disable FPS for the lifetime of the service.
            writeScript();
            if (checkScript()) {
                verified = true;
                return true;
            }
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void writeScript() throws IOException {
        try (FileOutputStream out = new FileOutputStream(script)) {
            out.write(SCRIPT.getBytes(StandardCharsets.UTF_8));
        }
    }

    private boolean checkScript() {
        String check = shell.exec("sh " + shellQuote(script.getAbsolutePath())
                + " " + shellQuote("echo ok"));
        return check != null && check.replace(SEP, '\n').trim().equals("ok");
    }

    public static String shellQuote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }
}
