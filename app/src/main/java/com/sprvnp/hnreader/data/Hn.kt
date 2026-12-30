package com.sprvnp.hnreader.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder

class Hn(private val fetch: suspend (String) -> String) {
    suspend fun ids(feed: Feed): List<Long> = work { JSONArray(fetch("$HN/${feed.path}.json")).longs().distinct() }

    suspend fun stories(ids: List<Long>): List<Story> = work {
        coroutineScope { ids.map { async { item(it)?.takeIf(::alive)?.let(::story) } }.awaitAll().filterNotNull() }
    }

    suspend fun search(words: String): List<Story> = work {
        val q = URLEncoder.encode(words, "UTF-8")
        hits("$ALGOLIA/search?query=$q&tags=story&hitsPerPage=$SEARCH_SIZE&restrictSearchableAttributes=title,url,author")
    }

    suspend fun discussed(): List<Story> = work {
        hits("$ALGOLIA/search?tags=front_page&hitsPerPage=50").sortedByDescending { it.comments }.take(15)
    }

    suspend fun talk(id: Long, expected: Int = 0): Talk = work {
        coroutineScope {
            val whole = async(start = if (expected > SMALL) CoroutineStart.DEFAULT else CoroutineStart.LAZY) {
                runCatching { JSONObject(fetch("$ALGOLIA/items/$id")) }.onFailure { if (it is CancellationException) throw it }
            }
            suspend fun algolia() = whole.await().getOrThrow()
            val item = either({ item(id) }, { null }) ?: return@coroutineScope fromAlgoliaOnly(algolia())
            val isStory = item.optString("type") != "comment"
            val kids = item.optJSONArray("kids")?.longs().orEmpty()
            val count = item.optInt("descendants")
            val roots = when {
                isStory && count <= SMALL -> either({ fromHn(kids) }, { fromAlgolia(algolia(), kids) })
                else -> either({
                    val found = fromAlgolia(algolia(), kids)
                    if (isStory && found.sumOf { 1 + it.total } < count * 7 / 10) either({ fromHn(kids) }, { found }) else found
                }, { fromHn(kids) })
            }
            whole.cancel()
            talk(story(item), Html.parse(item.optString("text")), roots, isStory)
        }
    }

    private suspend fun fromAlgoliaOnly(o: JSONObject): Talk {
        val roots = fromAlgolia(o, emptyList())
        val story = Story(o.getLong("id"), o.text("title"), web(o.text("url")), o.text("author"), o.optLong("created_at_i"), o.optInt("points"), roots.sumOf { 1 + it.total })
        return talk(story, Html.parse(o.text("text")), roots, isStory = o.text("type") != "comment")
    }

    private fun talk(story: Story, text: List<Block>, roots: List<Comment>, isStory: Boolean) =
        if (isStory) Talk(story, text, once(roots), single = false)
        else Talk(story.copy(title = ""), emptyList(), once(listOf(Comment(story.id, story.by, story.time, text, roots))), single = true)

    private suspend fun <T> either(first: suspend () -> T, second: suspend () -> T): T = try {
        first()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        second()
    }

    private suspend fun fromHn(ids: List<Long>): List<Comment> = coroutineScope {
        fun load(id: Long): Deferred<Comment?> = async {
            val item = item(id) ?: return@async null
            val kids = item.optJSONArray("kids")?.longs().orEmpty().map(::load).awaitAll().filterNotNull()
            comment(id, item.optString("by"), item.optLong("time"), item.optString("text"), kids, alive(item))
        }
        ids.map(::load).awaitAll().filterNotNull()
    }

    private suspend fun fromAlgolia(whole: JSONObject, order: List<Long>): List<Comment> {
        fun read(o: JSONObject): Comment? {
            val kids = o.optJSONArray("children")?.objects().orEmpty().mapNotNull(::read)
            val by = o.text("author")
            val text = o.text("text")
            return comment(o.getLong("id"), by, o.optLong("created_at_i"), text, kids, by.isNotEmpty() && text.isNotEmpty())
        }
        val found = whole.optJSONArray("children")?.objects().orEmpty().mapNotNull(::read)
        val everywhere = HashMap<Long, Comment>()
        fun note(c: Comment) { everywhere[c.id] = c; c.kids.forEach(::note) }
        found.forEach(::note)
        val top = found.mapTo(HashSet()) { it.id }
        val moved = order.filter { it !in top }.mapNotNull(everywhere::get)
        val fresh = try {
            fromHn(order.filter { it !in everywhere })
        } catch (e: IOException) {
            emptyList()
        }
        val place = order.withIndex().associate { it.value to it.index }
        return (found + moved + fresh).sortedBy { place[it.id] ?: Int.MAX_VALUE }
    }

    private fun once(roots: List<Comment>): List<Comment> {
        val top = roots.distinctBy { it.id }
        val seen = top.mapTo(HashSet()) { it.id }
        fun clean(c: Comment): Comment = Comment(c.id, c.by, c.time, c.blocks, c.kids.filter { seen.add(it.id) }.map(::clean))
        return top.map(::clean)
    }

    private fun comment(id: Long, by: String, time: Long, text: String, kids: List<Comment>, alive: Boolean): Comment? = when {
        alive -> Comment(id, by, time, Html.parse(text), kids)
        kids.isNotEmpty() -> Comment(id, "", time, emptyList(), kids)
        else -> null
    }

    private suspend fun item(id: Long): JSONObject? = fetch("$HN/item/$id.json").let { if (it.trim() == "null") null else JSONObject(it) }

    private suspend fun hits(url: String): List<Story> = JSONObject(fetch(url)).getJSONArray("hits").objects().mapNotNull {
        val title = it.text("title")
        if (title.isEmpty()) null
        else Story(it.getString("objectID").toLong(), title, web(it.text("url")), it.text("author"), it.optLong("created_at_i"), it.optInt("points"), it.optInt("num_comments"))
    }

    private suspend fun <T> work(block: suspend () -> T): T = withContext(Dispatchers.Default) {
        try {
            block()
        } catch (e: org.json.JSONException) {
            throw IOException(e)
        }
    }

    companion object {
        private const val HN = "https://hacker-news.firebaseio.com/v0"
        private const val ALGOLIA = "https://hn.algolia.com/api/v1"
        private const val SMALL = 60
        const val SEARCH_SIZE = 50

        private fun alive(o: JSONObject) = !o.optBoolean("dead") && !o.optBoolean("deleted")

        fun story(o: JSONObject) = Story(
            o.getLong("id"), o.optString("title"), web(o.optString("url")), o.optString("by"), o.optLong("time"), o.optInt("score"), o.optInt("descendants"),
        )

        fun json(s: Story): JSONObject = JSONObject().put("id", s.id).put("title", s.title).put("url", s.url).put("by", s.by)
            .put("time", s.time).put("score", s.points).put("descendants", s.comments)

        private fun web(url: String) = if (url.startsWith("https://") || url.startsWith("http://")) url else ""

        private fun JSONObject.text(key: String) = if (isNull(key)) "" else optString(key)

        fun JSONArray.objects() = (0 until length()).map(::getJSONObject)
        fun JSONArray.longs() = (0 until length()).map(::getLong)
    }
}
