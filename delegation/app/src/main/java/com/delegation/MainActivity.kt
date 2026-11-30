package com.delegation

import android.annotation.SuppressLint
import android.app.Fragment
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.appcompat.app.AppCompatActivity
import com.delegation.certificatemanagement.CertificateUtil
import com.delegation.fragments.DelegationListFragment
import com.delegation.receiver.DelegationScopeChangeReceiver

class MainActivity : AppCompatActivity() {

    private var delegationScopeChangeReceiver: DelegationScopeChangeReceiver? = null

    companion object {
        const val INSTALL_CA_CERTIFICATE_REQUEST_CODE = 7690
        const val INSTALL_KEY_CERTIFICATE_REQUEST_CODE = 7689
        const val TAG = "MainActivity"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        showFragment(DelegationListFragment(), false)
        initView()
    }

    private fun initView() {
    }

    override fun onStart() {
        super.onStart()
        // Foreground registration (in addition to manifest) so scope changes are noticed while open.
        // DiagnosticsStore debounces duplicate deliveries into one history row.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && delegationScopeChangeReceiver == null) {
            delegationScopeChangeReceiver = DelegationScopeChangeReceiver()
            try {
                registerReceiver(
                    delegationScopeChangeReceiver,
                    DelegationScopeChangeReceiver.intentFilters,
                )
            } catch (e: Exception) {
                Log.w(TAG, "registerReceiver failed", e)
                delegationScopeChangeReceiver = null
            }
        }
    }

    override fun onStop() {
        super.onStop()
        delegationScopeChangeReceiver?.let {
            try {
                unregisterReceiver(it)
            } catch (e: Exception) {
                Log.w(TAG, "unregisterReceiver failed", e)
            }
            delegationScopeChangeReceiver = null
        }
    }


    @SuppressLint("NonConstantResourceId")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode == RESULT_OK) {
            when (requestCode) {
                INSTALL_CA_CERTIFICATE_REQUEST_CODE -> CertificateUtil.importCaCertificateFromIntent(this, data)
                INSTALL_KEY_CERTIFICATE_REQUEST_CODE -> CertificateUtil.importKeyCertificateFromIntent(this, data, "")
            }
        }
    }

    fun showFragment(fragment: Fragment?, addToBackStack: Boolean) {

        val fragmentManager = fragmentManager
        if (addToBackStack) {
            fragmentManager
                    .beginTransaction()
                    .replace(R.id.frameLayout, fragment)
                    .addToBackStack(null)
                    .commit()
        } else {
            fragmentManager
                    .beginTransaction()
                    .replace(R.id.frameLayout, fragment)
                    .commit()
        }
    }
}