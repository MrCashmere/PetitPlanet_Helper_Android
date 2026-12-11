package com.cashmere.svt.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer

object M3EMotion {
    fun <T> fastSpatial() = spring<T>(dampingRatio = .62f, stiffness = 800f)
    fun <T> defaultSpatial() = spring<T>(dampingRatio = .80f, stiffness = 380f)
    fun <T> slowSpatial() = spring<T>(dampingRatio = .82f, stiffness = 220f)
    fun <T> fastEffects() = spring<T>(dampingRatio = 1f, stiffness = 3800f)
    fun <T> defaultEffects() = spring<T>(dampingRatio = 1f, stiffness = 1600f)
    fun <T> slowEffects() = spring<T>(dampingRatio = 1f, stiffness = 800f)
}

fun LazyItemScope.animatedRow() = Modifier.animateItem(
    fadeInSpec = M3EMotion.defaultEffects(), placementSpec = M3EMotion.defaultSpatial(), fadeOutSpec = M3EMotion.fastEffects()
)

@Composable
fun SearchContainer(visible: Boolean, content: @Composable () -> Unit) {
    val anchor = TransformOrigin(.5f, .92f)
    AnimatedVisibility(visible,
        enter = scaleIn(M3EMotion.slowSpatial(), .90f, anchor) +
            slideInVertically(M3EMotion.slowSpatial()) { it / 12 } + fadeIn(M3EMotion.defaultEffects()),
        exit = scaleOut(M3EMotion.defaultSpatial(), .92f, anchor) +
            slideOutVertically(M3EMotion.defaultSpatial()) { it / 14 } + fadeOut(M3EMotion.fastEffects())
    ) {
        // Animate the last drawn search frame while the page underneath handles new input.
        val layer = rememberGraphicsLayer()
        Box(Modifier.fillMaxSize().drawWithContent {
            if (visible) layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
        }) {
            if (visible) Box(Modifier.fillMaxSize().modalInput()) { content() }
        }
    }
}

@Composable
fun ChangingCount(value: String, content: @Composable (String) -> Unit) {
    AnimatedContent(value, transitionSpec = {
        fadeIn(M3EMotion.defaultEffects()) togetherWith fadeOut(M3EMotion.fastEffects())
    }, label = "count") { content(it) }
}
