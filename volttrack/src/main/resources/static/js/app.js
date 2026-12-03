/* VoltTrack frontend - vanilla JS SPA (hash routing). All data comes from the Spring Boot REST API. */
let ME = null, charts = {}, timer = null;
const $ = (s, el = document) => el.querySelector(s);
const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const money = n => '₹' + Number(n || 0).toLocaleString('en-IN', {minimumFractionDigits: 2, maximumFractionDigits: 2});
const kwh = n => Number(n || 0).toFixed(2) + ' kWh';
const dt = s => s ? new Date(s).toLocaleString('en-IN', {dateStyle: 'medium', timeStyle: 'short'}) : '—';
const badge = s => `<span class="badge ${String(s).toLowerCase()}">${String(s).replace('_', ' ')}</span>`;
const isAdmin = () => ME && ME.role === 'ADMIN';
const debounce = (f, ms) => { let t; return (...a) => { clearTimeout(t); t = setTimeout(() => f(...a), ms); }; };
const icons = () => window.lucide && lucide.createIcons();
const go = h => location.hash === '#' + h ? route() : (location.hash = h);

async function api(path, opts = {}) {
  const res = await fetch('/api' + path, {
    method: opts.method || 'GET', credentials: 'same-origin',
    headers: {'Content-Type': 'application/json'},
    body: opts.body !== undefined ? JSON.stringify(opts.body) : undefined
  });
  if (res.status === 401) { location.href = '/login.html'; throw new Error('Session expired'); }
  const text = await res.text();
  let data = null; try { data = text ? JSON.parse(text) : null; } catch (e) { /* non-JSON */ }
  if (!res.ok) throw new Error((data && data.message) || 'Request failed (' + res.status + ')');
  return data;
}

function toast(msg, type = 'ok') {
  const t = document.createElement('div'); t.className = 'toast ' + (type === 'error' ? 'error' : ''); t.textContent = msg;
  $('#toasts').appendChild(t); setTimeout(() => t.remove(), 4200);
}

function modal(title, body, {onSubmit, submitText = 'Save', wide} = {}) {
  const m = document.createElement('div'); m.className = 'modal-bg';
  m.innerHTML = `<div class="modal ${wide ? 'wide' : ''}"><div class="modal-h"><h3>${title}</h3><button class="icon-btn" data-x type="button">✕</button></div>
  <form class="modal-b">${body}<div class="modal-f">${onSubmit
    ? `<button type="button" class="btn ghost" data-x>Cancel</button><button class="btn primary" type="submit">${submitText}</button>`
    : `<button type="button" class="btn ghost" data-x>Close</button>`}</div></form></div>`;
  document.body.appendChild(m);
  const close = () => m.remove();
  m.querySelectorAll('[data-x]').forEach(b => b.onclick = close);
  m.addEventListener('mousedown', e => { if (e.target === m) close(); });
  const form = $('form', m);
  form.onsubmit = async e => {
    e.preventDefault();
    if (!onSubmit) return close();
    const btn = $('[type=submit]', form); btn.disabled = true;
    try { await onSubmit(Object.fromEntries(new FormData(form))); close(); }
    catch (err) { toast(err.message, 'error'); btn.disabled = false; }
  };
  icons(); return {close, el: m};
}

function confirmBox(msg) {
  return new Promise(res => {
    const m = document.createElement('div'); m.className = 'modal-bg';
    m.innerHTML = `<div class="modal small"><div class="modal-b"><h3>Please confirm</h3><p>${msg}</p>
    <div class="modal-f"><button class="btn ghost" data-n>Cancel</button><button class="btn danger" data-y>Confirm</button></div></div></div>`;
    document.body.appendChild(m);
    $('[data-n]', m).onclick = () => { m.remove(); res(false); };
    $('[data-y]', m).onclick = () => { m.remove(); res(true); };
  });
}

/* Generic table: sorting (click headers) + pagination */
function dataTable(el, cols, rows, o = {}) {
  const ps = o.pageSize || 8; let page = 1, sk = -1, dir = 1;
  const draw = () => {
    if (!rows.length) { el.innerHTML = `<div class="empty"><i data-lucide="inbox"></i><h3>${o.empty || 'Nothing here yet'}</h3></div>`; icons(); return; }
    const data = [...rows];
    if (sk >= 0) data.sort((a, b) => { const x = cols[sk].s(a), y = cols[sk].s(b); return (x > y ? 1 : x < y ? -1 : 0) * dir; });
    const pages = Math.max(1, Math.ceil(data.length / ps)); page = Math.min(page, pages);
    el.innerHTML = `<div class="tbl-wrap"><table><thead><tr>${cols.map((c, i) =>
      `<th ${c.s ? `class="sortable" data-i="${i}"` : ''}>${c.h}${sk === i ? (dir > 0 ? ' ▲' : ' ▼') : ''}</th>`).join('')}</tr></thead>
      <tbody>${data.slice((page - 1) * ps, page * ps).map(r => `<tr>${cols.map(c => `<td>${c.c(r)}</td>`).join('')}</tr>`).join('')}</tbody></table></div>
      <div class="pager"><span>${data.length} record${data.length === 1 ? '' : 's'}</span><div>
      <button class="btn sm ghost" ${page <= 1 ? 'disabled' : ''} data-p="-1">Prev</button> Page ${page} / ${pages}
      <button class="btn sm ghost" ${page >= pages ? 'disabled' : ''} data-p="1">Next</button></div></div>`;
    el.querySelectorAll('th.sortable').forEach(th => th.onclick = () => { const i = +th.dataset.i; dir = sk === i ? -dir : 1; sk = i; draw(); });
    el.querySelectorAll('[data-p]').forEach(b => b.onclick = () => { page += +b.dataset.p; draw(); });
    icons();
  };
  draw();
}
const act = (icon, title, fn, cls = '') => `<button class="icon-btn ${cls}" title="${title}" onclick="${fn}"><i data-lucide="${icon}"></i></button>`;

function mkChart(id, cfg) {
  if (charts[id]) charts[id].destroy();
  const c = document.getElementById(id); if (!c) return;
  cfg.options = Object.assign({responsive: true, maintainAspectRatio: false}, cfg.options || {});
  charts[id] = new Chart(c, cfg);
}
const GREEN = '#10b981', BLUE = '#2563eb';

/* ---------------- routing ---------------- */
const routes = {
  dashboard: ['Dashboard', pgDashboard], stations: ['Charging Stations', pgStations], vehicles: ['Vehicles', pgVehicles],
  sessions: ['Charging Sessions', pgSessions], tariffs: ['Tariff Management', pgTariffs], transactions: ['Transactions', pgTransactions],
  reports: ['Reports & Analytics', pgReports], settings: ['Settings', pgSettings]
};
async function route() {
  clearInterval(timer);
  Object.values(charts).forEach(c => c.destroy()); charts = {};
  let name = location.hash.slice(1) || 'dashboard';
  if (!routes[name] || (name === 'reports' && !isAdmin())) name = 'dashboard';
  const [title, fn] = routes[name];
  $('#pageTitle').textContent = title;
  document.querySelectorAll('#nav a[data-r]').forEach(a => a.classList.toggle('active', a.dataset.r === name));
  $('#sidebar').classList.remove('open');
  const v = $('#view'); v.innerHTML = '<div class="loading"><div class="spinner"></div></div>';
  try { await fn(v); }
  catch (e) { v.innerHTML = `<div class="card empty"><h3>Something went wrong</h3><p>${esc(e.message)}</p><button class="btn ghost" onclick="route()">Retry</button></div>`; }
  icons();
}

async function logout() { await fetch('/api/auth/logout', {method: 'POST', credentials: 'same-origin'}); location.href = '/login.html'; }

async function boot() {
  ME = await api('/auth/me');
  $('#pn').textContent = ME.fullName; $('#pr').textContent = ME.role === 'ADMIN' ? 'Administrator' : 'Operator';
  $('#av').textContent = ME.fullName[0];
  if (!isAdmin()) document.querySelectorAll('[data-admin]').forEach(e => e.style.display = 'none');
  $('#logout').onclick = e => { e.preventDefault(); logout(); }; $('#logout2').onclick = logout;
  $('#burger').onclick = () => $('#sidebar').classList.toggle('open');
  $('#bell').onclick = async () => {
    const d = $('#ddN'); d.classList.toggle('open'); $('#ddP').classList.remove('open');
    if (d.classList.contains('open')) {
      const a = await api('/activity');
      $('#notes').innerHTML = a.length ? a.map(x => `<div class="it"><b>${esc(x.type)}</b> · ${esc(x.message)}<span class="sub">${dt(x.createdAt)}</span></div>`).join('') : '<div class="it">No recent activity</div>';
      $('.dot').style.display = 'none';
    }
  };
  $('#prof').onclick = () => { $('#ddP').classList.toggle('open'); $('#ddN').classList.remove('open'); };
  document.addEventListener('click', e => { if (!e.target.closest('.dd')) document.querySelectorAll('.dd').forEach(d => d.classList.remove('open')); });
  window.addEventListener('hashchange', route);
  route();
}

/* ---------------- Dashboard ---------------- */
async function pgDashboard(v) {
  const draw = d => {
    const c = d.cards, t = d.tariff.tariff;
    const cards = [
      ['plug-zap', 'Total stations', c.totalStations, 'slate'], ['circle-check', 'Available', c.availableStations, 'green'],
      ['battery-charging', 'Occupied', c.occupiedStations, 'blue'], ['power-off', `Offline (+${c.maintenanceStations} maintenance)`, c.offlineStations, 'red'],
      ['activity', 'Active sessions', c.activeSessions, 'blue'], ['car', 'Registered vehicles', c.totalVehicles, 'slate'],
      ['zap', 'Energy consumed', kwh(c.totalEnergyKwh), 'amber'], ['indian-rupee', `Revenue (paid) · ${money(c.pendingRevenue)} pending`, money(c.totalRevenue), 'green']];
    v.innerHTML = `
    <div class="banner"><div><small>Current base tariff</small><span class="big">${money(t.ratePerKwh)}/kWh</span></div>
      <div><small>Right now (${d.tariff.period.replace('_', ' ').toLowerCase()})</small><b style="font-size:20px">${money(d.tariff.effectiveRateNow)}/kWh</b></div>
      <div><small>Peak / Off-peak</small><b>${t.peakRate ? money(t.peakRate) : '—'} / ${t.offPeakRate ? money(t.offPeakRate) : '—'}</b></div>
      <div><small>Service fee</small><b>${t.serviceFeePercent}%</b></div><div style="flex:1"></div>
      <div class="quick"><button class="btn primary" onclick="startSessionModal()"><i data-lucide="play"></i>Start session</button>
      <button class="btn ghost" onclick="vehicleForm()"><i data-lucide="car"></i>Register vehicle</button>
      ${isAdmin() ? `<button class="btn ghost" onclick="stationForm()"><i data-lucide="plus"></i>Add station</button><button class="btn ghost" onclick="go('tariffs')"><i data-lucide="tag"></i>Update tariff</button>` : ''}</div></div>
    <div class="grid g4 mt">${cards.map(x => `<div class="card metric"><div class="ic ${x[3]}"><i data-lucide="${x[0]}"></i></div><div><div class="v">${x[2]}</div><div class="l">${x[1]}</div></div></div>`).join('')}</div>
    <div class="grid g2 mt"><div class="card"><h3>Daily energy consumption (kWh)</h3><div class="chart-box"><canvas id="c1"></canvas></div></div>
      <div class="card"><h3>Revenue over time (paid, ₹)</h3><div class="chart-box"><canvas id="c2"></canvas></div></div>
      <div class="card"><h3>Station utilization, last 7 days (%)</h3><div class="chart-box"><canvas id="c3"></canvas></div></div>
      <div class="card"><h3>Charging session statistics</h3><div class="chart-box"><canvas id="c4"></canvas></div></div></div>
    <div class="card mt"><h3>Station availability</h3><div class="stn-grid">${d.stations.map(s => `<div class="stn"><b>${esc(s.stationCode)}</b><span class="sub">${esc(s.name)}</span>${badge(s.status)}</div>`).join('')}</div></div>
    <div class="grid g2 mt"><div class="card flush"><div style="padding:18px 20px 0"><h3>Recent charging sessions</h3></div><div id="rs"></div></div>
      <div class="card flush"><div style="padding:18px 20px 0"><h3>Recent transactions</h3></div><div id="rt"></div></div></div>
    <div class="card mt"><h3>Latest system activity</h3><div class="list">${d.activity.map(a => `<div class="li"><span><span class="chip">${esc(a.type)}</span> ${esc(a.message)}</span><span class="sub">${dt(a.createdAt)}</span></div>`).join('') || '<div class="empty">No activity yet</div>'}</div></div>`;
    dataTable($('#rs'), [{h: 'Session', c: s => `<span class="mono">${esc(s.sessionRef)}</span><span class="sub">${esc(s.vehicle.registrationNumber)} @ ${esc(s.station.stationCode)}</span>`},
      {h: 'Energy', c: s => kwh(s.energyKwh)}, {h: 'Status', c: s => badge(s.status)}], d.recentSessions, {pageSize: 5});
    dataTable($('#rt'), [{h: 'Txn', c: t => `<span class="mono">${esc(t.txnRef)}</span>`}, {h: 'Amount', c: t => money(t.totalAmount)}, {h: 'Payment', c: t => badge(t.paymentStatus)}], d.recentTransactions, {pageSize: 5});
    const ch = d.charts;
    mkChart('c1', {type: 'line', data: {labels: ch.energy.map(x => x.label), datasets: [{data: ch.energy.map(x => x.value), borderColor: GREEN, backgroundColor: 'rgba(16,185,129,.15)', fill: true, tension: .35}]}, options: {plugins: {legend: {display: false}}}});
    mkChart('c2', {type: 'bar', data: {labels: ch.revenue.map(x => x.label), datasets: [{data: ch.revenue.map(x => x.value), backgroundColor: BLUE, borderRadius: 6}]}, options: {plugins: {legend: {display: false}}}});
    mkChart('c3', {type: 'bar', data: {labels: ch.utilization.map(x => x.code), datasets: [{data: ch.utilization.map(x => x.utilizationPercent), backgroundColor: GREEN, borderRadius: 6}]}, options: {indexAxis: 'y', plugins: {legend: {display: false}}}});
    mkChart('c4', {type: 'doughnut', data: {labels: Object.keys(ch.sessionStats), datasets: [{data: Object.values(ch.sessionStats), backgroundColor: [BLUE, GREEN, '#94a3b8']}]}, options: {plugins: {legend: {position: 'bottom'}}}});
    icons();
  };
  draw(await api('/dashboard'));
  timer = setInterval(async () => { if (!document.hidden && !document.querySelector('.modal-bg')) { try { draw(await api('/dashboard')); } catch (e) { /* ignore */ } } }, 15000);
}

/* ---------------- Stations ---------------- */
async function pgStations(v) {
  const first = await api('/stations');
  const locs = [...new Set(first.map(s => s.location))].sort();
  v.innerHTML = `<div class="toolbar"><div class="search"><i data-lucide="search"></i><input id="q" placeholder="Search by name, ID or location…"></div>
    <select id="fs"><option value="">All statuses</option>${['AVAILABLE', 'OCCUPIED', 'OFFLINE', 'MAINTENANCE'].map(s => `<option>${s}</option>`).join('')}</select>
    <select id="fl"><option value="">All locations</option>${locs.map(l => `<option>${esc(l)}</option>`).join('')}</select>
    ${isAdmin() ? '<button class="btn primary" onclick="stationForm()"><i data-lucide="plus"></i>Add station</button>' : ''}</div><div class="card flush" id="tbl"></div>`;
  const cols = [
    {h: 'Station', s: r => r.stationCode, c: r => `<b>${esc(r.name)}</b><span class="sub mono">${esc(r.stationCode)}</span>`},
    {h: 'Location', s: r => r.location, c: r => esc(r.location)}, {h: 'Connector', s: r => r.connectorType, c: r => `<span class="chip">${r.connectorType}</span>`},
    {h: 'Capacity', s: r => r.maxCapacityKw, c: r => r.maxCapacityKw + ' kW'}, {h: 'Occupancy', c: r => `${r.occupancy}/1`},
    {h: 'Status', s: r => r.status, c: r => badge(r.status)},
    {h: 'Actions', c: r => `<div class="row-actions">${act('eye', 'Details', `viewStation(${r.id})`)}
      ${r.status === 'AVAILABLE' ? act('play', 'Start session', `startSessionModal(${r.id})`) : ''}
      ${isAdmin() ? act('pencil', 'Edit', `stationForm(${r.id})`) + act('trash-2', 'Delete', `delStation(${r.id})`) : ''}</div>`}];
  const load = async () => {
    const p = new URLSearchParams();
    if ($('#q').value) p.set('q', $('#q').value); if ($('#fs').value) p.set('status', $('#fs').value); if ($('#fl').value) p.set('location', $('#fl').value);
    dataTable($('#tbl'), cols, await api('/stations?' + p), {empty: 'No stations match your filters'});
  };
  const safe = debounce(() => load().catch(e => toast(e.message, 'error')), 250);
  $('#q').oninput = safe; $('#fs').onchange = safe; $('#fl').onchange = safe;
  await load();
}
async function viewStation(id) {
  const s = await api('/stations/' + id);
  modal('Station ' + esc(s.stationCode), `<dl class="kv"><dt>Name</dt><dd>${esc(s.name)}</dd><dt>Location</dt><dd>${esc(s.location)}</dd>
    <dt>Connector</dt><dd>${s.connectorType}</dd><dt>Max capacity</dt><dd>${s.maxCapacityKw} kW</dd><dt>Status</dt><dd>${badge(s.status)}</dd>
    <dt>Current occupancy</dt><dd>${s.occupancy}/1</dd><dt>Sessions ever hosted</dt><dd>${s.totalSessions}</dd><dt>Registered</dt><dd>${dt(s.registeredAt)}</dd></dl>`);
}
async function stationForm(id) {
  const s = id ? await api('/stations/' + id) : {connectorType: 'CCS2', status: 'AVAILABLE'};
  const occ = s.status === 'OCCUPIED';
  modal(id ? 'Edit station' : 'Add charging station', `
    <div class="form2"><label>Station ID<input name="stationCode" required pattern="[A-Za-z0-9\\-]{3,20}" title="3-20 letters, digits or dashes" value="${esc(s.stationCode || '')}" ${id ? 'readonly' : ''}></label>
    <label>Name<input name="name" required maxlength="100" value="${esc(s.name || '')}"></label></div>
    <label>Location<input name="location" required maxlength="150" value="${esc(s.location || '')}"></label>
    <div class="form2"><label>Connector type<select name="connectorType">${['CCS2', 'CHADEMO', 'TYPE2'].map(c => `<option ${s.connectorType === c ? 'selected' : ''}>${c}</option>`).join('')}</select></label>
    <label>Max capacity (kW)<input name="maxCapacityKw" type="number" step="0.1" min="1" max="1000" required value="${s.maxCapacityKw ?? ''}"></label></div>
    <label>Status<select name="status" ${occ ? 'disabled' : ''}>${(occ ? ['OCCUPIED'] : ['AVAILABLE', 'OFFLINE', 'MAINTENANCE']).map(c => `<option ${s.status === c ? 'selected' : ''}>${c}</option>`).join('')}</select></label>
    ${occ ? '<p class="hint">Occupied stations change status automatically when the session stops.</p>' : ''}`,
    {onSubmit: async d => {
      const body = {...d, maxCapacityKw: +d.maxCapacityKw, status: occ ? undefined : d.status};
      await api('/stations' + (id ? '/' + id : ''), {method: id ? 'PUT' : 'POST', body});
      toast(id ? 'Station updated' : 'Station added'); route();
    }});
}
async function delStation(id) {
  if (!await confirmBox('Deactivate this station? Its session history is kept.')) return;
  try { await api('/stations/' + id, {method: 'DELETE'}); toast('Station deactivated'); route(); } catch (e) { toast(e.message, 'error'); }
}

/* ---------------- Vehicles ---------------- */
async function pgVehicles(v) {
  v.innerHTML = `<div class="toolbar"><div class="search"><i data-lucide="search"></i><input id="q" placeholder="Search registration, model or owner…"></div>
    <select id="fc"><option value="">All connectors</option><option>CCS2</option><option>CHADEMO</option><option>TYPE2</option></select>
    <button class="btn primary" onclick="vehicleForm()"><i data-lucide="plus"></i>Register vehicle</button></div><div class="card flush" id="tbl"></div>`;
  const cols = [
    {h: 'Registration', s: r => r.registrationNumber, c: r => `<b class="mono">${esc(r.registrationNumber)}</b>`}, {h: 'Model', s: r => r.model, c: r => esc(r.model)},
    {h: 'Owner', s: r => r.ownerName, c: r => esc(r.ownerName)}, {h: 'Battery', s: r => r.batteryCapacityKwh, c: r => r.batteryCapacityKwh + ' kWh'},
    {h: 'Connector', c: r => `<span class="chip">${r.connectorType}</span>`},
    {h: 'Actions', c: r => `<div class="row-actions">${act('history', 'Charging history', `vehicleHistory(${r.id})`)}
      ${isAdmin() ? act('pencil', 'Edit', `vehicleForm(${r.id})`) + act('trash-2', 'Delete', `delVehicle(${r.id})`) : ''}</div>`}];
  const load = async () => {
    const p = new URLSearchParams(); if ($('#q').value) p.set('q', $('#q').value); if ($('#fc').value) p.set('connector', $('#fc').value);
    dataTable($('#tbl'), cols, await api('/vehicles?' + p), {empty: 'No vehicles found'});
  };
  const safe = debounce(() => load().catch(e => toast(e.message, 'error')), 250);
  $('#q').oninput = safe; $('#fc').onchange = safe; await load();
}
async function vehicleForm(id) {
  const x = id ? await api('/vehicles/' + id) : {connectorType: 'CCS2'};
  modal(id ? 'Edit vehicle' : 'Register vehicle', `
    <div class="form2"><label>Registration number<input name="registrationNumber" required maxlength="20" value="${esc(x.registrationNumber || '')}"></label>
    <label>Model<input name="model" required maxlength="100" value="${esc(x.model || '')}"></label>
    <label>Owner name<input name="ownerName" required maxlength="100" value="${esc(x.ownerName || '')}"></label>
    <label>Battery capacity (kWh)<input name="batteryCapacityKwh" type="number" step="0.1" min="1" max="300" required value="${x.batteryCapacityKwh ?? ''}"></label></div>
    <label>Compatible connector<select name="connectorType">${['CCS2', 'CHADEMO', 'TYPE2'].map(c => `<option ${x.connectorType === c ? 'selected' : ''}>${c}</option>`).join('')}</select></label>`,
    {onSubmit: async d => {
      await api('/vehicles' + (id ? '/' + id : ''), {method: id ? 'PUT' : 'POST', body: {...d, batteryCapacityKwh: +d.batteryCapacityKwh}});
      toast(id ? 'Vehicle updated' : 'Vehicle registered'); if (location.hash === '#vehicles') route();
    }});
}
async function delVehicle(id) {
  if (!await confirmBox('Delete this vehicle? Vehicles with charging history cannot be deleted.')) return;
  try { await api('/vehicles/' + id, {method: 'DELETE'}); toast('Vehicle deleted'); route(); } catch (e) { toast(e.message, 'error'); }
}
async function vehicleHistory(id) {
  const [veh, rows] = await Promise.all([api('/vehicles/' + id), api('/vehicles/' + id + '/sessions')]);
  const m = modal(`Charging history · ${esc(veh.registrationNumber)}`, '<div id="vh"></div>', {wide: true});
  dataTable($('#vh', m.el), [{h: 'Session', c: s => `<span class="mono">${esc(s.sessionRef)}</span>`}, {h: 'Station', c: s => esc(s.station.stationCode)},
    {h: 'Started', c: s => dt(s.startTime)}, {h: 'Energy', c: s => kwh(s.energyKwh)}, {h: 'Cost', c: s => money(s.totalCost)}, {h: 'Status', c: s => badge(s.status)}], rows, {pageSize: 6, empty: 'No charging sessions yet'});
}

/* ---------------- Sessions ---------------- */
async function pgSessions(v) {
  const all = await api('/sessions');
  const active = all.filter(s => s.status === 'ACTIVE');
  v.innerHTML = `<div class="toolbar"><h3 style="flex:1">Active sessions <span class="sim">SIMULATED</span></h3>
    <button class="btn primary" onclick="startSessionModal()"><i data-lucide="play"></i>Start session</button></div>
    <div class="grid g3" id="act">${active.length ? active.map(sessCard).join('') : '<div class="card empty" style="grid-column:1/-1"><i data-lucide="battery-charging"></i><h3>No active sessions</h3><p>Start one to simulate charging.</p></div>'}</div>
    <div class="toolbar mt"><h3 style="flex:1">Session history</h3><select id="fs"><option value="">All statuses</option><option>ACTIVE</option><option>COMPLETED</option><option>CANCELLED</option></select></div>
    <div class="card flush" id="tbl"></div>`;
  const cols = [{h: 'Session', s: r => r.sessionRef, c: r => `<span class="mono">${esc(r.sessionRef)}</span>`},
    {h: 'Vehicle', c: r => `${esc(r.vehicle.registrationNumber)}<span class="sub">${esc(r.vehicle.model)}</span>`}, {h: 'Station', c: r => esc(r.station.stationCode)},
    {h: 'Started', s: r => r.startTime, c: r => dt(r.startTime)}, {h: 'Energy', s: r => r.energyKwh, c: r => kwh(r.energyKwh)},
    {h: 'Cost', s: r => r.totalCost, c: r => money(r.totalCost)}, {h: 'Status', c: r => badge(r.status)}, {h: '', c: r => act('eye', 'Details', `sessionDetails(${r.id})`)}];
  const draw = () => dataTable($('#tbl'), cols, all.filter(s => !$('#fs').value || s.status === $('#fs').value), {empty: 'No sessions match'});
  $('#fs').onchange = draw; draw();
}
function sessCard(s) {
  const pct = Math.min(100, s.energyKwh / s.vehicle.batteryCapacityKwh * 100);
  return `<div class="sess"><div class="top"><div><b>${esc(s.vehicle.registrationNumber)}</b><span class="sub">${esc(s.vehicle.model)} · ${esc(s.station.name)}</span></div>${badge('ACTIVE')}</div>
    <span class="sub mono">${esc(s.sessionRef)} · started ${dt(s.startTime)}</span>
    <div class="bar"><i style="width:${pct.toFixed(1)}%"></i></div><span class="sub">${pct.toFixed(0)}% of ${s.vehicle.batteryCapacityKwh} kWh battery (simulated)</span>
    <div class="nums"><div><b>${kwh(s.energyKwh)}</b><span class="sub">delivered</span></div><div><b>${money(s.totalCost)}</b><span class="sub">est. cost</span></div><div><b>${money(s.appliedRate)}</b><span class="sub">₹/kWh locked${s.serviceFeePercent ? ' +' + s.serviceFeePercent + '%' : ''}</span></div></div>
    <div class="ctl"><input type="number" id="e${s.id}" value="5" min="0.1" step="0.1" max="100"><button class="btn ghost sm" onclick="simEnergy(${s.id})"><i data-lucide="plus"></i>Simulate kWh</button>
    <button class="btn danger sm" onclick="stopSession(${s.id})"><i data-lucide="square"></i>Stop</button></div></div>`;
}
async function simEnergy(id) {
  try { await api(`/sessions/${id}/simulate-energy`, {method: 'POST', body: {kwh: +$('#e' + id).value}}); toast('Energy added'); route(); } catch (e) { toast(e.message, 'error'); }
}
async function stopSession(id) {
  if (!await confirmBox('Stop this session and generate the bill?')) return;
  try {
    const s = await api(`/sessions/${id}/stop`, {method: 'POST'});
    toast(s.status === 'CANCELLED' ? 'Session cancelled (no energy delivered, no bill)' : `Session completed · ${money(s.totalCost)} billed`);
    if (s.status === 'COMPLETED') go('transactions'); else route();
  } catch (e) { toast(e.message, 'error'); }
}
async function sessionDetails(id) {
  const s = await api('/sessions/' + id);
  modal('Session ' + esc(s.sessionRef), `<dl class="kv"><dt>Vehicle</dt><dd>${esc(s.vehicle.registrationNumber)} · ${esc(s.vehicle.model)}</dd><dt>Station</dt><dd>${esc(s.station.stationCode)} · ${esc(s.station.name)}</dd>
    <dt>Started</dt><dd>${dt(s.startTime)}</dd><dt>Ended</dt><dd>${dt(s.endTime)}</dd><dt>Energy</dt><dd>${kwh(s.energyKwh)} <span class="sim">simulated</span></dd>
    <dt>Rate applied</dt><dd>${money(s.appliedRate)}/kWh (tariff #${s.tariff ? s.tariff.id : '-'}, frozen at start)</dd><dt>Service fee</dt><dd>${s.serviceFeePercent}%</dd>
    <dt>Total cost</dt><dd>${money(s.totalCost)}</dd><dt>Status</dt><dd>${badge(s.status)}</dd></dl>`);
}
async function startSessionModal(stationId) {
  const [vs, ss] = await Promise.all([api('/vehicles'), api('/stations?status=AVAILABLE')]);
  if (!ss.length) return toast('No available stations right now', 'error');
  const m = modal('Start charging session', `<label>Vehicle<select name="vehicleId" required>${vs.map(x => `<option value="${x.id}">${esc(x.registrationNumber)} · ${esc(x.model)} (${x.connectorType})</option>`).join('')}</select></label>
    <label>Station<select name="stationId" required></select></label>
    <p class="hint">Only available stations with a compatible connector are listed. Charging is simulated - no real hardware is contacted.</p>`,
    {submitText: 'Start session', onSubmit: async d => {
      const s = await api('/sessions/start', {method: 'POST', body: {vehicleId: +d.vehicleId, stationId: +d.stationId}});
      toast(`Session ${s.sessionRef} started at ${money(s.appliedRate)}/kWh`); go('sessions');
    }});
  const vsel = $('[name=vehicleId]', m.el), ssel = $('[name=stationId]', m.el);
  const fill = () => {
    const veh = vs.find(x => x.id == vsel.value), ok = ss.filter(s => !veh || s.connectorType === veh.connectorType);
    ssel.innerHTML = ok.length ? ok.map(s => `<option value="${s.id}">${esc(s.stationCode)} · ${esc(s.name)} (${s.connectorType}, ${s.maxCapacityKw} kW)</option>`).join('') : '<option value="">No compatible station available</option>';
    if (stationId && ok.some(s => s.id == stationId)) ssel.value = stationId;
  };
  vsel.onchange = fill; fill();
}

/* ---------------- Tariffs ---------------- */
async function pgTariffs(v) {
  const [cur, hist] = await Promise.all([api('/tariffs/current'), api('/tariffs/history')]);
  const t = cur.tariff, hr = h => String(h).padStart(2, '0') + ':00';
  v.innerHTML = `<div class="grid g2"><div class="card"><h3>Current tariff ${badge(cur.period)}</h3>
    <dl class="kv"><dt>Base rate</dt><dd>${money(t.ratePerKwh)}/kWh</dd><dt>Peak rate</dt><dd>${t.peakRate ? money(t.peakRate) + ' (' + hr(t.peakStartHour) + '–' + hr(t.peakEndHour) + ')' : 'Not set'}</dd>
    <dt>Off-peak rate</dt><dd>${t.offPeakRate ? money(t.offPeakRate) + ' (' + hr(t.offPeakStartHour) + '–' + hr(t.offPeakEndHour) + ')' : 'Not set'}</dd>
    <dt>Service fee</dt><dd>${t.serviceFeePercent}% of energy cost</dd><dt>Applies right now</dt><dd>${money(cur.effectiveRateNow)}/kWh</dd><dt>Effective since</dt><dd>${dt(t.createdAt)} by ${esc(t.createdBy)}</dd></dl>
    <p class="hint">Pricing policy: each session locks the rate and fee in force when it starts. Changing the tariff affects new sessions only; active and historical sessions keep their price.</p></div>
    <div class="card"><h3>Update tariff</h3>${isAdmin() ? `<form id="tf">
    <div class="form2"><label>Base rate (₹/kWh)<input name="ratePerKwh" type="number" step="0.01" min="0.01" required value="${t.ratePerKwh}"></label>
    <label>Service fee (%)<input name="serviceFeePercent" type="number" step="0.1" min="0" max="30" required value="${t.serviceFeePercent}"></label>
    <label>Peak rate (optional)<input name="peakRate" type="number" step="0.01" min="0.01" value="${t.peakRate ?? ''}"></label>
    <label>Off-peak rate (optional)<input name="offPeakRate" type="number" step="0.01" min="0.01" value="${t.offPeakRate ?? ''}"></label>
    <label>Peak from (hour 0-23)<input name="peakStartHour" type="number" min="0" max="23" value="${t.peakStartHour}"></label>
    <label>Peak until<input name="peakEndHour" type="number" min="0" max="23" value="${t.peakEndHour}"></label>
    <label>Off-peak from<input name="offPeakStartHour" type="number" min="0" max="23" value="${t.offPeakStartHour}"></label>
    <label>Off-peak until<input name="offPeakEndHour" type="number" min="0" max="23" value="${t.offPeakEndHour}"></label></div>
    <button class="btn primary" type="submit"><i data-lucide="save"></i>Publish new tariff</button></form>` : '<p class="hint">Only administrators can change the tariff.</p>'}</div></div>
    <div class="card flush mt"><div style="padding:18px 20px 0"><h3>Tariff history</h3></div><div id="tbl"></div></div>`;
  dataTable($('#tbl'), [{h: 'Revision', s: r => r.id, c: r => '#' + r.id}, {h: 'Base', c: r => money(r.ratePerKwh)}, {h: 'Peak', c: r => r.peakRate ? money(r.peakRate) : '—'},
    {h: 'Off-peak', c: r => r.offPeakRate ? money(r.offPeakRate) : '—'}, {h: 'Fee', c: r => r.serviceFeePercent + '%'}, {h: 'Set on', s: r => r.createdAt, c: r => dt(r.createdAt)},
    {h: 'By', c: r => esc(r.createdBy)}, {h: '', c: r => r.active ? badge('ACTIVE') : ''}], hist, {pageSize: 6});
  const f = $('#tf');
  if (f) f.onsubmit = async e => {
    e.preventDefault();
    const n = k => f[k].value === '' ? null : +f[k].value;
    try {
      await api('/tariffs/current', {method: 'PUT', body: {ratePerKwh: n('ratePerKwh'), peakRate: n('peakRate'), offPeakRate: n('offPeakRate'), peakStartHour: n('peakStartHour'), peakEndHour: n('peakEndHour'),
        offPeakStartHour: n('offPeakStartHour'), offPeakEndHour: n('offPeakEndHour'), serviceFeePercent: n('serviceFeePercent')}});
      toast('New tariff is live for all new sessions'); route();
    } catch (err) { toast(err.message, 'error'); }
  };
}

/* ---------------- Transactions ---------------- */
async function pgTransactions(v) {
  v.innerHTML = `<div class="toolbar"><select id="fs"><option value="">All payment statuses</option><option>PENDING</option><option>PAID</option><option>FAILED</option></select></div><div class="card flush" id="tbl"></div>`;
  const cols = [{h: 'Transaction', s: r => r.txnRef, c: r => `<span class="mono">${esc(r.txnRef)}</span><span class="sub">${esc(r.session.sessionRef)}</span>`},
    {h: 'Vehicle / Station', c: r => `${esc(r.session.vehicle.registrationNumber)}<span class="sub">${esc(r.session.station.stationCode)}</span>`},
    {h: 'Energy', s: r => r.energyKwh, c: r => kwh(r.energyKwh)}, {h: 'Rate', c: r => money(r.appliedRate)},
    {h: 'Service fee', c: r => money(r.serviceFee)}, {h: 'Amount', s: r => r.totalAmount, c: r => `<b>${money(r.totalAmount)}</b>`},
    {h: 'Date', s: r => r.createdAt, c: r => dt(r.createdAt)}, {h: 'Payment', c: r => badge(r.paymentStatus)},
    {h: 'Actions', c: r => `<div class="row-actions">${act('printer', 'Invoice', `invoice(${r.id})`)}
      ${r.paymentStatus !== 'PAID' ? act('credit-card', 'Pay now (simulated)', `payTx(${r.id}, false)`) : ''}
      ${r.paymentStatus === 'PENDING' ? act('x', 'Simulate failed payment', `payTx(${r.id}, true)`) : ''}</div>`}];
  const load = async () => dataTable($('#tbl'), cols, await api('/transactions' + ($('#fs').value ? '?status=' + $('#fs').value : '')), {empty: 'No transactions found'});
  $('#fs').onchange = () => load().catch(e => toast(e.message, 'error')); await load();
}
async function payTx(id, fail) {
  try {
    const t = await api(`/transactions/${id}/pay?simulateFailure=${fail}`, {method: 'POST'});
    toast(t.paymentStatus === 'PAID' ? 'Payment successful (simulated)' : 'Payment failed (simulated) - you can retry', t.paymentStatus === 'PAID' ? 'ok' : 'error'); route();
  } catch (e) { toast(e.message, 'error'); }
}
async function invoice(id) {
  const t = await api('/transactions/' + id), s = t.session;
  modal('Invoice', `<div class="inv"><div style="display:flex;justify-content:space-between"><div><h2>VoltTrack</h2><span class="sub">EV Charging Network · Hyderabad</span></div>
    <div style="text-align:right"><b class="mono">${esc(t.txnRef)}</b><span class="sub">${dt(t.createdAt)}</span>${badge(t.paymentStatus)}</div></div><hr style="border:0;border-top:1px solid #e2e8f0;margin:16px 0">
    <dl class="kv"><dt>Vehicle</dt><dd>${esc(s.vehicle.registrationNumber)} · ${esc(s.vehicle.model)}</dd><dt>Owner</dt><dd>${esc(s.vehicle.ownerName)}</dd>
    <dt>Station</dt><dd>${esc(s.station.stationCode)} · ${esc(s.station.name)}</dd><dt>Session</dt><dd>${esc(s.sessionRef)}</dd><dt>Period</dt><dd>${dt(s.startTime)} → ${dt(s.endTime)}</dd></dl>
    <table><thead><tr><th>Description</th><th style="text-align:right">Amount</th></tr></thead><tbody>
    <tr><td>Energy ${t.energyKwh.toFixed(2)} kWh × ${money(t.appliedRate)}</td><td style="text-align:right">${money(t.energyCost)}</td></tr>
    <tr><td>Service fee (${t.serviceFeePercent}%)</td><td style="text-align:right">${money(t.serviceFee)}</td></tr>
    <tr><td><b>Total</b></td><td style="text-align:right"><b>${money(t.totalAmount)}</b></td></tr></tbody></table>
    <p class="hint">Energy values are simulated for demonstration; no real hardware telemetry. ${t.paidAt ? 'Paid on ' + dt(t.paidAt) + '.' : ''}</p></div>
    <button type="button" class="btn blue no-print" onclick="window.print()"><i data-lucide="printer"></i>Print invoice</button>`, {wide: true});
}

/* ---------------- Reports ---------------- */
async function pgReports(v) {
  const stns = await api('/stations'), today = new Date().toISOString().slice(0, 10), from = new Date(Date.now() - 29 * 864e5).toISOString().slice(0, 10);
  v.innerHTML = `<div class="toolbar"><label style="margin:0">From<input type="date" id="rf" value="${from}"></label><label style="margin:0">To<input type="date" id="rt" value="${today}"></label>
    <label style="margin:0">Station<select id="rs"><option value="">All stations</option>${stns.map(s => `<option value="${s.id}">${esc(s.stationCode)} · ${esc(s.name)}</option>`).join('')}</select></label>
    <label style="margin:0">Energy view<select id="rg"><option value="daily">Daily</option><option value="weekly">Weekly</option><option value="monthly">Monthly</option></select></label>
    <button class="btn primary" id="rgo"><i data-lucide="refresh-cw"></i>Apply</button><button class="btn ghost" id="rex"><i data-lucide="download"></i>Export CSV</button></div>
    <div id="rbody"></div>`;
  const qs = () => { const p = new URLSearchParams({from: $('#rf').value, to: $('#rt').value}); if ($('#rs').value) p.set('stationId', $('#rs').value); return '?' + p; };
  const load = async () => {
    const [rev, en, ut] = await Promise.all([api('/reports/revenue' + qs()), api('/reports/energy' + qs()), api('/reports/utilization' + qs())]);
    const days = rev.daily.length, g = $('#rg').value;
    $('#rbody').innerHTML = `<div class="grid g4"><div class="card metric"><div class="ic green"><i data-lucide="indian-rupee"></i></div><div><div class="v">${money(rev.totalRevenue)}</div><div class="l">Total revenue (paid)</div></div></div>
      <div class="card metric"><div class="ic amber"><i data-lucide="zap"></i></div><div><div class="v">${kwh(en.totalEnergyKwh)}</div><div class="l">Energy consumed</div></div></div>
      <div class="card metric"><div class="ic blue"><i data-lucide="check-circle"></i></div><div><div class="v">${rev.completedSessions}</div><div class="l">Completed sessions</div></div></div>
      <div class="card metric"><div class="ic slate"><i data-lucide="calculator"></i></div><div><div class="v">${money(rev.averageCost)}</div><div class="l">Average charging cost</div></div></div></div>
      <div class="grid g2 mt"><div class="card"><h3>Revenue trend (${days} days)</h3><div class="chart-box"><canvas id="r1"></canvas></div></div>
      <div class="card"><h3>Energy consumption (${g})</h3><div class="chart-box"><canvas id="r2"></canvas></div></div>
      <div class="card"><h3>Revenue by station</h3><div class="chart-box"><canvas id="r3"></canvas></div></div>
      <div class="card"><h3>Charging trend: sessions per station</h3><div class="chart-box"><canvas id="r4"></canvas></div></div></div>
      <div class="card flush mt"><div style="padding:18px 20px 0"><h3>Station utilization &amp; most used stations</h3></div><div id="rtb"></div></div>`;
    mkChart('r1', {type: 'line', data: {labels: rev.daily.map(x => x.label.slice(5)), datasets: [{data: rev.daily.map(x => x.value), borderColor: BLUE, backgroundColor: 'rgba(37,99,235,.12)', fill: true, tension: .3}]}, options: {plugins: {legend: {display: false}}}});
    mkChart('r2', {type: 'bar', data: {labels: en[g].map(x => x.label), datasets: [{data: en[g].map(x => x.value), backgroundColor: GREEN, borderRadius: 5}]}, options: {plugins: {legend: {display: false}}}});
    mkChart('r3', {type: 'bar', data: {labels: rev.byStation.map(x => x.label), datasets: [{data: rev.byStation.map(x => x.value), backgroundColor: BLUE, borderRadius: 5}]}, options: {plugins: {legend: {display: false}}}});
    mkChart('r4', {type: 'bar', data: {labels: ut.map(x => x.code), datasets: [{data: ut.map(x => x.sessions), backgroundColor: '#f59e0b', borderRadius: 5}]}, options: {plugins: {legend: {display: false}}}});
    dataTable($('#rtb'), [{h: 'Station', s: r => r.code, c: r => `<b>${esc(r.station)}</b><span class="sub mono">${esc(r.code)}</span>`}, {h: 'Sessions (period)', s: r => r.sessions, c: r => r.sessions},
      {h: 'Lifetime sessions', s: r => r.lifetimeSessions, c: r => r.lifetimeSessions}, {h: 'Energy', s: r => r.energyKwh, c: r => kwh(r.energyKwh)},
      {h: 'Busy time', s: r => r.busyMinutes, c: r => Math.floor(r.busyMinutes / 60) + 'h ' + (r.busyMinutes % 60) + 'm'},
      {h: 'Utilization', s: r => r.utilizationPercent, c: r => `<div class="bar" style="width:120px;display:inline-block"><i style="width:${Math.min(100, r.utilizationPercent * 3)}%"></i></div> ${r.utilizationPercent}%`}], ut, {pageSize: 10});
    icons();
  };
  $('#rgo').onclick = () => load().catch(e => toast(e.message, 'error')); $('#rg').onchange = $('#rgo').onclick;
  $('#rex').onclick = async () => {
    const r = await fetch('/api/reports/export' + qs(), {credentials: 'same-origin'});
    if (!r.ok) return toast('Export failed', 'error');
    const a = document.createElement('a'); a.href = URL.createObjectURL(await r.blob()); a.download = 'volttrack-sessions.csv'; a.click(); toast('CSV exported');
  };
  await load();
}

/* ---------------- Settings ---------------- */
async function pgSettings(v) {
  const st = await api('/network');
  v.innerHTML = `<div class="grid g2"><div class="card"><h3>Your account</h3><dl class="kv"><dt>Name</dt><dd>${esc(ME.fullName)}</dd><dt>Username</dt><dd>${esc(ME.username)}</dd><dt>Role</dt><dd>${esc(ME.role)}</dd></dl>
    <p class="hint">Operators can monitor stations, run sessions, register vehicles and handle payments. Administrators can additionally manage stations, tariffs and reports.</p></div>
    <div class="card"><h3>About this demo</h3><p>All charging activity is <b>simulated</b>. Energy is added manually by an operator; there is no connection to real EV chargers, meters or payment gateways.</p>
    <p class="hint">MySQL is the source of truth. Shared counters are held in static Java members and rebuilt from the database at startup.</p></div></div>
    <div class="card mt"><h3>Shared network state (static members)</h3>
    <div class="grid g4"><div><div class="l sub">Active sessions</div><b style="font-size:22px">${st.totalActiveSessions}</b></div><div><div class="l sub">Sessions generated</div><b style="font-size:22px">${st.totalSessionsGenerated}</b></div>
    <div><div class="l sub">Energy consumed</div><b style="font-size:22px">${kwh(st.totalEnergyConsumedKwh)}</b></div><div><div class="l sub">Electricity rate</div><b style="font-size:22px">${money(st.currentElectricityRate)}</b></div></div>
    <pre class="state mt">${esc(JSON.stringify({stationOccupancy: st.stationOccupancy, stationSessionCounters: st.stationSessionCounters, currentTariff: st.currentTariff}, null, 2))}</pre>
    ${isAdmin() ? '<button class="btn ghost" id="rec"><i data-lucide="refresh-cw"></i>Reconcile with database</button>' : ''}</div>`;
  const b = $('#rec'); if (b) b.onclick = async () => { await api('/network/reconcile', {method: 'POST'}); toast('Static counters rebuilt from MySQL'); route(); };
}

boot().catch(e => { if (e.message !== 'Session expired') document.body.innerHTML = '<p style="padding:40px">Failed to load: ' + esc(e.message) + '</p>'; });
