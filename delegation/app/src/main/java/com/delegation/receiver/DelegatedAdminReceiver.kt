package com.delegation.receiver

import android.app.admin.DelegatedAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import com.delegation.CommonReceiverOperations

@RequiresApi(api = Build.VERSION_CODES.Q)
class DelegatedAdminReceiver : DelegatedAdminReceiver() {
    override fun onSecurityLogsAvailable(context: Context, intent: Intent) {
        Log.i(TAG, "onSecurityLogsAvailable")
        super.onSecurityLogsAvailable(context, intent)
        // Toast so demos know a batch is ready — open Security Logging and Refresh.
        android.widget.Toast.makeText(
            context,
            com.delegation.R.string.on_security_logs_available,
            android.widget.Toast.LENGTH_LONG,
        ).show()
    }

    override fun onNetworkLogsAvailable(context: Context, intent: Intent, batchToken: Long, networkLogsCount: Int) {
        Log.i(TAG, "onNetworkLogsAvailable:batchToken:$batchToken,networkLogsCount:$networkLogsCount")
        CommonReceiverOperations.onNetworkLogsAvailable(context, null, batchToken, networkLogsCount)
    }

    override fun onChoosePrivateKeyAlias(context: Context, intent: Intent, uid: Int, uri: Uri?, alias: String?): String? {
        Log.i(TAG, "onChoosePrivateKeyAlias:uid:$uid,uri:$uri,alias:$alias")
        return CommonReceiverOperations.onChoosePrivateKeyAlias(context, uid)
    }

    companion object {
        private const val TAG = "PromobiDelegated"
        val intentFilters: IntentFilter
            get() {
                val filter = IntentFilter()
                filter.addAction(DevicePolicyManager.DELEGATION_SECURITY_LOGGING)
                filter.addAction(DevicePolicyManager.DELEGATION_NETWORK_LOGGING)
                return filter
            }
    }
}