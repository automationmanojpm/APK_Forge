package com.delegation.apprestrictions;

import android.annotation.TargetApi;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.PermissionInfo;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import com.delegation.R;
import com.delegation.utils.Utils;

import java.util.ArrayList;
import java.util.List;

/**
 * This fragment shows all installed apps and allows viewing and editing the dangerous application
 * permissions for those apps.
 */
@TargetApi(Build.VERSION_CODES.M)
public class ManageAppPermissionsFragment extends ManageAppFragment {
    private static final String TAG = "ManageAppPermissions";

    private DevicePolicyManager mDpm;
    private List<AppPermissionsArrayAdapter.AppPermission> mAppPermissions = new ArrayList<>();
    private TextView mAppPermissionsView;
    private ComponentName mAdminComponent;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mDpm = (DevicePolicyManager) getContext().getSystemService(Context.DEVICE_POLICY_SERVICE);
        // Delegated apps must pass null as the admin ComponentName.
        mAdminComponent = null;
    }

    @Override
    public View onCreateView(
            LayoutInflater layoutInflater, ViewGroup container, Bundle savedInstanceState) {
        View view = super.onCreateView(layoutInflater, container, savedInstanceState);
        view.findViewById(R.id.load_default_button).setVisibility(View.GONE);
        view.findViewById(R.id.add_new_row).setVisibility(View.GONE);
        view.findViewById(R.id.manage_app_button_container).setVisibility(View.GONE);
        mAppPermissionsView = view.findViewById(R.id.error_message);
        if (!Utils.hasDelegation(
                getActivity(), DevicePolicyManager.DELEGATION_PERMISSION_GRANT)) {
            mAppPermissionsView.setText(R.string.permission_grant_scope_missing);
            mAppPermissionsView.setVisibility(View.VISIBLE);
        } else {
            mAppPermissionsView.setText(R.string.app_permissions_empty);
        }
        return view;
    }

    @Override
    protected void onSpinnerItemSelected(ApplicationInfo appInfo) {
        Log.i("ManageAppPermissions:","ManageAppPermissions ##4");
        String pkgName = appInfo.packageName;
        Log.i("ManageAppPermissions:","ManageAppPermissions ##5");
        if (!TextUtils.isEmpty(pkgName)) {
            List<String> permissions = new ArrayList<String>();

            PackageInfo info = null;
            try {
                info = mPackageManager.getPackageInfo(pkgName, PackageManager.GET_PERMISSIONS);
            } catch (PackageManager.NameNotFoundException e) {
                Log.e(TAG, "Could not retrieve info about the package: " + pkgName, e);
                return;
            }

            if (info != null && info.requestedPermissions != null) {
                for (String requestedPerm : info.requestedPermissions) {
                    try {
                        PermissionInfo pInfo = mPackageManager.getPermissionInfo(requestedPerm, 0);
                        if (pInfo != null) {
                            if ((pInfo.protectionLevel & PermissionInfo.PROTECTION_MASK_BASE)
                                    == PermissionInfo.PROTECTION_DANGEROUS) {
                                permissions.add(pInfo.name);
                            }
                        }
                    } catch (PackageManager.NameNotFoundException e) {
                        Log.i(TAG, "Could not retrieve info about the permission: " + requestedPerm);
                    }
                }
            }

            List<AppPermissionsArrayAdapter.AppPermission> populatedPermissions = new ArrayList<>();
            for (String permission : permissions) {
                int permissionState = mDpm.getPermissionGrantState(mAdminComponent, pkgName, permission);
                AppPermissionsArrayAdapter.AppPermission populatedPerm =
                        new AppPermissionsArrayAdapter.AppPermission(pkgName, permission, permissionState);
                populatedPermissions.add(populatedPerm);
            }
            Log.i("ManageAppPermissions:","ManageAppPermissions ##6");
            displayAppPermissions(populatedPermissions);
        }
    }

    @Override
    protected void resetConfig() {
    }

    @Override
    protected void saveConfig() {
    }

    @Override
    protected void addNewRow() {
    }

    @Override
    protected void loadDefault() {
    }

    @Override
    protected BaseAdapter createListAdapter() {
        Log.i("ManageAppPermissions","ManageAppPermissions##10");
        return new AppPermissionsArrayAdapter(getActivity(), 0, mAppPermissions, mAdminComponent);
    }

    /**
     * Displays the list of permissions for the selected app. If there are no permissions to be
     * displayed, a text view displays a message about this.
     */
    private void displayAppPermissions(List<AppPermissionsArrayAdapter.AppPermission> permissions) {
        mAppPermissions.clear();
        Log.i("ManageAppPermissions:","ManageAppPermissions ##6.1");
        if (permissions.isEmpty()) {
            mAppPermissionsView.setVisibility(View.VISIBLE);
        } else {
            mAppPermissionsView.setVisibility(View.GONE);
            mAppPermissions.addAll(permissions);
        }
        Log.i("ManageAppPermissions:","ManageAppPermissions ##6.2");
        mAdapter.notifyDataSetChanged();
    }
}
