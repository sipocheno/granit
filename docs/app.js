const $ = selector => document.querySelector(selector);
const all = selector => document.querySelectorAll(selector);
const reduced = matchMedia('(prefers-reduced-motion: reduce)');
const theme = $('#theme');
const system = matchMedia('(prefers-color-scheme: dark)');
let saved;
try {
  saved = localStorage.getItem('granit-theme');
} catch {}

function applyTheme() {
  const dark = saved ? saved === 'dark' : system.matches;
  document.documentElement.dataset.theme = dark ? 'dark' : 'light';
  theme.setAttribute('aria-pressed', dark);
}
applyTheme();
system.addEventListener('change', applyTheme);
theme.onclick = () => {
  saved = theme.getAttribute('aria-pressed') === 'true' ? 'light' : 'dark';
  applyTheme();
  try {
    localStorage.setItem('granit-theme', saved);
  } catch {}
};

const phone = $('.phone');
const tilt = matchMedia('(min-width: 941px) and (pointer: fine) and (prefers-reduced-motion: no-preference)');
let pointerX = 0;
let pointerY = 0;
function updateScroll() {
  const limit = document.documentElement.scrollHeight - innerHeight;
  $('#progress').style.transform = 'scaleX(' + (limit ? scrollY / limit : 0) + ')';
  const shift = Math.min(24, scrollY * .06);
  phone.style.transform = tilt.matches
    ? 'translateY(' + shift + 'px) rotate(4deg) rotateY(' + (pointerX * 9 - 7) + 'deg) rotateX(' + (-pointerY * 7) + 'deg)'
    : '';
}
addEventListener('scroll', updateScroll, { passive: true });
addEventListener('resize', updateScroll);
tilt.addEventListener('change', updateScroll);
$('.hero').onpointermove = event => {
  if (!tilt.matches) return;
  pointerX = event.clientX / innerWidth - .5;
  pointerY = event.clientY / innerHeight - .5;
  updateScroll();
};
$('.hero').onpointerleave = () => {
  pointerX = pointerY = 0;
  updateScroll();
};
updateScroll();

const animations = new WeakMap();
function count(element, value, format = String) {
  cancelAnimationFrame(animations.get(element));
  const from = Number(element.dataset.value || 0);
  const start = performance.now();
  function frame(now) {
    const progress = reduced.matches ? 1 : Math.max(0, Math.min(1, (now - start) / 360));
    const current = from + (value - from) * (1 - (1 - progress) ** 3);
    element.dataset.value = current;
    element.textContent = format(current);
    if (progress < 1) animations.set(element, requestAnimationFrame(frame));
  }
  frame(start);
}

const observer = new IntersectionObserver(entries => {
  for (const {target, isIntersecting} of entries) {
    if (!isIntersecting) continue;
    target.classList.remove('pending');
    target.classList.add('shown');
    target.querySelectorAll('[data-count]').forEach(node => count(node, +node.dataset.count, Math.round));
    observer.unobserve(target);
  }
}, { threshold: .05 });
all('.reveal').forEach(section => {
  if (section.getBoundingClientRect().top > innerHeight) section.classList.add('pending');
  observer.observe(section);
});

const tabs = all('.tabs button');
all('.screen').forEach((screen, index) => {
  tabs[index].onclick = () => {
    all('.screen').forEach((item, i) => {
      item.inert = i !== index;
      item.classList.toggle('active', i === index);
      tabs[i].setAttribute('aria-pressed', i === index);
    });
    $('.tabs').style.setProperty('--tab', index * 100 + '%');
  };
});
phone.onchange = () => {
  const left = all('.screen input:not(:checked)').length;
  $('#left').textContent = left ? 'Осталось ' + left : 'Всё выполнено';
};
const started = Date.now();
const pad = number => String(number).padStart(2, '0');
function tick() {
  const elapsed = Math.floor((Date.now() - started) / 1000);
  const seconds = (2520 - elapsed % 2700 + 2700) % 2700;
  const minutes = 640 - Math.ceil(seconds / 60);
  $('#time').textContent = pad(Math.floor(minutes / 60)) + ':' + pad(minutes % 60);
  $('#clock').textContent = pad(Math.floor(seconds / 60)) + ':' + pad(seconds % 60);
  all('.phone .rail i').forEach(bar => bar.style.transform = 'scaleX(' + (1 - seconds / 2700) + ')');
}
tick();
setInterval(tick, 1000);

all('details').forEach(details => {
  let animation;
  details.querySelector('summary').onclick = event => {
    if (reduced.matches) return;
    event.preventDefault();
    const start = details.offsetHeight;
    const opening = animation ? !animation.opening : !details.open;
    animation?.cancel();
    details.open = true;
    const end = opening ? details.offsetHeight : details.querySelector('summary').offsetHeight + 1;
    animation = details.animate({ height: [start + 'px', end + 'px'], overflow: 'hidden' },
      { duration: 300, easing: 'ease-out' });
    animation.opening = opening;
    animation.onfinish = () => {
      details.open = opening;
      animation = null;
      updateScroll();
    };
  };
});

const format = value => value.toFixed(2).replace('.', ',');
const plural = new Intl.PluralRules('ru-RU');
const words = {
  5: { one: 'пятёрка', few: 'пятёрки', many: 'пятёрок' },
  4: { one: 'четвёрка', few: 'четвёрки', many: 'четвёрок' }
};
const phrase = (n, grade) => n + ' ' + words[grade][plural.select(n)];
let weight = 1;
let target = 450;
const marks = $('#marks');
const chart = $('#plot');
const points = $('#points');
const tip = $('#tip');
let history = [];

function plot() {
  const width = chart.clientWidth;
  const height = chart.clientHeight;
  if (!width || !height) return;
  chart.setAttribute('viewBox', '0 0 ' + width + ' ' + height);
  const bottom = height - 24;
  const y = value => 12 + (5 - value) * (bottom - 12) / 3;
  const x = index => 32 + (width - 47) * index / Math.max(1, history.length - 1);
  const goal = y(target / 100);
  chart.innerHTML = [5,4,3,2].map(n =>
    '<text x="4" y="' + (y(n) + 4) + '">' + n + '</text>' +
    '<path class="grid" d="M22 ' + y(n) + 'H' + width + '"/>'
  ).join('') + '<path class="goal" d="M22 ' + goal + 'H' + width + '"/>';
  tip.hidden = true;
  points.replaceChildren();
  if (!history.length) return;
  const line = history.map(({average}, i) => (i ? 'L' : 'M') + x(i) + ' ' + y(average)).join(' ');
  chart.insertAdjacentHTML('beforeend', '<path class="area" d="' + line + 'V' + bottom + 'H32Z"/>' +
    '<path class="curve" pathLength="1" d="' + line + '"/>');
  if (!reduced.matches) {
    $('.curve').animate({strokeDasharray: ['1 1','1 1'], strokeDashoffset: [1,0]}, 420);
    $('.area').animate({opacity: [0,.1]}, 420);
  }
  const stride = Math.max(1, Math.ceil(history.length / (width / 50)));
  history.forEach(({average, label}, index) => {
    const left = x(index);
    const top = y(average);
    if (index % stride === 0 || (index === history.length - 1 && left - x(index - index % stride) > 30)) {
      chart.insertAdjacentHTML('beforeend', '<text text-anchor="middle" x="' + left + '" y="' + (height - 4) + '">' + (index + 1) + '</text>');
    }
    const point = document.createElement('button');
    point.style.left = left + 'px';
    point.style.top = top + 'px';
    point.style.width = Math.min(26, (width - 47) / Math.max(1, history.length - 1)) + 'px';
    const message = 'Оценка ' + label + ' · Средний ' + format(average);
    point.setAttribute('aria-label', (index + 1) + '. ' + message);
    point.onfocus = point.onpointerenter = point.onclick = () => {
      tip.textContent = message;
      tip.hidden = false;
      const half = tip.offsetWidth / 2;
      tip.style.left = Math.max(half, Math.min(width - half, left)) + 'px';
      tip.style.top = (top < 42 ? top + 44 : top - 12) + 'px';
    };
    point.onblur = point.onpointerleave = () => { tip.hidden = true; };
    points.append(point);
    if (!reduced.matches) point.animate({opacity: [0,1], scale: [.3,1]}, {
      duration: 220, delay: index * 200 / history.length, fill: 'backwards'
    });
  });
}
new ResizeObserver(plot).observe(chart);

function render() {
  let total = 0;
  let sum = 0;
  history = [];
  const counts = [0,0,0,0,0,0];
  for (const mark of marks.children) {
    if (mark.classList.contains('excluded')) continue;
    const value = +mark.dataset.value;
    const factor = +mark.dataset.weight;
    counts[value]++;
    total += factor;
    sum += factor * value;
    history.push({average: sum / total, label: mark.textContent});
  }
  const average = $('#average');
  const project = $('#project');
  const forecast = $('#forecast');
  if (total) {
    count(average, sum / total, format);
    const offset = target % 100;
    const grade = Math.max(2, Math.floor((100 * sum - offset * total) / (100 * total)) + 1);
    project.textContent = grade;
    project.className = 'grade g' + grade;
    // Считаем в сотых долях, чтобы точно сравнивать с порогом.
    const margin = 100 * sum - target * total;
    const needed = Math.ceil(-margin / ((500 - target) * weight));
    const allowed = Math.floor(margin / ((target - 400) * weight));
    forecast.innerHTML = margin < 0
      ? 'До цели нужно <b>' + phrase(needed, 5) + '</b> с весом ×' + weight +
        '. Одними четвёрками порог не достичь.'
      : 'Порог достигнут. Без потери пятёрки можно получить <b>' + phrase(allowed, 4) + '</b> с весом ×' + weight + '.';
  } else {
    cancelAnimationFrame(animations.get(average));
    average.textContent = project.textContent = '—';
    average.dataset.value = 0;
    project.className = 'grade';
    forecast.textContent = 'Добавьте оценку или верните одну из исключённых.';
  }
  all('.distribution').forEach((row, i) => {
    const percent = history.length ? 100 * counts[5 - i] / history.length : 0;
    row.querySelector('i').style.width = percent + '%';
    count(row.querySelector('span'), percent, n => Math.round(n) + '%');
  });
  plot();
}

function addMark(value, factor, extra) {
  const mark = document.createElement('button');
  mark.dataset.value = value;
  mark.dataset.weight = factor;
  mark.className = 'grade g' + value + (extra ? ' extra' : '');
  mark.textContent = value + (factor > 1 ? '×' + factor : '');
  mark.title = extra ? 'Удалить оценку' : 'Исключить из расчёта';
  mark.onclick = () => {
    if (extra) {
      const next = mark.nextElementSibling || mark.previousElementSibling || $('#reset');
      mark.remove();
      next.focus({preventScroll: true});
    } else {
      mark.title = mark.classList.toggle('excluded') ? 'Вернуть оценку' : 'Исключить из расчёта';
    }
    render();
  };
  marks.append(mark);
}
$('#reset').onclick = () => {
  marks.replaceChildren();
  [5,4,5,4,4].forEach((value,i) => addMark(value, i === 1 ? 2 : 1, false));
  render();
};
all('[data-add]').forEach(button => button.onclick = () => {
  addMark(+button.dataset.add, weight, true);
  render();
});
all('.choice button').forEach(button => button.onclick = () => {
  button.parentElement.querySelectorAll('button').forEach(item => item.setAttribute('aria-pressed', item === button));
  if (button.dataset.target) target = +button.dataset.target;
  else weight = +button.dataset.weight;
  render();
});
$('#reset').click();

fetch('https://api.github.com/repos/sipocheno/granit/releases/latest')
  .then(response => response.ok ? response.json() : null)
  .then(release => {
    if (!release?.tag_name) return;
    const apk = release.assets.find(asset => asset.name === 'app-release.apk');
    const checksum = release.assets.find(asset => asset.name === 'app-release.apk.sha256');
    const info = [release.tag_name];
    if (release.published_at) info.push(new Date(release.published_at).toLocaleDateString('ru-RU'));
    if (apk?.size) info.push((apk.size / 1048576).toLocaleString('ru-RU', {maximumFractionDigits: 1}) + ' МБ');
    $('#release').textContent = info.join(' · ');
    if (checksum?.browser_download_url) $('#checksum').href = checksum.browser_download_url;
  })
  .catch(() => {});
