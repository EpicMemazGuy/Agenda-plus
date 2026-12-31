package com.example.ui.dialogs

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.ui.components.appButtonShape
import com.example.ui.components.appCardShape
import com.example.ui.components.appInnerCardShape
import com.example.ui.components.appSheetContainerColor
import com.example.ui.components.isOneUi85
import com.example.ui.components.nothingCardBorder
import com.example.ui.components.rememberAgendaHaptics
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private val FireworkPalettes = listOf(
    listOf(Color(0xFFFFD54F), Color(0xFFFFA726), Color(0xFFFFF8E1)), // Gold & Amber
    listOf(Color(0xFFFF6E6E), Color(0xFFFFAB91), Color(0xFFFFD54F)), // Coral & Gold
    listOf(Color(0xFF80D8FF), Color(0xFF40C4FF), Color(0xFFE1F5FE)), // Sky Cyan
    listOf(Color(0xFFB388FF), Color(0xFFEA80FC), Color(0xFFFFF3E0)), // Violet & Magenta
    listOf(Color(0xFF69F0AE), Color(0xFFFFEE58), Color(0xFFE8F5E9))  // Mint & Spark Gold
)

private class FireworkRocket(
    var x: Float,
    var y: Float,
    val vx: Float,
    var vy: Float,
    val targetY: Float,
    val palette: List<Color>,
    val trail: MutableList<Offset> = mutableListOf()
)

private class FireworkSpark(
    var x: Float,
    var y: Float,
    var prevX: Float,
    var prevY: Float,
    var vx: Float,
    var vy: Float,
    var age: Float,
    val maxLife: Float,
    val radius: Float,
    val color: Color,
    val hasGlint: Boolean
)

private data class NightStar(
    val xFrac: Float,
    val yFrac: Float,
    val radiusDp: Float,
    val phase: Float,
    val baseAlpha: Float
)

@Composable
fun NewYear2027Dialog(
    onDismiss: () -> Unit
) {
    val haptics = rememberAgendaHaptics()
    val cardScale = remember { Animatable(0.88f) }
    val cardAlpha = remember { Animatable(0f) }

    val rockets = remember { mutableStateListOf<FireworkRocket>() }
    val sparks = remember { mutableStateListOf<FireworkSpark>() }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var elapsedSeconds by remember { mutableFloatStateOf(0f) }
    var nextAutoLaunchAt by remember { mutableFloatStateOf(0.15f) }
    var frameTick by remember { mutableLongStateOf(0L) }

    val stars = remember {
        val rng = Random(2027)
        List(44) {
            NightStar(
                xFrac = rng.nextFloat(),
                yFrac = rng.nextFloat(),
                radiusDp = 0.9f + rng.nextFloat() * 1.9f,
                phase = rng.nextFloat() * 6.283f,
                baseAlpha = 0.25f + rng.nextFloat() * 0.55f
            )
        }
    }

    fun spawnBurst(cx: Float, cy: Float, sparkCount: Int = 46, speedScale: Float = 1f) {
        val palette = FireworkPalettes[Random.nextInt(FireworkPalettes.size)]
        val ringCount = (sparkCount * 0.45f).toInt().coerceAtLeast(14)
        // Outer radial ring
        repeat(ringCount) { idx ->
            val angle = (2.0 * PI * idx / ringCount) + Random.nextDouble(-0.1, 0.1)
            val speed = (130f + Random.nextFloat() * 120f) * speedScale
            val color = palette[idx % palette.size]
            sparks.add(
                FireworkSpark(
                    x = cx,
                    y = cy,
                    prevX = cx,
                    prevY = cy,
                    vx = (cos(angle) * speed).toFloat(),
                    vy = (sin(angle) * speed).toFloat(),
                    age = 0f,
                    maxLife = 1.05f + Random.nextFloat() * 0.7f,
                    radius = 2.0f + Random.nextFloat() * 2.2f,
                    color = color,
                    hasGlint = Random.nextFloat() < 0.35f
                )
            )
        }
        // Inner core scatter
        repeat(sparkCount - ringCount) {
            val angle = Random.nextDouble(0.0, 2.0 * PI)
            val speed = (35f + Random.nextFloat() * 140f) * speedScale
            val color = palette[Random.nextInt(palette.size)]
            sparks.add(
                FireworkSpark(
                    x = cx,
                    y = cy,
                    prevX = cx,
                    prevY = cy,
                    vx = (cos(angle) * speed).toFloat(),
                    vy = (sin(angle) * speed).toFloat(),
                    age = 0f,
                    maxLife = 0.75f + Random.nextFloat() * 0.65f,
                    radius = 1.5f + Random.nextFloat() * 2.0f,
                    color = color,
                    hasGlint = Random.nextFloat() < 0.45f
                )
            )
        }
    }

    fun launchRocket(targetX: Float? = null, targetY: Float? = null) {
        val w = canvasSize.width.toFloat()
        val h = canvasSize.height.toFloat()
        if (w <= 0f || h <= 0f) return

        val startX = (targetX ?: (w * (0.12f + Random.nextFloat() * 0.76f))).coerceIn(w * 0.08f, w * 0.92f)
        val startY = h + 18f
        val destY = (targetY ?: (h * (0.10f + Random.nextFloat() * 0.38f))).coerceIn(h * 0.08f, h * 0.72f)
        val palette = FireworkPalettes[Random.nextInt(FireworkPalettes.size)]
        val riseSpeed = 520f + Random.nextFloat() * 220f
        val driftVx = (Random.nextFloat() - 0.5f) * 65f

        rockets.add(
            FireworkRocket(
                x = startX,
                y = startY,
                vx = driftVx,
                vy = -riseSpeed,
                targetY = destY,
                palette = palette
            )
        )
    }

    fun launchSalvo() {
        val w = canvasSize.width.toFloat()
        val h = canvasSize.height.toFloat()
        if (w > 0f && h > 0f) {
            spawnBurst(w * 0.22f, h * 0.20f, sparkCount = 44, speedScale = 1.05f)
            spawnBurst(w * 0.78f, h * 0.18f, sparkCount = 44, speedScale = 1.05f)
            spawnBurst(w * 0.50f, h * 0.13f, sparkCount = 52, speedScale = 1.15f)
            launchRocket(targetX = w * 0.18f, targetY = h * 0.35f)
            launchRocket(targetX = w * 0.82f, targetY = h * 0.38f)
        }
        haptics.celebrationOrAlert()
    }

    LaunchedEffect(Unit) {
        haptics.celebrationOrAlert()
        cardAlpha.animateTo(1f, spring(stiffness = Spring.StiffnessMediumLow))
    }

    LaunchedEffect(Unit) {
        cardScale.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        )
    }

    LaunchedEffect(canvasSize) {
        if (canvasSize.width > 0 && canvasSize.height > 0 && sparks.isEmpty() && rockets.isEmpty()) {
            val w = canvasSize.width.toFloat()
            val h = canvasSize.height.toFloat()
            spawnBurst(w * 0.24f, h * 0.20f, sparkCount = 48, speedScale = 1.05f)
            spawnBurst(w * 0.76f, h * 0.19f, sparkCount = 48, speedScale = 1.05f)
            launchRocket(targetX = w * 0.50f, targetY = h * 0.14f)
            nextAutoLaunchAt = elapsedSeconds + 0.85f
        }
    }

    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { nowNanos ->
                val rawDt = if (lastNanos == 0L) 0.016f else (nowNanos - lastNanos) / 1_000_000_000f
                lastNanos = nowNanos
                val dt = rawDt.coerceIn(0.001f, 0.05f)
                elapsedSeconds += dt

                // Periodic automatic firework launches around the sky
                if (canvasSize.width > 0 && canvasSize.height > 0 && elapsedSeconds >= nextAutoLaunchAt) {
                    launchRocket()
                    if (Random.nextFloat() < 0.45f) {
                        launchRocket()
                    }
                    nextAutoLaunchAt = elapsedSeconds + 0.75f + Random.nextFloat() * 0.85f
                }

                // Update rising rockets
                var rIdx = rockets.lastIndex
                while (rIdx >= 0) {
                    val rocket = rockets[rIdx]
                    rocket.trail.add(Offset(rocket.x, rocket.y))
                    if (rocket.trail.size > 10) {
                        rocket.trail.removeAt(0)
                    }
                    rocket.x += rocket.vx * dt
                    rocket.y += rocket.vy * dt
                    rocket.vy += 120f * dt // gentle gravity while ascending

                    if (rocket.y <= rocket.targetY || rocket.vy >= -40f) {
                        spawnBurst(rocket.x, rocket.y, sparkCount = 44 + Random.nextInt(16))
                        rockets.removeAt(rIdx)
                    }
                    rIdx--
                }

                // Update exploding sparks
                var sIdx = sparks.lastIndex
                while (sIdx >= 0) {
                    val spark = sparks[sIdx]
                    spark.age += dt
                    if (spark.age >= spark.maxLife) {
                        sparks.removeAt(sIdx)
                    } else {
                        spark.prevX = spark.x
                        spark.prevY = spark.y
                        spark.vx *= (1f - 1.55f * dt).coerceAtLeast(0.85f)
                        spark.vy *= (1f - 1.35f * dt).coerceAtLeast(0.86f)
                        spark.vy += 185f * dt // gravity fall
                        spark.x += spark.vx * dt
                        spark.y += spark.vy * dt
                    }
                    sIdx--
                }

                // Keep spark count bounded for smooth performance on all devices
                while (sparks.size > 460) {
                    sparks.removeAt(0)
                }

                frameTick = nowNanos
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xE8070914),
                            Color(0xEE0E1126),
                            Color(0xE8070812)
                        )
                    )
                )
                .onSizeChanged { canvasSize = it }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        spawnBurst(offset.x, offset.y, sparkCount = 48, speedScale = 1.1f)
                        haptics.tick()
                    }
                }
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .testTag("new_year_2027_dialog"),
            contentAlignment = Alignment.Center
        ) {
            // Full-screen animated fireworks & twinkling stars canvas
            Canvas(modifier = Modifier.fillMaxSize()) {
                // Force redraw every frame tick
                val tick = frameTick
                val t = elapsedSeconds
                if (tick < 0L) return@Canvas

                // Twinkling background stars
                stars.forEach { star ->
                    val twinkle = (0.55f + 0.45f * sin(t * 2.2f + star.phase)).coerceIn(0f, 1f)
                    drawCircle(
                        color = Color(0xFFFFF8E1).copy(alpha = star.baseAlpha * twinkle),
                        radius = star.radiusDp.dp.toPx(),
                        center = Offset(size.width * star.xFrac, size.height * star.yFrac)
                    )
                }

                // Rising rocket trails
                rockets.forEach { rocket ->
                    val leadColor = rocket.palette.first()
                    if (rocket.trail.size >= 2) {
                        for (i in 1 until rocket.trail.size) {
                            val frac = i.toFloat() / rocket.trail.size
                            drawLine(
                                color = leadColor.copy(alpha = frac * 0.65f),
                                start = rocket.trail[i - 1],
                                end = rocket.trail[i],
                                strokeWidth = (1.5f + frac * 2.5f).dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }
                    }
                    drawCircle(
                        color = Color.White,
                        radius = 3.2.dp.toPx(),
                        center = Offset(rocket.x, rocket.y)
                    )
                }

                // Exploding firework sparks with soft halos & motion streaks
                sparks.forEach { spark ->
                    val lifeProgress = (spark.age / spark.maxLife).coerceIn(0f, 1f)
                    val fadeAlpha = (1f - lifeProgress) * (1f - lifeProgress * 0.3f)
                    val glintBoost = if (spark.hasGlint && sin(t * 28f + spark.radius * 10f) > 0.35f) 1.35f else 1f
                    val sparkAlpha = (fadeAlpha * glintBoost).coerceIn(0f, 1f)

                    drawLine(
                        color = spark.color.copy(alpha = sparkAlpha * 0.55f),
                        start = Offset(spark.prevX, spark.prevY),
                        end = Offset(spark.x, spark.y),
                        strokeWidth = (spark.radius * 0.85f).dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawCircle(
                        color = spark.color.copy(alpha = sparkAlpha * 0.25f),
                        radius = (spark.radius * 2.6f).dp.toPx(),
                        center = Offset(spark.x, spark.y)
                    )
                    drawCircle(
                        color = spark.color.copy(alpha = sparkAlpha),
                        radius = spark.radius.dp.toPx(),
                        center = Offset(spark.x, spark.y)
                    )
                }
            }

            // Centered festive card
            Surface(
                shape = appCardShape(standard = 28.dp, nothing = 28.dp),
                color = appSheetContainerColor().copy(alpha = 0.96f),
                border = nothingCardBorder() ?: BorderStroke(
                    1.dp,
                    Brush.linearGradient(
                        colors = listOf(
                            Color(0x88FFD54F),
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                            Color(0x66FF8A65)
                        )
                    )
                ),
                tonalElevation = if (isOneUi85) 0.dp else 8.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
                    .padding(horizontal = 20.dp, vertical = 24.dp)
                    .scale(cardScale.value)
                    .alpha(cardAlpha.value)
                    .pointerInput(Unit) {
                        // Consume taps inside the card so they don't accidentally count as sky taps
                        detectTapGestures { }
                    }
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    // Close button with guaranteed 48dp touch target
                    IconButton(
                        onClick = {
                            haptics.tick()
                            onDismiss()
                        },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("new_year_2027_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.new_year_2027_close_cd),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 24.dp, vertical = 26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Year pill badge
                        Surface(
                            shape = RoundedCornerShape(percent = 50),
                            color = Color(0x28FFD54F),
                            border = BorderStroke(1.dp, Color(0x88FFD54F))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    tint = Color(0xFFFFB300),
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "2027",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 1.5.sp,
                                    color = Color(0xFFFFB300)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Festive icon emblem
                        Surface(
                            shape = CircleShape,
                            color = Color.Transparent,
                            border = BorderStroke(1.5.dp, Color(0x99FFD54F)),
                            modifier = Modifier
                                .size(76.dp)
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(
                                            Color(0x55FFD54F),
                                            Color(0x22FF7043),
                                            Color.Transparent
                                        )
                                    ),
                                    CircleShape
                                )
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Celebration,
                                    contentDescription = null,
                                    tint = Color(0xFFFFB300),
                                    modifier = Modifier.size(38.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Text(
                            text = stringResource(R.string.new_year_2027_title),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = stringResource(R.string.new_year_2027_message),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            lineHeight = 21.sp
                        )

                        Spacer(modifier = Modifier.height(18.dp))

                        // Agenda+ Web sunset announcement card
                        Surface(
                            shape = appInnerCardShape(standard = 16.dp, nothing = 16.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("new_year_web_sunset_card")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.DesktopWindows,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.web_sunset_title),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = stringResource(R.string.web_sunset_body),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        lineHeight = 17.sp
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = stringResource(R.string.new_year_2027_tap_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { launchSalvo() },
                                shape = appButtonShape(),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("new_year_2027_fireworks_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.new_year_2027_fireworks_cta),
                                    maxLines = 1
                                )
                            }

                            Button(
                                onClick = {
                                    haptics.confirm()
                                    onDismiss()
                                },
                                shape = appButtonShape(),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("new_year_2027_dismiss_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.new_year_2027_dismiss_cta),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
