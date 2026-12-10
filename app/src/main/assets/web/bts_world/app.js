window.BTSApp = (function () {
  let state = {
    path: '',
    category: '',
    btsConfig: { heroTitle: 'Borahae Universe', heroMessage: '', surpriseMessage: '', customTracks: [] },
    info: null
  };

  const MEMBERS = [
    { name: 'Integrante 01', role: 'Líder • Espaço Reservado', badge: '💜' },
    { name: 'Integrante 02', role: 'Vocal • Espaço Reservado', badge: '✨' },
    { name: 'Integrante 03', role: 'Rap & Produção • Espaço Reservado', badge: '🎧' },
    { name: 'Integrante 04', role: 'Performance • Espaço Reservado', badge: '🌟' },
    { name: 'Integrante 05', role: 'Vocal & Dança • Espaço Reservado', badge: '🦋' },
    { name: 'Integrante 06', role: 'Visual • Espaço Reservado', badge: '🌙' },
    { name: 'Integrante 07', role: 'Main Vocal • Espaço Reservado', badge: '🎶' }
  ];

  const ALBUMS = [
    { title: 'Álbum Roxo • Coleção I', desc: 'Espaço reservado para suas capas, fotos de turnê e faixas.' },
    { title: 'Álbum Lilás • Coleção II', desc: 'Envie imagens ou músicas na aba Arquivos para exibir automaticamente aqui.' },
    { title: 'Memórias & Extras', desc: 'Organize seus arquivos e crie pastas dedicadas no Gerenciador.' }
  ];

  async function init() {
    bindEvents();
    window.addEventListener('ms:unauthorized', showLogin);
    const pub = await MSClient.getPublicStatus();
    document.getElementById('login-server-name').textContent = pub.serverName || 'MultiServer Android';
    if (pub.publicWifiWarning) {
      document.getElementById('login-wifi-warning').style.display = 'block';
    }
    if (pub.authenticated) {
      await enterApp();
    } else {
      showLogin();
    }
  }

  function showLogin() {
    document.getElementById('login-view').style.display = 'flex';
    document.getElementById('app-view').style.display = 'none';
  }

  async function enterApp() {
    try {
      const info = await MSClient.getInfo();
      state.info = info;
      document.getElementById('login-view').style.display = 'none';
      document.getElementById('app-view').style.display = 'flex';
      document.getElementById('hdr-server').textContent = info.serverName + ' • ' + info.localIp + ':' + info.port;
      document.getElementById('stat-ip').textContent = info.localIp + ':' + info.port;
      document.getElementById('stat-uptime').textContent = MSClient.formatUptime(info.uptimeSeconds);
      document.getElementById('stat-devices').textContent = info.connectedCount;
      document.getElementById('app-wifi-warning').style.display = info.publicWifiWarning ? 'block' : 'none';

      renderAlbums();
      renderMembers();
      await loadBtsConfig();
      await loadGallery();
      await loadPlaylist();
      await loadFiles();
    } catch (e) {
      showLogin();
    }
  }

  function bindEvents() {
    document.getElementById('login-form').addEventListener('submit', async function (e) {
      e.preventDefault();
      const errEl = document.getElementById('login-error');
      errEl.textContent = '';
      try {
        await MSClient.login(document.getElementById('login-password').value);
        document.getElementById('login-password').value = '';
        await enterApp();
      } catch (err) {
        errEl.textContent = err.message;
      }
    });

    document.getElementById('btn-logout').addEventListener('click', function () {
      MSClient.logout();
    });

    document.querySelectorAll('#bts-nav .nav-pill').forEach(function (btn) {
      btn.addEventListener('click', function () {
        switchTab(btn.dataset.tab);
      });
    });

    document.getElementById('btn-reveal-surprise').addEventListener('click', function () {
      document.getElementById('surprise-text').textContent = state.btsConfig.surpriseMessage;
      document.getElementById('surprise-reveal').style.display = 'block';
    });

    document.getElementById('btn-save-bts-msg').addEventListener('click', async function () {
      try {
        const payload = {
          heroTitle: document.getElementById('edit-hero-title').value,
          heroMessage: document.getElementById('edit-hero-msg').value,
          surpriseMessage: document.getElementById('edit-surprise-msg').value,
          tracks: state.btsConfig.customTracks
        };
        await MSClient.saveBtsContent(payload);
        await loadBtsConfig();
        document.getElementById('bts-save-status').textContent = 'Mensagens salvas com sucesso!';
        MSClient.showToast('Mensagens atualizadas');
      } catch (err) {
        MSClient.showToast(err.message);
      }
    });

    document.getElementById('btn-add-track').addEventListener('click', async function () {
      const title = document.getElementById('ext-track-title').value.trim();
      const artist = document.getElementById('ext-track-artist').value.trim() || 'Link Externo';
      const url = document.getElementById('ext-track-url').value.trim();
      if (!title || !url) {
        MSClient.showToast('Preencha título e URL da faixa.');
        return;
      }
      const tracks = (state.btsConfig.customTracks || []).filter(function (t) { return t.sourceUrl; });
      tracks.push({ id: 'ext_' + Date.now(), title: title, artist: artist, sourceUrl: url, isExternalLink: true });
      await MSClient.saveBtsContent({
        heroTitle: state.btsConfig.heroTitle,
        heroMessage: state.btsConfig.heroMessage,
        surpriseMessage: state.btsConfig.surpriseMessage,
        tracks: tracks
      });
      document.getElementById('ext-track-title').value = '';
      document.getElementById('ext-track-artist').value = '';
      document.getElementById('ext-track-url').value = '';
      await loadBtsConfig();
      await loadPlaylist();
      MSClient.showToast('Faixa adicionada à playlist');
    });

    document.querySelectorAll('#cat-chips .chip').forEach(function (chip) {
      chip.addEventListener('click', function () {
        document.querySelectorAll('#cat-chips .chip').forEach(function (c) { c.classList.remove('active'); });
        chip.classList.add('active');
        state.category = chip.dataset.cat;
        state.path = '';
        loadFiles();
      });
    });

    document.getElementById('btn-files-back').addEventListener('click', function () {
      if (state.category) {
        state.category = '';
        document.querySelectorAll('#cat-chips .chip').forEach(function (c) {
          c.classList.toggle('active', c.dataset.cat === '');
        });
      } else if (state.path) {
        const idx = state.path.lastIndexOf('/');
        state.path = idx >= 0 ? state.path.substring(0, idx) : '';
      }
      loadFiles();
    });

    document.getElementById('btn-new-folder').addEventListener('click', async function () {
      const name = await MSClient.openPromptModal('Nova Pasta', 'Nome da nova pasta', '');
      if (!name) return;
      try {
        await MSClient.createFolder(state.path, name);
        await loadFiles();
        MSClient.showToast('Pasta criada');
      } catch (err) {
        MSClient.showToast(err.message);
      }
    });

    document.getElementById('file-upload-input').addEventListener('change', async function (e) {
      const files = e.target.files;
      if (!files || !files.length) return;
      const prog = document.getElementById('upload-progress');
      try {
        await MSClient.uploadFiles(state.path, files, function (pct) {
          prog.textContent = 'Enviando arquivos: ' + pct + '%';
        });
        prog.textContent = 'Upload concluído!';
        await loadFiles();
        await loadGallery();
        await loadPlaylist();
        MSClient.showToast('Upload concluído');
      } catch (err) {
        prog.textContent = 'Erro: ' + err.message;
      }
      e.target.value = '';
    });
  }

  function switchTab(tab) {
    document.querySelectorAll('#bts-nav .nav-pill').forEach(function (b) {
      b.classList.toggle('active', b.dataset.tab === tab);
    });
    document.querySelectorAll('.tab-panel').forEach(function (p) {
      p.classList.toggle('active', p.id === 'tab-' + tab);
    });
  }

  async function loadBtsConfig() {
    const cfg = await MSClient.getBtsContent();
    state.btsConfig = cfg;
    document.getElementById('home-hero-title').textContent = cfg.heroTitle;
    document.getElementById('home-hero-msg').textContent = cfg.heroMessage;
    document.getElementById('edit-hero-title').value = cfg.heroTitle;
    document.getElementById('edit-hero-msg').value = cfg.heroMessage;
    document.getElementById('edit-surprise-msg').value = cfg.surpriseMessage;
  }

  async function loadGallery() {
    const grid = document.getElementById('gallery-grid');
    const data = await MSClient.listFiles({ category: 'images' });
    const items = data.items || [];
    if (!items.length) {
      grid.innerHTML =
        '<div class="gallery-tile"><img src="/shared/bts_hero.jpg" alt="Banner Roxo"/><div class="cap">Espaço Reservado • Banner Roxo</div></div>' +
        '<div class="gallery-tile"><img src="/shared/bts_album.jpg" alt="Arte Lilás"/><div class="cap">Espaço Reservado • Arte Lilás</div></div>';
      return;
    }
    grid.innerHTML = items.map(function (item, idx) {
      return '<div class="gallery-tile" data-idx="' + idx + '">' +
        '<img src="' + MSClient.streamUrl(item.path) + '" alt="' + MSClient.escapeHtml(item.name) + '" loading="lazy"/>' +
        '<div class="cap">' + MSClient.escapeHtml(item.name) + '</div></div>';
    }).join('');
    grid.querySelectorAll('.gallery-tile').forEach(function (tile) {
      tile.addEventListener('click', function () {
        MSClient.openPreview(items[Number(tile.dataset.idx)]);
      });
    });
  }

  function renderAlbums() {
    document.getElementById('albums-grid').innerHTML = ALBUMS.map(function (a) {
      return '<div class="album-card"><img src="/shared/bts_album.jpg" alt="Capa"/><h3>' +
        MSClient.escapeHtml(a.title) + '</h3><p class="muted">' + MSClient.escapeHtml(a.desc) + '</p></div>';
    }).join('');
  }

  function renderMembers() {
    document.getElementById('members-grid').innerHTML = MEMBERS.map(function (m) {
      return '<div class="member-card"><div class="member-avatar">' + m.badge + '</div><h4>' +
        MSClient.escapeHtml(m.name) + '</h4><p class="muted">' + MSClient.escapeHtml(m.role) + '</p></div>';
    }).join('');
  }

  async function loadPlaylist() {
    const audioRes = await MSClient.listFiles({ category: 'audio' });
    const localTracks = (audioRes.items || []).map(function (item) {
      return {
        title: item.name,
        artist: 'Arquivo do Servidor (' + MSClient.formatBytes(item.sizeBytes) + ')',
        url: MSClient.streamUrl(item.path)
      };
    });
    const custom = (state.btsConfig.customTracks || []).filter(function (t) { return t.sourceUrl; }).map(function (t) {
      return { title: t.title, artist: t.artist + ' (Link Externo)', url: t.sourceUrl };
    });
    const all = localTracks.concat(custom);
    const listEl = document.getElementById('playlist-list');
    if (!all.length) {
      listEl.innerHTML = '<p class="muted">Nenhum áudio encontrado ainda. Envie áudios para a pasta Áudios ou adicione um link externo acima.</p>';
      return;
    }
    listEl.innerHTML = all.map(function (tr, i) {
      return '<div class="track-row" data-idx="' + i + '"><div><strong>🎵 ' + MSClient.escapeHtml(tr.title) +
        '</strong><div class="muted">' + MSClient.escapeHtml(tr.artist) + '</div></div><button class="btn-mini">Tocar</button></div>';
    }).join('');
    listEl.querySelectorAll('.track-row').forEach(function (row) {
      row.addEventListener('click', function () {
        const tr = all[Number(row.dataset.idx)];
        document.getElementById('now-playing-title').textContent = tr.title;
        document.getElementById('now-playing-artist').textContent = tr.artist;
        const audio = document.getElementById('bts-audio');
        audio.src = tr.url;
        audio.play().catch(function () {});
      });
    });
  }

  async function loadFiles() {
    document.getElementById('bts-current-path').textContent = state.category
      ? ('Categoria: ' + state.category)
      : (state.path ? ('/' + state.path) : 'Raiz do servidor');

    const res = await MSClient.listFiles({
      path: state.path,
      category: state.category
    });
    const items = res.items || [];
    const listEl = document.getElementById('files-list');
    if (!items.length) {
      listEl.innerHTML = '<div class="lilac-card"><p class="muted">Pasta vazia. Use o botão Upload ou + Nova Pasta.</p></div>';
      return;
    }
    listEl.innerHTML = items.map(function (item, idx) {
      const meta = item.isDirectory ? 'Pasta' : MSClient.formatBytes(item.sizeBytes);
      const actions = item.isDirectory
        ? '<button class="btn-mini" data-act="open" data-idx="' + idx + '">Abrir</button>'
        : (MSClient.isPreviewable(item) ? '<button class="btn-mini" data-act="preview" data-idx="' + idx + '">Ver</button>' : '') +
          '<a class="btn-mini" href="' + MSClient.downloadUrl(item.path) + '" download="' + MSClient.escapeHtml(item.name) + '">Baixar</a>';
      const writeBtns = item.canWrite
        ? '<button class="btn-mini" data-act="rename" data-idx="' + idx + '">Renomear</button>' +
          '<button class="btn-mini danger" data-act="delete" data-idx="' + idx + '">Excluir</button>'
        : '';
      return '<div class="file-row"><div class="file-main" data-act="' + (item.isDirectory ? 'open' : 'preview') + '" data-idx="' + idx + '">' +
        '<span>' + MSClient.fileIcon(item) + '</span><div><strong>' + MSClient.escapeHtml(item.name) + '</strong><div class="muted">' + MSClient.escapeHtml(meta) + '</div></div></div>' +
        '<div class="file-actions">' + actions + writeBtns + '</div></div>';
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
            try {
              await MSClient.renameItem(item.path, n);
              await loadFiles();
              MSClient.showToast('Renomeado');
            } catch (err) { MSClient.showToast(err.message); }
          }
        } else if (act === 'delete') {
          const ok = await MSClient.openConfirmModal('Confirmar Exclusão', 'Deseja excluir permanentemente "' + item.name + '"?');
          if (ok) {
            try {
              await MSClient.deleteItem(item.path);
              await loadFiles();
              await loadGallery();
              await loadPlaylist();
              MSClient.showToast('Item excluído');
            } catch (err) { MSClient.showToast(err.message); }
          }
        }
      });
    });
  }

  document.addEventListener('DOMContentLoaded', init);
  return { switchTab: switchTab };
})();
