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

    /** 从 WebView2/Capacitor 旧版 IndexedDB 的 LevelDB 文件中抢救卡片（一次性迁移） */
    @Synchronized
    fun migrateLegacyIndexedDb(context: Context): Int {
        if (count() > 0) return 0
        val dir = File(context.filesDir.parentFile, "app_webview/Default/IndexedDB")
        if (!dir.exists()) return 0
        var migrated = 0
        val seen = HashSet<String>()
        dir.walkTopDown().filter { it.isFile && (it.name.endsWith(".log") || it.name.endsWith(".ldb")) }
            .forEach { file ->
                val text = try {
                    String(file.readBytes(), Charsets.ISO_8859_1)
                } catch (_: Exception) { return@forEach }
                val objPattern = Regex("\\{[^{}]{0,20000}\"content\"[^{}]{0,20000}\\}")
                objPattern.findAll(text).forEach { match ->
                    try {
                        val o = JSONObject(match.value)
                        val content = o.optString("content", "")
                        if (content.isBlank()) return@forEach
                        val id = o.optString("id", UUID.randomUUID().toString())
                        if (!seen.add(id)) return@forEach
                        val created = o.optLong("created", o.optLong("created_at", System.currentTimeMillis()))
                        val updated = o.optLong("updated", created)
                        put(Card(
                            id = id,
                            content = content,
                            tags = Card.extractTags(content),
                            created = created,
                            updated = updated,
                            pinned = o.optBoolean("pinned", false),
                            deleted = o.optBoolean("deleted", false)
                        ))
                        migrated++
                    } catch (_: Exception) {}
                }
            }
        return migrated
    }
}
