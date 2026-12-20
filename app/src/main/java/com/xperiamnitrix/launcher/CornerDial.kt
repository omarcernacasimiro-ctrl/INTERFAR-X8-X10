package com.xperiamnitrix.launcher

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.isActive
import kotlin.math.*

@Composable
fun CornerDial(
    pos: CornerPos,
    apps: List<InstalledApp>,
    accentColor: Color,
    isOpen: Boolean,
    maxSpeed: Float,
    deadZoneDp: Float,
    onOpenChange: (Boolean) -> Unit,
    onAppLaunch: (InstalledApp) -> Unit,
    modifier: Modifier = Modifier
) {
    if (apps.isEmpty()) return

    val context = LocalContext.current
    val density = LocalDensity.current
    val deadZonePx = with(density) { deadZoneDp.dp.toPx() }
    val dialSizeDp = 240.dp
    val dialSizePx = with(density) { dialSizeDp.toPx() }
    val radiusPx = dialSizePx * 0.72f

    var virtualIndex by remember { mutableFloatStateOf(0f) }
    var lastSnapIndex by remember { mutableIntStateOf(0) }
    var lastSnapTimeMs by remember { mutableLongStateOf(0L) }
    var previousSnapIndex by remember { mutableIntStateOf(0) }

    var isProMode by remember { mutableStateOf(false) }
    var isHolding by remember { mutableStateOf(false) }
    var isCancelZone by remember { mutableStateOf(false) }
    var displacementPx by remember { mutableFloatStateOf(0f) }
    var zoneLabel by remember { mutableStateOf("● FIJADO") }

    val openProgress by animateFloatAsState(
        targetValue = if (isOpen) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "openProgress"
    )

    // Sonido y vibración háptica tipo Omnitrix
    val toneGen = remember {
        try { ToneGenerator(AudioManager.STREAM_SYSTEM, 35) } catch (_: Exception) { null }
    }
    DisposableEffect(Unit) {
        onDispose { toneGen?.release() }
    }

    fun triggerTick(strong: Boolean = false) {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val effect = if (strong) VibrationEffect.EFFECT_CLICK else VibrationEffect.EFFECT_TICK
            vibrator.vibrate(VibrationEffect.createPredefined(effect))
        }
        try {
            toneGen?.startTone(if (strong) ToneGenerator.TONE_PROP_ACK else ToneGenerator.TONE_PROP_BEEP, 22)
        } catch (_: Exception) {}
    }

    // Motor de giro continuo v5 (3 zonas + freno magnético)
    LaunchedEffect(isOpen, isHolding, maxSpeed, deadZonePx) {
        if (!isOpen) return@LaunchedEffect
        var lastNanos = 0L
        while (isActive) {
            withFrameNanos { frameNanos ->
                val dt = if (lastNanos == 0L) 0.016f else ((frameNanos - lastNanos) / 1e9f).coerceAtMost(0.05f)
                lastNanos = frameNanos

                if (isHolding && !isCancelZone) {
                    val absDisp = abs(displacementPx)
                    val dir = sign(displacementPx)
                    if (absDisp <= deadZonePx) {
                        // Zona muerta: encaje suave al entero más cercano
                        val target = round(virtualIndex)
                        virtualIndex += (target - virtualIndex) * min(1f, dt * 16f)
                        zoneLabel = "● FIJADO"
                    } else {
                        val effective = ((absDisp - deadZonePx) / (dialSizePx * 0.48f)).coerceIn(0f, 1f)
                        // Curva exponencial: precisión baja al inicio, crucero suave al fondo
                        val speed = if (effective < 0.45f) {
                            zoneLabel = if (dir > 0) "PRECISO ›" else "‹ PRECISO"
                            0.9f + (effective / 0.45f) * 1.1f
                        } else {
                            zoneLabel = if (dir > 0) "GIRO »" else "« GIRO"
                            2.0f + ((effective - 0.45f) / 0.55f).pow(1.6f) * (maxSpeed - 1.2f)
                        }
                        // Freno magnético suave cerca de cada ícono
                        val distToInt = abs(virtualIndex - round(virtualIndex))
                        val magneticBrake = if (distToInt < 0.14f) 0.52f else 1f

                        virtualIndex += dir * speed * magneticBrake * dt
                    }
                } else {
                    // Sin dedo: encaje magnético final
                    val target = round(virtualIndex)
                    virtualIndex += (target - virtualIndex) * min(1f, dt * 14f)
                    zoneLabel = if (isCancelZone) "✕ CANCELAR" else "● FIJADO"
                }

                val currentIdx = round(virtualIndex).toInt()
                if (currentIdx != lastSnapIndex) {
                    previousSnapIndex = lastSnapIndex
                    lastSnapIndex = currentIdx
                    lastSnapTimeMs = System.currentTimeMillis()
                    triggerTick(false)
                }
            }
        }
    }

    val pivot = remember(pos, dialSizePx) {
        when (pos) {
            CornerPos.TL -> Offset(0f, 0f)
            CornerPos.TR -> Offset(dialSizePx, 0f)
            CornerPos.BL -> Offset(0f, dialSizePx)
            CornerPos.BR -> Offset(dialSizePx, dialSizePx)
        }
    }

    // Ángulo central del arco según la esquina (en grados)
    val startAngle = when (pos) {
        CornerPos.TL -> 0f
        CornerPos.TR -> 90f
        CornerPos.BL -> 270f
        CornerPos.BR -> 180f
    }
    val centerAngleDeg = startAngle + 45f

    Box(
        modifier = modifier
            .size(dialSizeDp)
            .pointerInput(pos, isOpen, apps) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downPos = down.position
                    val distFromPivot = hypot(downPos.x - pivot.x, downPos.y - pivot.y)

                    // Si está cerrada, solo reacciona a la pestaña de la esquina (84 dp)
                    val triggerRadius = with(density) { 84.dp.toPx() }
                    if (!isOpen && distFromPivot > triggerRadius) return@awaitEachGesture

                    val wasAlreadyOpen = isOpen
                    if (!wasAlreadyOpen) {
                        onOpenChange(true)
                        triggerTick(true)
                    }

                    isProMode = !wasAlreadyOpen
                    isHolding = true
                    isCancelZone = false
                    displacementPx = 0f
                    var anchorPos = downPos
                    var maxDragDist = 0f

                    // Vector tangente a lo largo del arco para medir el desplazamiento lateral
                    val radCenter = Math.toRadians(centerAngleDeg.toDouble())
                    val tangentX = (-sin(radCenter)).toFloat()
                    val tangentY = (cos(radCenter)).toFloat()

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: break
                        if (!change.pressed) {
                            // Al soltar el dedo
                            val movedEnough = maxDragDist > with(density) { 14.dp.toPx() }
                            if (isProMode) {
                                if (movedEnough && !isCancelZone) {
                                    // Protección anti-paso de 70 ms
                                    val now = System.currentTimeMillis()
                                    val chosen = if (now - lastSnapTimeMs < 70L) previousSnapIndex else lastSnapIndex
                                    val appIndex = ((chosen % apps.size) + apps.size) % apps.size
                                    triggerTick(true)
                                    onAppLaunch(apps[appIndex])
                                    onOpenChange(false)
                                } else if (isCancelZone) {
                                    onOpenChange(false)
                                }
                                // Si solo tocó y soltó rápido, se queda abierta en Modo Toque
                            } else {
                                // Ya estaba abierta (Modo Toque): toque corto lanza la app seleccionada
                                if (!movedEnough) {
                                    val appIndex = ((lastSnapIndex % apps.size) + apps.size) % apps.size
                                    triggerTick(true)
                                    onAppLaunch(apps[appIndex])
                                    onOpenChange(false)
                                }
                            }
                            isHolding = false
                            isProMode = false
                            isCancelZone = false
                            displacementPx = 0f
                            break
                        }

                        change.consume()
                        val curPos = change.position
                        val curDist = hypot(curPos.x - pivot.x, curPos.y - pivot.y)
                        val dx = curPos.x - anchorPos.x
                        val dy = curPos.y - anchorPos.y
                        maxDragDist = max(maxDragDist, hypot(dx, dy))

                        // Zona de cancelar en Modo Pro si regresa al borde extremo
                        isCancelZone = isProMode && maxDragDist > with(density) { 26.dp.toPx() } &&
                                curDist < with(density) { 42.dp.toPx() }

                        // Proyección sobre la tangente del arco
                        val proj = dx * tangentX + dy * tangentY
                        // Si el dedo retrocede bruscamente, recentramos ancla para frenado instantáneo
                        if (abs(proj) < abs(displacementPx) * 0.55f && abs(displacementPx) > deadZonePx) {
                            anchorPos = curPos
                            displacementPx = 0f
                        } else {
                            displacementPx = proj
                        }
                    }
                }
            }
    ) {
        // 1. Pestaña luminosa cuando la esquina está escondida
        Canvas(modifier = Modifier.fillMaxSize()) {
            val closedRadius = 46.dp.toPx()
            val activeRadius = closedRadius + (dialSizePx * 0.92f - closedRadius) * openProgress

            // Fondo del cuarto de círculo
            drawArc(
                color = if (isOpen) Color(0xD80A0E14) else accentColor.copy(alpha = 0.28f),
                startAngle = startAngle,
                sweepAngle = 90f,
                useCenter = true,
                topLeft = Offset(pivot.x - activeRadius, pivot.y - activeRadius),
                size = Size(activeRadius * 2, activeRadius * 2)
            )
            // Borde neón estilo Xperia / Omnitrix
            drawArc(
                color = if (isCancelZone) Color.Red else accentColor.copy(alpha = if (isOpen) 0.95f else 0.75f),
                startAngle = startAngle,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(pivot.x - activeRadius, pivot.y - activeRadius),
                size = Size(activeRadius * 2, activeRadius * 2),
                style = Stroke(width = if (isOpen) 3.dp.toPx() else 2.5.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        // 2. Íconos distribuidos en el arco cuando está abierta
        if (openProgress > 0.15f) {
            val visibleOffsets = listOf(-2, -1, 0, 1, 2)
            val baseIndex = round(virtualIndex).toInt()
            val frac = virtualIndex - baseIndex

            visibleOffsets.forEach { slot ->
                val realIdx = (((baseIndex + slot) % apps.size) + apps.size) % apps.size
                val app = apps[realIdx]
                val slotAngleDeg = centerAngleDeg + (slot - frac) * 24f
                val rad = Math.toRadians(slotAngleDeg.toDouble())
                val currentR = radiusPx * openProgress
                val cx = pivot.x + (cos(rad) * currentR).toFloat()
                val cy = pivot.y + (sin(rad) * currentR).toFloat()

                val isSelected = slot == 0
                val iconSizeDp = if (isSelected) 54.dp else 38.dp
                val halfPx = with(density) { (iconSizeDp / 2).toPx() }

                Box(
                    modifier = Modifier
                        .offset { IntOffset((cx - halfPx).roundToInt(), (cy - halfPx).roundToInt()) }
                        .size(iconSizeDp)
                        .clip(CircleShape)
                        .background(if (isSelected) accentColor.copy(alpha = 0.25f) else Color.Black.copy(alpha = 0.5f))
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) accentColor else Color.White.copy(alpha = 0.25f),
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = app.icon,
                        contentDescription = app.label,
                        modifier = Modifier
                            .size(if (isSelected) 40.dp else 28.dp)
                            .clip(CircleShape)
                    )
                }
            }

            // 3. Etiqueta HUD con nombre de la app seleccionada y estado de velocidad
            val selectedApp = apps[((lastSnapIndex % apps.size) + apps.size) % apps.size]
            val hudAlign = when (pos) {
                CornerPos.TL -> Alignment.TopStart
                CornerPos.TR -> Alignment.TopEnd
                CornerPos.BL -> Alignment.BottomStart
                CornerPos.BR -> Alignment.BottomEnd
            }
            Column(
                modifier = Modifier
                    .align(hudAlign)
                    .padding(12.dp)
                    .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(10.dp))
                    .border(1.dp, accentColor.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = selectedApp.label,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = zoneLabel,
                    color = if (isCancelZone) Color.Red else accentColor,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
