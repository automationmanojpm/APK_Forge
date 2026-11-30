package com.delegation;

import android.annotation.TargetApi;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.UiModeManager;
import android.app.admin.DevicePolicyManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.os.AsyncTask;
import android.os.Build;
import android.text.TextUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.AdapterView;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Toast;

import com.delegation.adapter.AppInfoArrayAdapter;
import com.delegation.blockuninstalltion.BlockUninstallationInfoArrayAdapter;
import com.delegation.utils.Utils;

import java.io.ByteArrayInputStream;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class CommonDialog {
    private final static String TAG = "CommonDialog";
    public static final String X509_CERT_TYPE = "X.509";
    private static ShowCaCertificateListTask mShowCaCertificateListTask = null;

    public CommonDialog() {

    }


    public static void showEnableSystemAppsPrompt(Activity activity) {
        final List<String> disabledSystemApps = getDisabledSystemApps();

        if (disabledSystemApps.isEmpty()) {
            Utils.showToast(R.string.no_disabled_system_apps);
        } else {
            AppInfoArrayAdapter appInfoArrayAdapter =
                    new AppInfoArrayAdapter(activity, R.id.pkg_name, disabledSystemApps, true);
            new AlertDialog.Builder(activity)
                    .setTitle(activity.getResources().getString(R.string.enable_system_apps_title))
                    .setAdapter(
                            appInfoArrayAdapter,
                            (dialog, position) -> {
                                String packageName = disabledSystemApps.get(position);
                                try {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                                        DevicePolicyManager devicePolicyManager = Utils.getDpm();
                                        if (devicePolicyManager != null) {
                                            devicePolicyManager.enableSystemApp(null, packageName);
                                            Utils.showToast(R.string.enable_system_apps_by_package_name_success_msg, packageName);
                                        } else {
                                            Utils.showToast(R.string.device_policy_manager_is_null);
                                        }
                                    }
                                } catch (Throwable throwable) {
                                    Log.i(TAG, "Exception while enableSystemApp()", throwable);
                                }
                            })
                    .show();
        }


    }

    /**
     * Shows a prompt to ask for package name which is used to enable a system app.
     *
     * @param activity
     */
    public static void showEnableSystemAppByPackageNamePrompt(Activity activity) {
        if (activity == null || activity.isFinishing()) {
            return;
        }
        LinearLayout inputContainer =
                (LinearLayout) activity.getLayoutInflater().inflate(R.layout.simple_edittext, null);
        final EditText editText = (EditText) inputContainer.findViewById(R.id.input);
        editText.setHint(activity.getResources().getString(R.string.package_name_hints));

        new AlertDialog.Builder(activity)
                .setTitle(activity.getResources().getString(R.string.enable_system_apps_title))
                .setView(inputContainer)
                .setPositiveButton(
                        android.R.string.ok,
                        (dialog, which) -> {
                            String packageName = editText.getText().toString();
                            try {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                                    DevicePolicyManager devicePolicyManager = Utils.getDpm();
                                    if (devicePolicyManager != null) {
                                        devicePolicyManager.enableSystemApp(null, packageName);
                                        Utils.showToast(R.string.enable_system_apps_by_package_name_success_msg, packageName);
                                    } else {
                                        Utils.showToast(R.string.device_policy_manager_is_null);
                                    }
                                }
                            } catch (Throwable throwable) {
                                Log.i(TAG, "Exception while enableSystemApp()", throwable);
                            }
                        })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }


    public static List<String> getDisabledSystemApps() {
        List<String> disabledSystemApps = new ArrayList<String>();
        try {
            PackageManager mPackageManager = Utils.getPackageManager();
            // Disabled system apps list = {All system apps} - {Enabled system apps}
            // This list contains both enabled and disabled apps.
            List<ApplicationInfo> allApps =
                    mPackageManager.getInstalledApplications(PackageManager.GET_UNINSTALLED_PACKAGES);
            Collections.sort(allApps, new ApplicationInfo.DisplayNameComparator(mPackageManager));
            // This list contains all enabled apps.
            List<ApplicationInfo> enabledApps =
                    mPackageManager.getInstalledApplications(0 /* Default flags */);
            Set<String> enabledAppsPkgNames = new HashSet<String>();
            for (ApplicationInfo applicationInfo : enabledApps) {
                enabledAppsPkgNames.add(applicationInfo.packageName);
            }
            for (ApplicationInfo applicationInfo : allApps) {
                // Interested in disabled system apps only.
                if (!enabledAppsPkgNames.contains(applicationInfo.packageName)
                        && (applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0) {
                    disabledSystemApps.add(applicationInfo.packageName);
                }
            }
        } catch (Throwable throwable) {
            Log.d(TAG, "Exception while getDisabledSystemApps" + throwable.getLocalizedMessage());
        }
        return disabledSystemApps;
    }


    /**
     * Asks for the package name whose uninstallation should be blocked / unblocked.
     *
     * @param activity
     */
    public static void showBlockUninstallationByPackageNamePrompt(Activity activity) {
        try {
            if (activity == null || activity.isFinishing()) {
                return;
            }
            View view = LayoutInflater.from(activity).inflate(R.layout.simple_edittext, null);
            final EditText input = (EditText) view.findViewById(R.id.input);
            input.setHint(activity.getResources().getString(R.string.input_package_name_hints));
            AlertDialog.Builder builder = new AlertDialog.Builder(activity);
            builder
                    .setTitle(R.string.block_uninstallation_title)
                    .setView(view)
                    .setPositiveButton(
                            R.string.block,
                            new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface dialogInterface, int i) {
                                    String pkgName = input.getText().toString();
                                    if (!TextUtils.isEmpty(pkgName)) {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                                            DevicePolicyManager devicePolicyManager = Utils.getDpm();
                                            if (devicePolicyManager != null) {
                                                devicePolicyManager.setUninstallBlocked(null, pkgName, true);
                                                Utils.showToast(R.string.uninstallation_blocked, pkgName);
                                            } else {
                                                Utils.showToast(R.string.device_policy_manager_is_null);
                                            }
                                        }
                                    } else {
                                        Utils.showToast(R.string.block_uninstallation_failed_invalid_pkgname);
                                    }
                                }
                            })
                    .setNeutralButton(
                            R.string.unblock,
                            new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface dialogInterface, int i) {
                                    String pkgName = input.getText().toString();
                                    if (!TextUtils.isEmpty(pkgName)) {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                                            DevicePolicyManager devicePolicyManager = Utils.getDpm();
                                            if (devicePolicyManager != null) {
                                                devicePolicyManager.setUninstallBlocked(null, pkgName, false);
                                                Utils.showToast(R.string.uninstallation_allowed, pkgName);
                                            } else {
                                                Utils.showToast(R.string.device_policy_manager_is_null);
                                            }
                                        }
                                    } else {
                                        Utils.showToast(R.string.block_uninstallation_failed_invalid_pkgname);
                                    }
                                }
                            })
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
        } catch (Throwable throwable) {
            Log.d(TAG, "Exception while showBlockUninstallationByPackageNamePrompt() " + throwable);
        }
    }


    /**
     * Displays an alert dialog that allows the user to select applications from all non-system
     * applications installed on the current profile. After the user selects an app, this app can't be
     * uninstallation.
     *
     * @param activity
     */
    public static void showBlockUninstallationPrompt(Activity activity) {
        try {
            if (activity == null || activity.isFinishing()) {
                return;
            }


            PackageManager mPackageManager = Utils.getPackageManager();
            List<ApplicationInfo> applicationInfoList =
                    Utils.getPackageManager().getInstalledApplications(0/*  No flag*/);
            List<ResolveInfo> resolveInfoList = new ArrayList<ResolveInfo>();
            Collections.sort(
                    applicationInfoList, new ApplicationInfo.DisplayNameComparator(mPackageManager));
            for (ApplicationInfo applicationInfo : applicationInfoList) {
                // Ignore system apps because they can't be uninstalled.
                if ((applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) == 0) {
                    ResolveInfo resolveInfo = new ResolveInfo();
                    resolveInfo.resolvePackageName = applicationInfo.packageName;
                    resolveInfoList.add(resolveInfo);
                }
            }

            final BlockUninstallationInfoArrayAdapter blockUninstallationInfoArrayAdapter =
                    new BlockUninstallationInfoArrayAdapter(
                            activity, R.id.pkg_name, resolveInfoList);
            ListView listview = new ListView(activity);
            listview.setAdapter(blockUninstallationInfoArrayAdapter);
            listview.setOnItemClickListener(
                    new AdapterView.OnItemClickListener() {
                        public void onItemClick(AdapterView<?> parent, View view, int pos, long id) {
                            blockUninstallationInfoArrayAdapter.onItemClick(parent, view, pos, id);
                        }
                    });


            new AlertDialog.Builder(activity)
                    .setTitle(R.string.block_uninstallation_title)
                    .setView(listview)
                    .setPositiveButton(R.string.close, (dialog, which) -> {
                        Log.i(TAG, "Adapter Clicked Cancel:");
                    })
                    .show();
        } catch (Throwable throwable) {
            Log.d(TAG, "Exception while showBlockUninstallationPrompt() " + throwable);
        }
    }

    /**
     * Shows an alert dialog which displays a list hidden / non-hidden apps. Clicking an app in the
     * dialog enables the app.
     */
    public static void showHideAppsPrompt(Activity activity, final boolean showHiddenApps) {
        final List<String> showApps = new ArrayList<>();
        DevicePolicyManager devicePolicyManager = Utils.getDpm();
        if (devicePolicyManager == null) {
            Utils.showToast(R.string.device_policy_manager_is_null);
            return;
        }
        if (showHiddenApps) {
            // Find all hidden packages using the GET_UNINSTALLED_PACKAGES flag
            for (ApplicationInfo applicationInfo : getAllInstalledApplicationsSorted()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    if (devicePolicyManager.isApplicationHidden(
                            null, applicationInfo.packageName)) {
                        showApps.add(applicationInfo.packageName);
                    }
                }
            }
        } else {
            // Find all non-hidden apps with a launcher icon
            for (ResolveInfo res : getAllLauncherIntentResolversSorted()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    if (!showApps.contains(res.activityInfo.packageName)
                            && !devicePolicyManager.isApplicationHidden(
                            null, res.activityInfo.packageName)) {
                        showApps.add(res.activityInfo.packageName);
                    }
                }
            }
        }

        if (showApps.isEmpty()) {
            Utils.showToast(showHiddenApps ? R.string.unhide_apps_empty : R.string.hide_apps_empty);
        } else {
            AppInfoArrayAdapter appInfoArrayAdapter =
                    new AppInfoArrayAdapter(activity, R.id.pkg_name, showApps, true);
            final int dialogTitleResId;
            final int successResId;
            final int failureResId;
            if (showHiddenApps) {
                // showing a dialog to unhide an app
                dialogTitleResId = R.string.unhide_apps_title;
                successResId = R.string.unhide_apps_success;
                failureResId = R.string.unhide_apps_failure;
            } else {
                // showing a dialog to hide an app
                dialogTitleResId = R.string.hide_apps_title;
                successResId = R.string.hide_apps_success;
                failureResId = R.string.hide_apps_failure;
            }
            new AlertDialog.Builder(activity)
                    .setTitle(App.getContext().getResources().getString(dialogTitleResId))
                    .setAdapter(
                            appInfoArrayAdapter,
                            new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface dialog, int position) {
                                    String packageName = showApps.get(position);
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                                        if (devicePolicyManager.setApplicationHidden(
                                                null, packageName, !showHiddenApps)) {
                                            Utils.showToast(successResId, packageName);
                                        } else {
                                            Utils.showToast(Toast.LENGTH_LONG, App.getContext().getResources().getString(failureResId, packageName));
                                        }
                                    }
                                }
                            })
                    .show();
        }
    }

    private static List<ApplicationInfo> getAllInstalledApplicationsSorted() {
        PackageManager mPackageManager = Utils.getPackageManager();
        List<ApplicationInfo> allApps =
                mPackageManager.getInstalledApplications(PackageManager.GET_UNINSTALLED_PACKAGES);
        Collections.sort(allApps, new ApplicationInfo.DisplayNameComparator(mPackageManager));
        return allApps;
    }

    private static List<ResolveInfo> getAllLauncherIntentResolversSorted() {
        PackageManager mPackageManager = Utils.getPackageManager();
        final Intent launcherIntent = getLauncherIntent(App.getContext());
        final List<ResolveInfo> launcherIntentResolvers =
                mPackageManager.queryIntentActivities(launcherIntent, 0);
        Collections.sort(
                launcherIntentResolvers, new ResolveInfo.DisplayNameComparator(mPackageManager));
        return launcherIntentResolvers;
    }

    /**
     * @return Intent for a launcher activity
     */
    public static Intent getLauncherIntent(Context context) {
        Intent launcherIntent = new Intent(Intent.ACTION_MAIN);
        if (isRunningOnTvDevice(context)) {
            launcherIntent.addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        } else {
            launcherIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        }
        return launcherIntent;
    }

    public static boolean isRunningOnTvDevice(Context context) {
        UiModeManager uiModeManager = (UiModeManager) context.getSystemService(Context.UI_MODE_SERVICE);
        return uiModeManager.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION;
    }


    /**
     * Shows an alert dialog which displays a list of suspended/non-suspended apps.
     */
    @TargetApi(Build.VERSION_CODES.N)
    public static void showSuspendAppsPrompt(Activity activity, final boolean forUnsuspending) {
        final List<String> showApps = new ArrayList<>();
        if (forUnsuspending) {
            // Find all suspended packages using the GET_UNINSTALLED_PACKAGES flag.
            for (ApplicationInfo applicationInfo : getAllInstalledApplicationsSorted()) {
                if (isPackageSuspended(applicationInfo.packageName)) {
                    showApps.add(applicationInfo.packageName);
                }
            }
        } else {
            // Find all non-suspended apps with a launcher icon.
            for (ResolveInfo res : getAllLauncherIntentResolversSorted()) {
                if (!showApps.contains(res.activityInfo.packageName)
                        && !isPackageSuspended(res.activityInfo.packageName)) {
                    showApps.add(res.activityInfo.packageName);
                }
            }
        }

        if (showApps.isEmpty()) {
            Utils.showToast(forUnsuspending ? R.string.unsuspend_apps_empty : R.string.suspend_apps_empty);
        } else {
            AppInfoArrayAdapter appInfoArrayAdapter =
                    new AppInfoArrayAdapter(activity, R.id.pkg_name, showApps, true);
            final int dialogTitleResId;
            final int successResId;
            final int failureResId;
            if (forUnsuspending) {
                // Showing a dialog to unsuspend an app.
                dialogTitleResId = R.string.unsuspend_apps_title;
                successResId = R.string.unsuspend_apps_success;
                failureResId = R.string.unsuspend_apps_failure;
            } else {
                // Showing a dialog to suspend an app.
                dialogTitleResId = R.string.suspend_apps_title;
                successResId = R.string.suspend_apps_success;
                failureResId = R.string.suspend_apps_failure;
            }
            new AlertDialog.Builder(activity)
                    .setTitle(App.getContext().getResources().getString(dialogTitleResId))
                    .setAdapter(
                            appInfoArrayAdapter,
                            new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface dialog, int position) {
                                    String packageName = showApps.get(position);
                                    try {
                                        DevicePolicyManager devicePolicyManager = Utils.getDpm();
                                        if (devicePolicyManager == null) {
                                            Utils.showToast(R.string.device_policy_manager_is_null);
                                            return;
                                        }
                                        String[] apps = devicePolicyManager.setPackagesSuspended(null,
                                                new String[]{packageName},
                                                !forUnsuspending);
                                        if (apps.length == 0) {
                                            Utils.showToast(successResId, packageName);
                                        } else {
                                            Utils.showToast(Toast.LENGTH_LONG, App.getContext().getResources().getString(failureResId, packageName));
                                        }
                                    } catch (Throwable throwable) {
                                        Utils.showToast(Toast.LENGTH_LONG, App.getContext().getResources().getString(failureResId, packageName));
                                    }
                                }
                            })
                    .show();
        }
    }

    @TargetApi(Build.VERSION_CODES.N)
    private static boolean isPackageSuspended(String packageName) {
        try {
            DevicePolicyManager devicePolicyManager = Utils.getDpm();
            if (devicePolicyManager == null) {
                Utils.showToast(R.string.device_policy_manager_is_null);
                return false;
            }
            return devicePolicyManager.isPackageSuspended(null, packageName);
        } catch (PackageManager.NameNotFoundException e) {
            Log.e(TAG, "Unable check if package is suspended", e);
            return false;
        }
    }


    public static void showFileViewer(Activity activity, int requestCode) {
        Intent certIntent = new Intent(Intent.ACTION_GET_CONTENT);
        certIntent.setTypeAndNormalize("*/*");
        try {
            activity.startActivityForResult(certIntent, requestCode);
        } catch (ActivityNotFoundException e) {
            Log.e(TAG, "showFileViewer: ", e);
        }
    }

    public static void uninstallAllUserCaCerts() {
        try {
            DevicePolicyManager devicePolicyManager = Utils.getDpm();
            if (devicePolicyManager == null) {
                Utils.showToast(R.string.device_policy_manager_is_null);
                return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                devicePolicyManager.uninstallAllUserCaCerts(null);
                Utils.showToast(R.string.all_ca_certificates_removed);
            }
        } catch (ActivityNotFoundException e) {
            Log.e(TAG, "showFileViewer: ", e);
        }
    }

    /**
     * Shows a list of installed CA certificates.
     *
     * @param activity
     */
    public static void showCaCertificateList(Activity activity) {
        if (activity == null || activity.isFinishing()) {
            return;
        }
        // Avoid starting the same task twice.
        if (mShowCaCertificateListTask != null && !mShowCaCertificateListTask.isCancelled()) {
            mShowCaCertificateListTask.cancel(true);
        }
        mShowCaCertificateListTask = new ShowCaCertificateListTask(activity);
        mShowCaCertificateListTask.execute();
    }

    /**
     * Gets all CA certificates and displays them in a prompt.
     */
    public static class ShowCaCertificateListTask extends AsyncTask<Void, Void, String[]> {
        Activity activity;

        public ShowCaCertificateListTask(Activity activity) {
            this.activity = activity;
        }

        @Override
        protected String[] doInBackground(Void... params) {
            return getCaCertificateSubjectDnList();
        }

        @Override
        protected void onPostExecute(String[] installedCaCertificateDnList) {
            try {
                if (activity == null || activity.isFinishing()) {
                    return;
                }
                if (installedCaCertificateDnList == null) {
                    Utils.showToast(R.string.no_ca_certificate);
                } else {
                    new AlertDialog.Builder(activity)
                            .setTitle(R.string.installed_ca_title)
                            .setItems(installedCaCertificateDnList, null)
                            .show();
                }
            } catch (Throwable throwable) {
                Log.d(TAG, "Exception while ShowCaCertificateListTask onPostExecute() " + throwable);
            }
        }

    }

    private static String[] getCaCertificateSubjectDnList() {
        DevicePolicyManager devicePolicyManager = Utils.getDpm();
        if (devicePolicyManager == null) {
            Utils.showToast(R.string.device_policy_manager_is_null);
            return null;
        }
        List<byte[]> installedCaCerts = null;
        String[] caSubjectDnList = null;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP) {
            installedCaCerts = devicePolicyManager.getInstalledCaCerts(null);
            if (installedCaCerts.size() > 0) {
                caSubjectDnList = new String[installedCaCerts.size()];
                int i = 0;
                for (byte[] installedCaCert : installedCaCerts) {
                    try {
                        X509Certificate certificate =
                                (X509Certificate)
                                        CertificateFactory.getInstance(X509_CERT_TYPE)
                                                .generateCertificate(new ByteArrayInputStream(installedCaCert));
                        caSubjectDnList[i++] = certificate.getSubjectDN().getName();
                    } catch (CertificateException e) {
                        Log.e(TAG, "getCaCertificateSubjectDnList: ", e);
                    }
                }
            }
        }

        return caSubjectDnList;
    }
}
