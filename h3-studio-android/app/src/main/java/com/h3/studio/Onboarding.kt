package com.h3.studio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Computer
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun Onboarding() {
    var address by remember { mutableStateOf(Store.server) }
    val servers = Store.discoveredServers
    val scanning = Store.scanningLan
    val scanError = Store.lanScanError
    Box(Modifier.fillMaxSize()) {
        GlowBackground(Modifier.fillMaxSize())
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding().padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(0.55f))
            Text("H3 创作", fontSize = 44.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text("用手机驱动电脑上的 ComfyUI", fontSize = 16.sp, color = Color.White.copy(alpha = 0.8f), modifier = Modifier.padding(top = 10.dp))
            Spacer(Modifier.weight(0.45f))
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Panel(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(0.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (scanning) "正在搜索局域网设备…" else "局域网设备",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        if (scanning) {
                            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                                InfiniteProgressIndicator(size = 18.dp)
                            }
                        } else {
                            IconButton(
                                onClick = { Store.scanLanDevices(promptOnSwitch = false) },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    MiuixIcons.Symbol.Refresh.toImageVector(),
                                    contentDescription = "重新搜索局域网设备",
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                    when {
                        servers.isNotEmpty() -> {
                            Column(Modifier.fillMaxWidth().heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
                                servers.forEach { target ->
                                    val selected = address.trim().trimEnd('/') == target.address
                                    BasicComponent(
                                        title = target.displayTitle,
                                        summary = target.displaySummary,
                                        startAction = { PreferenceIcon(MiuixIcons.Symbol.Computer.toImageVector()) },
                                        endActions = {
                                            if (selected) {
                                                Text(
                                                    text = "已选",
                                                    style = MiuixTheme.textStyles.footnote1,
                                                    color = MiuixTheme.colorScheme.primary,
                                                )
                                            }
                                        },
                                        onClick = { address = target.address },
                                    )
                                }
                            }
                        }
                        scanning -> {
                            BasicComponent(
                                title = "正在扫描当前 Wi-Fi 网段",
                                summary = "搜到后点选即可自动填入地址，也可直接手动输入",
                            )
                        }
                        scanError != null -> {
                            BasicComponent(
                                title = "无法搜索局域网",
                                summary = scanError,
                                onClick = { Store.scanLanDevices(promptOnSwitch = false) },
                            )
                        }
                        else -> {
                            BasicComponent(
                                title = "未发现局域网中的 ComfyUI",
                                summary = "确认电脑已开启局域网监听，或在下方手动填写地址",
                                onClick = { Store.scanLanDevices(promptOnSwitch = false) },
                            )
                        }
                    }
                }
                TextField(value = address, onValueChange = { address = it }, label = "ComfyUI 地址", singleLine = true, modifier = Modifier.fillMaxWidth())
                Store.connectionError?.let { Text(it, color = Color.White, fontSize = 14.sp) }
                Button(
                    onClick = { Store.finishOnboarding(address) },
                    colors = ButtonDefaults.buttonColorsPrimary(),
                    minHeight = 52.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("开始使用", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium) }
            }
        }
    }
}
