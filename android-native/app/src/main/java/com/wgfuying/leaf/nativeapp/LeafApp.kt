package com.wgfuying.leaf.nativeapp

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val dateFmt = SimpleDateFormat("yyyy·MM·dd  HH:mm", Locale.getDefault())

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LeafApp(store: LeafStore, versionName: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cards by remember { mutableStateOf(emptyList<Card>()) }
    var drawerOpen by remember { mutableStateOf(false) }
    var view by remember { mutableStateOf("all") } // all / daily / trash / tag:xxx
    var query by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Card?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var toast by remember { mutableStateOf<String?>(null) }

    fun refresh() { scope.launch { cards = withContext(Dispatchers.IO) { store.all() } } }

    LaunchedEffect(Unit) {
        val n = withContext(Dispatchers.IO) { store.migrateLegacyIndexedDb(context) }
        refresh()
        if (n > 0) toast = "已从旧版迁移 $n 条笔记"
    }
    LaunchedEffect(toast) {
        if (toast != null) { Toast.makeText(context, toast, Toast.LENGTH_LONG).show(); toast = null }
    }

    val allTags = remember(cards) { cards.filter { !it.deleted }.flatMap { it.tags }.distinct() }
    val visible = remember(cards, view, query) {
        cards.filter { c ->
            val byView = when {
                view == "trash" -> c.deleted
                view == "daily" -> !c.deleted && isToday(c.created)
                view.startsWith("tag:") -> !c.deleted && c.tags.contains(view.removePrefix("tag:"))
                else -> !c.deleted
            }
            val byQuery = query.isBlank() || c.content.contains(query, true) || c.tags.any { it.contains(query, true) }
            byView && byQuery
        }.sortedWith(compareByDescending<Card> { it.pinned }.thenByDescending { it.updated })
    }

    Box(Modifier.fillMaxSize().background(LeafColors.Paper)) {
        Column(Modifier.fillMaxSize()) {
            // AppBar 56dp（MD2 移动规范）
            Row(
                Modifier.fillMaxWidth().height(56.dp).background(LeafColors.Paper)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { drawerOpen = true }) {
                    Icon(Icons.Default.Menu, "侧栏", tint = LeafColors.Ink)
                }
                Text("Leaf.", fontSize = 18.sp, fontWeight = FontWeight.Bold,
                    color = LeafColors.Ink, modifier = Modifier.weight(1f))
                if (searchOpen) {
                    BasicTextField(value = query, onValueChange = { query = it },
                        singleLine = true, modifier = Modifier.weight(2f).padding(horizontal = 8.dp),
                        decorationBox = { inner ->
                            Box(Modifier.fillMaxWidth(), Alignment.CenterStart) {
                                if (query.isEmpty()) Text("搜索 MEMO 和 #标签", color = LeafColors.Muted, fontSize = 13.sp)
                                inner()
                            }
                        })
                    IconButton(onClick = { searchOpen = false; query = "" }) {
                        Icon(Icons.Default.Close, "关闭搜索", tint = LeafColors.Ink)
                    }
                } else {
                    IconButton(onClick = { searchOpen = true }) {
                        Icon(Icons.Default.Search, "搜索", tint = LeafColors.Ink)
                    }
                }
            }
            HorizontalDivider(color = LeafColors.Line)

            Box(Modifier.weight(1f)) {
                if (visible.isEmpty()) {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("纸尚空着，写点什么吧", color = LeafColors.Muted, fontSize = 14.sp)
                    }
                } else {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(visible, key = { it.id }) { card ->
                            CardItem(card,
                                onEdit = { editing = card },
                                onPin = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) { store.put(card.copy(pinned = !card.pinned, updated = System.currentTimeMillis())) }
                                        refresh()
                                    }
                                },
                                onDelete = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            if (card.deleted) store.deletePermanently(card.id)
                                            else store.put(card.copy(deleted = true, updated = System.currentTimeMillis()))
                                        }
                                        refresh()
                                    }
                                },
                                onRestore = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) { store.put(card.copy(deleted = false, updated = System.currentTimeMillis())) }
                                        refresh()
                                    }
                                },
                                onTag = { tag -> view = "tag:$tag"; drawerOpen = false })
                        }
                    }
                }
                // FAB 56dp 底部居中（MD2 移动规范）
                FloatingActionButton(
                    onClick = { editing = Card(content = "") },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp),
                    containerColor = LeafColors.Cyan, contentColor = Color.White,
                    shape = CircleShape
                ) { Icon(Icons.Default.Add, "新建 MEMO", modifier = Modifier.size(28.dp)) }
            }
        }

        // 遮罩
        if (drawerOpen) {
            Box(Modifier.fillMaxSize().background(Color(0x55000000)).clickable { drawerOpen = false })
        }
        // Modal Drawer 320dp
        val drawerWidth by animateDpAsState(if (drawerOpen) 320.dp else 0.dp, label = "drawer")
        if (drawerWidth > 0.dp) {
            Column(
                Modifier.width(drawerWidth).fillMaxHeight().background(LeafColors.Paper)
                    .padding(horizontal = 16.dp, vertical = 28.dp)
            ) {
                Text("leaf.", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = LeafColors.Ink)
                Text("一叶落地，一念生根。", fontSize = 11.sp, color = LeafColors.Muted)
                Spacer(Modifier.height(20.dp))
                DrawerItem("全部 MEMO", Icons.Default.Widgets, view == "all" && !searchOpen) {
                    view = "all"; searchOpen = false; drawerOpen = false
                }
                DrawerItem("每日一叶", Icons.Default.AutoAwesome, view == "daily") {
                    view = "daily"; drawerOpen = false
                }
                DrawerItem("回收站", Icons.Default.DeleteOutline, view == "trash") {
                    view = "trash"; drawerOpen = false
                }
                Spacer(Modifier.height(18.dp))
                Text("全部标签", fontSize = 11.sp, color = LeafColors.Muted)
                Spacer(Modifier.height(8.dp))
                allTags.take(12).forEach { tag ->
                    Row(Modifier.fillMaxWidth().clickable { view = "tag:$tag"; drawerOpen = false }
                        .padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("# $tag", fontSize = 13.sp, color = if (view == "tag:$tag") LeafColors.Cyan else LeafColors.Ink)
                    }
                }
                Spacer(Modifier.weight(1f))
                HorizontalDivider(color = LeafColors.Line)
                Spacer(Modifier.height(10.dp))
                DrawerItem("设置", Icons.Default.Settings, false) { showSettings = true; drawerOpen = false }
                Spacer(Modifier.height(6.dp))
                Text("Leaf. Version 2.0.0", fontSize = 11.sp, color = LeafColors.Muted)
                Text("应用版本 $versionName", fontSize = 11.sp, color = LeafColors.Muted,
                    modifier = Modifier.clickable { showSettings = true; drawerOpen = false })
            }
        }
    }

    if (editing != null) {
        LeafEditor(card = editing!!, store = store,
            onClose = { editing = null },
            onSaved = { toast = "已保存"; editing = null; refresh() })
    }
    if (showSettings) {
        LeafSettings(store = store, versionName = versionName,
            onClose = { showSettings = false },
            onImported = { n -> toast = "已导入 $n 条 MEMO"; refresh() },
            onToast = { toast = it })
    }
}

@Composable
private fun DrawerItem(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(44.dp)
            .background(if (selected) LeafColors.CyanSoft else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, modifier = Modifier.size(20.dp),
            tint = if (selected) LeafColors.Cyan else LeafColors.Ink)
        Spacer(Modifier.width(12.dp))
        Text(label, fontSize = 14.sp,
            color = if (selected) LeafColors.Cyan else LeafColors.Ink,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
    }
}

@Composable
private fun CardItem(
    card: Card, onEdit: () -> Unit, onPin: () -> Unit, onDelete: () -> Unit,
    onRestore: () -> Unit, onTag: (String) -> Unit
) {
    Column(
        Modifier.fillMaxWidth().background(LeafColors.Card)
            .clickable(onClick = onEdit)
            .padding(start = 16.dp, top = 16.dp, end = 14.dp, bottom = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (card.tags.isNotEmpty()) {
                card.tags.take(3).forEach { tag ->
                    Text("# $tag", fontSize = 11.sp, color = LeafColors.Cyan,
                        modifier = Modifier.clickable { onTag(tag) })
                    Spacer(Modifier.width(10.dp))
                }
            }
            Text(dateFmt.format(Date(card.created)), fontSize = 11.sp,
                color = LeafColors.Muted, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        MarkdownBody(card.displayBody, Modifier.heightIn(max = 260.dp))
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(if (card.pinned) "取消置顶" else "置顶", fontSize = 11.sp,
                color = LeafColors.Cyan, modifier = Modifier.clickable(onClick = onPin))
            if (card.deleted) {
                Text("恢复", fontSize = 11.sp, color = LeafColors.Cyan, modifier = Modifier.clickable(onClick = onRestore))
                Text("彻底删除", fontSize = 11.sp, color = LeafColors.Danger, modifier = Modifier.clickable(onClick = onDelete))
            } else {
                Text("删除", fontSize = 11.sp, color = LeafColors.Muted, modifier = Modifier.clickable(onClick = onDelete))
            }
        }
    }
}

private fun isToday(ts: Long): Boolean {
    val a = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date(ts))
    val b = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date())
    return a == b
}
