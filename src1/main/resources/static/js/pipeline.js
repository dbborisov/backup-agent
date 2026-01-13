(function() {
  const paletteButtons = document.querySelectorAll('[data-step-type]');
  const list = document.querySelector('#pipeline-list');
  const payloadField = document.querySelector('#stepsPayload');
  const stepTemplate = document.querySelector('#step-card-template');

  function updatePayload() {
    const cards = list.querySelectorAll('.step-card');
    const arr = [];
    let ord = 1;
    cards.forEach(card => {
      const type = card.dataset.type;
      const params = {};
      card.querySelectorAll('[data-param]').forEach(input => {
        const key = input.dataset.param;
        if (input.type === 'checkbox') {
          params[key] = input.checked;
        } else {
          if (input.value) params[key] = input.value;
        }
      });
      arr.push({ ord: ord++, type: type, params: params });
      const ordEl = card.querySelector('.step-ord');
      if (ordEl) ordEl.textContent = ord - 1;
    });
    payloadField.value = JSON.stringify(arr);
  }

  function addCard(type) {
    const clone = stepTemplate.content.cloneNode(true);
    const card = clone.querySelector('.step-card');
    card.dataset.type = type;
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
    updatePayload();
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
          Object.entries(item.params || {}).forEach(([k,v]) => {
            const input = card.querySelector(`[data-param=\"${k}\"]`);
            if (input) {
              if (input.type === 'checkbox') input.checked = !!v;
              else input.value = v;
            }
          });
        }
      });
      updatePayload();
    } catch (e) {
      console.warn('Failed to load steps payload', e);
    }
  }

  loadInitial();
})();
