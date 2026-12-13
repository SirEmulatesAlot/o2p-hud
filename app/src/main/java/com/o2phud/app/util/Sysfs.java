package com.o2phud.app.util;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;

public final class Sysfs {
    private Sysfs() {}

    public static String read(String path) {
        try (BufferedReader r = new BufferedReader(new FileReader(path))) {
            String line = r.readLine();
            return line == null ? null : line.trim();
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static Long readLong(String path) {
        String raw = read(path);
        if (raw == null) return null;
        try {
            return Long.parseLong(raw.trim());
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static Integer readInt(String path) {
        Long v = readLong(path);
        return v == null ? null : (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, v));
    }

    public static File[] list(String path) {
        try {
            return new File(path).listFiles();
        } catch (Throwable ignored) {
            return null;
        }
    }
}
