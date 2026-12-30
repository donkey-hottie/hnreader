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

    val refreshFailed = Channel<Unit>(Channel.CONFLATED)

    private val feeds = Feed.entries.associateWith { FeedState(it, hn, scope, refreshFailed) }
    fun feed(feed: Feed): FeedState = feeds.getValue(feed)

    val search = SearchState(hn, scope)

    private val talks = object : LinkedHashMap<Long, TalkState>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<Long, TalkState>) = size > 12
    }

    fun talk(id: Long, known: Story? = null): TalkState =
        talks.getOrPut(id) { TalkState(id, known ?: saved.find { it.id == id }, hn, scope, refreshFailed) }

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

class FeedState(private val feed: Feed, private val hn: Hn, private val scope: CoroutineScope, private val refreshFailed: Channel<Unit>) {
    var stories by mutableStateOf<List<Story>>(emptyList()); private set
    var loaded by mutableStateOf(false); private set
    var loading by mutableStateOf(false); private set
    var failed by mutableStateOf(false); private set
    var moreFailed by mutableStateOf(false); private set
    var version by mutableIntStateOf(0); private set
    var hasMore by mutableStateOf(false); private set

    private var ids = emptyList<Long>()
    private var next = 0
    private var more: Job? = null

    fun start() { if (!loaded) refresh() }

    fun refresh() {
        if (loading) return
        loading = true
        failed = false
        more?.cancel()
        scope.launch {
            try {
                val all = hn.ids(feed)
                val first = hn.stories(all.take(PAGE))
                ids = all
                next = PAGE
                stories = first
                hasMore = next < ids.size
                moreFailed = false
                loaded = true
                version++
            } catch (e: IOException) {
                if (loaded) refreshFailed.trySend(Unit) else failed = true
                if (loaded && hasMore) moreFailed = true
            } finally {
                loading = false
            }
        }
    }

    fun more() {
        if (loading || !hasMore || more?.isActive == true) return
        moreFailed = false
        more = scope.launch {
            try {
                val page = hn.stories(ids.drop(next).take(PAGE))
                next += PAGE
                val known = stories.mapTo(HashSet()) { it.id }
                stories = stories + page.filter { it.id !in known }
                hasMore = next < ids.size
            } catch (e: IOException) {
                moreFailed = true
            }
        }
    }

    private companion object { const val PAGE = 30 }
}

class TalkState(private val id: Long, known: Story?, private val hn: Hn, private val scope: CoroutineScope, private val refreshFailed: Channel<Unit>) {
    var story by mutableStateOf(known); private set
    var talk by mutableStateOf<Talk?>(null); private set
    var loading by mutableStateOf(false); private set
    var failed by mutableStateOf(false); private set
    var folded by mutableStateOf(emptySet<Long>())
    private var at = 0L

    fun start() { if (talk == null || System.currentTimeMillis() - at > 10 * 60_000) refresh(quiet = true) }

    fun refresh(quiet: Boolean = false) {
        if (loading) return
        loading = true
        failed = false
        scope.launch {
            try {
                val t = hn.talk(id, story?.comments ?: 0)
                talk = t
                story = story?.takeIf { t.story.title.isEmpty() && !t.single } ?: t.story
                at = System.currentTimeMillis()
            } catch (e: IOException) {
                if (talk == null) failed = true else if (!quiet) refreshFailed.trySend(Unit)
            } finally {
                loading = false
            }
        }
    }
}

class SearchState(private val hn: Hn, private val scope: CoroutineScope, private val clock: () -> Long = System::currentTimeMillis) {
    var words by mutableStateOf(""); private set
    var found by mutableStateOf<List<Story>?>(null); private set
    var foundFor by mutableStateOf(""); private set
    var loading by mutableStateOf(false); private set
    var failed by mutableStateOf(false); private set
    private var job: Job? = null
    private var at = 0L

    fun start() {
        val old = words.isBlank() && clock() - at > 30 * 60_000
        if (!loading && (found == null || failed || old)) ask(0)
    }
    fun type(value: String) {
        val same = value.trim() == words.trim()
        words = value
        if (!same) ask(350)
    }
    fun again() = ask(0)

    private fun ask(pause: Long) {
        job?.cancel()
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
            } catch (e: IOException) {
                failed = true
            }
            loading = false
        }
    }
}
