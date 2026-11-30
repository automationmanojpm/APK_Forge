package com.delegation.blockuninstalltion;

import android.app.admin.DevicePolicyManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;

import com.delegation.R;
import com.delegation.utils.Utils;

import java.util.ArrayList;
import java.util.List;

/**
 * Displays a list of installed apps with a checkbox for disabling the uninstallation.
 */


public class BlockUninstallationInfoArrayAdapter extends ToggleComponentsArrayAdapter {

    public BlockUninstallationInfoArrayAdapter(
            Context context, int resource, List<ResolveInfo> resolveInfoList) {
        super(context, resource, resolveInfoList);
        setIsComponentEnabledList(createIsComponentEnabledList());
    }

    @Override
    public boolean isComponentEnabled(ResolveInfo resolveInfo) {
        DevicePolicyManager devicePolicyManager = Utils.getDpm();
        if (devicePolicyManager == null) {
            Utils.showToast(R.string.device_policy_manager_is_null);
            return false;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            return devicePolicyManager.isUninstallBlocked(null, resolveInfo.resolvePackageName);
        }
        return false;
    }

    @Override
    public View getView(final int position, View convertView, ViewGroup parent) {
        View view = super.getView(position, convertView, parent);
        view.findViewById(R.id.enable_component_checkbox)
                .setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                boolean isBlocked = ((CheckBox) v).isChecked();
                                mIsComponentCheckedList.set(position, isBlocked);
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                                    DevicePolicyManager devicePolicyManager = Utils.getDpm();
                                    if (devicePolicyManager == null) {
                                        Utils.showToast(R.string.device_policy_manager_is_null);
                                        return;
                                    }
                                    devicePolicyManager.setUninstallBlocked(
                                            null, getItem(position).resolvePackageName, isBlocked);
                                }
                            }
                        });
        return view;
    }

    @Override
    protected ApplicationInfo getApplicationInfo(int position) {
        try {
            return mPackageManager.getApplicationInfo(
                    getItem(position).resolvePackageName, 0 /* Default flags */);
        } catch (PackageManager.NameNotFoundException e) {
            Log.e(TAG, "getApplicationInfo: ", e);
        }
        return null;
    }

    private List<Boolean> createIsComponentEnabledList() {
        List<Boolean> isComponentEnabledList = new ArrayList<>();
        int size = getCount();
        for (int i = 0; i < size; i++) {
            isComponentEnabledList.add(isComponentEnabled(getItem(i)));
        }
        return isComponentEnabledList;
    }

    @Override
    protected boolean canModifyComponent(int position) {
        // Uninstallation of all apps can be blocked.
        return true;
    }

    /**
     * Stores whether installation is blocked for a package.
     */
    public class BlockUninstallationAppInfo {
        public boolean isUninstallationBlocked;
        public String pkgName;
    }

    @Override
    public CharSequence getDisplayName(int position) {
        return mPackageManager.getApplicationLabel(getApplicationInfo(position));
    }
}

