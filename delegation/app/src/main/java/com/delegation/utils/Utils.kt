package com.delegation.utils

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import android.widget.Toast
import com.delegation.App.Companion.context
import com.delegation.R

object Utils {
    @JvmStatic
    val dpm: DevicePolicyManager
        get() = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager

    val isDeviceOwner: Boolean
        get() {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR2) {
                    val devicePolicyManager = dpm
                    if (devicePolicyManager == null) {
                        showToast(R.string.device_policy_manager_is_null)
                        return false
                    }
                    return devicePolicyManager.isDeviceOwnerApp(packageName)
                }
            } catch (throwable: Throwable) {
                Log.i("ScopeChange:", "Exception on isDeviceOwner()$throwable")
            }
            return false
        }


    val isProfileOwner: Boolean
        get() {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    val devicePolicyManager = dpm
                    if (devicePolicyManager == null) {
                        showToast(R.string.device_policy_manager_is_null)
                        return false
                    }
                    return devicePolicyManager.isProfileOwnerApp(packageName)
                }
            } catch (throwable: Throwable) {
                Log.i("ScopeChange:", "Exception on isProfileOwner()$throwable")
            }
            return false
        }


    val packageName: String
        get() = context.packageName

    @JvmStatic
    val packageManager: PackageManager
        get() = context.packageManager

    val isDeviceOwnerOrProfileOwner: Boolean
        get() = isDeviceOwner || isProfileOwner

    @JvmStatic
    fun showToast(msgId: Int, vararg args: Any?) {
        showToast(context.resources.getString(msgId, *args))
    }

    @JvmOverloads
    fun showToast(msg: String?, duration: Int = Toast.LENGTH_SHORT) {
        Toast.makeText(context, msg, duration).show()
    }

    @JvmStatic
    fun hasDelegation(context: Context, delegation: String?): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return false
        }
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        return dpm.getDelegatedScopes(null, context.packageName).contains(delegation)
    }

    /**
     * Enable/disable security logging for a delegated app (null admin ComponentName).
     * Reflection avoids Kotlin nullability stubs that reject null admin.
     */
    @JvmStatic
    fun setSecurityLoggingEnabled(enabled: Boolean) {
        invokeLoggingEnabled("setSecurityLoggingEnabled", enabled)
    }

    /** Enable/disable network logging for a delegated app (null admin ComponentName). */
    @JvmStatic
    fun setNetworkLoggingEnabled(enabled: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return
        }
        invokeLoggingEnabled("setNetworkLoggingEnabled", enabled)
    }

    private fun invokeLoggingEnabled(methodName: String, enabled: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            return
        }
        try {
            val m =
                DevicePolicyManager::class.java.getMethod(
                    methodName,
                    android.content.ComponentName::class.java,
                    Boolean::class.javaPrimitiveType,
                )
            m.invoke(dpm, null, enabled)
        } catch (t: Throwable) {
            Log.w("ScopeChange:", "$methodName($enabled) failed: $t")
        }
    }
}