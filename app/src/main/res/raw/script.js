/* DS·放映厅 · 多端响应式网页助手核心脚本 */
let current_root = '';
let current_parent = '';
let current_remote = '';
let current_file = '';
let toastTimer = null;
let filesLoaded = false;

const STORAGE_KEYS = {
  search: 'ysck_recent_search_v1',
  push: 'ysck_recent_push_v1',
  api: 'ysck_recent_api_v1'
};

const SVG_DIR = '<svg class="file-ico" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z"/></svg>';
const SVG_FILE = '<svg class="file-ico file-ico-doc" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><polyline points="14 2 14 8 20 8"/></svg>';
const SVG_UP = '<svg class="file-ico" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><polyline points="15 18 9 12 15 6"/></svg>';
const SVG_ARROW = '<svg class="file-arrow" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><polyline points="9 18 15 12 9 6"/></svg>';

function escHtml(str) {
  return String(str == null ? '' : str)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

function showToast(msg) {
  const el = document.getElementById('toastPill');
  if (!el) return;
  el.textContent = msg;
  el.style.display = 'block';
  if (toastTimer) clearTimeout(toastTimer);
  toastTimer = setTimeout(function () {
    el.style.display = 'none';
  }, 2200);
}

function warnToast(msg) {
  showToast(msg);
}

/* ==================== 本地历史记录 ==================== */
function getRecent(type) {
  try {
    const raw = localStorage.getItem(STORAGE_KEYS[type]);
    const arr = raw ? JSON.parse(raw) : [];
    return Array.isArray(arr) ? arr : [];
  } catch (e) {
    return [];
  }
}

function saveRecent(type, value) {
  const v = (value || '').trim();
  if (!v) return;
  try {
    let arr = getRecent(type).filter(function (item) { return item !== v; });
    arr.unshift(v);
    if (arr.length > 8) arr = arr.slice(0, 8);
    localStorage.setItem(STORAGE_KEYS[type], JSON.stringify(arr));
  } catch (e) {}
  renderRecent(type);
}

function clearRecent(type) {
  try {
    localStorage.removeItem(STORAGE_KEYS[type]);
  } catch (e) {}
  renderRecent(type);
  showToast('已清空记录');
}

function renderRecent(type) {
  const arr = getRecent(type);
  if (type === 'search') {
    const sec = document.getElementById('recentSearchSection');
    const box = document.getElementById('recentSearchList');
    if (!sec || !box) return;
    if (!arr.length) {
      sec.style.display = 'none';
      box.innerHTML = '';
      return;
    }
    sec.style.display = 'block';
    box.innerHTML = '';
    arr.slice(0, 6).forEach(function (word) {
      const btn = document.createElement('button');
      btn.type = 'button';
      btn.className = 'recent-pill';
      btn.textContent = word;
      btn.onclick = function () {
        document.getElementById('search_key_word').value = word;
        toggleClearBtn();
        search();
      };
      box.appendChild(btn);
    });
  } else if (type === 'push') {
    const box = document.getElementById('recentPushList');
    if (!box) return;
    box.innerHTML = '';
    arr.slice(0, 3).forEach(function (url) {
      const btn = document.createElement('button');
      btn.type = 'button';
      btn.className = 'mini-tag';
      btn.title = url;
      btn.textContent = url.length > 36 ? url.slice(0, 36) + '...' : url;
      btn.onclick = function () {
        document.getElementById('push_url').value = url;
      };
      box.appendChild(btn);
    });
  } else if (type === 'api') {
    const box = document.getElementById('recentApiList');
    if (!box) return;
    box.innerHTML = '';
    arr.slice(0, 3).forEach(function (url) {
      const btn = document.createElement('button');
      btn.type = 'button';
      btn.className = 'mini-tag';
      btn.title = url;
      btn.textContent = url.length > 36 ? url.slice(0, 36) + '...' : url;
      btn.onclick = function () {
        document.getElementById('diy_api_url').value = url;
      };
      box.appendChild(btn);
    });
  }
}

/* ==================== 视图切换 ==================== */
function switchView(view) {
  const isManage = (view === 'manage');
  document.getElementById('viewSearch').style.display = isManage ? 'none' : 'flex';
  document.getElementById('viewManage').style.display = isManage ? 'flex' : 'none';
  document.getElementById('appShell').setAttribute('data-view', isManage ? 'manage' : 'search');

  const navSearch = document.getElementById('navSearch');
  const navManage = document.getElementById('navManage');
  if (navSearch && navManage) {
    navSearch.classList.toggle('active', !isManage);
    navManage.classList.toggle('active', isManage);
  }

  if (isManage && !filesLoaded) {
    filesLoaded = true;
    listFile('');
  }
  window.scrollTo(0, 0);
}

/* ==================== 核心动作（保持原后端契约） ==================== */
function doAction(action, kv, okTip) {
  kv['do'] = action;
  $.ajax({
    url: '/action',
    type: 'POST',
    data: kv,
    success: function () {
      if (okTip) showToast(okTip);
    },
    error: function () {
      showToast('发送失败，请确认电视端DS·放映厅已打开');
    }
  });
  return false;
}

function search() {
  const input = document.getElementById('search_key_word');
  const word = (input.value || '').trim();
  if (!word) {
    showToast('请先输入想看的片名');
    input.focus();
    return false;
  }
  saveRecent('search', word);
  return doAction('search', { word: word }, '已发送「' + word + '」到电视搜索');
}

function push() {
  const input = document.getElementById('push_url');
  const url = (input.value || '').trim();
  if (!url) {
    showToast('请先粘贴视频播放链接');
    input.focus();
    return false;
  }
  saveRecent('push', url);
  return doAction('push', { url: url }, '已推送到电视播放');
}

function api() {
  const input = document.getElementById('diy_api_url');
  const url = (input.value || '').trim();
  if (!url) {
    showToast('请先输入点播配置地址');
    input.focus();
    return false;
  }
  saveRecent('api', url);
  return doAction('api', { url: url }, '点播接口已发送到电视');
}

/* ==================== 输入辅助（跨端剪贴板降级） ==================== */
function clearInput(id) {
  const el = document.getElementById(id);
  if (!el) return;
  el.value = '';
  el.focus();
  toggleClearBtn();
}

function toggleClearBtn() {
  const input = document.getElementById('search_key_word');
  const btn = document.getElementById('clearSearchBtn');
  if (input && btn) {
    btn.style.display = input.value.length > 0 ? 'inline-block' : 'none';
  }
}

function pasteTo(id) {
  const el = document.getElementById(id);
  if (!el) return;
  if (navigator.clipboard && navigator.clipboard.readText) {
    navigator.clipboard.readText().then(function (text) {
      if (text) {
        el.value = text.trim();
        showToast('已粘贴');
      } else {
        showToast('剪贴板为空');
      }
    }).catch(function () {
      el.focus();
      showToast('局域网环境请长按输入框直接粘贴');
    });
  } else {
    el.focus();
    showToast('请长按输入框直接粘贴');
  }
}

function copyField(id) {
  const el = document.getElementById(id);
  if (!el) return;
  const val = el.value;
  if (navigator.clipboard && navigator.clipboard.writeText) {
    navigator.clipboard.writeText(val).then(function () {
      showToast('已复制地址');
    }).catch(function () {
      fallbackCopy(el);
    });
  } else {
    fallbackCopy(el);
  }
}

function fallbackCopy(el) {
  try {
    el.select();
    el.setSelectionRange(0, 99999);
    document.execCommand('copy');
    showToast('已复制地址');
  } catch (e) {
    showToast('请长按地址手动复制');
  }
}

/* ==================== 本地文件管理 ==================== */
function updateBreadcrumb(path) {
  const el = document.getElementById('fileBreadcrumb');
  if (!el) return;
  el.textContent = path ? ('根目录 / ' + path) : '根目录';
}

function encodeFilePath(path) {
  if (!path) return '';
  return path.split('/').map(function (seg) { return encodeURIComponent(seg); }).join('/');
}

function listFile(path) {
  $('#loadingToast').show();
  $.get('/file/' + encodeFilePath(path), function (res) {
    let info;
    try {
      info = typeof res === 'string' ? JSON.parse(res) : res;
    } catch (e) {
      $('#loadingToast').hide();
      showToast('读取目录格式异常');
      return;
    }
    const parent = info.parent;
    const canDel = info.del === 1;
    current_root = path;
    current_parent = parent;
    current_remote = info.remote || '';
    updateBreadcrumb(path);

    const listEl = document.getElementById('file_list');
    listEl.innerHTML = '';

    const array = info.files || [];
    if (path === '' && array.length === 0) {
      showToast('读取本地文件失败，请确认电视已授予存储权限');
    }

    if (parent && parent !== '.') {
      const upRow = document.createElement('a');
      upRow.className = 'file-row';
      upRow.href = 'javascript:void(0)';
      upRow.innerHTML = SVG_UP + '<div class="file-meta"><div class="file-name">返回上一级</div></div>';
      upRow.onclick = function () { listFile(parent); };
      listEl.appendChild(upRow);
    }

    document.getElementById('delCurFolder').style.display = canDel ? 'inline-block' : 'none';

    if (array.length === 0 && (!parent || parent === '.')) {
      listEl.innerHTML = '<div class="file-empty">当前目录暂无文件</div>';
    } else {
      array.forEach(function (node) {
        const row = document.createElement('a');
        row.className = 'file-row';
        row.href = 'javascript:void(0)';
        if (node.dir === 1) {
          row.innerHTML = SVG_DIR +
            '<div class="file-meta"><div class="file-name">' + escHtml(node.name) + '</div>' +
            '<div class="file-time">' + escHtml(node.time || '') + '</div></div>' + SVG_ARROW;
          row.onclick = function () { listFile(node.path); };
        } else {
          row.innerHTML = SVG_FILE +
            '<div class="file-meta"><div class="file-name">' + escHtml(node.name) + '</div>' +
            '<div class="file-time">' + escHtml(node.time || '') + '</div></div>' + SVG_ARROW;
          row.onclick = function () { selectFile(node.path, canDel, node.name); };
        }
        listEl.appendChild(row);
      });
    }
    $('#loadingToast').hide();
  }).fail(function () {
    $('#loadingToast').hide();
    document.getElementById('file_list').innerHTML = '<div class="file-empty">无法连接电视目录，请点击刷新重试</div>';
  });
}

function selectFile(path, canDel, name) {
  current_file = path;
  document.getElementById('fileInfoName').textContent = name || path;
  document.getElementById('delFileBtn').style.display = canDel ? 'inline-block' : 'none';
  document.getElementById('fileUrl1').value = 'clan://localhost/' + current_file;
  document.getElementById('fileUrl2').value = current_remote + current_file;
  document.getElementById('fileInfoDialog').style.display = 'flex';
}

function fileToApi(type) {
  const url = (type === 1) ? ('clan://localhost/' + current_file) : (current_remote + current_file);
  saveRecent('api', url);
  hideFileInfo();
  doAction('api', { url: url }, '已设为点播接口');
}

function hideFileInfo() {
  document.getElementById('fileInfoDialog').style.display = 'none';
}

/* ==================== 上传与目录操作 ==================== */
let pendingDropFiles = null;

function uploadFile() {
  const uploader = document.getElementById('file_uploader');
  uploader.value = '';
  uploader.click();
}

function uploadTip(droppedFiles) {
  pendingDropFiles = droppedFiles || null;
  const files = pendingDropFiles || document.getElementById('file_uploader').files;
  if (!files || files.length <= 0) return false;
  const names = [];
  for (let i = 0; i < files.length; i++) {
    names.push(files[i].name);
  }
  document.getElementById('uploadTipContent').textContent = '将上传以下 ' + names.length + ' 个文件到「' + (current_root || '根目录') + '」：' + names.join('、');
  document.getElementById('uploadTip').style.display = 'flex';
}

function doUpload(yes) {
  document.getElementById('uploadTip').style.display = 'none';
  if (yes !== 1) {
    pendingDropFiles = null;
    return;
  }
  const files = pendingDropFiles || document.getElementById('file_uploader').files;
  if (!files || files.length <= 0) return;
  const formData = new FormData();
  formData.append('path', current_root);
  for (let i = 0; i < files.length; i++) {
    formData.append('files-' + i, files[i]);
  }
  pendingDropFiles = null;
  $('#loadingToast').show();
  $.ajax({
    url: '/upload',
    type: 'post',
    data: formData,
    processData: false,
    contentType: false,
    success: function () {
      showToast('上传完成');
    },
    error: function () {
      showToast('上传失败，请重试');
    },
    complete: function () {
      $('#loadingToast').hide();
      listFile(current_root);
    }
  });
}

function newFolder() {
  const input = document.getElementById('newFolderContent');
  input.value = '';
  document.getElementById('newFolder').style.display = 'flex';
  setTimeout(function () { input.focus(); }, 60);
}

function doNewFolder(yes) {
  document.getElementById('newFolder').style.display = 'none';
  if (yes !== 1) return;
  const name = document.getElementById('newFolderContent').value.trim();
  if (!name) return;
  $('#loadingToast').show();
  $.post('/newFolder', { path: current_root, name: '' + name }, function () {
    $('#loadingToast').hide();
    showToast('文件夹已创建');
    listFile(current_root);
  }).fail(function () {
    $('#loadingToast').hide();
    showToast('创建失败');
  });
}

function delFolder() {
  document.getElementById('delFolderContent').textContent = '确定删除目录「' + current_root + '」及其内容吗？';
  document.getElementById('delFolder').style.display = 'flex';
}

function doDelFolder(yes) {
  document.getElementById('delFolder').style.display = 'none';
  if (yes !== 1) return;
  $('#loadingToast').show();
  $.post('/delFolder', { path: current_root }, function () {
    $('#loadingToast').hide();
    showToast('文件夹已删除');
    listFile(current_parent);
  }).fail(function () {
    $('#loadingToast').hide();
    showToast('删除失败');
  });
}

function delFile() {
  hideFileInfo();
  document.getElementById('delFileContent').textContent = '确定删除文件「' + current_file + '」吗？';
  document.getElementById('delFile').style.display = 'flex';
}

function doDelFile(yes) {
  document.getElementById('delFile').style.display = 'none';
  if (yes !== 1) return;
  $('#loadingToast').show();
  $.post('/delFile', { path: current_file }, function () {
    $('#loadingToast').hide();
    showToast('文件已删除');
    listFile(current_root);
  }).fail(function () {
    $('#loadingToast').hide();
    showToast('删除失败');
  });
}

/* ==================== 初始化与键盘/拖拽事件 ==================== */
(function init() {
  const host = window.location.hostname || '电视已连接';
  document.querySelectorAll('.status-host').forEach(function (el) {
    el.textContent = el.closest('.desktop-sidebar') ? ('已连接 · ' + host) : ('电视已连接 · ' + host);
  });

  renderRecent('search');
  renderRecent('push');
  renderRecent('api');

  const searchInput = document.getElementById('search_key_word');
  if (searchInput) {
    searchInput.addEventListener('input', toggleClearBtn);
    searchInput.addEventListener('keydown', function (e) {
      if (e.key === 'Enter') {
        e.preventDefault();
        search();
      }
    });
  }

  const pushInput = document.getElementById('push_url');
  if (pushInput) {
    pushInput.addEventListener('keydown', function (e) {
      if (e.key === 'Enter') {
        e.preventDefault();
        push();
      }
    });
  }

  const apiInput = document.getElementById('diy_api_url');
  if (apiInput) {
    apiInput.addEventListener('keydown', function (e) {
      if (e.key === 'Enter') {
        e.preventDefault();
        api();
      }
    });
  }

  const folderInput = document.getElementById('newFolderContent');
  if (folderInput) {
    folderInput.addEventListener('keydown', function (e) {
      if (e.key === 'Enter') {
        e.preventDefault();
        doNewFolder(1);
      }
    });
  }

  document.addEventListener('keydown', function (e) {
    if (e.key === 'Escape') {
      hideFileInfo();
      document.getElementById('uploadTip').style.display = 'none';
      document.getElementById('newFolder').style.display = 'none';
      document.getElementById('delFolder').style.display = 'none';
      document.getElementById('delFile').style.display = 'none';
    }
  });

  // 电脑端拖拽上传支持
  const dropZone = document.getElementById('dropZone');
  if (dropZone) {
    ['dragenter', 'dragover'].forEach(function (ev) {
      dropZone.addEventListener(ev, function (e) {
        e.preventDefault();
        e.stopPropagation();
        dropZone.classList.add('drag-over');
      });
    });
    ['dragleave', 'drop'].forEach(function (ev) {
      dropZone.addEventListener(ev, function (e) {
        e.preventDefault();
        e.stopPropagation();
        dropZone.classList.remove('drag-over');
      });
    });
    dropZone.addEventListener('drop', function (e) {
      if (e.dataTransfer && e.dataTransfer.files && e.dataTransfer.files.length > 0) {
        uploadTip(e.dataTransfer.files);
      }
    });
  }

  // 根据入口 URL 自动定位视图：从配置/推送扫码进来直接进高级管理，否则默认极简搜片
  const href = window.location.href;
  if (href.indexOf('push.html') > 0 || href.indexOf('api.html') > 0 || href.indexOf('all.html') > 0 || href.indexOf('manage') > 0) {
    switchView('manage');
  } else {
    switchView('search');
  }
})();
