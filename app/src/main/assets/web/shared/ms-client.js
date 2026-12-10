/* Shared reusable client SDK + custom UI modals for all MultiServer Android web interfaces */
window.MSClient = (function () {
  let memoryToken = '';
  function readStoredToken() {
    try { return localStorage.getItem('ms_token') || memoryToken; } catch (e) { return memoryToken; }
  }
  function writeStoredToken(tok) {
    memoryToken = tok || '';
    try {
      if (tok) localStorage.setItem('ms_token', tok);
      else localStorage.removeItem('ms_token');
    } catch (e) {}
  }

  let sessionToken = readStoredToken();

  function authHeaders(extra) {
    const h = Object.assign({}, extra || {});
    if (sessionToken) h['X-Session-Token'] = sessionToken;
    return h;
  }

  async function apiFetch(url, options) {
    const opts = Object.assign({}, options || {});
    opts.headers = authHeaders(opts.headers);
    opts.credentials = 'same-origin';
    const res = await fetch(url, opts);
    if (res.status === 401) {
      sessionToken = '';
      writeStoredToken('');
      window.dispatchEvent(new CustomEvent('ms:unauthorized'));
      throw new Error('Sessão expirada ou não autenticada.');
    }
    const text = await res.text();
    let data = {};
    try { data = text ? JSON.parse(text) : {}; } catch (e) { data = { raw: text }; }
    if (!res.ok) {
      throw new Error(data.error || ('Erro HTTP ' + res.status));
    }
    return data;
  }

  async function getPublicStatus() {
    const res = await fetch('/api/public/status', { credentials: 'same-origin', headers: authHeaders() });
    return await res.json();
  }

  async function login(password) {
    const res = await fetch('/api/login', {
      method: 'POST',
      credentials: 'same-origin',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ password: password })
    });
    const data = await res.json();
    if (!res.ok || !data.ok) {
      throw new Error(data.error || 'Senha incorreta');
    }
    sessionToken = data.token || '';
    writeStoredToken(sessionToken);
    return data;
  }

  async function logout() {
    try {
      await fetch('/api/logout', { method: 'POST', credentials: 'same-origin', headers: authHeaders() });
    } catch (e) {}
    sessionToken = '';
    writeStoredToken('');
    window.dispatchEvent(new CustomEvent('ms:unauthorized'));
  }

  function getInfo() {
    return apiFetch('/api/info');
  }

  function listFiles(params) {
    const q = new URLSearchParams();
    if (params && params.path) q.set('path', params.path);
    if (params && params.category) q.set('category', params.category);
    if (params && params.q) q.set('q', params.q);
    return apiFetch('/api/files?' + q.toString());
  }

  function streamUrl(path) {
    const q = new URLSearchParams({ path: path });
    if (sessionToken) q.set('token', sessionToken);
    return '/api/stream?' + q.toString();
  }

  function downloadUrl(path) {
    const q = new URLSearchParams({ path: path });
    if (sessionToken) q.set('token', sessionToken);
    return '/api/download?' + q.toString();
  }

  function uploadFiles(targetPath, fileList, onProgress) {
    return new Promise(function (resolve, reject) {
      const form = new FormData();
      for (let i = 0; i < fileList.length; i++) {
        form.append('file', fileList[i], fileList[i].name);
      }
      const q = new URLSearchParams();
      if (targetPath) q.set('path', targetPath);
      const xhr = new XMLHttpRequest();
      xhr.open('POST', '/api/upload?' + q.toString(), true);
      if (sessionToken) xhr.setRequestHeader('X-Session-Token', sessionToken);
      xhr.upload.onprogress = function (e) {
        if (e.lengthComputable && typeof onProgress === 'function') {
          onProgress(Math.round((e.loaded / e.total) * 100));
        }
      };
      xhr.onload = function () {
        if (xhr.status === 401) {
          sessionToken = '';
          writeStoredToken('');
          window.dispatchEvent(new CustomEvent('ms:unauthorized'));
          reject(new Error('Sessão expirada'));
          return;
        }
        try {
          const res = JSON.parse(xhr.responseText || '{}');
          if (xhr.status >= 200 && xhr.status < 300) resolve(res);
          else reject(new Error(res.error || 'Erro no upload'));
        } catch (e) {
          reject(new Error('Resposta inválida do servidor'));
        }
      };
      xhr.onerror = function () { reject(new Error('Falha na conexão de rede')); };
      xhr.send(form);
    });
  }

  function createFolder(parentPath, name) {
    return apiFetch('/api/mkdir', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ path: parentPath || '', name: name })
    });
  }

  function renameItem(path, newName) {
    return apiFetch('/api/rename', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ path: path, newName: newName })
    });
  }

  function deleteItem(path) {
    return apiFetch('/api/delete', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ path: path, confirmed: true })
    });
  }

  function getBtsContent() {
    return apiFetch('/api/bts/content');
  }

  function saveBtsContent(payload) {
    return apiFetch('/api/bts/content', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload)
    });
  }

  function formatBytes(bytes) {
    if (!bytes || bytes <= 0) return '0 B';
    const units = ['B', 'KB', 'MB', 'GB', 'TB'];
    const i = Math.min(Math.floor(Math.log(bytes) / Math.log(1024)), units.length - 1);
    return (bytes / Math.pow(1024, i)).toFixed(i === 0 ? 0 : 1) + ' ' + units[i];
  }

  function formatUptime(sec) {
    sec = Math.max(0, Number(sec || 0));
    const h = String(Math.floor(sec / 3600)).padStart(2, '0');
    const m = String(Math.floor((sec % 3600) / 60)).padStart(2, '0');
    const s = String(sec % 60).padStart(2, '0');
    return h + ':' + m + ':' + s;
  }

  function fileIcon(item) {
    if (item.isDirectory) return '📁';
    const mime = (item.mimeType || '').toLowerCase();
    const name = (item.name || '').toLowerCase();
    if (mime.startsWith('image/') || /\.(jpg|jpeg|png|webp|gif|svg)$/.test(name)) return '🖼️';
    if (mime.startsWith('video/') || /\.(mp4|mkv|webm|mov|avi)$/.test(name)) return '🎬';
    if (mime.startsWith('audio/') || /\.(mp3|wav|ogg|m4a|flac|aac)$/.test(name)) return '🎵';
    if (mime === 'application/pdf' || name.endsWith('.pdf')) return '📕';
    if (mime.startsWith('text/') || /\.(txt|md|json|xml|csv|html|css|js|kt)$/.test(name)) return '📝';
    if (/\.(zip|rar|7z|tar|gz)$/.test(name)) return '🗜️';
    return '📄';
  }

  function isPreviewable(item) {
    if (item.isDirectory) return false;
    const mime = (item.mimeType || '').toLowerCase();
    const name = (item.name || '').toLowerCase();
    return mime.startsWith('image/') ||
      mime.startsWith('audio/') ||
      mime.startsWith('video/') ||
      mime === 'application/pdf' ||
      mime.startsWith('text/') ||
      /\.(jpg|jpeg|png|webp|gif|mp3|wav|ogg|m4a|mp4|webm|pdf|txt|md|json|csv|log)$/.test(name);
  }

  function closeModal() {
    const modal = document.getElementById('ms-modal');
    const body = document.getElementById('ms-modal-body');
    if (body) body.innerHTML = '';
    if (modal) modal.classList.remove('open');
  }

  function ensureModalBackdropClose() {
    const modal = document.getElementById('ms-modal');
    if (modal && !modal.dataset.boundClose) {
      modal.dataset.boundClose = '1';
      modal.addEventListener('click', function (e) {
        if (e.target === modal) closeModal();
      });
    }
  }

  function openPreview(item) {
    ensureModalBackdropClose();
    const modal = document.getElementById('ms-modal');
    const titleEl = document.getElementById('ms-modal-title');
    const bodyEl = document.getElementById('ms-modal-body');
    titleEl.textContent = item.name;
    const url = streamUrl(item.path);
    const mime = (item.mimeType || '').toLowerCase();
    const name = (item.name || '').toLowerCase();

    if (mime.startsWith('image/') || /\.(jpg|jpeg|png|webp|gif|svg)$/.test(name)) {
      bodyEl.innerHTML = '<img class="ms-preview-media" src="' + url + '" alt="' + escapeHtml(item.name) + '"/>';
    } else if (mime.startsWith('video/') || /\.(mp4|webm|mkv|mov)$/.test(name)) {
      bodyEl.innerHTML = '<video class="ms-preview-media" controls autoplay src="' + url + '"></video>';
    } else if (mime.startsWith('audio/') || /\.(mp3|wav|ogg|m4a|flac)$/.test(name)) {
      bodyEl.innerHTML = '<div class="ms-audio-wrap"><div class="ms-audio-icon">🎵</div><audio controls autoplay style="width:100%" src="' + url + '"></audio></div>';
    } else if (mime === 'application/pdf' || name.endsWith('.pdf')) {
      bodyEl.innerHTML = '<iframe class="ms-preview-frame" src="' + url + '"></iframe>';
    } else {
      bodyEl.innerHTML = '<div id="ms-text-preview" class="ms-preview-text">Carregando visualização...</div>';
      fetch(url, { credentials: 'same-origin', headers: authHeaders() })
        .then(function (r) { return r.text(); })
        .then(function (txt) {
          const box = document.getElementById('ms-text-preview');
          if (box) box.textContent = txt.slice(0, 120000);
        })
        .catch(function () {
          const box = document.getElementById('ms-text-preview');
          if (box) box.textContent = 'Não foi possível carregar o arquivo.';
        });
    }
    modal.classList.add('open');
  }

  function openPromptModal(title, placeholder, initialValue) {
    ensureModalBackdropClose();
    return new Promise(function (resolve) {
      const modal = document.getElementById('ms-modal');
      const titleEl = document.getElementById('ms-modal-title');
      const bodyEl = document.getElementById('ms-modal-body');
      titleEl.textContent = title;
      bodyEl.innerHTML =
        '<form id="ms-prompt-form" class="ms-dialog-form">' +
        '<input id="ms-prompt-input" class="ms-dialog-input" type="text" placeholder="' + escapeHtml(placeholder || '') + '" value="' + escapeHtml(initialValue || '') + '" required />' +
        '<div class="ms-dialog-actions">' +
        '<button type="button" id="ms-prompt-cancel" class="ms-dialog-btn cancel">Cancelar</button>' +
        '<button type="submit" class="ms-dialog-btn confirm">Confirmar</button>' +
        '</div></form>';
      modal.classList.add('open');
      const input = document.getElementById('ms-prompt-input');
      input.focus();
      input.select();
      document.getElementById('ms-prompt-cancel').onclick = function () {
        closeModal();
        resolve(null);
      };
      document.getElementById('ms-prompt-form').onsubmit = function (e) {
        e.preventDefault();
        const val = input.value.trim();
        closeModal();
        resolve(val || null);
      };
    });
  }

  function openConfirmModal(title, message) {
    ensureModalBackdropClose();
    return new Promise(function (resolve) {
      const modal = document.getElementById('ms-modal');
      const titleEl = document.getElementById('ms-modal-title');
      const bodyEl = document.getElementById('ms-modal-body');
      titleEl.textContent = title;
      bodyEl.innerHTML =
        '<div class="ms-dialog-form">' +
        '<p class="ms-dialog-msg">' + escapeHtml(message) + '</p>' +
        '<div class="ms-dialog-actions">' +
        '<button type="button" id="ms-confirm-cancel" class="ms-dialog-btn cancel">Cancelar</button>' +
        '<button type="button" id="ms-confirm-ok" class="ms-dialog-btn danger">Confirmar</button>' +
        '</div></div>';
      modal.classList.add('open');
      document.getElementById('ms-confirm-cancel').onclick = function () {
        closeModal();
        resolve(false);
      };
      document.getElementById('ms-confirm-ok').onclick = function () {
        closeModal();
        resolve(true);
      };
    });
  }

  function showToast(msg) {
    let toast = document.getElementById('ms-toast');
    if (!toast) {
      toast = document.createElement('div');
      toast.id = 'ms-toast';
      toast.className = 'ms-toast';
      document.body.appendChild(toast);
    }
    toast.textContent = msg;
    toast.classList.add('show');
    clearTimeout(toast._timer);
    toast._timer = setTimeout(function () { toast.classList.remove('show'); }, 3000);
  }

  function escapeHtml(str) {
    return String(str || '')
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');
  }

  return {
    getPublicStatus: getPublicStatus,
    login: login,
    logout: logout,
    getInfo: getInfo,
    listFiles: listFiles,
    streamUrl: streamUrl,
    downloadUrl: downloadUrl,
    uploadFiles: uploadFiles,
    createFolder: createFolder,
    renameItem: renameItem,
    deleteItem: deleteItem,
    getBtsContent: getBtsContent,
    saveBtsContent: saveBtsContent,
    formatBytes: formatBytes,
    formatUptime: formatUptime,
    fileIcon: fileIcon,
    isPreviewable: isPreviewable,
    openPreview: openPreview,
    openPromptModal: openPromptModal,
    openConfirmModal: openConfirmModal,
    closeModal: closeModal,
    showToast: showToast,
    escapeHtml: escapeHtml
  };
})();
