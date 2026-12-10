window.GoogleApp = (function () {
  let state = { path: '', category: '', query: '' };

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
      document.getElementById('app-view').style.display = 'block';
      document.getElementById('g-server-title').textContent = info.serverName;
      document.getElementById('g-share-meta').textContent =
        'http://' + info.localIp + ':' + info.port + ' • ' + info.connectedCount + ' dispositivo(s) • ' + MSClient.formatUptime(info.uptimeSeconds);
      document.getElementById('app-wifi-warning').style.display = info.publicWifiWarning ? 'block' : 'none';
      await loadRecent();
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
    document.getElementById('btn-app-grid').addEventListener('click', function (e) {
      e.stopPropagation();
      document.getElementById('g-app-launcher').classList.toggle('open');
    });
    document.addEventListener('click', function (e) {
      const l = document.getElementById('g-app-launcher');
      if (l.classList.contains('open') && !l.contains(e.target)) l.classList.remove('open');
    });

    document.getElementById('g-search').addEventListener('input', function (e) {
      state.query = e.target.value;
      loadFiles();
    });

    document.querySelectorAll('.g-pill').forEach(function (p) {
      p.addEventListener('click', function () { openCategory(p.dataset.cat); });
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
      const st = document.getElementById('g-upload-status');
      try {
        await MSClient.uploadFiles(state.path, files, function (p) { st.textContent = 'Enviando: ' + p + '%'; });
        st.textContent = 'Arquivos enviados!';
        await loadFiles();
        await loadRecent();
        MSClient.showToast('Upload concluído');
      } catch (err) {
        st.textContent = 'Erro: ' + err.message;
      }
      e.target.value = '';
    });
  }

  function openCategory(cat) {
    state.category = cat;
    state.path = '';
    document.getElementById('g-app-launcher').classList.remove('open');
    document.querySelectorAll('.g-pill').forEach(function (p) { p.classList.toggle('active', p.dataset.cat === cat); });
    loadFiles();
  }

  async function loadRecent() {
    const res = await MSClient.listFiles({ category: 'all' });
    const items = (res.items || []).slice(0, 6);
    const el = document.getElementById('g-recent-strip');
    if (!items.length) {
      el.innerHTML = '<div class="g-recent-card"><small class="g-muted">Envie arquivos para vê-los aqui</small></div>';
      return;
    }
    el.innerHTML = items.map(function (it, i) {
      return '<div class="g-recent-card" data-ridx="' + i + '"><div>' + MSClient.fileIcon(it) + '</div><strong>' +
        MSClient.escapeHtml(it.name) + '</strong><small class="g-muted">' + MSClient.formatBytes(it.sizeBytes) + '</small></div>';
    }).join('');
    el.querySelectorAll('.g-recent-card').forEach(function (card) {
      card.addEventListener('click', function () {
        const it = items[Number(card.dataset.ridx)];
        if (MSClient.isPreviewable(it)) MSClient.openPreview(it);
        else window.location.href = MSClient.downloadUrl(it.path);
      });
    });
  }

  async function loadFiles() {
    const useSearchCat = state.query && !state.path && !state.category ? 'all' : state.category;
    const res = await MSClient.listFiles({ path: state.path, category: useSearchCat, q: state.query });
    const items = res.items || [];
    const listEl = document.getElementById('g-files-list');
    if (!items.length) {
      listEl.innerHTML = '<div class="g-row"><span class="g-muted">Nenhum arquivo encontrado.</span></div>';
      return;
    }
    listEl.innerHTML = items.map(function (item, idx) {
      const meta = item.isDirectory ? 'Pasta' : MSClient.formatBytes(item.sizeBytes);
      const btns = item.isDirectory
        ? '<button class="g-mini" data-act="open" data-idx="' + idx + '">Abrir</button>'
        : (MSClient.isPreviewable(item) ? '<button class="g-mini" data-act="preview" data-idx="' + idx + '">Visualizar</button>' : '') +
          '<a class="g-mini" href="' + MSClient.downloadUrl(item.path) + '" download="' + MSClient.escapeHtml(item.name) + '">Baixar</a>';
      const write = item.canWrite
        ? '<button class="g-mini" data-act="rename" data-idx="' + idx + '">Renomear</button>' +
          '<button class="g-mini danger" data-act="delete" data-idx="' + idx + '">Excluir</button>'
        : '';
      return '<div class="g-row"><div class="g-row-main" data-act="' + (item.isDirectory ? 'open' : 'preview') + '" data-idx="' + idx + '">' +
        '<span>' + MSClient.fileIcon(item) + '</span><div><strong>' + MSClient.escapeHtml(item.name) + '</strong><div class="g-muted">' + MSClient.escapeHtml(meta) + '</div></div></div>' +
        '<div class="g-row-actions">' + btns + write + '</div></div>';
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
            try { await MSClient.renameItem(item.path, n); await loadFiles(); await loadRecent(); MSClient.showToast('Renomeado'); }
            catch (err) { MSClient.showToast(err.message); }
          }
        } else if (act === 'delete') {
          const ok = await MSClient.openConfirmModal('Confirmar Exclusão', 'Confirmar exclusão de "' + item.name + '"?');
          if (ok) {
            try { await MSClient.deleteItem(item.path); await loadFiles(); await loadRecent(); MSClient.showToast('Excluído'); }
            catch (err) { MSClient.showToast(err.message); }
          }
        }
      });
    });
  }

  document.addEventListener('DOMContentLoaded', init);
  return { openCategory: openCategory };
})();
