package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.MonitorConfig
import com.example.ui.components.ConsoleCard
import com.example.ui.components.MetricCell
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CyanOnPrimary
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HealthyGreen
import com.example.ui.theme.HealthyGreenBg
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.RecordingRed
import com.example.ui.theme.RecordingRedBg
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningOrange
import com.example.ui.theme.WarningOrangeBg
import com.example.ui.viewmodel.MonitorUiState

@Composable
fun ServerScreen(
    uiState: MonitorUiState,
    onUpdateConfig: ((MonitorConfig) -> MonitorConfig) -> Unit,
    onSavePassword: (String) -> Unit,
    onClearPassword: () -> Unit,
    onClearServerLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cfg = uiState.config
    val srv = uiState.serverRuntime
    var portInput by remember(cfg.serverPort) { mutableStateOf(cfg.serverPort.toString()) }
    var passwordInput by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.server_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.server_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
            StatusPill(
                label = when {
                    srv.isRunning -> "运行中 :${srv.boundPort}"
                    srv.lastError != null -> "监听异常"
                    else -> "已关闭"
                },
                dotColor = when {
                    srv.isRunning -> HealthyGreen
                    srv.lastError != null -> RecordingRed
                    else -> TextMuted
                },
                backgroundColor = when {
                    srv.isRunning -> HealthyGreenBg
                    srv.lastError != null -> RecordingRedBg
                    else -> SurfaceElevated
                }
            )
        }

        // Embedded HTTP Server Master Control & Live Metrics
        ConsoleCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Dns, contentDescription = null, tint = CyanPrimary, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text("内置轻量 HTTP 服务端开关", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(
                            text = if (srv.isRunning)
                                "已监听 0.0.0.0:${srv.boundPort} · 支持 HTTP 206 分段回放与按需实时流"
                            else
                                "关闭时不占用任何网络端口与系统电量",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
                Switch(
                    checked = cfg.serverEnabled,
                    onCheckedChange = { enabled -> onUpdateConfig { it.copy(serverEnabled = enabled) } },
                    modifier = Modifier.testTag("switch_server_enabled"),
                    colors = SwitchDefaults.colors(checkedTrackColor = CyanPrimary)
                )
            }

            if (srv.lastError != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = srv.lastError,
                    style = MaterialTheme.typography.bodySmall,
                    color = RecordingRed
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricCell(
                    label = "监听端口",
                    value = if (srv.isRunning) ":${srv.boundPort}" else "未监听",
                    accentColor = if (srv.isRunning) HealthyGreen else TextMuted,
                    modifier = Modifier.weight(1f)
                )
                MetricCell(
                    label = "活跃连接",
                    value = "${srv.activeConnections}",
                    accentColor = CyanPrimary,
                    modifier = Modifier.weight(1f)
                )
                MetricCell(
                    label = "实时画面观看",
                    value = "${srv.liveViewers}",
                    accentColor = if (srv.liveViewers > 0) AmberSecondary else TextSecondary,
                    subtext = if (srv.liveViewers > 0) "抽帧通道活跃" else "零功耗待命",
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = portInput,
                    onValueChange = { raw -> portInput = raw.filter { it.isDigit() }.take(5) },
                    label = { Text("监听端口 (1024-65535)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("input_server_port")
                )
                Button(
                    onClick = {
                        val parsed = portInput.toIntOrNull()
                        if (parsed != null && parsed in 1024..65535) {
                            onUpdateConfig { it.copy(serverPort = parsed) }
                            Toast.makeText(context, "已应用端口 $parsed", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "请输入 1024–65535 之间的端口", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier
                        .height(52.dp)
                        .testTag("btn_save_server_port"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanPrimary,
                        contentColor = CyanOnPrimary
                    )
                ) {
                    Text("应用端口")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("允许远程实时画面（按需低帧推流）", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    Text(
                        text = "仅当浏览器主动连接实时页时唤醒低帧抽帧，断开即停以保低功耗。",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                Switch(
                    checked = cfg.allowRemoteLivePreview,
                    onCheckedChange = { allow -> onUpdateConfig { it.copy(allowRemoteLivePreview = allow) } },
                    modifier = Modifier.testTag("switch_remote_live"),
                    colors = SwitchDefaults.colors(checkedTrackColor = CyanPrimary)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text("本机局域网 Web 控制台地址", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
            Spacer(modifier = Modifier.height(6.dp))
            val addresses = uiState.telemetry.lanAddresses
            if (addresses.isEmpty()) {
                Text("未检测到活动 Wi-Fi / 局域网 IPv4 地址", style = MaterialTheme.typography.bodySmall, color = TextMuted)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    addresses.forEach { ip ->
                        val url = "http://$ip:${cfg.serverPort}"
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = SurfaceElevated,
                            border = BorderStroke(1.dp, HairlineBorder)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = url,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = MonoFontFamily,
                                    color = CyanPrimary
                                )
                                IconButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("QuietGuard URL", url))
                                        Toast.makeText(context, "已复制 $url", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = "复制地址", tint = TextSecondary)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Password Auth Card
        ConsoleCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Lock, contentDescription = null, tint = CyanPrimary, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("远程访问密码保护", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                }
                StatusPill(
                    label = if (cfg.hasServerPassword) "已启用密码鉴权" else "未设置密码",
                    dotColor = if (cfg.hasServerPassword) HealthyGreen else WarningOrange,
                    backgroundColor = if (cfg.hasServerPassword) HealthyGreenBg else WarningOrangeBg
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "密码仅在本地加盐慢哈希保存（PBKDF2），支持防暴力破解限流；修改密码后所有已登录浏览器会话自动失效。内网穿透访问时强烈建议开启。",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = passwordInput,
                onValueChange = { passwordInput = it },
                label = { Text(if (cfg.hasServerPassword) "输入新密码覆盖旧密码" else "设置远程访问密码") },
                singleLine = true,
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = "切换密码可见性"
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("input_server_password")
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        if (passwordInput.trim().length < 4) {
                            Toast.makeText(context, "密码请至少输入 4 位字符", Toast.LENGTH_SHORT).show()
                        } else {
                            onSavePassword(passwordInput)
                            passwordInput = ""
                            Toast.makeText(context, "访问密码已加密保存", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("btn_save_server_password"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanPrimary,
                        contentColor = CyanOnPrimary
                    )
                ) {
                    Text(stringResource(R.string.server_password_save))
                }
                if (cfg.hasServerPassword) {
                    OutlinedButton(
                        onClick = {
                            onClearPassword()
                            Toast.makeText(context, "已清除访问密码", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("btn_clear_server_password"),
                        border = BorderStroke(1.dp, HairlineBorder)
                    ) {
                        Text(stringResource(R.string.server_password_clear))
                    }
                }
            }
        }

        // Live Access Log Card
        ConsoleCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.ReceiptLong, contentDescription = null, tint = CyanPrimary, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("最近远程访问日志", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                }
                if (srv.recentLogs.isNotEmpty()) {
                    TextButton(
                        onClick = onClearServerLogs,
                        modifier = Modifier.testTag("btn_clear_server_logs")
                    ) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("清空")
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            if (srv.recentLogs.isEmpty()) {
                Text(
                    text = "暂无访问记录。开启服务端后，通过局域网或内网穿透打开控制台的请求将实时显示于此。",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    srv.recentLogs.take(15).forEach { log ->
                        val statusColor = when {
                            log.statusCode in 200..299 -> HealthyGreen
                            log.statusCode == 401 || log.statusCode == 403 || log.statusCode == 429 -> RecordingRed
                            else -> WarningOrange
                        }
                        Surface(
                            shape = MaterialTheme.shapes.extraSmall,
                            color = SurfaceElevated
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${log.timestamp}  ${log.remoteIp}  ${log.method} ${log.path}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = MonoFontFamily,
                                    color = TextSecondary,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${log.statusCode}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = MonoFontFamily,
                                    color = statusColor
                                )
                            }
                        }
                    }
                }
            }
        }

        // Reverse Proxy & Tunnel Readiness Card
        ConsoleCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Public, contentDescription = null, tint = CyanPrimary, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("内网穿透与反向代理接入说明", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "• 所有 Web 控制台静态资源与 API 均采用纯相对路径（./api/...），无需修改硬编码域名。\n" +
                    "• 转发目标地址：127.0.0.1:${cfg.serverPort}（或平板局域网 IP:${cfg.serverPort}）。\n" +
                    "• 兼容 frp / Cloudflare Tunnel / Tailscale / ZeroTier / Nginx 反向代理，完整支持 HTTP Range 206 拖动回放。",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }

        // ColorOS 13 Stability Checklist Card
        ConsoleCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Shield, contentDescription = null, tint = HealthyGreen, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("ColorOS 13 长期稳定性配置向导", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "1. 耗电管理：设置为「不优化 / 允许完全后台行为」。\n" +
                    "2. 应用管理：允许「自启动」与「关联启动」，避免夜间内存回收后不恢复。\n" +
                    "3. 多任务加锁：在最近任务界面将「BlackBox」卡片下拉锁定。\n" +
                    "4. 充电温度：建议使用 5V/1A 或 5V/2A 慢充头长期供电，避免快充导致电池发热。",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { openBatteryOptimizationSettings(context) },
                    modifier = Modifier.height(48.dp),
                    border = BorderStroke(1.dp, HairlineBorder)
                ) {
                    Text(stringResource(R.string.console_open_battery_opt))
                }
                OutlinedButton(
                    onClick = { openAppInfoSettings(context) },
                    modifier = Modifier.height(48.dp),
                    border = BorderStroke(1.dp, HairlineBorder)
                ) {
                    Text(stringResource(R.string.console_open_app_info))
                }
            }
        }
    }
}
