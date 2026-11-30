package com.delegation.apprestrictions;


import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.SpinnerAdapter;
import android.widget.TextView;

import com.delegation.R;

import java.util.List;

/**
 * An array adapter which shows an application name and its icon in a spinner view.
 */
public class AppInfoSpinnerAdapter extends ArrayAdapter<ApplicationInfo> implements SpinnerAdapter {

    private PackageManager mPackageManager;

    public AppInfoSpinnerAdapter(
            Context context, int resource, int textViewResourceId, List<ApplicationInfo> objects) {
        super(context, resource, textViewResourceId, objects);
        mPackageManager = context.getPackageManager();
    }

    @Override
    public View getDropDownView(int position, View convertView, ViewGroup parent) {
        return getCustomView(position, convertView, parent);
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        return getCustomView(position, convertView, parent);
    }

    private View getCustomView(int position, View convertView, ViewGroup parent) {
        if (convertView == null) {
            convertView = LayoutInflater.from(getContext()).inflate(R.layout.app_row, parent, false);
        }
        ApplicationInfo applicationInfo = getItem(position);
        ImageView iconImageView = (ImageView) convertView.findViewById(R.id.pkg_icon);
        iconImageView.setImageDrawable(mPackageManager.getApplicationIcon(applicationInfo));
        TextView pkgNameTextView = (TextView) convertView.findViewById(R.id.pkg_name);
        pkgNameTextView.setText(mPackageManager.getApplicationLabel(applicationInfo));
        return convertView;
    }
}