package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.ui.MayaOrbState
import com.example.ui.theme.CyberAmber
import com.example.ui.theme.CyberBlue
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.CyberEmerald
import com.example.ui.theme.CyberVoid
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun MayaCyberOrb(
    orbState: MayaOrbState,
    amplitude: Float,
    avatarPath: String?,
    avatarVersion: Long,
    onTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryGlow by animateColorAsState(
        targetValue = when (orbState) {
            MayaOrbState.IDLE -> CyberCyan
            MayaOrbState.LISTENING -> CyberAmber
            MayaOrbState.THINKING -> CyberBlue
            MayaOrbState.SPEAKING -> CyberEmerald
        },
        animationSpec = tween(320),
        label = "orbPrimaryGlow"
    )

    val secondaryGlow by animateColorAsState(
        targetValue = when (orbState) {
            MayaOrbState.IDLE -> CyberBlue
            MayaOrbState.LISTENING -> CyberCyan
            MayaOrbState.THINKING -> CyberCyan
            MayaOrbState.SPEAKING -> CyberCyan
        },
        animationSpec = tween(320),
        label = "orbSecondaryGlow"
    )

    val smoothAmplitude by animateFloatAsState(
        targetValue = amplitude.coerceIn(0f, 1f),
        animationSpec = spring(
            dampingRatio = 0.45f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "audioReactiveAmp"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "orbMotion")

    val cwRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "cwRotation"
    )

    val ccwRotation by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ccwRotation"
    )

    val idleBreath by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "idleBreath"
    )

    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wavePhase"
    )

    val isAudioActive = orbState == MayaOrbState.SPEAKING || orbState == MayaOrbState.LISTENING
    val bounceShift = if (isAudioActive) {
        val waveBounce = sin(wavePhase * 2f) * smoothAmplitude
        (-smoothAmplitude * 20f) + (waveBounce * 8f)
    } else if (orbState == MayaOrbState.THINKING) {
        sin(wavePhase) * 5f
    } else {
        (idleBreath - 0.5f) * 8f
    }

    val coreScale = 1f + (idleBreath * 0.025f) + (smoothAmplitude * 0.14f)
    val microJitterX = if (isAudioActive) cos(wavePhase * 3.5f) * smoothAmplitude * 3.5f else 0f

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        val containerSide = minOf(maxWidth, maxHeight, 330.dp)
        val innerSphereSize = containerSide * 0.54f

        Box(
            modifier = Modifier
                .size(containerSide)
                .aspectRatio(1f)
                .testTag("maya_cyber_orb")
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClickLabel = stringResource(R.string.orb_cd),
                    onClick = onTap
                ),
            contentAlignment = Alignment.Center
        ) {
            // Multi-layer Holographic Cyber Rings, Audio Spectrum Rays & Halo
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f + microJitterX, size.height / 2f + bounceShift)
                val baseRadius = size.minDimension * 0.27f * coreScale

                // 1. Deep Ambient Radial Aura
                val auraRadius = size.minDimension * (0.48f + smoothAmplitude * 0.08f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primaryGlow.copy(alpha = (0.30f + smoothAmplitude * 0.28f).coerceAtMost(0.65f)),
                            secondaryGlow.copy(alpha = 0.12f + smoothAmplitude * 0.10f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = auraRadius
                    ),
                    radius = auraRadius,
                    center = center
                )

                // 2. Expanding Energy Shockwave Rings during audio peaks
                if (smoothAmplitude > 0.08f) {
                    val shockRadius = baseRadius * (1.28f + smoothAmplitude * 0.45f)
                    drawCircle(
                        color = primaryGlow.copy(alpha = (0.42f * smoothAmplitude).coerceIn(0f, 0.45f)),
                        radius = shockRadius,
                        center = center,
                        style = Stroke(width = 2.dp.toPx())
                    )
                }

                // 3. 40-Bar Circular Audio-Reactive Frequency Spectrum
                val barCount = 40
                val innerSpectrumR = baseRadius * 1.11f
                for (i in 0 until barCount) {
                    val angleRad = (i.toFloat() / barCount) * (2f * PI.toFloat())
                    val harmonic = (
                        0.5f + 0.5f * sin(angleRad * 4f + wavePhase * 2.2f) *
                            cos(angleRad * 2f - wavePhase)
                        ).coerceIn(0f, 1f)
                    val idleTip = 4.dp.toPx() * (0.4f + 0.6f * idleBreath)
                    val dynamicTip = if (orbState == MayaOrbState.THINKING) {
                        10.dp.toPx() * harmonic
                    } else {
                        26.dp.toPx() * smoothAmplitude * (0.35f + 0.65f * harmonic)
                    }
                    val start = Offset(
                        x = center.x + cos(angleRad) * innerSpectrumR,
                        y = center.y + sin(angleRad) * innerSpectrumR
                    )
                    val end = Offset(
                        x = center.x + cos(angleRad) * (innerSpectrumR + idleTip + dynamicTip),
                        y = center.y + sin(angleRad) * (innerSpectrumR + idleTip + dynamicTip)
                    )
                    drawLine(
                        color = if (i % 2 == 0) {
                            primaryGlow.copy(alpha = (0.45f + smoothAmplitude * 0.55f).coerceAtMost(1f))
                        } else {
                            secondaryGlow.copy(alpha = (0.35f + smoothAmplitude * 0.5f).coerceAtMost(0.95f))
                        },
                        start = start,
                        end = end,
                        strokeWidth = 2.5.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                // 4. Outer Rotating Holographic Arcs
                val outerRingR = baseRadius * 1.42f
                val outerTopLeft = Offset(center.x - outerRingR, center.y - outerRingR)
                val outerSize = Size(outerRingR * 2f, outerRingR * 2f)
                val speedFactor = if (orbState == MayaOrbState.THINKING) 2.5f else 1f
                val outerAngle = (cwRotation * speedFactor) % 360f

                drawArc(
                    color = primaryGlow.copy(alpha = 0.72f),
                    startAngle = outerAngle,
                    sweepAngle = 95f,
                    useCenter = false,
                    topLeft = outerTopLeft,
                    size = outerSize,
                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
                )
                drawArc(
                    color = secondaryGlow.copy(alpha = 0.58f),
                    startAngle = outerAngle + 165f,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = outerTopLeft,
                    size = outerSize,
                    style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                )

                // 5. Inner Counter-Rotating Precision Ring
                val midRingR = baseRadius * 1.24f
                val midTopLeft = Offset(center.x - midRingR, center.y - midRingR)
                val midSize = Size(midRingR * 2f, midRingR * 2f)
                val midAngle = (ccwRotation * speedFactor) % 360f
                drawArc(
                    color = primaryGlow.copy(alpha = 0.85f),
                    startAngle = midAngle,
                    sweepAngle = 135f,
                    useCenter = false,
                    topLeft = midTopLeft,
                    size = midSize,
                    style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
                )
                drawArc(
                    color = Color.White.copy(alpha = 0.35f),
                    startAngle = midAngle + 200f,
                    sweepAngle = 60f,
                    useCenter = false,
                    topLeft = midTopLeft,
                    size = midSize,
                    style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // 6. Central 3D Glowing Orb Sphere with Custom User Photo / Default Holographic Avatar
            Box(
                modifier = Modifier
                    .size(innerSphereSize)
                    .graphicsLayer {
                        scaleX = coreScale
                        scaleY = coreScale
                        translationX = microJitterX
                        translationY = bounceShift
                    }
                    .clip(CircleShape)
                    .background(CyberVoid)
                    .border(
                        width = (2.2f + smoothAmplitude * 1.8f).dp,
                        brush = Brush.sweepGradient(
                            colors = listOf(
                                primaryGlow,
                                secondaryGlow,
                                Color.White.copy(alpha = 0.8f),
                                primaryGlow
                            )
                        ),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                val context = LocalContext.current
                val customFile = avatarPath?.let { File(it) }?.takeIf { it.exists() }
                if (customFile != null) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(customFile)
                            .memoryCacheKey("maya_avatar_$avatarVersion")
                            .diskCacheKey("maya_avatar_$avatarVersion")
                            .crossfade(true)
                            .build(),
                        contentDescription = stringResource(R.string.orb_cd),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Image(
                        painter = painterResource(id = R.drawable.img_maya_avatar_1796641096488),
                        contentDescription = stringResource(R.string.orb_cd),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // 3D Glass Sphere Specular Sheen & Rim Glow Overlay
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.14f + smoothAmplitude * 0.12f),
                                    Color.Transparent,
                                    primaryGlow.copy(alpha = 0.28f + smoothAmplitude * 0.25f)
                                ),
                                center = Offset(0.32f, 0.25f),
                                radius = 420f
                            )
                        )
                )
            }
        }
    }
}
