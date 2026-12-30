package com.sprvnp.hnreader.data

import java.net.URI

enum class Feed(val path: String) { TOP("topstories"), NEW("newstories"), BEST("beststories"), ASK("askstories"), SHOW("showstories") }

data class Story(
    val id: Long,
    val title: String,
    val url: String,
    val by: String,
    val time: Long,
    val points: Int,
    val comments: Int,
) {
    val site: String by lazy {
        runCatching { URI(url).host }.getOrNull()?.removePrefix("www.")
            ?: url.substringAfter("://", "").substringBefore('/').removePrefix("www.")
    }
}

class Comment(val id: Long, val by: String, val time: Long, val blocks: List<Block>, val kids: List<Comment>) {
    val total: Int = kids.sumOf { 1 + it.total }

    val start: String by lazy {
        blocks.joinToString(" ") { if (it is Block.Text) it.text else (it as Block.Code).text }.take(160).replace('\n', ' ')
    }

    fun find(id: Long): Comment? = if (this.id == id) this else kids.firstNotNullOfOrNull { it.find(id) }
}

class Talk(val story: Story, val text: List<Block>, val roots: List<Comment>, val single: Boolean)

enum class Rail { START, MIDDLE, END, ONLY }

class Line(
    val comment: Comment,
    val depth: Int,
    val conversation: Int,
    val above: List<Long>,
    val folded: Boolean,
    val deep: Boolean,
    val first: Boolean,
    val last: Boolean,
    val rails: List<Rail>,
)

const val MAX_DEPTH = 4

fun lines(roots: List<Comment>, folded: Set<Long>): List<Line> {
    class Spot(val comment: Comment, val depth: Int, val above: List<Long>)

    val out = ArrayList<Line>()
    roots.forEachIndexed { number, root ->
        val spots = ArrayList<Spot>()
        fun walk(c: Comment, depth: Int, above: List<Long>) {
            spots += Spot(c, depth, above)
            if (c.id !in folded && depth < MAX_DEPTH) c.kids.forEach { walk(it, depth + 1, above + c.id) }
        }
        walk(root, 0, emptyList())
        spots.forEachIndexed { i, s ->
            val before = spots.getOrNull(i - 1)?.depth ?: 0
            val after = spots.getOrNull(i + 1)?.depth ?: 0
            out += Line(
                s.comment, s.depth, number, s.above,
                folded = s.comment.id in folded,
                deep = s.depth == MAX_DEPTH && s.comment.kids.isNotEmpty(),
                first = i == 0,
                last = i == spots.lastIndex,
                rails = (1..s.depth).map { level ->
                    when {
                        before < level && after < level -> Rail.ONLY
                        before < level -> Rail.START
                        after < level -> Rail.END
                        else -> Rail.MIDDLE
                    }
                },
            )
        }
    }
    return out
}

fun railAt(steps: Float, depth: Int): Int = (steps + 0.5f).toInt().coerceIn(1, depth)

fun age(time: Long, now: Long): String {
    val minutes = ((now - time) / 60).coerceAtLeast(1)
    return when {
        minutes < 60 -> "${minutes}m"
        minutes < 24 * 60 -> "${minutes / 60}h"
        minutes < 365 * 24 * 60 -> "${minutes / (24 * 60)}d"
        else -> "${minutes / (365 * 24 * 60)}y"
    }
}
