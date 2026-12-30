(() => {
  const root = document.documentElement;
  const themeToggle = document.getElementById('themeToggle');
  const phoneDemo = document.getElementById('phoneDemo');
  const shapesToggle = document.getElementById('shapesToggle');

  // Тема (сохраняем выбор, иначе следуем системной)
  const savedTheme = localStorage.getItem('granit-theme');
  const prefersDark = window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches;
  root.dataset.theme = savedTheme || (prefersDark ? 'dark' : 'light');

  themeToggle?.addEventListener('click', () => {
    const next = root.dataset.theme === 'dark' ? 'light' : 'dark';
    root.dataset.theme = next;
    localStorage.setItem('granit-theme', next);
  });

  // Схемы цветов оценок
  document.querySelectorAll('button[data-scheme]').forEach((btn) => {
    btn.addEventListener('click', () => {
      const scheme = btn.dataset.scheme;
      phoneDemo?.setAttribute('data-scheme', scheme);
      document.querySelectorAll('button[data-scheme]').forEach((b) => {
        b.classList.toggle('is-active', b === btn);
      });
    });
  });

  // Различимые формы (для дальтоников)
  shapesToggle?.addEventListener('change', () => {
    phoneDemo?.setAttribute('data-shapes', shapesToggle.checked ? 'on' : 'off');
  });

  // Вкладки интерактивного макета
  const tabBtns = document.querySelectorAll('.phone-tabs button[data-tab]');
  const screens = document.querySelectorAll('.phone-body');
  tabBtns.forEach((btn) => {
    btn.addEventListener('click', () => {
      screens.forEach((s) => { s.hidden = s.id !== btn.dataset.tab; });
      tabBtns.forEach((b) => b.classList.toggle('is-active', b === btn));
    });
  });

  // Чекбоксы домашки в макете
  const hwList = document.getElementById('hwList');
  const hwCounter = document.getElementById('hwCounter');
  function plural(n, one, few, many) {
    const m100 = Math.abs(n) % 100;
    if (m100 >= 11 && m100 <= 19) return many;
    const m10 = Math.abs(n) % 10;
    if (m10 === 1) return one;
    if (m10 >= 2 && m10 <= 4) return few;
    return many;
  }
  function updateHw() {
    if (!hwList || !hwCounter) return;
    const left = Array.from(hwList.querySelectorAll('input[type="checkbox"]')).filter((c) => !c.checked).length;
    hwCounter.textContent = left === 0 ? 'Всё выполнено' : `Осталось: ${left} ${plural(left, 'задание', 'задания', 'заданий')}`;
  }
  hwList?.addEventListener('change', updateHw);
  updateHw();

  // Симулятор оценок (повторяет логику GradeCalculator)
  const baseGrades = [
    { id: 'g1', value: 5, weight: 1 },
    { id: 'g2', value: 4, weight: 2 },
    { id: 'g3', value: 5, weight: 1 },
    { id: 'g4', value: 4, weight: 1 },
    { id: 'g5', value: 4, weight: 1 },
  ];
  const excluded = new Set();
  const virtual = [];
  let threshold = 4.50;

  const simGrades = document.getElementById('simRealGrades');
  const simAvg = document.getElementById('simAvg');
  const simProj = document.getElementById('simProj');
  const simHint = document.getElementById('simHint');
  const thresholdReadout = document.getElementById('thresholdReadout');

  function formatAvg(v) { return v.toFixed(2).replace('.', ','); }
  function project(avg) {
    const off = threshold - Math.floor(threshold);
    if (avg >= 4 + off - 1e-9) return 5;
    if (avg >= 3 + off - 1e-9) return 4;
    if (avg >= 2 + off - 1e-9) return 3;
    return 2;
  }

  function renderSim() {
    if (!simGrades || !simAvg || !simProj || !simHint) return;
    simGrades.innerHTML = '';

    baseGrades.forEach((g) => {
      const el = document.createElement('button');
      el.type = 'button';
      el.className = `sim-chip m${g.value}` + (excluded.has(g.id) ? ' is-excluded' : '');
      el.textContent = g.weight > 1 ? `${g.value}×${g.weight}` : String(g.value);
      el.title = excluded.has(g.id) ? 'Вернуть оценку' : 'Исключить из расчёта';
      el.addEventListener('click', () => {
        if (excluded.has(g.id)) excluded.delete(g.id);
        else excluded.add(g.id);
        renderSim();
      });
      simGrades.appendChild(el);
    });

    virtual.forEach((v, idx) => {
      const el = document.createElement('button');
      el.type = 'button';
      el.className = `sim-chip m${v.value} is-virtual`;
      el.textContent = v.weight > 1 ? `${v.value}×${v.weight}` : String(v.value);
      el.title = 'Удалить виртуальную оценку';
      el.addEventListener('click', () => { virtual.splice(idx, 1); renderSim(); });
      simGrades.appendChild(el);
    });

    const active = [
      ...baseGrades.filter((g) => !excluded.has(g.id)),
      ...virtual,
    ];
    const totalW = active.reduce((s, x) => s + x.weight, 0);
    if (totalW === 0) {
      simAvg.textContent = '—';
      simProj.textContent = '—';
      simProj.className = 'sim-proj mono';
      simHint.textContent = 'Включите хотя бы одну оценку для расчёта.';
      return;
    }
    const weighted = active.reduce((s, x) => s + x.value * x.weight, 0);
    const avg = weighted / totalW;
    const p = project(avg);
    simAvg.textContent = formatAvg(avg);
    simProj.textContent = String(p);
    simProj.className = `sim-proj mono is-${p}`;

    if (p < 5) {
      const target = 4 + (threshold - Math.floor(threshold));
      let needed = 0;
      while (needed < 20 && (weighted + needed * 5) / (totalW + needed) < target - 1e-9) needed++;
      simHint.textContent = needed > 0 && needed < 20
        ? `До пятёрки нужно ещё ${needed} ${plural(needed, 'пятёрка', 'пятёрки', 'пятёрок')} (весом ×1).`
        : 'Добавьте оценки, чтобы увидеть прогноз.';
    } else {
      simHint.textContent = 'Порог пятёрки уже пройден — так держать.';
    }
  }

  document.querySelectorAll('button[data-threshold]').forEach((btn) => {
    btn.addEventListener('click', () => {
      threshold = parseFloat(btn.dataset.threshold);
      if (thresholdReadout) thresholdReadout.textContent = formatAvg(threshold);
      document.querySelectorAll('button[data-threshold]').forEach((b) => b.classList.toggle('is-active', b === btn));
      renderSim();
    });
  });

  document.querySelectorAll('button[data-add]').forEach((btn) => {
    btn.addEventListener('click', () => {
      virtual.push({ value: parseInt(btn.dataset.add, 10), weight: parseInt(btn.dataset.weight || '1', 10) });
      renderSim();
    });
  });

  document.getElementById('simReset')?.addEventListener('click', () => {
    excluded.clear();
    virtual.length = 0;
    renderSim();
  });

  renderSim();

  // Подтягиваем актуальный релиз с GitHub API
  fetch('https://api.github.com/repos/sipocheno/granit/releases/latest', {
    headers: { Accept: 'application/vnd.github+json' },
  })
    .then((r) => (r.ok ? r.json() : null))
    .then((rel) => {
      if (!rel || !rel.tag_name) return;
      const apk = (rel.assets || []).find((a) => a.name === 'app-release.apk');
      const sha = (rel.assets || []).find((a) => a.name === 'app-release.apk.sha256');
      const ver = rel.tag_name;
      const dlTitle = document.getElementById('dlTitle');
      const heroApkSize = document.getElementById('heroApkSize');
      const dlMeta = document.getElementById('dlMeta');
      const checksumLine = document.getElementById('checksumLine');

      if (dlTitle) dlTitle.textContent = `Гранит ${ver}`;
      if (apk) {
        const mb = (apk.size / (1024 * 1024)).toFixed(1).replace('.', ',');
        if (heroApkSize) heroApkSize.textContent = `${ver} · ${mb} МБ`;
        if (dlMeta) dlMeta.textContent = `Android 8.0+ · ${mb} МБ · R8 release build`;
        document.querySelectorAll('[data-apk-link]').forEach((a) => {
          a.href = apk.browser_download_url;
        });
      }
      if (sha && checksumLine) {
        checksumLine.innerHTML = `Контрольная сумма: <a href="${sha.browser_download_url}" style="text-decoration:underline;color:var(--accent)">app-release.apk.sha256</a>`;
      }
    })
    .catch(() => {});

  // Автоподстановка последних 3 релизов в блок «Что нового» (со статическим fallback)
  fetch('https://api.github.com/repos/sipocheno/granit/releases?per_page=3', {
    headers: { Accept: 'application/vnd.github+json' },
  })
    .then((r) => (r.ok ? r.json() : null))
    .then((releases) => {
      const list = document.querySelector('.changelog-list');
      if (!list || !Array.isArray(releases) || releases.length === 0) return;
      const valid = releases.filter((rel) => rel && rel.tag_name && !rel.draft);
      if (valid.length === 0) return;
      list.innerHTML = '';
      valid.slice(0, 3).forEach((rel) => {
        const li = document.createElement('li');
        const tag = document.createElement('strong');
        tag.textContent = rel.tag_name;
        const date = rel.published_at ? new Date(rel.published_at).toLocaleDateString('ru-RU') : '';
        const title = document.createElement('span');
        title.textContent = date ? ` · ${date}` : '';
        const summary = document.createElement('p');
        const cleanBody = (rel.body || rel.name || 'Обновление приложения')
          .replace(/[#*`>]/g, '')
          .split('\n')
          .map((l) => l.trim())
          .filter(Boolean)
          .slice(0, 2)
          .join(' · ');
        summary.textContent = cleanBody.slice(0, 220);
        li.appendChild(tag);
        li.appendChild(title);
        li.appendChild(summary);
        list.appendChild(li);
      });
    })
    .catch(() => {});
})();
