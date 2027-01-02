package com.wgfuying.leaf.nativeapp

import android.content.Context
import android.graphics.pdf.PdfDocument
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object ImportExport {
    private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())

    fun cardsToJson(cards: List<Card>): String {
        val arr = JSONArray()
        cards.filter { !it.deleted }.forEach { c ->
            arr.put(JSONObject().apply {
                put("id", c.id); put("content", c.content)
                put("tags", JSONArray(c.tags))
                put("created", c.created); put("updated", c.updated)
                put("pinned", c.pinned); put("deleted", c.deleted)
            })
        }
        return arr.toString(2)
    }

    fun parseJson(text: String): List<Card> {
        val arr = JSONArray(text)
        return (0 until arr.length()).mapNotNull { i ->
            try {
                val o = arr.getJSONObject(i)
                val content = o.optString("content", "")
                if (content.isBlank()) null else Card(
                    id = o.optString("id", java.util.UUID.randomUUID().toString()),
                    content = content,
                    tags = Card.extractTags(content),
                    created = o.optLong("created", o.optLong("created_at", System.currentTimeMillis())),
                    updated = o.optLong("updated", System.currentTimeMillis()),
                    pinned = o.optBoolean("pinned", false)
                )
            } catch (_: Exception) { null }
        }
    }

    fun cardsToMarkdown(cards: List<Card>): String =
        cards.filter { !it.deleted }.joinToString("\n\n---\n\n") { c ->
            "# ${fmt.format(Date(c.created))}\n\n${c.content}"
        }

    fun parseMarkdown(text: String): List<Card> =
        text.replace("\r\n", "\n").split(Regex("\\n---\\n"))
            .map { it.trim() }.filter { it.isNotEmpty() }
            .map { Card(content = it) }

    private fun csvCell(s: String): String = "\"" + s.replace("\"", "\"\"") + "\""

    fun cardsToCsv(cards: List<Card>): String {
        val sb = StringBuilder("content,created_at\n")
        cards.filter { !it.deleted }.forEach {
            sb.append(csvCell(it.content)).append(',').append(csvCell(fmt.format(Date(it.created)))).append('\n')
        }
        return sb.toString()
    }

    fun parseCsv(text: String): List<Card> {
        val lines = text.replace("\r\n", "\n").split('\n').drop(1)
        return lines.mapNotNull { line ->
            val first = line.indexOf('"')
            if (first < 0) { if (line.isNotBlank()) Card(content = line.trim()) else null }
            else {
                val sb = StringBuilder(); var i = first + 1
                while (i < line.length) {
                    if (line[i] == '"' && i + 1 < line.length && line[i + 1] == '"') { sb.append('"'); i += 2 }
                    else if (line[i] == '"') break
                    else { sb.append(line[i]); i++ }
                }
                if (sb.isBlank()) null else Card(content = sb.toString())
            }
        }
    }

    fun parseEnex(text: String): List<Card> =
        Regex("<content(?:[^>]*)>([\\s\\S]*?)</content>", RegexOption.IGNORE_CASE)
            .findAll(text).mapNotNull { m ->
                val html = m.groupValues[1].replace(Regex("<[^>]+>"), " ").trim()
                    .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                if (html.isBlank()) null else Card(content = html)
            }.toList()

    fun cardsToZip(cards: List<Card>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            z.putNextEntry(ZipEntry("leaf-backup.json")); z.write(cardsToJson(cards).toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("README.md"))
            z.write("# Leaf. 备份\n\nJSON 为完整备份，cards/ 为逐卡 Markdown。\n".toByteArray()); z.closeEntry()
            cards.filter { !it.deleted }.forEachIndexed { idx, c ->
                z.putNextEntry(ZipEntry(String.format("cards/%04d.md", idx + 1)))
                z.write(c.content.toByteArray()); z.closeEntry()
            }
        }
        return bos.toByteArray()
    }

    fun parseZip(bytes: ByteArray): List<Card> {
        val out = mutableListOf<Card>()
        ZipInputStream(bytes.inputStream()).use { z ->
            var e: ZipEntry?
            while (z.nextEntry.also { e = it } != null) {
                val entry = e ?: continue
                if (entry.isDirectory) continue
                val low = entry.name.lowercase()
                if (low.endsWith(".json")) {
                    try { out.addAll(parseJson(String(z.readBytes(), Charsets.UTF_8))) } catch (_: Exception) {}
                } else if (low.endsWith(".md") || low.endsWith(".txt")) {
                    val t = String(z.readBytes(), Charsets.UTF_8).trim()
                    if (t.isNotEmpty()) out.add(Card(content = t))
                } else if (low.endsWith(".enex")) {
                    try { out.addAll(parseEnex(String(z.readBytes(), Charsets.UTF_8))) } catch (_: Exception) {}
                }
            }
        }
        return out
    }

    fun cardsToPdf(context: Context, cards: List<Card>, outFile: File) {
        val doc = PdfDocument()
        val paint = android.graphics.Paint().apply { textSize = 12f; color = android.graphics.Color.rgb(0x30, 0x2C, 0x24) }
        cards.filter { !it.deleted }.forEachIndexed { idx, c ->
            val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, idx + 1).create())
            var y = 48f
            c.content.split('\n').forEach { line ->
                if (y < 790) { page.canvas.drawText(line.take(72), 48f, y, paint); y += 18f }
            }
            doc.finishPage(page)
        }
        FileOutputStream(outFile).use { doc.writeTo(it) }
        doc.close()
    }

    fun saveToDownloads(context: Context, name: String, data: ByteArray): String {
        val dir = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        if (!dir.exists()) dir.mkdirs()
        val f = File(dir, name)
        f.writeBytes(data)
        return f.absolutePath
    }
}
