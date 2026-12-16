package com.onev.app.window.i18n

import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

/**
 * Applies the language selected inside OneV (owned and persisted by the Rust
 * engine config) to Android string resources. The default `values/` resources
 * are Indonesian, so a fresh install always starts in Indonesian even when the
 * system locale is English; `values-en/` supplies English when selected.
 */
object LocaleManager {

    const val INDONESIAN = "id"
    const val ENGLISH = "en"

    fun normalize(language: String?): String = if (language == ENGLISH) ENGLISH else INDONESIAN

    fun localeFor(language: String?): Locale =
        if (normalize(language) == ENGLISH) Locale.ENGLISH else Locale("id", "ID")

    /** Plain configuration context, used where only a `Resources` holder is needed. */
    fun localizedContext(context: Context, language: String?): Context {
        val locale = localeFor(language)
        val configuration = Configuration(context.resources.configuration)
        configuration.setLocale(locale)
        configuration.setLayoutDirection(locale)
        return context.createConfigurationContext(configuration)
    }

    /**
     * Localized context that keeps the original context in its `baseContext`
     * chain. This matters because `rememberLauncherForActivityResult` resolves
     * `LocalActivityResultRegistryOwner` by walking `ContextWrapper.getBaseContext()`
     * from `LocalContext` until it finds the activity. Replacing `LocalContext`
     * with a bare `createConfigurationContext(...)` instance broke that walk and
     * made opening Permissions & compatibility crash immediately with
     * `IllegalStateException: No ActivityResultRegistryOwner was provided`.
     */
    fun localizedWrapper(context: Context, language: String?): Context =
        LocalizedContextWrapper(context, language)

    fun localizedString(context: Context, language: String?, resId: Int, vararg args: Any): String {
        val localized = localizedContext(context, language)
        return if (args.isEmpty()) localized.getString(resId) else localized.getString(resId, *args)
    }
}

/**
 * `ContextWrapper` whose base is the original (activity/service) context, so
 * platform features that traverse the wrapper chain still find the activity,
 * while every resource/string lookup resolves in the selected language.
 */
private class LocalizedContextWrapper(base: Context, language: String?) : ContextWrapper(base) {
    private val localized: Context = LocaleManager.localizedContext(base, language)

    // Context.getString/getText are final and delegate to getResources(), so
    // overriding getResources() localizes every string lookup on this context.
    override fun getResources(): Resources = localized.resources

    override fun getAssets(): AssetManager = localized.assets
}

/**
 * Provides a context whose resources resolve in [language] to the composable
 * tree. Changing the language in Settings updates the Rust snapshot, which
 * swaps this context and recomposes every `stringResource` immediately without
 * reinstalling or restarting the app. The provider is a [ContextWrapper] over
 * the original context so `ActivityResultRegistryOwner` lookup keeps working.
 */
@Composable
fun ProvideLocalizedContext(language: String?, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val normalized = LocaleManager.normalize(language)
    val localized = remember(context, normalized) {
        LocaleManager.localizedWrapper(context, normalized)
    }
    CompositionLocalProvider(LocalContext provides localized, content = content)
}
