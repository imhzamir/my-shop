'use strict';
const taka = n => (n < 0 ? '-৳' : '৳') + Math.abs(n).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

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
  const catalog = new Map([...document.querySelectorAll('#catalog option')].map(o => [o.value, { code: o.value, ...o.dataset }]));
  const batches = new Map(), rows = [], batchCode = /^(.+-\d{5,})-\d{2,}$/;
  const firstSeen = new Set();
  document.querySelectorAll('#batches li').forEach(li => {
    const product = catalog.get(li.dataset.product), { code, stock, price, cost } = li.dataset;
    batches.set(code, { ...product, code, stock, price, cost });
    // Without a batch number the oldest batch is sold, so its price is the one to suggest.
    if (!firstSeen.has(product.code)) { firstSeen.add(product.code); product.price = price; }
  });

  const fmtQty = v => Number(v).toLocaleString('en-IN', { maximumFractionDigits: 3 });

  function find(text) {
    const t = text.trim().toLowerCase();
    if (!t) return null;
    const code = t.toUpperCase(), ofBatch = code.match(batchCode);
    const exact = catalog.get(code) || batches.get(code) || (!isSale && ofBatch && catalog.get(ofBatch[1]));
    if (exact) return exact;
    if (ofBatch && catalog.has(ofBatch[1])) return 'sold out';
    const all = [...catalog.values()];
    const named = all.filter(p => p.name.toLowerCase() === t);
    const partial = named.length ? named : all.filter(p => t.split(/\s+/).every(word => `${p.name} ${p.code}`.toLowerCase().includes(word)));
    return partial.length === 1 ? partial[0] : partial.length;
  }

  // Cost price plus profit, rounded up to a whole taka, as the server does it.
  const salePrice = (cost, percent) => Math.ceil(cost * (1 + percent / 100) - 1e-6);

  function add(product, qty, price, sale, fixed, profit) {
    const existing = rows.find(r => r.product.code === product.code);
    if (existing) {
      existing.qty.value = +(Number(existing.qty.value || 0) + Number(qty ?? 1)).toFixed(3);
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
        r.tr.querySelector('.cost-note').textContent = `${fmtQty(r.product.stock)} ${r.product.unit} in stock${r.price.value === '' ? '' : `, cost price ${taka(r.cost)}`}`;
      }
      const amount = Math.round(r.qty.value * r.price.value * 100 + 1e-6) / 100;
      subtotal += amount;
      r.tr.querySelector('.amount').textContent = taka(amount);
      let warn = '';
      if (isSale && Number(r.qty.value) > Number(r.product.stock)) warn = `Only ${fmtQty(r.product.stock)} ${r.product.unit} in stock.`;
      else if (isSale && r.price.value !== '' && Number(r.price.value) < Number(r.product.cost)) warn = `Below your cost of ${taka(Number(r.product.cost))}. This sells at a loss.`;
      else if (r.sale && r.price.value !== '' && Number(r.price.value) === 0) warn = 'No buying price: when these are sold, their full sale price will count as profit.';
      else if (r.sale?.value && r.cost > Number(r.sale.value)) warn = `Its cost price of ${taka(r.cost)} is more than this sale price. It would sell at a loss.`;
      else if (r.sale?.value && Number(r.product.sale) > 0 && Number(r.sale.value) !== Number(r.product.sale)) warn = `Usual price is ${taka(Number(r.product.sale))}. This batch will sell for ${taka(Number(r.sale.value))}.`;
      r.warning.hidden = !warn;
      r.warning.firstElementChild.textContent = warn;
    });
    $('no-lines').hidden = rows.length > 0;
    $('lines').hidden = !rows.length;
    const total = subtotal - Number($('discount')?.value || 0);
    if ($('subtotal')) {
      $('subtotal').textContent = taka(subtotal);
      $('before-discount').hidden = !Number($('discount').value);
    }
    $('total').textContent = taka(total);
    if ($('cash')) {
      const cash = $('cash').value;
      const back = Number(cash) - total;
      const credit = cash !== '' && back < -0.004;
      $('change').textContent = cash === '' ? '' : credit ? `${taka(-back)} stays due.${$('customer').value.trim() ? '' : ' Choose the customer below.'}` : `Give back ${taka(back)}`;
      $('change').classList.toggle('on-credit', credit);
      $('customer').required = credit;
      $('customer-label').textContent = credit ? 'Customer (needed for a due)' : 'Customer (optional)';
    }
  }

  // A customer picked from the list is sent by id; any other text is a new or walk-in customer.
  function matchCustomer() {
    const option = [...document.querySelectorAll('#customers option')].find(o => o.value === $('customer').value.trim());
    $('customer-id').value = option ? option.dataset.id : '';
    // Only a new customer's phone is needed.
    $('phone-row').hidden = !!option || !($('customer').value.trim() || $('phone').value);
    const owes = Number(option?.dataset.balance || 0);
    $('customer-due').hidden = !option;
    $('customer-due').textContent = !option ? '' : owes > 0 ? `Already owes ${taka(owes)}` : owes < 0 ? `Has ${taka(-owes)} in advance` : 'Has no due';
  }

  function submitScan() {
    const found = find(scan.value);
    if (found === null) return;
    if (found === 'sold out') {
      $('scan-error').textContent = `Batch ${scan.value.trim().toUpperCase()} has nothing left in stock. Check the label, or scan the product's code.`;
      return scan.select();
    }
    const ok = typeof found === 'object';
    $('scan-error').textContent = ok ? '' : found ? `${found} products match "${scan.value}". Type more of the name.` : `No product matches "${scan.value}".`;
    if (ok) { add(found); scan.value = ''; } else scan.select();
    scan.focus();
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
    $('supplier').addEventListener('input', match);
    match();
  }
  $('add').addEventListener('click', submitScan);
  $('discount')?.addEventListener('input', update);
  $('cash')?.addEventListener('input', update);
  $('all-credit')?.addEventListener('click', () => { $('cash').value = 0; update(); $('customer').focus(); });
  if ($('customer')) {
    const picked = [...document.querySelectorAll('#customers option')].find(o => o.dataset.id === $('customer-id').value);
    if (picked) $('customer').value = picked.value;
    $('customer').addEventListener('input', () => { matchCustomer(); update(); });
    matchCustomer();
  }
  form.addEventListener('submit', e => {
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
