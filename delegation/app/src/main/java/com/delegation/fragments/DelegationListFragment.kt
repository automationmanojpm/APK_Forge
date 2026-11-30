package com.delegation.fragments

import android.app.Fragment
import android.app.admin.DevicePolicyManager
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.delegation.CommonDialog
import com.delegation.MainActivity
import com.delegation.R
import com.delegation.apprestrictions.ManageAppPermissionsFragment
import com.delegation.apprestrictions.ManagedConfigurationsFragment
import com.delegation.certificatemanagement.CertificateUtil
import com.delegation.databinding.FragmentDelegationListBinding
import com.delegation.networklogging.NetworkLogsFragment
import com.delegation.securitylogging.SecurityLogsFragment
import com.delegation.utils.DiagnosticsStore
import com.delegation.utils.Utils
import com.delegation.utils.Utils.dpm

class DelegationListFragment : Fragment(), View.OnClickListener {
    var mLastClickTime = 0L
    lateinit var fragmentAllDelegationsFragment: FragmentDelegationListBinding

    companion object {
        const val TAG = "PromobiDelegated"
        private const val TOTAL_SCOPES = 8
        private const val MENU_DIAGNOSTICS = 100
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setHasOptionsMenu(true)
    }

    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        menu.add(0, MENU_DIAGNOSTICS, 0, R.string.diagnostics)
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == MENU_DIAGNOSTICS) {
            showFragment(DiagnosticsFragment())
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View? {
        fragmentAllDelegationsFragment =
            FragmentDelegationListBinding.inflate(inflater, container, false)
        return fragmentAllDelegationsFragment.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        updateToolbarSubtitle()
        updatePackageLabel()
        updateScopeSummary(0)
        initDisableClickView()
        clickHandler()
        fragmentAllDelegationsFragment.swipeRefresh.setOnRefreshListener {
            refreshScopes()
        }
        fragmentAllDelegationsFragment.swipeRefresh.setColorSchemeResources(
            R.color.delegation_primary,
        )
    }

    private fun refreshScopes() {
        DiagnosticsStore.recordObservation(activity, DiagnosticsStore.SOURCE_PULL_REFRESH)
        initView()
        fragmentAllDelegationsFragment.swipeRefresh.isRefreshing = false
    }

    private fun updateToolbarSubtitle() {
        val act = activity as? AppCompatActivity ?: return
        try {
            val pm = act.packageManager
            val info =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(act.packageName, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(act.packageName, 0)
                }
            val versionName = info.versionName ?: "?"
            val versionCode =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    info.longVersionCode.toInt()
                } else {
                    @Suppress("DEPRECATION")
                    info.versionCode
                }
            act.supportActionBar?.subtitle =
                getString(R.string.app_version_subtitle, versionName, versionCode)
        } catch (e: Exception) {
            Log.w(TAG, "Could not set toolbar subtitle", e)
            act.supportActionBar?.subtitle = null
        }
    }

    private fun updatePackageLabel() {
        val pkg = activity?.packageName ?: return
        fragmentAllDelegationsFragment.tvPackageId.text =
            getString(R.string.scope_package_label, pkg)
    }

    private fun updateScopeSummary(delegatedCount: Int) {
        fragmentAllDelegationsFragment.tvScopeSummary.text =
            getString(R.string.scope_summary, delegatedCount, TOTAL_SCOPES)
    }

    private fun clickHandler() {
        fragmentAllDelegationsFragment.tvEnableSystemApp.setOnClickListener(this)
        fragmentAllDelegationsFragment.textEnableSysAppByPackage.setOnClickListener(this)
        fragmentAllDelegationsFragment.tvBlockUBPN.setOnClickListener(this)
        fragmentAllDelegationsFragment.textBlockUL.setOnClickListener(this)
        fragmentAllDelegationsFragment.tvAppRestrictionManager.setOnClickListener(this)
        fragmentAllDelegationsFragment.tvInstallPAPKeyCertificate.setOnClickListener(this)
        fragmentAllDelegationsFragment.tvRemovePAPKeyCertificate.setOnClickListener(this)
        fragmentAllDelegationsFragment.tvInstallCACertificate.setOnClickListener(this)
        fragmentAllDelegationsFragment.tvGetAListCACertificate.setOnClickListener(this)
        fragmentAllDelegationsFragment.tvRemoveAllCACertificate.setOnClickListener(this)
        fragmentAllDelegationsFragment.tvManageAppPermissions.setOnClickListener(this)
        fragmentAllDelegationsFragment.tvHideApps.setOnClickListener(this)
        fragmentAllDelegationsFragment.tvUnHideApps.setOnClickListener(this)
        fragmentAllDelegationsFragment.tvSuspendApps.setOnClickListener(this)
        fragmentAllDelegationsFragment.tvUnsuspendApps.setOnClickListener(this)
        fragmentAllDelegationsFragment.tvNetworkLogging.setOnClickListener(this)
        fragmentAllDelegationsFragment.tvSecurityLogging.setOnClickListener(this)
        fragmentAllDelegationsFragment.tvPreRebootSecurityLogging.setOnClickListener(this)
    }

    private fun initDisableClickView() {
        setSectionEnabled(fragmentAllDelegationsFragment.llAppManagement, false)
        setSectionEnabled(fragmentAllDelegationsFragment.llBlockUnistallation, false)
        setSectionEnabled(fragmentAllDelegationsFragment.llAppRestrictions, false)
        setSectionEnabled(fragmentAllDelegationsFragment.llCertificateManagement, false)
        setSectionEnabled(fragmentAllDelegationsFragment.llPermissionCertification, false)
        setSectionEnabled(fragmentAllDelegationsFragment.llAppAccessManagement, false)
        setSectionEnabled(fragmentAllDelegationsFragment.llSecurityLogging, false)
        setSectionEnabled(fragmentAllDelegationsFragment.llNetworkLogging, false)
        updateScopeSummary(0)
    }

    private fun initView() {
        updatePackageLabel()
        if (Utils.dpm == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            initDisableClickView()
            return
        }
        val scope = dpm.getDelegatedScopes(null, activity.application.packageName)
        if (scope == null) {
            Log.i(TAG, "There is no delegated scope available for this app.\n")
            initDisableClickView()
            return
        }

        var delegatedCount = 0
        fun track(section: View, enabled: Boolean) {
            setSectionEnabled(section, enabled)
            if (enabled) delegatedCount++
        }

        track(
            fragmentAllDelegationsFragment.llAppManagement,
            scope.contains(DevicePolicyManager.DELEGATION_ENABLE_SYSTEM_APP),
        )
        track(
            fragmentAllDelegationsFragment.llBlockUnistallation,
            scope.contains(DevicePolicyManager.DELEGATION_BLOCK_UNINSTALL),
        )
        track(
            fragmentAllDelegationsFragment.llAppRestrictions,
            scope.contains(DevicePolicyManager.DELEGATION_APP_RESTRICTIONS),
        )
        track(
            fragmentAllDelegationsFragment.llCertificateManagement,
            scope.contains(DevicePolicyManager.DELEGATION_CERT_INSTALL),
        )
        track(
            fragmentAllDelegationsFragment.llPermissionCertification,
            scope.contains(DevicePolicyManager.DELEGATION_PERMISSION_GRANT),
        )
        track(
            fragmentAllDelegationsFragment.llAppAccessManagement,
            scope.contains(DevicePolicyManager.DELEGATION_PACKAGE_ACCESS),
        )
        val securityDelegated =
            scope.contains(DevicePolicyManager.DELEGATION_SECURITY_LOGGING)
        track(fragmentAllDelegationsFragment.llSecurityLogging, securityDelegated)
        Utils.setSecurityLoggingEnabled(securityDelegated)
        val networkDelegated =
            scope.contains(DevicePolicyManager.DELEGATION_NETWORK_LOGGING)
        track(fragmentAllDelegationsFragment.llNetworkLogging, networkDelegated)
        Utils.setNetworkLoggingEnabled(networkDelegated)

        updateScopeSummary(delegatedCount)
    }

    override fun onClick(v: View) {
        if (SystemClock.elapsedRealtime() - mLastClickTime < 1000) {
            return
        }
        mLastClickTime = SystemClock.elapsedRealtime()

        when (v.id) {
            R.id.tvEnableSystemApp -> {
                Log.i(TAG, "Onclick :tvEnableSystemApp")
                CommonDialog.showEnableSystemAppsPrompt(activity)
            }

            R.id.textEnableSysAppByPackage -> {
                Log.i(TAG, "Onclick :textEnableSysAppByPackage")
                CommonDialog.showEnableSystemAppByPackageNamePrompt(activity)
            }

            R.id.tvBlockUBPN -> {
                Log.i(TAG, "Onclick :tvBlockUBPN")
                CommonDialog.showBlockUninstallationByPackageNamePrompt(activity)
            }

            R.id.textBlockUL -> {
                Log.i(TAG, "Onclick :textBlockUL")
                CommonDialog.showBlockUninstallationPrompt(activity)
            }

            R.id.tvAppRestrictionManager -> {
                Log.i(TAG, "Onclick :tvAppRestrictionManager")
                (activity as MainActivity).showFragment(ManagedConfigurationsFragment(), true)
            }

            R.id.tvInstallPAPKeyCertificate -> {
                Log.i(TAG, "Onclick :tvInstallPAPKeyCertificate")
                CommonDialog.showFileViewer(activity, MainActivity.INSTALL_KEY_CERTIFICATE_REQUEST_CODE)
            }

            R.id.tvRemovePAPKeyCertificate -> {
                Log.i(TAG, "Onclick :tvRemovePAPKeyCertificate")
                CertificateUtil.choosePrivateKeyForRemoval(activity)
            }

            R.id.tvInstallCACertificate -> {
                Log.i(TAG, "Onclick :tvInstallCACertificate")
                CommonDialog.showFileViewer(activity, MainActivity.INSTALL_CA_CERTIFICATE_REQUEST_CODE)
            }

            R.id.tvGetAListCACertificate -> {
                Log.i(TAG, "Onclick :tvGetAListCACertificate")
                CommonDialog.showCaCertificateList(activity)
            }

            R.id.tvRemoveAllCACertificate -> {
                Log.i(TAG, "Onclick :tvRemoveAllCACertificate")
                CommonDialog.uninstallAllUserCaCerts()
            }

            R.id.tvManageAppPermissions -> {
                Log.i(TAG, "Onclick :tvManageAppPermissions")
                (activity as MainActivity).showFragment(ManageAppPermissionsFragment(), true)
            }

            R.id.tvHideApps -> {
                Log.i(TAG, "Onclick :tvHideApps")
                CommonDialog.showHideAppsPrompt(activity, false)
            }

            R.id.tvUnHideApps -> {
                Log.i(TAG, "Onclick :tvUnHideApps")
                CommonDialog.showHideAppsPrompt(activity, true)
            }

            R.id.tvSuspendApps -> {
                Log.i(TAG, "Onclick :tvSuspendApps")
                CommonDialog.showSuspendAppsPrompt(activity, false)
            }

            R.id.tvUnsuspendApps -> {
                Log.i(TAG, "Onclick :tvUnsuspendApps")
                CommonDialog.showSuspendAppsPrompt(activity, true)
            }

            R.id.tvSecurityLogging -> {
                Log.i(TAG, "Onclick :tvSecurityLogging")
                showFragment(SecurityLogsFragment.newInstance(false /* preReboot */))
            }

            R.id.tvPreRebootSecurityLogging -> {
                Log.i(TAG, "Onclick :tvPreRebootSecurityLogging")
                showFragment(SecurityLogsFragment.newInstance(true /* preReboot */))
            }

            R.id.tvNetworkLogging -> {
                Log.i(TAG, "Onclick :tvNetworkLogging")
                showFragment(NetworkLogsFragment())
            }
        }
    }

    override fun onStop() {
        super.onStop()
        Log.i(TAG, "onStop called")
    }

    override fun onPause() {
        super.onPause()
        Log.i(TAG, "onPause called")
    }

    override fun onResume() {
        super.onResume()
        (activity as? AppCompatActivity)?.supportActionBar?.title = getString(R.string.app_name)
        updateToolbarSubtitle()
        DiagnosticsStore.recordObservation(activity, DiagnosticsStore.SOURCE_RESUME)
        initView()
        Log.i(TAG, "onResume called")
    }

    private fun showFragment(fragment: Fragment?) {
        val fragmentManager = fragmentManager
        fragmentManager
            .beginTransaction()
            .addToBackStack(null)
            .replace(R.id.frameLayout, fragment)
            .commit()
    }

    /** Dim unused scopes without crushing contrast (important in dark mode). */
    private fun setSectionEnabled(view: View, enabled: Boolean) {
        view.alpha = if (enabled) 1f else 0.62f
        enableDisableView(view, enabled)
        updateDelegationStatusLabel(view, enabled)
    }

    private fun updateDelegationStatusLabel(section: View, enabled: Boolean) {
        val status =
            (section as? ViewGroup)?.findViewWithTag<TextView>("delegation_status") ?: return
        status.isEnabled = true
        status.isClickable = false
        status.alpha = 1f
        status.text =
            getString(if (enabled) R.string.scope_delegated else R.string.scope_not_delegated)
        status.setTextColor(
            ContextCompat.getColor(
                activity,
                if (enabled) R.color.delegation_status_yes else R.color.delegation_status_no,
            ),
        )
        status.setBackgroundResource(
            if (enabled) R.drawable.bg_delegation_status_yes else R.drawable.bg_delegation_status_no,
        )
    }

    private fun enableDisableView(view: View, enabled: Boolean) {
        try {
            view.isEnabled = enabled
            if (view is ViewGroup) {
                for (idx in 0 until view.childCount) {
                    enableDisableView(view.getChildAt(idx), enabled)
                }
            }
        } catch (_: Exception) {
        }
    }
}
