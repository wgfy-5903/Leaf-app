package com.wgfuying.leaf.nativeapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        CrashGuard.install(this)
        super.onCreate(savedInstanceState)
        // 无 SplashScreen 主题、无 setTheme 切换、无 WebView 初始化：
        // 冷启动直接渲染暖米纸底主界面，彻底消除 Capacitor 时代的首启跳页。
        val store = LeafStore(this)
        @Suppress("DEPRECATION")
        val versionName = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "2.0.0"
        } catch (_: Exception) { "2.0.0" }
        setContent {
            LeafTheme {
                LeafApp(store = store, versionName = versionName)
            }
        }
    }
}
