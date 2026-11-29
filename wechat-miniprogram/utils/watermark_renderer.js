/**
 * 极速高德水印相机 v2.5 · 独立离屏高清 Canvas 2D 水印渲染引擎
 * v2.5 升级：
 * 1. 支持 3 套水印质感主题：经典深色 (dark) / 清透浅白 (light) / 无框净字 (clean)
 * 2. 支持 3:4 中心画幅裁剪对齐，预览与成片比例严格一致
 * 3. 新增图文汇报长图拼图生成引擎 renderCollageReportToTempFile，支持 1~9 张外业汇总导出
 */

const {
  resolveDisplayCoordinates,
  formatCoords,
  computeAntiTamperHash,
  encodeQrMatrix,
  buildAmapJumpUrl,
  resolveWatermarkTheme
} = require('./coord_qr.js');

const MAX_EXPORT_EDGE = 2400;
const MIN_SHORT_EDGE = 1080;
const THUMB_WIDTH = 240;

let _renderLock = Promise.resolve();

function ellipsizeCanvasText(ctx, text, maxWidth) {
  const s = String(text || '');
  if (!s || maxWidth <= 0) return '';
  if (ctx.measureText(s).width <= maxWidth) return s;
  const ell = '...';
  const ellW = ctx.measureText(ell).width;
  let len = s.length;
  while (len > 1 && ctx.measureText(s.slice(0, len)).width + ellW > maxWidth) {
    len--;
  }
  return s.slice(0, len) + ell;
}

function wrapCanvasTextTwoLines(ctx, text, maxWidth) {
  const s = String(text || '');
  if (!s || maxWidth <= 0) return [];
  if (ctx.measureText(s).width <= maxWidth) return [s];
  let splitIdx = 1;
  while (splitIdx < s.length && ctx.measureText(s.slice(0, splitIdx + 1)).width <= maxWidth) {
    splitIdx++;
  }
  const line1 = s.slice(0, splitIdx);
  const rem = s.slice(splitIdx).trim();
  const line2 = ellipsizeCanvasText(ctx, rem, maxWidth);
  return [line1, line2];
}

function drawRoundedRect(ctx, x, y, w, h, r) {
  ctx.beginPath();
  if (ctx.roundRect) {
    ctx.roundRect(x, y, w, h, r);
  } else {
    const radius = Math.min(r, w / 2, h / 2);
    ctx.moveTo(x + radius, y);
    ctx.arcTo(x + w, y, x + w, y + h, radius);
    ctx.arcTo(x + w, y + h, x, y + h, radius);
    ctx.arcTo(x, y + h, x, y, radius);
    ctx.arcTo(x, y, x + w, y, radius);
    ctx.closePath();
  }
}

function hasValidCoords(cfg) {
  const lat = Number(cfg && cfg.gcjLat);
  const lon = Number(cfg && cfg.gcjLon);
  return (
    !isNaN(lat) &&
    !isNaN(lon) &&
    !(lat === 0 && lon === 0) &&
    Boolean(cfg.hasRealFix || cfg.isManualCoord || Math.abs(lat) > 0.0001 || Math.abs(lon) > 0.0001)
  );
}

function computeCropRectForAspect(srcW, srcH, aspectMode) {
  if (aspectMode !== '3:4') {
    return { sx: 0, sy: 0, sw: srcW, sh: srcH };
  }
  const isPortrait = srcH >= srcW;
  const targetRatio = isPortrait ? 3 / 4 : 4 / 3;
  const curRatio = srcW / Math.max(1, srcH);
  if (Math.abs(curRatio - targetRatio) < 0.025) {
    return { sx: 0, sy: 0, sw: srcW, sh: srcH };
  }
  if (curRatio > targetRatio) {
    const sw = Math.max(1, Math.round(srcH * targetRatio));
    const sx = Math.max(0, Math.round((srcW - sw) / 2));
    return { sx, sy: 0, sw, sh: srcH };
  }
  const sh = Math.max(1, Math.round(srcW / targetRatio));
  const sy = Math.max(0, Math.round((srcH - sh) / 2));
  return { sx: 0, sy, sw: srcW, sh };
}

/**
 * 在 Canvas 2D 上绘制 5 套水印模板（支持深色/清透白/无框主题）与高德定位码
 */
function drawCanvasWatermarkAndQr(ctx, w, h, cfg) {
  const isLandscape = w > h;
  const orientFactor = isLandscape ? 0.85 : 1.0;
  const scaleFactor = (Math.min(w, h) / 1080) * orientFactor;
  const fScale = (Number(cfg.fontScale) || 1.0) * scaleFactor;
  const validCoord = hasValidCoords(cfg);
  const resolved = validCoord
    ? resolveDisplayCoordinates(cfg.coordSys, cfg.gcjLat, cfg.gcjLon, cfg.wgsLat, cfg.wgsLon)
    : { lat: 0, lon: 0, tag: cfg.coordSys || 'WGS-84' };

  const coordOnly = validCoord ? formatCoords(resolved.lat, resolved.lon, cfg.useDms) : '定位校准中';
  const tagStr = validCoord && cfg.showCoordTag !== false ? ` [${resolved.tag}]` : '';
  const accStr = validCoord && cfg.showAccuracy !== false && cfg.accuracy ? ` ±${cfg.accuracy}m` : '';
  const coordLine = `${coordOnly}${tagStr}${accStr}`;

  const envParts = [];
  if (cfg.showEnv) {
    if (cfg.altitude !== undefined && cfg.altitude !== null && String(cfg.altitude).trim() !== '') {
      envParts.push(`海拔 ${cfg.altitude}m`);
    }
    if (cfg.azimuthText) {
      envParts.push(`方位 ${cfg.azimuthText}`);
    }
  }
  const envLine = envParts.join(' · ');

  const sigHash =
    cfg.antiTamperHash ||
    (validCoord ? computeAntiTamperHash(cfg.gcjLat, cfg.gcjLon, cfg.fullTs, cfg.shortPoi, cfg.note) : '');
  const timeBadge = cfg.retroSynced ? '补签授时' : (cfg.ntpSynced ? '权威授时' : '防伪锁定');
  const antiLine = cfg.antiTamperMode && sigHash
    ? `${timeBadge} · SHA256:${sigHash.slice(0, 12)}`
    : (cfg.offlinePending ? '离线拍摄 · 待联网补签授时' : '');

  const pal = resolveWatermarkTheme(cfg.cardTheme, cfg.bgAlphaMode, cfg.accentHex, cfg.antiTamperMode);
  const accentColor = pal.accent;
  const cardBg = pal.theme === 'dark' && cfg.cardBgRgba ? cfg.cardBgRgba : pal.cardBg;
  const isClean = pal.theme === 'clean';
  const isLight = pal.theme === 'light';

  const cleanPoi = cfg.shortPoi || '实拍点位';
  const weekPart = cfg.weekStr || (cfg.dateWeek ? cfg.dateWeek.split(' ')[1] : '') || '';
  const placeCardRight = Boolean(cfg.bottomRight && cfg.styleTemplate !== 0 && cfg.styleTemplate !== 3);
  const showQrNow = Boolean(cfg.showQr && validCoord);
  const landscapeCardCap = isLandscape ? Math.round(w * 0.56) : w;

  const applyShadow = () => {
    if (isLight && !isClean) {
      ctx.shadowColor = 'transparent';
      ctx.shadowBlur = 0;
      ctx.shadowOffsetX = 0;
      ctx.shadowOffsetY = 0;
      return;
    }
    ctx.shadowColor = 'rgba(0, 0, 0, 0.78)';
    ctx.shadowBlur = Math.round(10 * scaleFactor);
    ctx.shadowOffsetX = 0;
    ctx.shadowOffsetY = Math.round(2 * scaleFactor);
  };
  const clearShadow = () => {
    ctx.shadowColor = 'transparent';
    ctx.shadowBlur = 0;
    ctx.shadowOffsetX = 0;
    ctx.shadowOffsetY = 0;
  };

  if (cfg.styleTemplate === 0) {
    if (cfg.showBottomScrim === true) {
      const gradH = Math.round(360 * scaleFactor);
      const grad = ctx.createLinearGradient(0, h - gradH, 0, h);
      grad.addColorStop(0, 'rgba(0,0,0,0)');
      grad.addColorStop(1, 'rgba(0,0,0,0.58)');
      ctx.fillStyle = grad;
      ctx.fillRect(0, h - gradH, w, gradH);
    }

    const qrReserveRight = showQrNow ? Math.round(176 * scaleFactor) : Math.round(28 * scaleFactor);
    const leftMargin = Math.round(28 * scaleFactor);
    const safeZoneW = w - leftMargin - qrReserveRight;
    const cx = showQrNow ? leftMargin + safeZoneW / 2 : w / 2;
    const maxLineW = safeZoneW - Math.round(16 * scaleFactor);
    let curY = h - Math.round(40 * scaleFactor);

    ctx.save();
    ctx.shadowColor = 'rgba(0, 0, 0, 0.78)';
    ctx.shadowBlur = Math.round(10 * scaleFactor);
    ctx.shadowOffsetX = 0;
    ctx.shadowOffsetY = Math.round(2 * scaleFactor);

    if (antiLine) {
      ctx.font = `bold ${Math.round(20 * fScale)}px monospace`;
      ctx.fillStyle = cfg.offlinePending && !cfg.antiTamperMode ? '#fbbf24' : '#34d399';
      ctx.textAlign = 'center';
      ctx.fillText(ellipsizeCanvasText(ctx, antiLine, maxLineW), cx, curY);
      curY -= Math.round(34 * fScale);
    }
    if (cfg.showNote && cfg.note) {
      ctx.font = `bold ${Math.round(23 * fScale)}px sans-serif`;
      ctx.fillStyle = '#fde68a';
      ctx.textAlign = 'center';
      ctx.fillText(ellipsizeCanvasText(ctx, '备注：' + cfg.note, maxLineW), cx, curY);
      curY -= Math.round(35 * fScale);
    }
    if (envLine) {
      ctx.font = `bold ${Math.round(21 * fScale)}px monospace`;
      ctx.fillStyle = '#a7f3d0';
      ctx.textAlign = 'center';
      ctx.fillText(ellipsizeCanvasText(ctx, envLine, maxLineW), cx, curY);
      curY -= Math.round(33 * fScale);
    }
    if (cfg.showAddress && cfg.fullAddr) {
      ctx.font = `normal ${Math.round(22 * fScale)}px sans-serif`;
      ctx.fillStyle = '#e2e8f0';
      ctx.textAlign = 'center';
      ctx.fillText(ellipsizeCanvasText(ctx, cfg.fullAddr, maxLineW), cx, curY);
      curY -= Math.round(34 * fScale);
    }
    if (cfg.showCoords) {
      clearShadow();
      const coordFontPx = Math.round((cfg.useDms ? 20 : 23) * fScale);
      ctx.font = `bold ${coordFontPx}px monospace`;
      const clippedCoord = ellipsizeCanvasText(ctx, coordLine, maxLineW - 36 * scaleFactor);
      const tw = ctx.measureText(clippedCoord).width;
      if (!isClean) {
        ctx.fillStyle = cardBg;
        drawRoundedRect(
          ctx,
          cx - tw / 2 - 18 * scaleFactor,
          curY - 27 * scaleFactor,
          tw + 36 * scaleFactor,
          38 * scaleFactor,
          19 * scaleFactor
        );
        ctx.fill();
        ctx.strokeStyle = accentColor;
        ctx.lineWidth = 1.5 * scaleFactor;
        ctx.stroke();
      } else {
        ctx.shadowColor = 'rgba(0, 0, 0, 0.78)';
        ctx.shadowBlur = Math.round(10 * scaleFactor);
        ctx.shadowOffsetY = Math.round(2 * scaleFactor);
      }
      ctx.fillStyle = isClean ? '#ffffff' : accentColor;
      ctx.textAlign = 'center';
      ctx.fillText(clippedCoord, cx, curY);
      curY -= Math.round(48 * fScale);
      ctx.shadowColor = 'rgba(0, 0, 0, 0.78)';
      ctx.shadowBlur = Math.round(10 * scaleFactor);
      ctx.shadowOffsetY = Math.round(2 * scaleFactor);
    }
    if (cfg.showTime || cfg.showLoc) {
      ctx.font = `bold ${Math.round(30 * fScale)}px sans-serif`;
      ctx.fillStyle = '#ffffff';
      ctx.textAlign = 'center';
      const lineRaw = `${cfg.showTime ? (cfg.dateWeek || '') + '  ' : ''}${cfg.showLoc ? cleanPoi : ''}`;
      ctx.fillText(ellipsizeCanvasText(ctx, lineRaw.trim(), maxLineW), cx, curY);
      curY -= Math.round(56 * fScale);
    }
    if (cfg.showTime) {
      ctx.font = `300 ${Math.round(108 * fScale)}px sans-serif`;
      ctx.fillStyle = '#ffffff';
      ctx.textAlign = 'center';
      ctx.fillText(cfg.hm || '', cx, curY);
    }
    ctx.restore();
  } else if (cfg.styleTemplate === 1) {
    const margin = Math.round(28 * scaleFactor);
    const boxW = Math.min(
      w - margin * 2 - (showQrNow ? Math.round(162 * scaleFactor) : 0),
      isLandscape ? landscapeCardCap : Math.round((showQrNow ? 866 : 1024) * scaleFactor)
    );
    const boxLeft = placeCardRight ? w - boxW - margin : margin;
    const padX = Math.round(24 * scaleFactor);
    const padY = Math.round(18 * scaleFactor);
    const headerH = Math.round(44 * fScale);
    const lineGap = Math.round(36 * fScale);
    const textStartX = boxLeft + padX;
    const maxTextW = Math.max(120, boxW - padX * 2);

    const rowFontPx = Math.round((cfg.useDms ? 20 : 22) * fScale);
    ctx.font = `bold ${rowFontPx}px monospace`;
    const rows = [];
    if (cfg.showCoords) rows.push(['经纬', coordLine, accentColor]);
    if (cfg.showLoc) {
      const prefixW = ctx.measureText('点位：').width;
      const wrappedPoi = wrapCanvasTextTwoLines(ctx, cleanPoi, maxTextW - prefixW);
      if (wrappedPoi.length > 0) rows.push(['点位', wrappedPoi[0], pal.primaryText]);
      if (wrappedPoi.length > 1 && wrappedPoi[1]) rows.push(['续名', wrappedPoi[1], pal.secondaryText]);
    }
    if (cfg.showAddress && cfg.fullAddr) rows.push(['地址', cfg.fullAddr, pal.secondaryText]);
    if (envLine) rows.push(['环境', envLine, pal.envColor]);
    if (cfg.showTime) rows.push(['时间', `${cfg.fullTs} ${weekPart}`, pal.secondaryText]);
    if (cfg.showNote && cfg.note) rows.push(['备注', cfg.note, pal.noteColor]);
    if (cfg.antiTamperMode && sigHash) {
      rows.push(['防伪', `SHA256:${sigHash.slice(0, 12)} (${timeBadge})`, pal.antiColor]);
    } else if (cfg.offlinePending) {
      rows.push(['状态', '离线拍摄 · 待联网补签授时', '#f59e0b']);
    }

    const contentH = headerH + rows.length * lineGap;
    const boxH = padY * 2 + contentH;
    const boxTop = h - boxH - margin;

    ctx.save();
    if (!isClean) {
      ctx.fillStyle = cardBg;
      drawRoundedRect(ctx, boxLeft, boxTop, boxW, boxH, 18 * scaleFactor);
      ctx.fill();
      ctx.strokeStyle = pal.borderColor;
      ctx.lineWidth = (isLight ? 1.5 : 2) * scaleFactor;
      ctx.stroke();
    } else {
      applyShadow();
    }

    ctx.fillStyle = accentColor;
    ctx.fillRect(boxLeft + padX, boxTop + padY, 8 * scaleFactor, 26 * fScale);
    ctx.fillStyle = pal.primaryText;
    ctx.font = `bold ${Math.round(25 * fScale)}px sans-serif`;
    ctx.textAlign = 'left';
    const titleStr = `${cfg.customTitle || '现场点位核验'} · ${cfg.antiTamperMode ? timeBadge : resolved.tag}`;
    ctx.fillText(
      ellipsizeCanvasText(ctx, titleStr, boxW - padX * 2 - 24 * scaleFactor),
      boxLeft + padX + 18 * scaleFactor,
      boxTop + padY + 23 * fScale
    );

    ctx.strokeStyle = pal.dividerColor;
    ctx.lineWidth = 1.2 * scaleFactor;
    ctx.beginPath();
    ctx.moveTo(boxLeft + padX, boxTop + padY + headerH - 8 * scaleFactor);
    ctx.lineTo(boxLeft + boxW - padX, boxTop + padY + headerH - 8 * scaleFactor);
    ctx.stroke();

    ctx.font = `bold ${rowFontPx}px monospace`;
    ctx.textAlign = 'left';
    rows.forEach((r, idx) => {
      const y = boxTop + padY + headerH + (idx + 0.78) * lineGap;
      const prefix = r[0] + '：';
      ctx.fillStyle = pal.labelMuted;
      ctx.fillText(prefix, textStartX, y);
      const pw = ctx.measureText(prefix).width;
      ctx.fillStyle = r[2];
      ctx.fillText(ellipsizeCanvasText(ctx, r[1], maxTextW - pw), textStartX + pw, y);
    });
    ctx.restore();
  } else if (cfg.styleTemplate === 2) {
    const margin = Math.round(28 * scaleFactor);
    const boxW = Math.min(
      w - margin * 2 - (showQrNow ? Math.round(162 * scaleFactor) : 0),
      isLandscape ? landscapeCardCap : Math.round((showQrNow ? 866 : 1024) * scaleFactor)
    );
    const boxLeft = placeCardRight ? w - boxW - margin : margin;
    const hasFooter = Boolean(antiLine || (cfg.showNote && cfg.note) || (cfg.showAddress && cfg.fullAddr) || envLine);
    const boxH = Math.round((hasFooter ? 192 : 150) * fScale);
    const boxTop = h - boxH - margin;

    ctx.save();
    if (!isClean) {
      ctx.fillStyle = cardBg;
      drawRoundedRect(ctx, boxLeft, boxTop, boxW, boxH, 16 * scaleFactor);
      ctx.fill();

      ctx.fillStyle = pal.headerFill;
      drawRoundedRect(ctx, boxLeft, boxTop, boxW, Math.round(52 * fScale), 14 * scaleFactor);
      ctx.fill();

      ctx.strokeStyle = pal.borderColor;
      ctx.lineWidth = (isLight ? 1.5 : 2) * scaleFactor;
      drawRoundedRect(ctx, boxLeft, boxTop, boxW, boxH, 16 * scaleFactor);
      ctx.stroke();
    } else {
      applyShadow();
    }

    ctx.fillStyle = accentColor;
    const topFontPx = Math.round((cfg.useDms ? 20 : 22) * fScale);
    ctx.font = `bold ${topFontPx}px monospace`;
    ctx.textAlign = 'left';
    const topText = cfg.showCoords ? coordLine : `${cfg.customTitle || '经纬网格测绘'} · ${resolved.tag}`;
    ctx.fillText(
      ellipsizeCanvasText(ctx, topText, boxW - 32 * scaleFactor),
      boxLeft + 16 * scaleFactor,
      boxTop + Math.round(34 * fScale)
    );

    const midX = boxLeft + boxW * 0.48;
    const headerBottom = boxTop + Math.round(52 * fScale);
    const row2Bottom = boxTop + Math.round(140 * fScale);
    ctx.strokeStyle = pal.dividerColor;
    ctx.lineWidth = 1.2 * scaleFactor;
    ctx.beginPath();
    ctx.moveTo(boxLeft, headerBottom);
    ctx.lineTo(boxLeft + boxW, headerBottom);
    ctx.moveTo(midX, headerBottom);
    ctx.lineTo(midX, row2Bottom);
    if (hasFooter) {
      ctx.moveTo(boxLeft, row2Bottom);
      ctx.lineTo(boxLeft + boxW, row2Bottom);
    }
    ctx.stroke();

    ctx.fillStyle = pal.mutedText;
    ctx.font = `normal ${Math.round(18 * fScale)}px sans-serif`;
    ctx.fillText(`测绘点位 (${resolved.tag})`, boxLeft + 16 * scaleFactor, boxTop + Math.round(80 * fScale));
    ctx.fillText(`采样时间 (${weekPart})`, midX + 16 * scaleFactor, boxTop + Math.round(80 * fScale));

    ctx.fillStyle = pal.primaryText;
    ctx.font = `bold ${Math.round(23 * fScale)}px sans-serif`;
    ctx.fillText(
      ellipsizeCanvasText(ctx, cleanPoi, boxW * 0.48 - 28 * scaleFactor),
      boxLeft + 16 * scaleFactor,
      boxTop + Math.round(120 * fScale)
    );
    ctx.font = `bold ${Math.round(21 * fScale)}px monospace`;
    ctx.fillText(
      ellipsizeCanvasText(ctx, cfg.fullTs, boxW * 0.52 - 28 * scaleFactor),
      midX + 16 * scaleFactor,
      boxTop + Math.round(120 * fScale)
    );

    if (hasFooter) {
      ctx.fillStyle = cfg.antiTamperMode ? pal.antiColor : pal.noteColor;
      ctx.font = `normal ${Math.round(19.5 * fScale)}px sans-serif`;
      const footParts = [];
      if (antiLine) footParts.push(antiLine);
      if (cfg.showNote && cfg.note) footParts.push('备注：' + cfg.note);
      else if (cfg.showAddress && cfg.fullAddr) footParts.push(cfg.fullAddr);
      else if (envLine) footParts.push(envLine);
      ctx.fillText(
        ellipsizeCanvasText(ctx, footParts.join(' · '), boxW - 32 * scaleFactor),
        boxLeft + 16 * scaleFactor,
        boxTop + Math.round(172 * fScale)
      );
    }
    ctx.restore();
  } else if (cfg.styleTemplate === 3) {
    const barH = Math.round(114 * fScale);
    const barTop = h - barH;
    ctx.save();
    if (!isClean) {
      ctx.fillStyle = cardBg;
      ctx.fillRect(0, barTop, w, barH);
      ctx.strokeStyle = accentColor;
      ctx.lineWidth = 3 * scaleFactor;
      ctx.beginPath();
      ctx.moveTo(0, barTop);
      ctx.lineTo(w, barTop);
      ctx.stroke();
    } else {
      applyShadow();
    }

    ctx.textAlign = 'left';
    ctx.fillStyle = pal.primaryText;
    ctx.font = `bold ${Math.round(27 * fScale)}px sans-serif`;
    ctx.fillText(ellipsizeCanvasText(ctx, cleanPoi, w * 0.5), 26 * scaleFactor, barTop + Math.round(44 * fScale));

    if (cfg.showTime) {
      ctx.textAlign = 'right';
      ctx.fillStyle = pal.secondaryText;
      ctx.font = `bold ${Math.round(21 * fScale)}px monospace`;
      const cleanTimeStr = `${cfg.fullTs} ${weekPart}`.trim();
      ctx.fillText(ellipsizeCanvasText(ctx, cleanTimeStr, w * 0.46), w - 26 * scaleFactor, barTop + Math.round(44 * fScale));
    }

    ctx.textAlign = 'left';
    const rightNoteRaw =
      antiLine ||
      (cfg.showNote && cfg.note ? '备注：' + cfg.note : cfg.showAddress && cfg.fullAddr ? cfg.fullAddr : envLine);
    const maxCoordW = rightNoteRaw ? w * 0.64 : w - 52 * scaleFactor;

    if (cfg.showCoords) {
      ctx.fillStyle = accentColor;
      ctx.font = `bold ${Math.round((cfg.useDms ? 20.5 : 22.5) * fScale)}px monospace`;
      ctx.fillText(ellipsizeCanvasText(ctx, coordLine, maxCoordW), 26 * scaleFactor, barTop + Math.round(88 * fScale));
    }

    if (rightNoteRaw) {
      ctx.textAlign = 'right';
      ctx.fillStyle = antiLine ? pal.antiColor : pal.noteColor;
      ctx.font = `normal ${Math.round(20 * fScale)}px sans-serif`;
      ctx.fillText(ellipsizeCanvasText(ctx, rightNoteRaw, w * 0.34), w - 26 * scaleFactor, barTop + Math.round(88 * fScale));
    }
    ctx.restore();
  } else if (cfg.styleTemplate === 4) {
    const margin = Math.round(28 * scaleFactor);
    const boxW = Math.min(
      w - margin * 2 - (showQrNow ? Math.round(162 * scaleFactor) : 0),
      isLandscape ? landscapeCardCap : Math.round((showQrNow ? 866 : 1024) * scaleFactor)
    );
    const boxLeft = placeCardRight ? w - boxW - margin : margin;
    const rows = [];
    if (cfg.showCoords) rows.push(['经纬坐标', coordLine, accentColor]);
    if (cfg.showLoc) {
      const locVal = cfg.showAddress && cfg.fullAddr ? `${cleanPoi} · ${cfg.fullAddr}` : cleanPoi;
      rows.push(['实拍点位', locVal, pal.primaryText]);
    }
    if (cfg.showTime) rows.push(['记录时间', `${cfg.fullTs} ${weekPart}`, pal.primaryText]);
    if (envLine) rows.push(['高程方位', envLine, pal.envColor]);
    if (cfg.showNote && cfg.note) rows.push(['现场备注', cfg.note, pal.noteColor]);
    if (cfg.antiTamperMode && sigHash) {
      rows.push(['防伪签名', `SHA256:${sigHash.slice(0, 16)} (${timeBadge})`, pal.antiColor]);
    } else if (cfg.offlinePending) {
      rows.push(['授时状态', '离线待补签', '#f59e0b']);
    }

    const headerH = Math.round(44 * fScale);
    const rowH = Math.round(39 * fScale);
    const boxH = headerH + rows.length * rowH;
    const boxTop = h - boxH - margin;

    ctx.save();
    if (!isClean) {
      ctx.fillStyle = cardBg;
      drawRoundedRect(ctx, boxLeft, boxTop, boxW, boxH, 14 * scaleFactor);
      ctx.fill();
      ctx.fillStyle = pal.headerFill;
      drawRoundedRect(ctx, boxLeft, boxTop, boxW, headerH, 14 * scaleFactor);
      ctx.fill();
      ctx.strokeStyle = pal.borderColor;
      ctx.lineWidth = (isLight ? 1.5 : 2) * scaleFactor;
      drawRoundedRect(ctx, boxLeft, boxTop, boxW, boxH, 14 * scaleFactor);
      ctx.stroke();
    } else {
      applyShadow();
    }

    ctx.textAlign = 'left';
    ctx.fillStyle = pal.primaryText;
    ctx.font = `bold ${Math.round(23 * fScale)}px sans-serif`;
    const titleStr = `${cfg.customTitle || '外业定点巡检台账'} · ${cfg.antiTamperMode ? timeBadge : resolved.tag}`;
    ctx.fillText(
      ellipsizeCanvasText(ctx, titleStr, boxW - 28 * scaleFactor),
      boxLeft + 14 * scaleFactor,
      boxTop + Math.round(30 * fScale)
    );

    const colSplit = boxLeft + Math.round(130 * fScale);
    ctx.strokeStyle = pal.dividerColor;
    ctx.lineWidth = 1.2 * scaleFactor;
    ctx.beginPath();
    ctx.moveTo(boxLeft, boxTop + headerH);
    ctx.lineTo(boxLeft + boxW, boxTop + headerH);
    ctx.moveTo(colSplit, boxTop + headerH);
    ctx.lineTo(colSplit, boxTop + boxH);
    ctx.stroke();

    const maxValW = boxLeft + boxW - colSplit - 22 * scaleFactor;
    const valFontPx = Math.round((cfg.useDms ? 19.5 : 21) * fScale);
    ctx.font = `bold ${valFontPx}px monospace`;
    rows.forEach((r, idx) => {
      const ty = boxTop + headerH + idx * rowH;
      if (idx > 0) {
        ctx.beginPath();
        ctx.moveTo(boxLeft, ty);
        ctx.lineTo(boxLeft + boxW, ty);
        ctx.stroke();
      }
      ctx.fillStyle = accentColor;
      ctx.fillText(r[0], boxLeft + 14 * scaleFactor, ty + Math.round(rowH * 0.68));
      ctx.fillStyle = r[2];
      ctx.fillText(ellipsizeCanvasText(ctx, r[1], maxValW), colSplit + 12 * scaleFactor, ty + Math.round(rowH * 0.68));
    });
    ctx.restore();
  } else if (cfg.styleTemplate === 5) {
    // 模板 5：工地考勤打卡
    const margin = Math.round(28 * scaleFactor);
    const boxW = Math.min(
      w - margin * 2 - (showQrNow ? Math.round(162 * scaleFactor) : 0),
      isLandscape ? landscapeCardCap : Math.round((showQrNow ? 860 : 980) * scaleFactor)
    );
    const boxLeft = placeCardRight ? w - boxW - margin : margin;
    const padX = Math.round(22 * scaleFactor);
    const padY = Math.round(18 * scaleFactor);
    const topBarH = Math.round(66 * fScale);
    const lineGap = Math.round(34 * fScale);

    const rows = [];
    if (cfg.showLoc) rows.push(['地点', cleanPoi, pal.primaryText]);
    if (cfg.showCoords) rows.push(['坐标', coordLine, accentColor]);
    if (cfg.showAddress && cfg.fullAddr) rows.push(['地址', cfg.fullAddr, pal.secondaryText]);
    if (envLine) rows.push(['环境', envLine, pal.envColor]);
    if (cfg.showNote && cfg.note) rows.push(['备注', cfg.note, pal.noteColor]);
    if (antiLine) rows.push(['防伪', antiLine, pal.antiColor]);

    const boxH = padY * 2 + topBarH + Math.max(1, rows.length) * lineGap;
    const boxTop = h - boxH - margin;

    ctx.save();
    if (!isClean) {
      ctx.fillStyle = cardBg;
      drawRoundedRect(ctx, boxLeft, boxTop, boxW, boxH, 18 * scaleFactor);
      ctx.fill();
      ctx.strokeStyle = pal.borderColor;
      ctx.lineWidth = (isLight ? 1.5 : 2) * scaleFactor;
      ctx.stroke();
    } else {
      applyShadow();
    }

    // Badge "打卡"
    const badgeW = Math.round(76 * fScale);
    const badgeH = Math.round(40 * fScale);
    ctx.fillStyle = accentColor;
    drawRoundedRect(ctx, boxLeft + padX, boxTop + padY + 4 * scaleFactor, badgeW, badgeH, 10 * scaleFactor);
    ctx.fill();
    ctx.fillStyle = '#0f172a';
    ctx.font = `bold ${Math.round(22 * fScale)}px sans-serif`;
    ctx.textAlign = 'center';
    ctx.fillText('打卡', boxLeft + padX + badgeW / 2, boxTop + padY + Math.round(32 * fScale));

    let clockOffsetX = boxLeft + padX + badgeW + 14 * scaleFactor;
    ctx.textAlign = 'left';
    if (cfg.showTime) {
      ctx.fillStyle = pal.primaryText;
      ctx.font = `bold ${Math.round(46 * fScale)}px monospace`;
      const hmStr = cfg.hm || '09:00';
      ctx.fillText(hmStr, clockOffsetX, boxTop + padY + Math.round(42 * fScale));
      clockOffsetX += ctx.measureText(hmStr).width + 16 * scaleFactor;
    }

    const remW = Math.max(80, boxLeft + boxW - padX - clockOffsetX);
    if (cfg.showTime) {
      ctx.fillStyle = pal.secondaryText;
      ctx.font = `bold ${Math.round(20 * fScale)}px sans-serif`;
      ctx.fillText(ellipsizeCanvasText(ctx, cfg.dateWeek || '', remW), clockOffsetX, boxTop + padY + Math.round(21 * fScale));
    }
    ctx.fillStyle = accentColor;
    ctx.font = `bold ${Math.round(18.5 * fScale)}px sans-serif`;
    ctx.fillText(ellipsizeCanvasText(ctx, cfg.customTitle || '现场考勤打卡', remW), clockOffsetX, boxTop + padY + Math.round(45 * fScale));

    ctx.strokeStyle = pal.dividerColor;
    ctx.lineWidth = 1.2 * scaleFactor;
    ctx.beginPath();
    ctx.moveTo(boxLeft + padX, boxTop + padY + topBarH - 8 * scaleFactor);
    ctx.lineTo(boxLeft + boxW - padX, boxTop + padY + topBarH - 8 * scaleFactor);
    ctx.stroke();

    const rowFontPx = Math.round((cfg.useDms ? 19.5 : 21) * fScale);
    ctx.font = `bold ${rowFontPx}px monospace`;
    const maxTextW = Math.max(120, boxW - padX * 2);
    rows.forEach((r, idx) => {
      const y = boxTop + padY + topBarH + (idx + 0.78) * lineGap;
      const prefix = r[0] + '：';
      ctx.fillStyle = pal.labelMuted;
      ctx.fillText(prefix, boxLeft + padX, y);
      const pw = ctx.measureText(prefix).width;
      ctx.fillStyle = r[2];
      ctx.fillText(ellipsizeCanvasText(ctx, r[1], maxTextW - pw), boxLeft + padX + pw, y);
    });
    ctx.restore();
  } else if (cfg.styleTemplate === 6) {
    // 模板 6：执法取证双框核验单
    const margin = Math.round(28 * scaleFactor);
    const boxW = Math.min(
      w - margin * 2 - (showQrNow ? Math.round(162 * scaleFactor) : 0),
      isLandscape ? landscapeCardCap : Math.round((showQrNow ? 866 : 1000) * scaleFactor)
    );
    const boxLeft = placeCardRight ? w - boxW - margin : margin;
    const padX = Math.round(20 * scaleFactor);
    const headerH = Math.round(50 * fScale);
    const lineGap = Math.round(34 * fScale);

    const rows = [];
    if (cfg.showTime) rows.push(['时间', `${cfg.fullTs} ${weekPart}`, pal.primaryText]);
    if (cfg.showCoords) rows.push(['经纬', coordLine, accentColor]);
    if (cfg.showLoc) rows.push(['地点', cfg.showAddress && cfg.fullAddr ? `${cleanPoi} · ${cfg.fullAddr}` : cleanPoi, pal.primaryText]);
    if (envLine) rows.push(['传感', envLine, pal.envColor]);
    if (cfg.showNote && cfg.note) rows.push(['事项', cfg.note, pal.noteColor]);
    if (antiLine) rows.push(['存证', antiLine, pal.antiColor]);

    const boxH = headerH + Math.max(1, rows.length) * lineGap + Math.round(22 * scaleFactor);
    const boxTop = h - boxH - margin;

    ctx.save();
    if (!isClean) {
      ctx.fillStyle = cardBg;
      drawRoundedRect(ctx, boxLeft, boxTop, boxW, boxH, 12 * scaleFactor);
      ctx.fill();
      ctx.fillStyle = pal.headerFill;
      drawRoundedRect(ctx, boxLeft, boxTop, boxW, headerH, 12 * scaleFactor);
      ctx.fill();
      ctx.strokeStyle = pal.borderColor;
      ctx.lineWidth = 2.4 * scaleFactor;
      drawRoundedRect(ctx, boxLeft, boxTop, boxW, boxH, 12 * scaleFactor);
      ctx.stroke();
    } else {
      applyShadow();
    }

    const sealText = cfg.antiTamperMode ? '防伪存证' : resolved.tag;
    const sealW = Math.round(108 * fScale);
    ctx.fillStyle = pal.primaryText;
    ctx.font = `bold ${Math.round(23.5 * fScale)}px sans-serif`;
    ctx.textAlign = 'left';
    ctx.fillText(
      ellipsizeCanvasText(ctx, cfg.customTitle || '现场执法取证', boxW - padX * 2 - sealW - 14 * scaleFactor),
      boxLeft + padX,
      boxTop + Math.round(33 * fScale)
    );

    const sealColor = cfg.antiTamperMode ? pal.antiColor : accentColor;
    ctx.strokeStyle = sealColor;
    ctx.lineWidth = 1.4 * scaleFactor;
    drawRoundedRect(ctx, boxLeft + boxW - padX - sealW, boxTop + Math.round(10 * fScale), sealW, Math.round(30 * fScale), 6 * scaleFactor);
    ctx.stroke();
    ctx.fillStyle = sealColor;
    ctx.font = `bold ${Math.round(17 * fScale)}px monospace`;
    ctx.textAlign = 'center';
    ctx.fillText(sealText, boxLeft + boxW - padX - sealW / 2, boxTop + Math.round(31 * fScale));

    ctx.textAlign = 'left';
    const rowFontPx = Math.round((cfg.useDms ? 19.5 : 21) * fScale);
    ctx.font = `bold ${rowFontPx}px monospace`;
    const maxTextW = Math.max(120, boxW - padX * 2);
    rows.forEach((r, idx) => {
      const y = boxTop + headerH + Math.round(8 * scaleFactor) + (idx + 0.72) * lineGap;
      const prefix = r[0] + '：';
      ctx.fillStyle = pal.labelMuted;
      ctx.fillText(prefix, boxLeft + padX, y);
      const pw = ctx.measureText(prefix).width;
      ctx.fillStyle = r[2];
      ctx.fillText(ellipsizeCanvasText(ctx, r[1], maxTextW - pw), boxLeft + padX + pw, y);
    });
    ctx.restore();
  } else {
    // 模板 7：极简角落角标
    const margin = Math.round(28 * scaleFactor);
    const maxW = Math.min(
      w - margin * 2 - (showQrNow ? Math.round(162 * scaleFactor) : 0),
      isLandscape ? landscapeCardCap : Math.round(780 * scaleFactor)
    );
    const padX = Math.round(18 * scaleFactor);
    const padY = Math.round(14 * scaleFactor);
    const barGap = Math.round(14 * scaleFactor);
    const lines = [];
    if (cfg.showLoc) lines.push({ text: cleanPoi, color: pal.primaryText, font: `bold ${Math.round(28 * fScale)}px sans-serif`, step: Math.round(36 * fScale) });
    if (cfg.showTime) lines.push({ text: `${cfg.fullTs} ${weekPart}`.trim(), color: pal.secondaryText, font: `bold ${Math.round(20.5 * fScale)}px monospace`, step: Math.round(30 * fScale) });
    if (cfg.showCoords) lines.push({ text: coordLine, color: accentColor, font: `bold ${Math.round((cfg.useDms ? 19 : 21) * fScale)}px monospace`, step: Math.round(30 * fScale) });
    if (cfg.showAddress && cfg.fullAddr) lines.push({ text: cfg.fullAddr, color: pal.secondaryText, font: `normal ${Math.round(19.5 * fScale)}px sans-serif`, step: Math.round(28 * fScale) });
    if (cfg.showNote && cfg.note) lines.push({ text: cfg.note, color: pal.noteColor, font: `bold ${Math.round(20 * fScale)}px sans-serif`, step: Math.round(28 * fScale) });
    if (antiLine) lines.push({ text: antiLine, color: pal.antiColor, font: `bold ${Math.round(19 * fScale)}px monospace`, step: Math.round(28 * fScale) });
    if (lines.length === 0) lines.push({ text: cleanPoi, color: pal.primaryText, font: `bold ${Math.round(26 * fScale)}px sans-serif`, step: Math.round(34 * fScale) });

    let contentW = 0;
    lines.forEach(l => {
      ctx.font = l.font;
      contentW = Math.max(contentW, ctx.measureText(l.text).width);
    });
    const boxW = Math.min(maxW, Math.round(contentW + padX * 2 + barGap + 8 * scaleFactor));
    const boxH = padY * 2 + lines.reduce((sum, l) => sum + l.step, 0);
    const boxLeft = placeCardRight ? w - boxW - margin : margin;
    const boxTop = h - boxH - margin;

    ctx.save();
    if (!isClean) {
      ctx.fillStyle = cardBg;
      drawRoundedRect(ctx, boxLeft, boxTop, boxW, boxH, 12 * scaleFactor);
      ctx.fill();
    } else {
      applyShadow();
    }
    ctx.fillStyle = accentColor;
    drawRoundedRect(ctx, boxLeft + padX, boxTop + padY, 6 * scaleFactor, boxH - padY * 2, 3 * scaleFactor);
    ctx.fill();

    let curY = boxTop + padY;
    const textX = boxLeft + padX + barGap;
    const availW = boxLeft + boxW - padX - textX;
    ctx.textAlign = 'left';
    lines.forEach(l => {
      curY += l.step * 0.78;
      ctx.font = l.font;
      ctx.fillStyle = l.color;
      ctx.fillText(ellipsizeCanvasText(ctx, l.text, availW), textX, curY);
      curY += l.step * 0.22;
    });
    ctx.restore();
  }

  if (showQrNow) {
    const qrUrl = buildAmapJumpUrl(cfg.gcjLat, cfg.gcjLon, cleanPoi, {
      enabled: cfg.antiTamperMode,
      timestamp: cfg.fullTs,
      signature: sigHash,
      note: cfg.note,
      ntpSynced: cfg.ntpSynced
    });
    const mat = encodeQrMatrix(qrUrl);
    const modules = mat.length;
    const qrBoxSize = Math.round(138 * scaleFactor);
    const labelH = Math.round(24 * scaleFactor);
    const totalH = qrBoxSize + labelH;
    const margin = Math.round(26 * scaleFactor);
    const boxLeft = placeCardRight ? margin : w - qrBoxSize - margin;
    const bottomOffset = cfg.styleTemplate === 3 ? Math.round(124 * fScale) : margin;
    const boxTop = h - totalH - bottomOffset;

    ctx.save();
    ctx.fillStyle = pal.qrBoxBg;
    drawRoundedRect(ctx, boxLeft, boxTop, qrBoxSize, totalH, 14 * scaleFactor);
    ctx.fill();
    ctx.strokeStyle = pal.qrLabelColor;
    ctx.lineWidth = (isLight || isClean ? 1.4 : 1.8) * scaleFactor;
    ctx.stroke();

    const pad = Math.round(7 * scaleFactor);
    const whiteSize = qrBoxSize - pad * 2;
    ctx.fillStyle = '#ffffff';
    drawRoundedRect(ctx, boxLeft + pad, boxTop + pad, whiteSize, whiteSize, 6 * scaleFactor);
    ctx.fill();

    const totalMods = modules + 8;
    const cell = whiteSize / totalMods;
    const sx = boxLeft + pad + cell * 4;
    const sy = boxTop + pad + cell * 4;
    ctx.fillStyle = '#111827';
    for (let r = 0; r < modules; r++) {
      for (let c = 0; c < modules; c++) {
        if (mat[r][c]) {
          ctx.fillRect(sx + c * cell, sy + r * cell, cell + 0.35, cell + 0.35);
        }
      }
    }
    ctx.fillStyle = pal.qrLabelColor;
    ctx.font = `bold ${Math.round(14.5 * scaleFactor)}px sans-serif`;
    ctx.textAlign = 'center';
    ctx.fillText(
      cfg.antiTamperMode ? '防伪定位' : '扫码导航',
      boxLeft + qrBoxSize / 2,
      boxTop + qrBoxSize + Math.round(16 * scaleFactor)
    );
    ctx.restore();
  }
}

function getImageInfoAsync(src) {
  return new Promise(resolve => {
    if (!src || typeof wx.getImageInfo !== 'function') {
      resolve(null);
      return;
    }
    wx.getImageInfo({
      src,
      success: res => {
        if (res && res.width > 0 && res.height > 0) {
          resolve({ width: res.width, height: res.height });
        } else {
          resolve(null);
        }
      },
      fail: () => resolve(null)
    });
  });
}

function computeSafeExportDimensions(naturalW, naturalH) {
  const nw = Math.max(1, Math.round(Number(naturalW) || 1080));
  const nh = Math.max(1, Math.round(Number(naturalH) || 1440));
  let w = nw;
  let h = nh;
  const longEdge = Math.max(w, h);
  if (longEdge > MAX_EXPORT_EDGE) {
    const ratio = MAX_EXPORT_EDGE / longEdge;
    w = Math.max(1, Math.round(w * ratio));
    h = Math.max(1, Math.round(h * ratio));
  } else if (Math.min(w, h) < MIN_SHORT_EDGE && longEdge < MAX_EXPORT_EDGE) {
    const upRatio = Math.min(MIN_SHORT_EDGE / Math.min(w, h), MAX_EXPORT_EDGE / longEdge);
    w = Math.max(1, Math.round(w * upRatio));
    h = Math.max(1, Math.round(h * upRatio));
  }
  return { w, h };
}

function createCanvasInstance(width, height, fallbackCanvas) {
  if (typeof wx.createOffscreenCanvas === 'function') {
    try {
      const offscreen = wx.createOffscreenCanvas({ type: '2d', width, height });
      if (offscreen && offscreen.getContext) {
        return { canvas: offscreen, isOffscreen: true };
      }
    } catch (e) {}
  }
  if (fallbackCanvas) {
    fallbackCanvas.width = width;
    fallbackCanvas.height = height;
    return { canvas: fallbackCanvas, isOffscreen: false };
  }
  return { canvas: null, isOffscreen: false };
}

function exportCanvasToJpg(canvas, width, height, quality) {
  return new Promise((resolve, reject) => {
    wx.canvasToTempFilePath({
      canvas,
      destWidth: width,
      destHeight: height,
      fileType: 'jpg',
      quality,
      success: res => {
        if (res && res.tempFilePath) {
          resolve(res.tempFilePath);
        } else {
          reject(new Error('导出图片路径为空'));
        }
      },
      fail: err => reject(new Error((err && err.errMsg) || '图片导出失败'))
    });
  });
}

function loadCanvasImage(canvas, src) {
  return new Promise((resolve, reject) => {
    const img = canvas.createImage();
    img.onload = () => resolve(img);
    img.onerror = () => reject(new Error('底图读取失败'));
    img.src = src;
  });
}

/**
 * 串行互斥执行水印合成，可选 3:4 画幅裁剪及同步导出 240px 缩略图
 */
function renderWatermarkToTempFile(rawImagePath, cfg, options) {
  const opts = options || {};
  const task = () =>
    (async () => {
      if (!rawImagePath) {
        throw new Error('缺少待合成原图路径');
      }

      const info = await getImageInfoAsync(rawImagePath);
      const rawW0 = (info && info.width) || 1080;
      const rawH0 = (info && info.height) || 1440;
      const orientDeg = cfg && (cfg.captureOrientDeg === 90 || cfg.captureOrientDeg === 270) ? cfg.captureOrientDeg : 0;
      const needsRot0 = rawW0 < rawH0 && orientDeg !== 0;
      const crop0 = computeCropRectForAspect(rawW0, rawH0, cfg && cfg.aspectMode);
      const preDims0 = computeSafeExportDimensions(crop0.sw, crop0.sh);
      const initW = needsRot0 ? preDims0.h : preDims0.w;
      const initH = needsRot0 ? preDims0.w : preDims0.h;

      let { canvas, isOffscreen } = createCanvasInstance(initW, initH, opts.fallbackCanvas);
      if (!canvas) {
        throw new Error('当前环境无法创建离屏画布');
      }

      let img = null;
      let thumbCanvas = null;
      try {
        img = await loadCanvasImage(canvas, rawImagePath);
        const natW = img.width || rawW0;
        const natH = img.height || rawH0;
        const needsRot = natW < natH && orientDeg !== 0;
        const crop = computeCropRectForAspect(natW, natH, cfg && cfg.aspectMode);
        const preDims = computeSafeExportDimensions(crop.sw, crop.sh);
        const w = needsRot ? preDims.h : preDims.w;
        const h = needsRot ? preDims.w : preDims.h;

        if (w !== canvas.width || h !== canvas.height) {
          if (isOffscreen) {
            try {
              canvas.width = 1;
              canvas.height = 1;
            } catch (e) {}
            const rebuilt = createCanvasInstance(w, h, opts.fallbackCanvas);
            canvas = rebuilt.canvas;
            isOffscreen = rebuilt.isOffscreen;
            img = await loadCanvasImage(canvas, rawImagePath);
          } else {
            canvas.width = w;
            canvas.height = h;
          }
        }

        const ctx = canvas.getContext('2d');
        ctx.clearRect(0, 0, w, h);
        if (needsRot) {
          ctx.save();
          if (orientDeg === 270) {
            ctx.translate(0, h);
            ctx.rotate(-Math.PI / 2);
          } else {
            ctx.translate(w, 0);
            ctx.rotate(Math.PI / 2);
          }
          ctx.drawImage(img, crop.sx, crop.sy, crop.sw, crop.sh, 0, 0, preDims.w, preDims.h);
          ctx.restore();
        } else {
          ctx.drawImage(img, crop.sx, crop.sy, crop.sw, crop.sh, 0, 0, w, h);
        }
        if (!cfg || !cfg.noWatermark) {
          drawCanvasWatermarkAndQr(ctx, w, h, cfg || {});
        }

        const quality = opts.quality || 0.92;
        const tempFilePath = await exportCanvasToJpg(canvas, w, h, quality);

        let thumbTempFilePath = '';
        if (opts.generateThumb) {
          try {
            const tw = THUMB_WIDTH;
            const th = Math.max(1, Math.round((h / w) * tw));
            const tWrap = createCanvasInstance(tw, th, null);
            thumbCanvas = tWrap.canvas;
            if (thumbCanvas) {
              const tCtx = thumbCanvas.getContext('2d');
              tCtx.clearRect(0, 0, tw, th);
              tCtx.drawImage(canvas, 0, 0, w, h, 0, 0, tw, th);
              thumbTempFilePath = await exportCanvasToJpg(thumbCanvas, tw, th, 0.78);
            } else {
              thumbTempFilePath = tempFilePath;
            }
          } catch (thumbErr) {
            thumbTempFilePath = tempFilePath;
          }
        }

        return {
          tempFilePath,
          thumbTempFilePath,
          width: w,
          height: h
        };
      } finally {
        if (img) {
          try {
            img.src = '';
          } catch (e) {}
        }
        if (isOffscreen && canvas) {
          try {
            canvas.width = 1;
            canvas.height = 1;
          } catch (e) {}
        }
        if (thumbCanvas && thumbCanvas !== canvas) {
          try {
            thumbCanvas.width = 1;
            thumbCanvas.height = 1;
          } catch (e) {}
        }
      }
    })();

  const next = _renderLock.then(task, task);
  _renderLock = next.catch(() => {});
  return next;
}

/**
 * 串行生成最多 9 张外业图文汇报拼接长图，返回临时文件路径
 */
function renderCollageReportToTempFile(photos, options) {
  const opts = options || {};
  const list = (Array.isArray(photos) ? photos : []).slice(0, 9);
  const task = () =>
    (async () => {
      if (list.length === 0) {
        throw new Error('请先选择至少一张照片');
      }
      const w = 1080;
      const headerH = 148;
      const rowH = 264;
      const rowGap = 22;
      const padX = 36;
      const footerH = 74;
      const h = Math.min(3400, headerH + list.length * (rowH + rowGap) + footerH);

      const { canvas, isOffscreen } = createCanvasInstance(w, h, opts.fallbackCanvas);
      if (!canvas) {
        throw new Error('当前环境无法创建拼接画布');
      }

      try {
        const ctx = canvas.getContext('2d');
        ctx.fillStyle = '#f5f6f8';
        ctx.fillRect(0, 0, w, h);

        ctx.fillStyle = '#ffffff';
        drawRoundedRect(ctx, padX, 26, w - padX * 2, 102, 22);
        ctx.fill();
        ctx.fillStyle = '#2563eb';
        ctx.fillRect(padX + 22, 48, 8, 56);

        ctx.textAlign = 'left';
        ctx.fillStyle = '#111827';
        ctx.font = 'bold 34px sans-serif';
        ctx.fillText(opts.title || '外业实拍图文汇报台账', padX + 46, 74);
        ctx.fillStyle = '#6b7280';
        ctx.font = 'normal 22px sans-serif';
        ctx.fillText(`共 ${list.length} 处实拍点位 · 极速高德水印相机 v2.5.1`, padX + 46, 110);

        for (let i = 0; i < list.length; i++) {
          const item = list[i] || {};
          const c = item.cfg || {};
          const top = headerH + i * (rowH + rowGap);

          ctx.fillStyle = '#ffffff';
          drawRoundedRect(ctx, padX, top, w - padX * 2, rowH, 22);
          ctx.fill();
          ctx.strokeStyle = '#eaedf2';
          ctx.lineWidth = 2;
          ctx.stroke();

          const thumbX = padX + 20;
          const thumbY = top + 20;
          const thumbW = 224;
          const thumbH = 224;
          const srcPath = item.wmPath || item.thumbPath || item.rawPath || '';
          ctx.fillStyle = '#e5e7eb';
          drawRoundedRect(ctx, thumbX, thumbY, thumbW, thumbH, 16);
          ctx.fill();

          if (srcPath) {
            let thumbImg = null;
            try {
              thumbImg = await loadCanvasImage(canvas, srcPath);
              ctx.save();
              drawRoundedRect(ctx, thumbX, thumbY, thumbW, thumbH, 16);
              ctx.clip();
              const iw = thumbImg.width || thumbW;
              const ih = thumbImg.height || thumbH;
              const scale = Math.max(thumbW / iw, thumbH / ih);
              const dw = iw * scale;
              const dh = ih * scale;
              ctx.drawImage(thumbImg, thumbX + (thumbW - dw) / 2, thumbY + (thumbH - dh) / 2, dw, dh);
              ctx.restore();
            } catch (e) {
            } finally {
              if (thumbImg) {
                try { thumbImg.src = ''; } catch (e2) {}
              }
            }
          }

          const infoX = thumbX + thumbW + 24;
          const infoW = w - padX - infoX - 20;

          ctx.fillStyle = '#eff6ff';
          drawRoundedRect(ctx, infoX, thumbY + 4, 62, 34, 17);
          ctx.fill();
          ctx.fillStyle = '#2563eb';
          ctx.font = 'bold 20px sans-serif';
          ctx.textAlign = 'center';
          ctx.fillText(`#${i + 1}`, infoX + 31, thumbY + 28);

          ctx.textAlign = 'left';
          ctx.fillStyle = '#111827';
          ctx.font = 'bold 28px sans-serif';
          ctx.fillText(ellipsizeCanvasText(ctx, c.shortPoi || '实拍点位', infoW - 76), infoX + 74, thumbY + 30);

          ctx.fillStyle = '#4b5563';
          ctx.font = 'normal 21px monospace';
          ctx.fillText(`时间：${c.fullTs || '-'}`, infoX, thumbY + 76);

          ctx.fillStyle = '#0284c7';
          ctx.font = 'bold 21px monospace';
          ctx.fillText(`GCJ-02：${c.gcjLat || 0}°N, ${c.gcjLon || 0}°E`, infoX, thumbY + 114);

          ctx.fillStyle = '#374151';
          ctx.font = 'normal 20px monospace';
          ctx.fillText(`WGS-84：${c.wgsLat || 0}°N, ${c.wgsLon || 0}°E`, infoX, thumbY + 148);

          if (c.fullAddr) {
            ctx.fillStyle = '#6b7280';
            ctx.font = 'normal 20px sans-serif';
            ctx.fillText(ellipsizeCanvasText(ctx, `地址：${c.fullAddr}`, infoW), infoX, thumbY + 184);
          }
          if (c.note) {
            ctx.fillStyle = '#b45309';
            ctx.font = 'bold 20px sans-serif';
            ctx.fillText(ellipsizeCanvasText(ctx, `备注：${c.note}`, infoW), infoX, thumbY + 216);
          }
        }

        ctx.fillStyle = '#9ca3af';
        ctx.font = 'normal 20px sans-serif';
        ctx.textAlign = 'center';
        ctx.fillText('由 极速高德水印相机 v2.5.1 生成 · 零偏差三坐标系图文台账', w / 2, h - 26);

        const tempFilePath = await exportCanvasToJpg(canvas, w, h, 0.9);
        return { tempFilePath, width: w, height: h };
      } finally {
        if (isOffscreen && canvas) {
          try {
            canvas.width = 1;
            canvas.height = 1;
          } catch (e) {}
        }
      }
    })();

  const next = _renderLock.then(task, task);
  _renderLock = next.catch(() => {});
  return next;
}

module.exports = {
  MAX_EXPORT_EDGE,
  THUMB_WIDTH,
  getImageInfoAsync,
  computeSafeExportDimensions,
  createCanvasInstance,
  loadCanvasImage,
  exportCanvasToJpg,
  drawCanvasWatermarkAndQr,
  renderWatermarkToTempFile,
  renderCollageReportToTempFile
};
