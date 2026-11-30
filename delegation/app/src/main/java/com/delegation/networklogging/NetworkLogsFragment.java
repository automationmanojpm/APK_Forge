package com.delegation.networklogging;

import static com.delegation.CommonReceiverOperations.NETWORK_LOGS_FILE_PREFIX;

import android.annotation.TargetApi;
import android.app.ListFragment;
import android.app.admin.DevicePolicyManager;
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

import com.delegation.R;
import com.delegation.utils.LogDisplayCache;
import com.delegation.utils.Utils;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Display the last retrieved batch of NetworkEvents. */
@TargetApi(Build.VERSION_CODES.O)
public class NetworkLogsFragment extends ListFragment {

    private static final String TAG = "NetworkLogsFragment";
    private static final int MENU_REFRESH = 1;
    private static final int MENU_CLEAR_SAVED = 2;

    private final ArrayList<String> mDisplay = new ArrayList<>();
    private ArrayAdapter<String> mAdapter;
    private DevicePolicyManager mDpm;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setHasOptionsMenu(true);
        mDpm = (DevicePolicyManager) getActivity().getSystemService(Context.DEVICE_POLICY_SERVICE);
        mAdapter =
                new ArrayAdapter<>(
                        getActivity(),
                        android.R.layout.simple_list_item_1,
                        android.R.id.text1,
                        mDisplay);
        setListAdapter(mAdapter);
    }

    @Override
    public void onCreateOptionsMenu(Menu menu, MenuInflater inflater) {
        menu.add(0, MENU_REFRESH, 0, R.string.network_logs_refresh)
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

    @Override
    public void onActivityCreated(Bundle savedInstanceState) {
        super.onActivityCreated(savedInstanceState);
        reload(false /* fromUser */);
    }

    @Override
    public void onResume() {
        super.onResume();
        // Re-read in case a batch arrived while this screen was open / in background.
        reload(false /* fromUser */);
    }

    private void clearSavedLogs() {
        Context context = getActivity();
        if (context == null) {
            return;
        }
        if (!LogDisplayCache.hasCache(context, LogDisplayCache.NETWORK_LOGS)) {
            Toast.makeText(context, R.string.logs_none_saved, Toast.LENGTH_SHORT).show();
            return;
        }
        LogDisplayCache.clear(context, LogDisplayCache.NETWORK_LOGS);
        Toast.makeText(context, R.string.logs_saved_cleared, Toast.LENGTH_SHORT).show();
        reload(true /* fromUser */);
    }

    private void persistDisplayedLogs() {
        Context context = getActivity();
        if (context == null || mDisplay.isEmpty()) {
            return;
        }
        LogDisplayCache.save(context, LogDisplayCache.NETWORK_LOGS, new ArrayList<>(mDisplay));
    }

    private void reload(boolean fromUser) {
        mDisplay.clear();

        boolean delegated =
                Utils.hasDelegation(getActivity(), DevicePolicyManager.DELEGATION_NETWORK_LOGGING);
        boolean enabled = ensureNetworkLoggingEnabled();

        List<String> events = fetchEvents();
        if (!events.isEmpty()) {
            mDisplay.addAll(events);
            persistDisplayedLogs();
            scrollToEnd();
        } else {
            showSavedOrSamples(delegated, enabled, fromUser);
        }
        mAdapter.notifyDataSetChanged();
    }

    private void showSavedOrSamples(boolean delegated, boolean enabled, boolean fromUser) {
        Context context = getActivity();
        List<String> saved =
                context != null
                        ? LogDisplayCache.load(context, LogDisplayCache.NETWORK_LOGS)
                        : Collections.emptyList();
        if (!saved.isEmpty()) {
            mDisplay.clear();
            mDisplay.add(getString(R.string.logs_showing_saved));
            mDisplay.addAll(saved);
            scrollToEnd();
            return;
        }
        addSampleNetworkLogs(delegated, enabled, fromUser);
    }

    private void addSampleNetworkLogs(boolean delegated, boolean enabled, boolean fromUser) {
        String yes = getString(R.string.logs_yes);
        String no = getString(R.string.logs_no);
        mDisplay.add(
                getString(
                        R.string.network_logs_sample_banner,
                        enabled ? yes : no,
                        delegated ? yes : no));
        mDisplay.add("[SAMPLE] batchToken=9001 (demo)");
        mDisplay.add(
                "[SAMPLE] DnsEvent hostname=www.google.com ipAddresses=[142.250.190.78]"
                        + " packageName=com.android.chrome timestamp="
                        + System.currentTimeMillis());
        mDisplay.add(
                "[SAMPLE] ConnectEvent ipAddress=142.250.190.78 port=443"
                        + " packageName=com.android.chrome timestamp="
                        + (System.currentTimeMillis() - 12_000L));
        mDisplay.add(
                "[SAMPLE] DnsEvent hostname=play.googleapis.com ipAddresses=[142.250.185.170]"
                        + " packageName=com.android.vending timestamp="
                        + (System.currentTimeMillis() - 30_000L));
        mDisplay.add(
                "[SAMPLE] ConnectEvent ipAddress=142.250.185.170 port=443"
                        + " packageName=com.android.vending timestamp="
                        + (System.currentTimeMillis() - 28_000L));
        mDisplay.add(
                "[SAMPLE] DnsEvent hostname=connectivitycheck.gstatic.com"
                        + " ipAddresses=[142.250.72.99] packageName=android"
                        + " timestamp="
                        + (System.currentTimeMillis() - 60_000L));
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

    private boolean ensureNetworkLoggingEnabled() {
        try {
            if (!mDpm.isNetworkLoggingEnabled(null)) {
                mDpm.setNetworkLoggingEnabled(null, true);
                Toast.makeText(getActivity(), "Network logging enabled", Toast.LENGTH_SHORT).show();
            }
            return mDpm.isNetworkLoggingEnabled(null);
        } catch (Exception e) {
            Log.w(TAG, "Could not enable network logging", e);
            return false;
        }
    }

    private List<String> fetchEvents() {
        File logsFile = findLastBatch();
        if (logsFile == null) {
            return Collections.emptyList();
        }
        ArrayList<String> events = new ArrayList<>();
        try {
            long batchToken = determineBatchToken(logsFile.getName());
            events.add(getContext().getString(R.string.on_network_logs_available_success, batchToken));
            events.add("File: " + logsFile.getName());
            try (BufferedReader reader = new BufferedReader(new FileReader(logsFile))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    events.add(line);
                }
            }
            return events;
        } catch (NumberFormatException | IOException e) {
            Log.e(TAG, "Failed reading network log file", e);
            events.add(getString(R.string.on_network_logs_available_failure));
            return events;
        }
    }

    private File findLastBatch() {
        List<File> candidates = new ArrayList<>();
        collectBatches(getContext().getFilesDir(), candidates);
        collectBatches(getContext().getExternalFilesDir(null), candidates);
        if (candidates.isEmpty()) {
            return null;
        }
        return Collections.max(
                candidates, (f1, f2) -> Long.signum(f1.lastModified() - f2.lastModified()));
    }

    private void collectBatches(File path, List<File> out) {
        if (path == null) {
            return;
        }
        File[] networkLogsFiles =
                path.listFiles(
                        (File file, String s) ->
                                s.startsWith(NETWORK_LOGS_FILE_PREFIX)
                                        && !s.equals(LogDisplayCache.NETWORK_LOGS));
        if (networkLogsFiles != null) {
            out.addAll(Arrays.asList(networkLogsFiles));
        }
    }

    private long determineBatchToken(String fileName) throws NumberFormatException {
        // Name should be "network_logs_X_Y.txt", where X is the batch token
        String[] fileNameArr = fileName.split("_");
        if (fileNameArr.length <= 2) {
            throw new NumberFormatException("Failed parsing the batch from file: " + fileName);
        }
        return Long.parseLong(fileNameArr[2]);
    }
}
