package com.delegation.apprestrictions;

import android.annotation.TargetApi;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.os.Build;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import com.delegation.R;

import java.util.List;

/** Renders a list app permissions with allow/deny radio buttons. */
@TargetApi(Build.VERSION_CODES.M)
public class AppPermissionsArrayAdapter
        extends ArrayAdapter<AppPermissionsArrayAdapter.AppPermission>
        implements RadioGroup.OnCheckedChangeListener {

    private static final String TAG = "AppPermissionsAdapter";

    private final DevicePolicyManager mDpm;
    private final ComponentName mAdminComponentName;
    /** Ignore programmatic RadioGroup.check() callbacks from getView recycling. */
    private boolean mIgnoreCheckedChange;

    public AppPermissionsArrayAdapter(
            Context context, int resource, List<AppPermission> objects, ComponentName admin) {
        super(context, resource, objects);
        mDpm = (DevicePolicyManager) getContext().getSystemService(Context.DEVICE_POLICY_SERVICE);
        mAdminComponentName = admin;
    }

    @Override
    public View getView(final int position, View convertView, ViewGroup parent) {
        AppPermissionsViewHolder viewHolder;
        if (convertView == null || !(convertView.getTag() instanceof AppPermissionsViewHolder)) {
            convertView =
                    LayoutInflater.from(getContext()).inflate(R.layout.permission_row, parent, false);

            viewHolder = new AppPermissionsViewHolder();
            viewHolder.permissionName = (TextView) convertView.findViewById(R.id.permission_name);
            viewHolder.permissionGroup = (RadioGroup) convertView.findViewById(R.id.permission_group);
            viewHolder.permissionGroup.setOnCheckedChangeListener(this);

            convertView.setTag(viewHolder);
        } else {
            viewHolder = (AppPermissionsViewHolder) convertView.getTag();
        }

        viewHolder.appPermission = getItem(position);
        viewHolder.permissionName.setText(viewHolder.appPermission.permissionName);
        viewHolder.permissionGroup.setTag(viewHolder.appPermission);

        mIgnoreCheckedChange = true;
        switch (viewHolder.appPermission.permissionState) {
            case DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED:
                viewHolder.permissionGroup.check(R.id.permission_allow);
                break;
            case DevicePolicyManager.PERMISSION_GRANT_STATE_DEFAULT:
                viewHolder.permissionGroup.check(R.id.permission_default);
                break;
            case DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED:
                viewHolder.permissionGroup.check(R.id.permission_deny);
                break;
            default:
                viewHolder.permissionGroup.clearCheck();
                break;
        }
        mIgnoreCheckedChange = false;
        return convertView;
    }

    @Override
    public void onCheckedChanged(RadioGroup radioGroup, int checkedId) {
        if (mIgnoreCheckedChange || checkedId == -1) {
            return;
        }
        final AppPermission appPermission = (AppPermission) radioGroup.getTag();
        if (appPermission == null) {
            return;
        }
        int previous = appPermission.permissionState;
        if (checkedId == R.id.permission_allow) {
            appPermission.permissionState = DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED;
        } else if (checkedId == R.id.permission_default) {
            appPermission.permissionState = DevicePolicyManager.PERMISSION_GRANT_STATE_DEFAULT;
        } else if (checkedId == R.id.permission_deny) {
            appPermission.permissionState = DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED;
        } else {
            return;
        }

        boolean ok = false;
        try {
            ok =
                    mDpm.setPermissionGrantState(
                            mAdminComponentName,
                            appPermission.pkgName,
                            appPermission.permissionName,
                            appPermission.permissionState);
        } catch (SecurityException e) {
            Log.e(TAG, "setPermissionGrantState SecurityException", e);
            Toast.makeText(
                            getContext(),
                            R.string.permission_grant_security_error,
                            Toast.LENGTH_LONG)
                    .show();
            revertUi(radioGroup, appPermission, previous);
            return;
        } catch (Exception e) {
            Log.e(TAG, "setPermissionGrantState failed", e);
            Toast.makeText(
                            getContext(),
                            getContext().getString(R.string.permission_grant_failed, e.getMessage()),
                            Toast.LENGTH_LONG)
                    .show();
            revertUi(radioGroup, appPermission, previous);
            return;
        }

        if (!ok) {
            Log.w(
                    TAG,
                    "setPermissionGrantState returned false for "
                            + appPermission.pkgName
                            + " / "
                            + appPermission.permissionName);
            Toast.makeText(getContext(), R.string.permission_grant_rejected, Toast.LENGTH_LONG)
                    .show();
            revertUi(radioGroup, appPermission, previous);
            return;
        }

        Toast.makeText(getContext(), R.string.permission_grant_updated, Toast.LENGTH_SHORT).show();
    }

    private void revertUi(RadioGroup group, AppPermission permission, int previousState) {
        permission.permissionState = previousState;
        mIgnoreCheckedChange = true;
        switch (previousState) {
            case DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED:
                group.check(R.id.permission_allow);
                break;
            case DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED:
                group.check(R.id.permission_deny);
                break;
            default:
                group.check(R.id.permission_default);
                break;
        }
        mIgnoreCheckedChange = false;
    }

    /** A wrapper class for app permissions. */
    static class AppPermission {

        final String pkgName;
        final String permissionName;
        int permissionState;

        public AppPermission(String pkgName, String permissionName, int permissionState) {
            this.pkgName = pkgName;
            this.permissionName = permissionName;
            this.permissionState = permissionState;
        }
    }

    private final class AppPermissionsViewHolder {
        TextView permissionName;
        RadioGroup permissionGroup;
        AppPermission appPermission;
    }
}
