/**
 * 极速高德水印相机 v2.5 · 独立相册分包 · 照片详情与实时预览重绘工作室
 * v2.5 升级：
 * - 上方实时显示原图叠加 <watermark-overlay> 草稿效果 + 下方 3 Tab 清爽编辑
 * - 支持历史照片时间戳实时同步预览与质感主题 (dark / light / clean) 切换
 */

const {
  gcj02ToWgs84,
  resolveDisplayCoordinates,
  formatAzimuthText,
  computeAntiTamperHash
} = require('../../../utils/coord_qr.js');

const { renderWatermarkToTempFile } = require('../../../utils/watermark_renderer.js');

const {
  loadPhotos,
  updatePhotoEntry,
  deletePhotosByIds,
  copyTempToUserData,
  safeUnlinkFile
} = require('../../../utils/photo_store.js');

const { checkTextsSecurity, showViolationModal } = require('../../../utils/sec_check.js');
const { saveImageToAlbumWithPermission } = require('../../../utils/privacy.js');
const { removeOfflinePhoto } = require('../../../utils/offline_queue.js');

const TPL_NAMES = ['大字时间', '巡检卡片', '网格测绘', '胶片底栏', '标准台账', '工地打卡', '执法取证', '极简角标'];
const ACCENT_PALETTE = [
  { name: '天际蓝', hex: '#38bdf8' },
  { name: '翡翠绿', hex: '#34d399' },
  { name: '琥珀金', hex: '#fbbf24' },
  { name: '珊瑚红', hex: '#f87171' }
];

function computeDraftDerivedPreview(draft) {
  const nowObj = new Date();
  const pad2 = n => (n < 10 ? '0' + n : '' + n);
  const todayStr = `${nowObj.getFullYear()}-${pad2(nowObj.getMonth() + 1)}-${pad2(nowObj.getDate())}`;
  const dateStr = (draft.editDatePart || draft.dateOnlyStr || todayStr).trim();
  const hmStr = (draft.editTimeHm || draft.hm || '09:20').trim();
  const secNum = Math.min(59, Math.max(0, parseInt(draft.editTimeSec, 10) || 0));
  const secStr = secNum < 10 ? '0' + secNum : '' + secNum;
  const parsedDate = new Date(`${dateStr.replace(/-/g, '/')} ${hmStr}:${secStr}`);
  const weeks = ['星期日', '星期一', '星期二', '星期三', '星期四', '星期五', '星期六'];
  const weekStr = isNaN(parsedDate.getTime()) ? draft.weekStr || '星期二' : weeks[parsedDate.getDay()];
  const hmsStr = `${hmStr}:${secStr}`;
  const fullTsStr = `${dateStr} ${hmsStr}`;
  const dateWeekStr = `${dateStr} ${weekStr}`;

  const rawLat = parseFloat(draft.editGcjLat);
  const rawLon = parseFloat(draft.editGcjLon);
  const lat = !isNaN(rawLat) ? Number(rawLat.toFixed(6)) : Number(draft.gcjLat) || 0;
  const lon = !isNaN(rawLon) ? Number(rawLon.toFixed(6)) : Number(draft.gcjLon) || 0;
  const wgs = gcj02ToWgs84(lat, lon);
  const azDeg = ((Math.round(Number(draft.editAzimuthDeg) || 0) % 360) + 360) % 360;

  return {
    hmsPreview: hmsStr,
    weekPreview: weekStr,
    dateWeekPreview: dateWeekStr,
    fullTsPreview: fullTsStr,
    previewGcjLat: lat,
    previewGcjLon: lon,
    previewWgsLat: wgs.lat,
    previewWgsLon: wgs.lon,
    azimuthTextPreview: formatAzimuthText(azDeg)
  };
}

Page({
  data: {
    menuBtnTop: 48,
    menuBtnHeight: 32,
    menuBtnRightSpace: 104,
    tplNames: TPL_NAMES,
    accentColors: ACCENT_PALETTE,
    photos: [],
    currentIndex: 0,
    currentPhoto: null,
    showDetailDrawer: false,
    showEditDrawer: false,
    editTab: 'style',
    editDraft: null
  },

  onLoad(query) {
    let menuBtnTop = 48;
    let menuBtnHeight = 32;
    let menuBtnRightSpace = 104;
    try {
      const winInfo = wx.getWindowInfo ? wx.getWindowInfo() : wx.getSystemInfoSync();
      const screenW = winInfo.windowWidth || 375;
      if (wx.getMenuButtonBoundingClientRect) {
        const rect = wx.getMenuButtonBoundingClientRect();
        if (rect && rect.top && rect.height) {
          menuBtnTop = rect.top;
          menuBtnHeight = rect.height;
          menuBtnRightSpace = Math.max(96, screenW - rect.left + 8);
        }
      }
    } catch (e) {}

    const photos = loadPhotos();
    const targetId = query && query.id ? decodeURIComponent(query.id) : '';
    let idx = 0;
    if (targetId) {
      const foundIdx = photos.findIndex(p => p && p.id === targetId);
      if (foundIdx >= 0) idx = foundIdx;
    }

    const currentPhoto = photos[idx] || null;
    this.setData({
      menuBtnTop,
      menuBtnHeight,
      menuBtnRightSpace,
      photos,
      currentIndex: idx,
      currentPhoto
    });
  },

  goBack() {
    wx.navigateBack();
  },

  onSwiperChange(e) {
    const idx = Number(e.detail.current) || 0;
    const currentPhoto = this.data.photos[idx] || null;
    this.setData({
      currentIndex: idx,
      currentPhoto,
      showDetailDrawer: false,
      showEditDrawer: false
    });
  },

  previewCurrentFullImage() {
    const cur = this.data.currentPhoto;
    if (!cur || !cur.wmPath) return;
    const urls = this.data.photos.map(p => p.wmPath).filter(Boolean);
    wx.previewImage({
      current: cur.wmPath,
      urls: urls.length > 0 ? urls : [cur.wmPath]
    });
  },

  navigateCurrentPhoto() {
    const cur = this.data.currentPhoto;
    if (!cur || !cur.cfg) return;
    wx.openLocation({
      latitude: Number(cur.cfg.gcjLat),
      longitude: Number(cur.cfg.gcjLon),
      name: cur.cfg.shortPoi || '实拍点位',
      address: cur.cfg.fullAddr || `高德 GCJ-02: ${cur.cfg.gcjLat}, ${cur.cfg.gcjLon}`,
      scale: 18
    });
  },

  openDetailDrawer() {
    this.setData({ showEditDrawer: false, showDetailDrawer: true });
  },

  closeDetailDrawer() {
    this.setData({ showDetailDrawer: false });
  },

  copyCurrentCoord() {
    const cur = this.data.currentPhoto;
    if (!cur || !cur.cfg) return;
    const c = cur.cfg;
    const resolved = resolveDisplayCoordinates(c.coordSys, c.gcjLat, c.gcjLon, c.wgsLat, c.wgsLon);
    const txt = `${resolved.lon.toFixed(6)},${resolved.lat.toFixed(6)} [${resolved.tag}] (高德GCJ-02: ${Number(c.gcjLon).toFixed(6)},${Number(c.gcjLat).toFixed(6)})`;
    wx.setClipboardData({ data: txt });
  },

  saveCurrentToAlbum() {
    const cur = this.data.currentPhoto;
    if (!cur || !cur.wmPath) return;
    saveImageToAlbumWithPermission(cur.wmPath, '已存入系统相册', false).catch(() => {
      wx.showToast({ title: '保存失败，请检查相册权限', icon: 'none' });
    });
  },

  deleteCurrentPhoto() {
    const cur = this.data.currentPhoto;
    if (!cur) return;
    wx.showModal({
      title: '确认删除照片',
      content: '删除后将从应用内相册永久移除该照片及对应底图，是否继续？',
      confirmColor: '#ef4444',
      confirmText: '确认删除',
      success: res => {
        if (!res.confirm) return;
        removeOfflinePhoto(cur.id);
        const remaining = deletePhotosByIds([cur.id]);
        if (remaining.length === 0) {
          wx.navigateBack();
          return;
        }
        const nextIdx = Math.min(this.data.currentIndex, remaining.length - 1);
        const nextPhoto = remaining[nextIdx];
        this.setData({
          photos: remaining,
          currentIndex: nextIdx,
          currentPhoto: nextPhoto,
          showDetailDrawer: false,
          showEditDrawer: false
        });
        wx.showToast({ title: '已删除该照片', icon: 'none' });
      }
    });
  },

  // ==================== v2.5 实时预览式无损重绘 ====================
  openEditDrawer() {
    const cur = this.data.currentPhoto;
    if (!cur || !cur.cfg) return;
    if (cur.cfg.antiTamperMode) {
      wx.showModal({
        title: '防篡改原片已锁定',
        content: '该照片在拍摄时已开启「外业防篡改锁定模式」，真实 GPS 坐标、授时时间、点位、备注与 SHA-256 签名均已锁定，不允许二次修改。',
        showCancel: false,
        confirmText: '我知道了'
      });
      return;
    }
    if (!cur.rawPath) {
      wx.showModal({
        title: '无损底图已回收',
        content: '该照片的无损底图已超出最近 30 张保留窗口或已被手动清理，当前仅保留高清水印成品，暂不支持无损重绘。',
        showCancel: false,
        confirmText: '我知道了'
      });
      return;
    }

    const cloned = JSON.parse(JSON.stringify(cur.cfg));
    const nowObj = new Date();
    const pad2 = n => (n < 10 ? '0' + n : '' + n);
    const fallbackDate = `${nowObj.getFullYear()}-${pad2(nowObj.getMonth() + 1)}-${pad2(nowObj.getDate())}`;
    const datePart = cloned.dateOnlyStr || (cloned.fullTs ? cloned.fullTs.slice(0, 10) : fallbackDate);
    const hmPart = cloned.hm || (cloned.fullTs ? cloned.fullTs.slice(11, 16) : '09:20');
    const secPart =
      cloned.hms && cloned.hms.length >= 8
        ? cloned.hms.slice(6, 8)
        : cloned.fullTs && cloned.fullTs.length >= 19
          ? cloned.fullTs.slice(17, 19)
          : '00';

    const draftBase = {
      ...cloned,
      cardTheme: cloned.cardTheme || 'dark',
      bgAlphaMode: cloned.bgAlphaMode !== undefined ? Number(cloned.bgAlphaMode) : 1,
      accentColorIndex: Number(cloned.accentColorIndex) || 0,
      accentHex: cloned.accentHex || '#38bdf8',
      fontScale: Number(cloned.fontScale) || 1,
      showTime: cloned.showTime !== false,
      showLoc: cloned.showLoc !== false,
      showCoords: cloned.showCoords !== false,
      showCoordTag: cloned.showCoordTag !== false,
      showAccuracy: cloned.showAccuracy !== false,
      showAddress: Boolean(cloned.showAddress),
      showNote: cloned.showNote !== false,
      showEnv: Boolean(cloned.showEnv),
      showQr: cloned.showQr !== false,
      editDatePart: datePart,
      editTimeHm: hmPart,
      editTimeSec: secPart,
      editGcjLat: String(cloned.gcjLat),
      editGcjLon: String(cloned.gcjLon),
      editAltitude: String(cloned.altitude || ''),
      editAzimuthDeg: String(cloned.azimuthDeg || 0),
      editAccuracy: String(cloned.accuracy || ''),
      showBottomScrim: Boolean(cloned.showBottomScrim)
    };

    const editDraft = {
      ...draftBase,
      ...computeDraftDerivedPreview(draftBase)
    };

    this.setData({
      showDetailDrawer: false,
      showEditDrawer: true,
      editTab: 'style',
      editDraft
    });
  },

  closeEditDrawer() {
    this.setData({ showEditDrawer: false, editDraft: null });
  },

  switchEditTab(e) {
    const tab = e.currentTarget.dataset.tab || 'style';
    this.setData({ editTab: tab });
  },

  _syncDraftPreview(updatedDraft) {
    const nextDraft = {
      ...updatedDraft,
      ...computeDraftDerivedPreview(updatedDraft)
    };
    this.setData({ editDraft: nextDraft });
  },

  onDraftFieldInput(e) {
    const field = e.currentTarget.dataset.field;
    if (!field || !this.data.editDraft) return;
    const next = { ...this.data.editDraft, [field]: e.detail.value };
    this._syncDraftPreview(next);
  },

  onDraftSelectTemplate(e) {
    const idx = Number(e.currentTarget.dataset.idx) || 0;
    this.setData({ 'editDraft.styleTemplate': idx });
  },

  onDraftSelectTheme(e) {
    const theme = e.currentTarget.dataset.theme || 'dark';
    this.setData({ 'editDraft.cardTheme': theme });
  },

  onDraftSelectColor(e) {
    const idx = Number(e.currentTarget.dataset.idx) || 0;
    const pal = ACCENT_PALETTE[idx] || ACCENT_PALETTE[0];
    this.setData({
      'editDraft.accentColorIndex': idx,
      'editDraft.accentHex': pal.hex
    });
  },

  onDraftSelectScale(e) {
    const scale = Number(e.currentTarget.dataset.scale) || 1;
    this.setData({ 'editDraft.fontScale': scale });
  },

  onDraftSelectCoordSys(e) {
    const sys = e.currentTarget.dataset.sys;
    if (!sys) return;
    this.setData({ 'editDraft.coordSys': sys });
  },

  onDraftToggleBool(e) {
    const field = e.currentTarget.dataset.field;
    if (!field || !this.data.editDraft) return;
    const val = e.detail && typeof e.detail.value === 'boolean' ? e.detail.value : !this.data.editDraft[field];
    this.setData({ [`editDraft.${field}`]: val });
  },

  chooseDraftCoordOnMap() {
    const d = this.data.editDraft;
    if (!d) return;
    wx.chooseLocation({
      latitude: parseFloat(d.editGcjLat) || Number(d.gcjLat) || 39.908823,
      longitude: parseFloat(d.editGcjLon) || Number(d.gcjLon) || 116.39747,
      success: res => {
        const next = {
          ...d,
          editGcjLat: String(Number(res.latitude.toFixed(6))),
          editGcjLon: String(Number(res.longitude.toFixed(6)))
        };
        if (res.name) next.shortPoi = res.name;
        if (res.address) {
          next.fullAddr = res.address;
          next.showAddress = true;
        }
        this._syncDraftPreview(next);
        wx.showToast({ title: '已填入地图坐标', icon: 'none' });
      }
    });
  },

  restoreDraftOrigCoord() {
    const cur = this.data.currentPhoto;
    const d = this.data.editDraft;
    if (!cur || !cur.cfg || !d) return;
    const origLat = cur.cfg.origGcjLat !== undefined ? cur.cfg.origGcjLat : cur.cfg.gcjLat;
    const origLon = cur.cfg.origGcjLon !== undefined ? cur.cfg.origGcjLon : cur.cfg.gcjLon;
    this._syncDraftPreview({
      ...d,
      editGcjLat: String(origLat),
      editGcjLon: String(origLon)
    });
    wx.showToast({ title: '已恢复拍摄瞬间原始坐标', icon: 'none' });
  },

  getFallbackCanvasNode() {
    return new Promise(resolve => {
      if (this._fallbackCanvas) {
        resolve(this._fallbackCanvas);
        return;
      }
      const query = wx.createSelectorQuery();
      query
        .select('#detailFallbackCanvas')
        .fields({ node: true, size: true })
        .exec(res => {
          const node = res && res[0] && res[0].node;
          if (node) this._fallbackCanvas = node;
          resolve(node || null);
        });
    });
  },

  async confirmRedrawWatermark() {
    const cur = this.data.currentPhoto;
    const d = this.data.editDraft;
    if (!cur || !d || !cur.rawPath) return;
    if (cur.cfg && cur.cfg.antiTamperMode) {
      wx.showToast({ title: '防篡改原片禁止修改', icon: 'none' });
      return;
    }

    const textsToCheck = [d.customTitle, d.shortPoi, d.fullAddr, d.note].filter(Boolean);
    if (textsToCheck.length > 0) {
      wx.showLoading({ title: '安全合规校验中...' });
      const txtSec = await checkTextsSecurity(textsToCheck, 3);
      wx.hideLoading();
      if (!txtSec.pass) {
        showViolationModal(txtSec.message);
        return;
      }
    }

    const derived = computeDraftDerivedPreview(d);
    const updatedCfg = {
      ...cur.cfg,
      noWatermark: false,
      antiTamperMode: false,
      antiTamperHash: '',
      styleTemplate: d.styleTemplate,
      cardTheme: d.cardTheme || 'dark',
      bgAlphaMode: d.bgAlphaMode !== undefined ? Number(d.bgAlphaMode) : 1,
      accentColorIndex: Number(d.accentColorIndex) || 0,
      accentHex: d.accentHex || '#38bdf8',
      fontScale: Number(d.fontScale) || 1,
      showBottomScrim: Boolean(d.showBottomScrim),
      coordSys: d.coordSys || 'WGS-84',
      useDms: Boolean(d.useDms),
      customTitle: d.customTitle || '现场点位核验',
      shortPoi: d.shortPoi || '实拍点位',
      fullAddr: d.fullAddr || '',
      note: d.note || '',
      hasRealFix: Boolean(cur.cfg.hasRealFix || (derived.previewGcjLat !== 0 || derived.previewGcjLon !== 0)),
      isManualCoord: true,
      gcjLat: derived.previewGcjLat,
      gcjLon: derived.previewGcjLon,
      wgsLat: derived.previewWgsLat,
      wgsLon: derived.previewWgsLon,
      dateOnlyStr: d.editDatePart || cur.cfg.dateOnlyStr || derived.fullTsPreview.slice(0, 10),
      hm: d.editTimeHm || cur.cfg.hm || derived.hmsPreview.slice(0, 5),
      hms: derived.hmsPreview,
      weekStr: derived.weekPreview,
      dateWeek: derived.dateWeekPreview,
      fullTs: derived.fullTsPreview,
      altitude: String(d.editAltitude !== undefined ? d.editAltitude : (cur.cfg.altitude || '')),
      azimuthDeg: ((Math.round(Number(d.editAzimuthDeg) || 0) % 360) + 360) % 360,
      azimuthText: derived.azimuthTextPreview,
      accuracy: String(d.editAccuracy !== undefined ? d.editAccuracy : (cur.cfg.accuracy || '')),
      showTime: d.showTime !== false,
      showLoc: d.showLoc !== false,
      showCoords: d.showCoords !== false,
      showAddress: Boolean(d.showAddress),
      showNote: d.showNote !== false,
      showEnv: Boolean(d.showEnv),
      showQr: d.showQr !== false,
      bottomRight: Boolean(d.bottomRight)
    };

    wx.showLoading({ title: '无损重绘高清水印...' });
    try {
      const fallbackCanvas = await this.getFallbackCanvasNode();
      const out = await renderWatermarkToTempFile(cur.rawPath, updatedCfg, {
        fallbackCanvas,
        generateThumb: true
      });
      const newWmPath = await copyTempToUserData(out.tempFilePath, 'amap_wm');
      const newThumbPath = out.thumbTempFilePath
        ? await copyTempToUserData(out.thumbTempFilePath, 'amap_thumb')
        : newWmPath;

      const oldWmPath = cur.wmPath;
      const oldThumbPath = cur.thumbPath;

      const updatedList = updatePhotoEntry(cur.id, item => ({
        ...item,
        wmPath: newWmPath,
        thumbPath: newThumbPath,
        cfg: updatedCfg
      }));

      if (oldWmPath && oldWmPath !== newWmPath) safeUnlinkFile(oldWmPath);
      if (oldThumbPath && oldThumbPath !== newThumbPath && oldThumbPath !== oldWmPath) {
        safeUnlinkFile(oldThumbPath);
      }

      const nextPhoto = updatedList[this.data.currentIndex] || updatedList[0];
      wx.hideLoading();
      this.setData({
        photos: updatedList,
        currentPhoto: nextPhoto,
        showEditDrawer: false,
        editDraft: null
      });
      wx.showToast({ title: '已无损更新照片水印', icon: 'success' });
    } catch (err) {
      wx.hideLoading();
      wx.showToast({ title: (err && err.message) || '重绘失败，请重试', icon: 'none' });
    }
  },

  noop() {},

  onShareAppMessage() {
    const cur = this.data.currentPhoto;
    if (!cur || !cur.cfg) {
      return {
        title: '极速高德水印相机 v2.5.1',
        path: '/pages/index/index'
      };
    }
    const c = cur.cfg;
    const isAnti = Boolean(c.antiTamperMode && c.antiTamperHash);
    const poi = encodeURIComponent(c.shortPoi || '实拍点位');
    const ts = encodeURIComponent(c.fullTs || '');
    const note = encodeURIComponent(c.note || '');
    const sig = isAnti
      ? String(c.antiTamperHash || computeAntiTamperHash(c.gcjLat, c.gcjLon, c.fullTs, c.shortPoi, c.note)).slice(0, 12)
      : '';
    const ntpFlag = c.ntpSynced ? '1' : '0';
    const extraParam = `&ntp=${ntpFlag}${note ? `&note=${note}` : ''}${sig ? `&sig=${sig}` : ''}`;
    return {
      title: `实拍定位：${c.shortPoi || '实拍点位'} (${c.gcjLat}°N, ${c.gcjLon}°E)`,
      path: `/pages/index/index?act=jump&lat=${c.gcjLat}&lon=${c.gcjLon}&poi=${poi}&ts=${ts}${extraParam}`,
      imageUrl: cur.thumbPath || cur.wmPath || ''
    };
  }
});
