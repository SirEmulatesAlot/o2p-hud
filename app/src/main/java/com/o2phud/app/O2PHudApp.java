package com.o2phud.app;

import android.app.Application;

public class O2PHudApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        // A fresh process cannot have a live overlay service yet.
        Prefs.setRunning(this, false);
    }
}
