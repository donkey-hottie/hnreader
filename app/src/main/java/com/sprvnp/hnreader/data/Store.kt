package com.sprvnp.hnreader.data

import android.app.Application
import android.app.UiModeManager
import android.content.Context
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class Theme { SYSTEM, LIGHT, DARK }

class Store(private val app: Application) {
    private val scope = MainScope()
    private val prefs = app.getSharedPreferences("reader", Context.MODE_PRIVATE)
    private val http = OkHttpClient.Builder()
        .dispatcher(Dispatcher().apply { maxRequests = 64; maxRequestsPerHost = 64 })
        .callTimeout(25, TimeUnit.SECONDS)
        .build()
    private val hn = Hn(::fetch)
    private val cache = Cache(File(app.cacheDir, "posts-1")).also { scope.launch { it.tidy() } }

    val refreshFailed = Channel<Unit>(Channel.CONFLATED)

    private val feeds = Feed.entries.associateWith { FeedState(it, hn, scope, refreshFailed, cache) }
    fun feed(feed: Feed): FeedState = feeds.getValue(feed)

    val search = SearchState(hn, scope, cache)

    private val talks = object : LinkedHashMap<Long, TalkState>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<Long, TalkState>) = size > 12
    }

    fun talk(id: Long, known: Story? = null): TalkState =
        talks.getOrPut(id) { TalkState(id, known ?: saved.find { it.id == id }, hn, scope, refreshFailed, cache) }

    var visits by mutableIntStateOf(0)

    var read by mutableStateOf(prefs.getString("read", "").orEmpty().split(',').mapNotNull(String::toLongOrNull).toSet())
        private set

    fun markRead(id: Long) {
        if (id in read) return
        read = (read + id).toList().takeLast(3000).toSet()
        prefs.edit { putString("read", read.joinToString(",")) }
    }

    val saved = mutableStateListOf<Story>().apply {
        runCatching {
            val all = JSONArray(prefs.getString("saved", "[]"))
            for (i in 0 until all.length()) add(Hn.story(all.getJSONObject(i)))
        }
    }

    fun isSaved(id: Long) = saved.any { it.id == id }

    fun toggleSaved(story: Story) {
        if (!saved.removeAll { it.id == story.id }) saved.add(0, story)
        prefs.edit { putString("saved", JSONArray(saved.map(Hn::json)).toString()) }
    }

    var theme by mutableStateOf(Theme.entries.find { it.name == prefs.getString("theme", null) } ?: Theme.SYSTEM)
        private set

    fun pick(value: Theme) {
        theme = value
        prefs.edit { putString("theme", value.name) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) app.getSystemService(UiModeManager::class.java).setApplicationNightMode(
            when (value) {
                Theme.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
                Theme.LIGHT -> UiModeManager.MODE_NIGHT_NO
                Theme.DARK -> UiModeManager.MODE_NIGHT_YES
            },
        )
    }

    private suspend fun fetch(url: String): String = suspendCancellableCoroutine { waiting ->
        val call = http.newCall(Request.Builder().url(url).build())
        waiting.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (waiting.isActive) waiting.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                val text = try {
                    response.use { if (it.isSuccessful) it.body!!.string() else throw IOException("HTTP ${it.code}") }
                } catch (e: IOException) {
                    if (waiting.isActive) waiting.resumeWithException(e)
                    return
                }
                if (waiting.isActive) waiting.resume(text)
            }
        })
    }
}

private const val FRESH = 10 * 60_000L

class FeedState(
    private val feed: Feed,
    private val hn: Hn,
    private val scope: CoroutineScope,
    private val refreshFailed: Channel<Unit>,
    private val cache: Cache,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    var stories by mutableStateOf<List<Story>>(emptyList()); private set
    var loaded by mutableStateOf(false); private set
    var looking by mutableStateOf(true); private set
    var loading by mutableStateOf(false); private set
    var refreshing by mutableStateOf(false); private set
    var failed by mutableStateOf(false); private set
    var moreFailed by mutableStateOf(false); private set
    var version by mutableIntStateOf(0); private set
    var hasMore by mutableStateOf(false); private set

    private val name = "feed-${feed.path}"
    private var ids = emptyList<Long>()
    private val asked = HashSet<Long>()
    private var more: Job? = null
    private var starting = false
    private var at = 0L

    fun start() {
        if (starting) return
        starting = true
        scope.launch {
            if (!loaded) {
                val kept = cache.get(name, Pack::feed)
                if (!loaded && kept != null) {
                    ids = kept.value.ids
                    stories = kept.value.stories
                    asked += stories.map { it.id }
                    hasMore = ids.any { it !in asked }
                    at = kept.at
                    loaded = true
                }
                looking = false
            }
            starting = false
            if (!loaded || clock() - at > FRESH) refresh(quiet = loaded)
        }
    }

    fun refresh(quiet: Boolean = false) {
        if (!quiet) {
            refreshing = true
            more?.cancel()
        }
        if (loading) return
        loading = true
        failed = false
        scope.launch {
            try {
                val all = hn.ids(feed)
                val shown = stories.mapTo(HashSet()) { it.id }
                val wanted = if (quiet) (all.take(PAGE) + all.filter { it in shown }).distinct().take(QUIET) else all.take(PAGE)
                val got = hn.stories(wanted)
                ids = all
                at = clock()
                if (refreshing || !loaded) {
                    more?.cancel()
                    asked.clear()
                    asked += wanted
                    stories = got.filter { it.id in all.take(PAGE) }
                    asked.retainAll(all.take(PAGE).toSet())
                    version++
                } else {
                    asked += wanted
                    stories = ranked(got + stories.filter { it.id !in wanted })
                }
                hasMore = ids.any { it !in asked }
                moreFailed = false
                loaded = true
                remember()
            } catch (e: IOException) {
                when {
                    !loaded -> failed = true
                    refreshing -> {
                        refreshFailed.trySend(Unit)
                        if (hasMore) moreFailed = true
                    }
                }
            } finally {
                loading = false
                refreshing = false
            }
        }
    }

    fun more() {
        if (refreshing || !hasMore || more?.isActive == true) return
        moreFailed = false
        more = scope.launch {
            try {
                val page = ids.filter { it !in asked }.take(PAGE)
                val got = hn.stories(page)
                asked += page
                stories = ranked(got + stories)
                hasMore = ids.any { it !in asked }
                remember()
            } catch (e: IOException) {
                moreFailed = true
            }
        }
    }

    private fun ranked(all: List<Story>): List<Story> {
        val place = ids.withIndex().associate { it.value to it.index }
        return all.filter { it.id in place }.distinctBy { it.id }.sortedBy { place.getValue(it.id) }
    }

    private fun remember() {
        val now = KeptFeed(ids, stories)
        scope.launch { cache.put(name) { Pack.feed(now) } }
    }

    private companion object {
        const val PAGE = 30
        const val QUIET = 150
    }
}

class TalkState(
    private val id: Long,
    known: Story?,
    private val hn: Hn,
    private val scope: CoroutineScope,
    private val refreshFailed: Channel<Unit>,
    private val cache: Cache,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    var story by mutableStateOf(known); private set
    var talk by mutableStateOf<Talk?>(null); private set
    var looking by mutableStateOf(true); private set
    var loading by mutableStateOf(false); private set
    var refreshing by mutableStateOf(false); private set
    var failed by mutableStateOf(false); private set
    var folded by mutableStateOf(emptySet<Long>())
    private var starting = false
    private var at = 0L

    fun start() {
        if (starting) return
        starting = true
        scope.launch {
            if (talk == null) {
                val kept = cache.get("talk-$id", Pack::talk)
                if (talk == null && kept != null) {
                    talk = kept.value
                    story = story ?: kept.value.story
                    at = kept.at
                }
                looking = false
            }
            starting = false
            if (talk == null || clock() - at > FRESH) refresh(quiet = true)
        }
    }

    fun refresh(quiet: Boolean = false) {
        if (!quiet) refreshing = true
        if (loading) return
        loading = true
        failed = false
        scope.launch {
            try {
                val t = hn.talk(id, story?.comments ?: 0)
                talk = t
                story = story?.takeIf { t.story.title.isEmpty() && !t.single } ?: t.story
                at = clock()
                scope.launch { cache.put("talk-$id") { Pack.talk(t) } }
            } catch (e: IOException) {
                if (talk == null) failed = true else if (refreshing) refreshFailed.trySend(Unit)
            } finally {
                loading = false
                refreshing = false
            }
        }
    }
}

class SearchState(private val hn: Hn, private val scope: CoroutineScope, private val cache: Cache, private val clock: () -> Long = System::currentTimeMillis) {
    var words by mutableStateOf(""); private set
    var found by mutableStateOf<List<Story>?>(null); private set
    var foundFor by mutableStateOf(""); private set
    var looking by mutableStateOf(true); private set
    var loading by mutableStateOf(false); private set
    var failed by mutableStateOf(false); private set
    private var job: Job? = null
    private var at = 0L

    fun start() {
        if (loading) return
        if (found == null && words.isBlank() && looking) {
            loading = true
            job = scope.launch {
                val kept = cache.get(NAME, Pack::stories)
                if (kept != null && clock() - kept.at < Cache.DAY) {
                    found = kept.value
                    at = kept.at
                }
                looking = false
                loading = false
                start()
            }
            return
        }
        val old = words.isBlank() && clock() - at > 30 * 60_000
        if (found == null || failed || old) ask(0)
    }
    fun type(value: String) {
        val same = value.trim() == words.trim()
        words = value
        if (!same) ask(350)
    }
    fun again() = ask(0)

    private fun ask(pause: Long) {
        job?.cancel()
        looking = false
        loading = true
        failed = false
        job = scope.launch {
            delay(if (words.isBlank()) 0 else pause)
            val q = words.trim()
            try {
                val stories = if (q.isEmpty()) hn.discussed() else hn.search(q)
                found = stories
                foundFor = q
                at = clock()
                if (q.isEmpty()) scope.launch { cache.put(NAME) { Pack.stories(stories) } }
            } catch (e: IOException) {
                failed = q.isNotEmpty() || found == null || foundFor.isNotEmpty() || clock() - at > Cache.DAY
            }
            loading = false
        }
    }

    private companion object { const val NAME = "discussed" }
}
