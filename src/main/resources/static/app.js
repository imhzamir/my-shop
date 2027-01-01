'use strict';
const taka = n => (n < 0 ? '-৳' : '৳') + Math.abs(n).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

// Labels: text sizes chosen on the preview, kept on this computer. Text that would not fit its label gets just small enough.
const labels = document.querySelector('.labels');
if (labels) document.fonts.ready.then(() => {
  const tags = [...labels.querySelectorAll('.label-tag')], oneLine = [...labels.querySelectorAll('.lcode, .price')];
  // Measures all labels first and changes them afterwards, so 1000 labels stay quick.
  function fit() {
    oneLine.forEach(text => text.style.removeProperty('--w'));
    tags.forEach(tag => tag.style.removeProperty('--fit'));
    oneLine.map(text => text.clientWidth / text.scrollWidth).forEach((w, i) => { if (w < 1) oneLine[i].style.setProperty('--w', w * .98); });
    let high = tags;
    for (let size = .95; size > .4 && high.length; size -= .05) {
      high = high.filter(tag => tag.querySelector('.info').offsetHeight > tag.querySelector('.lcode').offsetTop - tag.querySelector('.top').offsetTop - tag.querySelector('.top').offsetHeight);
      high.forEach(tag => tag.style.setProperty('--fit', size));
    }
  }
  const inputs = [...document.querySelectorAll('[data-font]')], normal = {}, sizes = {};
  let saved = {};
  try { saved = JSON.parse(localStorage.getItem('label-fonts')) || {}; } catch { /* storage is off or broken: use the normal sizes */ }
  const clamp = (box, size) => Math.min(box.dataset.max, Math.max(box.dataset.min, size));
  function show() {
    for (const box of inputs) {
      const name = box.dataset.font, [less, more] = box.querySelectorAll('button');
      labels.style.setProperty(`--${name}`, `${sizes[name]}pt`);
      box.querySelector('output').textContent = `${sizes[name]} pt`;
      less.disabled = sizes[name] <= box.dataset.min;
      more.disabled = sizes[name] >= box.dataset.max;
    }
    fit();
  }
  function change() {
    show();
    try { localStorage.setItem('label-fonts', JSON.stringify(sizes)); } catch { /* the sizes still hold for this page */ }
  }
  for (const box of inputs) {
    const name = box.dataset.font;
    normal[name] = parseFloat(getComputedStyle(labels).getPropertyValue(`--${name}`));
    sizes[name] = clamp(box, Number(saved[name]) || normal[name]);
    box.querySelectorAll('button').forEach((b, i) => b.addEventListener('click', () => { sizes[name] = clamp(box, sizes[name] + (i ? .5 : -.5)); change(); }));
  }
  document.getElementById('fonts-reset').addEventListener('click', () => { Object.assign(sizes, normal); change(); });
  show();
});

// Every negative amount is red, wherever it stands: -৳500.00, -12%, ▼ 8%, and -3 in a number column. New text is checked as it appears.
function redden(root) {
  const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT), texts = [];
  if (root.nodeType === Node.TEXT_NODE) texts.push(root);
  while (walker.nextNode()) texts.push(walker.currentNode);
  for (const text of texts) {
    const box = text.parentElement;
    if (!/[-▼]/.test(text.data) || !box || box.closest('.neg, svg, script, style, select, datalist, textarea')) continue;
    const parts = text.data.split(box.closest('.n, .value') ? /((?<![^\s(])-৳?\d[\d,.]*%?)/ : /((?<![^\s(])(?:-৳\d[\d,]*(?:\.\d+)?|-\d[\d,.]*%|▼ [\d.]+%))/);
    if (parts.length === 1) continue;
    text.replaceWith(...parts.map((part, i) => {
      if (i % 2 === 0) return part;
      const red = document.createElement('span');
      red.className = 'neg';
      red.textContent = part;
      return red;
    }));
  }
}
if (!labels) {
  redden(document.body);
  new MutationObserver(changes => changes.forEach(c => c.type === 'characterData' ? redden(c.target) : c.addedNodes.forEach(redden)))
    .observe(document.body, { childList: true, characterData: true, subtree: true });
}

document.querySelectorAll('[data-print]').forEach(b => b.addEventListener('click', () => print()));

// Ask before destructive actions, and stop a double click from saving twice.
document.querySelectorAll('form[method=post]').forEach(form => form.addEventListener('submit', e => {
  if (form.dataset.confirm && !confirm(form.dataset.confirm)) return e.preventDefault();
  if (!('allowResubmit' in form.dataset)) form.querySelectorAll('button:not([type=button])').forEach(b => { b.disabled = true; });
}));
addEventListener('pageshow', e => { if (e.persisted) document.querySelectorAll('button:disabled').forEach(b => { b.disabled = false; }); });

// Sidebar: search shortcut, phone menu, and menus that close when you click elsewhere or press Escape.
const search = document.getElementById('search'), menuButton = document.getElementById('menu-open');
function setMenu(open) {
  document.body.classList.toggle('menu-open', open);
  menuButton?.setAttribute('aria-expanded', open);
}
menuButton?.addEventListener('click', () => { setMenu(true); document.querySelector('.sidebar a')?.focus(); });
document.getElementById('backdrop')?.addEventListener('click', () => setMenu(false));
addEventListener('keydown', e => {
  if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k' && search) {
    e.preventDefault();
    if (menuButton?.offsetParent) setMenu(true); // on a phone the search box is inside the menu
    search.focus();
    search.select();
  }
  if (e.key === 'Escape') {
    if (document.body.classList.contains('menu-open')) { setMenu(false); menuButton.focus(); }
    document.querySelectorAll('.usermenu[open], .pop[open]').forEach(d => { d.open = false; d.querySelector('summary').focus(); });
  }
});
document.addEventListener('click', e => document.querySelectorAll('.usermenu[open], .pop[open]').forEach(d => { if (!d.contains(e.target)) d.open = false; }));
document.querySelector('.sidebar nav [aria-current]')?.scrollIntoView({ block: 'nearest' });
document.querySelectorAll('[data-toggle]').forEach(b => b.addEventListener('click', () => {
  const table = document.getElementById(b.dataset.toggle), chart = document.querySelector(`[data-chart="${b.dataset.toggle}"]`);
  table.hidden = !table.hidden;
  chart.hidden = !table.hidden;
  b.textContent = table.hidden ? 'Show table' : 'Show chart';
  b.setAttribute('aria-expanded', !table.hidden);
}));

// Adding a product: say how many the sizes and colours will make.
const newSizes = document.getElementById('new-sizes'), newColors = document.getElementById('new-colors');
if (newSizes) {
  const parts = input => new Set(input.value.split(',').map(s => s.trim().toLowerCase()).filter(Boolean)).size || 1;
  const count = () => {
    const n = parts(newSizes) * parts(newColors), note = document.getElementById('new-count');
    note.hidden = n === 1;
    note.textContent = `This adds ${n} products, one for each size and colour.`;
  };
  newSizes.addEventListener('input', count);
  newColors.addEventListener('input', count);
  count();
}

// Adding a product: suggest only the types of the chosen category, and ask for a name or a type.
const typeIn = document.getElementById('type');
if (typeIn) {
  const list = document.getElementById('types'), all = [...list.options], category = document.querySelector('select[name=categoryId]');
  const suggest = () => list.replaceChildren(...all.filter(o => !category || o.dataset.category === category.value));
  category?.addEventListener('change', suggest);
  suggest();
  const itemName = document.getElementById('item-name');
  const need = () => { itemName.required = !typeIn.value.trim(); };
  typeIn.addEventListener('input', need);
  need();
}

// Adding a category: show the code its name will get. CatalogService.codeFrom makes the real one.
const categoryName = document.getElementById('category-name');
if (categoryName) {
  const taken = new Set([...document.querySelectorAll('td.code')].map(td => td.textContent.trim()));
  const show = () => {
    const plain = categoryName.value.normalize('NFD').toUpperCase().replace(/[^A-Z0-9]/g, '');
    const base = plain.length < 2 ? 'CAT' : plain.slice(0, 8);
    let code = base;
    for (let n = 2; taken.has(code); n++) code = base.slice(0, 8 - String(n).length) + n;
    document.getElementById('category-code').value = categoryName.value.trim() ? code : '';
  };
  categoryName.addEventListener('input', show);
  show();
}

// A field that needs fixing may be inside a closed section.
document.addEventListener('invalid', e => { const d = e.target.closest('details'); if (d) d.open = true; }, true);
// Save appears beside a price only once it is changed.
document.querySelectorAll('.quick').forEach(f => {
  f.classList.add('clean');
  f.addEventListener('input', () => f.classList.remove('clean'));
});
// An opened form is ready to type in.
document.querySelectorAll('details.reveal').forEach(d => d.addEventListener('toggle', () => { if (d.open && document.activeElement === d.querySelector('summary')) d.querySelector('input:not([type=hidden]), select')?.focus({ preventScroll: true }); }));

const trade = document.querySelector('form[data-trade]');
if (trade) startTrade(trade);

function startTrade(form) {
  const isSale = form.dataset.trade === 'sale';
  const $ = id => document.getElementById(id);
  const scan = $('scan'), body = document.querySelector('#lines tbody'), template = $('line');
  const catalog = new Map(), batches = new Map(), rows = [], batchCode = /^(.+-\d{3,})-(?:\d{2}|[1-9]\d{2,8})$/;
  function read(root) {
    const firstSeen = new Set();
    root.querySelectorAll('#catalog option').forEach(o => {
      catalog.set(o.value, { code: o.value, ...o.dataset });
      for (const code of batches.keys()) if (code.startsWith(`${o.value}-`)) batches.delete(code); // may be sold out by now
    });
    root.querySelectorAll('#batches li').forEach(li => {
      const product = catalog.get(li.dataset.product), { code, stock, price, cost } = li.dataset;
      batches.set(code, { ...product, code, stock, price, cost });
      // Without a batch number the oldest batch is sold, so its price is the one to suggest.
      if (!firstSeen.has(product.code)) { firstSeen.add(product.code); product.price = price; }
    });
  }
  read(document);

  // A sale looks products and customers up on the server, because the whole shop would make the page slow.
  async function ask(url, q) {
    const response = await fetch(`${url}?q=${encodeURIComponent(q)}`);
    if (!response.ok || response.redirected) throw new Error('lookup failed');
    return new DOMParser().parseFromString(await response.text(), 'text/html');
  }
  const fill = (id, page) => $(id).replaceChildren(...page.querySelectorAll(`#${id} option`));
  // Looks up a moment after the last key; an answer to older text is dropped.
  function whileTyping(input, look) {
    let timer, latest = 0;
    input.addEventListener('input', () => {
      clearTimeout(timer);
      const turn = ++latest;
      timer = setTimeout(() => look(input.value.trim(), () => turn === latest).catch(() => {}), 150);
    });
  }

  const fmtQty = v => Number(v).toLocaleString('en-IN', { maximumFractionDigits: 0 });

  function find(text) {
    const t = text.trim().toLowerCase();
    if (!t) return null;
    const code = t.toUpperCase(), ofBatch = code.match(batchCode);
    const exact = catalog.get(code) || batches.get(code) || (!isSale && ofBatch && catalog.get(ofBatch[1]));
    if (exact) return exact;
    if (ofBatch && catalog.has(ofBatch[1])) return 'sold out';
    const all = [...catalog.values()];
    const named = all.filter(p => p.name.toLowerCase() === t);
    const partial = named.length ? named : all.filter(p => t.split(/\s+/).every(word => `${p.name} ${p.type || ''} ${p.code}`.toLowerCase().includes(word)));
    return partial.length === 1 ? partial[0] : partial.length;
  }

  // Cost price plus profit, rounded up to a whole taka, as the server does it.
  const salePrice = (cost, percent) => Math.ceil(cost * (1 + percent / 100) - 1e-6);

  function add(product, qty, price, sale, fixed, profit) {
    const existing = rows.find(r => r.product.code === product.code);
    if (existing) {
      existing.qty.value = Number(existing.qty.value || 0) + Number(qty ?? 1);
      return update();
    }
    const part = template.content.cloneNode(true);
    const [tr, warning] = part.querySelectorAll('tr');
    const row = { product, tr, warning, qty: tr.querySelector('.qty'), price: tr.querySelector('.price'), sale: tr.querySelector('.sale'), fixed: tr.querySelector('.fixed'), profit: tr.querySelector('.profit'), codeIn: tr.querySelector('.code-in') };
    tr.querySelector('.name').textContent = product.name;
    tr.querySelector('.code').textContent = (row.sale ? product.next : product.code) + (product.origin ? `, ${product.origin.toLowerCase()}` : '');
    tr.querySelector('.stock').textContent = `${fmtQty(product.stock)} ${product.unit}`;
    row.codeIn.value = product.code;
    row.qty.value = qty ?? 1;
    row.price.value = price ?? product.price;
    if (row.sale) {
      row.sale.value = sale ?? '';
      row.fixed.value = +Number(fixed || product.fixed);
      row.fixed.addEventListener('input', update);
      row.fixed.addEventListener('change', () => { if (row.fixed.value === '') { row.fixed.value = +Number(product.fixed); update(); } });
      row.profit.value = +Number(profit || product.profit);
      // Until someone types a sale price, it follows the cost and the profit.
      row.typed = !!sale && Number(sale) !== salePrice(Number(row.price.value) + Number(row.fixed.value), row.profit.value);
      row.profit.addEventListener('input', () => { row.typed = false; update(); });
      row.profit.addEventListener('change', () => { if (row.profit.value === '') { row.profit.value = +Number(product.profit); update(); } });
      row.sale.addEventListener('input', () => { row.typed = true; update(); });
      row.sale.addEventListener('change', () => { if (row.sale.value === '') { row.typed = false; row.profit.value = +Number(product.profit); update(); } });
    }
    tr.querySelector('.remove').addEventListener('click', () => { rows.splice(rows.indexOf(row), 1); tr.remove(); warning.remove(); update(); scan.focus(); });
    row.qty.addEventListener('input', update);
    row.price.addEventListener('input', update);
    rows.push(row);
    body.append(part);
    update();
  }

  const online = () => !!$('online')?.checked;
  const payBy = form.elements.wallet, second = $('other-amount');
  const way = () => payBy ? payBy.selectedOptions[0].text : 'Cash';
  function update() {
    let subtotal = 0;
    rows.forEach((r, i) => {
      r.codeIn.name = `lines[${i}].code`;
      r.qty.name = `lines[${i}].quantity`;
      r.price.name = `lines[${i}].price`;
      if (r.sale) {
        r.sale.name = `lines[${i}].salePrice`;
        r.cost = Number(r.price.value) + Number(r.fixed.value);
        r.fixed.name = `lines[${i}].fixedCost`;
        r.profit.name = `lines[${i}].profitPercent`;
        if (!r.typed) r.sale.value = r.price.value === '' ? '' : salePrice(r.cost, r.profit.value).toFixed(2);
        else if (r.sale.value !== '' && r.cost > 0) r.profit.value = +((r.sale.value / r.cost - 1) * 100).toFixed(2);
        r.profit.classList.toggle('neg', r.profit.value < 0);
        r.tr.querySelector('.cost-note').textContent = `${fmtQty(r.product.stock)} ${r.product.unit} in stock${r.price.value === '' ? '' : `, cost price ${taka(r.cost)}`}`;
      }
      const amount = Math.round(r.qty.value * r.price.value * 100 + 1e-6) / 100;
      subtotal += amount;
      r.tr.querySelector('.amount').textContent = taka(amount);
      let warn = '';
      const party = $('supplier')?.value.trim().toLowerCase();
      if (r.sale && party && party !== 'opening stock' && r.product.supplier && r.product.supplier.toLowerCase() !== party) warn = `This is a product of ${r.product.supplier}, as its code says. To buy it from someone else, first add it as their product.`;
      else if (isSale && Number(r.qty.value) > Number(r.product.stock)) warn = `Only ${fmtQty(r.product.stock)} ${r.product.unit} in stock.`;
      else if (isSale && r.price.value !== '' && Number(r.price.value) < Number(r.product.cost)) warn = `Below your cost of ${taka(Number(r.product.cost))}. This sells at a loss.`;
      else if (r.sale && r.price.value !== '' && Number(r.price.value) === 0) warn = 'No buying price: when these are sold, their full sale price will count as profit.';
      else if (r.sale?.value && r.cost > Number(r.sale.value)) warn = `Its cost price of ${taka(r.cost)} is more than this sale price. It would sell at a loss.`;
      else if (r.sale?.value && Number(r.product.sale) > 0 && Number(r.sale.value) !== Number(r.product.sale)) warn = `Usual price is ${taka(Number(r.product.sale))}. This batch will sell for ${taka(Number(r.sale.value))}.`;
      r.warning.hidden = !warn;
      r.warning.firstElementChild.textContent = warn;
    });
    $('no-lines').hidden = rows.length > 0;
    $('lines').hidden = !rows.length;
    const delivery = online() ? Number($('delivery-charge').value || 0) : 0;
    const total = subtotal - Number($('discount')?.value || 0) + delivery;
    if ($('subtotal')) {
      $('subtotal').textContent = taka(subtotal);
      $('before-discount').hidden = !Number($('discount').value);
    }
    $('total').textContent = taka(total);
    if ($('with-delivery')) {
      $('with-delivery').hidden = !delivery;
      $('delivery').textContent = taka(delivery);
    }
    if (online()) {
      const left = total - Number($('cash').value || 0);
      $('change').textContent = left < -0.004 ? 'The advance is more than the bill.' : rows.length ? left > 0.004 ? `The courier collects ${taka(left)}.` : 'Nothing left to collect.' : '';
      $('change').classList.toggle('on-credit', left < -0.004);
      $('customer').required = true;
      $('customer-label').textContent = 'Customer';
    } else if ($('cash')) {
      const cash = $('cash').value;
      const other = Number(second?.value || 0);
      const back = Number(cash) + other - total;
      const credit = cash !== '' && back < -0.004;
      $('change').textContent = cash === '' ? !other ? '' : other - total > 0.004 ? 'The second part is more than the bill.' : `The rest, ${taka(total - other)}, is paid by ${way()}.` : credit ? `${taka(-back)} stays due.${$('customer').value.trim() ? '' : ' Choose the customer below.'}` : `Give back ${taka(back)}`;
      $('change').classList.toggle('on-credit', credit);
      $('cash-label').textContent = `${way()} received (৳)`;
      $('customer').required = credit;
      $('customer-label').textContent = credit ? 'Customer (needed for a due)' : 'Customer (optional)';
    }
  }

  // A customer picked from the list is sent by id; any other text is a new or walk-in customer.
  async function findCustomer(text, current = () => true) {
    const page = await ask(form.dataset.customers, text);
    if (!current()) return;
    fill('customers', page);
    matchCustomer();
    update();
  }
  function matchCustomer() {
    const option = [...document.querySelectorAll('#customers option')].find(o => o.value === $('customer').value.trim());
    $('customer-id').value = option ? option.dataset.id : '';
    // Only a new customer's phone is needed.
    $('phone-row').hidden = !online() && (!!option || !($('customer').value.trim() || $('phone').value));
    // A parcel's phone and address come from the picked customer, and go again with them; what was typed stays.
    if (online()) for (const id of ['phone', 'address']) {
      if ($(id).value && $(id).value !== $(id).dataset.filled) continue;
      $(id).value = $(id).dataset.filled = option?.dataset[id] || '';
    }
    const owes = Number(option?.dataset.balance || 0);
    $('customer-due').hidden = !option;
    $('customer-due').textContent = !option ? '' : owes > 0 ? `Already owes ${taka(owes)}` : owes < 0 ? `Has ${taka(-owes)} in advance` : 'Has no due';
  }

  // Scans are handled one after another, and the box is emptied at once, so a fast second scan is never mixed into the first.
  let scans = Promise.resolve(), waiting = 0;
  function submitScan() {
    // The QR code of a label holds the price code too: PANJ-001-02 NPQBQD. Same pattern as SecretCode.
    const text = scan.value.trim().replace(/^(\S+-\d{3,}-\d{2,9})\s+[QMXRAKNTHYPBDZ]+$/i, '$1');
    scan.focus();
    if (!text) return;
    scan.value = '';
    waiting++;
    scans = scans.then(() => addScanned(text)).finally(() => { waiting--; });
  }

  async function addScanned(text) {
    let problem = '';
    try {
      if (isSale) read(await ask(form.dataset.products, text));
      const found = find(text);
      if (found === 'sold out') problem = `Batch ${text.toUpperCase()} has nothing left in stock. Check the label, or scan the product's code.`;
      else if (typeof found === 'object') add(found);
      else problem = found ? `${found >= 30 ? '30 or more' : found} products match "${text}". Type more of the name.` : `No product matches "${text}".`;
    } catch {
      problem = `Could not look up "${text}". Check that the shop app is running and that you are logged in, then try again.`;
    }
    $('scan-error').textContent = problem;
    if (problem && !scan.value) { scan.value = text; scan.select(); }
  }

  // A QR scanner types the code and presses Enter; that must add a line, not save the form.
  form.addEventListener('keydown', e => {
    if (e.key === 'Enter' && e.target.matches('input')) {
      e.preventDefault();
      if (e.target === scan) submitScan();
      else if (e.target.closest('#lines')) scan.focus();
    }
  });
  if ($('supplier')) {
    const known = new Set([...document.querySelectorAll('#suppliers option')].map(o => o.value.toLowerCase())).add('opening stock').add('');
    const match = () => { $('supplier-phone').hidden = known.has($('supplier').value.trim().toLowerCase()); };
    $('supplier').addEventListener('input', () => { match(); update(); });
    match();
  }
  $('add').addEventListener('click', submitScan);
  if (isSale) whileTyping(scan, async (text, current) => { const page = await ask(form.dataset.products, text); if (current()) { read(page); fill('catalog', page); } });
  $('discount')?.addEventListener('input', update);
  for (const field of [$('cash'), second, payBy]) field?.addEventListener('input', update);
  $('all-credit')?.addEventListener('click', () => { $('cash').value = 0; update(); $('customer').focus(); });
  // Store or online: fields of the other kind are hidden and not sent.
  function chooseChannel() {
    const on = online();
    form.querySelectorAll('[data-online], [data-store]').forEach(box => {
      box.hidden = 'online' in box.dataset !== on;
      box.querySelectorAll('input, select').forEach(field => { field.disabled = box.hidden; });
    });
    if (on) $('cash-label').textContent = 'Advance paid (৳)';
    $('cash').placeholder = on ? '0.00' : 'Paid in full';
    $('phone-label').textContent = on ? 'Phone' : 'Phone (optional)';
    $('phone').required = on;
    form.querySelector('.primary.big').textContent = on ? 'Save order' : 'Save sale';
    matchCustomer();
    update();
  }
  if ($('online')) {
    form.querySelectorAll('[name=online]').forEach(choice => choice.addEventListener('change', chooseChannel));
    $('delivery-charge').addEventListener('input', update);
  }
  if ($('customer')) {
    const picked = [...document.querySelectorAll('#customers option')].find(o => o.dataset.id === $('customer-id').value);
    if (picked) $('customer').value = picked.value;
    $('customer').addEventListener('input', () => { matchCustomer(); update(); });
    whileTyping($('customer'), findCustomer);
    chooseChannel();
  }
  let customerChecked = null;
  form.addEventListener('submit', e => {
    // Finish the last scan, and find a customer typed too fast for the list, before anything is sent.
    const customer = $('customer')?.value.trim();
    if (waiting || (customer && !$('customer-id').value && customerChecked !== customer)) {
      e.preventDefault();
      e.stopImmediatePropagation();
      const scanning = waiting > 0;
      scans.then(() => customer && findCustomer(customer)).then(() => {
        customerChecked = customer;
        if (!scanning || !$('scan-error').textContent) form.requestSubmit();
      }).catch(() => { $('scan-error').textContent = 'Could not reach the shop app, so nothing was saved. Check that it is running and that you are logged in, then save again.'; });
      return;
    }
    if (!rows.length) {
      e.preventDefault();
      e.stopImmediatePropagation();
      $('scan-error').textContent = 'Add at least one product first.';
      scan.focus();
    }
  }, true);

  document.querySelectorAll('#initial li').forEach(li => {
    const product = find(li.dataset.code);
    if (product?.code) add(product, li.dataset.qty, li.dataset.price, li.dataset.sale, li.dataset.fixed, li.dataset.profit);
  });
  update();
}
