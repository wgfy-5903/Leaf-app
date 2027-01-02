package com.wgfuying.leaf.nativeapp

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class Card(
    val id: String = UUID.randomUUID().toString(),
    val content: String,
    val tags: List<String> = extractTags(content),
    val created: Long = System.currentTimeMillis(),
    val updated: Long = System.currentTimeMillis(),
    val pinned: Boolean = false,
    val deleted: Boolean = false
) {
    /** 展示层剥离行首已作标签 chip 的 #标签，编辑与导出保留原文（与 Web Core 一致） */
    val displayBody: String get() = LEADING_TAGS.replace(content, "").trim()
    companion object {
        private val TAG_RE = Regex("(?:^|\\s)#([\\p{L}\\p{N}_]+)")
        private val LEADING_TAGS = Regex("^\\s*(?:#[\\p{L}\\p{N}_]+\\s+)+")
        fun extractTags(text: String): List<String> =
            TAG_RE.findAll(text).map { it.groupValues[1] }.distinct().toList()
    }
}

class LeafStore(context: Context) : SQLiteOpenHelper(context, "leaf_cards.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE cards (
                id TEXT PRIMARY KEY,
                content TEXT NOT NULL,
                tags TEXT NOT NULL,
                created INTEGER NOT NULL,
                updated INTEGER NOT NULL,
                pinned INTEGER NOT NULL DEFAULT 0,
                deleted INTEGER NOT NULL DEFAULT 0
            )
        """.trimIndent())
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    @Synchronized
    fun all(): List<Card> {
        val list = mutableListOf<Card>()
        readableDatabase.query("cards", null, null, null, null, null, "updated DESC").use { c ->
            while (c.moveToNext()) {
                val tagsText = c.getString(c.getColumnIndexOrThrow("tags"))
                val tags = try {
                    val arr = JSONArray(tagsText)
                    (0 until arr.length()).map { arr.getString(it) }
                } catch (_: Exception) { emptyList() }
                list.add(Card(
                    id = c.getString(c.getColumnIndexOrThrow("id")),
                    content = c.getString(c.getColumnIndexOrThrow("content")),
                    tags = tags,
                    created = c.getLong(c.getColumnIndexOrThrow("created")),
                    updated = c.getLong(c.getColumnIndexOrThrow("updated")),
                    pinned = c.getInt(c.getColumnIndexOrThrow("pinned")) == 1,
                    deleted = c.getInt(c.getColumnIndexOrThrow("deleted")) == 1
                ))
            }
        }
        return list
    }

    @Synchronized
    fun put(card: Card) {
        val values = ContentValues().apply {
            put("id", card.id)
            put("content", card.content)
            put("tags", JSONArray(card.tags).toString())
            put("created", card.created)
            put("updated", card.updated)
            put("pinned", if (card.pinned) 1 else 0)
            put("deleted", if (card.deleted) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("cards", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    fun deletePermanently(id: String) {
        writableDatabase.delete("cards", "id=?", arrayOf(id))
    }

    @Synchronized
    fun count(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM cards", null).use {
        if (it.moveToFirst()) it.getInt(0) else 0
    }

    /**
     * 从旧版 Capacitor WebView IndexedDB 的 LevelDB 文件中抢救卡片（一次性、严格有界）。
     * 绝不允许迁移过程拖垮或 OOM 主进程：限制单文件大小、总扫描字节、文件数与条数；
     * 若上次发生过崩溃则直接跳过，避免「迁移 → 崩溃 → 再迁移」死循环。
     */
    @Synchronized
    fun migrateLegacyIndexedDb(context: Context): Int {
        return try {
            if (count() > 0 || CrashGuard.hasCrash(context)) return 0
            val dir = File(context.filesDir.parentFile, "app_webview/Default/IndexedDB")
            if (!dir.exists()) return 0
            val objPattern = Regex("\\{[^{}]{0,4096}\"content\"[^{}]{0,4096}\\}")
            var migrated = 0
            var scanned = 0
            val seen = HashSet<String>()
            val files = dir.walkTopDown()
                .filter { it.isFile && (it.name.endsWith(".log") || it.name.endsWith(".ldb")) }
                .sortedByDescending { it.length() }
                .take(4)
            for (file in files) {
                if (scanned > 8 * 1024 * 1024 || migrated >= 300) break
                if (file.length() > 3 * 1024 * 1024) continue
                val text = String(file.readBytes(), Charsets.ISO_8859_1)
                scanned += text.length
                objPattern.findAll(text).forEach { match ->
                    if (migrated >= 300) return@forEach
                    try {
                        val o = JSONObject(match.value)
                        val content = o.optString("content", "")
                        if (content.isBlank()) return@forEach
                        val id = o.optString("id", UUID.randomUUID().toString())
                        if (!seen.add(id)) return@forEach
                        val created = o.optLong("created", o.optLong("created_at", System.currentTimeMillis()))
                        put(Card(
                            id = id,
                            content = content,
                            tags = Card.extractTags(content),
                            created = created,
                            updated = o.optLong("updated", created),
                            pinned = o.optBoolean("pinned", false),
                            deleted = o.optBoolean("deleted", false)
                        ))
                        migrated++
                    } catch (_: Exception) {}
                }
            }
            migrated
        } catch (_: Exception) { 0 }
    }
}
