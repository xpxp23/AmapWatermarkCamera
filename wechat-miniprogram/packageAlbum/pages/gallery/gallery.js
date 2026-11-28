/**
 * 极速高德水印相机 v2.5 · 独立相册分包 · 网格与地图足迹相册 (packageAlbum/pages/gallery)
 * v2.5 升级：
 * - 新增「地图足迹」视图：原生高德点位聚合打点预览、点击标注卡片查看详情或一键导航
 * - 多选「汇报/导出」支持生成外业图文汇报拼接长图 (保存相册)、CSV 表格及微信群简报
 * - 修复底图清理提示读取 freedCount 字段
 */

const {
  loadPhotos,
  deletePhotosByIds,
  clearAllRawOriginals,
  estimateStorageUsage
} = require('../../../utils/photo_store.js');

const { renderCollageReportToTempFile } = require('../../../utils/watermark_renderer.js');
const { ensureAlbumWritePermission } = require('../../../utils/privacy.js');

const {
  getOfflinePendingCount,
  removeOfflinePhoto,
  reconcileOfflineQueue
} = require('../../../utils/offline_queue.js');

function saveOneToAlbum(filePath) {
  return new Promise((resolve, reject) => {
    wx.saveImageToPhotosAlbum({
      filePath,
      success: () => resolve(true),
      fail: err => reject(err)
    });
  });
}

function escapeCsvCell(val) {
  const s = String(val === undefined || val === null ? '' : val).replace(/"/g, '""');
  return `"${s}"`;
}

function buildMapFootprintData(photos) {
  const markers = [];
  const includePoints = [];
  let activePhoto = null;
  (photos || []).forEach((p, idx) => {
    if (!p || !p.cfg) return;
    const lat = Number(p.cfg.gcjLat);
    const lon = Number(p.cfg.gcjLon);
    if (isNaN(lat) || isNaN(lon) || (lat === 0 && lon === 0)) return;
    if (!activePhoto) activePhoto = p;
    markers.push({
      id: idx,
      photoId: p.id,
      latitude: lat,
      longitude: lon,
      title: p.cfg.shortPoi || '实拍点位',
      width: 28,
      height: 28,
      callout: {
        content: `${p.cfg.shortPoi || '点位'}\n${p.cfg.hm || ''}`,
        color: '#111827',
        fontSize: 11,
        borderRadius: 8,
        bgColor: '#ffffff',
        padding: 6,
        display: idx === 0 ? 'ALWAYS' : 'BYCLICK'
      }
    });
    includePoints.push({ latitude: lat, longitude: lon });
  });
  return {
    markers,
    includePoints,
    centerLat: includePoints[0] ? includePoints[0].latitude : 39.908823,
    centerLon: includePoints[0] ? includePoints[0].longitude : 116.39747,
    activePhoto
  };
}

function groupPhotosByDate(photos) {
  const map = {};
  const order = [];
  (photos || []).forEach(p => {
    if (!p) return;
    const cfg = p.cfg || {};
    const dateKey =
      cfg.dateOnlyStr ||
      (cfg.fullTs ? String(cfg.fullTs).slice(0, 10) : '未归类日期');
    const hm = cfg.hm || (cfg.fullTs ? String(cfg.fullTs).slice(11, 16) : '');
    if (!map[dateKey]) {
      map[dateKey] = [];
      order.push(dateKey);
    }
    map[dateKey].push({
      id: p.id,
      thumbPath: p.thumbPath || p.wmPath || '',
      wmPath: p.wmPath || '',
      hasRaw: Boolean(p.rawPath),
      noWatermark: Boolean(cfg.noWatermark),
      antiTamper: Boolean(cfg.antiTamperMode),
      offlinePending: Boolean(cfg.offlinePending),
      hm,
      shortPoi: cfg.shortPoi || '实拍点位'
    });
  });
  return order.map(date => ({
    date,
    count: map[date].length,
    items: map[date]
  }));
}

Page({
  data: {
    menuBtnTop: 48,
    menuBtnHeight: 32,
    menuBtnRightSpace: 104,
    viewMode: 'grid', // 'grid' | 'map'
    photoCount: 0,
    dateGroups: [],
    mapMarkers: [],
    mapMarkerCount: 0,
    mapIncludePoints: [],
    mapCenterLat: 39.908823,
    mapCenterLon: 116.39747,
    activeMapPhoto: null,
    storage: {
      usedMB: '0.0',
      quotaMB: 200,
      percent: 0,
      photoCount: 0,
      maxPhotos: 180,
      rawCount: 0,
      maxRaw: 30
    },
    multiSelectMode: false,
    selectedMap: {},
    selectedCount: 0,
    offlinePendingCount: 0,
    isReconcilingOffline: false
  },

  onLoad() {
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
    this.setData({ menuBtnTop, menuBtnHeight, menuBtnRightSpace });
  },

  onShow() {
    this.reloadGalleryData();
  },

  reloadGalleryData() {
    const photos = loadPhotos();
    this._allPhotos = photos;
    const dateGroups = groupPhotosByDate(photos);
    const mapData = buildMapFootprintData(photos);
    this.setData({
      photoCount: photos.length,
      dateGroups,
      mapMarkers: mapData.markers,
      mapMarkerCount: mapData.markers.length,
      mapIncludePoints: mapData.includePoints,
      mapCenterLat: mapData.centerLat,
      mapCenterLon: mapData.centerLon,
      activeMapPhoto: mapData.activePhoto,
      selectedMap: {},
      selectedCount: 0,
      multiSelectMode: photos.length === 0 ? false : this.data.multiSelectMode,
      offlinePendingCount: getOfflinePendingCount()
    });
    estimateStorageUsage().then(storage => {
      this.setData({ storage });
    });
  },

  goBackCamera() {
    wx.navigateBack();
  },

  switchGalleryViewMode(e) {
    const mode = e.currentTarget.dataset.mode || 'grid';
    if (mode === this.data.viewMode) return;
    this.setData({
      viewMode: mode,
      multiSelectMode: mode === 'map' ? false : this.data.multiSelectMode
    });
  },

  onTapMapMarker(e) {
    const markerId = Number(e.detail && e.detail.markerId);
    const marker = (this.data.mapMarkers || []).find(m => m.id === markerId);
    if (!marker) return;
    const found = (this._allPhotos || []).find(p => p && p.id === marker.photoId);
    if (found) {
      this.setData({ activeMapPhoto: found });
    }
  },

  openActiveMapPhotoDetail() {
    const p = this.data.activeMapPhoto;
    if (!p || !p.id) return;
    wx.navigateTo({
      url: `/packageAlbum/pages/detail/detail?id=${encodeURIComponent(p.id)}`
    });
  },

  navigateActiveMapPhoto() {
    const p = this.data.activeMapPhoto;
    if (!p || !p.cfg) return;
    wx.openLocation({
      latitude: Number(p.cfg.gcjLat),
      longitude: Number(p.cfg.gcjLon),
      name: p.cfg.shortPoi || '实拍点位',
      address: p.cfg.fullAddr || `高德 GCJ-02: ${p.cfg.gcjLat}, ${p.cfg.gcjLon}`,
      scale: 18
    });
  },

  toggleMultiSelect() {
    if (this.data.photoCount === 0) return;
    const next = !this.data.multiSelectMode;
    this.setData({
      multiSelectMode: next,
      selectedMap: {},
      selectedCount: 0
    });
  },

  selectAllPhotos() {
    if (!this._allPhotos || this._allPhotos.length === 0) return;
    if (this.data.selectedCount === this._allPhotos.length) {
      this.setData({ selectedMap: {}, selectedCount: 0 });
      return;
    }
    const map = {};
    this._allPhotos.forEach(p => {
      if (p && p.id) map[p.id] = true;
    });
    this.setData({
      selectedMap: map,
      selectedCount: this._allPhotos.length
    });
  },

  onTapGridPhoto(e) {
    const id = e.currentTarget.dataset.id;
    if (!id) return;
    if (this.data.multiSelectMode) {
      const nextMap = { ...this.data.selectedMap };
      if (nextMap[id]) {
        delete nextMap[id];
      } else {
        nextMap[id] = true;
      }
      this.setData({
        selectedMap: nextMap,
        selectedCount: Object.keys(nextMap).length
      });
      return;
    }
    wx.navigateTo({
      url: `/packageAlbum/pages/detail/detail?id=${encodeURIComponent(id)}`
    });
  },

  openSystemAlbumBatch() {
    wx.navigateTo({
      url: '/packageBatch/pages/batch/batch?autoPick=1'
    });
  },

  handleClearRawOriginals() {
    if (!this.data.storage || this.data.storage.rawCount === 0) {
      wx.showToast({ title: '当前没有可清理的底图', icon: 'none' });
      return;
    }
    wx.showModal({
      title: '清理无损底图',
      content: `将清理 ${this.data.storage.rawCount} 张可编辑无损底图以释放空间，已生成的高清成品图与缩略图仍会完整保留。`,
      confirmColor: '#2563eb',
      success: res => {
        if (!res.confirm) return;
        const result = clearAllRawOriginals();
        const freedCount = result && typeof result.freedCount === 'number' ? result.freedCount : 0;
        this.reloadGalleryData();
        wx.showToast({ title: `已清理 ${freedCount} 张无损底图`, icon: 'success' });
      }
    });
  },

  getSelectedPhotos() {
    const map = this.data.selectedMap || {};
    return (this._allPhotos || []).filter(p => p && map[p.id]);
  },

  async batchSaveToSystemAlbum() {
    const selected = this.getSelectedPhotos();
    if (selected.length === 0) {
      wx.showToast({ title: '请先勾选照片', icon: 'none' });
      return;
    }
    const granted = await ensureAlbumWritePermission(true);
    if (!granted) {
      wx.showToast({ title: '请先授权相册写入权限', icon: 'none' });
      return;
    }
    wx.showLoading({ title: `正在保存 0/${selected.length}...` });
    let ok = 0;
    for (let i = 0; i < selected.length; i++) {
      wx.showLoading({ title: `正在保存 ${i + 1}/${selected.length}...` });
      try {
        if (selected[i].wmPath) {
          await saveOneToAlbum(selected[i].wmPath);
          ok++;
        }
      } catch (e) {}
    }
    wx.hideLoading();
    wx.showToast({ title: `成功保存 ${ok} 张至系统相册`, icon: 'success' });
  },

  openBatchExportMenu() {
    const selected = this.getSelectedPhotos();
    if (selected.length === 0) {
      wx.showToast({ title: '请先勾选照片', icon: 'none' });
      return;
    }
    wx.showActionSheet({
      itemList: [
        '生成图文汇报长图（保存相册）',
        '导出 CSV 表格文本（剪贴板）',
        '复制微信群汇报简报'
      ],
      success: res => {
        if (res.tapIndex === 0) {
          this.batchExportCollageReport();
        } else if (res.tapIndex === 1) {
          this.batchExportCsvText();
        } else if (res.tapIndex === 2) {
          this.batchExportLedgerText();
        }
      }
    });
  },

  async batchExportCollageReport() {
    const selected = this.getSelectedPhotos();
    if (selected.length === 0) return;
    const granted = await ensureAlbumWritePermission(true);
    if (!granted) {
      wx.showToast({ title: '请先授权相册写入权限', icon: 'none' });
      return;
    }
    const capped = selected.slice(0, 9);
    wx.showLoading({ title: `生成 ${capped.length} 张汇报长图...` });
    try {
      const fc = await this.getOfflineFallbackCanvas();
      const out = await renderCollageReportToTempFile(capped, { fallbackCanvas: fc });
      await saveOneToAlbum(out.tempFilePath);
      wx.hideLoading();
      wx.showToast({
        title: selected.length > 9 ? '已保存前 9 张汇报长图至相册' : '图文汇报长图已存至系统相册',
        icon: 'success'
      });
    } catch (err) {
      wx.hideLoading();
      wx.showToast({ title: (err && err.message) || '生成汇报长图失败', icon: 'none' });
    }
  },

  batchExportCsvText() {
    const selected = this.getSelectedPhotos();
    if (selected.length === 0) return;
    const rows = ['序号,拍摄时间,点位名称,高德GCJ02经度,高德GCJ02纬度,大地WGS84经度,大地WGS84纬度,坐标系,详细地址,备注,防伪状态'];
    selected.forEach((p, idx) => {
      const c = p.cfg || {};
      const lockTag = c.antiTamperMode ? `防伪锁定:${(c.antiTamperHash || '').slice(0, 12)}` : (c.noWatermark ? '无水印' : '普通水印');
      rows.push([
        idx + 1,
        escapeCsvCell(c.fullTs || ''),
        escapeCsvCell(c.shortPoi || '实拍点位'),
        c.gcjLon || 0,
        c.gcjLat || 0,
        c.wgsLon || 0,
        c.wgsLat || 0,
        escapeCsvCell(c.coordSys || 'WGS-84'),
        escapeCsvCell(c.fullAddr || ''),
        escapeCsvCell(c.note || ''),
        escapeCsvCell(lockTag)
      ].join(','));
    });
    wx.setClipboardData({
      data: rows.join('\n'),
      success: () => {
        wx.showToast({ title: `已复制 ${selected.length} 条 CSV 表格数据`, icon: 'success' });
      }
    });
  },

  batchExportLedgerText() {
    const selected = this.getSelectedPhotos();
    if (selected.length === 0) {
      wx.showToast({ title: '请先勾选照片', icon: 'none' });
      return;
    }
    const lines = [`【极速高德水印相机 v2.5 · 批量外业台账 (${selected.length}条)】`];
    selected.forEach((p, idx) => {
      const c = p.cfg || {};
      const lockTag = c.antiTamperMode
        ? `防伪(${(c.antiTamperHash || '').slice(0, 12)})`
        : (c.noWatermark ? '无水印原图' : '普通水印');
      lines.push(
        `${idx + 1}. [${c.fullTs || ''}] ${c.shortPoi || '实拍点位'} | GCJ-02:${c.gcjLat},${c.gcjLon} | WGS-84:${c.wgsLat},${c.wgsLon} | ${lockTag}${c.note ? ' | 备注:' + c.note : ''}`
      );
    });
    wx.setClipboardData({
      data: lines.join('\n'),
      success: () => {
        wx.showToast({ title: `已复制 ${selected.length} 条台账文本`, icon: 'success' });
      }
    });
  },

  batchDeleteSelected() {
    const selected = this.getSelectedPhotos();
    if (selected.length === 0) {
      wx.showToast({ title: '请先勾选照片', icon: 'none' });
      return;
    }
    wx.showModal({
      title: `确认删除 ${selected.length} 张照片`,
      content: '删除后将从应用内相册永久移除所选照片及对应底图，不可恢复。',
      confirmColor: '#ef4444',
      confirmText: '确认删除',
      success: res => {
        if (!res.confirm) return;
        const ids = selected.map(p => p.id);
        ids.forEach(id => removeOfflinePhoto(id));
        deletePhotosByIds(ids);
        this.setData({ multiSelectMode: false });
        this.reloadGalleryData();
        wx.showToast({ title: `已删除 ${selected.length} 张照片`, icon: 'none' });
      }
    });
  },

  getOfflineFallbackCanvas() {
    return new Promise(resolve => {
      if (this._offlineCanvas) {
        resolve(this._offlineCanvas);
        return;
      }
      const query = wx.createSelectorQuery();
      query
        .select('#galleryOfflineCanvas')
        .fields({ node: true, size: true })
        .exec(res => {
          const node = res && res[0] && res[0].node;
          if (node) this._offlineCanvas = node;
          resolve(node || null);
        });
    });
  },

  async handleReconcileOffline() {
    if (this.data.isReconcilingOffline) return;
    const cnt = getOfflinePendingCount();
    if (cnt === 0) return;
    this.setData({ isReconcilingOffline: true });
    wx.showLoading({ title: `正在补签授时 (0/${cnt})...` });
    try {
      const fc = await this.getOfflineFallbackCanvas();
      const res = await reconcileOfflineQueue({
        fallbackCanvas: fc,
        onProgress: ({ current, total }) => {
          wx.showLoading({ title: `正在补签 (${current}/${total})...` });
        }
      });
      wx.hideLoading();
      this.reloadGalleryData();
      if (res.offline) {
        wx.showToast({ title: '当前无网络，联网后可自动补签', icon: 'none' });
      } else if (res.reconciled > 0) {
        wx.showToast({ title: `已完成 ${res.reconciled} 张离线照片补签`, icon: 'success' });
      } else {
        wx.showToast({ title: '暂无需补签项', icon: 'none' });
      }
    } catch (e) {
      wx.hideLoading();
      wx.showToast({ title: '补签失败，请稍后重试', icon: 'none' });
    } finally {
      this.setData({ isReconcilingOffline: false });
    }
  },

  noop() {}
});
