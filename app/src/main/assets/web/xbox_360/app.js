window.XboxApp = (function () {
  let state = { path: '', category: '', mediaCategory: 'images' };

  async function init() {
    bindEvents();
    window.addEventListener('ms:unauthorized', showLogin);
    const pub = await MSClient.getPublicStatus();
    document.getElementById('login-server-name').textContent = pub.serverName || 'MultiServer Android';
    if (pub.publicWifiWarning) document.getElementById('login-wifi-warning').style.display = 'block';
    if (pub.authenticated) await enterApp();
    else showLogin();
  }

  function showLogin() {
    document.getElementById('login-view').style.display = 'flex';
    document.getElementById('app-view').style.display = 'none';
  }

  async function enterApp() {
    try {
      const info = await MSClient.getInfo();
      document.getElementById('login-view').style.display = 'none';
      document.getElementById('app-view').style.display = 'flex';
      document.getElementById('x-server-name').textContent = info.serverName;
      document.getElementById('x-server-addr').textContent = 'ONLINE • ' + info.localIp + ':' + info.port;
      document.getElementById('x-home-meta').textContent =
        'IP ' + info.localIp + ':' + info.port + ' • ' + info.connectedCount + ' dispositivo(s) • Ativo há ' + MSClient.formatUptime(info.uptimeSeconds);
      document.getElementById('x-settings-info').innerHTML =
        'Servidor: ' + MSClient.escapeHtml(info.serverName) + '<br>IP: ' + info.localIp + '<br>Porta: ' + info.port + '<br>Modo: ' + MSClient.escapeHtml(info.remoteMode);
      document.getElementById('app-wifi-warning').style.display = info.publicWifiWarning ? 'block' : 'none';
      await loadFiles();
      await loadMedia('images');
    } catch (e) {
      showLogin();
    }
  }

  function bindEvents() {
    document.getElementById('login-form').addEventListener('submit', async function (e) {
      e.preventDefault();
      document.getElementById('login-error').textContent = '';
      try {
        await MSClient.login(document.getElementById('login-password').value);
        document.getElementById('login-password').value = '';
        await enterApp();
      } catch (err) {
        document.getElementById('login-error').textContent = err.message;
      }
    });

    document.getElementById('btn-logout').addEventListener('click', function () { MSClient.logout(); });

    document.querySelectorAll('#x-tabs .x-tab').forEach(function (t) {
      t.addEventListener('click', function () { switchTab(t.dataset.tab); });
    });

    document.getElementById('btn-back').addEventListener('click', function () {
      if (state.category) {
        state.category = '';
      } else if (state.path) {
        const idx = state.path.lastIndexOf('/');
        state.path = idx >= 0 ? state.path.substring(0, idx) : '';
      }
      loadFiles();
    });

    document.getElementById('btn-mkdir').addEventListener('click', async function () {
      const n = await MSClient.openPromptModal('Nova Pasta', 'Nome da nova pasta', '');
      if (!n) return;
      try {
        await MSClient.createFolder(state.path, n);
        await loadFiles();
        MSClient.showToast('Pasta criada');
      } catch (err) {
        MSClient.showToast(err.message);
      }
    });

    document.getElementById('file-upload').addEventListener('change', async function (e) {
      const files = e.target.files;
      if (!files || !files.length) return;
      const st = document.getElementById('x-upload-status');
      try {
        await MSClient.uploadFiles(state.path, files, function (p) { st.textContent = 'Enviando: ' + p + '%'; });
        st.textContent = 'Upload finalizado!';
        await loadFiles();
        MSClient.showToast('Upload concluído');
      } catch (err) {
        st.textContent = 'Erro: ' + err.message;
      }
      e.target.value = '';
    });
  }

  function switchTab(tab) {
    document.querySelectorAll('#x-tabs .x-tab').forEach(function (t) { t.classList.toggle('active', t.dataset.tab === tab); });
    document.querySelectorAll('.x-panel').forEach(function (p) { p.classList.toggle('active', p.id === 'tab-' + tab); });
  }

  function openFilesCategory(cat) {
    state.category = cat;
    state.path = '';
    switchTab('games');
    loadFiles();
  }

  async function loadFiles() {
    document.getElementById('x-files-heading').textContent = state.category
      ? ('Arquivos • ' + state.category.toUpperCase())
      : (state.path ? ('Arquivos / ' + state.path) : 'Biblioteca de Arquivos & Pastas');
    const res = await MSClient.listFiles({ path: state.path, category: state.category });
    renderRows(document.getElementById('x-files-list'), res.items || [], true, false);
  }

  async function loadMedia(cat) {
    state.mediaCategory = cat || state.mediaCategory;
    const res = await MSClient.listFiles({ category: state.mediaCategory });
    renderRows(document.getElementById('x-media-list'), res.items || [], false, true);
  }

  function renderRows(container, items, allowNav, isMediaView) {
    if (!items.length) {
      container.innerHTML = '<div class="x-row"><span class="x-muted">Nenhum item encontrado.</span></div>';
      return;
    }
    container.innerHTML = items.map(function (item, idx) {
      const meta = item.isDirectory ? 'Pasta' : MSClient.formatBytes(item.sizeBytes);
      const btns = item.isDirectory
        ? '<button class="x-mini" data-act="open" data-idx="' + idx + '">Abrir</button>'
        : (MSClient.isPreviewable(item) ? '<button class="x-mini" data-act="preview" data-idx="' + idx + '">Abrir</button>' : '') +
          '<a class="x-mini" href="' + MSClient.downloadUrl(item.path) + '" download="' + MSClient.escapeHtml(item.name) + '">Baixar</a>';
      const write = item.canWrite
        ? '<button class="x-mini" data-act="rename" data-idx="' + idx + '">Renomear</button>' +
          '<button class="x-mini danger" data-act="delete" data-idx="' + idx + '">Excluir</button>'
        : '';
      return '<div class="x-row"><div class="x-row-main" data-act="' + (item.isDirectory ? 'open' : 'preview') + '" data-idx="' + idx + '">' +
        '<span>' + MSClient.fileIcon(item) + '</span><div><strong>' + MSClient.escapeHtml(item.name) + '</strong><div class="x-muted">' + MSClient.escapeHtml(meta) + '</div></div></div>' +
        '<div class="x-row-btns">' + btns + write + '</div></div>';
    }).join('');

    container.querySelectorAll('[data-act]').forEach(function (el) {
      el.addEventListener('click', async function (ev) {
        ev.stopPropagation();
        const item = items[Number(el.dataset.idx)];
        const act = el.dataset.act;
        if (act === 'open' && item.isDirectory && allowNav) {
          state.category = '';
          state.path = item.path;
          await loadFiles();
        } else if (act === 'preview' && !item.isDirectory) {
          if (MSClient.isPreviewable(item)) MSClient.openPreview(item);
          else window.location.href = MSClient.downloadUrl(item.path);
        } else if (act === 'rename') {
          const n = await MSClient.openPromptModal('Renomear', 'Novo nome', item.name);
          if (n && n !== item.name) {
            try {
              await MSClient.renameItem(item.path, n);
              if (isMediaView) await loadMedia(state.mediaCategory); else await loadFiles();
              MSClient.showToast('Renomeado');
            } catch (err) { MSClient.showToast(err.message); }
          }
        } else if (act === 'delete') {
          const ok = await MSClient.openConfirmModal('Confirmar Exclusão', 'Confirmar exclusão de "' + item.name + '"?');
          if (ok) {
            try {
              await MSClient.deleteItem(item.path);
              if (isMediaView) await loadMedia(state.mediaCategory); else await loadFiles();
              MSClient.showToast('Excluído');
            } catch (err) { MSClient.showToast(err.message); }
          }
        }
      });
    });
  }

  document.addEventListener('DOMContentLoaded', init);
  return { switchTab: switchTab, openFilesCategory: openFilesCategory, loadMedia: loadMedia };
})();
