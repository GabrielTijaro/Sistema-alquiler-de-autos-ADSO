/**
 * Safe DOM helpers (no innerHTML) and shared UI utilities.
 */
function el(tag, props, ...children) {
  const node = document.createElement(tag);
  if (props) {
    Object.entries(props).forEach(([key, val]) => {
      if (val === null || val === undefined) return;
      if (key === 'className') {
        node.className = val;
      } else if (key === 'text') {
        node.textContent = String(val);
      } else if (key === 'onClick') {
        node.addEventListener('click', val);
      } else {
        node.setAttribute(key, String(val));
      }
    });
  }
  children.flat().forEach((child) => {
    if (child === null || child === undefined || child === false) return;
    if (typeof child === 'string' || typeof child === 'number') {
      node.appendChild(document.createTextNode(String(child)));
    } else {
      node.appendChild(child);
    }
  });
  return node;
}

function clearNode(node) {
  if (node) node.replaceChildren();
}

function statusBadgeNode(label, variant) {
  const styles = {
    success: 'px-2 py-0.5 rounded-md text-[11px] font-semibold bg-success-container text-success dark:bg-emerald-950 dark:text-emerald-400',
    error: 'px-2 py-0.5 rounded-md text-[11px] font-semibold bg-error-container text-error dark:bg-red-950 dark:text-red-400',
    info: 'px-2 py-0.5 rounded-md text-[11px] font-semibold bg-primary-fixed text-primary dark:bg-blue-950 dark:text-blue-300',
    muted: 'px-2 py-0.5 rounded text-[10px] font-bold bg-surface-container text-primary dark:bg-slate-800 dark:text-blue-300'
  };
  return el('span', { className: styles[variant] || styles.info, text: label });
}

function showToast(message, type = 'success') {
  const container = document.getElementById('toastContainer');
  if (!container) return;

  const styles = {
    success: 'bg-surface dark:bg-slate-900 border-success/40 text-on-surface dark:text-white',
    error: 'bg-surface dark:bg-slate-900 border-error/50 text-error dark:text-red-300',
    warning: 'bg-surface dark:bg-slate-900 border-warning/50 text-amber-900 dark:text-amber-200'
  };
  const icons = {
    success: { name: 'check_circle', cls: 'text-success dark:text-emerald-400' },
    error: { name: 'error', cls: 'text-error dark:text-red-400' },
    warning: { name: 'warning', cls: 'text-warning dark:text-amber-400' }
  };
  const ic = icons[type] || icons.success;

  const toast = el(
    'div',
    {
      className: `toast-enter pointer-events-auto flex items-start gap-2.5 px-4 py-3 rounded-xl border shadow-lg text-[13px] font-medium ${styles[type] || styles.success}`
    },
    el('span', { className: `material-symbols-outlined text-lg shrink-0 mt-0.5 ${ic.cls}`, text: ic.name }),
    el('span', { className: 'flex-1 leading-snug', text: message })
  );
  container.appendChild(toast);

  setTimeout(() => {
    toast.style.opacity = '0';
    toast.style.transition = 'opacity 200ms ease';
    setTimeout(() => toast.remove(), 220);
  }, 3600);
}

function getRelativeDate(offsetDays) {
  const d = new Date();
  d.setDate(d.getDate() + offsetDays);
  return d.toISOString().split('T')[0];
}

function formatCOP(val) {
  return '$ ' + Number(val).toLocaleString('es-CO') + ' COP';
}

function toggleDarkMode() {
  const isDark = document.documentElement.classList.toggle('dark');
  document.documentElement.classList.toggle('light', !isDark);
  document.documentElement.style.backgroundColor = isDark ? '#020617' : '#faf8ff';
  localStorage.setItem('nrc_dark_mode', isDark ? 'dark' : 'light');
  document.getElementById('themeIcon').textContent = isDark ? 'light_mode' : 'dark_mode';
}

function initTheme() {
  const saved = localStorage.getItem('nrc_dark_mode');
  if (saved === 'dark' || (!saved && window.matchMedia('(prefers-color-scheme: dark)').matches)) {
    document.documentElement.classList.add('dark');
    document.getElementById('themeIcon').textContent = 'light_mode';
  } else {
    document.documentElement.classList.remove('dark');
    document.getElementById('themeIcon').textContent = 'dark_mode';
  }
}
