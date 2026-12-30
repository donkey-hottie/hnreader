package com.sprvnp.hnreader

import com.sprvnp.hnreader.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class ReaderTest {
    @Test fun paragraphsAndLetters() {
        val b = Html.parse("It&#x27;s &quot;fine&quot; &amp; 1 &lt; 2<p>Second\nline &#8212; end")
        assertEquals(listOf(Block.Text("It's \"fine\" & 1 < 2"), Block.Text("Second line — end")), b)
    }

    @Test fun algoliaClosesParagraphs() =
        assertEquals(listOf("One", "Two", "Three"), Html.parse("One<p>Two</p><p>Three</p>").map { (it as Block.Text).text })

    @Test fun links() {
        val t = Html.parse("""See <a href="https:&#x2F;&#x2F;a.com&#x2F;x?a=1&amp;b=2" rel="nofollow">https:&#x2F;&#x2F;a.com&#x2F;x...</a> now""").single() as Block.Text
        assertEquals("See https://a.com/x... now", t.text)
        assertEquals(Mark(4, 22, "https://a.com/x?a=1&b=2"), t.marks.single())
        assertNull((Html.parse("""<a href="javascript:x()">go</a>""").single() as Block.Text).marks.single().url)
    }

    @Test fun quotes() {
        val q = Html.parse("&gt; <i>they said</i> so<p>No") 
        assertEquals(Block.Text("they said so", listOf(Mark(0, 9, null)), quote = true), q[0])
        assertEquals(Block.Text("No"), q[1])
        val inside = Html.parse("<i>&gt; all of it</i>").single() as Block.Text
        assertTrue(inside.quote); assertEquals("all of it", inside.text); assertEquals(Mark(0, 9, null), inside.marks.single())
        assertEquals(emptyList<Block>(), Html.parse("&gt;"))
    }

    @Test fun code() {
        val b = Html.parse("Try:<p><pre><code>  if (a &lt; b) {\n    go();\n  }\n</code></pre>\nDone")
        assertEquals(listOf(Block.Text("Try:"), Block.Code("if (a < b) {\n  go();\n}"), Block.Text("Done")), b)
    }

    @Test fun brokenHtml() {
        assertEquals("a < b & c", (Html.parse("a < b & c").single() as Block.Text).text)
        assertEquals("open", (Html.parse("<i>open").single() as Block.Text).text)
        assertEquals("&bogus; x", (Html.parse("&bogus; x").single() as Block.Text).text)
        assertEquals(emptyList<Block>(), Html.parse(""))
    }

    private fun c(id: Long, vararg kids: Comment) = Comment(id, "u$id", 0, emptyList(), kids.toList())

    @Test fun nesting() {
        val l = lines(listOf(c(1, c(2, c(3)), c(4)), c(5)), emptySet())
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), l.map { it.comment.id })
        assertEquals(listOf(0, 1, 2, 1, 0), l.map { it.depth })
        assertEquals(listOf(0, 0, 0, 0, 1), l.map { it.conversation })
        assertEquals(listOf(true, false, false, false, true), l.map { it.first })
        assertEquals(listOf(false, false, false, true, true), l.map { it.last })
        assertEquals(listOf(Rail.START), l[1].rails)
        assertEquals(listOf(Rail.MIDDLE, Rail.ONLY), l[2].rails)
        assertEquals(listOf(Rail.END), l[3].rails)
        assertEquals(listOf(1L, 2L), l[2].above)
    }

    @Test fun folding() {
        val roots = listOf(c(1, c(2, c(3)), c(4)))
        val l = lines(roots, setOf(2L))
        assertEquals(listOf(1L, 2L, 4L), l.map { it.comment.id })
        assertTrue(l[1].folded); assertEquals(1, l[1].comment.total)
        val all = lines(roots, setOf(1L)).single()
        assertTrue(all.first && all.last && all.folded); assertEquals(3, all.comment.total)
    }

    @Test fun deepRepliesStop() {
        val l = lines(listOf(c(1, c(2, c(3, c(4, c(5, c(6, c(7)))))))), emptySet())
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), l.map { it.comment.id })
        assertEquals(listOf(false, false, false, false, true), l.map { it.deep })
        assertEquals(2, l.last().comment.total)
    }

    private fun hn(vararg pages: Pair<String, String>): Hn {
        val map = pages.toMap()
        return Hn { url -> map.entries.firstOrNull { url.endsWith(it.key) }?.value ?: throw IOException("404 $url") }
    }

    private fun item(id: Long, vararg kids: Long, more: String = "\"by\":\"u$id\",\"text\":\"t$id\"") =
        "/item/$id.json" to """{"id":$id,"type":"comment","time":5,"kids":[${kids.joinToString()}],$more}"""

    private fun story(count: Int, vararg kids: Long) =
        "/item/1.json" to """{"id":1,"type":"story","title":"T","by":"op","time":5,"score":9,"descendants":$count,"kids":[${kids.joinToString()}]}"""

    @Test fun smallThreadsComeFromHackerNews() = runBlocking {
        val t = hn(story(3, 3, 2), item(2, 4), item(3), item(4)).talk(1)
        assertEquals(listOf(3L, 2L), t.roots.map { it.id }); assertEquals(4L, t.roots[1].kids.single().id)
        assertEquals("T", t.story.title); assertFalse(t.single)
    }

    @Test fun deletedOnesStayOnlyAboveReplies() = runBlocking {
        val t = hn(story(3, 2, 3, 5), item(2, 4, more = "\"deleted\":true"), item(3, more = "\"dead\":true,\"by\":\"x\",\"text\":\"[flagged]\""), item(4), "/item/5.json" to "null").talk(1)
        assertEquals("", t.roots.single().by); assertEquals(4L, t.roots.single().kids.single().id)
    }

    @Test fun largeThreadsKeepTheOrderAndAddNewOnes() = runBlocking {
        val many = (100L..180L).joinToString { """{"id":$it,"author":"a","text":"x","created_at_i":5,"children":[]}""" }
        val t = hn(story(83, 3, 9, 2), item(9), "/items/1" to """{"id":1,"children":[{"id":2,"author":"a","text":"x","children":[$many]},{"id":3,"author":"b","text":"y","children":[]},{"id":7,"author":null,"text":null,"children":[]}]}""").talk(1)
        assertEquals(listOf(3L, 9L, 2L), t.roots.map { it.id }); assertEquals(81, t.roots[2].total)
    }

    @Test fun eitherServiceStandsInForTheOther() = runBlocking {
        assertEquals(listOf(2L), hn(story(100, 2), item(2)).talk(1).roots.map { it.id })
        assertEquals(listOf(2L), hn(story(1, 2), "/items/1" to """{"id":1,"children":[{"id":2,"author":"a","text":"x","children":[]}]}""").talk(1).roots.map { it.id })
    }

    @Test(expected = IOException::class) fun nothingAnswers() { runBlocking { hn().talk(1) } }
    @Test(expected = IOException::class) fun notJson() { runBlocking { hn("/topstories.json" to "<html>").ids(Feed.TOP) } }

    @Test fun aLinkToAComment() = runBlocking {
        val t = hn(item(2, 4), item(4)).talk(2)
        assertTrue(t.single); assertEquals("u2", t.roots.single().by); assertEquals(4L, t.roots.single().kids.single().id)
    }

    @Test fun searching() = runBlocking {
        val s = hn("author" to """{"hits":[{"objectID":"7","title":"A","url":null,"author":"x","created_at_i":5,"points":3,"num_comments":null},{"objectID":"8","title":null}]}""").search("a b&c")
        assertEquals(Story(7, "A", "", "x", 5, 3, 0), s.single())
    }

    @Test fun storiesInOrderWithoutDeletedOnes() = runBlocking {
        val s = hn(story(0), item(2, more = "\"deleted\":true"), "/item/3.json" to "null").stories(listOf(3, 2, 1))
        assertEquals(listOf(1L), s.map { it.id })
    }

    @Test fun savedStoriesReadBack() {
        val s = Story(1, "T \"x\"", "https://a.com", "u", 5, 3, 2)
        assertEquals(s, Hn.story(org.json.JSONObject(Hn.json(s).toString())))
    }

    @Test fun tappingALinePicksThatLine() {
        for (n in 1..4) for (x in listOf(16f * n, 16f * n + 1.5f, 16f * n + 3f)) assertEquals(n, railAt(x / 16f, 4))
        assertEquals(1, railAt(0f, 4)); assertEquals(2, railAt(9f, 2))
    }

    private fun all(c: List<Comment>): List<Long> = c.flatMap { listOf(it.id) + all(it.kids) }

    @Test fun aMovedCommentIsShownOnce() = runBlocking {
        val many = (100L..180L).joinToString { """{"id":$it,"author":"a","text":"x","children":[]}""" }
        val t = hn(story(84, 50, 2), item(50, 51), item(51), "/items/1" to
            """{"id":1,"children":[{"id":2,"author":"a","text":"x","children":[{"id":50,"author":"m","text":"y","children":[{"id":51,"author":"n","text":"z","children":[]}]},$many]}]}""").talk(1)
        assertEquals(listOf(50L, 2L), t.roots.map { it.id }); assertEquals(listOf(51L), t.roots[0].kids.map { it.id })
        assertEquals(all(t.roots).size, all(t.roots).toSet().size); assertEquals(84, all(t.roots).size)
    }

    @Test fun aNewCommentsRepliesAreShownOnce() = runBlocking {
        val many = (100L..180L).joinToString { """{"id":$it,"author":"a","text":"x","children":[]}""" }
        val t = hn(story(83, 60, 2), item(60, 100), item(100), "/items/1" to """{"id":1,"children":[{"id":2,"author":"a","text":"x","children":[$many]}]}""").talk(1)
        assertEquals(all(t.roots).size, all(t.roots).toSet().size)
    }

    @Test fun whatLoadedIsKeptWhenTheRestFails() = runBlocking {
        val t = hn(story(500, 2, 3), item(2, 4), "/items/1" to """{"id":1,"children":[{"id":2,"author":"a","text":"x","children":[]}]}""").talk(1)
        assertEquals(listOf(2L), t.roots.map { it.id })
    }

    @Test fun algoliaAloneIsEnough() = runBlocking {
        val t = hn("/items/1" to """{"id":1,"type":"story","title":"T","url":"https://a.com","author":"op","points":9,"created_at_i":5,"text":null,"children":[{"id":2,"author":"a","text":"x","children":[]}]}""").talk(1)
        assertEquals(Story(1, "T", "https://a.com", "op", 5, 9, 1), t.story); assertEquals(listOf(2L), t.roots.map { it.id }); assertFalse(t.single)
        val c = hn("/items/2" to """{"id":2,"type":"comment","title":null,"author":"a","text":"x","children":[]}""").talk(2)
        assertTrue(c.single); assertEquals(2L, c.roots.single().id)
    }

    private suspend fun until(what: () -> Boolean) = kotlinx.coroutines.withTimeout(5000) { while (!what()) kotlinx.coroutines.delay(2) }
    private val told = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)

    @Test fun aDeletedStoryKeepsItsNameAndCanBeUnsaved() = runBlocking {
        val known = Story(1, "Known", "https://a.com", "u", 5, 3, 2)
        val s = TalkState(1, known, hn("/item/1.json" to """{"id":1,"type":"story","deleted":true,"time":5}"""), this, told)
        s.start(); until { s.talk != null }
        assertEquals(known, s.story); assertFalse(s.talk!!.single)
    }

    @Test fun aFailedThreadIsTriedAgainWhenReopened() = runBlocking {
        var up = false
        val s = TalkState(1, null, Hn { if (up) story(0).second else throw IOException() }, this, told)
        s.start(); until { s.failed }
        up = true; s.start(); until { s.talk != null }; assertFalse(s.failed)
    }

    @Test fun aFailedListIsTriedAgainWhenReopened() = runBlocking {
        var up = false
        val s = FeedState(Feed.TOP, Hn { if (!up) throw IOException() else if ("top" in it) "[1]" else story(0).second }, this, told)
        s.start(); until { s.failed }
        up = true; s.start(); until { s.loaded }; assertEquals(1, s.stories.size)
    }

    @Test fun aFailedRefreshDoesNotLeaveTheEndSpinning() = runBlocking {
        val stuck = kotlinx.coroutines.CompletableDeferred<Unit>(); var lists = 0
        val s = FeedState(Feed.TOP, Hn { url ->
            if ("topstories" in url) { if (lists++ > 0) throw IOException(); (1L..60L).toList().toString() }
            else { val id = url.substringAfter("/item/").substringBefore('.').toLong(); if (id > 30) stuck.await(); """{"id":$id,"type":"story","title":"T$id"}""" }
        }, this, told)
        s.start(); until { s.loaded }; s.more(); kotlinx.coroutines.delay(20)
        s.refresh(); until { !s.loading }
        assertTrue(s.moreFailed); assertEquals(30, s.stories.size)
        stuck.complete(Unit); s.more(); until { s.stories.size == 60 }; assertFalse(s.moreFailed)
    }

    @Test fun theMostDiscussedAreRenewed() = runBlocking {
        var time = 100_000_000L; var asked = 0
        val s = SearchState(Hn { asked++; """{"hits":[]}""" }, this) { time }
        s.start(); until { s.found != null && !s.loading }; s.start(); kotlinx.coroutines.delay(20); assertEquals(1, asked)
        time += 31 * 60_000; s.start(); until { asked == 2 && !s.loading }
        s.type("x"); until { asked == 3 && !s.loading }; time += 31 * 60_000; s.start(); kotlinx.coroutines.delay(20); assertEquals(3, asked)
    }

    @Test fun ages() = assertEquals(listOf("1m", "59m", "1h", "23h", "1d", "364d", "1y"),
        listOf(0L, 59 * 60, 3600, 86399, 86400, 364 * 86400, 366 * 86400).map { age(1_000_000_000 - it, 1_000_000_000) })

    @Test fun sites() = assertEquals(listOf("a.com", "b.a.com", "", "bad_host.com"),
        listOf("https://www.a.com/x", "http://b.a.com", "", "https://bad_host.com/x").map { Story(1, "", it, "", 0, 0, 0).site })
}
