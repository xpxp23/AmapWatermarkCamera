package com.fast.amapwatermark.util

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.util.LruCache
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Watermark configuration stored alongside each captured photo's clean base image (v2.5.1).
 * Supports unlimited non-destructive re-rendering in both Portrait and Landscape, 8 templates,
 * 3 visual themes (dark / light / clean), 3:4 aspect crop, and SHA-256 + dHash Anti-Tamper Verification.
 */
data class WatermarkConfig(
    var styleTemplate: Int = 0,
    var cardTheme: String = "dark", // "dark", "light", "clean"
    var noWatermark: Boolean = false,
    var aspectMode: String = "full", // "full", "3:4"
    var customTitle: String = "现场点位核验",
    var coordSystem: String = "WGS-84", // "WGS-84", "CGCS2000", or "GCJ-02"
    var useDms: Boolean = false,
    var gcjLat: Double = 0.0,
    var gcjLon: Double = 0.0,
    var wgsLat: Double = 0.0,
    var wgsLon: Double = 0.0,
    var origGcjLat: Double = 0.0,
    var origGcjLon: Double = 0.0,
    var accuracyMeters: Float = 0f,
    var altitudeMeters: Double = 0.0,
    var azimuthDeg: Int = 0,
    var azimuthText: String = "正北 000°",
    var shortPoi: String = "定位中...",
    var address: String = "",
    var timeHm: String = "00:00",
    var dateWeek: String = "",
    var timestamp: String = "",
    var note: String = "",
    var showTime: Boolean = true,
    var showLocation: Boolean = true,
    var showCoords: Boolean = true,
    var showCoordTag: Boolean = true,
    var showAccuracy: Boolean = true,
    var showAltitude: Boolean = false,
    var showAzimuth: Boolean = false,
    var showQrCode: Boolean = true,
    var showAddress: Boolean = false,
    var showNote: Boolean = true,
    var showMiniMap: Boolean = true,
    var miniMapPosition: Int = 0, // 0: 卡片左侧内嵌 (160x160), 1: 画面左上角独立悬浮
    var showBottomScrim: Boolean = false, // 模板0底部托底暗影，默认关闭不压暗画面
    var antiTamperMode: Boolean = false,
    var ntpSynced: Boolean = false,
    var antiTamperHash: String = "",
    var imageHash: String = "",
    var bottomRight: Boolean = false,
    var bgAlpha: Int = 185,
    var fontScale: Float = 1.0f, // 0.85f (小), 1.0f (标准), 1.15f (大)
    var accentColorIndex: Int = 0, // 0: 天际蓝, 1: 翡翠绿, 2: 琥珀金, 3: 珊瑚红
    var mediaStoreUri: String = "",
    var cleanMediaStoreUri: String = ""
) {
    fun hasValidCoords(): Boolean = (gcjLat != 0.0 || gcjLon != 0.0)

    fun ensureAntiTamperSignature(): String {
        if (antiTamperHash.isNotBlank() && antiTamperHash.length >= 12) return antiTamperHash
        if (!hasValidCoords()) return ""
        val computed = QrCodeGenerator.computeAntiTamperHash(gcjLat, gcjLon, timestamp, shortPoi, note, imageHash)
        antiTamperHash = computed
        return computed
    }

    fun isSignatureValid(): Boolean {
        if (!antiTamperMode || antiTamperHash.isBlank() || !hasValidCoords()) return false
        return QrCodeGenerator.verifyAntiTamperHash(gcjLat, gcjLon, timestamp, shortPoi, antiTamperHash, note, imageHash)
    }

    fun toJson(): String {
        return JSONObject().apply {
            put("styleTemplate", styleTemplate)
            put("cardTheme", cardTheme)
            put("noWatermark", noWatermark)
            put("aspectMode", aspectMode)
            put("customTitle", customTitle)
            put("coordSystem", coordSystem)
            put("useDms", useDms)
            put("gcjLat", gcjLat)
            put("gcjLon", gcjLon)
            put("wgsLat", wgsLat)
            put("wgsLon", wgsLon)
            put("origGcjLat", origGcjLat)
            put("origGcjLon", origGcjLon)
            put("accuracyMeters", accuracyMeters.toDouble())
            put("altitudeMeters", altitudeMeters)
            put("azimuthDeg", azimuthDeg)
            put("azimuthText", azimuthText)
            put("shortPoi", shortPoi)
            put("address", address)
            put("timeHm", timeHm)
            put("dateWeek", dateWeek)
            put("timestamp", timestamp)
            put("note", note)
            put("showTime", showTime)
            put("showLocation", showLocation)
            put("showCoords", showCoords)
            put("showCoordTag", showCoordTag)
            put("showAccuracy", showAccuracy)
            put("showAltitude", showAltitude)
            put("showAzimuth", showAzimuth)
            put("showQrCode", showQrCode)
            put("showAddress", showAddress)
            put("showNote", showNote)
            put("showMiniMap", showMiniMap)
            put("miniMapPosition", miniMapPosition)
            put("showBottomScrim", showBottomScrim)
            put("antiTamperMode", antiTamperMode)
            put("ntpSynced", ntpSynced)
            put("antiTamperHash", antiTamperHash)
            put("imageHash", imageHash)
            put("bottomRight", bottomRight)
            put("bgAlpha", bgAlpha)
            put("fontScale", fontScale.toDouble())
            put("accentColorIndex", accentColorIndex)
            put("mediaStoreUri", mediaStoreUri)
            put("cleanMediaStoreUri", cleanMediaStoreUri)
        }.toString()
    }

    companion object {
        fun fromJson(jsonStr: String): WatermarkConfig {
            val o = JSONObject(jsonStr)
            return WatermarkConfig(
                styleTemplate = o.optInt("styleTemplate", 0),
                cardTheme = o.optString("cardTheme", "dark").let { if (it == "light" || it == "clean") it else "dark" },
                noWatermark = o.optBoolean("noWatermark", false),
                aspectMode = o.optString("aspectMode", "full").let { if (it == "3:4") "3:4" else "full" },
                customTitle = o.optString("customTitle", "现场点位核验"),
                coordSystem = o.optString("coordSystem", "WGS-84"),
                useDms = o.optBoolean("useDms", false),
                gcjLat = o.optDouble("gcjLat", 0.0),
                gcjLon = o.optDouble("gcjLon", 0.0),
                wgsLat = o.optDouble("wgsLat", 0.0),
                wgsLon = o.optDouble("wgsLon", 0.0),
                origGcjLat = o.optDouble("origGcjLat", 0.0),
                origGcjLon = o.optDouble("origGcjLon", 0.0),
                accuracyMeters = o.optDouble("accuracyMeters", 0.0).toFloat(),
                altitudeMeters = o.optDouble("altitudeMeters", 0.0),
                azimuthDeg = o.optInt("azimuthDeg", 0),
                azimuthText = o.optString("azimuthText", "正北 000°"),
                shortPoi = o.optString("shortPoi", "实拍点位"),
                address = o.optString("address", ""),
                timeHm = o.optString("timeHm", "00:00"),
                dateWeek = o.optString("dateWeek", ""),
                timestamp = o.optString("timestamp", ""),
                note = o.optString("note", ""),
                showTime = o.optBoolean("showTime", true),
                showLocation = o.optBoolean("showLocation", true),
                showCoords = o.optBoolean("showCoords", true),
                showCoordTag = o.optBoolean("showCoordTag", true),
                showAccuracy = o.optBoolean("showAccuracy", true),
                showAltitude = o.optBoolean("showAltitude", false),
                showAzimuth = o.optBoolean("showAzimuth", false),
                showQrCode = o.optBoolean("showQrCode", true),
                showAddress = o.optBoolean("showAddress", false),
                showNote = o.optBoolean("showNote", true),
                showMiniMap = o.optBoolean("showMiniMap", true),
                miniMapPosition = o.optInt("miniMapPosition", 0),
                showBottomScrim = o.optBoolean("showBottomScrim", false),
                antiTamperMode = o.optBoolean("antiTamperMode", false),
                ntpSynced = o.optBoolean("ntpSynced", false),
                antiTamperHash = o.optString("antiTamperHash", ""),
                imageHash = o.optString("imageHash", ""),
                bottomRight = o.optBoolean("bottomRight", false),
                bgAlpha = o.optInt("bgAlpha", 185),
                fontScale = o.optDouble("fontScale", 1.0).toFloat(),
                accentColorIndex = o.optInt("accentColorIndex", 0),
                mediaStoreUri = o.optString("mediaStoreUri", ""),
                cleanMediaStoreUri = o.optString("cleanMediaStoreUri", "")
            )
        }

        fun currentTimeStrings(date: Date = Date()): Triple<String, String, String> {
            val hm = SimpleDateFormat("HH:mm", Locale.CHINA).format(date)
            val datePart = SimpleDateFormat("yyyy-MM-dd EEEE", Locale.CHINA).format(date)
            val fullTs = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(date)
            return Triple(hm, datePart, fullTs)
        }

        fun customTimeStrings(datePartStr: String, hmStr: String, secStr: String): Triple<String, String, String> {
            val cleanDate = datePartStr.trim().ifBlank { SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date()) }
            val cleanHm = hmStr.trim().ifBlank { "09:20" }
            val secInt = (secStr.trim().toIntOrNull() ?: 0).coerceIn(0, 59)
            val cleanSec = String.format(Locale.US, "%02d", secInt)
            val fullCandidate = "$cleanDate $cleanHm:$cleanSec"
            return try {
                val parsed = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).parse(fullCandidate)
                if (parsed != null) currentTimeStrings(parsed) else Triple(cleanHm, cleanDate, fullCandidate)
            } catch (_: Exception) {
                Triple(cleanHm, cleanDate, fullCandidate)
            }
        }

        fun parseExifDateStrings(rawExifDate: String?, fallbackDate: Date = Date()): Triple<String, String, String> {
            if (rawExifDate.isNullOrBlank()) return currentTimeStrings(fallbackDate)
            return try {
                val clean = rawExifDate.trim()
                val pattern = if (clean.length >= 10 && clean[4] == ':') {
                    "yyyy:MM:dd HH:mm:ss"
                } else {
                    "yyyy-MM-dd HH:mm:ss"
                }
                val parsed = SimpleDateFormat(pattern, Locale.CHINA).parse(clean)
                if (parsed != null) currentTimeStrings(parsed) else currentTimeStrings(fallbackDate)
            } catch (_: Exception) {
                currentTimeStrings(fallbackDate)
            }
        }
    }
}

enum class BatchTimeStrategy {
    PREFER_EXIF,
    UNIFY_CURRENT
}

enum class BatchMissingGpsStrategy {
    USE_CURRENT_LOCATION,
    USE_MANUAL_COORDS,
    HIDE_COORDS
}

data class BatchWatermarkOptions(
    val timeStrategy: BatchTimeStrategy = BatchTimeStrategy.PREFER_EXIF,
    val missingGpsStrategy: BatchMissingGpsStrategy = BatchMissingGpsStrategy.USE_CURRENT_LOCATION,
    val manualGcjLat: Double? = null,
    val manualGcjLon: Double? = null,
    val manualPoi: String = "",
    val manualAddress: String = "",
    val overrideStyleTemplate: Int? = null,
    val overrideCardTheme: String? = null
)

data class PhotoEntry(
    val id: String,
    val cleanFile: File,
    val watermarkedFile: File,
    val metaFile: File,
    var config: WatermarkConfig
)

data class SystemCameraPhoto(
    val mediaId: Long,
    val contentUri: Uri,
    val displayName: String,
    val dateTakenStr: String,
    val dateGroupKey: String = "",
    val exifLoaded: Boolean = false,
    val hasGps: Boolean = false,
    val gcjLat: Double = 0.0,
    val gcjLon: Double = 0.0,
    val wgsLat: Double = 0.0,
    val wgsLon: Double = 0.0,
    val labelText: String = "",
    val antiTamperVerified: Boolean = false,
    val antiTamperHash: String = ""
)

object BitmapCacheManager {
    private val maxMem = (Runtime.getRuntime().maxMemory() / 1024).toInt()
    private val cache = object : LruCache<String, Bitmap>(maxMem / 8) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    fun loadThumbnail(file: File, reqWidth: Int = 256, reqHeight: Int = 256): Bitmap? {
        if (!file.exists()) return null
        val key = "${file.absolutePath}_${file.lastModified()}_${reqWidth}x${reqHeight}"
        cache.get(key)?.let { if (!it.isRecycled) return it }

        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            opts.inSampleSize = calculateInSampleSize(opts, reqWidth, reqHeight)
            opts.inJustDecodeBounds = false
            opts.inPreferredConfig = Bitmap.Config.RGB_565
            val bmp = BitmapFactory.decodeFile(file.absolutePath, opts)
            if (bmp != null) cache.put(key, bmp)
            bmp
        } catch (_: Exception) {
            null
        }
    }

    fun loadDisplayBitmap(file: File, maxDim: Int = 1440): Bitmap? {
        if (!file.exists()) return null
        val key = "disp_${file.absolutePath}_${file.lastModified()}_$maxDim"
        cache.get(key)?.let { if (!it.isRecycled) return it }

        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            opts.inSampleSize = calculateInSampleSize(opts, maxDim, maxDim)
            opts.inJustDecodeBounds = false
            val bmp = BitmapFactory.decodeFile(file.absolutePath, opts)
            if (bmp != null) cache.put(key, bmp)
            bmp
        } catch (_: Exception) {
            null
        }
    }

    fun decodeFullResolutionCleanBitmap(file: File, maxDimCap: Int = 3200): Bitmap? {
        if (!file.exists()) return null
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            var sample = 1
            while (max(opts.outWidth, opts.outHeight) / sample > maxDimCap) {
                sample *= 2
            }
            opts.inSampleSize = sample
            opts.inJustDecodeBounds = false
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888
            BitmapFactory.decodeFile(file.absolutePath, opts)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Two-step sampled URI decoder with automatic EXIF orientation correction (fixes sideways portrait photos).
     */
    fun loadUriThumbnail(context: Context, uri: Uri, reqSize: Int = 256): Bitmap? {
        val key = "uri_${uri}_$reqSize"
        cache.get(key)?.let { if (!it.isRecycled) return it }
        return try {
            val exifRot = try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val exif = ExifInterface(stream)
                    when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270
                        else -> 0
                    }
                } ?: 0
            } catch (_: Exception) {
                0
            }

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, boundsOpts)
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(boundsOpts, reqSize, reqSize)
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val rawBmp = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return null

            val finalBmp = if (exifRot != 0) {
                WatermarkRenderer.rotateBitmapIfNeeded(rawBmp, exifRot).also {
                    if (it !== rawBmp && !rawBmp.isRecycled) rawBmp.recycle()
                }
            } else {
                rawBmp
            }
            cache.put(key, finalBmp)
            finalBmp
        } catch (_: Exception) {
            null
        }
    }

    fun invalidate(file: File) {
        val pathPrefix = file.absolutePath
        val keysToRemove = cache.snapshot().keys.filter { it.contains(pathPrefix) }
        for (k in keysToRemove) {
            cache.remove(k)
        }
    }

    private fun calculateInSampleSize(options: BitmapFactory.Options, reqWidth: Int, reqHeight: Int): Int {
        val (height: Int, width: Int) = options.outHeight to options.outWidth
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight: Int = height / 2
            val halfWidth: Int = width / 2
            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }
}

object WatermarkRenderer {

    private const val EXIF_COMMENT_B64_PREFIX = "AMAP_WM_B64:"

    val STYLE_NAMES = listOf(
        "经典大字时间",
        "工程巡检卡片",
        "经纬网格测绘",
        "极简胶片底栏",
        "外业标准台账",
        "工地考勤打卡",
        "执法取证核验",
        "极简角落角标"
    )
    val STYLE_SHORT_NAMES = listOf(
        "大字时间",
        "巡检卡片",
        "网格测绘",
        "胶片底栏",
        "标准台账",
        "工地打卡",
        "执法取证",
        "极简角标"
    )
    val STYLE_CATEGORIES = listOf("daily", "work", "gis", "daily", "work", "work", "gis", "daily")
    val STYLE_TAGS = listOf("通用", "推荐", "测绘", "极简", "台账", "考勤", "专业", "风景")
    val CARD_THEMES = listOf(
        "dark" to "极夜黑",
        "light" to "纯净白",
        "clean" to "清透白"
    )
    val ACCENT_COLORS = listOf(
        Color.rgb(56, 189, 248),  // 天际蓝
        Color.rgb(52, 211, 153),  // 翡翠绿
        Color.rgb(251, 191, 36),  // 琥珀金
        Color.rgb(248, 113, 113)  // 珊瑚红
    )
    val LIGHT_ACCENT_COLORS = listOf(
        Color.rgb(2, 132, 199),   // 深空蓝
        Color.rgb(5, 150, 105),   // 深翡翠
        Color.rgb(217, 119, 6),   // 深琥珀
        Color.rgb(220, 38, 38)    // 深绯红
    )

    data class ThemePalette(
        val theme: String,
        val cardBg: Int,
        val hasBorder: Boolean,
        val borderColor: Int,
        val primaryText: Int,
        val secondaryText: Int,
        val mutedText: Int,
        val accent: Int,
        val noteColor: Int,
        val envColor: Int,
        val antiColor: Int,
        val dividerColor: Int,
        val headerFill: Int,
        val qrBoxBg: Int,
        val qrCaptionColor: Int,
        val onAccentText: Int = Color.rgb(15, 23, 42)
    )

    fun resolveThemePalette(cfg: WatermarkConfig): ThemePalette {
        val rawAccent = ACCENT_COLORS.getOrElse(cfg.accentColorIndex) { ACCENT_COLORS[0] }
        val theme = when (cfg.cardTheme) {
            "light", "clean" -> cfg.cardTheme
            else -> "dark"
        }
        if (theme == "light") {
            val lightAccent = LIGHT_ACCENT_COLORS.getOrElse(cfg.accentColorIndex) { LIGHT_ACCENT_COLORS[0] }
            val alpha = when {
                cfg.bgAlpha < 150 -> 218
                cfg.bgAlpha > 215 -> 248
                else -> 238
            }
            return ThemePalette(
                theme = "light",
                cardBg = Color.argb(alpha, 255, 255, 255),
                hasBorder = true,
                borderColor = Color.argb(175, Color.red(lightAccent), Color.green(lightAccent), Color.blue(lightAccent)),
                primaryText = Color.rgb(15, 23, 42),
                secondaryText = Color.rgb(30, 41, 59),
                mutedText = Color.rgb(51, 65, 85),
                accent = lightAccent,
                noteColor = Color.rgb(180, 83, 9),
                envColor = Color.rgb(4, 120, 87),
                antiColor = Color.rgb(4, 120, 87),
                dividerColor = Color.argb(56, 15, 23, 42),
                headerFill = Color.argb(34, Color.red(lightAccent), Color.green(lightAccent), Color.blue(lightAccent)),
                qrBoxBg = Color.argb(248, 255, 255, 255),
                qrCaptionColor = if (cfg.antiTamperMode) Color.rgb(4, 120, 87) else lightAccent,
                onAccentText = Color.WHITE
            )
        }
        if (theme == "clean") {
            return ThemePalette(
                theme = "clean",
                cardBg = Color.TRANSPARENT,
                hasBorder = false,
                borderColor = Color.TRANSPARENT,
                primaryText = Color.WHITE,
                secondaryText = Color.WHITE,
                mutedText = Color.rgb(248, 250, 252),
                accent = rawAccent,
                noteColor = Color.rgb(253, 224, 71),
                envColor = Color.rgb(110, 231, 183),
                antiColor = Color.rgb(52, 211, 153),
                dividerColor = Color.argb(115, 255, 255, 255),
                headerFill = Color.argb(68, 0, 0, 0),
                qrBoxBg = Color.argb(238, 255, 255, 255),
                qrCaptionColor = Color.rgb(15, 23, 42),
                onAccentText = Color.rgb(15, 23, 42)
            )
        }
        return ThemePalette(
            theme = "dark",
            cardBg = Color.argb(cfg.bgAlpha.coerceIn(95, 242), 11, 19, 43),
            hasBorder = true,
            borderColor = Color.argb(145, Color.red(rawAccent), Color.green(rawAccent), Color.blue(rawAccent)),
            primaryText = Color.WHITE,
            secondaryText = Color.rgb(226, 232, 240),
            mutedText = Color.rgb(168, 181, 198),
            accent = rawAccent,
            noteColor = Color.rgb(253, 230, 138),
            envColor = Color.rgb(167, 243, 208),
            antiColor = Color.rgb(52, 211, 153),
            dividerColor = Color.argb(54, 255, 255, 255),
            headerFill = Color.argb(64, Color.red(rawAccent), Color.green(rawAccent), Color.blue(rawAccent)),
            qrBoxBg = Color.argb(cfg.bgAlpha.coerceIn(145, 245), 11, 19, 43),
            qrCaptionColor = if (cfg.antiTamperMode) Color.rgb(52, 211, 153) else rawAccent,
            onAccentText = Color.rgb(15, 23, 42)
        )
    }

    data class WatermarkPresetEntry(
        val id: String,
        val name: String,
        val styleTemplate: Int,
        val cardTheme: String,
        val bgAlpha: Int,
        val accentColorIndex: Int,
        val fontScale: Float,
        val bottomRight: Boolean,
        val showBottomScrim: Boolean,
        val customTitle: String,
        val coordSystem: String,
        val useDms: Boolean,
        val showTime: Boolean,
        val showLocation: Boolean,
        val showCoords: Boolean,
        val showCoordTag: Boolean,
        val showAccuracy: Boolean,
        val showAddress: Boolean,
        val showNote: Boolean,
        val showAltitude: Boolean,
        val showAzimuth: Boolean,
        val showQrCode: Boolean,
        val note: String
    ) {
        fun toJsonObject(): JSONObject = JSONObject().apply {
            put("id", id)
            put("name", name)
            put("styleTemplate", styleTemplate)
            put("cardTheme", cardTheme)
            put("bgAlpha", bgAlpha)
            put("accentColorIndex", accentColorIndex)
            put("fontScale", fontScale.toDouble())
            put("bottomRight", bottomRight)
            put("showBottomScrim", showBottomScrim)
            put("customTitle", customTitle)
            put("coordSystem", coordSystem)
            put("useDms", useDms)
            put("showTime", showTime)
            put("showLocation", showLocation)
            put("showCoords", showCoords)
            put("showCoordTag", showCoordTag)
            put("showAccuracy", showAccuracy)
            put("showAddress", showAddress)
            put("showNote", showNote)
            put("showAltitude", showAltitude)
            put("showAzimuth", showAzimuth)
            put("showQrCode", showQrCode)
            put("note", note)
        }

        companion object {
            fun fromJsonObject(o: JSONObject): WatermarkPresetEntry = WatermarkPresetEntry(
                id = o.optString("id", "preset_${System.currentTimeMillis()}"),
                name = o.optString("name", "常用水印").take(18),
                styleTemplate = o.optInt("styleTemplate", 0),
                cardTheme = o.optString("cardTheme", "dark").let { if (it == "light" || it == "clean") it else "dark" },
                bgAlpha = o.optInt("bgAlpha", 185),
                accentColorIndex = o.optInt("accentColorIndex", 0),
                fontScale = o.optDouble("fontScale", 1.0).toFloat(),
                bottomRight = o.optBoolean("bottomRight", false),
                showBottomScrim = o.optBoolean("showBottomScrim", false),
                customTitle = o.optString("customTitle", "现场点位核验").take(18),
                coordSystem = o.optString("coordSystem", "WGS-84"),
                useDms = o.optBoolean("useDms", false),
                showTime = o.optBoolean("showTime", true),
                showLocation = o.optBoolean("showLocation", true),
                showCoords = o.optBoolean("showCoords", true),
                showCoordTag = o.optBoolean("showCoordTag", true),
                showAccuracy = o.optBoolean("showAccuracy", true),
                showAddress = o.optBoolean("showAddress", false),
                showNote = o.optBoolean("showNote", true),
                showAltitude = o.optBoolean("showAltitude", false),
                showAzimuth = o.optBoolean("showAzimuth", false),
                showQrCode = o.optBoolean("showQrCode", true),
                note = o.optString("note", "").take(30)
            )
        }
    }

    fun presetsToJson(list: List<WatermarkPresetEntry>): String {
        val arr = org.json.JSONArray()
        list.take(20).forEach { arr.put(it.toJsonObject()) }
        return arr.toString()
    }

    fun presetsFromJson(raw: String?): List<WatermarkPresetEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = org.json.JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { WatermarkPresetEntry.fromJsonObject(it) }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun encodePresetSharePayload(name: String, cfg: WatermarkConfig): String {
        val alphaMode = when {
            cfg.bgAlpha < 150 -> 0
            cfg.bgAlpha > 215 -> 2
            else -> 1
        }
        val minimal = JSONObject().apply {
            put("v", 25)
            put("n", name.ifBlank { cfg.customTitle }.take(18))
            put("t", cfg.styleTemplate)
            put("th", cfg.cardTheme)
            put("a", alphaMode)
            put("ac", cfg.accentColorIndex)
            put("fs", cfg.fontScale.toDouble())
            put("br", if (cfg.bottomRight) 1 else 0)
            put("sc", if (cfg.showBottomScrim) 1 else 0)
            put("ct", cfg.customTitle.take(18))
            put("cs", cfg.coordSystem)
            put("dm", if (cfg.useDms) 1 else 0)
            put("sT", if (cfg.showTime) 1 else 0)
            put("sL", if (cfg.showLocation) 1 else 0)
            put("sC", if (cfg.showCoords) 1 else 0)
            put("sG", if (cfg.showCoordTag) 1 else 0)
            put("sP", if (cfg.showAccuracy) 1 else 0)
            put("sA", if (cfg.showAddress) 1 else 0)
            put("sN", if (cfg.showNote) 1 else 0)
            put("sE", if (cfg.showAltitude || cfg.showAzimuth) 1 else 0)
            put("sQ", if (cfg.showQrCode) 1 else 0)
            put("nt", if (cfg.antiTamperMode) "" else cfg.note.take(30))
        }
        return "AMAP_WM_V25:" + minimal.toString()
    }

    fun decodePresetSharePayload(raw: String?): WatermarkPresetEntry? {
        if (raw.isNullOrBlank()) return null
        var s = raw.trim()
        if (s.contains("%7B") || s.contains("AMAP_WM_V25%3A")) {
            try { s = java.net.URLDecoder.decode(s, "UTF-8") } catch (_: Exception) {}
        }
        val idx = s.indexOf("AMAP_WM_V25:")
        if (idx == -1) return null
        val jsonPart = s.substring(idx + "AMAP_WM_V25:".length).trim()
        return try {
            val m = JSONObject(jsonPart)
            val alphaMode = m.optInt("a", 1)
            val mappedAlpha = when (alphaMode) {
                0 -> 130
                2 -> 235
                else -> 195
            }
            val envFlag = m.optInt("sE", 0) == 1
            WatermarkPresetEntry(
                id = "preset_${System.currentTimeMillis()}",
                name = m.optString("n", "好友分享水印").take(18),
                styleTemplate = m.optInt("t", 0),
                cardTheme = m.optString("th", "dark").let { if (it == "light" || it == "clean") it else "dark" },
                bgAlpha = mappedAlpha,
                accentColorIndex = m.optInt("ac", 0).coerceIn(0, ACCENT_COLORS.lastIndex),
                fontScale = m.optDouble("fs", 1.0).toFloat().coerceIn(0.8f, 1.25f),
                bottomRight = m.optInt("br", 0) == 1,
                showBottomScrim = m.optInt("sc", 0) == 1,
                customTitle = m.optString("ct", "现场点位核验").take(18),
                coordSystem = m.optString("cs", "WGS-84"),
                useDms = m.optInt("dm", 0) == 1,
                showTime = m.optInt("sT", 1) != 0,
                showLocation = m.optInt("sL", 1) != 0,
                showCoords = m.optInt("sC", 1) != 0,
                showCoordTag = m.optInt("sG", 1) != 0,
                showAccuracy = m.optInt("sP", 1) != 0,
                showAddress = m.optInt("sA", 0) == 1,
                showNote = m.optInt("sN", 1) != 0,
                showAltitude = envFlag,
                showAzimuth = envFlag,
                showQrCode = m.optInt("sQ", 1) != 0,
                note = m.optString("nt", "").take(30)
            )
        } catch (_: Exception) {
            null
        }
    }

    fun cropBitmapForAspect(source: Bitmap, aspectMode: String): Bitmap {
        if (aspectMode != "3:4") return source
        val srcW = source.width
        val srcH = source.height
        val targetRatio = if (srcH >= srcW) 3.0 / 4.0 else 4.0 / 3.0
        val curRatio = srcW.toDouble() / max(1, srcH).toDouble()
        if (abs(curRatio - targetRatio) < 0.025) return source
        return try {
            if (curRatio > targetRatio) {
                val sw = max(1, (srcH * targetRatio).roundToInt())
                val sx = max(0, ((srcW - sw) / 2.0).roundToInt())
                Bitmap.createBitmap(source, sx, 0, sw, srcH)
            } else {
                val sh = max(1, (srcW / targetRatio).roundToInt())
                val sy = max(0, ((srcH - sh) / 2.0).roundToInt())
                Bitmap.createBitmap(source, 0, sy, srcW, sh)
            }
        } catch (_: Exception) {
            source
        }
    }

    private val TYPEFACE_MONO_BOLD: Typeface by lazy { Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) }
    private val TYPEFACE_SANS_LIGHT: Typeface by lazy { Typeface.create("sans-serif-light", Typeface.NORMAL) }
    private val TYPEFACE_DEFAULT_BOLD: Typeface by lazy { Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }

    private class PaintPool {
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = TYPEFACE_MONO_BOLD }
        val rectF = RectF()
        val path = Path()
        // Cached LinearGradient shader for Template 0 optional bottom scrim (eliminates per-frame GC)
        var cachedScrimShader: LinearGradient? = null
        var cachedScrimTop: Float = -1f
        var cachedScrimBottom: Float = -1f
    }
    private val paintPool = object : ThreadLocal<PaintPool>() {
        override fun initialValue(): PaintPool = PaintPool()
    }

    fun rotateBitmapIfNeeded(source: Bitmap, rotationDegrees: Int): Bitmap {
        val norm = ((rotationDegrees % 360) + 360) % 360
        if (norm == 0) return source
        val matrix = Matrix().apply { postRotate(norm.toFloat()) }
        return try {
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        } catch (_: Exception) {
            source
        }
    }

    fun readExifRotationDegrees(file: File): Int {
        return try {
            val exif = ExifInterface(file.absolutePath)
            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } catch (_: Exception) {
            0
        }
    }

    fun getShareUriForFile(context: Context, file: File): Uri {
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    /**
     * Export all app photos as an engineering ledger CSV file in cacheDir ready for ShareSheet.
     */
    fun exportPhotosLedgerCsv(context: Context, photos: List<PhotoEntry>): File? {
        return try {
            val tsName = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val csvFile = File(context.cacheDir, "AmapWatermark_Ledger_$tsName.csv")
            fun esc(s: String): String {
                val cleaned = s.replace("\"", "\"\"").replace("\n", " ").replace("\r", " ")
                return "\"$cleaned\""
            }
            val sb = StringBuilder()
            // UTF-8 BOM so Excel opens Chinese cleanly
            sb.append('\uFEFF')
            sb.append("ID,时间,点位名称,详细地址,坐标系,高德纬度(GCJ-02),高德经度(GCJ-02),原始纬度(WGS-84),原始经度(WGS-84),海拔(m),方位角,精度(m),备注,防伪状态,防伪签名,图像指纹\n")
            for (p in photos) {
                val c = p.config
                val antiStatus = when {
                    c.antiTamperMode && c.isSignatureValid() -> "防伪验真通过"
                    c.antiTamperMode -> "防伪异常"
                    else -> "普通模式"
                }
                sb.append(esc(p.id)).append(',')
                    .append(esc(c.timestamp)).append(',')
                    .append(esc(c.shortPoi)).append(',')
                    .append(esc(c.address)).append(',')
                    .append(esc(c.coordSystem)).append(',')
                    .append(String.format(Locale.US, "%.6f", c.gcjLat)).append(',')
                    .append(String.format(Locale.US, "%.6f", c.gcjLon)).append(',')
                    .append(String.format(Locale.US, "%.6f", c.wgsLat)).append(',')
                    .append(String.format(Locale.US, "%.6f", c.wgsLon)).append(',')
                    .append(String.format(Locale.US, "%.1f", c.altitudeMeters)).append(',')
                    .append(esc(c.azimuthText)).append(',')
                    .append(String.format(Locale.US, "%.1f", c.accuracyMeters)).append(',')
                    .append(esc(c.note)).append(',')
                    .append(esc(antiStatus)).append(',')
                    .append(esc(c.antiTamperHash)).append(',')
                    .append(esc(c.imageHash)).append('\n')
            }
            csvFile.writeText(sb.toString(), Charsets.UTF_8)
            csvFile
        } catch (_: Exception) {
            null
        }
    }

    fun renderWatermarkedBitmap(cleanBitmap: Bitmap, cfg: WatermarkConfig): Bitmap {
        if (cfg.antiTamperMode) {
            if (cfg.imageHash.isBlank()) {
                cfg.imageHash = QrCodeGenerator.computeImagePerceptualHash(cleanBitmap)
            }
            cfg.ensureAntiTamperSignature()
        }
        val out = Bitmap.createBitmap(cleanBitmap.width, cleanBitmap.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val basePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawBitmap(cleanBitmap, 0f, 0f, basePaint)
        if (!cfg.noWatermark) {
            drawWatermarkOverlay(canvas, out.width, out.height, cfg)
        }
        return out
    }

    fun drawWatermarkOverlay(canvas: Canvas, width: Int, height: Int, cfg: WatermarkConfig, isLivePreview: Boolean = false) {
        if (cfg.noWatermark) return
        val isLandscape = width > height
        val orientFactor = if (isLandscape) 0.85f else 1.0f
        val baseScale = (min(width, height) / 1080f) * orientFactor * cfg.fontScale.coerceIn(0.78f, 1.25f)

        if (cfg.antiTamperMode && cfg.antiTamperHash.isBlank() && cfg.hasValidCoords()) {
            cfg.ensureAntiTamperSignature()
        }

        // Top-left floating Mini-Map mode (when miniMapPosition == 1 and template is 1 or 2)
        if (cfg.showMiniMap && cfg.miniMapPosition == 1 && cfg.styleTemplate in listOf(1, 2) && cfg.hasValidCoords()) {
            val mapSz = 160f * baseScale
            val margin = 28f * baseScale
            val topY = margin + 52f * baseScale
            drawVectorMiniMapBox(canvas, margin, topY, mapSz, baseScale, cfg)
        }

        when (cfg.styleTemplate) {
            0 -> drawStyle0CenteredBigTime(canvas, width, height, baseScale, isLandscape, cfg)
            1 -> drawStyle1EngineeringCard(canvas, width, height, baseScale, isLandscape, cfg)
            2 -> drawStyle2GisSurveyGrid(canvas, width, height, baseScale, isLandscape, cfg)
            3 -> drawStyle3MinimalistFilmBar(canvas, width, height, baseScale, isLandscape, cfg)
            4 -> drawStyle4LedgerTable(canvas, width, height, baseScale, isLandscape, cfg)
            5 -> drawStyle5CheckInBadge(canvas, width, height, baseScale, isLandscape, cfg)
            6 -> drawStyle6EvidenceAudit(canvas, width, height, baseScale, isLandscape, cfg)
            else -> drawStyle7MinimalCorner(canvas, width, height, baseScale, isLandscape, cfg)
        }

        if (cfg.showQrCode && cfg.hasValidCoords()) {
            drawAmapQrBadge(canvas, width, height, baseScale, isLandscape, cfg, isLivePreview)
        }
    }

    /**
     * Draw 160x160px High-Definition Vector Amap Mini-Map PiP
     */
    private fun drawVectorMiniMapBox(
        canvas: Canvas,
        boxX: Float,
        boxY: Float,
        boxSize: Float,
        scale: Float,
        cfg: WatermarkConfig
    ) {
        val pool = paintPool.get()!!
        val cornerR = 14f * scale

        canvas.save()
        pool.path.reset()
        pool.rectF.set(boxX, boxY, boxX + boxSize, boxY + boxSize)
        pool.path.addRoundRect(pool.rectF, cornerR, cornerR, Path.Direction.CW)
        canvas.clipPath(pool.path)

        pool.fillPaint.shader = null
        pool.fillPaint.color = Color.rgb(12, 22, 41)
        canvas.drawRect(boxX, boxY, boxX + boxSize, boxY + boxSize, pool.fillPaint)

        val latSeed = (abs(cfg.gcjLat * 10000.0).toLong() % 100L).toFloat()
        val lonSeed = (abs(cfg.gcjLon * 10000.0).toLong() % 100L).toFloat()
        val shiftX = ((lonSeed - 50f) / 100f) * (boxSize * 0.22f)
        val shiftY = ((latSeed - 50f) / 100f) * (boxSize * 0.22f)

        pool.fillPaint.color = Color.argb(36, 16, 185, 129)
        pool.rectF.set(
            boxX + 8f * scale + shiftX,
            boxY + 10f * scale + shiftY,
            boxX + 8f * scale + shiftX + boxSize * 0.35f,
            boxY + 10f * scale + shiftY + boxSize * 0.28f
        )
        canvas.drawRoundRect(pool.rectF, 6f * scale, 6f * scale, pool.fillPaint)

        pool.fillPaint.color = Color.argb(42, 14, 165, 233)
        pool.path.reset()
        pool.path.moveTo(boxX, boxY + boxSize * 0.72f + shiftY * 0.5f)
        pool.path.quadTo(
            boxX + boxSize * 0.48f,
            boxY + boxSize * 0.56f + shiftX * 0.4f,
            boxX + boxSize,
            boxY + boxSize * 0.82f
        )
        pool.path.lineTo(boxX + boxSize, boxY + boxSize)
        pool.path.lineTo(boxX, boxY + boxSize)
        pool.path.close()
        canvas.drawPath(pool.path, pool.fillPaint)

        pool.strokePaint.color = Color.argb(36, 56, 189, 248)
        pool.strokePaint.strokeWidth = 1.0f * scale
        val step = boxSize / 4f
        for (i in 1..3) {
            canvas.drawLine(boxX + i * step, boxY, boxX + i * step, boxY + boxSize, pool.strokePaint)
            canvas.drawLine(boxX, boxY + i * step, boxX + boxSize, boxY + i * step, pool.strokePaint)
        }

        pool.strokePaint.color = Color.argb(75, 148, 163, 184)
        pool.strokePaint.strokeWidth = 3.5f * scale
        canvas.drawLine(boxX, boxY + boxSize * 0.32f + shiftY, boxX + boxSize, boxY + boxSize * 0.27f + shiftY, pool.strokePaint)
        canvas.drawLine(boxX + boxSize * 0.28f + shiftX, boxY, boxX + boxSize * 0.33f + shiftX, boxY + boxSize, pool.strokePaint)
        canvas.drawLine(boxX + boxSize * 0.74f + shiftX * 0.6f, boxY, boxX + boxSize * 0.68f + shiftX * 0.6f, boxY + boxSize, pool.strokePaint)

        pool.strokePaint.color = Color.argb(125, 245, 158, 11)
        pool.strokePaint.strokeWidth = 5.0f * scale
        canvas.drawLine(boxX, boxY + boxSize * 0.56f + shiftY * 0.7f, boxX + boxSize, boxY + boxSize * 0.48f + shiftY * 0.7f, pool.strokePaint)
        canvas.drawLine(boxX + boxSize * 0.52f + shiftX * 0.7f, boxY, boxX + boxSize * 0.47f + shiftX * 0.7f, boxY + boxSize, pool.strokePaint)

        val cx = boxX + boxSize / 2f
        val cy = boxY + boxSize / 2f

        pool.fillPaint.color = Color.argb(32, 56, 189, 248)
        canvas.drawCircle(cx, cy, boxSize * 0.24f, pool.fillPaint)
        pool.strokePaint.color = Color.argb(115, 56, 189, 248)
        pool.strokePaint.strokeWidth = 1.2f * scale
        canvas.drawCircle(cx, cy, boxSize * 0.24f, pool.strokePaint)

        val coneRadius = boxSize * 0.36f
        pool.fillPaint.color = Color.argb(76, 56, 189, 248)
        pool.rectF.set(cx - coneRadius, cy - coneRadius, cx + coneRadius, cy + coneRadius)
        val startAngle = (cfg.azimuthDeg - 90 - 28).toFloat()
        canvas.drawArc(pool.rectF, startAngle, 56f, true, pool.fillPaint)

        pool.strokePaint.color = Color.rgb(220, 38, 38)
        pool.strokePaint.strokeWidth = 2.8f * scale
        canvas.drawLine(cx, cy - 8f * scale, cx, cy + 2f * scale, pool.strokePaint)

        pool.fillPaint.color = Color.rgb(239, 68, 68)
        canvas.drawCircle(cx, cy - 10f * scale, 6.5f * scale, pool.fillPaint)
        pool.strokePaint.color = Color.WHITE
        pool.strokePaint.strokeWidth = 1.5f * scale
        canvas.drawCircle(cx, cy - 10f * scale, 6.5f * scale, pool.strokePaint)

        pool.fillPaint.color = Color.WHITE
        canvas.drawCircle(cx - 1.5f * scale, cy - 11.5f * scale, 1.8f * scale, pool.fillPaint)

        pool.fillPaint.color = Color.argb(210, 15, 23, 42)
        pool.rectF.set(boxX + 6f * scale, boxY + 6f * scale, boxX + 44f * scale, boxY + 25f * scale)
        canvas.drawRoundRect(pool.rectF, 5f * scale, 5f * scale, pool.fillPaint)
        pool.textPaint.apply {
            clearShadowLayer()
            color = Color.rgb(56, 189, 248)
            textSize = 11.5f * scale
            typeface = TYPEFACE_DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("▲N", boxX + 25f * scale, boxY + 19.5f * scale, pool.textPaint)

        pool.fillPaint.color = Color.argb(220, 11, 19, 43)
        canvas.drawRect(boxX, boxY + boxSize - 24f * scale, boxX + boxSize, boxY + boxSize, pool.fillPaint)
        pool.textPaint.apply {
            color = Color.rgb(226, 232, 240)
            textSize = 12f * scale
            typeface = TYPEFACE_DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        val poiLabel = cfg.shortPoi.ifBlank { "高德测绘点" }
        canvas.drawText(ellipsizeToWidth(poiLabel, pool.textPaint, boxSize - 10f * scale), cx, boxY + boxSize - 7.5f * scale, pool.textPaint)

        canvas.restore()

        val accentColor = ACCENT_COLORS.getOrElse(cfg.accentColorIndex) { ACCENT_COLORS[0] }
        pool.strokePaint.color = Color.argb(165, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        pool.strokePaint.strokeWidth = 1.8f * scale
        pool.rectF.set(boxX, boxY, boxX + boxSize, boxY + boxSize)
        canvas.drawRoundRect(pool.rectF, cornerR, cornerR, pool.strokePaint)
    }

    /**
     * Draw sleek Amap Location QR Badge with ISO-compliant 4-module quiet zone!
     */
    private fun drawAmapQrBadge(
        canvas: Canvas,
        width: Int,
        height: Int,
        scale: Float,
        isLandscape: Boolean,
        cfg: WatermarkConfig,
        isLivePreview: Boolean = false
    ) {
        val pool = paintPool.get()!!
        val pal = resolveThemePalette(cfg)
        val effectiveTs = if (isLivePreview && cfg.antiTamperMode) {
            "${cfg.dateWeek.substringBefore(" ")} ${cfg.timeHm}:00"
        } else {
            cfg.timestamp
        }
        val url = QrCodeGenerator.buildAmapJumpUrl(
            gcjLat = cfg.gcjLat,
            gcjLon = cfg.gcjLon,
            shortPoi = cfg.shortPoi,
            antiTamperEnabled = cfg.antiTamperMode,
            timestamp = effectiveTs,
            antiTamperHash = if (isLivePreview) "" else cfg.antiTamperHash,
            ntpSynced = cfg.ntpSynced,
            note = cfg.note,
            imageHash = if (isLivePreview) "" else cfg.imageHash
        )
        val matrix = QrCodeGenerator.encodeUrlToMatrix(url)
        val modules = matrix.size
        val qrBoxSize = (if (isLandscape) 128f else 140f) * scale
        val labelH = 24f * scale
        val totalH = qrBoxSize + labelH
        val margin = 26f * scale

        val placeLeft = cfg.bottomRight && cfg.styleTemplate !in listOf(0, 3)
        val boxLeft = if (placeLeft) margin else (width - qrBoxSize - margin)
        val bottomOffset = if (cfg.styleTemplate == 3) (if (isLandscape) 104f else 118f) * scale else margin
        val boxTop = height - totalH - bottomOffset

        pool.fillPaint.shader = null
        pool.fillPaint.color = pal.qrBoxBg
        pool.rectF.set(boxLeft, boxTop, boxLeft + qrBoxSize, boxTop + totalH)
        canvas.drawRoundRect(pool.rectF, 14f * scale, 14f * scale, pool.fillPaint)

        pool.strokePaint.color = pal.qrCaptionColor
        pool.strokePaint.strokeWidth = 1.6f * scale
        canvas.drawRoundRect(pool.rectF, 14f * scale, 14f * scale, pool.strokePaint)

        val pad = 7f * scale
        val whiteSize = qrBoxSize - pad * 2f
        val whiteLeft = boxLeft + pad
        val whiteTop = boxTop + pad
        pool.fillPaint.color = Color.WHITE
        pool.rectF.set(whiteLeft, whiteTop, whiteLeft + whiteSize, whiteTop + whiteSize)
        canvas.drawRoundRect(pool.rectF, 6f * scale, 6f * scale, pool.fillPaint)

        val totalModulesWithQuiet = modules + 8
        val cellSize = whiteSize / totalModulesWithQuiet.toFloat()
        val startX = whiteLeft + cellSize * 4f
        val startY = whiteTop + cellSize * 4f

        pool.fillPaint.color = Color.BLACK
        for (r in 0 until modules) {
            val row = matrix[r]
            val y0 = startY + r * cellSize
            for (c in 0 until modules) {
                if (row[c]) {
                    val x0 = startX + c * cellSize
                    canvas.drawRect(x0, y0, x0 + cellSize + 0.35f, y0 + cellSize + 0.35f, pool.fillPaint)
                }
            }
        }

        val caption = if (cfg.antiTamperMode) "防伪定位" else "扫码导航"
        pool.textPaint.apply {
            clearShadowLayer()
            color = pal.qrCaptionColor
            textSize = 14f * scale
            typeface = TYPEFACE_DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(caption, boxLeft + qrBoxSize / 2f, boxTop + qrBoxSize + 16f * scale, pool.textPaint)
    }

    private fun applyCleanTextShadow(paint: Paint, pal: ThemePalette, scale: Float) {
        if (pal.theme == "clean") {
            paint.setShadowLayer(12f * scale, 0f, 2.5f * scale, Color.argb(238, 0, 0, 0))
        } else {
            paint.clearShadowLayer()
        }
    }

    private fun buildCoordString(cfg: WatermarkConfig): String {
        if (!cfg.hasValidCoords()) {
            return "GPS 定位中..."
        }
        val isGcj = (cfg.coordSystem == "GCJ-02")
        val shownLat = if (isGcj) cfg.gcjLat else cfg.wgsLat
        val shownLon = if (isGcj) cfg.gcjLon else cfg.wgsLon
        val coordStr = CoordinateConverter.formatCoordinate(shownLat, shownLon, cfg.useDms)
        val sysTag = if (cfg.showCoordTag) " [${cfg.coordSystem}]" else ""
        val accTag = if (cfg.showAccuracy && cfg.accuracyMeters > 0f) String.format(Locale.US, " ±%.1fm", cfg.accuracyMeters) else ""
        return "$coordStr$sysTag$accTag"
    }

    private fun buildEnvTelemetryLine(cfg: WatermarkConfig): String {
        val parts = mutableListOf<String>()
        if (cfg.showAltitude) {
            parts.add(String.format(Locale.US, "海拔 %.1fm", cfg.altitudeMeters))
        }
        if (cfg.showAzimuth && cfg.azimuthText.isNotBlank()) {
            parts.add("方位 ${cfg.azimuthText}")
        }
        return parts.joinToString(" · ")
    }

    private fun buildAntiTamperLine(cfg: WatermarkConfig): String {
        if (!cfg.antiTamperMode) return ""
        if (!cfg.hasValidCoords()) return "防伪模式待定位锁定..."
        val sig = cfg.ensureAntiTamperSignature().take(12)
        val ntpLabel = if (cfg.ntpSynced) "NTP授时已锁" else "防伪锁定"
        return "$ntpLabel · SHA256:$sig"
    }

    private fun ellipsizeToWidth(text: String, paint: Paint, maxWidth: Float): String {
        if (text.isEmpty() || maxWidth <= 0f) return ""
        if (paint.measureText(text) <= maxWidth) return text
        val ellipsis = "..."
        val ellW = paint.measureText(ellipsis)
        var end = text.length
        while (end > 1 && paint.measureText(text, 0, end) + ellW > maxWidth) {
            end--
        }
        return text.substring(0, end) + ellipsis
    }

    private fun wrapTextToTwoLines(text: String, paint: Paint, maxWidth: Float): List<String> {
        if (text.isEmpty() || maxWidth <= 0f) return emptyList()
        if (paint.measureText(text) <= maxWidth) return listOf(text)
        var splitIdx = 1
        while (splitIdx < text.length && paint.measureText(text, 0, splitIdx + 1) <= maxWidth) {
            splitIdx++
        }
        val line1 = text.substring(0, splitIdx)
        val rem = text.substring(splitIdx).trimStart()
        val line2 = ellipsizeToWidth(rem, paint, maxWidth)
        return listOf(line1, line2)
    }

    /**
     * Style 0: 经典大字时间
     * v9.0.0: 底部托底暗影改为可选且默认关闭 (cfg.showBottomScrim)，开启时复用缓存 Shader 消除每帧 GC。
     */
    private fun drawStyle0CenteredBigTime(
        canvas: Canvas,
        width: Int,
        height: Int,
        scale: Float,
        isLandscape: Boolean,
        cfg: WatermarkConfig
    ) {
        val pool = paintPool.get()!!
        val hasQr = cfg.showQrCode && cfg.hasValidCoords()
        val qrReserveRight = if (hasQr) 182f * scale else 28f * scale
        val leftMargin = 28f * scale
        val safeZoneWidth = (width - leftMargin - qrReserveRight).coerceAtLeast(width * 0.55f)
        val cx = if (hasQr) (leftMargin + safeZoneWidth / 2f) else (width / 2f)
        val maxLineW = safeZoneWidth - 16f * scale

        val fullCoordLine = buildCoordString(cfg)
        val envLine = buildEnvTelemetryLine(cfg)
        val antiLine = buildAntiTamperLine(cfg)
        val accentColor = ACCENT_COLORS.getOrElse(cfg.accentColorIndex) { ACCENT_COLORS[0] }

        if (cfg.showBottomScrim) {
            val scrimH = if (isLandscape) 260f * scale else 340f * scale
            val scrimTop = height - scrimH
            val scrimBottom = height.toFloat()
            if (pool.cachedScrimShader == null ||
                abs(pool.cachedScrimTop - scrimTop) > 1f ||
                abs(pool.cachedScrimBottom - scrimBottom) > 1f
            ) {
                pool.cachedScrimShader = LinearGradient(
                    0f, scrimTop, 0f, scrimBottom,
                    Color.TRANSPARENT, Color.argb(140, 0, 0, 0),
                    Shader.TileMode.CLAMP
                )
                pool.cachedScrimTop = scrimTop
                pool.cachedScrimBottom = scrimBottom
            }
            pool.fillPaint.shader = pool.cachedScrimShader
            canvas.drawRect(0f, scrimTop, width.toFloat(), scrimBottom, pool.fillPaint)
            pool.fillPaint.shader = null
        }

        var cursorBottomY = height - (if (isLandscape) 28f * scale else 36f * scale)

        if (antiLine.isNotEmpty()) {
            pool.monoPaint.apply {
                color = Color.rgb(52, 211, 153)
                textSize = 20f * scale
                typeface = TYPEFACE_MONO_BOLD
                textAlign = Paint.Align.CENTER
                setShadowLayer(7f * scale, 0f, 2f * scale, Color.argb(225, 0, 0, 0))
            }
            canvas.drawText(ellipsizeToWidth(antiLine, pool.monoPaint, maxLineW), cx, cursorBottomY, pool.monoPaint)
            cursorBottomY -= 32f * scale
        }

        if (cfg.showNote && cfg.note.isNotBlank()) {
            pool.textPaint.apply {
                color = Color.rgb(253, 230, 138)
                textSize = 24f * scale
                typeface = Typeface.DEFAULT
                textAlign = Paint.Align.CENTER
                setShadowLayer(7f * scale, 0f, 2f * scale, Color.argb(220, 0, 0, 0))
            }
            val clippedNote = ellipsizeToWidth("备注：${cfg.note}", pool.textPaint, maxLineW)
            canvas.drawText(clippedNote, cx, cursorBottomY, pool.textPaint)
            cursorBottomY -= 34f * scale
        }

        if (envLine.isNotEmpty()) {
            pool.textPaint.apply {
                color = Color.rgb(167, 243, 208)
                textSize = 21.5f * scale
                typeface = TYPEFACE_MONO_BOLD
                textAlign = Paint.Align.CENTER
                setShadowLayer(7f * scale, 0f, 2f * scale, Color.argb(220, 0, 0, 0))
            }
            canvas.drawText(ellipsizeToWidth(envLine, pool.textPaint, maxLineW), cx, cursorBottomY, pool.textPaint)
            cursorBottomY -= 32f * scale
        }

        if (cfg.showAddress && cfg.address.isNotBlank()) {
            pool.textPaint.apply {
                color = Color.argb(242, 241, 245, 249)
                textSize = 22.5f * scale
                typeface = Typeface.DEFAULT
                textAlign = Paint.Align.CENTER
                setShadowLayer(7f * scale, 0f, 2f * scale, Color.argb(220, 0, 0, 0))
            }
            val clippedAddr = ellipsizeToWidth(cfg.address, pool.textPaint, maxLineW)
            canvas.drawText(clippedAddr, cx, cursorBottomY, pool.textPaint)
            cursorBottomY -= 34f * scale
        }

        if (cfg.showCoords) {
            val pal = resolveThemePalette(cfg)
            val isClean = pal.theme == "clean"
            pool.monoPaint.apply {
                applyCleanTextShadow(this, pal, scale)
                color = if (isClean) Color.WHITE else pal.accent
                textSize = 23.5f * scale
                typeface = TYPEFACE_MONO_BOLD
            }
            val clippedCoord = ellipsizeToWidth(fullCoordLine, pool.monoPaint, maxLineW - 44f * scale)
            val textW = pool.monoPaint.measureText(clippedCoord)
            val pillPadX = 20f * scale
            val pillH = 38f * scale
            val pillTop = cursorBottomY - 28f * scale
            pool.rectF.set(cx - textW / 2f - pillPadX, pillTop, cx + textW / 2f + pillPadX, pillTop + pillH)

            if (!isClean) {
                pool.fillPaint.shader = null
                pool.fillPaint.color = pal.cardBg
                pool.strokePaint.color = pal.borderColor
                pool.strokePaint.strokeWidth = 1.5f * scale
                canvas.drawRoundRect(pool.rectF, 19f * scale, 19f * scale, pool.fillPaint)
                canvas.drawRoundRect(pool.rectF, 19f * scale, 19f * scale, pool.strokePaint)
            }

            pool.monoPaint.textAlign = Paint.Align.CENTER
            canvas.drawText(clippedCoord, cx, cursorBottomY, pool.monoPaint)
            pool.monoPaint.clearShadowLayer()
            cursorBottomY -= 46f * scale
        }

        if (cfg.showTime || cfg.showLocation) {
            pool.textPaint.apply {
                color = Color.WHITE
                textSize = 31f * scale
                typeface = Typeface.DEFAULT
                setShadowLayer(9f * scale, 0f, 2.5f * scale, Color.argb(220, 0, 0, 0))
            }
            val datePart = if (cfg.showTime) cfg.dateWeek else ""
            val rawPoi = if (cfg.showLocation) cfg.shortPoi else ""
            val dateW = if (datePart.isNotEmpty()) pool.textPaint.measureText("$datePart  ") else 0f
            val pinWidth = if (rawPoi.isNotEmpty()) 30f * scale else 0f
            val availableForPoi = (maxLineW - dateW - pinWidth).coerceAtLeast(110f * scale)
            val poiPart = ellipsizeToWidth(rawPoi, pool.textPaint, availableForPoi)
            val poiW = if (poiPart.isNotEmpty()) pool.textPaint.measureText(poiPart) else 0f
            val totalW = dateW + pinWidth + poiW
            var startX = cx - totalW / 2f

            if (datePart.isNotEmpty()) {
                pool.textPaint.textAlign = Paint.Align.LEFT
                canvas.drawText("$datePart  ", startX, cursorBottomY, pool.textPaint)
                startX += dateW
            }
            if (poiPart.isNotEmpty()) {
                val pinCenterX = startX + 12f * scale
                val pinHeadY = cursorBottomY - 19f * scale
                pool.strokePaint.apply {
                    color = Color.rgb(220, 38, 38)
                    strokeWidth = 3.0f * scale
                    strokeCap = Paint.Cap.ROUND
                }
                canvas.drawLine(pinCenterX, pinHeadY + 5f * scale, pinCenterX, cursorBottomY - 2f * scale, pool.strokePaint)
                pool.fillPaint.shader = null
                pool.fillPaint.color = Color.rgb(239, 68, 68)
                canvas.drawCircle(pinCenterX, pinHeadY, 8.5f * scale, pool.fillPaint)
                pool.fillPaint.color = Color.rgb(254, 202, 202)
                canvas.drawCircle(pinCenterX - 2f * scale, pinHeadY - 2f * scale, 2.2f * scale, pool.fillPaint)

                startX += pinWidth
                pool.textPaint.textAlign = Paint.Align.LEFT
                canvas.drawText(poiPart, startX, cursorBottomY, pool.textPaint)
            }
            cursorBottomY -= (if (isLandscape) 64f * scale else 72f * scale)
        }

        if (cfg.showTime) {
            pool.textPaint.apply {
                color = Color.WHITE
                textSize = (if (isLandscape) 98f else 114f) * scale
                textAlign = Paint.Align.CENTER
                typeface = TYPEFACE_SANS_LIGHT
                setShadowLayer(12f * scale, 0f, 3f * scale, Color.argb(215, 0, 0, 0))
            }
            canvas.drawText(cfg.timeHm, cx, cursorBottomY, pool.textPaint)
        }
    }

    /**
     * Style 1: 现代流式巡检卡片（左竖条 + 大时钟 + 胶囊标签，无内网格线）
     */
    private fun drawStyle1EngineeringCard(
        canvas: Canvas,
        width: Int,
        height: Int,
        scale: Float,
        isLandscape: Boolean,
        cfg: WatermarkConfig
    ) {
        val pool = paintPool.get()!!
        val pal = resolveThemePalette(cfg)
        val accentColor = pal.accent
        val isClean = pal.theme == "clean"
        val margin = 26f * scale
        val hasQr = cfg.showQrCode && cfg.hasValidCoords()
        val qrSpace = if (hasQr) 178f * scale else 0f
        val maxAllowedBoxW = if (isLandscape) (width * 0.62f) else (width - margin * 2 - qrSpace)
        val embedMiniMap = cfg.showMiniMap && cfg.miniMapPosition == 0 && cfg.hasValidCoords()
        val mapSize = if (embedMiniMap) 156f * scale else 0f
        val mapGap = if (embedMiniMap) 16f * scale else 0f
        val padX = 20f * scale
        val padY = 18f * scale
        val stripeW = 8f * scale
        val stripeGap = 15f * scale
        val lineGap = 33f * scale
        val heroHeight = 56f * scale

        val boxW = maxAllowedBoxW.coerceIn(420f * scale, 840f * scale)
        val mainStartOffset = padX + stripeW + stripeGap + mapSize + mapGap
        val maxContentW = (boxW - mainStartOffset - padX).coerceAtLeast(200f * scale)

        data class FlowRow(val text: String, val color: Int, val size: Float, val mono: Boolean, val bold: Boolean, val step: Float)
        val flowRows = mutableListOf<FlowRow>()
        if (cfg.showLocation && cfg.shortPoi.isNotBlank()) {
            pool.textPaint.textSize = 25f * scale
            pool.textPaint.typeface = TYPEFACE_DEFAULT_BOLD
            val wrapped = wrapTextToTwoLines(cfg.shortPoi, pool.textPaint, maxContentW)
            wrapped.forEachIndexed { idx, part ->
                if (part.isNotBlank()) {
                    flowRows.add(FlowRow(part, if (idx == 0) pal.primaryText else pal.secondaryText, if (idx == 0) 25f * scale else 22f * scale, false, true, if (idx == 0) 36f * scale else 31f * scale))
                }
            }
        }
        if (cfg.showCoords) {
            flowRows.add(FlowRow(buildCoordString(cfg), accentColor, (if (cfg.useDms) 19.5f else 21.5f) * scale, true, true, lineGap))
        }
        if (cfg.showAddress && cfg.address.isNotBlank()) {
            flowRows.add(FlowRow(cfg.address, pal.secondaryText, 20.5f * scale, false, false, lineGap))
        }
        val envLine = buildEnvTelemetryLine(cfg)
        if (envLine.isNotEmpty()) {
            flowRows.add(FlowRow(envLine, pal.envColor, 20.5f * scale, true, true, lineGap))
        }
        if (cfg.showNote && cfg.note.isNotBlank()) {
            flowRows.add(FlowRow("备注：${cfg.note}", pal.noteColor, 21f * scale, false, true, lineGap))
        }
        if (cfg.antiTamperMode) {
            val antiVal = if (cfg.hasValidCoords()) {
                "SHA256:${cfg.ensureAntiTamperSignature().take(12)} · ${if (cfg.ntpSynced) "权威授时" else "防伪已锁"}"
            } else "待定位锁定"
            flowRows.add(FlowRow(antiVal, pal.antiColor, 19.5f * scale, true, true, lineGap))
        }
        if (flowRows.isEmpty()) {
            flowRows.add(FlowRow("高德 ${cfg.coordSystem} 零偏差已对齐", pal.primaryText, 22f * scale, false, true, lineGap))
        }

        val linesTotalH = flowRows.sumOf { it.step.toDouble() }.toFloat()
        val contentH = heroHeight + max(linesTotalH, 28f * scale)
        val boxH = padY * 2 + max(contentH, if (embedMiniMap) mapSize + 6f * scale else 0f)
        val boxLeft = if (cfg.bottomRight) (width - boxW - margin) else margin
        val boxTop = height - boxH - margin

        if (!isClean) {
            pool.fillPaint.shader = null
            pool.fillPaint.color = pal.cardBg
            pool.strokePaint.color = pal.borderColor
            pool.strokePaint.strokeWidth = 1.8f * scale
            pool.rectF.set(boxLeft, boxTop, boxLeft + boxW, boxTop + boxH)
            canvas.drawRoundRect(pool.rectF, 20f * scale, 20f * scale, pool.fillPaint)
            canvas.drawRoundRect(pool.rectF, 20f * scale, 20f * scale, pool.strokePaint)
        }

        // 左侧贯通彩色竖条
        pool.fillPaint.color = accentColor
        pool.rectF.set(boxLeft + padX, boxTop + padY, boxLeft + padX + stripeW, boxTop + boxH - padY)
        canvas.drawRoundRect(pool.rectF, stripeW / 2f, stripeW / 2f, pool.fillPaint)

        // 可选嵌入式地图框
        val heroLeftX = boxLeft + padX + stripeW + stripeGap + (if (embedMiniMap) mapSize + mapGap else 0f)
        if (embedMiniMap) {
            drawVectorMiniMapBox(
                canvas = canvas,
                boxX = boxLeft + padX + stripeW + stripeGap,
                boxY = boxTop + (boxH - mapSize) / 2f,
                boxSize = mapSize,
                scale = scale,
                cfg = cfg
            )
        }

        // 右上胶囊徽章（无内部横向分割线）
        val pillW = if (cfg.showCoordTag || cfg.antiTamperMode) 104f * scale else 0f
        val pillH = 30f * scale
        val pillX = boxLeft + boxW - padX - pillW
        val pillY = boxTop + padY + 4f * scale
        if (pillW > 0f) {
            val pillColor = if (cfg.antiTamperMode) pal.antiColor else accentColor
            pool.rectF.set(pillX, pillY, pillX + pillW, pillY + pillH)
            if (!isClean) {
                pool.fillPaint.color = pillColor
                canvas.drawRoundRect(pool.rectF, pillH / 2f, pillH / 2f, pool.fillPaint)
            } else {
                pool.strokePaint.color = pillColor
                pool.strokePaint.strokeWidth = 1.6f * scale
                canvas.drawRoundRect(pool.rectF, pillH / 2f, pillH / 2f, pool.strokePaint)
            }
            pool.monoPaint.apply {
                clearShadowLayer()
                color = if (isClean) pillColor else if (cfg.antiTamperMode) Color.rgb(15, 23, 42) else pal.onAccentText
                textSize = 16.5f * scale
                typeface = TYPEFACE_MONO_BOLD
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(if (cfg.antiTamperMode) "防伪已锁" else cfg.coordSystem, pool.rectF.centerX(), pillY + 21f * scale, pool.monoPaint)
        }

        // 顶部 Hero 区：大时钟 + 标题/日期
        var metaX = heroLeftX
        if (cfg.showTime) {
            pool.monoPaint.apply {
                applyCleanTextShadow(this, pal, scale)
                color = pal.primaryText
                textSize = 44f * scale
                typeface = TYPEFACE_MONO_BOLD
                textAlign = Paint.Align.LEFT
            }
            canvas.drawText(cfg.timeHm, metaX, boxTop + padY + 38f * scale, pool.monoPaint)
            metaX += pool.monoPaint.measureText(cfg.timeHm) + 14f * scale
        }

        val metaAvailW = (boxLeft + boxW - padX - pillW - 10f * scale - metaX).coerceAtLeast(60f * scale)
        pool.textPaint.apply {
            applyCleanTextShadow(this, pal, scale)
            color = accentColor
            textSize = 21f * scale
            typeface = TYPEFACE_DEFAULT_BOLD
            textAlign = Paint.Align.LEFT
        }
        canvas.drawText(
            ellipsizeToWidth(cfg.customTitle.ifBlank { "现场点位核验" }, pool.textPaint, metaAvailW),
            metaX,
            boxTop + padY + 19f * scale,
            pool.textPaint
        )
        if (cfg.showTime) {
            pool.textPaint.color = pal.mutedText
            pool.textPaint.textSize = 17.5f * scale
            canvas.drawText(
                ellipsizeToWidth(cfg.dateWeek, pool.textPaint, metaAvailW),
                metaX,
                boxTop + padY + 41f * scale,
                pool.textPaint
            )
        }

        // 流式正文（无边框线，疏朗易读）
        var curY = boxTop + padY + heroHeight
        flowRows.forEach { row ->
            curY += row.step * 0.76f
            val p = if (row.mono) pool.monoPaint else pool.textPaint
            applyCleanTextShadow(p, pal, scale)
            p.color = row.color
            p.textSize = row.size
            p.textAlign = Paint.Align.LEFT
            p.typeface = if (row.mono) TYPEFACE_MONO_BOLD else if (row.bold) TYPEFACE_DEFAULT_BOLD else Typeface.DEFAULT
            canvas.drawText(ellipsizeToWidth(row.text, p, maxContentW), heroLeftX, curY, p)
            curY += row.step * 0.24f
        }
        pool.monoPaint.clearShadowLayer()
        pool.textPaint.clearShadowLayer()
    }

    /**
     * Style 2: 经纬网格测绘
     */
    private fun drawStyle2GisSurveyGrid(
        canvas: Canvas,
        width: Int,
        height: Int,
        scale: Float,
        isLandscape: Boolean,
        cfg: WatermarkConfig
    ) {
        val pool = paintPool.get()!!
        val margin = 26f * scale
        val hasQr = cfg.showQrCode && cfg.hasValidCoords()
        val qrSpace = if (hasQr) 178f * scale else 0f
        val maxAllowedW = if (isLandscape) (width * 0.60f) else (width - margin * 2 - qrSpace)
        val embedMiniMap = cfg.showMiniMap && cfg.miniMapPosition == 0 && cfg.hasValidCoords()
        val mapSize = if (embedMiniMap) 160f * scale else 0f
        val boxW = maxAllowedW.coerceIn(420f * scale, 820f * scale)
        val envLine = buildEnvTelemetryLine(cfg)
        val antiLine = buildAntiTamperLine(cfg)
        val hasFooter = (cfg.showAddress && cfg.address.isNotBlank()) || (cfg.showNote && cfg.note.isNotBlank()) || envLine.isNotEmpty() || antiLine.isNotEmpty()
        val baseGridH = if (hasFooter) 196f * scale else 156f * scale
        val boxH = if (embedMiniMap) max(baseGridH, mapSize + 24f * scale) else baseGridH
        val boxLeft = if (cfg.bottomRight) (width - boxW - margin) else margin
        val boxTop = height - boxH - margin

        val pal = resolveThemePalette(cfg)
        val accentColor = pal.accent
        val isClean = pal.theme == "clean"
        if (!isClean) {
            pool.fillPaint.shader = null
            pool.fillPaint.color = pal.cardBg
            pool.rectF.set(boxLeft, boxTop, boxLeft + boxW, boxTop + boxH)
            canvas.drawRoundRect(pool.rectF, 16f * scale, 16f * scale, pool.fillPaint)
        }

        val gridLeft = if (embedMiniMap) (boxLeft + mapSize + 22f * scale) else boxLeft
        val gridW = (boxLeft + boxW) - gridLeft

        if (embedMiniMap) {
            drawVectorMiniMapBox(
                canvas = canvas,
                boxX = boxLeft + 12f * scale,
                boxY = boxTop + (boxH - mapSize) / 2f,
                boxSize = mapSize,
                scale = scale,
                cfg = cfg
            )
        }

        val headerH = 52f * scale
        if (!isClean) {
            pool.fillPaint.color = pal.headerFill
            pool.rectF.set(gridLeft, boxTop, boxLeft + boxW, boxTop + headerH)
            canvas.drawRoundRect(pool.rectF, 14f * scale, 14f * scale, pool.fillPaint)

            pool.strokePaint.color = pal.borderColor
            pool.strokePaint.strokeWidth = 1.8f * scale
            pool.rectF.set(boxLeft, boxTop, boxLeft + boxW, boxTop + boxH)
            canvas.drawRoundRect(pool.rectF, 16f * scale, 16f * scale, pool.strokePaint)
        }

        pool.monoPaint.apply {
            applyCleanTextShadow(this, pal, scale)
            color = accentColor
            textSize = 22f * scale
            typeface = TYPEFACE_MONO_BOLD
            textAlign = Paint.Align.LEFT
        }
        val headerLineText = if (cfg.showCoords) {
            buildCoordString(cfg)
        } else {
            "${cfg.customTitle.ifBlank { "经纬网格测绘" }} · ${cfg.coordSystem}"
        }
        canvas.drawText(ellipsizeToWidth(headerLineText, pool.monoPaint, gridW - 28f * scale), gridLeft + 14f * scale, boxTop + 34f * scale, pool.monoPaint)

        pool.strokePaint.color = pal.dividerColor
        pool.strokePaint.strokeWidth = 1.2f * scale
        canvas.drawLine(gridLeft, boxTop + headerH, boxLeft + boxW, boxTop + headerH, pool.strokePaint)

        val midX = gridLeft + gridW * 0.48f
        val row2Bottom = boxTop + headerH + 84f * scale
        canvas.drawLine(midX, boxTop + headerH, midX, row2Bottom, pool.strokePaint)

        pool.textPaint.apply {
            applyCleanTextShadow(this, pal, scale)
            color = pal.mutedText
            textSize = 18f * scale
            typeface = Typeface.DEFAULT
            textAlign = Paint.Align.LEFT
        }

        val leftLabel = if (cfg.showLocation) "测绘点位" else "核验项目"
        val leftValRaw = if (cfg.showLocation) cfg.shortPoi.ifBlank { "实拍点位" } else cfg.customTitle.ifBlank { "现场点位核验" }
        canvas.drawText(leftLabel, gridLeft + 14f * scale, boxTop + headerH + 28f * scale, pool.textPaint)

        pool.textPaint.apply {
            color = pal.primaryText
            textSize = 22.5f * scale
            typeface = TYPEFACE_DEFAULT_BOLD
        }
        canvas.drawText(ellipsizeToWidth(leftValRaw, pool.textPaint, gridW * 0.48f - 22f * scale), gridLeft + 14f * scale, boxTop + headerH + 64f * scale, pool.textPaint)

        pool.textPaint.apply {
            color = pal.mutedText
            textSize = 18f * scale
            typeface = Typeface.DEFAULT
        }
        val rightLabel = if (cfg.showTime) "采样时间" else "定位基准"
        val rightValRaw = if (cfg.showTime) cfg.timestamp else "${cfg.coordSystem} 零偏差对齐"
        canvas.drawText(rightLabel, midX + 14f * scale, boxTop + headerH + 28f * scale, pool.textPaint)

        pool.monoPaint.apply {
            color = pal.primaryText
            textSize = 20f * scale
        }
        canvas.drawText(ellipsizeToWidth(rightValRaw, pool.monoPaint, gridW * 0.52f - 22f * scale), midX + 14f * scale, boxTop + headerH + 64f * scale, pool.monoPaint)

        if (hasFooter) {
            canvas.drawLine(gridLeft, row2Bottom, boxLeft + boxW, row2Bottom, pool.strokePaint)
            pool.textPaint.apply {
                color = if (cfg.antiTamperMode) pal.antiColor else pal.noteColor
                textSize = 19.5f * scale
                typeface = Typeface.DEFAULT
            }
            val footerRaw = buildString {
                if (antiLine.isNotEmpty()) append(antiLine)
                if (envLine.isNotEmpty()) {
                    if (isNotEmpty()) append(" · ")
                    append(envLine)
                }
                if (cfg.showNote && cfg.note.isNotBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append(cfg.note)
                } else if (cfg.showAddress && cfg.address.isNotBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append(cfg.address)
                }
            }
            canvas.drawText(ellipsizeToWidth(footerRaw, pool.textPaint, gridW - 28f * scale), gridLeft + 14f * scale, row2Bottom + 32f * scale, pool.textPaint)
        }
        pool.monoPaint.clearShadowLayer()
        pool.textPaint.clearShadowLayer()
    }

    /**
     * Style 3: 极简胶片底栏
     */
    private fun drawStyle3MinimalistFilmBar(
        canvas: Canvas,
        width: Int,
        height: Int,
        scale: Float,
        isLandscape: Boolean,
        cfg: WatermarkConfig
    ) {
        val pool = paintPool.get()!!
        val pal = resolveThemePalette(cfg)
        val isClean = pal.theme == "clean"
        val barH = (if (isLandscape) 100f else 114f) * scale
        val barTop = height - barH
        val accentColor = pal.accent

        if (!isClean) {
            pool.fillPaint.shader = null
            pool.fillPaint.color = pal.cardBg
            canvas.drawRect(0f, barTop, width.toFloat(), height.toFloat(), pool.fillPaint)

            pool.strokePaint.color = accentColor
            pool.strokePaint.strokeWidth = 2.8f * scale
            canvas.drawLine(0f, barTop, width.toFloat(), barTop, pool.strokePaint)
        }

        val padX = 26f * scale
        pool.textPaint.apply {
            applyCleanTextShadow(this, pal, scale)
            color = pal.primaryText
            textSize = 26.5f * scale
            typeface = TYPEFACE_DEFAULT_BOLD
            textAlign = Paint.Align.LEFT
        }
        val leftPrimary = if (cfg.showLocation && cfg.shortPoi.isNotBlank()) {
            cfg.shortPoi
        } else {
            cfg.customTitle.ifBlank { "极速高德水印" }
        }
        canvas.drawText(ellipsizeToWidth(leftPrimary, pool.textPaint, width * 0.50f), padX, barTop + 42f * scale, pool.textPaint)

        if (cfg.showTime) {
            pool.monoPaint.apply {
                applyCleanTextShadow(this, pal, scale)
                color = pal.secondaryText
                textSize = 20.5f * scale
                textAlign = Paint.Align.RIGHT
                typeface = TYPEFACE_MONO_BOLD
            }
            val weekPart = cfg.dateWeek.substringAfter(" ", "")
            val timeLine = "${cfg.timestamp} $weekPart".trim()
            canvas.drawText(ellipsizeToWidth(timeLine, pool.monoPaint, width * 0.46f), width - padX, barTop + 42f * scale, pool.monoPaint)
        }

        val envLine = buildEnvTelemetryLine(cfg)
        val antiLine = buildAntiTamperLine(cfg)
        val rightBadgeRaw = when {
            antiLine.isNotEmpty() -> antiLine
            cfg.showNote && cfg.note.isNotBlank() -> "备注：${cfg.note}"
            cfg.showAddress && cfg.address.isNotBlank() -> cfg.address
            envLine.isNotEmpty() -> envLine
            else -> ""
        }
        val maxCoordW = if (rightBadgeRaw.isNotEmpty()) (width * 0.64f) else (width - padX * 2f)

        if (cfg.showCoords) {
            pool.monoPaint.apply {
                applyCleanTextShadow(this, pal, scale)
                color = accentColor
                textSize = (if (cfg.useDms) 20.5f else 22.5f) * scale
                textAlign = Paint.Align.LEFT
                typeface = TYPEFACE_MONO_BOLD
            }
            val coordClipped = ellipsizeToWidth(buildCoordString(cfg), pool.monoPaint, maxCoordW)
            canvas.drawText(coordClipped, padX, barTop + 86f * scale, pool.monoPaint)
        }

        if (rightBadgeRaw.isNotEmpty()) {
            pool.textPaint.apply {
                applyCleanTextShadow(this, pal, scale)
                color = if (antiLine.isNotEmpty()) pal.antiColor else pal.noteColor
                textSize = 19.5f * scale
                typeface = Typeface.DEFAULT
                textAlign = Paint.Align.RIGHT
            }
            canvas.drawText(ellipsizeToWidth(rightBadgeRaw, pool.textPaint, width * 0.34f), width - padX, barTop + 86f * scale, pool.textPaint)
        }
        pool.monoPaint.clearShadowLayer()
        pool.textPaint.clearShadowLayer()
    }

    /**
     * Style 4: 外业标准台账（实色表头 + 严格十字表格线 + 表头列底纹）
     */
    private fun drawStyle4LedgerTable(
        canvas: Canvas,
        width: Int,
        height: Int,
        scale: Float,
        isLandscape: Boolean,
        cfg: WatermarkConfig
    ) {
        val pool = paintPool.get()!!
        val pal = resolveThemePalette(cfg)
        val accentColor = pal.accent
        val isClean = pal.theme == "clean"
        val margin = 26f * scale

        val rows = mutableListOf<Pair<String, String>>()
        if (cfg.showTime) rows.add("记录时间" to "${cfg.timestamp} ${cfg.dateWeek.substringAfter(" ", "")}".trim())
        if (cfg.showLocation) {
            val locVal = if (cfg.showAddress && cfg.address.isNotBlank()) "${cfg.shortPoi} · ${cfg.address}" else cfg.shortPoi
            rows.add("实拍点位" to locVal)
        } else if (cfg.showAddress && cfg.address.isNotBlank()) {
            rows.add("实拍点位" to cfg.address)
        }
        if (cfg.showCoords) rows.add("经纬坐标" to buildCoordString(cfg))
        val envLine = buildEnvTelemetryLine(cfg)
        if (envLine.isNotEmpty()) rows.add("高程方位" to envLine)
        if (cfg.showNote && cfg.note.isNotBlank()) rows.add("现场备注" to cfg.note)
        if (cfg.antiTamperMode) {
            val antiVal = if (cfg.hasValidCoords()) {
                "SHA256:${cfg.ensureAntiTamperSignature().take(16)} (${if (cfg.ntpSynced) "NTP" else "已锁"})"
            } else "待定位锁定"
            rows.add("防伪签名" to antiVal)
        }
        if (rows.isEmpty()) rows.add("核验状态" to "高德${cfg.coordSystem}已对齐")

        val headerH = 46f * scale
        val rowH = 39f * scale
        val hasQr = cfg.showQrCode && cfg.hasValidCoords()
        val qrSpace = if (hasQr) 178f * scale else 0f
        val maxAllowedW = if (isLandscape) (width * 0.58f) else (width - margin * 2 - qrSpace)
        val boxW = (720f * scale).coerceAtMost(maxAllowedW.coerceAtLeast(380f * scale))
        val boxH = headerH + rows.size * rowH
        val boxLeft = if (cfg.bottomRight) (width - boxW - margin) else margin
        val boxTop = height - boxH - margin
        val colSplitX = boxLeft + 134f * scale
        val radius = 6f * scale

        if (!isClean) {
            val clipPath = Path().apply {
                addRoundRect(boxLeft, boxTop, boxLeft + boxW, boxTop + boxH, radius, radius, Path.Direction.CW)
            }
            val saved = canvas.save()
            canvas.clipPath(clipPath)
            pool.fillPaint.shader = null
            pool.fillPaint.color = pal.cardBg
            canvas.drawRect(boxLeft, boxTop, boxLeft + boxW, boxTop + boxH, pool.fillPaint)
            // 实色表头 + 左侧列底纹
            pool.fillPaint.color = accentColor
            canvas.drawRect(boxLeft, boxTop, boxLeft + boxW, boxTop + headerH, pool.fillPaint)
            pool.fillPaint.color = pal.headerFill
            canvas.drawRect(boxLeft, boxTop + headerH, colSplitX, boxTop + boxH, pool.fillPaint)
            canvas.restoreToCount(saved)

            pool.strokePaint.color = pal.borderColor
            pool.strokePaint.strokeWidth = 2.0f * scale
            pool.rectF.set(boxLeft, boxTop, boxLeft + boxW, boxTop + boxH)
            canvas.drawRoundRect(pool.rectF, radius, radius, pool.strokePaint)
        } else {
            pool.fillPaint.color = pal.headerFill
            canvas.drawRect(boxLeft, boxTop, boxLeft + boxW, boxTop + headerH, pool.fillPaint)
        }

        // 表头文字（实色条上用高对比 onAccentText）
        val headerInk = if (isClean) pal.primaryText else pal.onAccentText
        val rightTag = "[${if (cfg.antiTamperMode) "防伪台账" else cfg.coordSystem}]"
        pool.monoPaint.apply {
            if (isClean) applyCleanTextShadow(this, pal, scale) else clearShadowLayer()
            color = headerInk
            textSize = 18.5f * scale
            typeface = TYPEFACE_MONO_BOLD
            textAlign = Paint.Align.RIGHT
        }
        val tagW = pool.monoPaint.measureText(rightTag) + 16f * scale
        canvas.drawText(rightTag, boxLeft + boxW - 14f * scale, boxTop + 30.5f * scale, pool.monoPaint)

        pool.textPaint.apply {
            if (isClean) applyCleanTextShadow(this, pal, scale) else clearShadowLayer()
            color = headerInk
            textSize = 23f * scale
            typeface = TYPEFACE_DEFAULT_BOLD
            textAlign = Paint.Align.LEFT
        }
        canvas.drawText(
            ellipsizeToWidth(cfg.customTitle.ifBlank { "外业定点巡检台账" }, pool.textPaint, boxW - tagW - 28f * scale),
            boxLeft + 14f * scale,
            boxTop + 31f * scale,
            pool.textPaint
        )

        pool.strokePaint.color = pal.dividerColor
        pool.strokePaint.strokeWidth = 1.3f * scale
        canvas.drawLine(boxLeft, boxTop + headerH, boxLeft + boxW, boxTop + headerH, pool.strokePaint)
        canvas.drawLine(colSplitX, boxTop + headerH, colSplitX, boxTop + boxH, pool.strokePaint)

        pool.monoPaint.textAlign = Paint.Align.LEFT
        val maxValW = (boxLeft + boxW) - colSplitX - 22f * scale
        rows.forEachIndexed { i, (k, v) ->
            val topY = boxTop + headerH + i * rowH
            if (i > 0) {
                canvas.drawLine(boxLeft, topY, boxLeft + boxW, topY, pool.strokePaint)
            }
            val baselineY = topY + 26.5f * scale
            pool.textPaint.apply {
                applyCleanTextShadow(this, pal, scale)
                color = accentColor
                textSize = 19f * scale
                typeface = TYPEFACE_DEFAULT_BOLD
            }
            canvas.drawText(k, boxLeft + 14f * scale, baselineY, pool.textPaint)

            pool.monoPaint.apply {
                applyCleanTextShadow(this, pal, scale)
                textSize = (if (cfg.useDms) 19.5f else 21f) * scale
                typeface = TYPEFACE_MONO_BOLD
                color = when (k) {
                    "经纬坐标" -> accentColor
                    "现场备注" -> pal.noteColor
                    "高程方位" -> pal.envColor
                    "防伪签名" -> pal.antiColor
                    else -> pal.primaryText
                }
            }
            canvas.drawText(ellipsizeToWidth(v, pool.monoPaint, maxValW), colSplitX + 12f * scale, baselineY, pool.monoPaint)
        }
        pool.monoPaint.clearShadowLayer()
        pool.textPaint.clearShadowLayer()
    }

    /**
     * Style 5: 工地考勤打卡 (Synced with Mini Program v2.5.1)
     */
    private fun drawStyle5CheckInBadge(
        canvas: Canvas,
        width: Int,
        height: Int,
        scale: Float,
        isLandscape: Boolean,
        cfg: WatermarkConfig
    ) {
        val pool = paintPool.get()!!
        val pal = resolveThemePalette(cfg)
        val isClean = pal.theme == "clean"
        val margin = 26f * scale
        val hasQr = cfg.showQrCode && cfg.hasValidCoords()
        val qrSpace = if (hasQr) 178f * scale else 0f
        val maxAllowedW = if (isLandscape) (width * 0.56f) else (width - margin * 2 - qrSpace)
        val boxW = maxAllowedW.coerceIn(420f * scale, 820f * scale)
        val padX = 22f * scale
        val padY = 18f * scale
        val topBarH = 66f * scale
        val lineGap = 34f * scale

        val rows = mutableListOf<Triple<String, String, Int>>()
        if (cfg.showLocation) rows.add(Triple("地点", cfg.shortPoi.ifBlank { "实拍点位" }, pal.primaryText))
        if (cfg.showCoords) rows.add(Triple("坐标", buildCoordString(cfg), pal.accent))
        if (cfg.showAddress && cfg.address.isNotBlank()) rows.add(Triple("地址", cfg.address, pal.secondaryText))
        val envLine = buildEnvTelemetryLine(cfg)
        if (envLine.isNotEmpty()) rows.add(Triple("环境", envLine, pal.envColor))
        if (cfg.showNote && cfg.note.isNotBlank()) rows.add(Triple("备注", cfg.note, pal.noteColor))
        val antiLine = buildAntiTamperLine(cfg)
        if (antiLine.isNotEmpty()) rows.add(Triple("防伪", antiLine, pal.antiColor))
        if (rows.isEmpty()) rows.add(Triple("状态", cfg.customTitle.ifBlank { "现场考勤打卡" }, pal.primaryText))

        val boxH = padY * 2 + topBarH + rows.size * lineGap
        val boxLeft = if (cfg.bottomRight) (width - boxW - margin) else margin
        val boxTop = height - boxH - margin

        if (!isClean) {
            pool.fillPaint.shader = null
            pool.fillPaint.color = pal.cardBg
            pool.rectF.set(boxLeft, boxTop, boxLeft + boxW, boxTop + boxH)
            canvas.drawRoundRect(pool.rectF, 18f * scale, 18f * scale, pool.fillPaint)
            pool.strokePaint.color = pal.borderColor
            pool.strokePaint.strokeWidth = 1.8f * scale
            canvas.drawRoundRect(pool.rectF, 18f * scale, 18f * scale, pool.strokePaint)
        }

        val badgeW = 74f * scale
        val badgeH = 38f * scale
        pool.fillPaint.color = pal.accent
        pool.rectF.set(boxLeft + padX, boxTop + padY + 4f * scale, boxLeft + padX + badgeW, boxTop + padY + 4f * scale + badgeH)
        canvas.drawRoundRect(pool.rectF, 10f * scale, 10f * scale, pool.fillPaint)
        pool.textPaint.apply {
            clearShadowLayer()
            color = pal.onAccentText
            textSize = 21f * scale
            typeface = TYPEFACE_DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("打卡", pool.rectF.centerX(), boxTop + padY + 31f * scale, pool.textPaint)

        var clockX = boxLeft + padX + badgeW + 14f * scale
        pool.monoPaint.apply {
            applyCleanTextShadow(this, pal, scale)
            textAlign = Paint.Align.LEFT
        }
        if (cfg.showTime) {
            pool.monoPaint.color = pal.primaryText
            pool.monoPaint.textSize = 44f * scale
            canvas.drawText(cfg.timeHm, clockX, boxTop + padY + 41f * scale, pool.monoPaint)
            clockX += pool.monoPaint.measureText(cfg.timeHm) + 14f * scale
        }

        val remW = (boxLeft + boxW - padX - clockX).coerceAtLeast(80f * scale)
        pool.textPaint.apply {
            applyCleanTextShadow(this, pal, scale)
            textAlign = Paint.Align.LEFT
            typeface = TYPEFACE_DEFAULT_BOLD
        }
        if (cfg.showTime) {
            pool.textPaint.color = pal.secondaryText
            pool.textPaint.textSize = 19.5f * scale
            canvas.drawText(ellipsizeToWidth(cfg.dateWeek, pool.textPaint, remW), clockX, boxTop + padY + 20f * scale, pool.textPaint)
        }
        pool.textPaint.color = pal.accent
        pool.textPaint.textSize = 18.5f * scale
        canvas.drawText(ellipsizeToWidth(cfg.customTitle.ifBlank { "现场考勤打卡" }, pool.textPaint, remW), clockX, boxTop + padY + 44f * scale, pool.textPaint)

        pool.strokePaint.color = pal.dividerColor
        pool.strokePaint.strokeWidth = 1.2f * scale
        canvas.drawLine(boxLeft + padX, boxTop + padY + topBarH - 8f * scale, boxLeft + boxW - padX, boxTop + padY + topBarH - 8f * scale, pool.strokePaint)

        pool.monoPaint.textSize = (if (cfg.useDms) 19.5f else 21f) * scale
        val maxContentW = (boxW - padX * 2).coerceAtLeast(120f * scale)
        rows.forEachIndexed { idx, (label, value, col) ->
            val y = boxTop + padY + topBarH + (idx + 0.78f) * lineGap
            val prefix = "$label："
            pool.monoPaint.color = pal.mutedText
            canvas.drawText(prefix, boxLeft + padX, y, pool.monoPaint)
            val pw = pool.monoPaint.measureText(prefix)
            pool.monoPaint.color = col
            canvas.drawText(ellipsizeToWidth(value, pool.monoPaint, maxContentW - pw), boxLeft + padX + pw, y, pool.monoPaint)
        }
        pool.monoPaint.clearShadowLayer()
        pool.textPaint.clearShadowLayer()
    }

    /**
     * Style 6: 执法取证双栏印章审计卡 (Synced with Mini Program v2.5.1)
     */
    private fun drawStyle6EvidenceAudit(
        canvas: Canvas,
        width: Int,
        height: Int,
        scale: Float,
        isLandscape: Boolean,
        cfg: WatermarkConfig
    ) {
        val pool = paintPool.get()!!
        val pal = resolveThemePalette(cfg)
        val isClean = pal.theme == "clean"
        val sealColor = if (cfg.antiTamperMode) pal.antiColor else pal.accent
        val margin = 26f * scale
        val hasQr = cfg.showQrCode && cfg.hasValidCoords()
        val qrSpace = if (hasQr) 178f * scale else 0f
        val maxAllowedW = if (isLandscape) (width * 0.56f) else (width - margin * 2 - qrSpace)
        val boxW = maxAllowedW.coerceIn(440f * scale, 840f * scale)
        val padX = 16f * scale
        val headerH = 46f * scale
        val auditH = 38f * scale
        val lineGap = 31f * scale
        val leftColW = min(boxW * 0.34f, 236f * scale)

        val rightRows = mutableListOf<Triple<String, String, Int>>()
        if (cfg.showLocation) rightRows.add(Triple("地点", cfg.shortPoi.ifBlank { "实拍点位" }, pal.primaryText))
        if (cfg.showCoords) rightRows.add(Triple("经纬", buildCoordString(cfg), pal.accent))
        if (cfg.showAddress && cfg.address.isNotBlank()) rightRows.add(Triple("详址", cfg.address, pal.secondaryText))
        val envLine = buildEnvTelemetryLine(cfg)
        if (envLine.isNotEmpty()) rightRows.add(Triple("传感", envLine, pal.envColor))
        if (cfg.showNote && cfg.note.isNotBlank()) rightRows.add(Triple("事项", cfg.note, pal.noteColor))
        if (rightRows.isEmpty()) rightRows.add(Triple("核验", cfg.shortPoi.ifBlank { cfg.coordSystem }, pal.primaryText))

        val colsH = max(122f * scale, 22f * scale + rightRows.size * lineGap)
        val boxH = headerH + colsH + auditH
        val boxLeft = if (cfg.bottomRight) (width - boxW - margin) else margin
        val boxTop = height - boxH - margin
        val colSplitX = boxLeft + leftColW
        val radius = 10f * scale

        if (!isClean) {
            val clipPath = Path().apply {
                addRoundRect(boxLeft, boxTop, boxLeft + boxW, boxTop + boxH, radius, radius, Path.Direction.CW)
            }
            val saved = canvas.save()
            canvas.clipPath(clipPath)
            pool.fillPaint.shader = null
            pool.fillPaint.color = pal.cardBg
            canvas.drawRect(boxLeft, boxTop, boxLeft + boxW, boxTop + boxH, pool.fillPaint)
            pool.fillPaint.color = pal.headerFill
            canvas.drawRect(boxLeft, boxTop, boxLeft + boxW, boxTop + headerH, pool.fillPaint)
            canvas.drawRect(boxLeft, boxTop + boxH - auditH, boxLeft + boxW, boxTop + boxH, pool.fillPaint)
            canvas.restoreToCount(saved)

            // 外双框线
            pool.strokePaint.color = sealColor
            pool.strokePaint.strokeWidth = 2.2f * scale
            pool.rectF.set(boxLeft, boxTop, boxLeft + boxW, boxTop + boxH)
            canvas.drawRoundRect(pool.rectF, radius, radius, pool.strokePaint)

            pool.strokePaint.color = pal.dividerColor
            pool.strokePaint.strokeWidth = 1.0f * scale
            pool.rectF.set(boxLeft + 4f * scale, boxTop + 4f * scale, boxLeft + boxW - 4f * scale, boxTop + boxH - 4f * scale)
            canvas.drawRoundRect(pool.rectF, 7f * scale, 7f * scale, pool.strokePaint)
        } else {
            pool.fillPaint.color = pal.headerFill
            canvas.drawRect(boxLeft, boxTop, boxLeft + boxW, boxTop + headerH, pool.fillPaint)
            canvas.drawRect(boxLeft, boxTop + boxH - auditH, boxLeft + boxW, boxTop + boxH, pool.fillPaint)
        }

        // 顶部警示圆点 + 标题 + [坐标系]
        pool.fillPaint.color = sealColor
        canvas.drawCircle(boxLeft + padX + 5f * scale, boxTop + headerH / 2f, 5f * scale, pool.fillPaint)

        val rightCode = "[${cfg.coordSystem}]"
        pool.monoPaint.apply {
            applyCleanTextShadow(this, pal, scale)
            color = sealColor
            textSize = 18f * scale
            typeface = TYPEFACE_MONO_BOLD
            textAlign = Paint.Align.RIGHT
        }
        val codeW = pool.monoPaint.measureText(rightCode) + 16f * scale
        canvas.drawText(rightCode, boxLeft + boxW - padX, boxTop + headerH * 0.65f, pool.monoPaint)

        pool.textPaint.apply {
            applyCleanTextShadow(this, pal, scale)
            color = pal.primaryText
            textSize = 22f * scale
            typeface = TYPEFACE_DEFAULT_BOLD
            textAlign = Paint.Align.LEFT
        }
        canvas.drawText(
            ellipsizeToWidth(cfg.customTitle.ifBlank { "现场执法取证" }, pool.textPaint, boxW - padX * 2 - codeW - 18f * scale),
            boxLeft + padX + 16f * scale,
            boxTop + headerH * 0.67f,
            pool.textPaint
        )

        // 中部十字分隔线
        pool.strokePaint.color = pal.dividerColor
        pool.strokePaint.strokeWidth = 1.1f * scale
        canvas.drawLine(boxLeft, boxTop + headerH, boxLeft + boxW, boxTop + headerH, pool.strokePaint)
        canvas.drawLine(colSplitX, boxTop + headerH, colSplitX, boxTop + headerH + colsH, pool.strokePaint)
        canvas.drawLine(boxLeft, boxTop + headerH + colsH, boxLeft + boxW, boxTop + headerH + colsH, pool.strokePaint)

        // 左栏：大时钟 + 日期 + 双框印章
        val leftCenterX = boxLeft + leftColW / 2f
        if (cfg.showTime) {
            pool.monoPaint.apply {
                applyCleanTextShadow(this, pal, scale)
                color = pal.primaryText
                textSize = 38f * scale
                typeface = TYPEFACE_MONO_BOLD
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(cfg.timeHm, leftCenterX, boxTop + headerH + 42f * scale, pool.monoPaint)

            val dateStr = cfg.timestamp.substringBefore(" ", "")
            val weekStr = cfg.dateWeek.substringAfter(" ", "")
            pool.textPaint.apply {
                applyCleanTextShadow(this, pal, scale)
                color = pal.secondaryText
                textSize = 16f * scale
                typeface = TYPEFACE_DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText("$dateStr $weekStr".trim(), leftCenterX, boxTop + headerH + 64f * scale, pool.textPaint)
        }

        val stampW = min(leftColW - 22f * scale, 138f * scale)
        val stampH = 32f * scale
        val stampX = leftCenterX - stampW / 2f
        val stampY = boxTop + headerH + colsH - stampH - 14f * scale
        pool.strokePaint.color = sealColor
        pool.strokePaint.strokeWidth = 1.6f * scale
        pool.rectF.set(stampX, stampY, stampX + stampW, stampY + stampH)
        canvas.drawRoundRect(pool.rectF, 4f * scale, 4f * scale, pool.strokePaint)
        pool.strokePaint.strokeWidth = 0.8f * scale
        pool.rectF.set(stampX + 3f * scale, stampY + 3f * scale, stampX + stampW - 3f * scale, stampY + stampH - 3f * scale)
        canvas.drawRoundRect(pool.rectF, 3f * scale, 3f * scale, pool.strokePaint)
        pool.textPaint.apply {
            applyCleanTextShadow(this, pal, scale)
            color = sealColor
            textSize = 16.5f * scale
            typeface = TYPEFACE_DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(if (cfg.antiTamperMode) "防伪已锁" else "现场取证", leftCenterX, stampY + 21.5f * scale, pool.textPaint)

        // 右栏：取证字段行
        val rightStartX = colSplitX + 14f * scale
        val maxRightW = (boxLeft + boxW - rightStartX - padX).coerceAtLeast(100f * scale)
        pool.monoPaint.apply {
            applyCleanTextShadow(this, pal, scale)
            textAlign = Paint.Align.LEFT
            textSize = (if (cfg.useDms) 18.5f else 20f) * scale
            typeface = TYPEFACE_MONO_BOLD
        }
        rightRows.forEachIndexed { idx, (label, value, col) ->
            val y = boxTop + headerH + 12f * scale + (idx + 0.72f) * lineGap
            val prefix = "$label："
            pool.monoPaint.color = pal.mutedText
            canvas.drawText(prefix, rightStartX, y, pool.monoPaint)
            val pw = pool.monoPaint.measureText(prefix)
            pool.monoPaint.color = col
            canvas.drawText(ellipsizeToWidth(value, pool.monoPaint, maxRightW - pw), rightStartX + pw, y, pool.monoPaint)
        }

        // 底部审计指纹条
        val antiLine = buildAntiTamperLine(cfg)
        val auditText = if (antiLine.isNotEmpty()) antiLine else "高德标准存证 · ${cfg.timestamp}"
        pool.monoPaint.apply {
            applyCleanTextShadow(this, pal, scale)
            color = if (antiLine.isNotEmpty()) pal.antiColor else pal.secondaryText
            textSize = 17.5f * scale
            textAlign = Paint.Align.LEFT
        }
        canvas.drawText(
            ellipsizeToWidth(auditText, pool.monoPaint, boxW - padX * 2),
            boxLeft + padX,
            boxTop + boxH - 12f * scale,
            pool.monoPaint
        )
        pool.monoPaint.clearShadowLayer()
        pool.textPaint.clearShadowLayer()
    }

    /**
     * Style 7: 极简角落日志角标 (Synced with Mini Program v2.5.1)
     */
    private fun drawStyle7MinimalCorner(
        canvas: Canvas,
        width: Int,
        height: Int,
        scale: Float,
        isLandscape: Boolean,
        cfg: WatermarkConfig
    ) {
        val pool = paintPool.get()!!
        val pal = resolveThemePalette(cfg)
        val isClean = pal.theme == "clean"
        val margin = 26f * scale
        val hasQr = cfg.showQrCode && cfg.hasValidCoords()
        val qrSpace = if (hasQr) 178f * scale else 0f
        val maxAllowedW = if (isLandscape) (width * 0.54f) else (width - margin * 2 - qrSpace)
        val capW = maxAllowedW.coerceAtMost(760f * scale)
        val padX = 18f * scale
        val padY = 14f * scale
        val barGap = 14f * scale

        data class CornerLine(val txt: String, val col: Int, val sz: Float, val mono: Boolean, val bold: Boolean, val step: Float)
        val lines = mutableListOf<CornerLine>()
        if (cfg.showLocation) lines.add(CornerLine(cfg.shortPoi.ifBlank { "实拍点位" }, pal.primaryText, 27f * scale, false, true, 36f * scale))
        if (cfg.showTime) lines.add(CornerLine("${cfg.timestamp} ${cfg.dateWeek.substringAfter(" ", "")}".trim(), pal.secondaryText, 20f * scale, true, true, 30f * scale))
        if (cfg.showCoords) lines.add(CornerLine(buildCoordString(cfg), pal.accent, (if (cfg.useDms) 19f else 21f) * scale, true, true, 30f * scale))
        if (cfg.showAddress && cfg.address.isNotBlank()) lines.add(CornerLine(cfg.address, pal.secondaryText, 19.5f * scale, false, false, 28f * scale))
        if (cfg.showNote && cfg.note.isNotBlank()) lines.add(CornerLine(cfg.note, pal.noteColor, 20f * scale, false, true, 28f * scale))
        val antiLine = buildAntiTamperLine(cfg)
        if (antiLine.isNotEmpty()) lines.add(CornerLine(antiLine, pal.antiColor, 19f * scale, true, true, 28f * scale))
        if (lines.isEmpty()) lines.add(CornerLine(cfg.shortPoi.ifBlank { "实拍点位" }, pal.primaryText, 26f * scale, false, true, 34f * scale))

        var maxLineMeas = 160f * scale
        lines.forEach { l ->
            val p = if (l.mono) pool.monoPaint else pool.textPaint
            p.textSize = l.sz
            p.typeface = if (l.mono) TYPEFACE_MONO_BOLD else if (l.bold) TYPEFACE_DEFAULT_BOLD else Typeface.DEFAULT
            maxLineMeas = max(maxLineMeas, p.measureText(l.txt))
        }
        val boxW = min(capW, maxLineMeas + padX * 2 + barGap + 8f * scale)
        val boxH = padY * 2 + lines.sumOf { it.step.toDouble() }.toFloat()
        val boxLeft = if (cfg.bottomRight) (width - boxW - margin) else margin
        val boxTop = height - boxH - margin

        if (!isClean) {
            pool.fillPaint.shader = null
            pool.fillPaint.color = pal.cardBg
            pool.rectF.set(boxLeft, boxTop, boxLeft + boxW, boxTop + boxH)
            canvas.drawRoundRect(pool.rectF, 12f * scale, 12f * scale, pool.fillPaint)
        }
        pool.fillPaint.color = pal.accent
        pool.rectF.set(boxLeft + padX, boxTop + padY, boxLeft + padX + 6f * scale, boxTop + boxH - padY)
        canvas.drawRoundRect(pool.rectF, 3f * scale, 3f * scale, pool.fillPaint)

        var curY = boxTop + padY
        val textX = boxLeft + padX + barGap
        val availW = (boxLeft + boxW - padX - textX).coerceAtLeast(80f * scale)
        lines.forEach { l ->
            curY += l.step * 0.78f
            val p = if (l.mono) pool.monoPaint else pool.textPaint
            applyCleanTextShadow(p, pal, scale)
            p.color = l.col
            p.textSize = l.sz
            p.textAlign = Paint.Align.LEFT
            p.typeface = if (l.mono) TYPEFACE_MONO_BOLD else if (l.bold) TYPEFACE_DEFAULT_BOLD else Typeface.DEFAULT
            canvas.drawText(ellipsizeToWidth(l.txt, p, availW), textX, curY, p)
            curY += l.step * 0.22f
        }
        pool.monoPaint.clearShadowLayer()
        pool.textPaint.clearShadowLayer()
    }

    /**
     * Render up to 9 photos into an airy light field collage report image (synced with Mini Program v2.5.1).
     */
    fun renderCollageReportBitmap(entries: List<PhotoEntry>): Bitmap {
        val list = entries.take(9)
        val w = 1080
        val headerH = 148
        val cardH = 264
        val gap = 22
        val padX = 36
        val footerH = 74
        val h = headerH + max(1, list.size) * (cardH + gap) + footerH

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val txt = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = RectF()

        fill.color = Color.rgb(245, 246, 248)
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), fill)

        fill.color = Color.WHITE
        canvas.drawRect(0f, 0f, w.toFloat(), headerH.toFloat(), fill)

        fill.color = Color.rgb(37, 99, 235)
        rect.set(padX.toFloat(), 44f, (padX + 26).toFloat(), 70f)
        canvas.drawOval(rect, fill)

        txt.apply {
            color = Color.rgb(17, 24, 39)
            textSize = 40f
            typeface = TYPEFACE_DEFAULT_BOLD
            textAlign = Paint.Align.LEFT
        }
        canvas.drawText("外业图文汇总汇报", (padX + 44).toFloat(), 72f, txt)

        txt.apply {
            color = Color.rgb(107, 114, 128)
            textSize = 24f
            typeface = Typeface.DEFAULT
        }
        canvas.drawText("共 ${list.size} 处实拍点位 · 极速高德水印相机 v2.5.1", (padX + 44).toFloat(), 114f, txt)

        list.forEachIndexed { idx, entry ->
            val topY = headerH + 16 + idx * (cardH + gap)
            val c = entry.config
            fill.color = Color.WHITE
            rect.set(padX.toFloat(), topY.toFloat(), (w - padX).toFloat(), (topY + cardH).toFloat())
            canvas.drawRoundRect(rect, 22f, 22f, fill)

            stroke.color = Color.rgb(229, 231, 235)
            stroke.strokeWidth = 2f
            canvas.drawRoundRect(rect, 22f, 22f, stroke)

            val thumbX = padX + 20f
            val thumbY = topY + 20f
            val thumbSz = 224f
            fill.color = Color.rgb(229, 231, 235)
            rect.set(thumbX, thumbY, thumbX + thumbSz, thumbY + thumbSz)
            canvas.drawRoundRect(rect, 16f, 16f, fill)

            val bmp = BitmapCacheManager.loadThumbnail(entry.watermarkedFile, 240, 240)
            if (bmp != null && !bmp.isRecycled) {
                canvas.save()
                val clipPath = Path().apply { addRoundRect(rect, 16f, 16f, Path.Direction.CW) }
                canvas.clipPath(clipPath)
                val sc = max(thumbSz / bmp.width, thumbSz / bmp.height)
                val dw = bmp.width * sc
                val dh = bmp.height * sc
                val dst = RectF(thumbX + (thumbSz - dw) / 2f, thumbY + (thumbSz - dh) / 2f, thumbX + (thumbSz + dw) / 2f, thumbY + (thumbSz + dh) / 2f)
                canvas.drawBitmap(bmp, null, dst, null)
                canvas.restore()
            }

            val infoX = thumbX + thumbSz + 24f
            val infoW = w - padX - infoX - 20f

            fill.color = Color.rgb(239, 246, 255)
            rect.set(infoX, thumbY + 4f, infoX + 62f, thumbY + 38f)
            canvas.drawRoundRect(rect, 17f, 17f, fill)
            txt.apply {
                color = Color.rgb(37, 99, 235)
                textSize = 20f
                typeface = TYPEFACE_DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText("#${idx + 1}", infoX + 31f, thumbY + 28f, txt)

            txt.apply {
                textAlign = Paint.Align.LEFT
                color = Color.rgb(17, 24, 39)
                textSize = 28f
            }
            canvas.drawText(ellipsizeToWidth(c.shortPoi.ifBlank { "实拍点位" }, txt, infoW - 76f), infoX + 74f, thumbY + 30f, txt)

            txt.apply {
                color = Color.rgb(75, 85, 99)
                textSize = 21f
                typeface = TYPEFACE_MONO_BOLD
            }
            canvas.drawText("时间：${c.timestamp.ifBlank { "-" }}", infoX, thumbY + 76f, txt)
            txt.color = Color.rgb(2, 132, 199)
            canvas.drawText(String.format(Locale.US, "GCJ-02：%.6f°N, %.6f°E", c.gcjLat, c.gcjLon), infoX, thumbY + 114f, txt)
            txt.color = Color.rgb(55, 65, 81)
            txt.textSize = 20f
            canvas.drawText(String.format(Locale.US, "WGS-84：%.6f°N, %.6f°E", c.wgsLat, c.wgsLon), infoX, thumbY + 148f, txt)
            if (c.address.isNotBlank()) {
                txt.color = Color.rgb(107, 114, 128)
                txt.typeface = Typeface.DEFAULT
                canvas.drawText(ellipsizeToWidth("地址：${c.address}", txt, infoW), infoX, thumbY + 184f, txt)
            }
            if (c.note.isNotBlank()) {
                txt.color = Color.rgb(180, 83, 9)
                txt.typeface = TYPEFACE_DEFAULT_BOLD
                canvas.drawText(ellipsizeToWidth("备注：${c.note}", txt, infoW), infoX, thumbY + 216f, txt)
            }
        }

        txt.apply {
            color = Color.rgb(156, 163, 175)
            textSize = 20f
            typeface = Typeface.DEFAULT
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("由 极速高德水印相机 v2.5.1 生成 · 零偏差三坐标系图文台账", w / 2f, h - 26f, txt)
        return out
    }

    fun exportCollageReportToGallery(context: Context, entries: List<PhotoEntry>): String {
        if (entries.isEmpty()) return ""
        val bmp = renderCollageReportBitmap(entries)
        val tmpFile = File(context.cacheDir, "collage_report_${System.currentTimeMillis()}.jpg")
        return try {
            FileOutputStream(tmpFile).use { fos ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 92, fos)
            }
            exportOrUpdateSystemCameraGallery(context, tmpFile, entries.first().config, suffix = "REPORT", existingUriOverride = "")
        } catch (_: Exception) {
            ""
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
            if (tmpFile.exists()) tmpFile.delete()
        }
    }

    /**
     * Decode EXIF TAG_USER_COMMENT supporting both v9 UTF-8 Base64 and legacy plain JSON.
     */
    fun decodeUserCommentJson(comment: String?): WatermarkConfig? {
        if (comment.isNullOrBlank()) return null
        val trimmed = comment.trim()
        return try {
            val jsonStr = when {
                trimmed.startsWith(EXIF_COMMENT_B64_PREFIX) -> {
                    val b64 = trimmed.removePrefix(EXIF_COMMENT_B64_PREFIX)
                    String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
                }
                trimmed.startsWith("{") -> trimmed
                else -> return null
            }
            WatermarkConfig.fromJson(jsonStr)
        } catch (_: Exception) {
            null
        }
    }

    fun saveJpegWithDualTrackExif(bitmap: Bitmap, targetFile: File, cfg: WatermarkConfig) {
        if (cfg.antiTamperMode && cfg.hasValidCoords()) {
            cfg.ensureAntiTamperSignature()
        }
        FileOutputStream(targetFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 95, fos)
        }
        try {
            val exif = ExifInterface(targetFile.absolutePath)
            if (cfg.hasValidCoords()) {
                exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, if (cfg.wgsLat >= 0) "N" else "S")
                exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, if (cfg.wgsLon >= 0) "E" else "W")
                exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE, decimalToExifDms(cfg.wgsLat))
                exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE, decimalToExifDms(cfg.wgsLon))
                val altCm = (abs(cfg.altitudeMeters) * 100.0).roundToLong().coerceAtLeast(0L)
                exif.setAttribute(ExifInterface.TAG_GPS_ALTITUDE, "$altCm/100")
                exif.setAttribute(ExifInterface.TAG_GPS_ALTITUDE_REF, if (cfg.altitudeMeters >= 0.0) "0" else "1")
                val dirCentis = (((cfg.azimuthDeg % 360) + 360) % 360) * 100
                exif.setAttribute(ExifInterface.TAG_GPS_IMG_DIRECTION, "$dirCentis/100")
                exif.setAttribute(ExifInterface.TAG_GPS_IMG_DIRECTION_REF, "T")
            }
            val exifFormattedDate = if (cfg.timestamp.length >= 10) {
                cfg.timestamp.substring(0, 10).replace('-', ':') + cfg.timestamp.substring(10)
            } else {
                cfg.timestamp
            }
            if (exifFormattedDate.isNotBlank()) {
                exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, exifFormattedDate)
                exif.setAttribute(ExifInterface.TAG_DATETIME, exifFormattedDate)
            }
            val encodedJson = EXIF_COMMENT_B64_PREFIX + Base64.encodeToString(
                cfg.toJson().toByteArray(Charsets.UTF_8),
                Base64.NO_WRAP
            )
            exif.setAttribute(ExifInterface.TAG_USER_COMMENT, encodedJson)
            if (cfg.antiTamperMode && cfg.antiTamperHash.isNotBlank()) {
                exif.setAttribute(
                    ExifInterface.TAG_IMAGE_DESCRIPTION,
                    "AMAP_WM_V9_SHA256:${cfg.antiTamperHash}|IMG:${cfg.imageHash}|GCJ02:${cfg.gcjLat},${cfg.gcjLon}|TS:${cfg.timestamp}"
                )
            }
            exif.saveAttributes()
        } catch (_: Exception) {}
    }

    fun exportOrUpdateSystemCameraGallery(
        context: Context,
        wmFile: File,
        cfg: WatermarkConfig,
        suffix: String = "WM",
        existingUriOverride: String? = null
    ): String {
        val resolver = context.contentResolver
        val existingStr = existingUriOverride ?: cfg.mediaStoreUri
        if (existingStr.isNotBlank()) {
            try {
                val existingUri = Uri.parse(existingStr)
                val outStream = try {
                    resolver.openOutputStream(existingUri, "wt")
                } catch (_: Exception) {
                    resolver.openOutputStream(existingUri)
                }
                outStream?.use { out ->
                    wmFile.inputStream().use { inStream ->
                        inStream.copyTo(out)
                    }
                    return existingStr
                }
            } catch (_: Exception) {
                try {
                    resolver.delete(Uri.parse(existingStr), null, null)
                } catch (_: Exception) {}
            }
        }

        return try {
            val tsName = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
            val filename = "IMG_${tsName}_${suffix}.jpg"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.DATE_TAKEN, System.currentTimeMillis())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_DCIM + "/Camera")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                } else {
                    @Suppress("DEPRECATION")
                    val dcimCamera = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM),
                        "Camera"
                    ).apply { mkdirs() }
                    val legacyDest = File(dcimCamera, filename)
                    @Suppress("DEPRECATION")
                    put(MediaStore.Images.Media.DATA, legacyDest.absolutePath)
                }
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return ""
            resolver.openOutputStream(uri)?.use { outStream ->
                wmFile.inputStream().use { inStream ->
                    inStream.copyTo(outStream)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            uri.toString()
        } catch (_: Exception) {
            ""
        }
    }

    fun deletePhotoEntryAndMediaStore(context: Context, target: PhotoEntry) {
        BitmapCacheManager.invalidate(target.watermarkedFile)
        BitmapCacheManager.invalidate(target.cleanFile)
        if (target.config.mediaStoreUri.isNotBlank()) {
            try {
                context.contentResolver.delete(Uri.parse(target.config.mediaStoreUri), null, null)
            } catch (_: Exception) {}
        }
        if (target.config.cleanMediaStoreUri.isNotBlank()) {
            try {
                context.contentResolver.delete(Uri.parse(target.config.cleanMediaStoreUri), null, null)
            } catch (_: Exception) {}
        }
        target.cleanFile.delete()
        target.watermarkedFile.delete()
        target.metaFile.delete()
    }

    fun saveNewPhotoEntry(
        context: Context,
        cleanBitmap: Bitmap,
        cfg: WatermarkConfig,
        alsoExportOriginal: Boolean = false
    ): PhotoEntry {
        val dir = File(context.filesDir, "captured_photos").apply { mkdirs() }
        val id = "${System.currentTimeMillis()}_${(100..999).random()}"
        val cleanFile = File(dir, "clean_$id.jpg")
        val wmFile = File(dir, "wm_$id.jpg")
        val metaFile = File(dir, "meta_$id.json")

        if (cfg.antiTamperMode && cfg.hasValidCoords()) {
            if (cfg.imageHash.isBlank()) {
                cfg.imageHash = QrCodeGenerator.computeImagePerceptualHash(cleanBitmap)
            }
            cfg.ensureAntiTamperSignature()
        }

        FileOutputStream(cleanFile).use { fos ->
            cleanBitmap.compress(Bitmap.CompressFormat.JPEG, 96, fos)
        }
        val wmBitmap = renderWatermarkedBitmap(cleanBitmap, cfg)
        try {
            saveJpegWithDualTrackExif(wmBitmap, wmFile, cfg)
        } finally {
            if (wmBitmap !== cleanBitmap && !wmBitmap.isRecycled) {
                wmBitmap.recycle()
            }
        }

        val savedUriStr = exportOrUpdateSystemCameraGallery(context, wmFile, cfg, suffix = "WM")
        cfg.mediaStoreUri = savedUriStr

        if (alsoExportOriginal) {
            val origUriStr = exportOrUpdateSystemCameraGallery(
                context = context,
                wmFile = cleanFile,
                cfg = cfg,
                suffix = "ORIG",
                existingUriOverride = ""
            )
            cfg.cleanMediaStoreUri = origUriStr
        }

        metaFile.writeText(cfg.toJson())
        return PhotoEntry(id = id, cleanFile = cleanFile, watermarkedFile = wmFile, metaFile = metaFile, config = cfg)
    }

    fun loadSavedPhotos(context: Context): List<PhotoEntry> {
        val dir = File(context.filesDir, "captured_photos")
        if (!dir.exists()) return emptyList()
        val metaFiles = dir.listFiles { f -> f.name.startsWith("meta_") && f.name.endsWith(".json") } ?: return emptyList()
        val list = mutableListOf<PhotoEntry>()
        for (mf in metaFiles) {
            try {
                val id = mf.name.removePrefix("meta_").removeSuffix(".json")
                val cleanFile = File(dir, "clean_$id.jpg")
                val wmFile = File(dir, "wm_$id.jpg")
                if (cleanFile.exists() && wmFile.exists()) {
                    val cfg = WatermarkConfig.fromJson(mf.readText())
                    list.add(PhotoEntry(id = id, cleanFile = cleanFile, watermarkedFile = wmFile, metaFile = mf, config = cfg))
                }
            } catch (_: Exception) {}
        }
        return list.sortedByDescending { it.id }
    }

    /**
     * Fast, zero-jank system photo scan (v9.0.0):
     * Queries MediaStore index only; EXIF GPS & anti-tamper metadata are loaded lazily on demand.
     */
    fun scanSystemCameraPhotos(context: Context, maxCount: Int = 120): List<SystemCameraPhoto> {
        val results = mutableListOf<SystemCameraPhoto>()
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.DATE_MODIFIED
        )
        val sortOrder = "${MediaStore.Images.Media.DATE_MODIFIED} DESC"
        val dateTimeFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
        val dateGroupFmt = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)
        try {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED)

                var count = 0
                while (cursor.moveToNext() && count < maxCount) {
                    count++
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: "IMG_$id.jpg"
                    val dateMs = cursor.getLong(dateCol) * 1000L
                    val d = Date(dateMs)
                    val baseUri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)

                    results.add(
                        SystemCameraPhoto(
                            mediaId = id,
                            contentUri = baseUri,
                            displayName = name,
                            dateTakenStr = dateTimeFmt.format(d),
                            dateGroupKey = dateGroupFmt.format(d),
                            exifLoaded = false
                        )
                    )
                }
            }
        } catch (_: Exception) {}
        return results
    }

    /**
     * Lazy on-demand EXIF loader for a single SystemCameraPhoto (called in detail view).
     */
    fun loadSystemPhotoExif(context: Context, photo: SystemCameraPhoto): SystemCameraPhoto {
        if (photo.exifLoaded) return photo
        val photoUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try { MediaStore.setRequireOriginal(photo.contentUri) } catch (_: Exception) { photo.contentUri }
        } else photo.contentUri

        var hasGps = false
        var gcjLat = 0.0
        var gcjLon = 0.0
        var wgsLat = 0.0
        var wgsLon = 0.0
        var label = "未包含EXIF定位信息"
        var verified = false
        var sigHash = ""

        try {
            context.contentResolver.openInputStream(photoUri)?.use { stream ->
                val exif = ExifInterface(stream)
                val parsed = decodeUserCommentJson(exif.getAttribute(ExifInterface.TAG_USER_COMMENT))
                if (parsed != null && parsed.hasValidCoords()) {
                    hasGps = true
                    gcjLat = parsed.gcjLat
                    gcjLon = parsed.gcjLon
                    wgsLat = parsed.wgsLat
                    wgsLon = parsed.wgsLon
                    verified = parsed.isSignatureValid()
                    sigHash = parsed.antiTamperHash
                    label = parsed.shortPoi.ifBlank { "本机水印照片" }
                } else {
                    val latLong = FloatArray(2)
                    if (exif.getLatLong(latLong)) {
                        wgsLat = latLong[0].toDouble()
                        wgsLon = latLong[1].toDouble()
                        if (wgsLat != 0.0 || wgsLon != 0.0) {
                            val gcj = CoordinateConverter.wgs84ToGcj02(wgsLat, wgsLon)
                            hasGps = true
                            gcjLat = gcj.lat
                            gcjLon = gcj.lon
                            label = "原相机EXIF (${CoordinateConverter.formatDecimalHemisphere(gcjLat, gcjLon, 4)})"
                        }
                    }
                }
            }
        } catch (_: Exception) {}

        return photo.copy(
            exifLoaded = true,
            hasGps = hasGps,
            gcjLat = gcjLat,
            gcjLon = gcjLon,
            wgsLat = wgsLat,
            wgsLon = wgsLon,
            labelText = label,
            antiTamperVerified = verified,
            antiTamperHash = sigHash
        )
    }

    /**
     * P0 OOM-safe external photo import with two-step sampled decoding (<= 2560px long edge)
     * and full try-finally resource cleanup.
     */
    fun importExternalPhotoUri(
        context: Context,
        uri: Uri,
        fallbackLoc: LocationSnapshot,
        defaultSys: String,
        templateBase: WatermarkConfig? = null,
        batchOptions: BatchWatermarkOptions = BatchWatermarkOptions(),
        resolvedPoiAddress: Pair<String, String>? = null
    ): PhotoEntry? {
        val dir = File(context.filesDir, "captured_photos").apply { mkdirs() }
        val tempFile = File(dir, "temp_import_${System.currentTimeMillis()}_${(100..999).random()}.jpg")
        var decodedBmp: Bitmap? = null
        var rotatedBmp: Bitmap? = null
        var cleanBmp: Bitmap? = null

        return try {
            val originalUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try { MediaStore.setRequireOriginal(uri) } catch (_: Exception) { uri }
            } else uri

            context.contentResolver.openInputStream(originalUri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return null

            val parsedCfg = readPhotoMetadataOrExif(
                file = tempFile,
                fallbackLoc = fallbackLoc,
                defaultSys = defaultSys,
                templateBase = templateBase,
                batchOptions = batchOptions,
                resolvedPoiAddress = resolvedPoiAddress
            )
            val exifRotation = readExifRotationDegrees(tempFile)

            // Step 1: Decode bounds only to compute inSampleSize so long edge <= 2560px
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(tempFile.absolutePath, boundsOpts)
            val rawLongEdge = max(boundsOpts.outWidth, boundsOpts.outHeight)
            if (rawLongEdge <= 0) return null
            var sample = 1
            while (rawLongEdge / sample > 2560) {
                sample *= 2
            }

            // Step 2: Sampled ARGB_8888 decode
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            decodedBmp = BitmapFactory.decodeFile(tempFile.absolutePath, decodeOpts) ?: return null

            rotatedBmp = rotateBitmapIfNeeded(decodedBmp, exifRotation)
            if (rotatedBmp !== decodedBmp && !decodedBmp.isRecycled) {
                decodedBmp.recycle()
            }
            decodedBmp = null

            val curRotated = rotatedBmp ?: return null
            val maxDim = max(curRotated.width, curRotated.height)
            cleanBmp = if (maxDim > 2560) {
                val ratio = 2560f / maxDim.toFloat()
                val tw = (curRotated.width * ratio).roundToInt().coerceAtLeast(1)
                val th = (curRotated.height * ratio).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(curRotated, tw, th, true).also {
                    if (it !== curRotated && !curRotated.isRecycled) curRotated.recycle()
                }
            } else {
                curRotated
            }
            rotatedBmp = null

            saveNewPhotoEntry(context, cleanBmp, parsedCfg, alsoExportOriginal = false)
        } catch (_: Exception) {
            null
        } finally {
            if (decodedBmp != null && !decodedBmp.isRecycled) decodedBmp.recycle()
            if (rotatedBmp != null && !rotatedBmp.isRecycled) rotatedBmp.recycle()
            if (cleanBmp != null && !cleanBmp.isRecycled) cleanBmp.recycle()
            if (tempFile.exists()) tempFile.delete()
        }
    }

    /**
     * Extract EXIF coordinates quickly from a content URI (for batch 100m grid reverse geocode cache).
     */
    fun extractExifCoordsFromUri(context: Context, uri: Uri): Pair<LatLon, LatLon>? {
        return try {
            val originalUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try { MediaStore.setRequireOriginal(uri) } catch (_: Exception) { uri }
            } else uri
            context.contentResolver.openInputStream(originalUri)?.use { stream ->
                val exif = ExifInterface(stream)
                val latLong = FloatArray(2)
                if (exif.getLatLong(latLong)) {
                    val wgsLat = latLong[0].toDouble()
                    val wgsLon = latLong[1].toDouble()
                    if (wgsLat != 0.0 || wgsLon != 0.0) {
                        val gcj = CoordinateConverter.wgs84ToGcj02(wgsLat, wgsLon)
                        return@use LatLon(wgsLat, wgsLon) to gcj
                    }
                }
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun readPhotoMetadataOrExif(
        file: File,
        fallbackLoc: LocationSnapshot,
        defaultSys: String,
        templateBase: WatermarkConfig?,
        batchOptions: BatchWatermarkOptions,
        resolvedPoiAddress: Pair<String, String>?
    ): WatermarkConfig {
        val trustedNow = Date(fallbackLoc.trustedCurrentTimeMillis())
        val (nowHm, nowDateWeek, nowFullTs) = WatermarkConfig.currentTimeStrings(trustedNow)

        val base = templateBase?.copy(
            antiTamperMode = false,
            antiTamperHash = "",
            imageHash = "",
            mediaStoreUri = "",
            cleanMediaStoreUri = ""
        ) ?: WatermarkConfig(
            styleTemplate = 0,
            coordSystem = defaultSys
        )

        var rawExifDate: String? = null
        try {
            val exif = ExifInterface(file.absolutePath)
            val parsedUserComment = decodeUserCommentJson(exif.getAttribute(ExifInterface.TAG_USER_COMMENT))
            if (parsedUserComment != null && templateBase == null) {
                return parsedUserComment.copy(mediaStoreUri = "", cleanMediaStoreUri = "")
            }

            rawExifDate = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                ?: exif.getAttribute(ExifInterface.TAG_DATETIME)

            val (timeHm, dateWeek, fullTs) = if (batchOptions.timeStrategy == BatchTimeStrategy.PREFER_EXIF && !rawExifDate.isNullOrBlank()) {
                WatermarkConfig.parseExifDateStrings(rawExifDate, trustedNow)
            } else {
                Triple(nowHm, nowDateWeek, nowFullTs)
            }

            val latLong = FloatArray(2)
            if (exif.getLatLong(latLong)) {
                val wgsLat = latLong[0].toDouble()
                val wgsLon = latLong[1].toDouble()
                if (wgsLat != 0.0 || wgsLon != 0.0) {
                    val gcj = CoordinateConverter.wgs84ToGcj02(wgsLat, wgsLon)
                    val exifAlt = exif.getAltitude(fallbackLoc.altitudeMeters)
                    val poiName = resolvedPoiAddress?.first?.takeIf { it.isNotBlank() }
                        ?: "EXIF点位(${CoordinateConverter.formatLatHemisphere(gcj.lat, 4)})"
                    val fullAddr = resolvedPoiAddress?.second?.takeIf { it.isNotBlank() }
                        ?: "原相机EXIF: ${CoordinateConverter.formatDecimalHemisphere(gcj.lat, gcj.lon, 6)}"
                    return base.copy(
                        coordSystem = defaultSys,
                        gcjLat = gcj.lat,
                        gcjLon = gcj.lon,
                        wgsLat = wgsLat,
                        wgsLon = wgsLon,
                        origGcjLat = gcj.lat,
                        origGcjLon = gcj.lon,
                        accuracyMeters = 3.0f,
                        altitudeMeters = exifAlt,
                        azimuthDeg = fallbackLoc.azimuthDeg,
                        azimuthText = fallbackLoc.azimuthText,
                        shortPoi = poiName,
                        address = fullAddr,
                        timeHm = timeHm,
                        dateWeek = dateWeek,
                        timestamp = fullTs,
                        note = base.note.ifBlank { "原相机EXIF识别 · 已对齐高德坐标" }
                    )
                }
            }
        } catch (_: Exception) {}

        // Photo has no EXIF GPS: independently preserve its TAG_DATETIME_ORIGINAL when PREFER_EXIF is chosen!
        val (noGpsHm, noGpsDateWeek, noGpsFullTs) = if (batchOptions.timeStrategy == BatchTimeStrategy.PREFER_EXIF && !rawExifDate.isNullOrBlank()) {
            WatermarkConfig.parseExifDateStrings(rawExifDate, trustedNow)
        } else {
            Triple(nowHm, nowDateWeek, nowFullTs)
        }

        return when (batchOptions.missingGpsStrategy) {
            BatchMissingGpsStrategy.HIDE_COORDS -> {
                base.copy(
                    coordSystem = defaultSys,
                    gcjLat = 0.0,
                    gcjLon = 0.0,
                    wgsLat = 0.0,
                    wgsLon = 0.0,
                    origGcjLat = 0.0,
                    origGcjLon = 0.0,
                    showCoords = false,
                    showQrCode = false,
                    showMiniMap = false,
                    shortPoi = batchOptions.manualPoi.ifBlank { "外部相册照片" },
                    address = batchOptions.manualAddress,
                    timeHm = noGpsHm,
                    dateWeek = noGpsDateWeek,
                    timestamp = noGpsFullTs,
                    note = base.note.ifBlank { "外部相册导入" }
                )
            }
            BatchMissingGpsStrategy.USE_MANUAL_COORDS -> {
                val mLat = batchOptions.manualGcjLat ?: fallbackLoc.gcjLat
                val mLon = batchOptions.manualGcjLon ?: fallbackLoc.gcjLon
                val mWgs = if (mLat != 0.0 || mLon != 0.0) CoordinateConverter.gcj02ToWgs84(mLat, mLon) else LatLon(0.0, 0.0)
                base.copy(
                    coordSystem = defaultSys,
                    gcjLat = mLat,
                    gcjLon = mLon,
                    wgsLat = mWgs.lat,
                    wgsLon = mWgs.lon,
                    origGcjLat = mLat,
                    origGcjLon = mLon,
                    accuracyMeters = 5.0f,
                    altitudeMeters = fallbackLoc.altitudeMeters,
                    azimuthDeg = fallbackLoc.azimuthDeg,
                    azimuthText = fallbackLoc.azimuthText,
                    shortPoi = batchOptions.manualPoi.ifBlank { resolvedPoiAddress?.first ?: "手动指定点位" },
                    address = batchOptions.manualAddress.ifBlank { resolvedPoiAddress?.second ?: CoordinateConverter.formatDecimalHemisphere(mLat, mLon, 6) },
                    timeHm = noGpsHm,
                    dateWeek = noGpsDateWeek,
                    timestamp = noGpsFullTs,
                    note = base.note.ifBlank { "批量水印 · 手动定位" }
                )
            }
            BatchMissingGpsStrategy.USE_CURRENT_LOCATION -> {
                base.copy(
                    coordSystem = defaultSys,
                    gcjLat = fallbackLoc.gcjLat,
                    gcjLon = fallbackLoc.gcjLon,
                    wgsLat = fallbackLoc.wgsLat,
                    wgsLon = fallbackLoc.wgsLon,
                    origGcjLat = fallbackLoc.gcjLat,
                    origGcjLon = fallbackLoc.gcjLon,
                    accuracyMeters = fallbackLoc.accuracyMeters,
                    altitudeMeters = fallbackLoc.altitudeMeters,
                    azimuthDeg = fallbackLoc.azimuthDeg,
                    azimuthText = fallbackLoc.azimuthText,
                    shortPoi = fallbackLoc.shortPoi,
                    address = fallbackLoc.fullAddress,
                    timeHm = noGpsHm,
                    dateWeek = noGpsDateWeek,
                    timestamp = noGpsFullTs,
                    note = base.note.ifBlank { "外部相册导入" }
                )
            }
        }
    }

    private fun decimalToExifDms(coord: Double): String {
        val totalTenThousandthsSec = (abs(coord) * 3600.0 * 10000.0).roundToLong()
        val deg = (totalTenThousandthsSec / 36_000_000L).toInt()
        val remAfterDeg = totalTenThousandthsSec % 36_000_000L
        val min = (remAfterDeg / 600_000L).toInt()
        val secTenThousandths = (remAfterDeg % 600_000L).toInt()
        return "$deg/1,$min/1,$secTenThousandths/10000"
    }
}
