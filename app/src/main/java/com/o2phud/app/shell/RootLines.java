package com.o2phud.app.shell;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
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
    private boolean broken;

    public RootLines(Context context, PServerClient shell) {
        this.shell = shell;
        this.script = new File(context.getFilesDir(), SCRIPT_NAME);
    }

    public synchronized String run(String command) {
        if (broken || shell == null || !shell.isAvailable()) return null;
        if (!ensureScript()) return null;
        String raw = shell.exec("sh " + shellQuote(script.getAbsolutePath()) + " " + shellQuote(command));
        if (raw == null) return null;
        return raw.replace(SEP, '\n').trim();
    }

    private boolean ensureScript() {
        if (broken) return false;
        try {
            if (!script.exists() || script.length() == 0) {
                try (FileOutputStream out = new FileOutputStream(script)) {
                    out.write(SCRIPT.getBytes(StandardCharsets.UTF_8));
                }
            }
            String check = shell.exec("sh " + shellQuote(script.getAbsolutePath())
                    + " " + shellQuote("echo ok"));
            if (check == null || !check.replace(SEP, '\n').trim().equals("ok")) {
                broken = true;
                return false;
            }
            return true;
        } catch (Throwable ignored) {
            broken = true;
            return false;
        }
    }

    public static String shellQuote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }
}
