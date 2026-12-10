window.Win11App = (function () {
  let state = { path: '', category: '', query: '' };

  async function init() {
    bindEvents();
    updateClock();
    setInterval(updateClock, 15000);
    window.addEventListener('ms:unauthorized', showLogin);
    const pub = await MSClient.getPublicStatus();
    document.getElementById('login-server-name').textContent = pub.serverName || 'MultiServer Android';
    if (pub.publicWifiWarning) document.getElementById('login-wifi-warning').style.display = 'block';
    if (pub.authenticated) await enterApp();
    else showLogin();
  }

  function updateClock() {
    const now = new Date();
    document.getElementById('tray-clock').textContent =
      String(now.getHours()).padStart(2, '0') + ':' + String(now.getMinutes()).padStart(2, '0');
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
      document.getElementById('win-server-label').textContent = info.serverName;
      document.getElementById('tray-ip').textContent = info.localIp + ':' + info.port;
      document.getElementById('start-server-meta').textContent = 'ONLINE • ' + info.localIp + ':' + info.port;
      document.getElementById('win-side-info').innerHTML =
        'IP: ' + info.localIp + '<br>Porta: ' + info.port + '<br>Ativo: ' + MSClient.formatUptime(info.uptimeSeconds) + '<br>Conexões: ' + info.connectedCount;
      document.getElementById('app-wifi-warning').style.display = info.publicWifiWarning ? 'block' : 'none';
      await loadFiles();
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
    document.getElementById('btn-start').addEventListener('click', function (e) {
      e.stopPropagation();
      toggleStart();
    });

    document.addEventListener('click', function (e) {
      const menu = document.getElementById('start-menu');
      if (menu.classList.contains('open') && !menu.contains(e.target)) {
        menu.classList.remove('open');
      }
    });

    document.querySelectorAll('.side-item').forEach(function (btn) {
      btn.addEventListener('click', function () {
        openCategory(btn.dataset.cat);
      });
    });

    document.getElementById('btn-back').addEventListener('click', function () {
      if (state.category) {
        openCategory('');
        return;
      }
      if (state.path) {
        const idx = state.path.lastIndexOf('/');
        state.path = idx >= 0 ? state.path.substring(0, idx) : '';
      }
      loadFiles();
    });

    document.getElementById('search-box').addEventListener('input', function (e) {
      state.query = e.target.value;
      loadFiles();
    });

    document.getElementById('btn-new-folder').addEventListener('click', async function () {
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
      const bar = document.getElementById('upload-status');
      try {
        await MSClient.uploadFiles(state.path, files, function (p) {
          bar.textContent = 'Enviando para o Explorador: ' + p + '%';
        });
        bar.textContent = 'Upload concluído!';
        await loadFiles();
        MSClient.showToast('Upload concluído');
      } catch (err) {
        bar.textContent = 'Erro: ' + err.message;
      }
      e.target.value = '';
    });
  }

  function toggleStart(force) {
    const el = document.getElementById('start-menu');
    if (typeof force === 'boolean') el.classList.toggle('open', force);
    else el.classList.toggle('open');
  }

  function openCategory(cat) {
    state.category = cat;
    state.path = '';
    document.querySelectorAll('.side-item').forEach(function (b) {
      b.classList.toggle('active', b.dataset.cat === cat);
    });
    loadFiles();
  }

  async function loadFiles() {
    const res = await MSClient.listFiles({
      path: state.path,
      category: state.category,
      q: state.query
    });
    const items = res.items || [];
    document.getElementById('win-path-banner').textContent = state.category
      ? ('Categoria: ' + state.category)
      : (state.path ? ('Este Dispositivo / ' + state.path) : 'Área de Arquivos Compartilhados');
    document.getElementById('shared-count').textContent = items.length + ' itens';
    const listEl = document.getElementById('win-file-list');
    if (!items.length) {
      listEl.innerHTML = '<div class="win-row"><span class="win-muted">Pasta vazia. Envie arquivos ou crie uma nova pasta.</span></div>';
      return;
    }
    listEl.innerHTML = items.map(function (item, idx) {
      const meta = item.isDirectory ? 'Pasta' : MSClient.formatBytes(item.sizeBytes);
      const btns = item.isDirectory
        ? '<button class="win-mini" data-act="open" data-idx="' + idx + '">Abrir</button>'
        : (MSClient.isPreviewable(item) ? '<button class="win-mini" data-act="preview" data-idx="' + idx + '">Abrir</button>' : '') +
          '<a class="win-mini" href="' + MSClient.downloadUrl(item.path) + '" download="' + MSClient.escapeHtml(item.name) + '">Baixar</a>';
      const write = item.canWrite
        ? '<button class="win-mini" data-act="rename" data-idx="' + idx + '">Renomear</button>' +
          '<button class="win-mini danger" data-act="delete" data-idx="' + idx + '">Excluir</button>'
        : '';
      return '<div class="win-row"><div class="win-row-main" data-act="' + (item.isDirectory ? 'open' : 'preview') + '" data-idx="' + idx + '">' +
        '<span>' + MSClient.fileIcon(item) + '</span><div><strong>' + MSClient.escapeHtml(item.name) + '</strong><div class="win-muted">' + MSClient.escapeHtml(meta) + '</div></div></div>' +
        '<div class="win-row-actions">' + btns + write + '</div></div>';
    }).join('');

    listEl.querySelectorAll('[data-act]').forEach(function (el) {
      el.addEventListener('click', async function (ev) {
        ev.stopPropagation();
        const item = items[Number(el.dataset.idx)];
        const act = el.dataset.act;
        if (act === 'open' && item.isDirectory) {
          state.category = '';
          state.path = item.path;
          await loadFiles();
        } else if (act === 'preview' && !item.isDirectory) {
          if (MSClient.isPreviewable(item)) MSClient.openPreview(item);
          else window.location.href = MSClient.downloadUrl(item.path);
        } else if (act === 'rename') {
          const n = await MSClient.openPromptModal('Renomear', 'Novo nome', item.name);
          if (n && n !== item.name) {
            try { await MSClient.renameItem(item.path, n); await loadFiles(); MSClient.showToast('Renomeado'); }
            catch (err) { MSClient.showToast(err.message); }
          }
        } else if (act === 'delete') {
          const ok = await MSClient.openConfirmModal('Confirmar Exclusão', 'Deseja realmente excluir "' + item.name + '"?');
          if (ok) {
            try { await MSClient.deleteItem(item.path); await loadFiles(); MSClient.showToast('Excluído'); }
            catch (err) { MSClient.showToast(err.message); }
          }
        }
      });
    });
  }

  document.addEventListener('DOMContentLoaded', init);
  return { openCategory: openCategory, toggleStart: toggleStart };
})();
