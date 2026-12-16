package com.onev.app.window.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import com.onev.app.window.core.EngineRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AppEntry(val packageName: String, val label: String)

/**
 * Reads launchable applications from PackageManager (never hardcoded) and
 * hands the catalog to the Rust engine, which owns ordering and search.
 */
object AppCatalog {

    private const val TAG = "AppCatalog"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var appContext: Context

    private val _apps = MutableStateFlow<List<AppEntry>>(emptyList())
    val apps: StateFlow<List<AppEntry>> = _apps.asStateFlow()

    private val _byPackage = MutableStateFlow<Map<String, AppEntry>>(emptyMap())
    val byPackage: StateFlow<Map<String, AppEntry>> = _byPackage.asStateFlow()

    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        appContext = context.applicationContext
        initialized = true
        refresh()
    }

    /** Re-queries installed launcher activities and syncs the catalog with the engine. */
    fun refresh() {
        if (!initialized) return
        scope.launch {
            val apps = runCatching { withContextIo { load(appContext) } }
                .onFailure { Log.w(TAG, "Package query failed", it) }
                .getOrDefault(emptyList())
            _apps.value = apps
            _byPackage.value = apps.associateBy { it.packageName }
            EngineRepository.setCatalog(apps.map { it.packageName to it.label })
        }
    }

    private suspend fun <T> withContextIo(block: () -> T): T = kotlinx.coroutines.withContext(Dispatchers.IO) { block() }

    private fun load(context: Context): List<AppEntry> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = pm.queryIntentActivities(intent, 0)
        val ownPackage = context.packageName
        return resolved.asSequence()
            .filter { it.activityInfo != null && it.activityInfo.packageName != ownPackage }
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val label = runCatching { info.loadLabel(pm)?.toString()?.trim() }.getOrNull().orEmpty().ifEmpty { pkg }
                AppEntry(pkg, label)
            }
            .distinctBy { it.packageName }
            .toList()
    }
}
