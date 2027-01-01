'use strict';
// Columns drawn from the rows of the table behind "Show table", so chart and table always agree.
document.querySelectorAll('[data-chart]').forEach(box => {
  const table = document.getElementById(box.dataset.chart);
  const name = table.querySelectorAll('th')[1].textContent;
  const rows = [...table.querySelectorAll('tbody tr')].map(r => ({ label: r.dataset.label, v: +r.dataset.value }));
  if (!rows.some(r => r.v)) {
    box.innerHTML = '<p class="empty">Nothing recorded in this period.</p>';
    return;
  }
  box.innerHTML = '<div class="plot"></div><div class="tip" hidden></div>';
  const plot = box.querySelector('.plot'), tip = box.querySelector('.tip');

  const short = n => {
    const a = Math.abs(n), s = n < 0 ? '-৳' : '৳';
    return s + (a >= 1e7 ? +(a / 1e7).toFixed(2) + ' crore' : a >= 1e5 ? +(a / 1e5).toFixed(2) + ' lakh' : a.toLocaleString('en-IN'));
  };
  const niceStep = span => {
    const raw = span / 4, p = 10 ** Math.floor(Math.log10(raw));
    return [1, 2, 2.5, 5, 10].map(m => m * p).find(s => s >= raw);
  };
  // Rounded at the value end, square on the zero line.
  const column = (x, w, y0, y1) => {
    const h = Math.abs(y1 - y0), r = Math.min(4, w / 2, h), d = y1 < y0 ? 1 : -1;
    return `M${x} ${y0}V${y1 + d * r}Q${x} ${y1} ${x + r} ${y1}H${x + w - r}Q${x + w} ${y1} ${x + w} ${y1 + d * r}V${y0}Z`;
  };

  function draw() {
    const W = plot.clientWidth, H = 200, left = 66, right = 8, top = 10, bottom = 28;
    if (!W) return;
    const all = rows.map(r => r.v), hi = Math.max(0, ...all), lo = Math.min(0, ...all);
    const step = niceStep(hi - lo), max = Math.ceil(hi / step) * step, min = Math.floor(lo / step) * step;
    const y = v => top + (max - v) / (max - min) * (H - top - bottom);
    const band = (W - left - right) / rows.length, w = Math.max(1, Math.min(24, band * .64));
    const every = Math.ceil(76 / band);
    let s = `<svg viewBox="0 0 ${W} ${H}" height="${H}" role="group" aria-label="${name}">`;
    for (let i = 0, n = Math.round((max - min) / step); i <= n; i++) {
      const v = min + i * step;
      s += `<line class="${Math.abs(v) < step / 1e6 ? 'zero' : 'grid'}" x1="${left}" x2="${W - right}" y1="${y(v)}" y2="${y(v)}"/><text${v <= -step / 1e6 ? ' class="neg"' : ''} x="${left - 8}" y="${y(v) + 4}" text-anchor="end">${short(+v.toFixed(2))}</text>`;
    }
    rows.forEach((r, i) => {
      const mid = left + band * (i + .5);
      if (r.v) s += `<path class="bar${r.v < 0 ? ' neg' : ''}" d="${column(mid - w / 2, w, y(0), y(r.v))}"/>`;
      if (i % every === 0) s += `<text x="${mid}" y="${H - 8}" text-anchor="middle">${r.label.replace('Week of ', '')}</text>`;
      s += `<rect class="hit" tabindex="0" data-i="${i}" x="${left + band * i}" y="${top}" width="${band}" height="${H - top - bottom}" role="img" aria-label="${r.label}: ${name} ${taka(r.v)}"/>`;
    });
    plot.innerHTML = s + '</svg>';
    plot.querySelectorAll('.hit').forEach(h => {
      const show = () => {
        const r = rows[h.dataset.i];
        tip.innerHTML = `<b>${r.label}</b>${name}: ${taka(r.v)}`;
        tip.hidden = false;
        const x = +h.getAttribute('x') + band / 2;
        tip.style.left = Math.max(0, Math.min(W - tip.offsetWidth, x > W / 2 ? x - tip.offsetWidth - band / 2 - 6 : x + band / 2 + 6)) + 'px';
      };
      h.addEventListener('pointerenter', show);
      h.addEventListener('focus', show);
      h.addEventListener('pointerleave', () => { tip.hidden = true; });
      h.addEventListener('blur', () => { tip.hidden = true; });
    });
  }
  let last = 0;
  new ResizeObserver(() => { if (plot.clientWidth !== last) { last = plot.clientWidth; tip.hidden = true; draw(); } }).observe(plot);
});
