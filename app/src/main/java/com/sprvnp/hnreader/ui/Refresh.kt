package com.sprvnp.hnreader.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.sprvnp.hnreader.R
import kotlinx.coroutines.awaitCancellation
import kotlin.coroutines.coroutineContext
import kotlin.math.ceil

@OptIn(ExperimentalMaterial3Api::class)
@Stable
class Pull : PullToRefreshState {
    private val pulled = Animatable(0f)
    override val distanceFraction get() = pulled.value
    override val isAnimating get() = pulled.isRunning
    override suspend fun animateToThreshold() = letGo()
    override suspend fun animateToHidden() = letGo()
    override suspend fun snapTo(targetValue: Float) { pulled.snapTo(targetValue) }
    private suspend fun letGo() { pulled.animateTo(0f, spring(0.7f, Spring.StiffnessMediumLow)) }

    val angle get() = distanceFraction.coerceIn(0f, 1.4f) * 290f
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefreshBox(pull: Pull, refreshing: Boolean, onRefresh: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    PullToRefreshBox(refreshing, onRefresh, Modifier.fillMaxSize().clipToBounds(), pull, indicator = {}) {
        Box(Modifier.fillMaxSize().graphicsLayer { translationY = pull.distanceFraction.coerceIn(0f, 2f) * 52.dp.toPx() }, content = content)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RefreshButton(pull: Pull, refreshing: Boolean, onRefresh: () -> Unit) {
    val spin = remember { Animatable(0f) }
    LaunchedEffect(refreshing) {
        if (refreshing) {
            spin.snapTo(pull.angle)
            if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) awaitCancellation()
            while (true) spin.animateTo(spin.value + 360f, tween(850, easing = LinearEasing))
        } else if (spin.value != 0f) {
            spin.animateTo(ceil(spin.value / 360f) * 360f, tween(380, easing = FastOutSlowInEasing))
            spin.snapTo(0f)
        }
    }
    val far by remember(pull) { derivedStateOf { pull.distanceFraction >= 1f } }
    val lit = refreshing || far
    val fill by animateFloatAsState(if (lit) 1f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "fill")
    val ink by animateColorAsState(if (lit) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, MaterialTheme.motionScheme.fastEffectsSpec(), label = "ink")
    val turned = { if (refreshing || spin.value != 0f) spin.value else pull.angle }
    val busy = stringResource(R.string.refreshing)
    IconButton(onRefresh, shapes = IconButtonDefaults.shapes(), modifier = Modifier.semantics { if (refreshing) stateDescription = busy }) {
        Box(Modifier.size(40.dp), Alignment.Center) {
            Box(
                Modifier.matchParentSize().graphicsLayer {
                    alpha = fill.coerceIn(0f, 1f)
                    scaleX = 0.65f + 0.35f * fill
                    scaleY = scaleX
                    rotationZ = turned() / 4
                }.background(MaterialTheme.colorScheme.primary, MaterialShapes.Cookie9Sided.toShape()),
            )
            Icon(AppIcons.Refresh, stringResource(R.string.refresh), Modifier.graphicsLayer { rotationZ = turned() }, tint = ink)
        }
    }
}
