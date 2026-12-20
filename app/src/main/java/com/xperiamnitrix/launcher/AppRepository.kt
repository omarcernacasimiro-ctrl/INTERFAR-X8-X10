package com.xperiamnitrix.launcher

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb

data class InstalledApp(
    val label: String,
    val packageName: String,
    val icon: ImageBitmap
)

enum class CornerPos(val id: String, val title: String, val defaultColor: Color) {
    TL("TL", "Superior Izquierda", Color(0xFF00E5FF)),
    TR("TR", "Superior Derecha", Color(0xFF39FF14)),
    BL("BL", "Inferior Izquierda", Color(0xFFFF9100)),
    BR("BR", "Inferior Derecha", Color(0xFFD500F9))
}

class AppRepository(private val context: Context) {
    private val prefs = context.getSharedPreferences("xperia_omnitrix_prefs", Context.MODE_PRIVATE)

    fun loadInstalledApps(): List<InstalledApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = pm.queryIntentActivities(intent, 0)
        return resolveInfos
            .filter { it.activityInfo.packageName != context.packageName }
            .map { info ->
                InstalledApp(
                    label = info.loadLabel(pm).toString(),
                    packageName = info.activityInfo.packageName,
                    icon = drawableToImageBitmap(info.loadIcon(pm))
                )
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    fun launchApp(packageName: String) {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    fun getCornerPackages(pos: CornerPos, allApps: List<InstalledApp>): List<InstalledApp> {
        val saved = prefs.getString("corner_${pos.id}", null)
        if (saved.isNullOrBlank()) {
            // Reparte automáticamente las primeras apps instaladas si aún no se configura
            val offset = pos.ordinal * 6
            return allApps.drop(offset).take(6).ifEmpty { allApps.take(6) }
        }
        val pkgs = saved.split(",").filter { it.isNotBlank() }
        val map = allApps.associateBy { it.packageName }
        return pkgs.mapNotNull { map[it] }.ifEmpty { allApps.take(6) }
    }

    fun saveCornerPackages(pos: CornerPos, packages: List<String>) {
        prefs.edit().putString("corner_${pos.id}", packages.joinToString(",")).apply()
    }

    fun getCornerColor(pos: CornerPos): Color {
        val argb = prefs.getInt("color_${pos.id}", pos.defaultColor.toArgb())
        return Color(argb)
    }

    fun saveCornerColor(pos: CornerPos, color: Color) {
        prefs.edit().putInt("color_${pos.id}", color.toArgb()).apply()
    }

    fun getMaxSpeed(): Float = prefs.getFloat("max_speed", 3.2f)
    fun saveMaxSpeed(v: Float) = prefs.edit().putFloat("max_speed", v).apply()

    fun getDeadZone(): Float = prefs.getFloat("dead_zone", 22f)
    fun saveDeadZone(v: Float) = prefs.edit().putFloat("dead_zone", v).apply()

    fun getWallpaperUri(key: String): String? = prefs.getString("wp_$key", null)
    fun saveWallpaperUri(key: String, uri: String?) = prefs.edit().putString("wp_$key", uri).apply()

    fun loadBitmapFromUri(uriStr: String?): ImageBitmap? {
        if (uriStr.isNullOrBlank()) return null
        return try {
            val uri = Uri.parse(uriStr)
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                BitmapFactory.decodeStream(stream, null, opts)?.asImageBitmap()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun drawableToImageBitmap(drawable: Drawable): ImageBitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return drawable.bitmap.asImageBitmap()
        }
        val size = 128
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap.asImageBitmap()
    }
}
