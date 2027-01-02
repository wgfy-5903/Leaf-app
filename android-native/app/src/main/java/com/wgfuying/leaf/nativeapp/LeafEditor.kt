package com.wgfuying.leaf.nativeapp

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun LeafEditor(card: Card, store: LeafStore, onClose: () -> Unit, onSaved: () -> Unit) {
    var content by remember(card.id) { mutableStateOf(card.content) }
    var preview by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()

    fun insert(suffix: String, prefix: String = "") {
        content = content + prefix + suffix
    }

    Column(Modifier.fillMaxSize().background(LeafColors.Paper)) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Default.ArrowBack, "返回", tint = LeafColors.Ink) }
            Text(if (card.content.isEmpty()) "新建 MEMO" else "编辑 MEMO",
                fontSize = 16.sp, fontWeight = FontWeight.Bold, color = LeafColors.Ink,
                modifier = Modifier.weight(1f))
            TextButton(onClick = { preview = !preview }) {
                Text(if (preview) "编辑" else "预览", color = LeafColors.Cyan)
            }
            TextButton(onClick = {
                if (content.isBlank()) { onClose(); return@TextButton }
                scope.launch {
                    withContext(Dispatchers.IO) {
                        store.put(card.copy(content = content, tags = Card.extractTags(content),
                            updated = System.currentTimeMillis()))
                    }
                    onSaved()
                }
            }) { Text("保存", color = LeafColors.Cyan, fontWeight = FontWeight.Bold) }
        }
        HorizontalDivider(color = LeafColors.Line)
        // 格式工具条（与 Web Core 一致：标签 / 粗体 / 斜体 / 标题 / 列表 / 代码）
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            val tools = listOf("#" to { insert(" #标签") }, "B" to { insert("**粗体**") },
                "I" to { insert("*斜体*") }, "H" to { insert("\n## 标题\n") },
                "≡" to { insert("\n- 列表项") }, "MD" to { insert("\n```\n代码\n```\n") })
            tools.forEach { (label, action) ->
                Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = LeafColors.Ink,
                    modifier = Modifier.clickable { action() })
            }
        }
        HorizontalDivider(color = LeafColors.Line)
        if (preview) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp)) {
                MarkdownBody(Card(content = content).displayBody)
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp)) {
                BasicTextField(value = content, onValueChange = { content = it },
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 220.dp),
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 15.sp,
                        lineHeight = 24.sp, color = LeafColors.Ink),
                    decorationBox = { inner ->
                        if (content.isEmpty()) Text("写点什么……", fontSize = 15.sp, color = LeafColors.Muted)
                        inner()
                    })
                Spacer(Modifier.height(18.dp))
                HorizontalDivider(color = LeafColors.Line)
                Spacer(Modifier.height(12.dp))
                Text("实时预览", fontSize = 11.sp, color = LeafColors.Muted)
                Spacer(Modifier.height(8.dp))
                MarkdownBody(Card(content = content).displayBody)
            }
        }
    }
}
