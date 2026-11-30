package com.delegation.apprestrictions;

import android.content.pm.ApplicationInfo;
import android.util.Log;
import android.widget.SpinnerAdapter;

import com.delegation.R;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public abstract class ManageAppFragment extends BaseManageComponentFragment<ApplicationInfo> {
    /** List of packages always shown in the app list. */
    private static final Set<String> ALLOWLISTED_APPS = new HashSet<>();

    static {
        // GmsCore
        ALLOWLISTED_APPS.add("com.google.android.gms");
    }

    @Override
    protected SpinnerAdapter createSpinnerAdapter() {
        Log.i("ManageAppPermissions:","ManageAppPermissions ##9");
        List<ApplicationInfo> managedAppList = getInstalledOrLaunchableApps();
        Collections.sort(managedAppList, new ApplicationInfo.DisplayNameComparator(mPackageManager));
        Log.i("ManageAppPermissions:","ManageAppPermissions ##7");
        return new AppInfoSpinnerAdapter(
                getActivity(), R.layout.app_row, R.id.pkg_name, managedAppList);
    }

    /**
     * Additionally filter apps returned in the list, return {@code true} to keep the app in the list,
     * {@code false} to exclude it.
     */
    protected boolean filterApp(ApplicationInfo info) {
        return true;
    }

    private List<ApplicationInfo> getInstalledOrLaunchableApps() {
        Log.i("ManageAppPermissions:","ManageAppPermissions ##8");
        List<ApplicationInfo> installedApps =
                mPackageManager.getInstalledApplications(0 /* Default flags */);
        List<ApplicationInfo> filteredAppList = new ArrayList<>();
        for (ApplicationInfo applicationInfo : installedApps) {
            if (mPackageManager.getLaunchIntentForPackage(applicationInfo.packageName) != null
                    || (applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) == 0
                    || ALLOWLISTED_APPS.contains(applicationInfo.packageName)) {
                if (filterApp(applicationInfo)) {
                    filteredAppList.add(applicationInfo);
                }
            }
        }
        return filteredAppList;
    }
}
