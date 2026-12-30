package com.sprvnp.hnreader.ui

import android.widget.Toast
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DrawerDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.sprvnp.hnreader.R
import com.sprvnp.hnreader.data.Store
import com.sprvnp.hnreader.data.Story
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

data class Screen(val depth: Int, val talk: Long = 0, val reply: Long = 0)

@Stable
class Nav(private val store: Store, open: List<Screen> = listOf(Screen(0))) {
    val pile = mutableStateListOf<Screen>().apply { addAll(open) }
    val top get() = pile.last()
    val beneath get() = pile.getOrNull(pile.size - 2)

    fun open(story: Story) {
        store.talk(story.id, story)
        store.markRead(story.id)
        push(story.id, 0)
    }

    fun open(id: Long) = push(id, 0)
    fun openReplies(talk: Long, reply: Long) = push(talk, reply)
    fun back() { if (pile.size > 1) pile.removeAt(pile.lastIndex) }

    private fun push(talk: Long, reply: Long) {
        if (top.talk != talk || top.reply != reply) pile += Screen(pile.size, talk, reply)
    }

    companion object {
        fun saver(store: Store) = listSaver<Nav, Long>(
            save = { nav -> nav.pile.flatMap { listOf(it.talk, it.reply) } },
            restore = { all -> Nav(store, all.chunked(2).mapIndexed { i, (talk, reply) -> Screen(i, talk, reply) }) },
        )
    }
}

private val ITEM = Regex("""https?://news\.ycombinator\.com/item\?id=(\d{1,15})\b.*""")

@Composable
fun ReaderApp(store: Store) {
    val nav = rememberSaveable(saver = Nav.saver(store)) { Nav(store) }
    val context = LocalContext.current
    val words = LocalResources.current
    val links = remember(nav, context) {
        object : UriHandler {
            override fun openUri(uri: String) {
                val id = ITEM.matchEntire(uri)?.groupValues?.get(1)?.toLongOrNull()
                if (id != null) nav.open(id)
                else if (!openPage(context, uri)) Toast.makeText(context, R.string.no_browser, Toast.LENGTH_LONG).show()
            }
        }
    }
    LaunchedEffect(Unit) {
        for (x in store.refreshFailed) Toast.makeText(context, words.getString(R.string.refresh_failed), Toast.LENGTH_LONG).show()
    }
    ReaderTheme(store) {
        CompositionLocalProvider(LocalUriHandler provides links) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { Screens(nav, store) }
        }
    }
}

@Composable
private fun Screens(nav: Nav, store: Store) {
    val top = nav.top
    val screens = remember { SeekableTransitionState(top) }
    val transition = rememberTransition(screens, label = "screen")
    var backSwipe by remember { mutableStateOf(false) }
    var swiping by remember { mutableStateOf(false) }
    var fromRight by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val states = rememberSaveableStateHolder()

    val open = nav.pile.toSet()
    val known = remember { open.toMutableSet() }
    remember(open) {
        (open - known).forEach { states.removeState(it.toString()) }
        known += open
        open
    }
    LaunchedEffect(open, transition.isRunning) {
        if (transition.isRunning) return@LaunchedEffect
        (known - open).forEach { states.removeState(it.toString()) }
        known.retainAll(open)
    }

    LaunchedEffect(top) {
        if (swiping) return@LaunchedEffect
        screens.animateTo(top)
        backSwipe = false
    }

    PredictiveBackHandler(enabled = nav.beneath != null) { progress ->
        val current = nav.top
        val previous = nav.beneath ?: Screen(0)
        swiping = true
        try {
            if (screens.currentState != current || screens.targetState != current) {
                screens.snapTo(current)
                repeat(2) { withFrameNanos { } }
            }
            backSwipe = true
            var first = true
            progress.collect { event ->
                if (first) fromRight = event.swipeEdge == BackEventCompat.EDGE_RIGHT
                first = false
                screens.seekTo(event.progress * BACK_GESTURE_SHARE, previous)
            }
            swiping = false
            if (nav.top == current) nav.back()
            else scope.launch {
                screens.animateTo(nav.top)
                backSwipe = false
            }
        } catch (e: CancellationException) {
            swiping = false
            scope.launch {
                screens.animateTo(nav.top)
                backSwipe = false
            }
            throw e
        }
    }

    val slide = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val fadeInSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val fadeOutSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    transition.AnimatedContent(
        transitionSpec = {
            if (targetState.depth > initialState.depth) {
                (slideInHorizontally(slide) { it / 4 } + fadeIn(fadeInSpec)) togetherWith
                    (slideOutHorizontally(slide) { -it / 4 } + fadeOut(fadeOutSpec))
            } else {
                backTransform(fromRight = backSwipe && fromRight)
            }.apply { targetContentZIndex = targetState.depth.toFloat() }
        },
    ) { screen ->
        val leaving = this.transition.targetState != EnterExitState.Visible
        val goingBack = transition.targetState.depth < transition.currentState.depth
        Box(Modifier.fillMaxSize().then(if (leaving && goingBack) Modifier.clip(BackCardShape) else Modifier)) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                states.SaveableStateProvider(screen.toString()) {
                    if (screen.talk == 0L) TabsScreen(store, nav) else TalkScreen(screen, store, nav)
                }
            }
            if (leaving) Box(Modifier.matchParentSize().pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                }
            })
            BackScrim(goingBack)
        }
    }
}

private fun backTransform(fromRight: Boolean): ContentTransform {
    val t = BACK_MILLIS
    val dir = if (fromRight) -1 else 1
    return EnterTransition.None togetherWith
        (scaleOut(tween(t, easing = LinearEasing), targetScale = 0.8f) +
            slideOutHorizontally(tween(t, easing = LinearEasing)) { dir * it / 5 } +
            fadeOut(tween(t / 3, delayMillis = t * 2 / 3)))
}

private const val BACK_MILLIS = 300

private const val BACK_GESTURE_SHARE = 0.5f

private val BackCardShape = RoundedCornerShape(20.dp)

@Composable
private fun AnimatedContentScope.BackScrim(goingBack: Boolean) {
    val color = DrawerDefaults.scrimColor
    val amount by transition.animateFloat(
        transitionSpec = { keyframes { durationMillis = BACK_MILLIS; 1f at (BACK_MILLIS * BACK_GESTURE_SHARE).toInt() } },
        label = "backScrim",
    ) { state -> if (state == EnterExitState.PreEnter && goingBack) 1f else 0f }
    if (amount > 0f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = amount }.background(color))
}
