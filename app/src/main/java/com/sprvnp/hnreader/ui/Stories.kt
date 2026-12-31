package com.sprvnp.hnreader.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sprvnp.hnreader.R
import com.sprvnp.hnreader.data.Feed
import com.sprvnp.hnreader.data.Hn
import com.sprvnp.hnreader.data.Store
import com.sprvnp.hnreader.data.Story
import com.sprvnp.hnreader.data.Theme
import com.sprvnp.hnreader.data.age
import kotlinx.coroutines.launch

private enum class Tab(val label: Int, val icon: ImageVector, val chosen: ImageVector) {
    STORIES(R.string.tab_stories, AppIcons.Home, AppIcons.HomeFilled),
    SEARCH(R.string.tab_search, AppIcons.Search, AppIcons.Search),
    SAVED(R.string.tab_saved, AppIcons.Bookmark, AppIcons.BookmarkFilled),
}

private val Feed.label get() = when (this) {
    Feed.TOP -> R.string.feed_top; Feed.NEW -> R.string.feed_new; Feed.BEST -> R.string.feed_best; Feed.ASK -> R.string.feed_ask; Feed.SHOW -> R.string.feed_show
}
private val Feed.title get() = when (this) {
    Feed.TOP -> R.string.title_top; Feed.NEW -> R.string.title_new; Feed.BEST -> R.string.title_best; Feed.ASK -> R.string.title_ask; Feed.SHOW -> R.string.title_show
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun TabsScreen(store: Store, nav: Nav) {
    var tab by rememberSaveable { mutableStateOf(Tab.STORIES) }
    var toTop by remember { mutableIntStateOf(0) }
    var themes by rememberSaveable { mutableStateOf(false) }
    val states = rememberSaveableStateHolder()
    val typing = WindowInsets.isImeVisible
    BackHandler(enabled = nav.pile.size == 1 && tab != Tab.STORIES) { tab = Tab.STORIES }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth().then(if (typing) Modifier else Modifier.consumeWindowInsets(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))), Alignment.TopCenter) {
            Box(Modifier.widthIn(max = PAGE_WIDTH)) {
                states.SaveableStateProvider(tab) {
                    when (tab) {
                        Tab.STORIES -> FeedsPage(store, nav, toTop) { themes = true }
                        Tab.SEARCH -> SearchPage(store, nav, toTop) { themes = true }
                        Tab.SAVED -> SavedPage(store, nav, toTop) { themes = true }
                    }
                }
            }
        }
        if (!typing) ShortNavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
            for (t in Tab.entries) ShortNavigationBarItem(
                selected = t == tab,
                onClick = { if (t == tab) toTop++ else tab = t },
                icon = { Icon(if (t == tab) t.chosen else t.icon, null) },
                label = { Text(stringResource(t.label), fontWeight = if (t == tab) FontWeight.Bold else null) },
            )
        }
    }
    if (themes) ThemeSheet(store) { themes = false }
}

val PAGE_WIDTH = 720.dp

@Composable
private fun Header(title: String, list: LazyListState, onTheme: () -> Unit, actions: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .heightIn(min = 72.dp).padding(start = 20.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            Modifier.weight(1f).semantics { heading() }.graphicsLayer {
                val scrolled = if (list.firstVisibleItemIndex > 0) 1f else (list.firstVisibleItemScrollOffset / 64.dp.toPx()).coerceIn(0f, 1f)
                scaleX = 1f - 0.34f * scrolled
                scaleY = scaleX
                transformOrigin = TransformOrigin(0f, 0.5f)
            },
            style = MaterialTheme.typography.displaySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        actions()
        BarButton(if (LocalPaint.current.dark) AppIcons.Light else AppIcons.Dark, stringResource(R.string.theme), onClick = onTheme)
    }
}

@Composable
private fun ToTop(list: LazyListState, signal: Int) {
    var handled by remember { mutableIntStateOf(signal) }
    LaunchedEffect(signal) { if (signal != handled) { handled = signal; list.animateScrollToItem(0) } }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FeedsPage(store: Store, nav: Nav, toTop: Int, onTheme: () -> Unit) {
    var feed by rememberSaveable { mutableStateOf(Feed.TOP) }
    val state = store.feed(feed)
    val states = rememberSaveableStateHolder()
    val scope = rememberCoroutineScope()
    LaunchedEffect(feed, store.visits) { state.start() }
    states.SaveableStateProvider(feed) {
        val list = rememberLazyListState()
        ToTop(list, toTop)
        val waiting = rememberLazyListState()
        var shown by remember { mutableIntStateOf(state.version) }
        LaunchedEffect(state.version) { if (state.version != shown) { shown = state.version; list.scrollToItem(0) } }
        val pull = remember { Pull() }
        Column(Modifier.fillMaxSize()) {
            Header(stringResource(feed.title), list, onTheme) {
                RefreshButton(pull, state.refreshing) { state.refresh() }
            }
            Choice(Feed.entries.map { it to stringResource(it.label) }, feed, Modifier.sides().padding(horizontal = 16.dp).padding(bottom = 10.dp)) {
                if (it == feed) scope.launch { list.animateScrollToItem(0) } else feed = it
            }
            RefreshBox(pull, state.refreshing, { state.refresh() }) {
                val lead = when (feed) {
                    Feed.TOP -> stringResource(R.string.first_top)
                    Feed.BEST -> stringResource(R.string.first_best)
                    else -> null
                }
                StoryList(state.stories, store, nav, if (state.loaded) list else waiting, lead) {
                    when {
                        state.failed -> item("failed") { Nothing(AppIcons.Offline, stringResource(R.string.stories_failed), stringResource(R.string.failed_about), again = { state.refresh() }) }
                        !state.loaded -> if (!state.looking) item("loading") { Loading() }
                        state.stories.isEmpty() && !state.hasMore -> item("none") { Nothing(AppIcons.Chat, stringResource(R.string.none_here), stringResource(R.string.none_here_about)) }
                        state.hasMore -> item("more") {
                            LaunchedEffect(state.stories.size, state.version) { state.more() }
                            Box(Modifier.fillMaxWidth().heightIn(min = 88.dp), Alignment.Center) {
                                if (state.moreFailed) TextButton(state::more) { Text(stringResource(R.string.try_again)) } else LoadingIndicator()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchPage(store: Store, nav: Nav, toTop: Int, onTheme: () -> Unit) {
    val state = store.search
    val list = rememberLazyListState()
    val focus = LocalFocusManager.current
    ToTop(list, toTop)
    LaunchedEffect(store.visits) { state.start() }
    var shown by rememberSaveable { mutableStateOf(state.foundFor) }
    LaunchedEffect(state.foundFor) { if (state.foundFor != shown) { shown = state.foundFor; list.scrollToItem(0) } }
    LaunchedEffect(list.isScrollInProgress) { if (list.isScrollInProgress) focus.clearFocus() }
    Column(Modifier.fillMaxSize().imePadding()) {
        Header(stringResource(R.string.tab_search), list, onTheme)
        val clear = Color.Transparent
        TextField(
            state.words, state::type,
            Modifier.fillMaxWidth().sides().padding(horizontal = 16.dp).padding(bottom = 10.dp),
            placeholder = { Text(stringResource(R.string.search_hint)) },
            leadingIcon = { Icon(AppIcons.Search, null) },
            trailingIcon = if (state.words.isEmpty()) null else ({ BarButton(AppIcons.Close, stringResource(R.string.clear)) { state.type("") } }),
            singleLine = true, shape = CircleShape,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = LocalPaint.current.card, unfocusedContainerColor = LocalPaint.current.card,
                focusedIndicatorColor = clear, unfocusedIndicatorColor = clear,
            ),
        )
        val found = state.found
        StoryList(if (state.failed || found == null) emptyList() else found, store, nav, list, top = {
            if (!state.failed && !found.isNullOrEmpty()) item("title") {
                val n = found.size
                Text(
                    when {
                        state.foundFor.isEmpty() -> stringResource(R.string.most_discussed)
                        n >= Hn.SEARCH_SIZE -> stringResource(R.string.found_many, n)
                        else -> pluralStringResource(R.plurals.found, n, n)
                    },
                    Modifier.padding(horizontal = 8.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge,
                )
            }
        }) {
            when {
                state.failed -> item("failed") { Nothing(AppIcons.Offline, stringResource(R.string.search_failed), stringResource(R.string.failed_about), again = state::again) }
                found == null -> if (!state.looking) item("loading") { Loading() }
                found.isEmpty() -> item("none") { Nothing(AppIcons.Search, stringResource(R.string.none_found), stringResource(R.string.none_found_about)) }
            }
        }
    }
}

@Composable
private fun SavedPage(store: Store, nav: Nav, toTop: Int, onTheme: () -> Unit) {
    val list = rememberLazyListState()
    ToTop(list, toTop)
    Column(Modifier.fillMaxSize()) {
        Header(stringResource(R.string.tab_saved), list, onTheme)
        StoryList(store.saved, store, nav, list) {
            if (store.saved.isEmpty()) item("none") { Nothing(AppIcons.BookmarkFilled, stringResource(R.string.none_saved), stringResource(R.string.none_saved_about)) }
        }
    }
}

@Composable
private fun Modifier.sides() = windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))

@Composable
private fun StoryList(stories: List<Story>, store: Store, nav: Nav, list: LazyListState, lead: String? = null, top: LazyListScope.() -> Unit = {}, end: LazyListScope.() -> Unit) {
    val now = System.currentTimeMillis() / 1000
    remember(stories) { if (list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0) list.requestScrollToItem(0) }
    LazyColumn(
        Modifier.fillMaxSize().sides(), list,
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        top()
        itemsIndexed(stories, key = { _, s -> s.id }, contentType = { i, _ -> lead != null && i == 0 }) { i, s ->
            if (lead != null && i == 0) TopCard(s, lead, now, read = s.id in store.read, Modifier.animateItem().padding(bottom = 6.dp)) { nav.open(s) }
            else StoryRow(s, now, read = s.id in store.read, first = i == if (lead != null) 1 else 0, last = i == stories.lastIndex, Modifier.animateItem()) { nav.open(s) }
        }
        end()
    }
}

@Composable
private fun TopCard(story: Story, label: String, now: Long, read: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed) 18.dp else 32.dp, MaterialTheme.motionScheme.fastSpatialSpec(), label = "corner")
    val c = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(corner.coerceAtLeast(0.dp))).background(c.primary).clickable(touch, ripple(), onClick = onClick)
            .heightIn(min = 208.dp).padding(start = 19.dp, end = 19.dp, top = 17.dp, bottom = 15.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            story.title, Modifier.padding(bottom = 14.dp).graphicsLayer { alpha = if (read) 0.7f else 1f },
            color = c.onPrimary, style = MaterialTheme.typography.headlineSmall.copy(lineHeight = 25.sp),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Points(story.points, pressed, c.onPrimary, c.primary)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(label, color = c.onPrimary, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                Text(
                    listOf(story.site, age(story.time, now)).filter { it.isNotEmpty() }.joinToString(" · "),
                    color = c.onPrimary, style = MaterialTheme.typography.bodySmall,
                )
            }
            val comments = pluralStringResource(R.plurals.comments, story.comments, story.comments)
            Row(
                Modifier.clearAndSetSemantics { contentDescription = comments }.background(c.onPrimary.copy(alpha = 0.14f), CircleShape).heightIn(min = 42.dp).padding(horizontal = 14.dp),
                Arrangement.spacedBy(7.dp), Alignment.CenterVertically,
            ) {
                Icon(AppIcons.Chat, null, Modifier.size(18.dp), tint = c.onPrimary)
                Text("${story.comments}", color = c.onPrimary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}

@Composable
private fun StoryRow(story: Story, now: Long, read: Boolean, first: Boolean, last: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val spring = MaterialTheme.motionScheme.fastSpatialSpec<androidx.compose.ui.unit.Dp>()
    val top by animateDpAsState(if (first || pressed) 26.dp else 8.dp, spring, label = "top")
    val bottom by animateDpAsState(if (last || pressed) 26.dp else 8.dp, spring, label = "bottom")
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(top.coerceAtLeast(0.dp), top.coerceAtLeast(0.dp), bottom.coerceAtLeast(0.dp), bottom.coerceAtLeast(0.dp)))
            .background(LocalPaint.current.card).clickable(touch, ripple(), onClick = onClick)
            .padding(start = 14.dp, end = 4.dp, top = 13.dp, bottom = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Points(story.points, pressed)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(story.title, style = MaterialTheme.typography.titleMedium, fontWeight = if (read) FontWeight.Normal else null, color = if (read) quiet else Color.Unspecified)
            Text(
                listOf(story.site, age(story.time, now)).filter { it.isNotEmpty() }.joinToString(" · "),
                Modifier.padding(top = 3.dp), color = quiet, style = MaterialTheme.typography.bodySmall,
            )
        }
        val comments = pluralStringResource(R.plurals.comments, story.comments, story.comments)
        Column(Modifier.widthIn(min = 52.dp).clearAndSetSemantics { contentDescription = comments }, horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(AppIcons.Chat, null, Modifier.size(20.dp), tint = quiet)
            Text("${story.comments}", Modifier.padding(top = 1.dp), color = quiet, style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp), maxLines = 1)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Points(points: Int, pressed: Boolean, only: Color? = null, onOnly: Color = Color.Unspecified) {
    val c = MaterialTheme.colorScheme
    val field = LocalPaint.current.field
    val (shape, fill, ink) = when {
        points < 50 -> Triple(MaterialShapes.Circle, c.surface, c.onSurfaceVariant)
        points < 150 -> Triple(MaterialShapes.Cookie4Sided, field, c.onSurface)
        points < 400 -> Triple(MaterialShapes.Cookie9Sided, c.primaryContainer, c.onPrimaryContainer)
        points < 800 -> Triple(MaterialShapes.Sunny, c.primary, c.onPrimary)
        else -> Triple(MaterialShapes.Cookie12Sided, c.primary, c.onPrimary)
    }
    val turn by animateFloatAsState(if (pressed) 45f else 0f, MaterialTheme.motionScheme.slowSpatialSpec(), label = "turn")
    val label = pluralStringResource(R.plurals.points, points, points)
    Box(Modifier.size(58.dp).clearAndSetSemantics { contentDescription = label }, Alignment.Center) {
        Box(Modifier.matchParentSize().graphicsLayer { rotationZ = turn }.background(only ?: fill, shape.toShape()))
        Text("$points", color = if (only != null) onOnly else ink, style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.5.sp), maxLines = 1, softWrap = false)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThemeSheet(store: Store, onClose: () -> Unit) {
    ModalBottomSheet(onClose, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 24.dp)) {
            Text(stringResource(R.string.theme), Modifier.padding(bottom = 10.dp), style = MaterialTheme.typography.headlineSmall)
            Choice(
                listOf(Theme.SYSTEM to stringResource(R.string.theme_system), Theme.LIGHT to stringResource(R.string.theme_light), Theme.DARK to stringResource(R.string.theme_dark)),
                store.theme, onPick = store::pick,
            )
        }
    }
}
