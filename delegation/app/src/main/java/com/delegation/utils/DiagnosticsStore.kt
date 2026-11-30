package com.delegation.utils

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.os.Build
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Local diagnostics only — records what this app observes.
 * This is NOT AMAPI lastPolicySyncTime (that lives on the EMM device resource).
 */
object DiagnosticsStore {
    private const val TAG = "DiagnosticsStore"
    private const val PREFS = "delegation_diagnostics"
    private const val KEY_LAST_SCOPES = "last_scopes_csv"
    private const val KEY_LAST_SCOPE_CHANGE_AT = "last_scope_change_at"
    private const val KEY_LAST_SCOPE_CHANGE_SOURCE = "last_scope_change_source"
    private const val KEY_LAST_REFRESH_AT = "last_refresh_at"
    private const val KEY_HISTORY = "history_json"
    private const val KEY_BASELINE_BEFORE_SYNC = "baseline_before_sync_csv"
    private const val MAX_HISTORY = 25
    /** Coalesce rapid duplicate broadcasts / mid-sync empty reads into one history row. */
    private const val BROADCAST_DEBOUNCE_MS = 2500L

    const val SOURCE_BROADCAST = "APPLICATION_DELEGATION_SCOPES_CHANGED"
    const val SOURCE_PULL_REFRESH = "pull_to_refresh"
    const val SOURCE_RESUME = "list_resume"
    const val SOURCE_MANUAL = "diagnostics_refresh"

    data class Event(
        val atMillis: Long,
        val source: String,
        val added: List<String>,
        val removed: List<String>,
        val scopesAfter: List<String>,
    )

    fun readCurrentScopes(context: Context): List<String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return emptyList()
        }
        return try {
            val dpm =
                context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            dpm.getDelegatedScopes(null, context.packageName)
                .map { toAmapiName(it) }
                .sorted()
        } catch (t: Throwable) {
            Log.w(TAG, "getDelegatedScopes failed", t)
            emptyList()
        }
    }

    /** @return true if a history row was added/updated (real scope change observed). */
    @Synchronized
    fun recordObservation(context: Context, source: String): Boolean {
        return recordObservation(context, source, readCurrentScopes(context))
    }

    /**
     * Testable entry point — pass [currentScopes] instead of reading DevicePolicyManager.
     * @return true if a history row was added/updated.
     */
    @Synchronized
    fun recordObservation(
        context: Context,
        source: String,
        currentScopes: List<String>,
    ): Boolean {
        val prefs = prefs(context)
        val current = currentScopes.sorted()
        val previous = csvToList(prefs.getString(KEY_LAST_SCOPES, "") ?: "")
        val previousSet = previous.toSet()
        val currentSet = current.toSet()
        val now = System.currentTimeMillis()
        val added = (currentSet - previousSet).sorted()
        val removed = (previousSet - currentSet).sorted()
        val scopesChanged =
            added.isNotEmpty() ||
                removed.isNotEmpty() ||
                (previous.isEmpty() && current.isNotEmpty())

        prefs.edit().putLong(KEY_LAST_REFRESH_AT, now).commit()

        val existing = historyRaw(context).toMutableList()
        val recent =
            existing.firstOrNull()?.takeIf { now - it.atMillis <= BROADCAST_DEBOUNCE_MS }

        // Coalesce only consecutive broadcasts (not resume/refresh followed by broadcast).
        if (source == SOURCE_BROADCAST && recent != null && recent.source == SOURCE_BROADCAST) {
            if (current.isEmpty() && recent.scopesAfter.isNotEmpty()) {
                Log.i(TAG, "Ignoring empty mid-sync scope read")
                return false
            }
            val baselineCsv = prefs.getString(KEY_BASELINE_BEFORE_SYNC, null)
            val beforeSet =
                if (!baselineCsv.isNullOrBlank()) {
                    csvToList(baselineCsv).toSet()
                } else {
                    previousSet
                }
            if (currentSet == recent.scopesAfter.toSet() && !scopesChanged) {
                prefs.edit().putString(KEY_LAST_SCOPES, listToCsv(current)).commit()
                return false
            }
            val coalesced =
                Event(
                    atMillis = now,
                    source = if (source == SOURCE_BROADCAST) source else recent.source,
                    added = (currentSet - beforeSet).sorted(),
                    removed = (beforeSet - currentSet).sorted(),
                    scopesAfter = current,
                )
            prefs.edit()
                .putString(KEY_LAST_SCOPES, listToCsv(current))
                .putLong(KEY_LAST_SCOPE_CHANGE_AT, now)
                .putString(KEY_LAST_SCOPE_CHANGE_SOURCE, coalesced.source)
                .commit()
            existing[0] = coalesced
            writeHistory(context, existing)
            return true
        }

        // Persist snapshot after diff is computed (so resume/refresh can still log changes).
        prefs.edit().putString(KEY_LAST_SCOPES, listToCsv(current)).commit()

        if (!scopesChanged) {
            return false
        }

        prefs.edit()
            .putString(KEY_BASELINE_BEFORE_SYNC, listToCsv(previous))
            .putLong(KEY_LAST_SCOPE_CHANGE_AT, now)
            .putString(KEY_LAST_SCOPE_CHANGE_SOURCE, source)
            .commit()
        appendHistory(
            context,
            Event(
                atMillis = now,
                source = source,
                added = added,
                removed = removed,
                scopesAfter = current,
            ),
        )
        return true
    }

    fun lastScopeChangeAt(context: Context): Long =
        prefs(context).getLong(KEY_LAST_SCOPE_CHANGE_AT, 0L)

    fun lastScopeChangeSource(context: Context): String =
        prefs(context).getString(KEY_LAST_SCOPE_CHANGE_SOURCE, "") ?: ""

    fun lastRefreshAt(context: Context): Long =
        prefs(context).getLong(KEY_LAST_REFRESH_AT, 0L)

    fun lastKnownScopes(context: Context): List<String> =
        csvToList(prefs(context).getString(KEY_LAST_SCOPES, "") ?: "")

    fun history(context: Context): List<Event> {
        val cleaned = coalesceDuplicateBroadcasts(historyRaw(context))
        // Persist cleanup of old pre-fix duplicates once.
        if (cleaned != historyRaw(context)) {
            writeHistory(context, cleaned)
        }
        return cleaned
    }

    private fun historyRaw(context: Context): List<Event> {
        val raw = prefs(context).getString(KEY_HISTORY, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<Event>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    Event(
                        atMillis = o.optLong("at"),
                        source = o.optString("source"),
                        added = jsonArrayToList(o.optJSONArray("added")),
                        removed = jsonArrayToList(o.optJSONArray("removed")),
                        scopesAfter = jsonArrayToList(o.optJSONArray("scopes")),
                    ),
                )
            }
            out
        } catch (e: Exception) {
            Log.w(TAG, "history parse failed", e)
            emptyList()
        }
    }

    /**
     * Merge adjacent broadcast rows in the same second / debounce window into one entry.
     * Keeps the snapshot with the most scopes (final sync state), diffs vs the older baseline.
     */
    private fun coalesceDuplicateBroadcasts(events: List<Event>): List<Event> {
        if (events.size < 2) {
            return events
        }
        val out = ArrayList<Event>()
        var i = 0
        while (i < events.size) {
            val newer = events[i]
            val older = events.getOrNull(i + 1)
            if (
                newer.source == SOURCE_BROADCAST &&
                older != null &&
                older.source == SOURCE_BROADCAST &&
                kotlin.math.abs(newer.atMillis - older.atMillis) <= BROADCAST_DEBOUNCE_MS
            ) {
                val beforeSet =
                    (older.scopesAfter.toSet() - older.added.toSet() + older.removed.toSet())
                val preferred =
                    if (newer.scopesAfter.size >= older.scopesAfter.size) newer else older
                val afterSet = preferred.scopesAfter.toSet()
                out.add(
                    Event(
                        atMillis = maxOf(newer.atMillis, older.atMillis),
                        source = SOURCE_BROADCAST,
                        added = (afterSet - beforeSet).sorted(),
                        removed = (beforeSet - afterSet).sorted(),
                        scopesAfter = preferred.scopesAfter,
                    ),
                )
                i += 2
            } else {
                out.add(newer)
                i += 1
            }
        }
        return out
    }

    fun clear(context: Context) {
        prefs(context).edit().clear().apply()
    }

    fun formatTime(millis: Long): String {
        if (millis <= 0L) {
            return "never"
        }
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        fmt.timeZone = TimeZone.getDefault()
        return fmt.format(Date(millis))
    }

    fun toAmapiName(dpmScope: String): String {
        return when (dpmScope) {
            DevicePolicyManager.DELEGATION_CERT_INSTALL -> "CERT_INSTALL"
            DevicePolicyManager.DELEGATION_APP_RESTRICTIONS -> "MANAGED_CONFIGURATIONS"
            DevicePolicyManager.DELEGATION_BLOCK_UNINSTALL -> "BLOCK_UNINSTALL"
            DevicePolicyManager.DELEGATION_PERMISSION_GRANT -> "PERMISSION_GRANT"
            DevicePolicyManager.DELEGATION_PACKAGE_ACCESS -> "PACKAGE_ACCESS"
            DevicePolicyManager.DELEGATION_ENABLE_SYSTEM_APP -> "ENABLE_SYSTEM_APP"
            DevicePolicyManager.DELEGATION_NETWORK_LOGGING -> "NETWORK_ACTIVITY_LOGS"
            DevicePolicyManager.DELEGATION_SECURITY_LOGGING -> "SECURITY_LOGS"
            "delegation-cert-selection" -> "CERT_SELECTION"
            else -> dpmScope
        }
    }

    enum class LoggingStatus {
        ON,
        OFF,
        NOT_DELEGATED,
        UNKNOWN,
    }

    fun securityLoggingStatus(context: Context): LoggingStatus {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            return LoggingStatus.UNKNOWN
        }
        val scopes = readCurrentScopes(context)
        if (!scopes.contains("SECURITY_LOGS")) {
            return LoggingStatus.NOT_DELEGATED
        }
        return readLoggingEnabled(context, "isSecurityLoggingEnabled")
    }

    fun networkLoggingStatus(context: Context): LoggingStatus {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return LoggingStatus.UNKNOWN
        }
        val scopes = readCurrentScopes(context)
        if (!scopes.contains("NETWORK_ACTIVITY_LOGS")) {
            return LoggingStatus.NOT_DELEGATED
        }
        return readLoggingEnabled(context, "isNetworkLoggingEnabled")
    }

    private fun readLoggingEnabled(context: Context, methodName: String): LoggingStatus {
        return try {
            val dpm =
                context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            val method =
                DevicePolicyManager::class.java.getMethod(
                    methodName,
                    android.content.ComponentName::class.java,
                )
            val enabled = method.invoke(dpm, null as android.content.ComponentName?) as Boolean
            if (enabled) LoggingStatus.ON else LoggingStatus.OFF
        } catch (t: Throwable) {
            val cause = t.cause ?: t
            if (cause is SecurityException) {
                // Delegated scope missing or revoked mid-call.
                LoggingStatus.NOT_DELEGATED
            } else {
                Log.w(TAG, "$methodName failed: $t")
                LoggingStatus.UNKNOWN
            }
        }
    }

    private fun appendHistory(context: Context, event: Event) {
        val existing = historyRaw(context).toMutableList()
        existing.add(0, event)
        while (existing.size > MAX_HISTORY) {
            existing.removeAt(existing.lastIndex)
        }
        writeHistory(context, coalesceDuplicateBroadcasts(existing))
    }

    private fun writeHistory(context: Context, events: List<Event>) {
        val arr = JSONArray()
        for (e in events) {
            arr.put(
                JSONObject()
                    .put("at", e.atMillis)
                    .put("source", e.source)
                    .put("added", JSONArray(e.added))
                    .put("removed", JSONArray(e.removed))
                    .put("scopes", JSONArray(e.scopesAfter)),
            )
        }
        prefs(context).edit().putString(KEY_HISTORY, arr.toString()).commit()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun listToCsv(list: List<String>) = list.joinToString(",")

    private fun csvToList(csv: String): List<String> =
        if (csv.isBlank()) emptyList() else csv.split(",").map { it.trim() }.filter { it.isNotEmpty() }

    private fun jsonArrayToList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            out.add(arr.optString(i))
        }
        return out
    }
}
