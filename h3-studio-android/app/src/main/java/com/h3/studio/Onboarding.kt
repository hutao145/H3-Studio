package com.h3.studio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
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
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField

@Composable
fun Onboarding() {
    var address by remember { mutableStateOf(Store.server) }
    Box(Modifier.fillMaxSize()) {
        GlowBackground(Modifier.fillMaxSize())
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding().padding(horizontal = 28.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(0.9f))
            Text("H3 创作", fontSize = 44.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text("用手机驱动电脑上的 ComfyUI", fontSize = 16.sp, color = Color.White.copy(alpha = 0.8f), modifier = Modifier.padding(top = 10.dp))
            Spacer(Modifier.weight(1f))
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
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
