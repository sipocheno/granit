(() => {
  const root = document.documentElement;
  const themeToggle = document.getElementById('themeToggle');
  const phoneDemo = document.getElementById('phoneDemo');
  const marksShowcase = document.getElementById('marksShowcase');

  // Тема (учитываем сохранённый выбор и системную)
  const storedTheme = localStorage.getItem('granit-theme');
  const prefersDark = window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches;
  const initialTheme = storedTheme || (prefersDark ? 'dark' : 'light');
  root.dataset.theme = initialTheme;

  themeToggle?.addEventListener('click', () => {
    const next = root.dataset.theme === 'dark' ? 'light' : 'dark';
    root.dataset.theme = next;
    localStorage.setItem('granit-theme', next);
  });

  // Схемы цветов оценок (синхронизируем между телефоном и витриной бейджей)
  const schemeButtons = document.querySelectorAll('[data-scheme]');
  schemeButtons.forEach((btn) => {
    if (btn.tagName !== 'BUTTON') return;
    btn.addEventListener('click', () => {
      const scheme = btn.dataset.scheme;
      phoneDemo?.setAttribute('data-scheme', scheme);
      marksShowcase?.setAttribute('data-scheme', scheme);
      document.querySelectorAll('button[data-scheme]').forEach((b) => {
        b.classList.toggle('is-active', b.dataset.scheme === scheme);
      });
    });
  });

  // Вкладки мини-приложения
  const tabButtons = document.querySelectorAll('.phone-nav button[data-tab]');
  const tabScreens = document.querySelectorAll('.phone-screen');
  tabButtons.forEach((btn) => {
    btn.addEventListener('click', () => {
      const targetId = btn.dataset.tab;
      tabScreens.forEach((el) => {
        el.hidden = el.id !== targetId;
      });
      tabButtons.forEach((b) => {
        b.classList.toggle('is-active', b === btn);
      });
    });
  });

  // Счётчик домашних заданий
  const hwList = document.getElementById('hwList');
  const hwCounter = document.getElementById('hwCounter');
  function updateHwCounter() {
    if (!hwList || !hwCounter) return;
    const boxes = Array.from(hwList.querySelectorAll('input[type="checkbox"]'));
    const left = boxes.filter((b) => !b.checked).length;
    if (left === 0) {
      hwCounter.textContent = 'Всё выполнено';
    } else {
      hwCounter.textContent = `Осталось: ${left} ${plural(left, 'задание', 'задания', 'заданий')}`;
    }
  }
  hwList?.addEventListener('change', updateHwCounter);
  updateHwCounter();

  // Симулятор оценок (повторяет логику GradeCalculator)
  const initialGrades = [
    { id: 'g1', value: 5, weight: 1 },
    { id: 'g2', value: 4, weight: 2 },
    { id: 'g3', value: 5, weight: 1 },
    { id: 'g4', value: 4, weight: 1 },
    { id: 'g5', value: 4, weight: 1 },
  ];
  let excluded = new Set();
  let virtual = [];
  let threshold = 4.50;

  const simRealGrades = document.getElementById('simRealGrades');
  const simAvg = document.getElementById('simAvg');
  const simProj = document.getElementById('simProj');
  const simHint = document.getElementById('simHint');
  const thresholdReadout = document.getElementById('thresholdReadout');

  function plural(n, one, few, many) {
    const mod100 = Math.abs(n) % 100;
    if (mod100 >= 11 && mod100 <= 19) return many;
    const mod10 = Math.abs(n) % 10;
    if (mod10 === 1) return one;
    if (mod10 >= 2 && mod10 <= 4) return few;
    return many;
  }

  function renderSim() {
    if (!simRealGrades || !simAvg || !simProj || !simHint) return;
    simRealGrades.innerHTML = '';

    initialGrades.forEach((g) => {
      const chip = document.createElement('button');
      chip.type = 'button';
      chip.className = `sim-chip m${g.value}` + (excluded.has(g.id) ? ' is-excluded' : '');
      chip.textContent = g.weight > 1 ? `${g.value}×${g.weight}` : String(g.value);
      chip.title = excluded.has(g.id) ? 'Вернуть оценку' : 'Исключить из расчёта';
      chip.addEventListener('click', () => {
        if (excluded.has(g.id)) excluded.delete(g.id);
        else excluded.add(g.id);
        renderSim();
      });
      simRealGrades.appendChild(chip);
    });

    virtual.forEach((v, idx) => {
      const chip = document.createElement('button');
      chip.type = 'button';
      chip.className = `sim-chip m${v} is-virtual`;
      chip.textContent = String(v);
      chip.title = 'Удалить виртуальную оценку';
      chip.addEventListener('click', () => {
        virtual.splice(idx, 1);
        renderSim();
      });
      simRealGrades.appendChild(chip);
    });

    let sum = 0;
    let totalW = 0;
    initialGrades.forEach((g) => {
      if (excluded.has(g.id)) return;
      sum += g.value * g.weight;
      totalW += g.weight;
    });
    virtual.forEach((v) => {
      sum += v;
      totalW += 1;
    });

    if (thresholdReadout) {
      thresholdReadout.textContent = threshold.toFixed(2);
    }

    if (totalW === 0) {
      simAvg.textContent = '—';
      simProj.textContent = 'Прогноз: —';
      simHint.textContent = 'Добавьте или верните хотя бы одну оценку';
      return;
    }

    const offset = threshold - Math.floor(threshold);
    const avg = sum / totalW;
    let proj = 2;
    if (avg >= 4 + offset - 1e-9) proj = 5;
    else if (avg >= 3 + offset - 1e-9) proj = 4;
    else if (avg >= 2 + offset - 1e-9) proj = 3;

    simAvg.textContent = avg.toFixed(2);
    simProj.textContent = `Прогноз: ${proj}`;

    if (proj === 5) {
      const minKeep = 4 + offset;
      const margin = Math.max(0, Math.floor((sum - minKeep * totalW) / (minKeep - 4) + 1e-9));
      simHint.textContent = margin === 0
        ? 'Пограничная 5: следующая четвёрка снизит итог до 4'
        : `Уверенная 5, запас: ${margin} ${plural(margin, 'четвёрка', 'четвёрки', 'четвёрок')}`;
    } else {
      const target = proj + 1;
      const goal = (target - 1) + offset;
      const needed = Math.max(1, Math.ceil((goal * totalW - sum) / (5 - goal) - 1e-9));
      simHint.textContent = `До ${target} не хватает ${needed} ${plural(needed, 'пятёрки', 'пятёрок', 'пятёрок')}`;
    }
  }

  document.querySelectorAll('button[data-add]').forEach((btn) => {
    btn.addEventListener('click', () => {
      virtual.push(Number(btn.dataset.add));
      renderSim();
    });
  });

  document.getElementById('simReset')?.addEventListener('click', () => {
    excluded = new Set();
    virtual = [];
    renderSim();
  });

  document.querySelectorAll('button[data-threshold]').forEach((btn) => {
    btn.addEventListener('click', () => {
      threshold = Number(btn.dataset.threshold);
      document.querySelectorAll('button[data-threshold]').forEach((b) => {
        b.classList.toggle('is-active', b === btn);
      });
      renderSim();
    });
  });

  renderSim();

  // Подтягиваем актуальную версию и размер app-release.apk с GitHub Releases
  const releaseMeta = document.getElementById('releaseMeta');
  const downloadMeta = document.getElementById('downloadMeta');
  const apkLinks = document.querySelectorAll('[data-apk-link]');

  function formatMb(bytes) {
    if (!bytes || bytes <= 0) return '';
    return `${(bytes / (1024 * 1024)).toFixed(1).replace('.', ',')} МБ`;
  }

  fetch('https://api.github.com/repos/sipocheno/granit/releases/latest', {
    headers: { Accept: 'application/vnd.github+json' },
  })
    .then((res) => (res.ok ? res.json() : null))
    .then((release) => {
      if (!release || !Array.isArray(release.assets)) return;
      const asset = release.assets.find((a) => String(a.name).toLowerCase() === 'app-release.apk')
        || release.assets.find((a) => String(a.name).toLowerCase().endsWith('.apk'));
      if (!asset || !asset.browser_download_url) return;
      apkLinks.forEach((link) => {
        link.href = asset.browser_download_url;
      });
      const size = formatMb(asset.size);
      const summary = [release.tag_name, size, asset.name].filter(Boolean).join(' · ');
      if (releaseMeta) releaseMeta.textContent = `Последний релиз: ${summary}`;
      if (downloadMeta) downloadMeta.textContent = `Актуальная сборка: ${summary}`;
    })
    .catch(() => {
      // Офлайн или лимит GitHub API — оставляем прямую ссылку /releases/latest/download/app-release.apk
    });

  // История последних релизов из GitHub Releases API
  const changelogSection = document.getElementById('changelogSection');
  const changelogList = document.getElementById('changelogList');
  if (changelogSection && changelogList) {
    fetch('https://api.github.com/repos/sipocheno/granit/releases?per_page=5', {
      headers: { Accept: 'application/vnd.github+json' },
    })
      .then((res) => (res.ok ? res.json() : null))
      .then((releases) => {
        if (!Array.isArray(releases) || releases.length === 0) return;
        changelogList.innerHTML = '';
        releases.forEach((rel) => {
          const card = document.createElement('article');
          card.className = 'changelog-card';
          const head = document.createElement('div');
          head.className = 'changelog-head';
          const tag = document.createElement('span');
          tag.className = 'changelog-tag mono';
          tag.textContent = rel.tag_name || rel.name || 'Релиз';
          const date = document.createElement('span');
          date.className = 'changelog-date mono';
          if (rel.published_at) {
            const d = new Date(rel.published_at);
            date.textContent = d.toLocaleDateString('ru-RU', { day: 'numeric', month: 'long', year: 'numeric' });
          }
          head.appendChild(tag);
          head.appendChild(date);
          card.appendChild(head);

          const bodyText = String(rel.body || '').trim();
          if (bodyText) {
            const body = document.createElement('p');
            body.className = 'changelog-body';
            body.textContent = bodyText.length > 360 ? `${bodyText.slice(0, 360)}…` : bodyText;
            card.appendChild(body);
          }
          changelogList.appendChild(card);
        });
        changelogSection.hidden = false;
      })
      .catch(() => {
        // Офлайн или лимит API — секция остаётся скрытой
      });
  }
})();
