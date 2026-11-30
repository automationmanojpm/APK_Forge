package com.delegation.utils;

import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Persists the last on-screen security/network log lines across fragment teardown. */
public final class LogDisplayCache {
    private static final String TAG = "LogDisplayCache";

    public static final String SECURITY_LOGS = "security_logs_last.txt";
    public static final String SECURITY_LOGS_PRE_REBOOT = "security_logs_prereboot_last.txt";
    public static final String NETWORK_LOGS = "network_logs_display_last.txt";

    private LogDisplayCache() {}

    public static void save(Context context, String fileName, List<String> lines) {
        if (context == null || fileName == null || lines == null || lines.isEmpty()) {
            return;
        }
        File file = new File(context.getFilesDir(), fileName);
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(file, false))) {
            for (String line : lines) {
                if (line != null) {
                    writer.write(line.replace('\n', ' ').replace('\r', ' '));
                    writer.newLine();
                }
            }
        } catch (IOException e) {
            Log.w(TAG, "Failed saving " + fileName, e);
        }
    }

    public static List<String> load(Context context, String fileName) {
        if (context == null || fileName == null) {
            return Collections.emptyList();
        }
        File file = new File(context.getFilesDir(), fileName);
        if (!file.exists()) {
            return Collections.emptyList();
        }
        ArrayList<String> lines = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = reader.readLine()) != null) {
                lines.add(line);
            }
            return lines;
        } catch (IOException e) {
            Log.w(TAG, "Failed loading " + fileName, e);
            return Collections.emptyList();
        }
    }

    public static boolean clear(Context context, String fileName) {
        if (context == null || fileName == null) {
            return false;
        }
        File file = new File(context.getFilesDir(), fileName);
        return !file.exists() || file.delete();
    }

    public static boolean hasCache(Context context, String fileName) {
        if (context == null || fileName == null) {
            return false;
        }
        File file = new File(context.getFilesDir(), fileName);
        return file.exists() && file.length() > 0;
    }
}
