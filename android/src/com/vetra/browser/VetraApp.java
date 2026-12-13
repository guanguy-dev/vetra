package com.vetra.browser;

import android.app.Application;
import android.app.PendingIntent;
import android.app.AlarmManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Process;

import java.io.File;
import java.io.FileWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 全局兜底：任何未捕获异常先落盘，再在极短时间内自动把界面拉回来，
 * 用户看到的是"闪了一下"，而不是直接退出。
 */
public class VetraApp extends Application {

    private static final int MAX_REVIVE = 3;
    private static long lastCrashAt = 0L;
    private static int crashCount = 0;

    @Override
    public void onCreate() {
        super.onCreate();
        final Context ctx = getApplicationContext();
        final Thread.UncaughtExceptionHandler def = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            public void uncaughtException(Thread t, Throwable e) {
                boolean revive = false;
                try {
                    long now = System.currentTimeMillis();
                    if (now - lastCrashAt > 20000L) crashCount = 0;
                    lastCrashAt = now;
                    crashCount++;
                    revive = crashCount <= MAX_REVIVE;
                    log(ctx, e);
                } catch (Throwable ignored) {
                }
                if (revive) {
                    try {
                        Intent i = new Intent(ctx, MainActivity.class);
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
                        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
                        PendingIntent pi = PendingIntent.getActivity(ctx, 1001, i, flags);
                        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
                        if (am != null) am.set(AlarmManager.RTC, System.currentTimeMillis() + 500, pi);
                    } catch (Throwable ignored) {
                    }
                }
                try {
                    Process.killProcess(Process.myPid());
                } catch (Throwable ignored) {
                }
                if (def != null) {
                    try {
                        def.uncaughtException(t, e);
                    } catch (Throwable ignored) {
                    }
                }
            }
        });
    }

    private void log(Context ctx, Throwable e) {
        try {
            File f = new File(ctx.getFilesDir(), ".l");
            if (f.length() > 64 * 1024) f.delete();
            FileWriter w = new FileWriter(f, true);
            String ts = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(new Date());
            w.append(ts).append(" ");
            w.append(e == null ? "null" : (e.getClass().getSimpleName() + ": " + e.getMessage()));
            w.append("\n");
            if (e != null) {
                StackTraceElement[] st = e.getStackTrace();
                for (int i = 0; i < st.length && i < 6; i++) {
                    w.append("  at ").append(String.valueOf(st[i])).append("\n");
                }
            }
            w.flush();
            w.close();
        } catch (Throwable ignored) {
        }
    }
}
