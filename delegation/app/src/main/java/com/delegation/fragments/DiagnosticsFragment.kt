package com.delegation.fragments

import android.app.Fragment
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.delegation.R
import com.delegation.databinding.FragmentDiagnosticsBinding
import com.delegation.utils.DiagnosticsStore
import com.delegation.utils.Utils

/** On-device diagnostics — not AMAPI lastPolicySyncTime. */
class DiagnosticsFragment : Fragment() {

    private var binding: FragmentDiagnosticsBinding? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setHasOptionsMenu(true)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        binding = FragmentDiagnosticsBinding.inflate(inflater, container, false)
        return binding!!.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = binding ?: return
        b.swipeRefresh.setColorSchemeResources(R.color.delegation_primary)
        b.swipeRefresh.setOnRefreshListener {
            DiagnosticsStore.recordObservation(activity, DiagnosticsStore.SOURCE_MANUAL)
            reload()
            b.swipeRefresh.isRefreshing = false
        }
        reload()
    }

    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        menu.add(0, MENU_REFRESH, 0, R.string.diagnostics_refresh)
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
        menu.add(0, MENU_CLEAR, 1, R.string.diagnostics_clear_history)
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            MENU_REFRESH -> {
                DiagnosticsStore.recordObservation(activity, DiagnosticsStore.SOURCE_MANUAL)
                reload()
                return true
            }
            MENU_CLEAR -> {
                DiagnosticsStore.clear(activity)
                Toast.makeText(activity, R.string.diagnostics_cleared, Toast.LENGTH_SHORT).show()
                reload()
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    override fun onResume() {
        super.onResume()
        (activity as? AppCompatActivity)?.supportActionBar?.title = getString(R.string.diagnostics)
        reload()
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }

    private fun reload() {
        val ctx = activity ?: return
        val b = binding ?: return

        val changeAt = DiagnosticsStore.lastScopeChangeAt(ctx)
        val changeSource = DiagnosticsStore.lastScopeChangeSource(ctx)
        b.tvLastScopeChange.text =
            getString(
                R.string.diagnostics_last_scope_change,
                DiagnosticsStore.formatTime(changeAt),
            )
        b.tvLastScopeSource.text =
            getString(
                R.string.diagnostics_last_scope_source,
                if (changeSource.isBlank()) "—" else changeSource,
            )
        b.tvLastRefresh.text =
            getString(
                R.string.diagnostics_last_refresh,
                DiagnosticsStore.formatTime(DiagnosticsStore.lastRefreshAt(ctx)),
            )

        val live = DiagnosticsStore.readCurrentScopes(ctx)
        b.tvScopeCount.text = getString(R.string.diagnostics_scope_count, live.size)
        b.llScopes.removeAllViews()
        if (live.isEmpty()) {
            b.llScopes.addView(bodyText(getString(R.string.diagnostics_scopes_none), muted = true))
        } else {
            for (scope in live) {
                b.llScopes.addView(scopeChipRow(scope))
            }
        }

        setFlagBadge(b.tvSecurityLoggingFlag, DiagnosticsStore.securityLoggingStatus(ctx))
        setFlagBadge(b.tvNetworkLoggingFlag, DiagnosticsStore.networkLoggingStatus(ctx))

        b.tvDeviceInfo.text =
            getString(
                R.string.diagnostics_device_block,
                ctx.packageName,
                Build.VERSION.SDK_INT,
                Build.VERSION.RELEASE ?: "?",
                yesNo(Utils.isDeviceOwner),
                yesNo(Utils.isProfileOwner),
            )

        b.llHistory.removeAllViews()
        val history = DiagnosticsStore.history(ctx)
        if (history.isEmpty()) {
            b.llHistory.addView(
                bodyText(getString(R.string.diagnostics_history_empty), muted = true),
            )
        } else {
            history.forEachIndexed { index, event ->
                if (index > 0) {
                    b.llHistory.addView(divider())
                }
                b.llHistory.addView(
                    bodyText(DiagnosticsStore.formatTime(event.atMillis), bold = true),
                )
                b.llHistory.addView(
                    bodyText("Source: ${event.source}", muted = true, mono = true),
                )
                if (event.added.isNotEmpty()) {
                    b.llHistory.addView(
                        bodyText(
                            getString(
                                R.string.diagnostics_history_added,
                                event.added.joinToString(", "),
                            ),
                        ),
                    )
                }
                if (event.removed.isNotEmpty()) {
                    b.llHistory.addView(
                        bodyText(
                            getString(
                                R.string.diagnostics_history_removed,
                                event.removed.joinToString(", "),
                            ),
                        ),
                    )
                }
                b.llHistory.addView(
                    bodyText(
                        getString(
                            R.string.diagnostics_history_scopes,
                            if (event.scopesAfter.isEmpty()) {
                                getString(R.string.diagnostics_scopes_none)
                            } else {
                                event.scopesAfter.joinToString(", ")
                            },
                        ),
                        muted = true,
                    ),
                )
            }
        }
    }

    private fun setFlagBadge(view: TextView, status: DiagnosticsStore.LoggingStatus) {
        val (label, on) =
            when (status) {
                DiagnosticsStore.LoggingStatus.ON ->
                    getString(R.string.diagnostics_flag_yes) to true
                DiagnosticsStore.LoggingStatus.OFF ->
                    getString(R.string.diagnostics_flag_no) to false
                DiagnosticsStore.LoggingStatus.NOT_DELEGATED ->
                    getString(R.string.diagnostics_flag_not_delegated) to false
                DiagnosticsStore.LoggingStatus.UNKNOWN ->
                    getString(R.string.diagnostics_flag_unknown) to false
            }
        view.text = label
        view.setTextColor(
            ContextCompat.getColor(
                activity,
                if (on) R.color.delegation_status_yes else R.color.delegation_status_no,
            ),
        )
        view.setBackgroundResource(
            if (on) R.drawable.bg_delegation_status_yes else R.drawable.bg_delegation_status_no,
        )
    }

    private fun scopeChipRow(scope: String): TextView {
        val tv = TextView(activity)
        tv.text = scope
        tv.setTextColor(ContextCompat.getColor(activity, R.color.delegation_section))
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        tv.typeface = android.graphics.Typeface.MONOSPACE
        tv.setPadding(0, dp(4), 0, dp(4))
        return tv
    }

    private fun bodyText(
        text: String,
        muted: Boolean = false,
        bold: Boolean = false,
        mono: Boolean = false,
    ): TextView {
        val tv = TextView(activity)
        tv.text = text
        tv.setTextColor(
            ContextCompat.getColor(
                activity,
                if (muted) R.color.delegation_muted else R.color.delegation_body,
            ),
        )
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (bold) 14f else 13f)
        if (bold) {
            tv.setTypeface(tv.typeface, android.graphics.Typeface.BOLD)
        }
        if (mono) {
            tv.typeface = android.graphics.Typeface.MONOSPACE
        }
        tv.setPadding(0, dp(2), 0, dp(2))
        return tv
    }

    private fun divider(): View {
        val v = View(activity)
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
        lp.topMargin = dp(10)
        lp.bottomMargin = dp(10)
        v.layoutParams = lp
        v.setBackgroundColor(ContextCompat.getColor(activity, R.color.delegation_divider))
        return v
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics,
        ).toInt()

    private fun yesNo(value: Boolean): String =
        if (value) getString(R.string.diagnostics_flag_yes) else getString(R.string.diagnostics_flag_no)

    companion object {
        private const val MENU_REFRESH = 1
        private const val MENU_CLEAR = 2
    }
}
