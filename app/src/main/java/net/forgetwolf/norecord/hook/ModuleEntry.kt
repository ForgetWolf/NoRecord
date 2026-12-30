package net.forgetwolf.norecord.hook

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.util.Log
import android.view.WindowManager
import net.forgetwolf.norecord.config.Rules
import net.forgetwolf.norecord.config.RuleSnapshot
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.*
import java.lang.reflect.Method
import java.util.concurrent.Executor

/** SystemUI restores capture choice; scoped app hooks implement opt-in restrictions. */
class ModuleEntry : XposedModule() {
    private val installed = mutableSetOf<String>()
    private var preferences: SharedPreferences? = null
    @Volatile private var projectionBlocked = false
    @Volatile private var screenshotBlocked = false
    @Volatile private var followBrightness = false
    // SharedPreferences listeners are weakly held: retain ours for this process's lifetime.
    private var listener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    override fun onPackageReady(param: PackageReadyParam) {
        if (!param.isFirstPackage || !installed.add(param.packageName)) return
        when (param.packageName) {
            "com.android.systemui" -> installProjectionChoice()
            "android", "net.forgetwolf.norecord" -> Unit
            else -> installAppRules(param.packageName, param.classLoader)
        }
    }

    private fun report(id: String, error: Throwable? = null) {
        if (error == null) log(Log.INFO, "NoRecord", id)
        else log(Log.WARN, "NoRecord", "$id unavailable; sdk=${android.os.Build.VERSION.SDK_INT}", error)
    }

    private fun install(id: String, block: () -> Unit) {
        try { block(); report("$id installed; device verification pending") }
        catch (e: Exception) { report(id, e) }
        catch (e: LinkageError) { report(id, e) }
    }

    private fun intercept(method: Method, action: (XposedInterface.Chain) -> Any?) {
        method.isAccessible = true
        hook(method).intercept { chain -> action(chain) }
    }

    private fun methods(loader: ClassLoader, name: String, predicate: (Method) -> Boolean): List<Method> =
        Class.forName(name, false, loader).declaredMethods.filter(predicate).also {
            check(it.isNotEmpty()) { "No compatible method: $name" }
        }

    private fun installProjectionChoice() {
        install("projection.user-choice") {
            // SystemUI reads this value to choose the authorization dialog's capture options.
            val method = MediaProjectionConfig::class.java.getDeclaredMethod("getRegionToCapture")
            val userChoice = method.invoke(MediaProjectionConfig.createConfigForUserChoice())
            intercept(method) { userChoice }
        }
        // Newer Android releases use a projection-source bitmask instead of only the region.
        // Derive it from the platform's user-choice factory rather than hard-coding flag values.
        if (MediaProjectionConfig::class.java.declaredMethods.any { it.name == "getProjectionSources" }) {
            install("projection.user-choice-sources") {
                val method = MediaProjectionConfig::class.java.getDeclaredMethod("getProjectionSources")
                val sources = method.invoke(MediaProjectionConfig.createConfigForUserChoice())
                val displayOnly = method.invoke(MediaProjectionConfig.createConfigForDefaultDisplay())
                intercept(method) { chain ->
                    val requested = chain.proceed()
                    if (requested == displayOnly) sources else requested
                }
            }
        }
    }

    private fun installAppRules(packageName: String, loader: ClassLoader) {
        install("rules.preferences") {
            val prefs = getRemotePreferences(Rules.GROUP)
            fun reload() {
                val rules = RuleSnapshot.decode(prefs.all)
                projectionBlocked = packageName in rules.blockedProjection
                screenshotBlocked = packageName in rules.blockedScreenshots
                followBrightness = packageName in rules.systemBrightness
            }
            preferences = prefs
            reload()
            listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> reload() }
            prefs.registerOnSharedPreferenceChangeListener(listener!!)
        }
        install("app.projection") {
            MediaProjectionManager::class.java.declaredMethods.filter {
                it.name == "createScreenCaptureIntent"
            }.also { check(it.isNotEmpty()) }.forEach { method -> intercept(method) { chain ->
                if (projectionBlocked) Intent().setComponent(ComponentName(
                    "net.forgetwolf.norecord", "net.forgetwolf.norecord.CaptureBlockedActivity"))
                else chain.proceed()
            } }
        }
        install("app.projection-token") {
            // Also reject cached consent intents used to obtain a new projection instance.
            MediaProjectionManager::class.java.declaredMethods.filter {
                it.name == "getMediaProjection"
            }.forEach { method -> intercept(method) { chain ->
                if (projectionBlocked) null else chain.proceed()
            } }
        }
        install("app.accessibility-screenshot") {
            AccessibilityService::class.java.declaredMethods.filter {
                it.name == "takeScreenshot" || it.name == "takeScreenshotOfWindow"
            }.also { check(it.isNotEmpty()) }.forEach { method -> intercept(method) { chain ->
                if (!screenshotBlocked) chain.proceed() else {
                    val executor = chain.args.filterIsInstance<Executor>().firstOrNull()
                    val callback = chain.args.filterIsInstance<AccessibilityService.TakeScreenshotCallback>().firstOrNull()
                    if (executor != null && callback != null) executor.execute {
                        callback.onFailure(AccessibilityService.ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS)
                    }
                    null
                }
            } }
        }
        install("app.accessibility-screenshot-action") {
            val method = AccessibilityService::class.java.getDeclaredMethod("performGlobalAction", Int::class.javaPrimitiveType)
            intercept(method) { chain ->
                if (screenshotBlocked && chain.args[0] == AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT) false
                else chain.proceed()
            }
        }
        install("app.projection-display") {
            // A previously obtained MediaProjection must not start a new virtual display either.
            MediaProjection::class.java.declaredMethods.filter {
                it.name == "createVirtualDisplay"
            }.also { check(it.isNotEmpty()) }.forEach { method -> intercept(method) { chain ->
                if (projectionBlocked) null else chain.proceed()
            } }
        }
        install("app.window-brightness") {
            methods(loader, "android.view.WindowManagerGlobal") {
                (it.name == "addView" || it.name == "updateViewLayout") &&
                    it.parameterTypes.any { type -> type == android.view.ViewGroup.LayoutParams::class.java }
            }.forEach { method -> intercept(method) { chain ->
                if (!followBrightness) chain.proceed() else {
                    val args = chain.args.toTypedArray()
                    args.forEachIndexed { index, value ->
                        if (value is WindowManager.LayoutParams) {
                            args[index] = WindowManager.LayoutParams().apply {
                                copyFrom(value)
                                screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                                buttonBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                            }
                        }
                    }
                    chain.proceed(args)
                }
            } }
        }
    }
}
