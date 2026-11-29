/**
 * 极速高德水印相机 v2.5 · 实时水印预览独立组件 (<watermark-overlay>)
 * - 支持深色 (dark) / 清透浅白 (light) / 无框净字 (clean) 三套质感主题
 * - 支持传入 fixedFullTs 等固定时间戳，在相册详情页无损重绘实时预览历史照片时间
 */

const {
  resolveDisplayCoordinates,
  formatCoords,
  getTimeStrings,
  computeAntiTamperHash,
  canSignAntiTamper,
  resolveWatermarkTheme
} = require('../../utils/coord_qr.js');

Component({
  properties: {
    active: { type: Boolean, value: true },
    styleTemplate: { type: Number, value: 0 },
    cardTheme: { type: String, value: 'dark' },
    bgAlphaMode: { type: Number, value: 1 },
    showBottomScrim: { type: Boolean, value: false },
    customTitle: { type: String, value: '现场点位核验' },
    coordSys: { type: String, value: 'WGS-84' },
    useDms: { type: Boolean, value: false },
    accentHex: { type: String, value: '#38bdf8' },
    fontScale: { type: Number, value: 1 },
    cardBgRgba: { type: String, value: 'rgba(11, 19, 43, 0.84)' },
    gcjLat: { type: Number, value: 0 },
    gcjLon: { type: Number, value: 0 },
    wgsLat: { type: Number, value: 0 },
    wgsLon: { type: Number, value: 0 },
    hasRealFix: { type: Boolean, value: false },
    isManualCoord: { type: Boolean, value: false },
    accuracy: { type: String, value: '' },
    altitude: { type: String, value: '' },
    azimuthText: { type: String, value: '' },
    shortPoi: { type: String, value: '实拍点位' },
    fullAddr: { type: String, value: '' },
    note: { type: String, value: '' },
    showQr: { type: Boolean, value: true },
    bottomRight: { type: Boolean, value: false },
    antiTamperMode: { type: Boolean, value: false },
    ntpSynced: { type: Boolean, value: false },
    ntpOffsetMs: { type: Number, value: 0 },
    deviceOrientation: { type: Number, value: 0 }, // 0=竖屏, 270=左横(逆时针90°), 90=右横(顺时针90°)
    stageWidthPx: { type: Number, value: 0 },
    stageHeightPx: { type: Number, value: 0 },
    showTime: { type: Boolean, value: true },
    showLoc: { type: Boolean, value: true },
    showCoords: { type: Boolean, value: true },
    showCoordTag: { type: Boolean, value: true },
    showAccuracy: { type: Boolean, value: true },
    showAddress: { type: Boolean, value: false },
    showNote: { type: Boolean, value: true },
    showEnv: { type: Boolean, value: false },
    fixedTimeHm: { type: String, value: '' },
    fixedTimeHms: { type: String, value: '' },
    fixedDateOnlyStr: { type: String, value: '' },
    fixedWeekStr: { type: String, value: '' },
    fixedDateWeek: { type: String, value: '' },
    fixedFullTs: { type: String, value: '' }
  },

  data: {
    timeHm: '--:--',
    timeHms: '--:--:--',
    dateOnlyStr: '',
    weekStr: '',
    dateWeek: '',
    fullTs: '',
    hasValidCoord: false,
    liveCoordOnlyStr: '定位校准中...',
    liveCoordStr: '定位校准中...',
    liveEnvStr: '',
    liveAntiTamperShort: '',
    resolvedCardBg: 'rgba(11, 19, 43, 0.84)',
    resolvedBorder: '#38bdf8',
    resolvedAccent: '#38bdf8',
    resolvedOnAccentText: '#0f172a',
    resolvedTextPrimary: '#ffffff',
    resolvedTextSecondary: '#e2e8f0',
    resolvedTextMuted: '#94a3b8',
    resolvedNoteColor: '#fde68a',
    resolvedEnvColor: '#a7f3d0',
    resolvedAntiColor: '#34d399',
    resolvedDivider: 'rgba(255, 255, 255, 0.16)',
    resolvedHeaderFill: 'rgba(56, 189, 248, 0.22)',
    resolvedQrBg: 'rgba(11, 19, 43, 0.92)',
    resolvedQrText: '#38bdf8',
    resolvedShadow: '0 2rpx 8rpx rgba(0, 0, 0, 0.78)',
    isCleanTheme: false,
    isLandscapeActive: false,
    overlayBoxStyle: ''
  },

  lifetimes: {
    attached() {
      this._refreshAll();
      if (this.data.active && !this.data.fixedFullTs) {
        this._startClock();
      }
    },
    detached() {
      this._stopClock();
    }
  },

  observers: {
    'active, fixedFullTs'(activeVal, fixedTs) {
      if (activeVal && !fixedTs) {
        this._refreshClock(true);
        this._startClock();
      } else {
        this._stopClock();
        this._refreshAll();
      }
    },
    'coordSys, useDms, gcjLat, gcjLon, wgsLat, wgsLon, accuracy, altitude, azimuthText, showCoordTag, showAccuracy, showEnv, shortPoi, note, antiTamperMode, hasRealFix, isManualCoord, ntpOffsetMs, cardTheme, bgAlphaMode, accentHex, cardBgRgba, deviceOrientation, stageWidthPx, stageHeightPx, fixedTimeHm, fixedTimeHms, fixedDateOnlyStr, fixedWeekStr, fixedDateWeek, fixedFullTs'() {
      this._refreshAll();
    }
  },

  methods: {
    _startClock() {
      if (this._timer || this.data.fixedFullTs) return;
      this._timer = setInterval(() => {
        this._refreshClock(false);
      }, 1000);
    },

    _stopClock() {
      if (this._timer) {
        clearInterval(this._timer);
        this._timer = null;
      }
    },

    _computeSig(fullTs) {
      if (!this.data.antiTamperMode) return '';
      if (!canSignAntiTamper(this.data.hasRealFix, this.data.gcjLat, this.data.gcjLon)) {
        return '待真实GPS定位';
      }
      return computeAntiTamperHash(
        this.data.gcjLat,
        this.data.gcjLon,
        fullTs,
        this.data.shortPoi,
        this.data.note
      ).slice(0, 12);
    },

    _buildEnvStr() {
      if (!this.data.showEnv) return '';
      const parts = [];
      if (this.data.altitude !== '' && this.data.altitude !== null && this.data.altitude !== undefined) {
        parts.push(`海拔 ${this.data.altitude}m`);
      }
      if (this.data.azimuthText) {
        parts.push(`方位 ${this.data.azimuthText}`);
      }
      return parts.join(' · ');
    },

    _refreshAll() {
      const hasFixed = Boolean(this.data.fixedFullTs || this.data.fixedTimeHm);
      const t = hasFixed
        ? {
            hm: this.data.fixedTimeHm || '09:00',
            hms: this.data.fixedTimeHms || `${this.data.fixedTimeHm || '09:00'}:00`,
            datePart: this.data.fixedDateOnlyStr || '',
            weekStr: this.data.fixedWeekStr || '',
            dateWeek: this.data.fixedDateWeek || '',
            fullTs: this.data.fixedFullTs || ''
          }
        : getTimeStrings(this.data.ntpOffsetMs);

      const validCoord = Boolean(
        (this.data.hasRealFix || this.data.isManualCoord) &&
        !(Number(this.data.gcjLat) === 0 && Number(this.data.gcjLon) === 0)
      );

      let coordOnly = '定位校准中...';
      let coordFull = '定位校准中...';
      if (validCoord) {
        const resolved = resolveDisplayCoordinates(
          this.data.coordSys,
          this.data.gcjLat,
          this.data.gcjLon,
          this.data.wgsLat,
          this.data.wgsLon
        );
        coordOnly = formatCoords(resolved.lat, resolved.lon, this.data.useDms);
        const tagPart = this.data.showCoordTag ? ` [${resolved.tag}]` : '';
        const accPart = this.data.showAccuracy && this.data.accuracy ? ` ±${this.data.accuracy}m` : '';
        coordFull = `${coordOnly}${tagPart}${accPart}`;
      }

      const pal = resolveWatermarkTheme(
        this.data.cardTheme,
        this.data.bgAlphaMode,
        this.data.accentHex,
        this.data.antiTamperMode
      );

      const orient = Number(this.data.deviceOrientation) || 0;
      const stW = Number(this.data.stageWidthPx) || 0;
      const stH = Number(this.data.stageHeightPx) || 0;
      const isLandscapeActive = (orient === 90 || orient === 270) && stW > 0 && stH > 0;
      const rotCss = orient === 270 ? 90 : -90;
      const overlayBoxStyle = isLandscapeActive
        ? `width:${stH}px;height:${stW}px;left:50%;top:50%;right:auto;bottom:auto;transform:translate(-50%,-50%) rotate(${rotCss}deg);`
        : '';

      this.setData({
        timeHm: t.hm,
        timeHms: t.hms,
        dateOnlyStr: t.datePart,
        weekStr: t.weekStr,
        dateWeek: t.dateWeek,
        fullTs: t.fullTs,
        hasValidCoord: validCoord,
        liveCoordOnlyStr: coordOnly,
        liveCoordStr: coordFull,
        liveEnvStr: this._buildEnvStr(),
        liveAntiTamperShort: this._computeSig(t.fullTs),
        resolvedCardBg: pal.theme === 'dark' && this.data.cardBgRgba ? this.data.cardBgRgba : pal.cardBg,
        resolvedBorder: pal.borderColor,
        resolvedAccent: pal.accent,
        resolvedOnAccentText: pal.onAccentText || '#0f172a',
        resolvedTextPrimary: pal.primaryText,
        resolvedTextSecondary: pal.secondaryText,
        resolvedTextMuted: pal.mutedText,
        resolvedNoteColor: pal.noteColor,
        resolvedEnvColor: pal.envColor,
        resolvedAntiColor: pal.antiColor,
        resolvedDivider: pal.dividerColor,
        resolvedHeaderFill: pal.headerFill,
        resolvedQrBg: pal.qrBoxBg,
        resolvedQrText: pal.qrLabelColor,
        resolvedShadow: pal.shadowStyle,
        isCleanTheme: pal.theme === 'clean',
        isLandscapeActive,
        overlayBoxStyle
      });
    },

    _refreshClock(force) {
      if ((!this.data.active && !force) || this.data.fixedFullTs) return;
      const t = getTimeStrings(this.data.ntpOffsetMs);
      const patch = {};
      if (t.hm !== this.data.timeHm) patch.timeHm = t.hm;
      if (t.datePart !== this.data.dateOnlyStr) patch.dateOnlyStr = t.datePart;
      if (t.weekStr !== this.data.weekStr) patch.weekStr = t.weekStr;
      if (t.dateWeek !== this.data.dateWeek) patch.dateWeek = t.dateWeek;
      if (force || this.data.styleTemplate !== 0 || this.data.antiTamperMode) {
        if (t.hms !== this.data.timeHms) patch.timeHms = t.hms;
        if (t.fullTs !== this.data.fullTs) patch.fullTs = t.fullTs;
        if (this.data.antiTamperMode) {
          patch.liveAntiTamperShort = this._computeSig(t.fullTs);
        }
      }
      if (Object.keys(patch).length > 0) {
        this.setData(patch);
      }
    },

    onTapWatermark() {
      this.triggerEvent('tapwatermark');
    },

    onTapPoi() {
      this.triggerEvent('tappoi');
    },

    onTapMap() {
      this.triggerEvent('tapmap');
    }
  }
});
