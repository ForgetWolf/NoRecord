package net.forgetwolf.norecord.config

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.core.graphics.drawable.toBitmap
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.Collator

data class ScopedApp(val packageName: String, val label: String, val icon: Bitmap?)
data class SettingsState(
    val connected: Boolean = false,
    val loading: Boolean = true,
    val framework: String = "等待 LSPosed 连接",
    val uiScope: Boolean = false,
    val apps: List<ScopedApp> = emptyList(),
    val blockedProjection: Set<String> = emptySet(),
    val blockedScreenshots: Set<String> = emptySet(),
    val systemBrightness: Set<String> = emptySet(),
    val error: String? = null,
)

class SettingsRepository(private val context: Context) : XposedServiceHelper.OnServiceListener {
    private val jobs = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val local = context.createDeviceProtectedStorageContext()
        .getSharedPreferences(Rules.GROUP, Context.MODE_PRIVATE)
    private var service: XposedService? = null
    private val initial = RuleSnapshot.decode(local.all)
    private val mutable = MutableStateFlow(SettingsState(
        blockedProjection = initial.blockedProjection,
        blockedScreenshots = initial.blockedScreenshots,
        systemBrightness = Rules.packages(local.all, Rules.BRIGHTNESS),
    ))
    val state = mutable.asStateFlow()

    fun start() = XposedServiceHelper.registerListener(this)
    fun refresh() { jobs.launch { lock.withLock { refreshLocked() } } }

    override fun onServiceBind(service: XposedService) {
        jobs.launch { lock.withLock {
            this@SettingsRepository.service = service
            refreshLocked()
        } }
    }

    override fun onServiceDied(service: XposedService) {
        jobs.launch { lock.withLock {
            if (this@SettingsRepository.service === service) {
                this@SettingsRepository.service = null
                mutable.value = mutable.value.copy(connected = false, loading = false,
                    apps = emptyList(), uiScope = false,
                    framework = "LSPosed 连接已断开")
            }
        } }
    }

    private fun refreshLocked() {
        val current = service ?: run {
            mutable.value = mutable.value.copy(loading = false)
            return
        }
        mutable.value = mutable.value.copy(loading = true)
        try {
            val selected = current.scope.toSet()
            val apps = selected.asSequence()
                .filter { it !in setOf("android", "system", "com.android.systemui", context.packageName) }
                .mapNotNull { name ->
                    try {
                        val info = context.packageManager.getApplicationInfo(name, PackageManager.ApplicationInfoFlags.of(0))
                        ScopedApp(name, info.loadLabel(context.packageManager).toString(),
                            runCatching { info.loadIcon(context.packageManager).toBitmap(96, 96) }.getOrNull())
                    } catch (_: PackageManager.NameNotFoundException) { null }
                }.toList().sortedWith { a, b -> Collator.getInstance().compare(a.label, b.label) }
            // Only selected packages are published. Removing a package from scope revokes its rules.
            publish(current, selected)
            mutable.value = mutable.value.copy(connected = true, loading = false,
                framework = "${current.frameworkName} · API ${current.apiVersion}",
                uiScope = "com.android.systemui" in selected, apps = apps, error = null)
        } catch (e: Exception) {
            mutable.value = mutable.value.copy(loading = false, connected = false, apps = emptyList(),
                uiScope = false, error = "无法读取作用域或同步配置：${e.javaClass.simpleName}")
        }
    }

    fun setRule(packageName: String, key: String, enabled: Boolean) {
        require(key in setOf(Rules.PROJECTION, Rules.SCREENSHOT, Rules.BRIGHTNESS))
        jobs.launch { lock.withLock {
            if (!mutable.value.connected || mutable.value.apps.none { it.packageName == packageName }) return@withLock
            val state = mutable.value
            val next = RuleSnapshot(state.blockedProjection, state.blockedScreenshots, state.systemBrightness)
                .withRule(packageName, key, enabled)
            if (!local.edit().putStringSet(Rules.PROJECTION, next.blockedProjection)
                    .putStringSet(Rules.SCREENSHOT, next.blockedScreenshots)
                    .putStringSet(Rules.BRIGHTNESS, next.systemBrightness)
                    .remove(Rules.LEGACY_CAPTURE).commit()) {
                mutable.value = mutable.value.copy(error = "配置保存失败，请重试")
                return@withLock
            }
            mutable.value = mutable.value.copy(blockedProjection = next.blockedProjection,
                blockedScreenshots = next.blockedScreenshots, systemBrightness = next.systemBrightness)
            try {
                val current = checkNotNull(service)
                publish(current, current.scope.toSet())
                mutable.value = mutable.value.copy(error = null)
            } catch (_: Exception) {
                mutable.value = mutable.value.copy(error = "已保存到本地，尚未同步；请连接 LSPosed 后刷新")
            }
        } }
    }

    private fun publish(current: XposedService, selected: Set<String>) {
        val rules = RuleSnapshot(mutable.value.blockedProjection, mutable.value.blockedScreenshots, mutable.value.systemBrightness).forScope(selected)
        check(current.getRemotePreferences(Rules.GROUP).edit()
            .putStringSet(Rules.PROJECTION, rules.blockedProjection)
            .putStringSet(Rules.SCREENSHOT, rules.blockedScreenshots)
            .remove(Rules.LEGACY_CAPTURE)
            .putStringSet(Rules.BRIGHTNESS, rules.systemBrightness)
            .commit()) { "Remote commit failed" }
    }
}
