package com.lingion.flsurfing.ui.component

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment

/**
 * M3 Expressive default spatial spring without the decorative bounce.
 * Thumb motion is frequent and utility focused, so it uses damping 1.0 / stiffness 380.
 */
val SleepyThumbSpring = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMedium,
)

/** Expansion is a spatial change; opacity is a non-bouncy effects change. */
@Composable
fun sleepyExpandTransition(): EnterTransition {
    val motion = MaterialTheme.motionScheme
    return expandVertically(
        animationSpec = motion.defaultSpatialSpec(),
        expandFrom = Alignment.Top,
    ) + fadeIn(animationSpec = motion.defaultEffectsSpec())
}

@Composable
fun sleepyCollapseTransition(): ExitTransition {
    val motion = MaterialTheme.motionScheme
    return shrinkVertically(
        animationSpec = motion.defaultSpatialSpec(),
        shrinkTowards = Alignment.Top,
    ) + fadeOut(animationSpec = motion.fastEffectsSpec())
}


/** Shared small-state transitions for custom controls. */
@Composable
fun sleepySpatialSpec() = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()

@Composable
fun sleepyEffectsSpec() = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

@Composable
fun sleepyFastEffectsSpec() = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
