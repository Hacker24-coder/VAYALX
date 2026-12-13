package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.delay

/**
 * Directional horizontal slide + subtle fade transition used across all four VAYALX portals,
 * sub-sections, and multi-step onboarding so every screen switch glides smoothly like Swiggy.
 */
@Composable
fun <T> SwiggyDirectionalTabHost(
    targetState: T,
    indexOf: (T) -> Int,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit
) {
    AnimatedContent(
        targetState = targetState,
        modifier = modifier,
        transitionSpec = {
            val forward = indexOf(targetState) >= indexOf(initialState)
            val duration = 220
            if (forward) {
                (slideInHorizontally(
                    animationSpec = tween(duration, easing = FastOutSlowInEasing),
                    initialOffsetX = { fullWidth -> (fullWidth * 0.16f).toInt() }
                ) + fadeIn(animationSpec = tween(duration))) togetherWith
                    (slideOutHorizontally(
                        animationSpec = tween(duration, easing = FastOutSlowInEasing),
                        targetOffsetX = { fullWidth -> -(fullWidth * 0.12f).toInt() }
                    ) + fadeOut(animationSpec = tween(160)))
            } else {
                (slideInHorizontally(
                    animationSpec = tween(duration, easing = FastOutSlowInEasing),
                    initialOffsetX = { fullWidth -> -(fullWidth * 0.16f).toInt() }
                ) + fadeIn(animationSpec = tween(duration))) togetherWith
                    (slideOutHorizontally(
                        animationSpec = tween(duration, easing = FastOutSlowInEasing),
                        targetOffsetX = { fullWidth -> (fullWidth * 0.12f).toInt() }
                    ) + fadeOut(animationSpec = tween(160)))
            }.using(SizeTransform(clip = false))
        },
        label = "swiggy_directional_tab_host"
    ) { state ->
        content(state)
    }
}

/**
 * Spring-animated vertical digit/text counter transition for prices, kg badges, and KPI counters.
 */
@Composable
fun SwiggyAnimatedCounterText(
    targetText: String,
    modifier: Modifier = Modifier,
    content: @Composable (String) -> Unit
) {
    AnimatedContent(
        targetState = targetText,
        modifier = modifier,
        transitionSpec = {
            ContentTransform(
                targetContentEnter = slideInVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    initialOffsetY = { it / 2 }
                ) + fadeIn(tween(140)),
                initialContentExit = slideOutVertically(
                    animationSpec = tween(120),
                    targetOffsetY = { -it / 2 }
                ) + fadeOut(tween(100))
            ).using(SizeTransform(clip = false))
        },
        label = "swiggy_counter_roll"
    ) { text ->
        content(text)
    }
}

/**
 * Spring bounce morph used for Swiggy's signature ADD <-> [- N kg +] pill transition.
 */
@Composable
fun <T> SwiggyStepperMorph(
    targetState: T,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit
) {
    AnimatedContent(
        targetState = targetState,
        modifier = modifier,
        transitionSpec = {
            (scaleIn(
                initialScale = 0.88f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            ) + fadeIn(tween(140))) togetherWith
                (scaleOut(
                    targetScale = 0.90f,
                    animationSpec = tween(110)
                ) + fadeOut(tween(110)))
        },
        label = "swiggy_stepper_morph"
    ) { state ->
        content(state)
    }
}

/**
 * Gentle upward spring entrance for hero banners, confirmation cards, and onboarding headers.
 */
@Composable
fun SwiggyEntranceReveal(
    delayMillis: Long = 0L,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    var visible by remember { mutableStateOf(delayMillis == 0L) }
    LaunchedEffect(delayMillis) {
        if (delayMillis > 0L) {
            delay(delayMillis)
            visible = true
        }
    }
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(tween(240)) + slideInVertically(
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            ),
            initialOffsetY = { 24 }
        )
    ) {
        content()
    }
}

/**
 * Tactile spring scale feedback on touch down, giving Swiggy buttons and cards physical responsiveness.
 */
fun Modifier.swiggyPressScale(pressedScale: Float = 0.97f): Modifier = composed {
    var isPressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "swiggy_press_scale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .pointerInput(Unit) {
            while (true) {
                awaitPointerEventScope {
                    awaitFirstDown(requireUnconsumed = false)
                    isPressed = true
                    waitForUpOrCancellation()
                    isPressed = false
                }
            }
        }
}
