package com.o2phud.app.shell;

import android.annotation.SuppressLint;
import android.os.IBinder;
import android.os.Parcel;

import java.nio.charset.StandardCharsets;

/**
 * AYN's stock PServerBinder helper. It is a privileged firmware service, not root.
 * The wire format is the one used by OdinTools-style projects:
 * string[2] = {command, wait}; reply = UTF-8 stdout bytes.
 */
@SuppressLint({"DiscouragedPrivateApi", "PrivateApi"})
public final class PServerClient {
    private final IBinder binder;

    public PServerClient() {
        IBinder b = null;
        try {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            java.lang.reflect.Method getService = sm.getDeclaredMethod("getService", String.class);
            Object result = getService.invoke(sm, "PServerBinder");
            if (result instanceof IBinder) b = (IBinder) result;
        } catch (Throwable ignored) {
            // Not an AYN build.
        }
        binder = b;
    }

    public boolean isAvailable() {
        return binder != null && binder.isBinderAlive();
    }

    public String exec(String command) {
        if (binder == null) return null;
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeStringArray(new String[]{command, "1"});
            binder.transact(0, data, reply, 0);
            byte[] bytes = reply.createByteArray();
            if (bytes == null) return null;
            return new String(bytes, StandardCharsets.UTF_8).trim();
        } catch (Throwable ignored) {
            return null;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    public boolean test() {
        String out = exec("id");
        return out != null && out.contains("uid=");
    }
}
