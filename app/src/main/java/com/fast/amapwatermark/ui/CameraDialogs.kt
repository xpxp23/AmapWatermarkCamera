package com.fast.amapwatermark.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fast.amapwatermark.util.*
import java.util.Locale

private val QUICK_POI_TAGS = listOf("1号点位", "施工现场", "巡检点A", "北门入口", "主楼基坑")

/**
 * Location Calibration Dialog (v9.0.0):
 * - Uses independent draft state (initialized once on open) so live GPS ticks never overwrite user typing!
 * - When antiTamperMode == true, locks POI name, address, AND coordinates to prevent spoofing.
 */
@Composable
fun LocationCalibrationDialog(
    loc: LocationSnapshot,
    antiTamperMode: Boolean,
    locationManager: FastLocationManager,
    customPois: List<String> = emptyList(),
    onSaveCustomPoi: (String) -> Unit = {},
    onDeleteCustomPoi: (String) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    // Independent draft states initialized once when dialog enters composition
    var poiInput by remember { mutableStateOf(if (loc.hasValidCoordinates()) loc.shortPoi else "") }
    var addrInput by remember { mutableStateOf(if (loc.hasValidCoordinates()) loc.fullAddress else "") }
    var manualLatInput by remember {
        mutableStateOf(if (loc.hasValidCoordinates()) String.format(Locale.US, "%.6f", loc.gcjLat) else "")
    }
    var manualLonInput by remember {
        mutableStateOf(if (loc.hasValidCoordinates()) String.format(Locale.US, "%.6f", loc.gcjLon) else "")
    }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0F172A),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RedPinVectorIcon(modifier = Modifier.size(18.dp))
                Text("地点与高德坐标校准", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (loc.hasValidCoordinates()) {
                            val offsetDist = CoordinateConverter.distanceMeters(loc.gcjLat, loc.gcjLon, loc.wgsLat, loc.wgsLon)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "高德 GCJ-02: ${CoordinateConverter.formatDecimalHemisphere(loc.gcjLat, loc.gcjLon, 6)}",
                                    color = Color(0xFF38BDF8),
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                )
                                Text(
                                    text = "复制",
                                    color = Color(0xFF38BDF8),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        val txt = String.format(Locale.US, "%.6f,%.6f", loc.gcjLon, loc.gcjLat)
                                        cm.setPrimaryClip(ClipData.newPlainText("GCJ-02", txt))
                                        Toast.makeText(context, "已复制高德坐标: $txt", Toast.LENGTH_SHORT).show()
                                    }
                                )
                            }
                            Text(
                                "原始 WGS-84: ${CoordinateConverter.formatDecimalHemisphere(loc.wgsLat, loc.wgsLon, 6)}",
                                color = Color(0xFF94A3B8),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            )
                            Text(
                                "偏移纠偏 ${String.format(Locale.US, "%.1f", offsetDist)}m · 海拔 ${String.format(Locale.US, "%.1f", loc.altitudeMeters)}m · ${loc.azimuthText}",
                                color = Color(0xFF34D399),
                                fontSize = 11.sp
                            )
                        } else {
                            Text(
                                "正在获取卫星/网络真实定位（冷启动不填充虚假坐标）",
                                color = Color(0xFFFBBF24),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                if (antiTamperMode) {
                    Text(
                        "当前处于「外业防篡改锁定模式」，真实授时 (${loc.ntpSource})、实测坐标、地点名称与详细地址已全部锁定禁止手改。",
                        color = Color(0xFF34D399),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                OutlinedTextField(
                    value = poiInput,
                    onValueChange = { poiInput = it },
                    enabled = !antiTamperMode,
                    label = { Text("地点简称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (!antiTamperMode) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val nextStation = CoordinateConverter.incrementStationLabel(poiInput.ifBlank { loc.shortPoi })
                                poiInput = nextStation
                                Toast.makeText(context, "已顺延桩号：$nextStation", Toast.LENGTH_SHORT).show()
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("桩号 +1", fontSize = 11.5.sp, color = Color(0xFF38BDF8), fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = {
                                val trimmed = poiInput.trim()
                                if (trimmed.isNotBlank()) {
                                    onSaveCustomPoi(trimmed)
                                    Toast.makeText(context, "已收藏常用点位：$trimmed", Toast.LENGTH_SHORT).show()
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("+ 收藏点位", fontSize = 11.5.sp, color = Color(0xFF34D399), fontWeight = FontWeight.Bold)
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        customPois.forEach { fav ->
                            InputChip(
                                selected = poiInput.trim() == fav,
                                onClick = { poiInput = fav },
                                label = { Text("★ $fav", fontSize = 11.sp) },
                                trailingIcon = {
                                    Text(
                                        "✕",
                                        fontSize = 11.sp,
                                        color = Color(0xFFF87171),
                                        modifier = Modifier
                                            .clickable { onDeleteCustomPoi(fav) }
                                            .padding(horizontal = 2.dp)
                                    )
                                }
                            )
                        }
                        val combinedTags = (loc.nearbyPois + QUICK_POI_TAGS)
                            .filterNot { customPois.contains(it) }
                            .distinct()
                        combinedTags.forEach { tag ->
                            SuggestionChip(
                                onClick = { poiInput = tag },
                                label = { Text(tag, fontSize = 11.sp) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = addrInput,
                    onValueChange = { addrInput = it },
                    enabled = !antiTamperMode,
                    label = { Text("详细结构化地址") },
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = manualLatInput,
                        onValueChange = { manualLatInput = it; validationError = null },
                        enabled = !antiTamperMode,
                        label = { Text("高德纬度 GCJ-02") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = manualLonInput,
                        onValueChange = { manualLonInput = it; validationError = null },
                        enabled = !antiTamperMode,
                        label = { Text("高德经度 GCJ-02") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                validationError?.let { err ->
                    Text(err, color = Color(0xFFF87171), fontSize = 11.5.sp)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            locationManager.setCustomLocationText(null, null)
                            locationManager.restoreRealGpsCoordinates(clearCustomText = true)
                            locationManager.startHighFrequencyUpdates(forceRestart = true)
                            if (loc.rawGcjLat != 0.0 || loc.rawGcjLon != 0.0) {
                                manualLatInput = String.format(Locale.US, "%.6f", loc.rawGcjLat)
                                manualLonInput = String.format(Locale.US, "%.6f", loc.rawGcjLon)
                            }
                            Toast.makeText(context, "已恢复手机硬件真实 GPS 与自动逆地理", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (loc.isManualCoord) "恢复真GPS" else "刷新真GPS", fontSize = 12.sp)
                    }
                    Button(
                        enabled = loc.hasValidCoordinates() || (manualLatInput.toDoubleOrNull() != null && manualLonInput.toDoubleOrNull() != null),
                        onClick = {
                            val targetLat = manualLatInput.trim().toDoubleOrNull() ?: loc.gcjLat
                            val targetLon = manualLonInput.trim().toDoubleOrNull() ?: loc.gcjLon
                            AmapLauncher.jumpToAmapMarker(context, targetLat, targetLon, poiInput.ifBlank { loc.shortPoi })
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("跳高德核验", fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            if (!antiTamperMode) {
                Button(onClick = {
                    val latTxt = manualLatInput.trim()
                    val lonTxt = manualLonInput.trim()
                    if (latTxt.isNotEmpty() || lonTxt.isNotEmpty()) {
                        val newLat = latTxt.toDoubleOrNull()
                        val newLon = lonTxt.toDoubleOrNull()
                        if (newLat == null || newLon == null || newLat !in -90.0..90.0 || newLon !in -180.0..180.0) {
                            validationError = "请输入有效的经纬度数值（纬度 -90~90，经度 -180~180）"
                            return@Button
                        }
                        if (newLat != loc.gcjLat || newLon != loc.gcjLon) {
                            locationManager.updateManualCoordinates(newLat, newLon)
                        }
                    }
                    locationManager.setCustomLocationText(poiInput.trim().ifBlank { null }, addrInput.trim().ifBlank { null })
                    onDismiss()
                }) {
                    Text("应用修改")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}

/**
 * Camera Engine & Settings Dialog (v9.0.0)
 */
@Composable
fun CameraSettingsDialog(
    captureMode: Int,
    onCaptureModeChange: (Int) -> Unit,
    aspectMode: String = "full",
    onAspectModeChange: (String) -> Unit = {},
    styleTemplate: Int,
    showMiniMap: Boolean,
    onShowMiniMapChange: (Boolean) -> Unit,
    antiTamperMode: Boolean,
    onAntiTamperModeChange: (Boolean) -> Unit,
    showQrCode: Boolean,
    onShowQrCodeChange: (Boolean) -> Unit,
    coordSystem: String,
    onCoordSystemChange: (String) -> Unit,
    asyncOptimal: Boolean,
    onAsyncOptimalChange: (Boolean) -> Unit,
    accuracyThreshold: Int,
    onAccuracyThresholdChange: (Int) -> Unit,
    keepCleanOriginal: Boolean,
    onKeepCleanOriginalChange: (Boolean) -> Unit,
    showGridLines: Boolean,
    onShowGridLinesChange: (Boolean) -> Unit,
    bottomRight: Boolean,
    onBottomRightChange: (Boolean) -> Unit,
    photoCount: Int,
    onExportCsvLedger: () -> Unit,
    onDismiss: () -> Unit
) {
    val supportsMiniMap = styleTemplate in listOf(1, 2)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0F172A),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GearVectorIcon()
                Text("相机引擎与定位设置 (v2.5.1)", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.5.sp)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("核心拍摄引擎模式", color = Color(0xFF38BDF8), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    CompactToggleChip("光学拍照 (ISP高清)", captureMode == 1, Modifier.weight(1f)) { onCaptureModeChange(1) }
                    CompactToggleChip("极速截屏 (0ms抓拍)", captureMode == 0, Modifier.weight(1f)) { onCaptureModeChange(0) }
                }
                Text(
                    text = if (captureMode == 1) {
                        "调用硬件 ImageCapture 拍照（2560px 高清、自动测光与多帧降噪）"
                    } else {
                        "直接定格取景框画面（0ms 零快门延迟、文件轻量，适合移动抓拍）"
                    },
                    color = Color(0xFF94A3B8),
                    fontSize = 11.sp
                )

                Text("照片画幅比例", color = Color(0xFF38BDF8), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    CompactToggleChip("全屏自适应", aspectMode != "3:4", Modifier.weight(1f)) { onAspectModeChange("full") }
                    CompactToggleChip("工程 3:4 标准", aspectMode == "3:4", Modifier.weight(1f)) { onAspectModeChange("3:4") }
                }

                WatermarkToggleRow(
                    label = if (supportsMiniMap) "160×160 高德矢量缩略地图" else "高德矢量缩略地图（仅模板 2/3 支持）",
                    checked = showMiniMap && supportsMiniMap,
                    enabled = supportsMiniMap,
                    onCheckedChange = onShowMiniMapChange
                )
                WatermarkToggleRow(
                    label = "外业防篡改锁定模式 (NTP真时 + SHA-256 + 图像指纹)",
                    checked = antiTamperMode,
                    onCheckedChange = onAntiTamperModeChange
                )
                WatermarkToggleRow("水印内嵌高德定位二维码", showQrCode, onCheckedChange = onShowQrCodeChange)

                Text("水印显示坐标系（扫码跳高德恒定零偏差）", color = Color(0xFF38BDF8), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    CompactToggleChip("WGS-84", coordSystem == "WGS-84", Modifier.weight(1f)) { onCoordSystemChange("WGS-84") }
                    CompactToggleChip("CGCS2000", coordSystem == "CGCS2000", Modifier.weight(1f)) { onCoordSystemChange("CGCS2000") }
                    CompactToggleChip("GCJ-02", coordSystem == "GCJ-02", Modifier.weight(1f)) { onCoordSystemChange("GCJ-02") }
                }

                WatermarkToggleRow("弱信号拍照等待收敛（最多 1.1s，默认关闭）", asyncOptimal, onCheckedChange = onAsyncOptimalChange)
                if (asyncOptimal) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("收敛精度阈值", color = Color(0xFF94A3B8), fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(5, 10, 20).forEach { th ->
                                CompactToggleChip("≤${th}m", accuracyThreshold == th) { onAccuracyThresholdChange(th) }
                            }
                        }
                    }
                }
                WatermarkToggleRow("同时保存无水印纯净原图到系统相册", keepCleanOriginal, onCheckedChange = onKeepCleanOriginalChange)
                WatermarkToggleRow("取景框显示九宫格构图辅助线", showGridLines, onCheckedChange = onShowGridLinesChange)
                if (styleTemplate in listOf(1, 2, 4, 5, 6, 7)) {
                    WatermarkToggleRow("卡片水印靠右下角对齐", bottomRight, onCheckedChange = onBottomRightChange)
                }

                if (photoCount > 0) {
                    OutlinedButton(
                        onClick = onExportCsvLedger,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ExportCsvVectorIcon(modifier = Modifier.size(16.dp))
                            Text("导出工程台账 CSV（共 $photoCount 条记录）", color = Color(0xFF38BDF8), fontSize = 12.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("确定") }
        }
    )
}

@Composable
fun DeletePhotosConfirmDialog(
    count: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0F172A),
        title = {
            Text(
                if (count > 1) "确认批量删除 $count 张照片" else "确认删除照片",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
        },
        text = {
            Text(
                "删除后将从应用相册与系统相册 (DCIM/Camera，含纯净原图) 中同步移除且不可恢复，是否确认？",
                color = Color(0xFFCBD5E1),
                fontSize = 13.sp
            )
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                onClick = onConfirm
            ) {
                Text("确认删除", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
fun ResetWatermarkConfirmDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0F172A),
        title = { Text("确认重置水印设置", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Text("将恢复默认水印模板、主题色、字体大小与显示开关，是否确认重置？", color = Color(0xFFCBD5E1), fontSize = 13.sp)
        },
        confirmButton = {
            Button(onClick = onConfirm) { Text("确认重置") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
