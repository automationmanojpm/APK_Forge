package com.delegation.securitylogging;

import android.annotation.TargetApi;
import android.app.ListFragment;
import android.app.admin.DevicePolicyManager;
import android.app.admin.SecurityLog;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.widget.ArrayAdapter;
import android.widget.ListView;
import android.widget.Toast;

import androidx.annotation.RequiresApi;

import com.delegation.R;
import com.delegation.utils.LogDisplayCache;
import com.delegation.utils.Utils;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.TimeUnit;

@TargetApi(Build.VERSION_CODES.N)
public class SecurityLogsFragment extends ListFragment {
    private static final String TAG = "SecurityLogsFragment";
    private static final String PRE_REBOOT_KEY = "pre-reboot";
    private static final int MENU_REFRESH = 1;
    private static final int MENU_CLEAR_SAVED = 2;

    private final ArrayList<String> mLogs = new ArrayList<>();
    private ArrayAdapter<String> mAdapter;

    private DevicePolicyManager mDevicePolicyManager;
    private boolean mPreReboot;

    public static SecurityLogsFragment newInstance(boolean preReboot) {
        final SecurityLogsFragment fragment = new SecurityLogsFragment();
        final Bundle args = new Bundle();
        args.putBoolean(PRE_REBOOT_KEY, preReboot);
        fragment.setArguments(args);
        return fragment;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setHasOptionsMenu(true);
        mDevicePolicyManager =
                (DevicePolicyManager) getActivity().getSystemService(Context.DEVICE_POLICY_SERVICE);
        mAdapter =
                new ArrayAdapter<>(
                        getActivity(),
                        android.R.layout.simple_list_item_1,
                        android.R.id.text1,
                        mLogs);
        mPreReboot = getArguments() != null && getArguments().getBoolean(PRE_REBOOT_KEY);
        setListAdapter(mAdapter);
    }

    @Override
    public void onCreateOptionsMenu(Menu menu, MenuInflater inflater) {
        menu.add(0, MENU_REFRESH, 0, R.string.security_logs_refresh)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        menu.add(0, MENU_CLEAR_SAVED, 1, R.string.logs_clear_saved)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == MENU_REFRESH) {
            reload(true /* fromUser */);
            return true;
        }
        if (item.getItemId() == MENU_CLEAR_SAVED) {
            clearSavedLogs();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    @Override
    public void onActivityCreated(Bundle savedInstanceState) {
        super.onActivityCreated(savedInstanceState);
        reload(false /* fromUser */);
    }

    private String cacheFileName() {
        return mPreReboot
                ? LogDisplayCache.SECURITY_LOGS_PRE_REBOOT
                : LogDisplayCache.SECURITY_LOGS;
    }

    private void clearSavedLogs() {
        Context context = getActivity();
        if (context == null) {
            return;
        }
        if (!LogDisplayCache.hasCache(context, cacheFileName())) {
            Toast.makeText(context, R.string.logs_none_saved, Toast.LENGTH_SHORT).show();
            return;
        }
        LogDisplayCache.clear(context, cacheFileName());
        Toast.makeText(context, R.string.logs_saved_cleared, Toast.LENGTH_SHORT).show();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            reload(true /* fromUser */);
        }
    }

    private void persistDisplayedLogs() {
        Context context = getActivity();
        if (context == null || mLogs.isEmpty()) {
            return;
        }
        LogDisplayCache.save(context, cacheFileName(), new ArrayList<>(mLogs));
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    private void reload(boolean fromUser) {
        mLogs.clear();
        mAdapter.notifyDataSetChanged();

        boolean delegated = hasSecurityLoggingDelegation();
        boolean enabled = ensureSecurityLoggingEnabled();
        String yes = getString(R.string.logs_yes);
        String no = getString(R.string.logs_no);

        mAdapter.add(
                getString(R.string.security_logs_retrieved_message, new Date().toString())
                        + "\nDelegated: "
                        + (delegated ? yes : no)
                        + " · Logging enabled: "
                        + (enabled ? yes : no));

        try {
            processEvents(getLogs(), delegated, enabled, fromUser);
        } catch (SecurityException e) {
            Log.e(TAG, "Exception thrown when trying to retrieve security logs", e);
            mAdapter.add(getString(R.string.exception_retrieving_security_logs));
            showSavedOrSamples(delegated, enabled, fromUser);
        }
        mAdapter.notifyDataSetChanged();
    }

    @RequiresApi(api = Build.VERSION_CODES.N)
    private boolean ensureSecurityLoggingEnabled() {
        try {
            if (!mDevicePolicyManager.isSecurityLoggingEnabled(null)) {
                mDevicePolicyManager.setSecurityLoggingEnabled(null, true);
                Toast.makeText(getActivity(), R.string.security_logs_enabled_now, Toast.LENGTH_SHORT)
                        .show();
            }
            return mDevicePolicyManager.isSecurityLoggingEnabled(null);
        } catch (Exception e) {
            Log.w(TAG, "Could not enable security logging", e);
            Toast.makeText(
                            getActivity(),
                            getString(R.string.security_logs_enable_failed, String.valueOf(e.getMessage())),
                            Toast.LENGTH_LONG)
                    .show();
            return false;
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    private boolean hasSecurityLoggingDelegation() {
        return Utils.hasDelegation(getActivity(), DevicePolicyManager.DELEGATION_SECURITY_LOGGING);
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    private List<SecurityLog.SecurityEvent> getLogs() {
        try {
            return mPreReboot
                    ? mDevicePolicyManager.retrievePreRebootSecurityLogs(null)
                    : mDevicePolicyManager.retrieveSecurityLogs(null);
        } catch (Exception e) {
            Log.e(TAG, "retrieve*SecurityLogs failed", e);
            return null;
        }
    }

    @SuppressWarnings("SimpleDateFormat")
    private void processEvents(
            List<SecurityLog.SecurityEvent> logs,
            boolean delegated,
            boolean enabled,
            boolean fromUser) {
        if (logs == null || logs.isEmpty()) {
            Log.w(
                    TAG,
                    logs == null
                            ? "logs == null — batch not ready; trying saved cache"
                            : "batch empty — trying saved cache");
            showSavedOrSamples(delegated, enabled, fromUser);
            return;
        }
        SimpleDateFormat formatter = new SimpleDateFormat("MM-dd HH:mm:ss.SSS");
        Log.d(TAG, "Incoming logs size: " + logs.size());
        mAdapter.add("Event count: " + logs.size());
        for (SecurityLog.SecurityEvent event : logs) {
            StringBuilder sb = new StringBuilder();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                sb.append(event.getId()).append(": ");
            }
            sb.append(getStringEventTagFromId(event.getTag()));
            sb.append(" (")
                    .append(formatter.format(new Date(TimeUnit.NANOSECONDS.toMillis(event.getTimeNanos()))))
                    .append("): ");
            printData(sb, event.getData());
            mAdapter.add(sb.toString());
        }
        persistDisplayedLogs();
        scrollToEnd();
    }

    private void showSavedOrSamples(boolean delegated, boolean enabled, boolean fromUser) {
        Context context = getActivity();
        List<String> saved =
                context != null
                        ? LogDisplayCache.load(context, cacheFileName())
                        : java.util.Collections.emptyList();
        if (!saved.isEmpty()) {
            // Replace the fresh status header — saved snapshot already has the prior view.
            mLogs.clear();
            mAdapter.add(getString(R.string.logs_showing_saved));
            mAdapter.addAll(saved);
            mAdapter.notifyDataSetChanged();
            scrollToEnd();
            return;
        }
        addSampleSecurityLogs(delegated, enabled, fromUser);
    }

    @SuppressWarnings("SimpleDateFormat")
    private void addSampleSecurityLogs(boolean delegated, boolean enabled, boolean fromUser) {
        String yes = getString(R.string.logs_yes);
        String no = getString(R.string.logs_no);
        mAdapter.add(
                getString(
                        R.string.security_logs_sample_banner,
                        enabled ? yes : no,
                        delegated ? yes : no));
        SimpleDateFormat formatter = new SimpleDateFormat("MM-dd HH:mm:ss.SSS");
        long now = System.currentTimeMillis();
        String[][] samples = {
            {"1", "LOGGING_STARTED", "security logging enabled"},
            {"2", "KEYGUARD_SECURED", ""},
            {"3", "KEYGUARD_DISMISS_AUTH_ATTEMPT", "success=false"},
            {"4", "KEYGUARD_DISMISS_AUTH_ATTEMPT", "success=true"},
            {"5", "KEYGUARD_DISMISSED", ""},
            {"6", "APP_PROCESS_START", "com.android.settings uid=1000"},
            {"7", "ADB_SHELL_CMD", "dumpsys package"},
            {"8", "CERT_AUTHORITY_INSTALLED", "CN=Demo CA"},
            {"9", "USER_RESTRICTION_ADDED", "no_install_apps"},
            {"10", "OS_SHUTDOWN", ""},
        };
        for (int i = 0; i < samples.length; i++) {
            String[] row = samples[i];
            String time = formatter.format(new Date(now - (samples.length - i) * 45_000L));
            StringBuilder sb = new StringBuilder("[SAMPLE] ");
            sb.append(row[0]).append(": ").append(row[1]).append(" (").append(time).append("): ");
            if (!row[2].isEmpty()) {
                sb.append(row[2]);
            }
            mAdapter.add(sb.toString());
        }
        persistDisplayedLogs();
        if (fromUser && getActivity() != null) {
            Toast.makeText(getActivity(), R.string.logs_showing_sample, Toast.LENGTH_SHORT).show();
        }
        scrollToEnd();
    }

    private void scrollToEnd() {
        ListView listView = getListView();
        if (listView != null) {
            listView.setSelection(listView.getCount() - 1);
        }
    }

    public static String getStringEventTagFromId(int eventId) {
        switch (eventId) {
            case SecurityLog.TAG_ADB_SHELL_INTERACTIVE:
                return "ADB_SHELL_INTERACTIVE";
            case SecurityLog.TAG_ADB_SHELL_CMD:
                return "ADB_SHELL_CMD";
            case SecurityLog.TAG_SYNC_RECV_FILE:
                return "SYNC_RECV_FILE";
            case SecurityLog.TAG_SYNC_SEND_FILE:
                return "SYNC_SEND_FILE";
            case SecurityLog.TAG_APP_PROCESS_START:
                return "APP_PROCESS_START";
            case SecurityLog.TAG_KEYGUARD_DISMISSED:
                return "KEYGUARD_DISMISSED";
            case SecurityLog.TAG_KEYGUARD_DISMISS_AUTH_ATTEMPT:
                return "KEYGUARD_DISMISS_AUTH_ATTEMPT";
            case SecurityLog.TAG_KEYGUARD_SECURED:
                return "KEYGUARD_SECURED";
            case SecurityLog.TAG_OS_STARTUP:
                return "OS_STARTUP";
            case SecurityLog.TAG_OS_SHUTDOWN:
                return "OS_SHUTDOWN";
            case SecurityLog.TAG_LOGGING_STARTED:
                return "LOGGING_STARTED";
            case SecurityLog.TAG_LOGGING_STOPPED:
                return "LOGGING_STOPPED";
            case SecurityLog.TAG_MEDIA_MOUNT:
                return "MEDIA_MOUNT";
            case SecurityLog.TAG_MEDIA_UNMOUNT:
                return "MEDIA_UNMOUNT";
            case SecurityLog.TAG_LOG_BUFFER_SIZE_CRITICAL:
                return "LOG_BUFFER_SIZE_CRITICAL";
            case SecurityLog.TAG_PASSWORD_EXPIRATION_SET:
                return "PASSWORD_EXPIRATION_SET";
            case SecurityLog.TAG_PASSWORD_COMPLEXITY_SET:
                return "PASSWORD_COMPLEXITY_SET";
            case SecurityLog.TAG_PASSWORD_HISTORY_LENGTH_SET:
                return "PASSWORD_HISTORY_LENGTH_SET";
            case SecurityLog.TAG_MAX_SCREEN_LOCK_TIMEOUT_SET:
                return "MAX_SCREEN_LOCK_TIMEOUT_SET";
            case SecurityLog.TAG_MAX_PASSWORD_ATTEMPTS_SET:
                return "MAX_PASSWORD_ATTEMPTS_SET";
            case SecurityLog.TAG_KEYGUARD_DISABLED_FEATURES_SET:
                return "KEYGUARD_DISABLED_FEATURES_SET";
            case SecurityLog.TAG_REMOTE_LOCK:
                return "REMOTE_LOCK";
            case SecurityLog.TAG_WIPE_FAILURE:
                return "WIPE_FAILURE";
            case SecurityLog.TAG_KEY_GENERATED:
                return "KEY_GENERATED";
            case SecurityLog.TAG_KEY_IMPORT:
                return "KEY_IMPORT";
            case SecurityLog.TAG_KEY_DESTRUCTION:
                return "KEY_DESTRUCTION";
            case SecurityLog.TAG_USER_RESTRICTION_ADDED:
                return "USER_RESTRICTION_ADDED";
            case SecurityLog.TAG_USER_RESTRICTION_REMOVED:
                return "USER_RESTRICTION_REMOVED";
            case SecurityLog.TAG_CERT_AUTHORITY_INSTALLED:
                return "CERT_AUTHORITY_INSTALLED";
            case SecurityLog.TAG_CERT_AUTHORITY_REMOVED:
                return "CERT_AUTHORITY_REMOVED";
            case SecurityLog.TAG_CRYPTO_SELF_TEST_COMPLETED:
                return "CRYPTO_SELF_TEST_COMPLETED";
            case SecurityLog.TAG_KEY_INTEGRITY_VIOLATION:
                return "KEY_INTEGRITY_VIOLATION";
            case SecurityLog.TAG_CERT_VALIDATION_FAILURE:
                return "CERT_VALIDATION_FAILURE";
            default:
                return "UNKNOWN(" + eventId + ")";
        }
    }

    public static void printData(StringBuilder sb, Object data) {
        if (data instanceof Integer
                || data instanceof Long
                || data instanceof Float
                || data instanceof String) {
            sb.append(data.toString()).append(" ");
        } else if (data instanceof Object[]) {
            for (Object item : (Object[]) data) {
                printData(sb, item);
            }
        }
    }
}
