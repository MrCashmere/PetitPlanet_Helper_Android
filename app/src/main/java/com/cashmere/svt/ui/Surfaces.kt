package com.cashmere.svt.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.cashmere.svt.model.*
import kotlinx.coroutines.delay

val Int.c get() = Color(this)
val LocalTokens = compositionLocalOf { ExpressiveTokens(Accent(), false) }
val palette: ExpressiveTokens @Composable get() = LocalTokens.current
val LocalCanvasActive = compositionLocalOf { true }

@Composable
private fun animatedTokens(target: ExpressiveTokens): ExpressiveTokens {
    val primary by animateColorAsState(target.primary.c, M3EMotion.slowEffects(), label = "primary")
    val background by animateColorAsState(target.pageBackground.c, M3EMotion.slowEffects(), label = "background")
    val container by animateColorAsState(target.primaryContainer.c, M3EMotion.slowEffects(), label = "primaryContainer")
    val onContainer by animateColorAsState(target.onPrimaryContainer.c, M3EMotion.slowEffects(), label = "onPrimaryContainer")
    val outline by animateColorAsState(target.outlineSoft.c, M3EMotion.slowEffects(), label = "outlineSoft")
    return remember(target, primary, background, container, onContainer, outline) {
        target.copy(primary = primary.toArgb(), pageBackground = background.toArgb(), primaryContainer = container.toArgb(),
            onPrimaryContainer = onContainer.toArgb(), outlineSoft = outline.toArgb())
    }
}

@Composable
fun ValleyTheme(accent: Accent, preferencesLoaded: Boolean, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val target = remember(accent.hex, accent.key == "custom", dark) { ExpressiveTokens(accent, dark) }
    // Mount the animations at the first persisted color, including when it equals the startup default.
    val p = if (preferencesLoaded) key(dark) { animatedTokens(target) } else target
    val scheme = remember(p) {
        (if (dark) darkColorScheme() else lightColorScheme()).copy(primary=p.primary.c,
            onPrimary=p.onPrimary.c, primaryContainer=p.primaryContainer.c, onPrimaryContainer=p.onPrimaryContainer.c,
            background=p.pageBackground.c, surface=p.cardSurface.c, onSurface=p.textPrimary.c,
            onBackground=p.textPrimary.c, onSurfaceVariant=p.textSecondary.c, outlineVariant=p.outlineSoft.c)
    }
    CompositionLocalProvider(LocalTokens provides p) { MaterialTheme(colorScheme=scheme, content=content) }
}

@Composable
fun Label(text: String, size: Int = 14, color: Color = palette.textPrimary.c,
          weight: FontWeight = FontWeight.Normal, modifier: Modifier = Modifier, mono: Boolean = false) {
    Text(text, modifier, color=color, fontSize=size.sp, lineHeight=(size * 1.30f).sp, fontWeight=weight,
        fontFamily=if (mono) FontFamily.Monospace else null)
}

@Composable
fun SolidCard(modifier: Modifier = Modifier, corners: Int = 14, padding: Int = 12,
              onClick: (() -> Unit)? = null, customShape: Shape? = null,
              content: @Composable ColumnScope.() -> Unit) {
    val shape = customShape ?: remember(corners) { RoundedCornerShape(corners.dp) }
    val outline = palette.outlineSoft.c
    val surface = if (onClick == null) {
        modifier.clip(shape).border(1.dp, outline, shape)
    } else {
        val source = remember { MutableInteractionSource() }
        val pressed by source.collectIsPressedAsState()
        val press by animateFloatAsState(if (pressed) 1f else 0f, M3EMotion.fastSpatial(), label = "cardPress")
        val borderColor by animateColorAsState(if (pressed) palette.primary.c.copy(alpha = .42f) else outline,
            M3EMotion.fastEffects(), label = "cardOutline")
        modifier.clickable(source, indication = null, onClick = onClick).graphicsLayer {
            scaleX = 1f - .025f * press
            scaleY = scaleX
        }.clip(shape).drawWithCache {
            val edge = shape.createOutline(size, layoutDirection, this)
            val stroke = Stroke(2.dp.toPx()) // Clipping leaves the inner 1dp of the stroke.
            onDrawWithContent {
                drawContent()
                drawOutline(edge, borderColor, style = stroke)
            }
        }
    }
    Column(surface.background(palette.cardSurface.c)
        .padding(padding.dp),verticalArrangement=Arrangement.spacedBy(7.dp),content=content)
}

@Composable
fun ExpressiveBentoCard(single: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit,
                        content: @Composable ColumnScope.() -> Unit) =
    SolidCard(modifier = modifier, corners = if (single) 28 else 26, padding = if (single) 18 else 14,
        onClick = onClick, content = content)

@Composable
fun Pill(label: String, selected: Boolean = false, ink: Color = if (selected) palette.onPrimary.c else palette.textSecondary.c,
         fill: Color = if (selected) palette.primary.c else palette.subtlePillFill.c, size: Int = 13,
         bold: Boolean = false, modifier: Modifier = Modifier, icon: Symbol? = null, onClick: (() -> Unit)? = null) {
    val targetCorner = if (selected) 10.dp else 20.dp
    val corner: Dp
    val surface: Color
    val foreground: Color
    val pill: Modifier
    if (onClick == null) {
        corner = targetCorner
        surface = fill
        foreground = ink
        pill = modifier
    } else {
        val source = remember { MutableInteractionSource() }
        val pressed by source.collectIsPressedAsState()
        val scale by animateFloatAsState(if (pressed) .94f else 1f, M3EMotion.fastSpatial(), label = "pillPress")
        corner = animateDpAsState(targetCorner, M3EMotion.fastSpatial(), label = "pillShape").value
        surface = animateColorAsState(fill, M3EMotion.fastEffects(), label = "pillFill").value
        foreground = animateColorAsState(ink, M3EMotion.fastEffects(), label = "pillInk").value
        pill = modifier.clickable(source, indication = null, onClick = onClick).graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
    }
    Row(pill.clip(RoundedCornerShape(corner.coerceAtLeast(0.dp))).background(surface)
        .padding(horizontal = 10.dp, vertical = if (onClick == null) 4.dp else 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
        if (label.isNotEmpty()) Label(label, size, foreground, if (bold) FontWeight.Bold else FontWeight.Medium)
        if (icon != null) M3Icon(icon, foreground, Modifier.size(size.dp))
    }
}

@Composable
fun MorphingCopyButton(label: String, modifier: Modifier = Modifier, prominent: Boolean = false, copy: () -> Boolean) {
    var success by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    LaunchedEffect(revision) { if (success) { delay(1250); success = false } }
    val p = palette
    val fill by animateColorAsState(when {
        success -> p.meadowContainer.c
        prominent -> p.primary.c
        else -> p.primaryContainer.c
    }, M3EMotion.fastEffects(), label = "copyFill")
    val ink by animateColorAsState(when {
        success -> p.pair("26583B", "BCEFD0").c
        prominent -> p.onPrimary.c
        else -> p.onPrimaryContainer.c
    }, M3EMotion.fastEffects(), label = "copyInk")
    val corner by animateDpAsState(if (success) 10.dp else 20.dp, M3EMotion.fastSpatial(), label = "copyShape")
    Box(modifier.clip(RoundedCornerShape(corner.coerceAtLeast(0.dp))).background(fill)
        .clickable(remember { MutableInteractionSource() }, null, role = androidx.compose.ui.semantics.Role.Button) {
            if (copy()) { success = true; revision++ }
        }.animateContentSize(M3EMotion.fastSpatial()).padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center) {
        AnimatedContent(success, transitionSpec = {
            (scaleIn(M3EMotion.fastSpatial(), .9f) + fadeIn(M3EMotion.defaultEffects())) togetherWith
                fadeOut(M3EMotion.fastEffects()) using null
        }, label = "copyConfirmation") { copied ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (copied) M3Icon(Symbol.Check, ink, Modifier.size(16.dp))
                Label(if (copied) "已复制" else label, 13, ink, FontWeight.Medium)
            }
        }
    }
}

@Composable
fun Rarity(label: String, rarity: String = label) {
    val (ink,fill) = palette.rarity(rarity)
    Pill(label,ink=ink.c,fill=fill.c,size=12)
}
@Composable
fun ChipStrip(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp),
        verticalAlignment=Alignment.CenterVertically,content=content)
}
@Composable
fun Choices(options: List<String>, active: String, choose: (String) -> Unit) {
    ChipStrip { options.forEach { Pill(it,it == active) { choose(it) } } }
}

@Composable
fun InfoRow(name: String,value: String) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Label(name,13,palette.textSecondary.c,modifier=Modifier.widthIn(min=60.dp))
        Spacer(Modifier.weight(1f))
        Label(value,14,modifier=Modifier.weight(3f,fill=false))
    }
}
