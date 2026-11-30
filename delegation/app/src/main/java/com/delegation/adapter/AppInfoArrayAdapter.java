package com.delegation.adapter;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import com.delegation.R;

import java.util.List;

/**
 * A simple adapter which takes a list of package names and shows their app icon and app name in a
 * listview.
 */
public class AppInfoArrayAdapter extends ArrayAdapter<String> {
    private PackageManager mPackageManager;
    private int mAppInfoFlags = 0;
    private static final String TAG = "AppInfoArrayAdapter";

    public AppInfoArrayAdapter(
            Context context, int resource, List<String> pkgNameList, boolean includeDisabledApps) {
        super(context, resource, pkgNameList);
        mPackageManager = getContext().getPackageManager();
        if (includeDisabledApps) {
            mAppInfoFlags = PackageManager.GET_UNINSTALLED_PACKAGES;
        }
    }

    public AppInfoArrayAdapter(Context context, int resource, List<String> pkgNameList) {
        this(context, resource, pkgNameList, false /* Don't include disabled apps */);
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        if (convertView == null) {
            convertView = LayoutInflater.from(getContext()).inflate(R.layout.app_row, parent, false);
        }

        final ImageView iconImageView = (ImageView) convertView.findViewById(R.id.pkg_icon);
        final TextView pkgNameTextView = (TextView) convertView.findViewById(R.id.pkg_name);
        try {
            ApplicationInfo applicationInfo =
                    mPackageManager.getApplicationInfo(getItem(position), mAppInfoFlags);
            iconImageView.setImageDrawable(mPackageManager.getApplicationIcon(applicationInfo));
            pkgNameTextView.setText(mPackageManager.getApplicationLabel(applicationInfo));
        } catch (PackageManager.NameNotFoundException e) {
            // The package has probably been uninstalled so just show it's package name
            iconImageView.setImageDrawable(null);
            pkgNameTextView.setText(getItem(position));
        }
        return convertView;
    }
}
