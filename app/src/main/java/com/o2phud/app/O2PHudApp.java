package com.o2phud.app;

import android.app.Application;

import com.google.android.material.color.DynamicColors;

public class O2PHudApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        DynamicColors.applyToActivitiesIfAvailable(this);
        // A fresh process cannot have a live overlay service yet.
        Prefs.setRunning(this, false);
    }
}
