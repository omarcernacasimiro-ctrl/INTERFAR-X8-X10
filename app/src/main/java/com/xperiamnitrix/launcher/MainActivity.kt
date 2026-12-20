package com.xperiamnitrix.launcher

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                XperiaOmnitrixHome()
            }
        }
    }
}

@Composable
fun XperiaOmnitrixHome() {
    val context = LocalContext.current
    val repo = remember { AppRepository(context) }
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    var allApps by remember { mutableStateOf<List<InstalledApp>>(emptyList()) }
    var activeCorner by remember { mutableStateOf<CornerPos?>(null) }
    var showDrawer by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var isMusicPlaying by remember { mutableStateOf(false) }

    var maxSpeed by remember { mutableFloatStateOf(repo.getMaxSpeed()) }
    var deadZone by remember { mutableFloatStateOf(repo.getDeadZone()) }

    val cornerColors = remember {
        mutableStateMapOf<CornerPos, Color>().apply {
            CornerPos.entries.forEach { put(it, repo.getCornerColor(it)) }
        }
    }
    val cornerApps = remember { mutableStateMapOf<CornerPos, List<InstalledApp>>() }

    var homeWallpaper by remember { mutableStateOf<ImageBitmap?>(repo.loadBitmapFromUri(repo.getWallpaperUri("home"))) }
    var drawerWallpaper by remember { mutableStateOf<ImageBitmap?>(repo.loadBitmapFromUri(repo.getWallpaperUri("drawer"))) }

    // Selector de fondos desde galería
    var pickingFor by remember { mutableStateOf("home") }
    val wallpaperPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {}
            repo.saveWallpaperUri(pickingFor, uri.toString())
            val bmp = repo.loadBitmapFromUri(uri.toString())
            if (pickingFor == "home") homeWallpaper = bmp else drawerWallpaper = bmp
        }
    }

    // Cargar apps reales del S26
    LaunchedEffect(Unit) {
        val loaded = repo.loadInstalledApps()
        allApps = loaded
        CornerPos.entries.forEach { pos ->
            cornerApps[pos] = repo.getCornerPackages(pos, loaded)
        }
    }

    // Reloj en vivo + detector de reproducción multimedia
    var currentTime by remember { mutableStateOf("") }
    var currentDate by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        val dateFmt = SimpleDateFormat("EEE, d MMM", Locale("es", "MX"))
        while (true) {
            val now = Date()
            currentTime = timeFmt.format(now)
            currentDate = dateFmt.format(now).uppercase()
            isMusicPlaying = audioManager.isMusicActive
            delay(1500)
        }
    }

    fun sendMediaKey(keyCode: Int) {
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    fun triggerLockScreen() {
        val service = LockAccessibilityService.instance
        if (service != null) {
            service.lockNow()
        } else {
            Toast.makeText(
                context,
                "Activa 'Xperia Omnitrix - Bloqueo' en Ajustes > Accesibilidad",
                Toast.LENGTH_LONG
            ).show()
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF06090F))
            .pointerInput(Unit) {
                var totalDrag = 0f
                detectVerticalDragGestures(
                    onDragStart = { totalDrag = 0f },
                    onVerticalDrag = { _, dragAmount -> totalDrag += dragAmount },
                    onDragEnd = {
                        if (totalDrag > 140f && activeCorner == null) {
                            triggerLockScreen()
                        } else if (totalDrag < -140f && activeCorner == null) {
                            showDrawer = true
                        }
                    }
                )
            }
    ) {
        // Fondo de pantalla de Inicio
        if (homeWallpaper != null) {
            Image(
                bitmap = homeWallpaper!!,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color(0xFF102030), Color(0xFF05070B))
                        )
                    )
            )
        }

        // Si tocas fuera de una esquina abierta, se cierra
        if (activeCorner != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clickable { activeCorner = null }
            )
        }

        // Zona Central: Reloj, Botón de Ajustes y Menú de Apps
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Parte superior: Reloj + botón de Ajustes
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = 28.dp)
            ) {
                Text(
                    text = currentTime,
                    color = Color.White,
                    fontSize = 54.sp,
                    fontWeight = FontWeight.Light,
                    letterSpacing = 2.sp
                )
                Text(
                    text = currentDate,
                    color = Color(0xFF8BE9FD),
                    fontSize = 13.sp,
                    letterSpacing = 3.sp
                )
                Spacer(Modifier.height(10.dp))
                TextButton(onClick = { showSettings = true }) {
                    Icon(Icons.Default.Settings, contentDescription = null, tint = Color.White.copy(0.7f), modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Ajustes", color = Color.White.copy(0.75f), fontSize = 12.sp)
                }
            }

            // Centro: Botón de Menú de Apps + pista de bloqueo
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White.copy(alpha = 0.10f))
                        .border(1.5.dp, Color.White.copy(alpha = 0.30f), RoundedCornerShape(20.dp))
                        .clickable { showDrawer = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Apps,
                        contentDescription = "Menú de Apps",
                        tint = Color.White,
                        modifier = Modifier.size(34.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text("Desliza ↓ para bloquear", color = Color.White.copy(0.45f), fontSize = 11.sp)
            }

            // Barra inferior de 3 botones dinámicos (Atajos rápidos / Control Multimedia)
            Row(
                modifier = Modifier
                    .padding(bottom = 26.dp)
                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(28.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(28.dp))
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(26.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isMusicPlaying) {
                    IconButton(onClick = { sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS) }) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = "Anterior", tint = Color(0xFF39FF14))
                    }
                    IconButton(onClick = { sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }) {
                        Icon(Icons.Default.Pause, contentDescription = "Pausa", tint = Color(0xFF39FF14))
                    }
                    IconButton(onClick = { sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT) }) {
                        Icon(Icons.Default.SkipNext, contentDescription = "Siguiente", tint = Color(0xFF39FF14))
                    }
                } else {
                    val quickApps = allApps.take(3)
                    quickApps.forEach { app ->
                        Image(
                            bitmap = app.icon,
                            contentDescription = app.label,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .clickable { repo.launchApp(app.packageName) }
                        )
                    }
                }
            }
        }

        // LAS 4 ESQUINAS ROTATORIAS XPERIA × OMNITRIX
        CornerPos.entries.forEach { pos ->
            val align = when (pos) {
                CornerPos.TL -> Alignment.TopStart
                CornerPos.TR -> Alignment.TopEnd
                CornerPos.BL -> Alignment.BottomStart
                CornerPos.BR -> Alignment.BottomEnd
            }
            CornerDial(
                pos = pos,
                apps = cornerApps[pos].orEmpty(),
                accentColor = cornerColors[pos] ?: pos.defaultColor,
                isOpen = activeCorner == pos,
                maxSpeed = maxSpeed,
                deadZoneDp = deadZone,
                onOpenChange = { open -> activeCorner = if (open) pos else null },
                onAppLaunch = { app -> repo.launchApp(app.packageName) },
                modifier = Modifier
                    .align(align)
                    .statusBarsPadding()
                    .navigationBarsPadding()
            )
        }

        // CAJÓN DE APLICACIONES (con fondo independiente)
        if (showDrawer) {
            AppDrawerOverlay(
                apps = allApps,
                wallpaper = drawerWallpaper,
                onLaunch = {
                    showDrawer = false
                    repo.launchApp(it.packageName)
                },
                onClose = { showDrawer = false }
            )
        }

        // PANEL DE AJUSTES
        if (showSettings) {
            SettingsOverlay(
                allApps = allApps,
                cornerColors = cornerColors,
                cornerApps = cornerApps,
                maxSpeed = maxSpeed,
                deadZone = deadZone,
                onColorChange = { pos, color ->
                    cornerColors[pos] = color
                    repo.saveCornerColor(pos, color)
                },
                onToggleAppInCorner = { pos, app ->
                    val current = cornerApps[pos].orEmpty().toMutableList()
                    if (current.any { it.packageName == app.packageName }) {
                        if (current.size > 1) current.removeAll { it.packageName == app.packageName }
                    } else {
                        current.add(app)
                    }
                    cornerApps[pos] = current
                    repo.saveCornerPackages(pos, current.map { it.packageName })
                },
                onSpeedChange = {
                    maxSpeed = it
                    repo.saveMaxSpeed(it)
                },
                onDeadZoneChange = {
                    deadZone = it
                    repo.saveDeadZone(it)
                },
                onPickWallpaper = { target ->
                    pickingFor = target
                    wallpaperPicker.launch(arrayOf("image/*"))
                },
                onClose = { showSettings = false }
            )
        }
    }
}

@Composable
fun AppDrawerOverlay(
    apps: List<InstalledApp>,
    wallpaper: ImageBitmap?,
    onLaunch: (InstalledApp) -> Unit,
    onClose: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(apps, query) {
        if (query.isBlank()) apps else apps.filter { it.label.contains(query, ignoreCase = true) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF2080B10))
    ) {
        if (wallpaper != null) {
            Image(
                bitmap = wallpaper,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.60f)))
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Buscar app...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp)
                )
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = Color.White)
                }
            }
            Spacer(Modifier.height(14.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { it.packageName }) { app ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable { onLaunch(app) }
                    ) {
                        Image(
                            bitmap = app.icon,
                            contentDescription = app.label,
                            modifier = Modifier.size(50.dp).clip(CircleShape)
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = app.label,
                            color = Color.White,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsOverlay(
    allApps: List<InstalledApp>,
    cornerColors: Map<CornerPos, Color>,
    cornerApps: Map<CornerPos, List<InstalledApp>>,
    maxSpeed: Float,
    deadZone: Float,
    onColorChange: (CornerPos, Color) -> Unit,
    onToggleAppInCorner: (CornerPos, InstalledApp) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onDeadZoneChange: (Float) -> Unit,
    onPickWallpaper: (String) -> Unit,
    onClose: () -> Unit
) {
    var selectedCorner by remember { mutableStateOf(CornerPos.TL) }
    val palette = listOf(
        Color(0xFF00E5FF), Color(0xFF39FF14), Color(0xFFFF9100),
        Color(0xFFD500F9), Color(0xFFFF1744), Color(0xFFFFFFFF)
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFA0B0F17))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Ajustes del Launcher", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = Color.White)
            }
        }

        // Fondos independientes
        Text("Fondos de pantalla", color = Color(0xFF00E5FF), fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 8.dp)) {
            Button(onClick = { onPickWallpaper("home") }, modifier = Modifier.weight(1f)) {
                Text("Fondo Inicio", fontSize = 12.sp)
            }
            Button(onClick = { onPickWallpaper("drawer") }, modifier = Modifier.weight(1f)) {
                Text("Fondo Menú Apps", fontSize = 12.sp)
            }
        }

        // Sensibilidad del giro
        Text("Velocidad máxima: ${"%.1f".format(maxSpeed)}x", color = Color.White, fontSize = 12.sp)
        Slider(value = maxSpeed, onValueChange = onSpeedChange, valueRange = 1.5f..6.0f)

        Text("Zona muerta (fijado): ${deadZone.toInt()} dp", color = Color.White, fontSize = 12.sp)
        Slider(value = deadZone, onValueChange = onDeadZoneChange, valueRange = 10f..45f)

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

        // Selector de esquina para color y apps
        Text("Configurar Esquina:", color = Color(0xFF00E5FF), fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 8.dp)) {
            CornerPos.entries.forEach { pos ->
                FilterChip(
                    selected = selectedCorner == pos,
                    onClick = { selectedCorner = pos },
                    label = { Text(pos.id, fontSize = 11.sp) }
                )
            }
        }

        // Paleta de colores para esa esquina
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 10.dp)) {
            palette.forEach { color ->
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(color)
                        .border(
                            width = if (cornerColors[selectedCorner] == color) 3.dp else 1.dp,
                            color = Color.White,
                            shape = CircleShape
                        )
                        .clickable { onColorChange(selectedCorner, color) }
                )
            }
        }

        // Lista de apps para agregar/quitar de la esquina seleccionada
        val assigned = cornerApps[selectedCorner].orEmpty().map { it.packageName }.toSet()
        LazyColumn(modifier = Modifier.weight(1f)) {
            items(allApps, key = { it.packageName }) { app ->
                val isChecked = app.packageName in assigned
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleAppInCorner(selectedCorner, app) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(bitmap = app.icon, contentDescription = null, modifier = Modifier.size(34.dp).clip(CircleShape))
                    Spacer(Modifier.width(10.dp))
                    Text(app.label, color = Color.White, modifier = Modifier.weight(1f), fontSize = 14.sp)
                    Checkbox(checked = isChecked, onCheckedChange = { onToggleAppInCorner(selectedCorner, app) })
                }
            }
        }
    }
}
