package net.forgetwolf.norecord

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import net.forgetwolf.norecord.config.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = (application as ChoiceApplication).settings
        setContent {
            val context = LocalContext.current
            val colors = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            MaterialTheme(colorScheme = colors) { SettingsScreen(repository) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScreen(repository: SettingsRepository) {
    val state by repository.state.collectAsStateWithLifecycle()
    var search by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, repository) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) repository.refresh()
        }
        owner.lifecycle.addObserver(observer)
        repository.refresh()
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text("NoRecord") }, actions = {
            TextButton(onClick = repository::refresh, enabled = !state.loading) { Text("刷新") }
        })
    }) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (state.connected) "模块已连接" else "模块未连接", style = MaterialTheme.typography.titleMedium)
                        Text(state.framework, style = MaterialTheme.typography.bodyMedium)
                        Text("全局：恢复录屏范围选择", style = MaterialTheme.typography.bodyMedium)
                        Text(if (state.uiScope)
                            "系统界面作用域已选中。首次启用后请重启设备；连接状态不代表 Hook 已验证生效。"
                            else "请在 LSPosed 中启用模块，勾选系统界面，随后重启设备。",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            state.error?.let { message -> item {
                Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            } }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("应用规则", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Medium)
                    Text("仅显示在 LSPosed 中选中的应用。新增作用域后请重启目标应用。",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item {
                OutlinedTextField(value = search, onValueChange = { search = it },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("搜索应用或包名") }, shape = RoundedCornerShape(24.dp))
            }
            if (state.loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            val visible = state.apps.filter { it.label.contains(search, true) || it.packageName.contains(search, true) }
            if (!state.loading && visible.isEmpty()) item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (search.isNotBlank()) "没有匹配的应用" else "还没有可配置的应用",
                            style = MaterialTheme.typography.titleMedium)
                        Text(if (state.connected) "在 LSPosed 的模块作用域中选择应用，返回后刷新。"
                            else "连接 LSPosed 后，这里会显示已选中的应用。",
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            items(visible, key = { it.packageName }) { app ->
                AppCard(app, state, expanded == app.packageName,
                    onExpand = { expanded = if (expanded == app.packageName) null else app.packageName },
                    onRule = { key, checked -> repository.setRule(app.packageName, key, checked) })
            }
            item {
                Text("投影与主动截图可独立限制；主动截图覆盖无障碍截图及无障碍系统截图动作，不影响录屏取帧或保存自身图片。亮度规则针对窗口亮度覆盖。修改后在下一次请求或窗口更新时生效；已有录屏请先结束。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp))
            }
        }
    }
}

@Composable
private fun AppCard(app: ScopedApp, state: SettingsState, expanded: Boolean,
                    onExpand: () -> Unit, onRule: (String, Boolean) -> Unit) {
    val projection = app.packageName in state.blockedProjection
    val screenshots = app.packageName in state.blockedScreenshots
    val brightness = app.packageName in state.systemBrightness
    Card(shape = RoundedCornerShape(20.dp)) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onExpand).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            app.icon?.let { Image(it.asImageBitmap(), contentDescription = null, modifier = Modifier.size(44.dp)) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(app.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(app.packageName, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (projection || screenshots || brightness) Text(listOfNotNull(if (projection) "禁止投影" else null,
                    if (screenshots) "禁止截图" else null,
                    if (brightness) "系统亮度" else null).joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            Text(if (expanded) "收起" else "设置", style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary)
        }
        if (expanded) {
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            RuleSwitch("禁止屏幕投影", "阻止此应用使用 MediaProjection 录屏或共享屏幕", projection, state.connected) {
                onRule(Rules.PROJECTION, it)
            }
            RuleSwitch("禁止主动截图", "阻止此应用的无障碍截图请求，保留录屏取帧", screenshots, state.connected) {
                onRule(Rules.SCREENSHOT, it)
            }
            RuleSwitch("亮度跟随系统", "取消此应用对窗口亮度的强制设置", brightness, state.connected) {
                onRule(Rules.BRIGHTNESS, it)
            }
        }
    }
}

@Composable
private fun RuleSwitch(title: String, description: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!checked) }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}
