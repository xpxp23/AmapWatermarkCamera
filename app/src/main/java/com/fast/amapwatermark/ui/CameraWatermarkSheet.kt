package com.fast.amapwatermark.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fast.amapwatermark.util.*
import kotlin.math.abs
import kotlin.math.roundToInt

private val SHEET_QUICK_TITLES = listOf("现场点位核验", "工程巡检记录", "隐蔽工程验收", "外业测绘定桩", "安全隐患排查", "物资进场取证")
private val SHEET_QUICK_NOTES = listOf("核验合格", "定位已校准", "施工进行中", "待整改复核", "初检通过", "已闭环归档")

/**
 * Two-Step Light Visual Watermark Picker & Editor Sheet (v2.5.1).
 * Extracted from MainActivity to keep ProWatermarkCameraScreen within JVM bytecode limits.
 */
@Composable
fun CameraWatermarkBottomSheet(
    cfg: WatermarkConfig,
    rawNote: String,
    antiTamperMode: Boolean,
    wmSheetView: String,
    onWmSheetViewChange: (String) -> Unit,
    wmPickerTab: String,
    onWmPickerTabChange: (String) -> Unit,
    wmCategory: String,
    onWmCategoryChange: (String) -> Unit,
    wmSearchQuery: String,
    onWmSearchQueryChange: (String) -> Unit,
    watermarkSheetTab: Int,
    onWatermarkSheetTabChange: (Int) -> Unit,
    curTimeText: String,
    curDateWeek: String,
    curPoiText: String,
    customPresets: List<WatermarkRenderer.WatermarkPresetEntry>,
    onSelectTemplate: (Int) -> Unit,
    onNoWatermarkToggle: () -> Unit,
    onUpdateConfig: (WatermarkConfig) -> Unit,
    onToggleAntiTamper: () -> Unit,
    onApplyPreset: (WatermarkRenderer.WatermarkPresetEntry) -> Unit,
    onDeletePreset: (String) -> Unit,
    onOpenSavePresetDialog: () -> Unit,
    onOpenImportTokenDialog: () -> Unit,
    onOpenResetDialog: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    fun presetToConfig(p: WatermarkRenderer.WatermarkPresetEntry): WatermarkConfig = cfg.copy(
        styleTemplate = p.styleTemplate,
        cardTheme = p.cardTheme,
        noWatermark = false,
        bgAlpha = p.bgAlpha,
        accentColorIndex = p.accentColorIndex,
        fontScale = p.fontScale,
        bottomRight = p.bottomRight,
        showBottomScrim = p.showBottomScrim,
        customTitle = p.customTitle,
        coordSystem = p.coordSystem,
        useDms = p.useDms,
        showTime = p.showTime,
        showLocation = p.showLocation,
        showCoords = p.showCoords,
        showCoordTag = p.showCoordTag,
        showAccuracy = p.showAccuracy,
        showAddress = p.showAddress,
        showNote = p.showNote,
        showAltitude = p.showAltitude,
        showAzimuth = p.showAzimuth,
        showQrCode = p.showQrCode,
        note = p.note
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x52000000))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .heightIn(max = 530.dp)
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(Color(0xFFF8FAFC))
                .clickable(enabled = false) {}
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (wmSheetView == "picker") {
                // View 1 Header: 无水印 | 我的常用 / 全部水印 | 关闭
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (cfg.noWatermark) Color(0xFFE0F2FE) else Color(0xFFE2E8F0))
                            .border(1.dp, if (cfg.noWatermark) Color(0xFF0284C7) else Color.Transparent, RoundedCornerShape(16.dp))
                            .clickable(onClick = onNoWatermarkToggle)
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = if (cfg.noWatermark) "✓ 无水印" else "Ø 无水印",
                            color = if (cfg.noWatermark) Color(0xFF0369A1) else Color(0xFF475569),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.clickable { onWmPickerTabChange("presets") }
                        ) {
                            Text(
                                "我的常用(${customPresets.size})",
                                color = if (wmPickerTab == "presets") Color(0xFF0284C7) else Color(0xFF64748B),
                                fontSize = 14.sp,
                                fontWeight = if (wmPickerTab == "presets") FontWeight.Bold else FontWeight.Medium
                            )
                            Box(
                                modifier = Modifier
                                    .padding(top = 3.dp)
                                    .width(28.dp)
                                    .height(2.5.dp)
                                    .background(if (wmPickerTab == "presets") Color(0xFF0284C7) else Color.Transparent, CircleShape)
                            )
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.clickable { onWmPickerTabChange("all") }
                        ) {
                            Text(
                                "全部水印(${WatermarkRenderer.STYLE_NAMES.size})",
                                color = if (wmPickerTab == "all") Color(0xFF0284C7) else Color(0xFF64748B),
                                fontSize = 14.sp,
                                fontWeight = if (wmPickerTab == "all") FontWeight.Bold else FontWeight.Medium
                            )
                            Box(
                                modifier = Modifier
                                    .padding(top = 3.dp)
                                    .width(28.dp)
                                    .height(2.5.dp)
                                    .background(if (wmPickerTab == "all") Color(0xFF0284C7) else Color.Transparent, CircleShape)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFE2E8F0))
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("✕", color = Color(0xFF334155), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }

                if (wmPickerTab == "all") {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf("all" to "全部", "daily" to "通用", "work" to "工程", "gis" to "测绘").forEach { (cat, lbl) ->
                            val sel = wmCategory == cat
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (sel) Color(0xFF0284C7) else Color.White)
                                    .border(1.dp, if (sel) Color(0xFF0284C7) else Color(0xFFE2E8F0), RoundedCornerShape(14.dp))
                                    .clickable { onWmCategoryChange(cat) }
                                    .padding(horizontal = 11.dp, vertical = 5.dp)
                            ) {
                                Text(lbl, color = if (sel) Color.White else Color(0xFF475569), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFFE0F2FE))
                                .clickable { onWmSheetViewChange("editor") }
                                .padding(horizontal = 11.dp, vertical = 5.dp)
                        ) {
                            Text("✎ 编辑当前水印", color = Color(0xFF0369A1), fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFFECFDF5))
                                .clickable(onClick = onOpenSavePresetDialog)
                                .padding(horizontal = 11.dp, vertical = 5.dp)
                        ) {
                            Text("+ 存为常用", color = Color(0xFF047857), fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    OutlinedTextField(
                        value = wmSearchQuery,
                        onValueChange = onWmSearchQueryChange,
                        placeholder = { Text("搜水印模板（如：打卡、测绘、台账、角标）...", fontSize = 12.sp, color = Color(0xFF94A3B8)) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color(0xFF0F172A),
                            unfocusedTextColor = Color(0xFF0F172A),
                            focusedBorderColor = Color(0xFF0284C7),
                            unfocusedBorderColor = Color(0xFFCBD5E1),
                            focusedContainerColor = Color.White,
                            unfocusedContainerColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    val filteredIndices = WatermarkRenderer.STYLE_NAMES.indices.filter { idx ->
                        val catOk = (wmCategory == "all" || WatermarkRenderer.STYLE_CATEGORIES.getOrNull(idx) == wmCategory)
                        val q = wmSearchQuery.trim()
                        val queryOk = q.isEmpty() ||
                                WatermarkRenderer.STYLE_NAMES[idx].contains(q, ignoreCase = true) ||
                                WatermarkRenderer.STYLE_SHORT_NAMES.getOrElse(idx) { "" }.contains(q, ignoreCase = true) ||
                                WatermarkRenderer.STYLE_TAGS.getOrElse(idx) { "" }.contains(q, ignoreCase = true)
                        catOk && queryOk
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        filteredIndices.chunked(2).forEach { rowIndices ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowIndices.forEach { idx ->
                                    val isActive = !cfg.noWatermark && cfg.styleTemplate == idx
                                    VisualWatermarkGridCard(
                                        idx = idx,
                                        title = WatermarkRenderer.STYLE_NAMES[idx],
                                        tag = WatermarkRenderer.STYLE_TAGS.getOrElse(idx) { "" },
                                        isActive = isActive,
                                        cardTheme = if (isActive) cfg.cardTheme else "dark",
                                        timeText = curTimeText,
                                        dateWeek = curDateWeek,
                                        poiText = curPoiText,
                                        customTitle = cfg.customTitle,
                                        onSelect = { onSelectTemplate(idx) },
                                        onEdit = {
                                            onSelectTemplate(idx)
                                            onWmSheetViewChange("editor")
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (rowIndices.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onOpenSavePresetDialog,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("+ 当前存为常用", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onOpenImportTokenDialog,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("粘贴口令导入", color = Color(0xFF0F172A), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (customPresets.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White)
                                    .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(14.dp))
                                    .padding(20.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "暂无常用水印方案，点击上方「+ 当前存为常用」或「粘贴口令导入」快速复用！",
                                    color = Color(0xFF64748B),
                                    fontSize = 12.5.sp
                                )
                            }
                        } else {
                            customPresets.forEach { preset ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color.White)
                                        .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(12.dp))
                                        .clickable {
                                            onApplyPreset(preset)
                                            Toast.makeText(context, "已切换常用模板：${preset.name}", Toast.LENGTH_SHORT).show()
                                            onDismiss()
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(preset.name, color = Color(0xFF0F172A), fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                        Text(
                                            "${WatermarkRenderer.STYLE_SHORT_NAMES.getOrElse(preset.styleTemplate) { "模板" }} · ${preset.cardTheme} · ${preset.coordSystem}",
                                            color = Color(0xFF64748B),
                                            fontSize = 11.sp
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Color(0xFFE0F2FE))
                                                .clickable {
                                                    val token = WatermarkRenderer.encodePresetSharePayload(preset.name, presetToConfig(preset))
                                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                    cm.setPrimaryClip(ClipData.newPlainText("PresetToken", token))
                                                    Toast.makeText(context, "已复制跨端分享口令，微信可直接导入！", Toast.LENGTH_SHORT).show()
                                                }
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Text("复制口令", color = Color(0xFF0369A1), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                        Text(
                                            "✕",
                                            color = Color(0xFFEF4444),
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .clickable { onDeletePreset(preset.id) }
                                                .padding(horizontal = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // View 2: Clean Light Editor Drawer
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFFE2E8F0))
                            .clickable { onWmSheetViewChange("picker") }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text("← 选模板", color = Color(0xFF0F172A), fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        "编辑 · ${WatermarkRenderer.STYLE_SHORT_NAMES.getOrElse(cfg.styleTemplate) { "水印" }}",
                        color = Color(0xFF0F172A),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = onOpenResetDialog,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text("重置", color = Color(0xFF64748B), fontSize = 12.sp)
                        }
                        Button(
                            onClick = onDismiss,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text("完成", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFE2E8F0))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    listOf("开关与质感", "排版与样式", "标题与备注").forEachIndexed { idx, title ->
                        val sel = (watermarkSheetTab == idx)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) Color.White else Color.Transparent)
                                .clickable { onWatermarkSheetTabChange(idx) }
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(title, color = if (sel) Color(0xFF0284C7) else Color(0xFF475569), fontSize = 12.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium)
                        }
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (watermarkSheetTab) {
                        0 -> {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(
                                    "极简打卡" to {
                                        onSelectTemplate(0)
                                        onUpdateConfig(
                                            cfg.copy(
                                                styleTemplate = 0, showTime = true, showLocation = true, showCoords = true,
                                                showCoordTag = true, showAccuracy = true, showAddress = false, showNote = false,
                                                showAltitude = false, showAzimuth = false, showQrCode = true, showBottomScrim = false
                                            )
                                        )
                                    },
                                    "工程全要素" to {
                                        onSelectTemplate(1)
                                        onUpdateConfig(
                                            cfg.copy(
                                                styleTemplate = 1, showTime = true, showLocation = true, showCoords = true,
                                                showCoordTag = true, showAccuracy = true, showAddress = true, showNote = true,
                                                showAltitude = true, showAzimuth = true, showQrCode = true
                                            )
                                        )
                                    },
                                    "GIS测绘" to {
                                        onSelectTemplate(2)
                                        onUpdateConfig(
                                            cfg.copy(
                                                styleTemplate = 2, useDms = true, showTime = true, showLocation = true,
                                                showCoords = true, showCoordTag = true, showAccuracy = true, showAddress = true,
                                                showAltitude = true, showAzimuth = true, showQrCode = true
                                            )
                                        )
                                    },
                                    "工地打卡" to {
                                        onSelectTemplate(5)
                                        onUpdateConfig(
                                            cfg.copy(
                                                styleTemplate = 5, showTime = true, showLocation = true, showCoords = true,
                                                showAddress = true, showNote = true, showQrCode = true
                                            )
                                        )
                                    }
                                ).forEach { (lbl, act) ->
                                    LightSheetPill(lbl, false, Modifier.weight(1f), onClick = act)
                                }
                            }

                            Text("视觉底板质感", color = Color(0xFF475569), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                WatermarkRenderer.CARD_THEMES.forEach { (themeKey, themeLbl) ->
                                    LightSheetPill(themeLbl, cfg.cardTheme == themeKey, Modifier.weight(1f)) {
                                        onUpdateConfig(cfg.copy(cardTheme = themeKey))
                                    }
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                LightSheetPill("WGS-84 国际", cfg.coordSystem == "WGS-84", Modifier.weight(1f)) { onUpdateConfig(cfg.copy(coordSystem = "WGS-84")) }
                                LightSheetPill("CGCS2000", cfg.coordSystem == "CGCS2000", Modifier.weight(1f)) { onUpdateConfig(cfg.copy(coordSystem = "CGCS2000")) }
                                LightSheetPill("GCJ-02 高德", cfg.coordSystem == "GCJ-02", Modifier.weight(1f)) { onUpdateConfig(cfg.copy(coordSystem = "GCJ-02")) }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                LightSheetPill("十进制坐标", !cfg.useDms, Modifier.weight(1f)) { onUpdateConfig(cfg.copy(useDms = false)) }
                                LightSheetPill("度分秒 (DMS)", cfg.useDms, Modifier.weight(1f)) { onUpdateConfig(cfg.copy(useDms = true)) }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                val supportsMiniMap = cfg.styleTemplate in listOf(1, 2)
                                LightSheetPill(
                                    label = if (supportsMiniMap) "高德缩略图(160px)" else "缩略图(模板2/3)",
                                    selected = cfg.showMiniMap && supportsMiniMap,
                                    enabled = supportsMiniMap,
                                    modifier = Modifier.weight(1f)
                                ) { onUpdateConfig(cfg.copy(showMiniMap = !cfg.showMiniMap)) }
                                LightSheetPill("防篡改锁定+SHA256", antiTamperMode, Modifier.weight(1f), onClick = onToggleAntiTamper)
                            }
                            if (cfg.showMiniMap && cfg.styleTemplate in listOf(1, 2)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    LightSheetPill("缩略图: 卡片左侧", cfg.miniMapPosition == 0, Modifier.weight(1f)) { onUpdateConfig(cfg.copy(miniMapPosition = 0)) }
                                    LightSheetPill("缩略图: 左上角悬浮", cfg.miniMapPosition == 1, Modifier.weight(1f)) { onUpdateConfig(cfg.copy(miniMapPosition = 1)) }
                                }
                            }
                            if (cfg.styleTemplate == 0) {
                                LightSheetPill(
                                    label = if (cfg.showBottomScrim) "底部托底暗影：开（柔和渐变）" else "底部托底暗影：关（不压暗画面）",
                                    selected = cfg.showBottomScrim,
                                    modifier = Modifier.fillMaxWidth()
                                ) { onUpdateConfig(cfg.copy(showBottomScrim = !cfg.showBottomScrim)) }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                LightSheetPill("扫码跳高德角标", cfg.showQrCode, Modifier.weight(1f)) { onUpdateConfig(cfg.copy(showQrCode = !cfg.showQrCode)) }
                                LightSheetPill("地点名称", cfg.showLocation, Modifier.weight(1f)) { onUpdateConfig(cfg.copy(showLocation = !cfg.showLocation)) }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                LightSheetPill("时间与星期", cfg.showTime, Modifier.weight(1f)) { onUpdateConfig(cfg.copy(showTime = !cfg.showTime)) }
                                LightSheetPill("经纬度坐标", cfg.showCoords, Modifier.weight(1f)) { onUpdateConfig(cfg.copy(showCoords = !cfg.showCoords)) }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                LightSheetPill("海拔高程(m)", cfg.showAltitude, Modifier.weight(1f)) { onUpdateConfig(cfg.copy(showAltitude = !cfg.showAltitude)) }
                                LightSheetPill("罗盘方位角", cfg.showAzimuth, Modifier.weight(1f)) { onUpdateConfig(cfg.copy(showAzimuth = !cfg.showAzimuth)) }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                LightSheetPill("坐标系标签", cfg.showCoordTag, Modifier.weight(1f)) { onUpdateConfig(cfg.copy(showCoordTag = !cfg.showCoordTag)) }
                                LightSheetPill("精度误差(±m)", cfg.showAccuracy, Modifier.weight(1f)) { onUpdateConfig(cfg.copy(showAccuracy = !cfg.showAccuracy)) }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                LightSheetPill("完整街道地址", cfg.showAddress, Modifier.weight(1f)) { onUpdateConfig(cfg.copy(showAddress = !cfg.showAddress)) }
                                LightSheetPill("自定义备注", cfg.showNote && !antiTamperMode, Modifier.weight(1f), enabled = !antiTamperMode) {
                                    onUpdateConfig(cfg.copy(showNote = !cfg.showNote))
                                }
                            }
                        }

                        1 -> {
                            Text("切换 8 款水印模板", color = Color(0xFF475569), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                WatermarkRenderer.STYLE_NAMES.forEachIndexed { idx, title ->
                                    LightSheetPill("${idx + 1}. $title", cfg.styleTemplate == idx) { onSelectTemplate(idx) }
                                }
                            }

                            Text("点缀主题色与字号缩放", color = Color(0xFF475569), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    listOf(Color(0xFF38BDF8), Color(0xFF34D399), Color(0xFFFBBF24), Color(0xFFF87171)).forEachIndexed { idx, c ->
                                        Box(
                                            modifier = Modifier
                                                .size(30.dp)
                                                .clip(CircleShape)
                                                .background(c)
                                                .border(
                                                    width = if (cfg.accentColorIndex == idx) 2.5.dp else 1.dp,
                                                    color = if (cfg.accentColorIndex == idx) Color(0xFF0F172A) else Color.White,
                                                    shape = CircleShape
                                                )
                                                .clickable { onUpdateConfig(cfg.copy(accentColorIndex = idx)) }
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(0.85f to "小号", 1.0f to "标准", 1.15f to "大号").forEach { (sc, lbl) ->
                                        LightSheetPill(lbl, abs(cfg.fontScale - sc) < 0.05f) { onUpdateConfig(cfg.copy(fontScale = sc)) }
                                    }
                                }
                            }

                            if (cfg.styleTemplate in listOf(1, 2, 4, 5, 6, 7)) {
                                LightSheetPill("水印卡片靠右下角对齐", cfg.bottomRight, Modifier.fillMaxWidth()) {
                                    onUpdateConfig(cfg.copy(bottomRight = !cfg.bottomRight))
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("卡片底色不透明度: ${(cfg.bgAlpha * 100 / 255)}%", color = Color(0xFF475569), fontSize = 11.5.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(120 to "通透", 185 to "标准", 230 to "深色").forEach { (alphaVal, lbl) ->
                                        LightSheetPill(lbl, abs(cfg.bgAlpha - alphaVal) < 20) { onUpdateConfig(cfg.copy(bgAlpha = alphaVal)) }
                                    }
                                }
                            }
                            Slider(
                                value = cfg.bgAlpha.toFloat(),
                                onValueChange = { onUpdateConfig(cfg.copy(bgAlpha = it.roundToInt().coerceIn(95, 240))) },
                                valueRange = 95f..240f,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = onOpenSavePresetDialog,
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("+ 存为常用", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val token = WatermarkRenderer.encodePresetSharePayload(
                                            WatermarkRenderer.STYLE_SHORT_NAMES.getOrElse(cfg.styleTemplate) { "水印" },
                                            cfg
                                        )
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("PresetToken", token))
                                        Toast.makeText(context, "已复制跨端分享口令 ($token)", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("复制分享口令", color = Color(0xFF0F172A), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }

                        else -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("卡片标题", color = Color(0xFF475569), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                if (cfg.customTitle.isNotEmpty()) {
                                    Text("清空", color = Color(0xFF0284C7), fontSize = 11.5.sp, modifier = Modifier.clickable { onUpdateConfig(cfg.copy(customTitle = "")) })
                                }
                            }
                            OutlinedTextField(
                                value = cfg.customTitle,
                                onValueChange = { onUpdateConfig(cfg.copy(customTitle = it)) },
                                placeholder = { Text("输入自定义卡片标题...") },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color(0xFF0F172A),
                                    unfocusedTextColor = Color(0xFF0F172A),
                                    focusedContainerColor = Color.White,
                                    unfocusedContainerColor = Color.White
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                SHEET_QUICK_TITLES.forEach { tag ->
                                    LightSheetPill(tag, cfg.customTitle == tag) { onUpdateConfig(cfg.copy(customTitle = tag)) }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    if (antiTamperMode) "现场备注（防篡改模式下已锁定）" else "现场备注",
                                    color = if (antiTamperMode) Color(0xFF059669) else Color(0xFF475569),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (rawNote.isNotEmpty() && !antiTamperMode) {
                                    Text("清空", color = Color(0xFF0284C7), fontSize = 11.5.sp, modifier = Modifier.clickable { onUpdateConfig(cfg.copy(note = "")) })
                                }
                            }
                            OutlinedTextField(
                                value = if (antiTamperMode) "" else rawNote,
                                onValueChange = { onUpdateConfig(cfg.copy(note = it)) },
                                enabled = !antiTamperMode,
                                placeholder = { Text(if (antiTamperMode) "防篡改模式下备注已锁定" else "例如：1号点位核验完成") },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color(0xFF0F172A),
                                    unfocusedTextColor = Color(0xFF0F172A),
                                    focusedContainerColor = Color.White,
                                    unfocusedContainerColor = Color.White
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (!antiTamperMode) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    SHEET_QUICK_NOTES.forEach { tag ->
                                        LightSheetPill("+ $tag", false) {
                                            val updated = if (rawNote.isBlank()) tag else "$rawNote · $tag"
                                            onUpdateConfig(cfg.copy(note = updated, showNote = true))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SavePresetNameDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var presetNameInput by remember { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0F172A),
        title = { Text("存为我的常用水印", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            OutlinedTextField(
                value = presetNameInput,
                onValueChange = { presetNameInput = it },
                label = { Text("方案名称") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { onSave(presetNameInput.trim().ifBlank { "我的水印方案" }.take(18)) }) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
fun ImportPresetTokenDialog(
    onDismiss: () -> Unit,
    onImport: (WatermarkRenderer.WatermarkPresetEntry) -> Unit
) {
    val context = LocalContext.current
    var tokenInput by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0F172A),
        title = { Text("导入 AMAP_WM_V25 水印口令", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = tokenInput,
                    onValueChange = { tokenInput = it },
                    label = { Text("粘贴 AMAP_WM_V25:{...}") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clip = cm.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                        if (clip.isNotBlank()) tokenInput = clip
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("从剪贴板读取")
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val decoded = WatermarkRenderer.decodePresetSharePayload(tokenInput)
                if (decoded != null) {
                    onImport(decoded)
                } else {
                    Toast.makeText(context, "口令格式无效，请检查是否完整包含 AMAP_WM_V25:", Toast.LENGTH_SHORT).show()
                }
            }) {
                Text("导入并应用")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun LightSheetPill(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                when {
                    !enabled -> Color(0xFFF1F5F9)
                    selected -> Color(0xFF0284C7)
                    else -> Color.White
                }
            )
            .border(
                width = 1.dp,
                color = when {
                    !enabled -> Color(0xFFE2E8F0)
                    selected -> Color(0xFF0284C7)
                    else -> Color(0xFFCBD5E1)
                },
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = when {
                !enabled -> Color(0xFF94A3B8)
                selected -> Color.White
                else -> Color(0xFF1E293B)
            },
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun VisualWatermarkGridCard(
    idx: Int,
    title: String,
    tag: String,
    isActive: Boolean,
    cardTheme: String,
    timeText: String,
    dateWeek: String,
    poiText: String,
    customTitle: String,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isLightPreview = (cardTheme == "light")
    val isCleanPreview = (cardTheme == "clean")
    val previewCardBg = when {
        isLightPreview -> Color(0xF5FFFFFF)
        isCleanPreview -> Color(0x28000000)
        else -> Color(0xCC0B132B)
    }
    val previewPrimary = if (isLightPreview) Color(0xFF0F172A) else Color.White
    val previewSecondary = if (isLightPreview) Color(0xFF334155) else Color(0xFFF1F5F9)
    val previewAccent = if (isLightPreview) Color(0xFF0284C7) else Color(0xFF38BDF8)
    val previewAnti = if (isLightPreview) Color(0xFF047857) else Color(0xFF34D399)
    val previewDivider = when {
        isLightPreview -> Color(0x330F172A)
        isCleanPreview -> Color(0x55FFFFFF)
        else -> Color(0x4438BDF8)
    }
    val previewBg = when (idx) {
        3 -> Color(0xFF1E293B)
        5 -> Color(0xFF273449)
        6 -> Color(0xFF0F2924)
        else -> Color(0xFF334155)
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White)
            .border(
                width = if (isActive) 2.dp else 1.dp,
                color = if (isActive) Color(0xFF0284C7) else Color(0xFFE2E8F0),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onSelect)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(74.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(previewBg)
                .padding(6.dp)
        ) {
            when (idx) {
                0 -> {
                    Column(
                        modifier = Modifier.align(Alignment.BottomCenter),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(timeText, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text("${dateWeek.take(10)} · ${poiText.take(8)}", color = Color(0xFFF1F5F9), fontSize = 8.5.sp, maxLines = 1)
                    }
                }
                1 -> {
                    // 流式左竖条 + 大时钟 + 胶囊标签
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(7.dp))
                            .background(previewCardBg)
                            .padding(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(30.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(previewAccent)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(timeText, color = previewPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isCleanPreview) Color.Transparent else previewAccent)
                                        .border(if (isCleanPreview) 0.7.dp else 0.dp, if (isCleanPreview) previewAccent else Color.Transparent, RoundedCornerShape(8.dp))
                                        .padding(horizontal = 4.dp, vertical = 0.5.dp)
                                ) {
                                    Text(
                                        "GCJ",
                                        color = if (isCleanPreview) previewAccent else if (isLightPreview) Color.White else Color(0xFF0F172A),
                                        fontSize = 6.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Text(poiText.take(10), color = previewSecondary, fontSize = 7.5.sp, maxLines = 1)
                        }
                    }
                }
                2 -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(4.dp))
                            .background(previewCardBg)
                            .border(0.6.dp, previewAccent, RoundedCornerShape(4.dp))
                            .padding(4.dp)
                    ) {
                        Text("GPS 测绘网 · $timeText", color = previewAccent, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                        Text("36.3821°N 119.7540°E", color = previewPrimary, fontSize = 7.5.sp, fontFamily = FontFamily.Monospace)
                    }
                }
                3 -> {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (isLightPreview) Color.White else if (isCleanPreview) Color(0x55000000) else Color.Black)
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(poiText.take(7), color = if (isLightPreview) Color(0xFF0F172A) else Color.White, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
                        Text(timeText, color = previewAccent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                }
                4 -> {
                    // 硬朗实色表头 + 严格十字表格线
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(2.dp))
                            .background(previewCardBg)
                            .border(0.7.dp, previewAccent, RoundedCornerShape(2.dp))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isCleanPreview) Color(0x4438BDF8) else previewAccent)
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        ) {
                            Text(
                                customTitle.ifBlank { "施工台账" }.take(8),
                                color = if (isCleanPreview) Color.White else if (isLightPreview) Color.White else Color(0xFF0F172A),
                                fontSize = 7.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("点位", color = previewAccent, fontSize = 7.sp, fontWeight = FontWeight.Bold)
                            Text(poiText.take(8), color = previewPrimary, fontSize = 7.sp, maxLines = 1)
                        }
                        Box(modifier = Modifier.fillMaxWidth().height(0.6.dp).background(previewDivider))
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("时刻", color = previewAccent, fontSize = 7.sp, fontWeight = FontWeight.Bold)
                            Text(timeText, color = previewSecondary, fontSize = 7.sp)
                        }
                    }
                }
                5 -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(5.dp))
                            .background(previewCardBg)
                            .padding(4.dp)
                    ) {
                        val badgeColor = if (isLightPreview) Color(0xFF0284C7) else Color(0xFFF59E0B)
                        val badgeInk = if (isLightPreview) Color.White else Color(0xFF0F172A)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(badgeColor)
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            ) {
                                Text("打卡", color = badgeInk, fontSize = 7.5.sp, fontWeight = FontWeight.Bold)
                            }
                            Text(timeText, color = previewPrimary, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(poiText.take(10), color = previewSecondary, fontSize = 7.5.sp, maxLines = 1)
                    }
                }
                6 -> {
                    // 双栏权威印章 + 底部审计条
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(3.dp))
                            .background(previewCardBg)
                            .border(0.8.dp, previewAnti, RoundedCornerShape(3.dp))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(timeText, color = previewPrimary, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
                                Box(
                                    modifier = Modifier
                                        .border(0.7.dp, previewAnti, RoundedCornerShape(2.dp))
                                        .padding(horizontal = 2.dp)
                                ) {
                                    Text("取证", color = previewAnti, fontSize = 6.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Box(modifier = Modifier.width(0.6.dp).height(20.dp).background(previewDivider))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(poiText.take(7), color = previewPrimary, fontSize = 7.sp, maxLines = 1)
                                Text("执法核验", color = previewSecondary, fontSize = 6.5.sp, maxLines = 1)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(previewDivider)
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        ) {
                            Text("SHA256:8F4A...", color = previewAnti, fontSize = 6.sp, fontFamily = FontFamily.Monospace, maxLines = 1)
                        }
                    }
                }
                else -> {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isLightPreview) Color(0xF0FFFFFF) else if (isCleanPreview) Color.Transparent else Color(0x99000000))
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(timeText, color = previewAccent, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
                        Text(poiText.take(7), color = previewPrimary, fontSize = 8.sp)
                    }
                }
            }

            if (tag.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xAA0F172A))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(tag, color = Color(0xFFE2E8F0), fontSize = 8.sp)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = if (isActive) Color(0xFF0284C7) else Color(0xFF0F172A),
                fontSize = 11.5.sp,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isActive) Color(0xFFE0F2FE) else Color(0xFFF1F5F9))
                    .clickable(onClick = onEdit)
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text(
                    if (isActive) "编辑" else "启用",
                    color = if (isActive) Color(0xFF0369A1) else Color(0xFF475569),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
