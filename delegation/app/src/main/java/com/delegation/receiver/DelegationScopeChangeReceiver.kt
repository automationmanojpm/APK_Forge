package com.delegation.receiver

import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.util.Log
import android.widget.Toast
import com.delegation.R
import com.delegation.utils.DiagnosticsStore

class DelegationScopeChangeReceiver : BroadcastReceiver() {
    companion object {
        private const val TAG = "PromobiDelegated"
        val intentFilters: IntentFilter
            get() {
                val filter = IntentFilter()
                filter.addAction(DevicePolicyManager.ACTION_APPLICATION_DELEGATION_SCOPES_CHANGED)
                return filter
            }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        Log.i(TAG, "DelegationScopeChange OnReceive():$action")
        if (DevicePolicyManager.ACTION_APPLICATION_DELEGATION_SCOPES_CHANGED == action) {
            val logged =
                DiagnosticsStore.recordObservation(context, DiagnosticsStore.SOURCE_BROADCAST)
            if (logged) {
                Toast.makeText(
                        context,
                        R.string.diagnostics_scopes_changed_toast,
                        Toast.LENGTH_SHORT,
                    )
                    .show()
            }
        }
    }
}