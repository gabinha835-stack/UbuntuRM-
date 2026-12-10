window.DefaultApp = (function () {
  let state = { path: '', category: '' };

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
      document.getElementById('hdr-name').textContent = info.serverName;
      document.getElementById('hdr-sub').textContent = 'http://' + info.localIp + ':' + info.port + ' • ONLINE';
      document.getElementById('app-wifi-warning').style.display = info.publicWifiWarning ? 'block' : 'none';
      document.getElementById('ms-info-grid').innerHTML =
        infoCard('Status', 'ONLINE') +
        infoCard('IP Local', info.localIp) +
        infoCard('Porta HTTP', info.port) +
        infoCard('Tempo Ativo', MSClient.formatUptime(info.uptimeSeconds)) +
        infoCard('Dispositivos Conectados', info.connectedCount) +
        infoCard('Modo de Acesso', info.remoteMode);
      document.getElementById('ms-settings-desc').textContent =
        'Interface ativa: ' + info.activeInterface + ' • Escrita global: ' + (info.writeAllowed ? 'Permitida' : 'Somente leitura');
      await loadFiles();
    } catch (e) {
      showLogin();
    }
  }

  function infoCard(label, val) {
    return '<div class="ms-card"><small>' + MSClient.escapeHtml(label) + '</small><strong>' + MSClient.escapeHtml(String(val)) + '</strong></div>';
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

    document.querySelectorAll('.ms-nav-btn').forEach(function (btn) {
      btn.addEventListener('click', function () {
        document.querySelectorAll('.ms-nav-btn').forEach(function (b) { b.classList.remove('active'); });
        btn.classList.add('active');
        document.querySelectorAll('.ms-tab').forEach(function (t) { t.classList.toggle('active', t.id === 'tab-' + btn.dataset.tab); });
      });
    });

    document.querySelectorAll('.ms-cat').forEach(function (cat) {
      cat.addEventListener('click', function () {
        document.querySelectorAll('.ms-cat').forEach(function (c) { c.classList.remove('active'); });
        cat.classList.add('active');
        state.category = cat.dataset.cat;
        state.path = '';
        loadFiles();
      });
    });

    document.getElementById('btn-back').addEventListener('click', function () {
      if (state.category) {
        state.category = '';
        document.querySelectorAll('.ms-cat').forEach(function (c) { c.classList.toggle('active', c.dataset.cat === ''); });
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
      const st = document.getElementById('ms-upload-status');
      try {
        await MSClient.uploadFiles(state.path, files, function (p) { st.textContent = 'Enviando: ' + p + '%'; });
        st.textContent = 'Upload concluído!';
        await loadFiles();
        MSClient.showToast('Upload concluído');
      } catch (err) {
        st.textContent = 'Erro: ' + err.message;
      }
      e.target.value = '';
    });
  }

  async function loadFiles() {
    document.getElementById('ms-current-path').textContent = state.category
      ? ('Categoria: ' + state.category)
      : (state.path ? ('/' + state.path) : 'Raiz do servidor');

    const res = await MSClient.listFiles({ path: state.path, category: state.category });
    const items = res.items || [];
    const listEl = document.getElementById('ms-file-list');
    if (!items.length) {
      listEl.innerHTML = '<div class="ms-card"><p class="ms-muted">Pasta vazia. Envie arquivos ou crie uma nova pasta.</p></div>';
      return;
    }
    listEl.innerHTML = items.map(function (item, idx) {
      const meta = item.isDirectory ? 'Pasta' : MSClient.formatBytes(item.sizeBytes);
      const btns = item.isDirectory
        ? '<button class="ms-mini" data-act="open" data-idx="' + idx + '">Abrir</button>'
        : (MSClient.isPreviewable(item) ? '<button class="ms-mini" data-act="preview" data-idx="' + idx + '">Ver</button>' : '') +
          '<a class="ms-mini" href="' + MSClient.downloadUrl(item.path) + '" download="' + MSClient.escapeHtml(item.name) + '">Baixar</a>';
      const write = item.canWrite
        ? '<button class="ms-mini" data-act="rename" data-idx="' + idx + '">Renomear</button>' +
          '<button class="ms-mini danger" data-act="delete" data-idx="' + idx + '">Excluir</button>'
        : '';
      return '<div class="ms-row"><div class="ms-row-main" data-act="' + (item.isDirectory ? 'open' : 'preview') + '" data-idx="' + idx + '">' +
        '<span>' + MSClient.fileIcon(item) + '</span><div><strong>' + MSClient.escapeHtml(item.name) + '</strong><div class="ms-muted">' + MSClient.escapeHtml(meta) + '</div></div></div>' +
        '<div class="ms-row-btns">' + btns + write + '</div></div>';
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
          const ok = await MSClient.openConfirmModal('Confirmar Exclusão', 'Confirmar exclusão de "' + item.name + '"?');
          if (ok) {
            try { await MSClient.deleteItem(item.path); await loadFiles(); MSClient.showToast('Excluído'); }
            catch (err) { MSClient.showToast(err.message); }
          }
        }
      });
    });
  }

  document.addEventListener('DOMContentLoaded', init);
  return {};
})();
