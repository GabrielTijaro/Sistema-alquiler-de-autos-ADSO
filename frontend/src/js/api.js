/**
 * HTTP API client backed by the public configuration exposed via /config.js.
 */
function resolveApiBaseUrl() {
  const configured = (window.APP_CONFIG && window.APP_CONFIG.API_BASE_URL) ? String(window.APP_CONFIG.API_BASE_URL).trim() : '';
  if (!configured) return '';
  try {
    const parsed = new URL(configured);
    const isLocalhostConfig = parsed.hostname === 'localhost' || parsed.hostname === '127.0.0.1';
    const isRemoteBrowser = window.location.hostname !== 'localhost' && window.location.hostname !== '127.0.0.1';
    if (isLocalhostConfig && isRemoteBrowser) {
      return '';
    }
    return configured.replace(/\/+$/, '');
  } catch (_) {
    return '';
  }
}

async function apiRequest(path, method = 'GET', payload = null) {
  const opts = { method, headers: {}, credentials: 'same-origin' };
  if (payload !== null) {
    opts.headers['Content-Type'] = 'application/json; charset=utf-8';
    opts.body = JSON.stringify(payload);
  }
  const url = resolveApiBaseUrl() + path;
  const res = await fetch(url, opts);
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    throw new Error(data.error || 'Error en la comunicación con el servidor');
  }
  return data;
}
