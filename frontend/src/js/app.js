/**
 * Main application controller, RBAC permissions, and safe DOM view renderers.
 */
window.appState = {
  currentUser: null,
  vehicles: [],
  customers: [],
  rentals: []
};

async function loadStateFromServer() {
  const data = await apiRequest('/api/state');
  window.appState.vehicles = data.vehicles || [];
  window.appState.customers = data.customers || [];
  window.appState.rentals = data.rentals || [];
  refreshAllViews();
}

function applyRolePermissions(role) {
  const isAdmin = role === 'ADMIN';
  const canManageOps = role === 'ADMIN' || role === 'EMPLOYEE';
  ['btnQuickNewVehicle', 'btnFleetNewVehicle'].forEach(id => {
    document.getElementById(id)?.classList.toggle('hidden', !isAdmin);
  });
  ['btnQuickNewCustomer', 'btnCustomersNewCustomer', 'btnQuickNewRental', 'btnRentalsNewRental'].forEach(id => {
    document.getElementById(id)?.classList.toggle('hidden', !canManageOps);
  });
}

async function enterApp(user) {
  window.appState.currentUser = user;
  document.getElementById('loginError').classList.add('hidden');
  document.getElementById('loginView').classList.add('hidden');
  document.getElementById('appShell').classList.remove('hidden');

  const roleLabels = { ADMIN: 'Administrador', EMPLOYEE: 'Asesor', CASHIER: 'Cajera' };
  document.getElementById('userNameBadge').textContent = user.name;
  document.getElementById('userRoleBadge').textContent = roleLabels[user.role] || user.role;
  document.getElementById('userAvatar').textContent = user.name.split(' ').map(n => n[0]).join('').substring(0, 2);
  applyRolePermissions(user.role);

  const validTabs = ['dashboard', 'fleet', 'customers', 'rentals', 'invoices'];
  const hashTab = window.location.hash ? window.location.hash.replace('#', '') : '';
  const savedTab = sessionStorage.getItem('nrc_active_tab');
  const initialTab = validTabs.includes(hashTab) ? hashTab : (validTabs.includes(savedTab) ? savedTab : 'dashboard');
  switchTab(initialTab, false);
  window.history.replaceState({ tab: initialTab }, '', '#' + initialTab);

  await loadStateFromServer();
}

async function handleLogin(e) {
  e.preventDefault();
  const u = document.getElementById('loginUsername').value.trim();
  const p = document.getElementById('loginPassword').value.trim();
  const errEl = document.getElementById('loginError');

  try {
    const res = await apiRequest('/api/login', 'POST', { username: u, password: p });
    await enterApp(res.user);
  } catch (err) {
    errEl.textContent = err.message || 'Credenciales incorrectas. Verifique usuario y contraseña e intente de nuevo.';
    errEl.classList.remove('hidden');
  }
}

async function restoreSession() {
  try {
    const res = await apiRequest('/api/me');
    if (res.ok && res.user) {
      await enterApp(res.user);
      return;
    }
  } catch (_) {}
  document.getElementById('loginView').classList.remove('hidden');
}

function toggleLoginPassword() {
  const input = document.getElementById('loginPassword');
  const icon = document.getElementById('togglePasswordIcon');
  const btn = document.getElementById('togglePasswordBtn');
  const show = input.type === 'password';
  input.type = show ? 'text' : 'password';
  icon.textContent = show ? 'visibility_off' : 'visibility';
  btn.setAttribute('aria-label', show ? 'Ocultar contraseña' : 'Mostrar contraseña');
  btn.setAttribute('aria-pressed', String(show));
}

async function handleLogout() {
  try {
    await apiRequest('/api/logout', 'POST');
  } catch (_) {}
  window.appState.currentUser = null;
  sessionStorage.removeItem('nrc_active_tab');
  document.getElementById('appShell').classList.add('hidden');
  document.getElementById('loginView').classList.remove('hidden');
  document.getElementById('loginUsername').value = '';
  const pwd = document.getElementById('loginPassword');
  pwd.value = '';
  pwd.type = 'password';
  document.getElementById('togglePasswordIcon').textContent = 'visibility';
  const toggleBtn = document.getElementById('togglePasswordBtn');
  toggleBtn.setAttribute('aria-label', 'Mostrar contraseña');
  toggleBtn.setAttribute('aria-pressed', 'false');
}

function switchTab(tabId, pushHistory = true) {
  const tabs = ['dashboard', 'fleet', 'customers', 'rentals', 'invoices'];
  if (!tabs.includes(tabId)) return;
  sessionStorage.setItem('nrc_active_tab', tabId);
  if (pushHistory && window.location.hash !== '#' + tabId) {
    window.history.pushState({ tab: tabId }, '', '#' + tabId);
  }
  tabs.forEach(t => {
    const sec = document.getElementById('tab-' + t);
    const btn = document.getElementById('nav-' + t);
    if (t === tabId) {
      sec.classList.remove('hidden');
      btn.classList.add('bg-surface-container', 'text-primary', 'font-semibold', 'dark:bg-slate-800', 'dark:text-blue-400');
      btn.classList.remove('text-on-surface-variant', 'font-medium', 'dark:text-slate-300');
    } else {
      sec.classList.add('hidden');
      btn.classList.remove('bg-surface-container', 'text-primary', 'font-semibold', 'dark:bg-slate-800', 'dark:text-blue-400');
      btn.classList.add('text-on-surface-variant', 'font-medium', 'dark:text-slate-300');
    }
  });

  const titles = {
    dashboard: 'Panel de control operativo',
    fleet: 'Gestión de flota vehicular',
    customers: 'Base de clientes y arrendatarios',
    rentals: 'Contratos y operaciones de alquiler',
    invoices: 'Módulo de facturación y liquidación'
  };
  document.getElementById('headerTitle').textContent = titles[tabId];
  toggleSidebar(false);
}

function toggleSidebar(show) {
  const s = document.getElementById('sidebar');
  const b = document.getElementById('sidebarBackdrop');
  s.classList.toggle('-translate-x-full', !show);
  b.classList.toggle('hidden', !show);
}

function closeModal(modalId) {
  document.getElementById(modalId).classList.add('hidden');
}

function refreshAllViews() {
  renderDashboard();
  renderFleet();
  renderCustomers();
  renderRentals();
  renderInvoices();
}

function buildRentalStatusBadge(r, today) {
  if (r.returned) return statusBadgeNode('Finalizado', 'success');
  if (r.dueDate < today) return statusBadgeNode('En mora', 'error');
  return statusBadgeNode('En curso', 'info');
}

function renderDashboard() {
  const { vehicles, customers, rentals } = window.appState;
  const totalV = vehicles.length;
  const availV = vehicles.filter(v => v.status === 'AVAILABLE').length;
  const activeR = rentals.filter(r => !r.returned).length;

  const today = new Date().toISOString().split('T')[0];
  const tomorrow = getRelativeDate(1);
  const overdueR = rentals.filter(r => !r.returned && r.dueDate < today).length;
  const due24h = rentals.filter(r => !r.returned && (r.dueDate === today || r.dueDate === tomorrow)).length;

  document.getElementById('kpiTotalVehicles').textContent = totalV;
  document.getElementById('kpiAvailableVehicles').textContent = availV;
  document.getElementById('kpiActiveRentals').textContent = activeR;
  document.getElementById('kpiOverdueRentals').textContent = overdueR;

  const card24h = document.getElementById('remindersCard24h');
  if (due24h > 0) {
    card24h.classList.remove('hidden');
    document.getElementById('reminders24hText').textContent = `Hay ${due24h} contrato(s) con devolución programada en las próximas 24 horas.`;
  } else {
    card24h.classList.add('hidden');
  }

  const banner = document.getElementById('moraAlertBanner');
  if (overdueR > 0) {
    banner.classList.remove('hidden');
    document.getElementById('moraAlertText').textContent = `Hay ${overdueR} vehículo(s) con retraso en la entrega pactada. Aplica cobro de mora ($50.000 COP/día).`;
  } else {
    banner.classList.add('hidden');
  }

  const tbody = document.getElementById('dashboardRentalsTable');
  const mcards = document.getElementById('dashboardRentalsMobileCards');
  clearNode(tbody);
  clearNode(mcards);

  [...rentals].reverse().slice(0, 4).forEach(r => {
    const v = vehicles.find(x => x.plate === r.plate) || { brand: 'Auto', model: r.plate };
    const c = customers.find(x => x.id === r.customerId) || { name: 'Cliente' };

    const tr = el(
      'tr',
      { className: 'hover:bg-surface-container-low/40 dark:hover:bg-slate-800/40 transition-colors' },
      el('td', { className: 'p-3 font-mono font-bold text-primary dark:text-blue-400', text: `#${r.id}` }),
      el(
        'td',
        { className: 'p-3 max-w-[240px] truncate' },
        el('span', { className: 'font-bold', text: `${v.brand} ${v.model} ` }),
        el('span', { className: 'text-on-surface-variant dark:text-slate-400 font-mono', text: `(${r.plate})` })
      ),
      el('td', { className: 'p-3 max-w-[200px] truncate', text: c.name }),
      el('td', { className: 'p-3', text: r.dueDate }),
      el('td', { className: 'p-3' }, buildRentalStatusBadge(r, today)),
      el(
        'td',
        { className: 'p-3 text-right' },
        el('button', {
          type: 'button',
          className: 'px-2.5 py-1 rounded bg-surface-container dark:bg-slate-800 hover:bg-surface-container-high dark:hover:bg-slate-700 text-primary dark:text-blue-400 font-semibold text-[11px]',
          text: 'Ver factura',
          onClick: () => viewInvoice(r.id)
        })
      )
    );
    tbody.appendChild(tr);

    const card = el(
      'div',
      { className: 'p-3.5 rounded-xl border border-outline-variant/40 dark:border-slate-800 bg-surface dark:bg-slate-900 shadow-xs space-y-2' },
      el(
        'div',
        { className: 'flex items-center justify-between' },
        el('span', { className: 'font-mono font-bold text-primary dark:text-blue-400 text-xs', text: `Contrato #${r.id}` }),
        buildRentalStatusBadge(r, today)
      ),
      el(
        'div',
        { className: 'text-xs' },
        el('span', { className: 'font-bold block truncate', text: `${v.brand} ${v.model} (${r.plate})` }),
        el('span', { className: 'text-on-surface-variant dark:text-slate-400 block truncate', text: `Cliente: ${c.name}` }),
        el('span', { className: 'text-on-surface-variant dark:text-slate-400 block', text: `Entrega: ${r.dueDate}` })
      ),
      el(
        'div',
        { className: 'pt-2 border-t border-outline-variant/30 dark:border-slate-800 flex justify-end' },
        el('button', {
          type: 'button',
          className: 'px-3 py-1.5 rounded-lg bg-surface-container dark:bg-slate-800 text-primary dark:text-blue-400 font-semibold text-xs',
          text: 'Ver factura',
          onClick: () => viewInvoice(r.id)
        })
      )
    );
    mcards.appendChild(card);
  });
}

function buildVehicleStatusBadge(status) {
  if (status === 'AVAILABLE') return statusBadgeNode('Disponible', 'success');
  if (status === 'RENTED') return statusBadgeNode('Alquilado', 'muted');
  return statusBadgeNode('Inactivo (Baja)', 'error');
}

function buildFleetActionNode(v, isAdmin) {
  if (!isAdmin) {
    return el('span', { className: 'text-[11px] text-on-surface-variant dark:text-slate-400', text: 'Solo lectura' });
  }
  if (v.status === 'AVAILABLE') {
    return el('button', {
      type: 'button',
      className: 'px-2 py-1 rounded text-[11px] font-semibold text-error dark:text-red-400 hover:bg-error-container dark:hover:bg-red-950 transition-colors',
      title: 'Dar de baja este auto',
      text: 'Dar de baja',
      onClick: () => promptDeactivate(v.plate)
    });
  }
  if (v.status === 'INACTIVE') {
    return el('button', {
      type: 'button',
      className: 'px-2 py-1 rounded text-[11px] font-semibold text-success dark:text-emerald-400 hover:bg-success-container dark:hover:bg-emerald-950 transition-colors',
      text: 'Reactivar',
      onClick: () => reactivateVehicle(v.plate)
    });
  }
  return el('span', { className: 'text-[11px] text-on-surface-variant dark:text-slate-400 italic', text: 'En contrato' });
}

function renderFleet() {
  const { vehicles, currentUser } = window.appState;
  const q = (document.getElementById('fleetSearchInput').value || '').toLowerCase().trim();
  const statusF = document.getElementById('fleetStatusFilter').value;
  const tbody = document.getElementById('fleetTableBody');
  const mcards = document.getElementById('fleetMobileCards');
  clearNode(tbody);
  clearNode(mcards);

  const filtered = vehicles.filter(v => {
    const matchQ = v.plate.toLowerCase().includes(q) || v.brand.toLowerCase().includes(q) || v.model.toLowerCase().includes(q) || v.type.toLowerCase().includes(q);
    const matchS = (statusF === 'ALL') || (v.status === statusF);
    return matchQ && matchS;
  });

  if (filtered.length === 0) {
    tbody.appendChild(
      el('tr', null, el('td', { colspan: '6', className: 'p-6 text-center text-on-surface-variant dark:text-slate-400', text: 'No se encontraron vehículos registrados con esos criterios.' }))
    );
    mcards.appendChild(
      el('div', { className: 'p-6 text-center text-on-surface-variant dark:text-slate-400 text-xs', text: 'No se encontraron vehículos.' })
    );
    return;
  }

  const isAdmin = Boolean(currentUser && currentUser.role === 'ADMIN');
  filtered.forEach(v => {
    const tr = el(
      'tr',
      { className: 'hover:bg-surface-container-low/40 dark:hover:bg-slate-800/40 transition-colors' },
      el('td', { className: 'p-3 font-mono font-bold text-on-surface dark:text-white', text: v.plate }),
      el(
        'td',
        { className: 'p-3 max-w-[220px] truncate' },
        el('span', { className: 'font-bold', text: `${v.brand} ` }),
        v.model
      ),
      el('td', { className: 'p-3', text: v.type }),
      el('td', { className: 'p-3 font-semibold text-on-surface dark:text-slate-200', text: formatCOP(v.rate) }),
      el('td', { className: 'p-3' }, buildVehicleStatusBadge(v.status)),
      el('td', { className: 'p-3 text-right' }, buildFleetActionNode(v, isAdmin))
    );
    tbody.appendChild(tr);

    const card = el(
      'div',
      { className: 'p-3.5 rounded-xl border border-outline-variant/40 dark:border-slate-800 bg-surface dark:bg-slate-900 shadow-xs space-y-2' },
      el(
        'div',
        { className: 'flex items-center justify-between' },
        el('span', { className: 'font-mono font-bold text-sm text-on-surface dark:text-white', text: v.plate }),
        buildVehicleStatusBadge(v.status)
      ),
      el(
        'div',
        { className: 'text-xs' },
        el('span', { className: 'font-bold block truncate', text: `${v.brand} ${v.model}` }),
        el('span', { className: 'text-on-surface-variant dark:text-slate-400 block tabular-nums', text: `${v.type}, tarifa ${formatCOP(v.rate)}/día` })
      ),
      el(
        'div',
        { className: 'pt-2 border-t border-outline-variant/30 dark:border-slate-800 flex justify-end' },
        buildFleetActionNode(v, isAdmin)
      )
    );
    mcards.appendChild(card);
  });
}

function openNewVehicleModal() {
  document.getElementById('modalNewVehicle').classList.remove('hidden');
}

async function handleSaveVehicle(e) {
  e.preventDefault();
  const btn = document.getElementById('btnSubmitVehicle');
  btn.disabled = true;
  btn.textContent = 'Guardando...';

  const plate = document.getElementById('vPlate').value.trim().toUpperCase();
  const payload = {
    plate,
    brand: document.getElementById('vBrand').value.trim(),
    model: document.getElementById('vModel').value.trim(),
    type: document.getElementById('vType').value,
    rate: Number(document.getElementById('vRate').value),
    surcharge: Number(document.getElementById('vSurcharge').value) || 0
  };

  try {
    await apiRequest('/api/vehicles', 'POST', payload);
    closeModal('modalNewVehicle');
    document.getElementById('formNewVehicle').reset();
    await loadStateFromServer();
    showToast('Vehículo ' + plate + ' guardado en la base de datos.', 'success');
  } catch (err) {
    showToast(err.message, 'error');
  } finally {
    btn.disabled = false;
    btn.textContent = 'Guardar vehículo';
  }
}

function promptDeactivate(plate) {
  const v = window.appState.vehicles.find(x => x.plate === plate);
  if (!v) return;
  document.getElementById('deactivatePlate').value = plate;
  document.getElementById('deactivateText').textContent = `El vehículo ${v.brand} ${v.model} (${plate}) pasará a estado INACTIVO y no podrá ser asignado a nuevos contratos.`;
  document.getElementById('modalDeactivate').classList.remove('hidden');
}

async function confirmDeactivate() {
  const plate = document.getElementById('deactivatePlate').value;
  try {
    await apiRequest('/api/vehicles/status', 'POST', { plate, status: 'INACTIVE' });
    closeModal('modalDeactivate');
    await loadStateFromServer();
    showToast('Vehículo ' + plate + ' dado de baja.', 'success');
  } catch (err) {
    showToast(err.message, 'error');
  }
}

async function reactivateVehicle(plate) {
  try {
    await apiRequest('/api/vehicles/status', 'POST', { plate, status: 'AVAILABLE' });
    await loadStateFromServer();
    showToast('Vehículo ' + plate + ' reactivado.', 'success');
  } catch (err) {
    showToast(err.message, 'error');
  }
}

function renderCustomers() {
  const { customers, rentals } = window.appState;
  const q = (document.getElementById('customerSearchInput').value || '').toLowerCase().trim();
  const tbody = document.getElementById('customersTableBody');
  const mcards = document.getElementById('customersMobileCards');
  clearNode(tbody);
  clearNode(mcards);

  const filtered = customers.filter(c => c.name.toLowerCase().includes(q) || c.id.toLowerCase().includes(q) || (c.country && c.country.toLowerCase().includes(q)));

  if (filtered.length === 0) {
    tbody.appendChild(
      el('tr', null, el('td', { colspan: '6', className: 'p-6 text-center text-on-surface-variant dark:text-slate-400', text: 'No se encontraron clientes registrados con esos criterios.' }))
    );
    mcards.appendChild(
      el('div', { className: 'p-6 text-center text-on-surface-variant dark:text-slate-400 text-xs', text: 'No se encontraron clientes.' })
    );
    return;
  }

  filtered.forEach(c => {
    const rentalCount = rentals.filter(r => r.customerId === c.id).length;
    const docTag = `[${c.docType || 'CC'}]`;

    const tr = el(
      'tr',
      { className: 'hover:bg-surface-container-low/40 dark:hover:bg-slate-800/40 transition-colors' },
      el(
        'td',
        { className: 'p-3 font-mono font-bold text-on-surface dark:text-white' },
        el('span', { className: 'text-[10px] text-primary dark:text-blue-400 font-semibold', text: `${docTag} ` }),
        c.id
      ),
      el('td', { className: 'p-3 font-semibold max-w-[220px] truncate', text: c.name }),
      el('td', { className: 'p-3 text-on-surface-variant dark:text-slate-300 max-w-[140px] truncate', text: c.country || 'Colombia' }),
      el('td', { className: 'p-3', text: c.phone }),
      el(
        'td',
        { className: 'p-3.5 text-xs text-on-surface dark:text-slate-200 tabular-nums' },
        `${c.license || 'N/A'} `,
        el('span', { className: 'text-[11px] text-on-surface-variant dark:text-slate-400 block', text: `Vence: ${c.licenseExpiry || 'Vigente'}` })
      ),
      el(
        'td',
        { className: 'p-3' },
        el('span', { className: 'px-2 py-0.5 rounded text-[10px] font-bold bg-surface-container dark:bg-slate-800 text-primary dark:text-blue-300', text: `${rentalCount} alquiler(es)` })
      )
    );
    tbody.appendChild(tr);

    const card = el(
      'div',
      { className: 'p-3.5 rounded-xl border border-outline-variant/40 dark:border-slate-800 bg-surface dark:bg-slate-900 shadow-xs space-y-1.5 text-xs' },
      el(
        'div',
        { className: 'flex items-center justify-between gap-2' },
        el('span', { className: 'font-bold text-on-surface dark:text-white truncate', text: c.name }),
        el('span', { className: 'px-2 py-0.5 rounded text-[10px] font-bold bg-surface-container dark:bg-slate-800 text-primary dark:text-blue-400 shrink-0', text: `${rentalCount} contratos` })
      ),
      el(
        'div',
        { className: 'text-on-surface-variant dark:text-slate-400 space-y-0.5 tabular-nums' },
        el(
          'div',
          null,
          el('span', { className: 'font-semibold text-primary dark:text-blue-400', text: `${docTag} ` }),
          `${c.id}, ${c.country || 'Colombia'}`
        ),
        el('div', { text: `Tel: ${c.phone}` }),
        el('div', { text: `Licencia: ${c.license || 'N/A'} (Vence: ${c.licenseExpiry || 'Vigente'})` }),
        el('div', { className: 'truncate', text: `Dir: ${c.address || ''}` })
      )
    );
    mcards.appendChild(card);
  });
}

function openNewCustomerModal() {
  document.getElementById('cLicenseExpiry').min = new Date().toISOString().split('T')[0];
  document.getElementById('modalNewCustomer').classList.remove('hidden');
}

function updateDocValidation() {
  const type = document.getElementById('cDocType').value;
  const input = document.getElementById('cDocument');
  if (type === 'CC') {
    input.pattern = '^[0-9]{6,10}$';
    input.title = 'Para Cédula de Ciudadanía ingrese entre 6 y 10 dígitos numéricos.';
    input.placeholder = 'ej. 1075634521';
  } else {
    input.removeAttribute('pattern');
    input.removeAttribute('title');
    input.placeholder = 'Número de pasaporte / CE / DNI';
  }
}

async function handleSaveCustomer(e) {
  e.preventDefault();
  const btn = document.getElementById('btnSubmitCustomer');
  btn.disabled = true;
  btn.textContent = 'Guardando...';

  const today = new Date().toISOString().split('T')[0];
  const licenseExp = document.getElementById('cLicenseExpiry').value;
  if (licenseExp < today) {
    showToast('La licencia de conducción ingresada ya está vencida. Ingrese una fecha vigente.', 'error');
    btn.disabled = false;
    btn.textContent = 'Guardar cliente';
    return;
  }

  const phonePrefix = document.getElementById('cPhonePrefix').value;
  const rawPhone = document.getElementById('cPhone').value.trim();
  if (!/^[0-9]{7,12}$/.test(rawPhone) || /^(\d)\1+$/.test(rawPhone) || '0123456789012345'.includes(rawPhone) || '9876543210987654'.includes(rawPhone)) {
    showToast('Ingrese un número de teléfono real (7 a 12 dígitos, sin secuencias repetidas).', 'error');
    btn.disabled = false;
    btn.textContent = 'Guardar cliente';
    return;
  }
  const payload = {
    docType: document.getElementById('cDocType').value,
    id: document.getElementById('cDocument').value.trim(),
    name: document.getElementById('cName').value.trim(),
    country: document.getElementById('cCountry').value.trim(),
    phone: `${phonePrefix} ${rawPhone}`,
    license: document.getElementById('cLicense').value.trim(),
    licenseExpiry: licenseExp,
    address: document.getElementById('cAddress').value.trim()
  };

  try {
    await apiRequest('/api/customers', 'POST', payload);
    closeModal('modalNewCustomer');
    document.getElementById('formNewCustomer').reset();
    await loadStateFromServer();
    showToast('Cliente guardado en la base de datos.', 'success');
  } catch (err) {
    showToast(err.message, 'error');
  } finally {
    btn.disabled = false;
    btn.textContent = 'Guardar cliente';
  }
}

function buildRentalActionNode(r, canExtend) {
  if (r.returned) {
    return el('button', {
      type: 'button',
      className: 'px-2.5 py-1 rounded bg-surface-container dark:bg-slate-800 hover:bg-surface-container-high dark:hover:bg-slate-700 text-primary dark:text-blue-400 font-semibold text-xs',
      text: 'Ver factura',
      onClick: () => viewInvoice(r.id)
    });
  }
  const group = el(
    'div',
    { className: 'flex justify-end gap-1.5' },
    el('button', {
      type: 'button',
      className: 'px-2 py-1 rounded bg-primary text-white font-semibold text-[11px] hover:bg-primary-container',
      text: 'Recibir / Retorno',
      onClick: () => promptReturn(r.id)
    })
  );
  if (canExtend) {
    group.appendChild(
      el('button', {
        type: 'button',
        className: 'px-2 py-1 rounded border border-outline-variant dark:border-slate-700 hover:bg-surface-container dark:hover:bg-slate-800 font-semibold text-[11px]',
        title: 'Extender plazo de entrega',
        text: '+ Días',
        onClick: () => extendRentalDays(r.id)
      })
    );
  }
  return group;
}

function renderRentals() {
  const { vehicles, customers, rentals, currentUser } = window.appState;
  const tbody = document.getElementById('rentalsTableBody');
  const mcards = document.getElementById('rentalsMobileCards');
  clearNode(tbody);
  clearNode(mcards);
  const today = new Date().toISOString().split('T')[0];
  const canExtend = Boolean(currentUser && (currentUser.role === 'ADMIN' || currentUser.role === 'EMPLOYEE'));

  rentals.forEach(r => {
    const v = vehicles.find(x => x.plate === r.plate) || { brand: 'Auto', model: r.plate };
    const c = customers.find(x => x.id === r.customerId) || { name: 'Cliente' };
    const statusBadge = r.returned
      ? statusBadgeNode('Finalizado', 'success')
      : (r.dueDate < today ? statusBadgeNode('En mora (+retraso)', 'error') : statusBadgeNode('Activo', 'info'));

    const tr = el(
      'tr',
      { className: 'hover:bg-surface-container-low/40 dark:hover:bg-slate-800/40 transition-colors' },
      el('td', { className: 'p-3 font-mono font-bold text-primary dark:text-blue-400', text: `#${r.id}` }),
      el(
        'td',
        { className: 'p-3 max-w-[220px] truncate' },
        el('span', { className: 'font-bold', text: `${v.brand} ${v.model} ` }),
        el('span', { className: 'font-mono text-on-surface-variant dark:text-slate-400', text: `(${r.plate})` })
      ),
      el('td', { className: 'p-3 max-w-[190px] truncate', text: c.name }),
      el('td', { className: 'p-3', text: r.startDate }),
      el('td', { className: 'p-3 font-semibold', text: r.dueDate }),
      el('td', { className: 'p-3' }, statusBadge),
      el('td', { className: 'p-3 text-right' }, buildRentalActionNode(r, canExtend))
    );
    tbody.appendChild(tr);

    const card = el(
      'div',
      { className: 'p-3.5 rounded-xl border border-outline-variant/40 dark:border-slate-800 bg-surface dark:bg-slate-900 shadow-xs space-y-2 text-xs' },
      el(
        'div',
        { className: 'flex items-center justify-between' },
        el('span', { className: 'font-mono font-bold text-primary dark:text-blue-400', text: `Contrato #${r.id}` }),
        r.returned
          ? statusBadgeNode('Finalizado', 'success')
          : (r.dueDate < today ? statusBadgeNode('En mora (+retraso)', 'error') : statusBadgeNode('Activo', 'info'))
      ),
      el(
        'div',
        null,
        el('span', { className: 'font-bold block text-sm truncate', text: `${v.brand} ${v.model} (${r.plate})` }),
        el('span', { className: 'text-on-surface-variant dark:text-slate-400 block truncate', text: `Cliente: ${c.name}` }),
        el('span', { className: 'text-on-surface-variant dark:text-slate-400 block', text: `Plazo: ${r.startDate} al ${r.dueDate}` })
      ),
      el(
        'div',
        { className: 'pt-2 border-t border-outline-variant/30 dark:border-slate-800 flex justify-end' },
        buildRentalActionNode(r, canExtend)
      )
    );
    mcards.appendChild(card);
  });
}

function openNewRentalModal() {
  const { vehicles, customers } = window.appState;
  const vSelect = document.getElementById('rVehicleSelect');
  clearNode(vSelect);
  const avail = vehicles.filter(v => v.status === 'AVAILABLE');

  if (avail.length === 0) {
    showToast('No hay vehículos disponibles en la flota en este momento.', 'warning');
    return;
  }

  avail.forEach(v => {
    vSelect.appendChild(el('option', { value: v.plate, text: `${v.plate} - ${v.brand} ${v.model}` }));
  });

  const cSelect = document.getElementById('rCustomerSelect');
  clearNode(cSelect);
  customers.forEach(c => {
    cSelect.appendChild(el('option', { value: c.id, text: c.name }));
  });

  const today = new Date().toISOString().split('T')[0];
  const startInput = document.getElementById('rStartDate');
  startInput.min = today;
  startInput.max = getRelativeDate(30);
  startInput.value = today;

  syncDateBounds();
  document.getElementById('modalNewRental').classList.remove('hidden');
  updateRentalCalc();
}

function syncDateBounds() {
  const startDateVal = document.getElementById('rStartDate').value;
  if (!startDateVal) return;

  const startDate = new Date(startDateVal);
  const minDue = new Date(startDate);
  minDue.setDate(minDue.getDate() + 1);

  const maxDue = new Date(startDate);
  maxDue.setDate(maxDue.getDate() + 180);

  const dueInput = document.getElementById('rDueDate');
  dueInput.min = minDue.toISOString().split('T')[0];
  dueInput.max = maxDue.toISOString().split('T')[0];

  if (!dueInput.value || dueInput.value < dueInput.min || dueInput.value > dueInput.max) {
    const defaultDue = new Date(startDate);
    defaultDue.setDate(defaultDue.getDate() + 3);
    dueInput.value = defaultDue.toISOString().split('T')[0];
  }

  updateRentalCalc();
}

function updateRentalCalc() {
  const { vehicles, customers } = window.appState;
  const plate = document.getElementById('rVehicleSelect').value;
  const v = vehicles.find(x => x.plate === plate);
  if (!v) return;

  const s = new Date(document.getElementById('rStartDate').value);
  const e = new Date(document.getElementById('rDueDate').value);
  const diff = Math.ceil((e - s) / (1000 * 60 * 60 * 24));

  const errBox = document.getElementById('rentalRangeError');
  const submitBtn = document.getElementById('btnSubmitRental');

  if (diff <= 0 || diff > 180) {
    errBox.classList.remove('hidden');
    errBox.textContent = diff > 180
      ? `La duración seleccionada (${diff} días) supera el tope máximo permitido de 180 días (6 meses).`
      : 'La fecha de entrega debe ser al menos 1 día posterior a la fecha de inicio.';
    submitBtn.disabled = true;
    return;
  }

  errBox.classList.add('hidden');
  submitBtn.disabled = false;

  document.getElementById('calcDays').textContent = diff + ' día(s)';
  document.getElementById('calcRate').textContent = formatCOP(v.rate);
  document.getElementById('calcSubtotal').textContent = formatCOP(diff * v.rate);

  const vPrev = document.getElementById('rVehiclePreview');
  if (vPrev) {
    clearNode(vPrev);
    vPrev.appendChild(
      el(
        'span',
        { className: 'text-xs text-on-surface-variant dark:text-slate-400 font-medium tabular-nums' },
        'Gama: ',
        el('strong', { className: 'text-primary dark:text-blue-400', text: v.type }),
        ', tarifa ',
        el('strong', { className: 'text-on-surface dark:text-slate-200', text: `${formatCOP(v.rate)}/día` })
      )
    );
  }

  const custId = document.getElementById('rCustomerSelect')?.value;
  const c = customers.find(x => x.id === custId);
  const cPrev = document.getElementById('rCustomerPreview');
  if (cPrev && c) {
    clearNode(cPrev);
    cPrev.appendChild(
      el(
        'span',
        { className: 'text-xs text-on-surface-variant dark:text-slate-400 font-medium tabular-nums' },
        `${c.docType || 'CC'}: `,
        el('strong', { className: 'text-on-surface dark:text-slate-200', text: c.id }),
        ', licencia ',
        el('strong', { className: 'text-emerald-600 dark:text-emerald-400', text: c.licenseExpiry || 'Vigente' })
      )
    );
  }
}

async function handleSaveRental(e) {
  e.preventDefault();
  const btn = document.getElementById('btnSubmitRental');
  btn.disabled = true;
  btn.textContent = 'Emitiendo contrato...';

  const plate = document.getElementById('rVehicleSelect').value;
  const customerId = document.getElementById('rCustomerSelect').value;
  const startDate = document.getElementById('rStartDate').value;
  const dueDate = document.getElementById('rDueDate').value;

  const customer = window.appState.customers.find(c => c.id === customerId);
  if (customer && customer.licenseExpiry && customer.licenseExpiry < dueDate) {
    showToast(`La licencia del cliente vence el ${customer.licenseExpiry}, antes de la fecha pactada (${dueDate}).`, 'error');
    btn.disabled = false;
    btn.textContent = 'Emitir contrato';
    return;
  }

  try {
    const res = await apiRequest('/api/rentals', 'POST', {
      plate,
      customerId,
      startDate,
      dueDate,
      userId: window.appState.currentUser ? window.appState.currentUser.id : 1
    });
    closeModal('modalNewRental');
    document.getElementById('formNewRental').reset();
    await loadStateFromServer();
    showToast(`Contrato #${res.id} emitido para el vehículo ${plate}.`, 'success');
  } catch (err) {
    showToast(err.message, 'error');
  } finally {
    btn.disabled = false;
    btn.textContent = 'Emitir contrato';
  }
}

async function extendRentalDays(rentalId) {
  const r = window.appState.rentals.find(x => x.id === rentalId);
  if (!r) return;
  const days = prompt('¿Cuántos días adicionales desea extender el contrato #' + rentalId + '?:', '2');
  if (days && !isNaN(days) && Number(days) > 0) {
    try {
      const res = await apiRequest('/api/rentals/extend', 'POST', { rentalId, days: Number(days) });
      await loadStateFromServer();
      showToast('Contrato extendido. Nueva entrega pactada: ' + res.dueDate, 'success');
    } catch (err) {
      showToast(err.message, 'error');
    }
  }
}

function promptReturn(rentalId) {
  const r = window.appState.rentals.find(x => x.id === rentalId);
  if (!r) return;
  const v = window.appState.vehicles.find(x => x.plate === r.plate) || { brand: 'Auto', model: r.plate };
  const c = window.appState.customers.find(x => x.id === r.customerId) || { name: 'Cliente' };

  document.getElementById('retTargetRentalId').value = rentalId;
  document.getElementById('retRentalId').textContent = '#' + r.id;
  document.getElementById('retVehiclePlate').textContent = `${r.plate} (${v.brand} ${v.model})`;
  document.getElementById('retCustomerName').textContent = c.name;
  document.getElementById('retDueDate').textContent = r.dueDate;
  document.getElementById('retActualDate').value = new Date().toISOString().split('T')[0];

  recalculateReturnMora();
  document.getElementById('modalReturn').classList.remove('hidden');
}

function recalculateReturnMora() {
  const rentalId = Number(document.getElementById('retTargetRentalId').value);
  const r = window.appState.rentals.find(x => x.id === rentalId);
  if (!r) return;

  const retDate = document.getElementById('retActualDate').value;
  const due = new Date(r.dueDate);
  const actual = new Date(retDate);

  const diffDays = Math.ceil((actual - due) / (1000 * 60 * 60 * 24));
  const moraBanner = document.getElementById('retMoraBanner');
  const noMoraBanner = document.getElementById('retNoMoraBanner');

  if (diffDays > 0) {
    moraBanner.classList.remove('hidden');
    noMoraBanner.classList.add('hidden');
    document.getElementById('retMoraDays').textContent = diffDays + ' día(s)';
    document.getElementById('retMoraPenalty').textContent = formatCOP(diffDays * 50000);
  } else {
    moraBanner.classList.add('hidden');
    noMoraBanner.classList.remove('hidden');
  }
}

async function confirmReturn() {
  const btn = document.getElementById('btnSubmitReturn');
  btn.disabled = true;
  btn.textContent = 'Procesando recepción...';

  const rentalId = Number(document.getElementById('retTargetRentalId').value);
  const returnDate = document.getElementById('retActualDate').value;

  try {
    const res = await apiRequest('/api/rentals/return', 'POST', { rentalId, returnDate });
    closeModal('modalReturn');
    await loadStateFromServer();
    showToast(`Devolución registrada. El vehículo ${res.plate} vuelve a estar disponible.`, 'success');
    viewInvoice(rentalId);
  } catch (err) {
    showToast(err.message, 'error');
  } finally {
    btn.disabled = false;
    btn.textContent = 'Completar recepción';
  }
}

function renderInvoices() {
  const { vehicles, customers, rentals } = window.appState;
  const tbody = document.getElementById('invoicesTableBody');
  const mcards = document.getElementById('invoicesMobileCards');
  clearNode(tbody);
  clearNode(mcards);

  rentals.forEach(r => {
    const v = vehicles.find(x => x.plate === r.plate) || { brand: 'Auto', model: r.plate };
    const c = customers.find(x => x.id === r.customerId) || { name: 'Cliente' };

    const sDate = new Date(r.startDate);
    const dDate = new Date(r.dueDate);
    let days = Math.ceil((dDate - sDate) / (1000 * 60 * 60 * 24));
    if (days <= 0) days = 1;

    let moraDays = 0;
    const compDate = r.returnDate ? new Date(r.returnDate) : new Date();
    if (compDate > dDate) {
      moraDays = Math.ceil((compDate - dDate) / (1000 * 60 * 60 * 24));
    }

    const subtotal = days * r.dailyRate;
    const penalty = moraDays * 50000;
    const total = subtotal + (r.surcharge || 0) + penalty;
    const invCode = 'FAC-' + String(r.id).padStart(4, '0');

    const tr = el(
      'tr',
      { className: 'hover:bg-surface-container-low/40 dark:hover:bg-slate-800/40 transition-colors' },
      el('td', { className: 'p-3 font-mono font-bold text-primary dark:text-blue-400', text: invCode }),
      el('td', { className: 'p-3', text: r.returnDate || r.startDate }),
      el('td', { className: 'p-3 font-semibold max-w-[200px] truncate', text: c.name }),
      el('td', { className: 'p-3 max-w-[220px] truncate', text: `${v.brand} ${v.model} (${r.plate})` }),
      el('td', { className: 'p-3', text: `${days} días` }),
      el('td', {
        className: `p-3 ${moraDays > 0 ? 'text-error dark:text-red-400 font-bold' : 'text-on-surface-variant dark:text-slate-400'}`,
        text: moraDays > 0 ? '+' + moraDays + 'd (' + formatCOP(penalty) + ')' : 'Sin mora'
      }),
      el('td', { className: 'p-3 font-bold text-on-surface dark:text-white', text: formatCOP(total) }),
      el(
        'td',
        { className: 'p-3 text-right' },
        el('button', {
          type: 'button',
          className: 'px-2 py-1 rounded bg-surface-container dark:bg-slate-800 hover:bg-surface-container-high dark:hover:bg-slate-700 text-primary dark:text-blue-400 font-semibold text-[11px]',
          text: 'Ver',
          onClick: () => viewInvoice(r.id)
        })
      )
    );
    tbody.appendChild(tr);

    const card = el(
      'div',
      { className: 'p-3.5 rounded-xl border border-outline-variant/40 dark:border-slate-800 bg-surface dark:bg-slate-900 shadow-xs space-y-2 text-xs' },
      el(
        'div',
        { className: 'flex items-center justify-between' },
        el('span', { className: 'font-mono font-bold text-primary dark:text-blue-400', text: `Factura ${invCode}` }),
        el('span', { className: 'font-bold text-on-surface dark:text-white', text: formatCOP(total) })
      ),
      el(
        'div',
        { className: 'text-on-surface-variant dark:text-slate-400' },
        el('div', { className: 'truncate', text: `Cliente: ${c.name}` }),
        el('div', { className: 'truncate', text: `Auto: ${v.brand} ${v.model} (${r.plate})` }),
        el(
          'div',
          null,
          `${days} días `,
          moraDays > 0 ? el('span', { className: 'text-error dark:text-red-400 font-bold ml-1', text: `(+${moraDays}d mora)` }) : null
        )
      ),
      el(
        'div',
        { className: 'pt-2 border-t border-outline-variant/30 dark:border-slate-800 flex justify-end' },
        el('button', {
          type: 'button',
          className: 'px-3 py-1.5 rounded-lg bg-surface-container dark:bg-slate-800 text-primary dark:text-blue-400 font-semibold text-xs',
          text: 'Ver detalle factura',
          onClick: () => viewInvoice(r.id)
        })
      )
    );
    mcards.appendChild(card);
  });
}

window.addEventListener('popstate', (event) => {
  if (!window.appState.currentUser) return;
  const hashTab = window.location.hash ? window.location.hash.replace('#', '') : '';
  const tab = (event.state && event.state.tab) ? event.state.tab : (hashTab || 'dashboard');
  switchTab(tab, false);
});

window.addEventListener('DOMContentLoaded', () => {
  initTheme();
  restoreSession();
});
