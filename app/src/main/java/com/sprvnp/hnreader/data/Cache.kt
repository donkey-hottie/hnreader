package com.sprvnp.hnreader.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

class Kept<T>(val value: T, val at: Long)

class Cache(
    private val dir: File,
    private val limit: Long = 100_000_000,
    private val keep: Long = 30 * DAY,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val io = Dispatchers.IO.limitedParallelism(1)

    suspend fun <T> get(name: String, read: (JSONObject) -> T): Kept<T>? = withContext(io) {
        val file = File(dir, name)
        try {
            when {
                !file.exists() -> null
                expired(file) -> { file.delete(); null }
                else -> Kept(read(JSONObject(GZIPInputStream(file.inputStream()).bufferedReader().use { it.readText() })), file.lastModified())
            }
        } catch (e: IOException) {
            file.delete(); null
        } catch (e: JSONException) {
            file.delete(); null
        }
    }

    suspend fun put(name: String, make: () -> JSONObject) = withContext(io) {
        val bytes = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).bufferedWriter().use { it.write(make().toString()) } }.toByteArray()
        val part = File(dir, "$name$PART")
        try {
            dir.mkdirs()
            val room = limit - onDisk(bytes.size.toLong())
            if (room < 0) return@withContext
            File(dir, name).delete()
            trim(room)
            part.writeBytes(bytes)
            part.setLastModified(clock())
            part.renameTo(File(dir, name))
        } catch (e: IOException) {
            part.delete()
        }
        Unit
    }

    suspend fun tidy() = withContext(io) { trim(limit) }

    private fun trim(room: Long) {
        val (old, good) = dir.listFiles().orEmpty().partition { expired(it) || it.name.endsWith(PART) }
        old.forEach { it.delete() }
        var used = good.sumOf { onDisk(it.length()) }
        for (file in good.sortedBy { it.lastModified() }) {
            if (used <= room) break
            used -= onDisk(file.length())
            file.delete()
        }
    }

    private fun expired(file: File) = clock() - file.lastModified() !in -DAY..keep

    private fun onDisk(bytes: Long) = (bytes + BLOCK - 1) / BLOCK * BLOCK

    companion object {
        const val DAY = 24 * 3_600_000L
        private const val BLOCK = 4096L
        private const val PART = ".part"
    }
}

class KeptFeed(val ids: List<Long>, val stories: List<Story>)

object Pack {
    fun feed(f: KeptFeed): JSONObject = stories(f.stories).put("ids", JSONArray(f.ids))
    fun feed(o: JSONObject) = KeptFeed(with(Hn) { o.getJSONArray("ids").longs() }, stories(o))

    fun stories(all: List<Story>): JSONObject = JSONObject().put("stories", JSONArray(all.map(Hn::json)))
    fun stories(o: JSONObject): List<Story> = with(Hn) { o.getJSONArray("stories").objects() }.map(Hn::story)

    fun talk(t: Talk): JSONObject = JSONObject().put("story", Hn.json(t.story)).put("text", blocks(t.text)).put("roots", comments(t.roots)).put("single", t.single)
    fun talk(o: JSONObject) = Talk(Hn.story(o.getJSONObject("story")), blocks(o.getJSONArray("text")), comments(o.getJSONArray("roots")), o.getBoolean("single"))

    private fun comments(all: List<Comment>): JSONArray = JSONArray(
        all.map { JSONObject().put("id", it.id).put("by", it.by).put("time", it.time).put("text", blocks(it.blocks)).put("kids", comments(it.kids)) },
    )

    private fun comments(all: JSONArray): List<Comment> = with(Hn) { all.objects() }.map {
        Comment(it.getLong("id"), it.getString("by"), it.getLong("time"), blocks(it.getJSONArray("text")), comments(it.getJSONArray("kids")))
    }

    private fun blocks(all: List<Block>): JSONArray = JSONArray(
        all.map { b ->
            when (b) {
                is Block.Code -> JSONObject().put("code", b.text)
                is Block.Text -> JSONObject().put("text", b.text).put("quote", b.quote)
                    .put("marks", JSONArray(b.marks.map { m -> JSONObject().put("from", m.from).put("to", m.to).also { if (m.url != null) it.put("url", m.url) } }))
            }
        },
    )

    private fun blocks(all: JSONArray): List<Block> = with(Hn) { all.objects() }.map { b ->
        if (b.has("code")) Block.Code(b.getString("code"))
        else Block.Text(
            b.getString("text"),
            with(Hn) { b.getJSONArray("marks").objects() }.map { Mark(it.getInt("from"), it.getInt("to"), if (it.has("url")) it.getString("url") else null) },
            b.getBoolean("quote"),
        )
    }
}
