package com.wgfuying.leaf.nativeapp

import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LeafSettings(
    store: LeafStore, versionName: String, onClose: () -> Unit,
    onImported: (Int) -> Unit, onToast: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var ioExpanded by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf("") }

    var pendingImport by remember { mutableStateOf<Uri?>(null) }
    val pickImport = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) pendingImport = uri
    }
    LaunchedEffect(pendingImport) {
        val uri = pendingImport ?: return@LaunchedEffect
        pendingImport = null
        status = "正在导入…"
        val result = withContext(Dispatchers.IO) {
            try {
                val name = context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && c.moveToFirst()) c.getString(idx) else ""
                } ?: ""
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: byteArrayOf()
                val text = String(bytes, Charsets.UTF_8)
                val cards = when {
                    name.lowercase().endsWith(".json") -> ImportExport.parseJson(text)
                    name.lowercase().endsWith(".csv") -> ImportExport.parseCsv(text)
                    name.lowercase().endsWith(".enex") -> ImportExport.parseEnex(text)
                    name.lowercase().endsWith(".zip") -> ImportExport.parseZip(bytes)
                    else -> ImportExport.parseMarkdown(text)
                }
                cards.forEach { store.put(it) }
                cards.size
            } catch (e: Exception) { -1 }
        }
        status = if (result >= 0) "已导入 $result 条 MEMO" else "导入失败，请检查文件格式"
        onImported(result.coerceAtLeast(0))
    }

    var pendingExport by remember { mutableStateOf<Pair<String, String>?>(null) } // (kind, mime)
    val createExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val p = pendingExport ?: return@rememberLauncherForActivityResult
        pendingExport = null
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    val cards = store.all()
                    val data = when (p.first) {
                        "json" -> ImportExport.cardsToJson(cards).toByteArray()
                        "md" -> ImportExport.cardsToMarkdown(cards).toByteArray()
                        "csv" -> ImportExport.cardsToCsv(cards).toByteArray()
                        "zip" -> ImportExport.cardsToZip(cards)
                        "pdf" -> {
                            val f = File(context.cacheDir, "leaf-export.pdf")
                            ImportExport.cardsToPdf(context, cards, f)
                            f.readBytes()
                        }
                        else -> byteArrayOf()
                    }
                    context.contentResolver.openOutputStream(uri)?.use { it.write(data) }
                    true
                } catch (_: Exception) { false }
            }
            status = if (ok) "已导出 ${p.first.uppercase()}" else "导出失败"
        }
    }

    fun doExport(kind: String) {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.getDefault()).format(Date())
        pendingExport = kind to "*/*"
        createExport.launch("leaf-$stamp.$kind")
    }

    fun doUpdate() {
        status = "正在检查更新…"
        scope.launch {
            val r = LeafUpdater.check(context, versionName)
            status = r.fold(
                onSuccess = { info ->
                    if (info == null) "已是最新 Mobile $versionName"
                    else {
                        if (info.apkUrl != null) LeafUpdater.downloadAndInstall(context, info.apkUrl)
                        "发现 Mobile ${info.mobile}，已开始下载"
                    }
                },
                onFailure = { "检查更新失败：${it.message ?: "网络异常"}" }
            )
        }
    }

    Column(Modifier.fillMaxSize().background(LeafColors.Paper)) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Default.ArrowBack, "返回", tint = LeafColors.Ink) }
            Text("设置", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = LeafColors.Ink)
        }
        HorizontalDivider(color = LeafColors.Line)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            // 导入或导出统一入口
            Row(Modifier.fillMaxWidth().clickable { ioExpanded = !ioExpanded }.padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("导入或导出", fontSize = 15.sp, color = LeafColors.Ink, modifier = Modifier.weight(1f))
                Text(if (ioExpanded) "▾" else "▸", color = LeafColors.Muted)
            }
            if (ioExpanded) {
                SectionTitle("导入")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("JSON", "MD", "CSV", "ZIP", "ENEX").forEach { ext ->
                        AssistChip(onClick = { pickImport.launch("*/*") },
                            label = { Text(ext, fontSize = 12.sp) })
                    }
                }
                Spacer(Modifier.height(14.dp))
                SectionTitle("导出")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("json" to "JSON", "md" to "MD", "csv" to "CSV", "zip" to "ZIP", "pdf" to "PDF").forEach { (kind, label) ->
                        AssistChip(onClick = { doExport(kind) },
                            label = { Text(label, fontSize = 12.sp) })
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = LeafColors.Line)
            SettingsRow("从旧版迁移笔记") {
                scope.launch {
                    status = "正在扫描旧版笔记…"
                    val n = withContext(Dispatchers.IO) { store.migrateLegacyIndexedDb(context) }
                    status = "已迁移 $n 条旧版笔记"
                    onImported(n)
                }
            }
            SettingsRow("清除崩溃标记") { CrashGuard.clear(context); status = "已清除" }
            SettingsRow("检查更新 Mobile") { doUpdate() }
            SettingsRow("导出崩溃日志") {
                val text = CrashGuard.read(context)
                if (text.isBlank()) { onToast("暂无崩溃日志"); return@SettingsRow }
                val f = File(context.cacheDir, "leaf-crash.log")
                f.writeText(text)
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(share, "发送崩溃日志"))
            }
            SettingsRow("关于 Leaf.") { onToast("Leaf. · 一叶落地，一念生根。无 AI · 零付费 · 离线 · 5903") }
            Spacer(Modifier.height(16.dp))
            if (status.isNotEmpty()) Text(status, fontSize = 12.sp, color = LeafColors.Cyan)
            Spacer(Modifier.height(8.dp))
            Text("Leaf. Version 2.0.0", fontSize = 11.sp, color = LeafColors.Muted)
            Text("应用版本 $versionName", fontSize = 11.sp, color = LeafColors.Muted)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = LeafColors.Cyan)
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun SettingsRow(label: String, onClick: () -> Unit) {
    Text(label, fontSize = 15.sp, color = LeafColors.Ink,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 13.dp))
}
