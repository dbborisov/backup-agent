(function() {
  const paletteButtons = document.querySelectorAll('[data-step-type]');
  const list = document.querySelector('#pipeline-list');
  const payloadField = document.querySelector('#stepsPayload');
  const stepTemplate = document.querySelector('#step-card-template');

  // --- FS browser modal ---
  const fsModal = document.querySelector('#fsModal');
  const fsList = document.querySelector('#fsList');
  const fsPath = document.querySelector('#fsPath');
  const fsClose = document.querySelector('#fsClose');
  const fsUp = document.querySelector('#fsUp');
  const fsRootsBtn = document.querySelector('#fsRoots');
  const fsSelectBtn = document.querySelector('#fsSelect');

  let fsTargetInput = null;
  let fsCurrentPath = null;
  let fsRoots = [];

  async function fsFetchJson(url) {
    const res = await fetch(url, { headers: { 'Accept': 'application/json' } });
    if (!res.ok) {
      const txt = await res.text();
      throw new Error(txt || ('HTTP ' + res.status));
    }
    return res.json();
  }

  async function fsLoadRoots() {
    fsRoots = await fsFetchJson('/api/fs/roots');
  }

  function fsOpen(targetInput) {
    if (!fsModal) return;
    fsTargetInput = targetInput;
    fsModal.classList.remove('hidden');
    // open to roots list
    fsShowRoots();
  }

  function fsCloseModal() {
    if (!fsModal) return;
    fsModal.classList.add('hidden');
    fsTargetInput = null;
    fsCurrentPath = null;
    if (fsList) fsList.innerHTML = '';
  }

  async function fsShowRoots() {
    try {
      if (!fsRoots.length) await fsLoadRoots();
      fsCurrentPath = null;
      fsPath.textContent = 'Roots';
      fsList.innerHTML = '';
      fsRoots.forEach(r => {
        const li = document.createElement('li');
        li.textContent = r;
        li.style.cursor = 'pointer';
        li.addEventListener('click', () => fsShowPath(r));
        fsList.appendChild(li);
      });
    } catch (e) {
      console.warn('fs roots failed', e);
    }
  }

  async function fsShowPath(path) {
    try {
      fsCurrentPath = path;
      fsPath.textContent = path;
      const items = await fsFetchJson('/api/fs/list?path=' + encodeURIComponent(path));
      fsList.innerHTML = '';
      items.forEach(it => {
        if (!it.directory) return;
        const li = document.createElement('li');
        li.textContent = '📁 ' + it.name;
        li.style.cursor = 'pointer';
        li.addEventListener('click', () => fsShowPath(it.path));
        fsList.appendChild(li);
      });
    } catch (e) {
      console.warn('fs list failed', e);
      fsList.innerHTML = '<li class="muted">' + (e.message || 'error') + '</li>';
    }
  }

  function fsGoUp() {
    if (!fsCurrentPath) return;
    const idx = fsCurrentPath.lastIndexOf('/');
    if (idx <= 0) {
      fsShowRoots();
      return;
    }
    const parent = fsCurrentPath.substring(0, idx);
    fsShowPath(parent);
  }

  if (fsClose) fsClose.addEventListener('click', fsCloseModal);
  if (fsRootsBtn) fsRootsBtn.addEventListener('click', fsShowRoots);
  if (fsUp) fsUp.addEventListener('click', fsGoUp);
  if (fsSelectBtn) {
    fsSelectBtn.addEventListener('click', () => {
      if (fsTargetInput && fsCurrentPath) {
        fsTargetInput.value = fsCurrentPath;
        updatePayload();
      }
      fsCloseModal();
    });
  }

  function updatePayload() {
    const cards = list.querySelectorAll('.step-card');
    const arr = [];
    let ord = 1;
    cards.forEach(card => {
      const type = card.dataset.type;
      const params = {};
      // before reading params, allow cards to serialize richer UI state
      if (type === 'ORACLE_STORE') {
        try { updateOracleMappingJson(card); } catch (e) {}
      }

      card.querySelectorAll('[data-param]').forEach(input => {
        const key = input.dataset.param;
        if (input.type === 'checkbox') {
          params[key] = input.checked;
        } else {
          if (input.value) params[key] = input.value;
        }
      });
      arr.push({ id: card.dataset.stepId ? parseInt(card.dataset.stepId, 10) : null, ord: ord++, type: type, params: params });
      const ordEl = card.querySelector('.step-ord');
      if (ordEl) ordEl.textContent = ord - 1;
    });
    payloadField.value = JSON.stringify(arr);
  }

  function addCard(type) {
    const clone = stepTemplate.content.cloneNode(true);
    const card = clone.querySelector('.step-card');
    card.dataset.type = type;
    delete card.dataset.stepId;
    card.querySelector('.step-title').textContent = type;
    clone.querySelectorAll('[data-type-field]').forEach(el => {
      if (el.dataset.typeField !== type) {
        el.remove();
      }
    });
    card.querySelector('.btn-up').addEventListener('click', () => move(card, -1));
    card.querySelector('.btn-down').addEventListener('click', () => move(card, 1));
    card.querySelector('.btn-remove').addEventListener('click', () => { card.remove(); updatePayload(); });
    list.appendChild(clone);

    enhanceCard(card);

    updatePayload();
  }

  function enhanceCard(card) {
    if (!card) return;
    // keep payload in sync
    card.addEventListener('input', () => updatePayload());
    card.addEventListener('change', () => updatePayload());

    // browse buttons
    card.querySelectorAll('.btn-browse').forEach(btn => {
      btn.addEventListener('click', () => {
        const key = btn.dataset.browseFor;
        const input = card.querySelector(`[data-param="${key}"]`);
        if (input) fsOpen(input);
      });
    });

    // oracle step helpers
    if (card.dataset.type === 'ORACLE_STORE') {
      enhanceOracleCard(card);
    }
  }

  async function enhanceOracleCard(card) {
    const profileSelect = card.querySelector('.profile-oracle');
    const schemaInput = card.querySelector('[data-param="schema"]');
    const tableSelect = card.querySelector('.oracle-table-select');
    const refreshBtn = card.querySelector('.btn-oracle-refresh');
    const columnsBtn = card.querySelector('.btn-oracle-columns');
    const autofillBtn = card.querySelector('.btn-oracle-autofill');

    async function refreshTables() {
      const profile = profileSelect ? profileSelect.value : '';
      const schema = schemaInput ? schemaInput.value : '';
      if (!profile) return;
      try {
        const tables = await fsFetchJson(`/api/oracle/meta/tables?profile=${encodeURIComponent(profile)}&schema=${encodeURIComponent(schema || '')}`);
        if (!tableSelect) return;
        const cur = tableSelect.value;
        tableSelect.innerHTML = '<option value="">-- select --</option>';
        (tables || []).forEach(t => {
          const opt = document.createElement('option');
          opt.value = t;
          opt.textContent = t;
          tableSelect.appendChild(opt);
        });
        if (cur) tableSelect.value = cur;
      } catch (e) {
        console.warn('oracle tables failed', e);
      }
    }

    async function loadColumns() {
      const profile = profileSelect ? profileSelect.value : '';
      const schema = schemaInput ? schemaInput.value : '';
      const table = tableSelect ? tableSelect.value : (card.querySelector('[data-param="table"]')?.value || '');
      if (!profile || !table) return;
      try {
        const cols = await fsFetchJson(`/api/oracle/meta/columns?profile=${encodeURIComponent(profile)}&schema=${encodeURIComponent(schema || '')}&table=${encodeURIComponent(table)}`);
        renderOracleMapping(card, cols);
        updateOracleMappingJson(card);
      } catch (e) {
        console.warn('oracle columns failed', e);
      }
    }

    if (profileSelect) profileSelect.addEventListener('change', refreshTables);
    if (refreshBtn) refreshBtn.addEventListener('click', refreshTables);
    if (columnsBtn) columnsBtn.addEventListener('click', loadColumns);
    if (autofillBtn) autofillBtn.addEventListener('click', () => {
      oracleAutofill(card);
      updateOracleMappingJson(card);
      updatePayload();
    });

    // try to bootstrap from existing mappingJson
    setTimeout(async () => {
      await refreshTables();
      try {
        const mappingInput = card.querySelector('[data-param="mappingJson"]');
        if (mappingInput && mappingInput.value) {
          const mj = JSON.parse(mappingInput.value);
          const cols = mj.columnsMeta || null;
          if (cols) {
            renderOracleMapping(card, cols);
            oracleApplySaved(card, mj);
          }
        }
      } catch (e) {}
    }, 0);
  }

  function renderOracleMapping(card, columns) {
    const container = card.querySelector('[data-oracle-mapping]');
    if (!container) return;
    container.innerHTML = '';

    (columns || []).forEach(col => {
      const row = document.createElement('div');
      row.className = 'map-row';
      row.dataset.col = col.name;

      const label = document.createElement('div');
      label.className = 'col';
      label.textContent = col.name + ' (' + (col.type || '') + ')';
      if (col.required) label.classList.add('req');

      const sel = document.createElement('select');
      sel.className = 'field';
      const opts = [
        ['', '-- default/skip --'],
        ['DOC_TYPE_ID', 'DOC_TYPE_ID'],
        ['EXT', 'EXT'],
        ['ARTIFACT_NAME', 'artifact name'],
        ['FILESYS_PATH', 'file path'],
        ['FILESIZE', 'file size'],
        ['NOW', 'now/sysdate'],
        ['SHA256', 'sha256'],
        ['CONST', 'constant'],
        ['FILECONTENT_BLOB', 'file content (BLOB)'],
        ['FILECONTENT_CLOB', 'file content (CLOB)']
      ];
      opts.forEach(([v,t]) => {
        const o = document.createElement('option');
        o.value = v;
        o.textContent = t;
        sel.appendChild(o);
      });

      const constWrap = document.createElement('div');
      const constInput = document.createElement('input');
      constInput.type = 'text';
      constInput.placeholder = 'value';
      constInput.className = 'field';
      constWrap.appendChild(constInput);
      constWrap.style.display = 'none';

      sel.addEventListener('change', () => {
        constWrap.style.display = (sel.value === 'CONST') ? 'block' : 'none';
        updateOracleMappingJson(card);
        updatePayload();
      });
      constInput.addEventListener('input', () => {
        updateOracleMappingJson(card);
        updatePayload();
      });

      row.appendChild(label);
      row.appendChild(sel);
      row.appendChild(constWrap);
      container.appendChild(row);
    });

    oracleAutofill(card);
  }

  function oracleAutofill(card) {
    const container = card.querySelector('[data-oracle-mapping]');
    if (!container) return;
    container.querySelectorAll('.map-row').forEach(row => {
      const col = (row.dataset.col || '').toUpperCase();
      const sel = row.querySelector('select');
      const constInput = row.querySelector('input');
      if (!sel) return;
      // only autofill if blank
      if (sel.value) return;

      const set = (val, c) => {
        sel.value = val;
        if (val === 'CONST') {
          row.children[2].style.display = 'block';
          if (constInput && c !== undefined) constInput.value = c;
        }
      };

      if (col === 'ISS_ID' || col.endsWith('_ID') && col.includes('ISS')) set('DOC_TYPE_ID');
      else if (col === 'LOGTYPE' || col === 'LOG_TYPE') set('EXT');
      else if (col === 'FILENAME' || col === 'FILE_NAME') set('ARTIFACT_NAME');
      else if (col === 'FILENAME_IN_FILESYS' || col.includes('FILESYS')) set('FILESYS_PATH');
      else if (col === 'FILESIZE' || col === 'FILE_SIZE') set('FILESIZE');
      else if (col === 'FILEDATE' || col === 'FILE_DATE') set('NOW');
      else if (col === 'SIGNATURE' || col.includes('HASH')) set('SHA256');
      else if (col === 'DOWNLOADED' || col === 'ARCHIVED' || col === 'ISACTIVE' || col === 'NOT_IN_DB' || col === 'PROCESSING_STATUS') {
        const v = (col === 'NOT_IN_DB') ? '1' : '0';
        set('CONST', v);
      }
      else if (col === 'LOG_REGISTRATION') set('CONST', 'backup-agent');
      else if (col === 'FILECONTENT' || col.includes('CONTENT')) {
        // let backend decide storage if AUTO
        set('FILECONTENT_BLOB');
      }
    });
  }

  function updateOracleMappingJson(card) {
    const mappingInput = card.querySelector('[data-param="mappingJson"]');
    if (!mappingInput) return;
    const profile = card.querySelector('.profile-oracle')?.value || '';
    const schema = card.querySelector('[data-param="schema"]')?.value || '';
    const table = card.querySelector('.oracle-table-select')?.value || '';

    const colsMeta = [];
    const map = {};
    const container = card.querySelector('[data-oracle-mapping]');
    if (container) {
      container.querySelectorAll('.map-row').forEach(row => {
        const col = row.dataset.col;
        const sel = row.querySelector('select');
        const constInput = row.querySelector('input');
        if (!col || !sel || !sel.value) return;
        const entry = { source: sel.value };
        if (sel.value === 'CONST') entry.value = (constInput ? constInput.value : '');
        map[col] = entry;
      });
      container.querySelectorAll('.map-row').forEach(row => {
        const col = row.dataset.col;
        const lbl = row.querySelector('.col')?.textContent || '';
        colsMeta.push({ name: col, type: lbl.substring(lbl.indexOf('(')+1, lbl.lastIndexOf(')')) });
      });
    }

    const obj = {
      profile,
      schema,
      table,
      columns: map,
      columnsMeta: colsMeta
    };
    mappingInput.value = JSON.stringify(obj);
  }

  function oracleApplySaved(card, mj) {
    const container = card.querySelector('[data-oracle-mapping]');
    if (!container || !mj || !mj.columns) return;
    Object.entries(mj.columns).forEach(([col, entry]) => {
      const row = container.querySelector(`.map-row[data-col="${CSS.escape(col)}"]`);
      if (!row) return;
      const sel = row.querySelector('select');
      const constInput = row.querySelector('input');
      if (!sel) return;
      sel.value = entry.source || '';
      if (sel.value === 'CONST') {
        row.children[2].style.display = 'block';
        if (constInput) constInput.value = entry.value || '';
      }
    });
  }

  function move(card, delta) {
    const siblings = Array.from(list.children);
    const idx = siblings.indexOf(card);
    const target = idx + delta;
    if (target < 0 || target >= siblings.length) return;
    if (delta < 0) {
      list.insertBefore(card, siblings[target]);
    } else {
      list.insertBefore(card, siblings[target].nextSibling);
    }
    updatePayload();
  }

  paletteButtons.forEach(btn => {
    btn.addEventListener('click', (e) => {
      e.preventDefault();
      addCard(btn.dataset.stepType);
    });
  });

  const form = document.querySelector('#procedure-form');
  if (form) {
    form.addEventListener('submit', function() {
      updatePayload();
    });
  }

  function loadInitial() {
    if (!payloadField || !payloadField.value) return;
    try {
      const arr = JSON.parse(payloadField.value);
      arr.sort((a,b) => a.ord - b.ord).forEach(item => {
        addCard(item.type);
        const card = list.lastElementChild;
        if (card) {
          if (item.id != null) card.dataset.stepId = item.id;
          Object.entries(item.params || {}).forEach(([k,v]) => {
            const input = card.querySelector(`[data-param=\"${k}\"]`);
            if (input) {
              if (input.type === 'checkbox') input.checked = !!v;
              else input.value = v;
            }
          });

          // if oracle mapping was saved, try to render from meta snapshot
          if (item.type === 'ORACLE_STORE') {
            try {
              const mappingInput = card.querySelector('[data-param="mappingJson"]');
              if (mappingInput && mappingInput.value) {
                const mj = JSON.parse(mappingInput.value);
                if (mj.columnsMeta) {
                  renderOracleMapping(card, mj.columnsMeta);
                  oracleApplySaved(card, mj);
                }
              }
            } catch (e) {}
          }
        }
      });
      updatePayload();
    } catch (e) {
      console.warn('Failed to load steps payload', e);
    }
  }

  loadInitial();
})();
