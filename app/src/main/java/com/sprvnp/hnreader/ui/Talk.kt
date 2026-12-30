package com.sprvnp.hnreader.ui

import android.content.Intent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sprvnp.hnreader.R
import com.sprvnp.hnreader.data.Block
import com.sprvnp.hnreader.data.Line
import com.sprvnp.hnreader.data.Rail
import com.sprvnp.hnreader.data.Store
import com.sprvnp.hnreader.data.Story
import com.sprvnp.hnreader.data.age
import com.sprvnp.hnreader.data.lines
import com.sprvnp.hnreader.data.railAt
import kotlinx.coroutines.launch

private const val COMMENTS = 1

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TalkScreen(screen: Screen, store: Store, nav: Nav) {
    val state = remember(screen.talk) { store.talk(screen.talk) }
    LaunchedEffect(state, store.visits) { state.start() }
    val talk = state.talk
    val story = state.story
    val replyTo = remember(talk, screen.reply) { if (screen.reply == 0L) null else talk?.roots?.firstNotNullOfOrNull { it.find(screen.reply) } }
    val alone = remember(state, screen.reply, talk != null && replyTo == null) { if (screen.reply != 0L && talk != null && replyTo == null) store.talk(screen.reply) else null }
    LaunchedEffect(alone) { alone?.start() }
    val source = alone ?: state
    val ready = source.talk != null
    val roots = when {
        screen.reply == 0L -> talk?.roots.orEmpty()
        replyTo != null -> listOf(replyTo)
        else -> alone?.talk?.roots.orEmpty()
    }
    val lines = remember(roots, state.folded) { lines(roots, state.folded) }
    val starts = remember(lines) { lines.indices.filter { lines[it].first } }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()

    var place by rememberSaveable { mutableLongStateOf(0L) }
    remember(ready) {
        val at = lines.indexOfFirst { it.comment.id == place } + COMMENTS
        if (at >= COMMENTS && at != list.firstVisibleItemIndex) list.requestScrollToItem(at, list.firstVisibleItemScrollOffset)
    }
    LaunchedEffect(lines) {
        if (ready) snapshotFlow { list.firstVisibleItemIndex }.collect { place = lines.getOrNull(it - COMMENTS)?.comment?.id ?: 0L }
    }

    var aim by remember { mutableStateOf<Long?>(null) }
    var jumps by remember { mutableIntStateOf(0) }
    LaunchedEffect(list) { snapshotFlow { list.isScrollInProgress && jumps == 0 }.collect { if (it) aim = null } }
    val nowLines by rememberUpdatedState(lines)
    val aimed by remember { derivedStateOf { aim?.let { id -> nowLines.find { it.first && it.comment.id == id }?.conversation } } }
    val current by remember { derivedStateOf { aimed ?: (nowLines.getOrNull(list.firstVisibleItemIndex - COMMENTS)?.conversation ?: -1) } }

    fun jump(step: Int) {
        if (starts.isEmpty()) return
        val inside = aimed == null && current >= 0 && (list.firstVisibleItemIndex - COMMENTS != starts[current] || list.firstVisibleItemScrollOffset > 24)
        val to = (if (step < 0 && inside) current else current + step).coerceIn(starts.indices)
        aim = lines[starts[to]].comment.id
        scope.launch {
            jumps++
            try { list.animateScrollToItem(starts[to] + COMMENTS) } finally { jumps-- }
        }
    }

    fun fold(id: Long, shut: Boolean = id !in state.folded) {
        val at = lines.indexOfFirst { it.comment.id == id } + COMMENTS
        state.folded = if (shut) state.folded + id else state.folded - id
        if (shut && (at < list.firstVisibleItemIndex || at == list.firstVisibleItemIndex && list.firstVisibleItemScrollOffset > 0)) scope.launch { list.animateScrollToItem(at) }
    }

    val anyFolded = roots.any { it.id in state.folded }
    fun foldAll() {
        val conversation = current
        val ids = roots.map { it.id }.toSet()
        state.folded = if (anyFolded) state.folded - ids else state.folded + ids
        if (conversation >= 0) {
            val after = lines(roots, state.folded).indexOfFirst { it.conversation == conversation }
            aim = roots[conversation].id
            list.requestScrollToItem(after + COMMENTS)
        }
    }

    val title = when {
        screen.reply != 0L -> (replyTo ?: roots.firstOrNull())?.let { stringResource(R.string.replies_to, it.by.ifEmpty { stringResource(R.string.deleted) }) }.orEmpty()
        talk?.single == true -> stringResource(R.string.reply_by, talk.story.by)
        story?.title == "" -> stringResource(R.string.deleted_story)
        else -> story?.title.orEmpty()
    }
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Column(Modifier.widthIn(max = PAGE_WIDTH).fillMaxSize()) {
            TalkBar(title, list, story, screen.reply, store, nav, ready)
            val pull = rememberPullToRefreshState()
            val refreshing = source.refreshing && ready
            PullToRefreshBox(
                refreshing, { source.refresh() }, Modifier.fillMaxSize().clipToBounds(), pull,
                indicator = { PullToRefreshDefaults.LoadingIndicator(pull, refreshing, Modifier.align(Alignment.TopCenter)) },
            ) {
                val sides = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                val foot = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                val now = System.currentTimeMillis() / 1000
                val waiting = rememberLazyListState()
                LazyColumn(Modifier.fillMaxSize().windowInsetsPadding(sides), if (ready) list else waiting, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = foot + 100.dp)) {
                    item("story") { StoryHead(title, story, talk?.text.orEmpty(), now, whole = screen.reply == 0L && talk?.single != true, ready) }
                    if (!ready) item("wait") {
                        if (source.failed) Nothing(AppIcons.Offline, stringResource(R.string.comments_failed), stringResource(R.string.failed_about), again = { source.refresh() })
                        else if (!source.looking) Loading()
                    }
                    items(lines, key = { it.comment.id }) { line ->
                        CommentRow(
                            line, poster = story?.by.orEmpty().takeIf { talk?.single != true }.orEmpty(), now, Modifier.animateItem(),
                            onFold = { fold(line.comment.id) },
                            onRail = { level -> fold(line.above[level - 1], shut = true) },
                            onDeep = { nav.openReplies(screen.talk, line.comment.id) },
                        )
                    }
                }
            }
        }
        if (starts.size > 1) HorizontalFloatingToolbar(
            expanded = true,
            modifier = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 12.dp),
            colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
        ) {
            BarButton(AppIcons.Up, stringResource(R.string.previous_conversation)) { jump(-1) }
            Text("${current + 1}/${starts.size}", Modifier.widthIn(min = 56.dp).padding(horizontal = 6.dp).align(Alignment.CenterVertically), fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            FilledIconButton({ jump(1) }, shapes = IconButtonDefaults.shapes(), modifier = Modifier.width(60.dp)) { Icon(AppIcons.Down, stringResource(R.string.next_conversation)) }
            VerticalDivider(Modifier.height(28.dp).padding(horizontal = 8.dp).align(Alignment.CenterVertically), color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.3f))
            BarButton(if (anyFolded) AppIcons.OpenAll else AppIcons.FoldAll, stringResource(if (anyFolded) R.string.open_all else R.string.fold_all), onClick = ::foldAll)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TalkBar(title: String, list: LazyListState, story: Story?, reply: Long, store: Store, nav: Nav, ready: Boolean) {
    val context = LocalContext.current
    val past by remember { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 160 } }
    val shown by animateFloatAsState(if (past && ready) 1f else 0f, MaterialTheme.motionScheme.fastEffectsSpec(), label = "title")
    Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            BarButton(AppIcons.Back, stringResource(R.string.back), colors = IconButtonDefaults.iconButtonColors(containerColor = LocalPaint.current.field)) { nav.back() }
            Text(title, Modifier.weight(1f).padding(horizontal = 12.dp).graphicsLayer { alpha = shown }, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (story != null) {
                BarButton(AppIcons.Share, stringResource(R.string.share)) {
                    val link = "https://news.ycombinator.com/item?id=${if (reply != 0L) reply else story.id}"
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link)
                    if (story.title.isNotEmpty()) send.putExtra(Intent.EXTRA_SUBJECT, story.title)
                    context.startActivity(Intent.createChooser(send, null))
                }
                if (story.title.isNotEmpty()) {
                    val saved = store.isSaved(story.id)
                    IconToggleButton(
                        saved, { store.toggleSaved(story) }, shapes = IconButtonDefaults.toggleableShapes(),
                        colors = IconButtonDefaults.iconToggleButtonColors(checkedContainerColor = MaterialTheme.colorScheme.primary, checkedContentColor = MaterialTheme.colorScheme.onPrimary),
                    ) { Icon(if (saved) AppIcons.BookmarkFilled else AppIcons.Bookmark, stringResource(if (saved) R.string.unsave else R.string.save)) }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(10.dp).padding(horizontal = 8.dp)) {
            if (ready) LinearWavyProgressIndicator(
                progress = { readSoFar(list) },
                Modifier.fillMaxWidth().graphicsLayer { alpha = shown }.semantics { contentDescription = "" },
                trackColor = LocalPaint.current.field,
            )
        }
    }
}

private fun readSoFar(list: LazyListState): Float {
    if (!list.canScrollForward) return 1f
    val info = list.layoutInfo
    val seen = info.visibleItemsInfo
    val top = seen.firstOrNull() ?: return 0f
    val before = top.index + list.firstVisibleItemScrollOffset / top.size.coerceAtLeast(1).toFloat()
    return (before / (info.totalItemsCount - seen.size + 1).coerceAtLeast(1)).coerceIn(0f, 1f)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StoryHead(title: String, story: Story?, text: List<Block>, now: Long, whole: Boolean, ready: Boolean) {
    val links = LocalUriHandler.current
    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 8.dp).padding(top = 2.dp)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
            if (whole && story != null) {
                val points = pluralStringResource(R.plurals.points, story.points, story.points)
                val accent = LocalPaint.current.accentText
                Text(buildAnnotatedString {
                    withStyle(SpanStyle(color = accent, fontWeight = FontWeight.Bold)) { append(points) }
                    append(listOf("", story.by, age(story.time, now)).filterIndexed { i, s -> i == 0 || s.isNotEmpty() }.joinToString(" · "))
                }, Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                if (story.url.isNotEmpty()) Button(
                    { links.openUri(story.url) }, shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp).heightIn(min = 58.dp), contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp),
                ) {
                    Text(stringResource(R.string.read_on, story.site), Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Icon(AppIcons.OpenInNew, null)
                }
            } else if (!whole && !story?.title.isNullOrEmpty()) {
                Text(story!!.title, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (whole && text.isNotEmpty()) Box(Modifier.fillMaxWidth().padding(top = 16.dp).background(LocalPaint.current.card, RoundedCornerShape(26.dp)).padding(18.dp)) { Blocks(text) }
        if (whole && story != null) Text(
            if (ready && story.comments == 0) stringResource(R.string.no_comments) else pluralStringResource(R.plurals.comments, story.comments, story.comments),
            Modifier.padding(start = 8.dp, top = 22.dp, bottom = 2.dp).semantics { heading() }, style = MaterialTheme.typography.headlineSmall,
        ) else Box(Modifier.height(10.dp))
    }
}

private val STEP = 16.dp

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CommentRow(line: Line, poster: String, now: Long, modifier: Modifier, onFold: () -> Unit, onRail: (Int) -> Unit, onDeep: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val comment = line.comment
    val rails = listOf(c.outlineVariant, c.primary, c.tertiary)
    val top = if (line.first) 26.dp else 0.dp
    val bottom = if (line.last) 26.dp else 0.dp
    val rail by rememberUpdatedState(onRail)
    val fromRight = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        modifier.fillMaxWidth().padding(top = if (line.first) 8.dp else 0.dp).clip(RoundedCornerShape(top, top, bottom, bottom)).background(LocalPaint.current.card)
            .drawBehind {
                val wide = 3.dp.toPx()
                line.rails.forEachIndexed { i, part ->
                    val x = STEP.toPx() * (i + 1)
                    val from = if (part == Rail.START || part == Rail.ONLY) 4.dp.toPx() else -wide
                    val to = size.height - if (part == Rail.END || part == Rail.ONLY) 8.dp.toPx() else -wide
                    drawRoundRect(rails[(i + 1) % 3], Offset(if (fromRight) size.width - x - wide else x, from), Size(wide, to - from), CornerRadius(wide / 2))
                }
            },
    ) {
        if (line.depth > 0) Box(Modifier.matchParentSize()) {
            Box(Modifier.fillMaxHeight().width(STEP * (line.depth + 1)).pointerInput(line.depth) {
                detectTapGestures { at ->
                    val x = if (fromRight) size.width - at.x else at.x
                    rail(railAt(x / STEP.toPx(), line.depth))
                }
            })
        }
        Column(Modifier.fillMaxWidth().padding(start = STEP * (line.depth + 1) - 8.dp, end = 8.dp, top = if (line.first) 4.dp else 0.dp, bottom = if (line.last) 8.dp else 0.dp)) {
            val turn by animateFloatAsState(if (line.folded) 0f else 180f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "arrow")
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = stringResource(if (line.folded) R.string.unfold else R.string.fold), onClick = onFold)
                    .heightIn(min = 44.dp).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(Modifier.weight(1f), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Text(comment.by.ifEmpty { stringResource(R.string.deleted) }, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (comment.by == poster && poster.isNotEmpty()) {
                    val op = stringResource(R.string.op_long)
                    Text(
                        stringResource(R.string.op), Modifier.semantics { contentDescription = op }.background(c.tertiaryContainer, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp),
                        color = c.onTertiaryContainer, style = MaterialTheme.typography.labelMedium,
                    )
                }
                Text(age(comment.time, now), color = c.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                if (line.folded && comment.total > 0) {
                    val hidden = pluralStringResource(R.plurals.hidden_replies, comment.total, comment.total)
                    Text(
                        "+${comment.total}", Modifier.semantics { contentDescription = hidden }.background(c.primaryContainer, CircleShape).padding(horizontal = 10.dp, vertical = 3.dp),
                        color = c.onPrimaryContainer, style = MaterialTheme.typography.labelMedium,
                    )
                }
                Icon(AppIcons.Expand, null, Modifier.size(22.dp).rotate(turn), tint = c.onSurfaceVariant)
            }
            if (line.folded) {
                if (comment.start.isNotEmpty()) Text(comment.start, Modifier.padding(start = 8.dp, end = 8.dp, bottom = 10.dp), color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                Blocks(comment.blocks, Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp))
                if (line.deep) Button(
                    onDeep, shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(start = 8.dp, bottom = 10.dp).heightIn(min = 44.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.tertiaryContainer, contentColor = c.onTertiaryContainer), contentPadding = PaddingValues(horizontal = 16.dp),
                ) {
                    Icon(AppIcons.Reply, null, Modifier.padding(end = 8.dp).size(20.dp))
                    Text(pluralStringResource(R.plurals.more_replies, comment.total, comment.total))
                }
            }
        }
    }
}

@Composable
private fun Blocks(blocks: List<Block>, modifier: Modifier = Modifier) {
    if (blocks.isEmpty()) return
    val link = MaterialTheme.colorScheme.tertiary
    val style = MaterialTheme.typography.bodyLarge
    SelectionContainer(modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (b in blocks) when (b) {
                is Block.Text -> {
                    val text = remember(b, link) { marked(b, TextLinkStyles(SpanStyle(color = link, textDecoration = TextDecoration.Underline))) }
                    if (b.quote) Text(
                        text, Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(4.dp, 14.dp, 14.dp, 14.dp)).padding(horizontal = 13.dp, vertical = 9.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = style,
                    ) else Text(text, style = style)
                }
                is Block.Code -> Text(
                    b.text,
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp)).horizontalScroll(rememberScrollState()).padding(12.dp),
                    style = style.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 19.sp), softWrap = false,
                )
            }
        }
    }
}

private fun marked(b: Block.Text, links: TextLinkStyles): AnnotatedString = buildAnnotatedString {
    append(b.text)
    for (m in b.marks) {
        if (m.url != null) addLink(LinkAnnotation.Url(m.url, links), m.from, m.to)
        else addStyle(SpanStyle(fontStyle = FontStyle.Italic), m.from, m.to)
    }
}
