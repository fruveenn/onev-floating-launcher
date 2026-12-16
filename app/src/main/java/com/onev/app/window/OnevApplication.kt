package com.onev.app.window

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.onev.app.window.core.EngineRepository
import com.onev.app.window.data.AppCatalog

class OnevApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        // The Rust engine is the source of business state; it must be ready
        // before any activity, service or broadcast receiver runs.
        EngineRepository.init(this)
        AppCatalog.init(this)
        registerCatalogObservers()
    }

    /**
     * Refreshes the installed-app catalog when packages or the system locale
     * change. These are system broadcasts with no payload consumed beyond the
     * package name, so the receiver is registered as exported; it only triggers
     * a PackageManager re-query.
     */
    private fun registerCatalogObservers() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val changedPackage = intent?.data?.schemeSpecificPart
                if (changedPackage != null && changedPackage == packageName) return
                AppCatalog.refresh()
            }
        }
        val packageFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(this, receiver, packageFilter, ContextCompat.RECEIVER_EXPORTED)
        ContextCompat.registerReceiver(
            this,
            receiver,
            IntentFilter(Intent.ACTION_LOCALE_CHANGED),
            ContextCompat.RECEIVER_EXPORTED,
        )
    }
}
