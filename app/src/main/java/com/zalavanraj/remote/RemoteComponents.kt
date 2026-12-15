package com.zalavanraj.remote

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class PremiumPalette(
    val bgTop: Color,
    val bgBottom: Color,
    val surfaceTop: Color,
    val surfaceBottom: Color,
    val borderLight: Color,
    val borderDark: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val accent: Color,
    val accentGlow: Color,
    val glowCore: Color,
    val powerRedTop: Color,
    val powerRedBottom: Color
)

val NightPalette = PremiumPalette(
    bgTop = Color(0xFF0D121C),
    bgBottom = Color(0xFF05080E),
    surfaceTop = Color(0xFF263042),
    surfaceBottom = Color(0xFF131924),
    borderLight = Color(0xFF42516E),
    borderDark = Color(0xFF090D14),
    textPrimary = Color(0xFFF8FAFC),
    textMuted = Color(0xFF94A3B8),
    accent = Color(0xFF38BDF8),
    accentGlow = Color(0xFF0284C7),
    glowCore = Color(0xFF7DD3FC),
    powerRedTop = Color(0xFFEF4444),
    powerRedBottom = Color(0xFF991B1B)
)

val WhitePalette = PremiumPalette(
    bgTop = Color(0xFFF4F7FC),
    bgBottom = Color(0xFFE0E7F2),
    surfaceTop = Color(0xFFFFFFFF),
    surfaceBottom = Color(0xFFD6E0EE),
    borderLight = Color(0xFFFFFFFF),
    borderDark = Color(0xFFB5C3D8),
    textPrimary = Color(0xFF0F172A),
    textMuted = Color(0xFF475569),
    accent = Color(0xFF0284C7),
    accentGlow = Color(0xFF0369A1),
    glowCore = Color(0xFF38BDF8),
    powerRedTop = Color(0xFFF87171),
    powerRedBottom = Color(0xFFDC2626)
)

class LayoutStore(context: Context) {
    private val prefs = context.getSharedPreferences("remote_layout_v1", Context.MODE_PRIVATE)
    val defaultSections = listOf("TOP", "DPAD", "NAV", "MEDIA", "OTT")
    val defaultTop = listOf("POWER", "SOURCE", "MUTE")
    val defaultNav = listOf("BACK", "HOME", "MENU")
    val defaultMedia = listOf("VOL", "PLAY", "CH")
    val defaultOtt = listOf("YOUTUBE", "JIOCINEMA", "NETFLIX", "PRIME")

    fun load(key: String, defaults: List<String>): List<String> {
        val raw = prefs.getString(key, null) ?: return defaults
        val list = raw.split(",").filter { it in defaults }
        return if (list.size == defaults.size) list else defaults
    }

    fun save(key: String, list: List<String>) {
        prefs.edit().putString(key, list.joinToString(",")).apply()
    }

    fun resetAll() {
        prefs.edit().clear().apply()
    }
}

@Composable
fun Button3D(
    palette: PremiumPalette,
    shape: Shape,
    soundEngine: SoundEngine,
    soundType: KeySoundType = KeySoundType.STANDARD,
    modifier: Modifier = Modifier,
    size: Dp? = null,
    customBrush: Brush? = null,
    glowColor: Color = palette.glowCore,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, tween(75), label = "btnScale")
    val glowAlpha by animateFloatAsState(if (pressed) 1f else 0f, tween(if (pressed) 40 else 280), label = "btnGlow")

    LaunchedEffect(pressed) {
        if (pressed) {
            soundEngine.play(soundType)
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    val baseMod = if (size != null) modifier.size(size) else modifier
    val borderBrush = if (glowAlpha > 0.05f) {
        Brush.verticalGradient(listOf(glowColor.copy(alpha = 0.95f), palette.accent.copy(alpha = 0.65f)))
    } else {
        Brush.verticalGradient(listOf(palette.borderLight, palette.borderDark))
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = baseMod
            .scale(scale)
            .shadow(
                elevation = if (glowAlpha > 0.1f) 16.dp else 9.dp,
                shape = shape,
                ambientColor = if (glowAlpha > 0.1f) glowColor else Color.Black,
                spotColor = if (glowAlpha > 0.1f) glowColor else Color.Black
            )
            .clip(shape)
            .background(customBrush ?: Brush.verticalGradient(listOf(palette.surfaceTop, palette.surfaceBottom)))
            .border(if (glowAlpha > 0.1f) 2.dp else 1.5.dp, borderBrush, shape)
            .clickable(interactionSource = interaction, indication = null) { onClick() }
    ) {
        if (glowAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                glowColor.copy(alpha = 0.55f * glowAlpha),
                                glowColor.copy(alpha = 0.18f * glowAlpha),
                                Color.Transparent
                            )
                        )
                    )
            )
        }
        content()
    }
}

@Composable
fun DpadUnit3D(
    palette: PremiumPalette,
    soundEngine: SoundEngine,
    isDragging: Boolean,
    onKey: (RemoteKey) -> Unit
) {
    val borderBrush = if (isDragging) {
        Brush.verticalGradient(listOf(palette.glowCore, palette.accent))
    } else {
        Brush.verticalGradient(listOf(palette.borderLight, palette.borderDark))
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(214.dp)
            .shadow(if (isDragging) 22.dp else 14.dp, CircleShape, ambientColor = if (isDragging) palette.accent else Color.Black, spotColor = Color.Black)
            .clip(CircleShape)
            .background(Brush.verticalGradient(listOf(palette.surfaceTop, palette.surfaceBottom)))
            .border(if (isDragging) 2.5.dp else 2.dp, borderBrush, CircleShape)
    ) {
        DpadArrowGlow(Icons.Rounded.KeyboardArrowUp, Alignment.TopCenter, palette, soundEngine) { onKey(RemoteKey.UP) }
        DpadArrowGlow(Icons.Rounded.KeyboardArrowDown, Alignment.BottomCenter, palette, soundEngine) { onKey(RemoteKey.DOWN) }
        DpadArrowGlow(Icons.Rounded.KeyboardArrowLeft, Alignment.CenterStart, palette, soundEngine) { onKey(RemoteKey.LEFT) }
        DpadArrowGlow(Icons.Rounded.KeyboardArrowRight, Alignment.CenterEnd, palette, soundEngine) { onKey(RemoteKey.RIGHT) }

        Button3D(
            palette = palette,
            shape = CircleShape,
            soundEngine = soundEngine,
            soundType = KeySoundType.OK_ENTER,
            size = 82.dp,
            customBrush = Brush.verticalGradient(listOf(palette.accent, palette.accentGlow)),
            glowColor = Color.White,
            onClick = { onKey(RemoteKey.OK) }
        ) {
            Text("OK", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun BoxScope.DpadArrowGlow(
    icon: ImageVector,
    alignment: Alignment,
    p: PremiumPalette,
    soundEngine: SoundEngine,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val glowAlpha by animateFloatAsState(if (pressed) 1f else 0f, tween(if (pressed) 40 else 280), label = "arrowGlow")

    LaunchedEffect(pressed) {
        if (pressed) {
            soundEngine.play(KeySoundType.STANDARD)
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .align(alignment)
            .padding(8.dp)
            .size(56.dp)
            .clip(CircleShape)
            .background(
                if (glowAlpha > 0.01f) Brush.radialGradient(
                    listOf(p.glowCore.copy(alpha = 0.6f * glowAlpha), Color.Transparent)
                ) else Brush.radialGradient(listOf(Color.Transparent, Color.Transparent))
            )
            .clickable(interactionSource = interaction, indication = null) { onClick() }
    ) {
        Icon(icon, null, tint = if (glowAlpha > 0.2f) p.glowCore else p.textPrimary, modifier = Modifier.size(34.dp))
    }
}

@Composable
fun NavButton3D(
    icon: ImageVector,
    label: String,
    p: PremiumPalette,
    soundEngine: SoundEngine,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        Button3D(
            palette = p,
            shape = CircleShape,
            soundEngine = soundEngine,
            soundType = KeySoundType.NAV_BACK,
            size = 54.dp,
            onClick = onClick
        ) {
            Icon(icon, label, tint = p.textPrimary, modifier = Modifier.size(23.dp))
        }
        Spacer(Modifier.height(3.dp))
        Text(label, color = p.textMuted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun Rocker3D(
    title: String,
    palette: PremiumPalette,
    soundEngine: SoundEngine,
    modifier: Modifier = Modifier,
    onUp: () -> Unit,
    onDown: () -> Unit
) {
    val shape = RoundedCornerShape(30.dp)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .width(64.dp)
            .height(132.dp)
            .shadow(11.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(palette.surfaceTop, palette.surfaceBottom)))
            .border(1.5.dp, Brush.verticalGradient(listOf(palette.borderLight, palette.borderDark)), shape)
            .padding(vertical = 6.dp)
    ) {
        RockerHalfGlow(Icons.Rounded.Add, "$title+", palette, soundEngine, onUp)
        Text(title, color = palette.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        RockerHalfGlow(Icons.Rounded.Remove, "$title-", palette, soundEngine, onDown)
    }
}

@Composable
private fun RockerHalfGlow(
    icon: ImageVector,
    desc: String,
    p: PremiumPalette,
    soundEngine: SoundEngine,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val glowAlpha by animateFloatAsState(if (pressed) 1f else 0f, tween(if (pressed) 40 else 280), label = "rckGlow")

    LaunchedEffect(pressed) {
        if (pressed) {
            soundEngine.play(KeySoundType.ROCKER)
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(
                if (glowAlpha > 0.01f) Brush.radialGradient(
                    listOf(p.glowCore.copy(alpha = 0.65f * glowAlpha), Color.Transparent)
                ) else Brush.radialGradient(listOf(Color.Transparent, Color.Transparent))
            )
            .clickable(interactionSource = interaction, indication = null) { onClick() }
    ) {
        Icon(icon, desc, tint = if (glowAlpha > 0.2f) p.glowCore else p.textPrimary, modifier = Modifier.size(25.dp))
    }
}

@Composable
fun OttButton3D(
    title: String,
    topColor: Color,
    bottomColor: Color,
    soundEngine: SoundEngine,
    modifier: Modifier = Modifier,
    isDragging: Boolean = false,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.94f else if (isDragging) 1.05f else 1f, tween(80), label = "ottScale")
    val glowAlpha by animateFloatAsState(if (pressed || isDragging) 1f else 0f, tween(if (pressed) 40 else 280), label = "ottGlow")
    val shape = RoundedCornerShape(16.dp)

    LaunchedEffect(pressed) {
        if (pressed) {
            soundEngine.play(KeySoundType.SPECIAL)
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(48.dp)
            .scale(scale)
            .shadow(if (glowAlpha > 0.1f) 16.dp else 8.dp, shape, ambientColor = topColor, spotColor = topColor)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(topColor, bottomColor)))
            .border(if (glowAlpha > 0.1f) 2.dp else 1.2.dp, Color.White.copy(alpha = 0.35f + 0.6f * glowAlpha), shape)
            .clickable(interactionSource = interaction, indication = null) { onClick() }
    ) {
        if (glowAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.radialGradient(
                            listOf(Color.White.copy(alpha = 0.50f * glowAlpha), Color.Transparent)
                        )
                    )
            )
        }
        Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.4.sp)
    }
}
