(function () {
  const HTML_ESCAPE_MAP = {
    '&': '&amp;',
    '<': '&lt;',
    '>': '&gt;',
    '"': '&quot;',
    "'": '&#39;',
    '`': '&#96;'
  };

  window.escapeHtml = function (value) {
    if (value === null || value === undefined) return '';
    return String(value).replace(/[&<>"'`]/g, (ch) => HTML_ESCAPE_MAP[ch]);
  };

  window.safeImageSrc = function (src) {
    if (!src || typeof src !== 'string') return '';
    const trimmed = src.trim();
    if (/^data:image\/(png|jpeg|jpg|gif|webp);base64,[A-Za-z0-9+/=\s]+$/i.test(trimmed)) {
      return trimmed;
    }
    if (/^\/(images|icons)\/[A-Za-z0-9_.\-/]+$/i.test(trimmed) && !trimmed.includes('..')) {
      return trimmed;
    }
    if (/^https:\/\/[^\s"'<>]+$/i.test(trimmed)) {
      return trimmed;
    }
    return '';
  };

  window.safePhone = function (phone) {
    if (!phone) return '';
    return String(phone).replace(/[^0-9+\-\s()]/g, '').trim();
  };

  window.getCsrfToken = function () {
    const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
    return match ? decodeURIComponent(match[1]) : '';
  };

  const nativeFetch = window.fetch.bind(window);
  window.fetch = async function (input, init) {
    const options = init ? Object.assign({}, init) : {};
    const method = (options.method || (input instanceof Request ? input.method : 'GET')).toUpperCase();
    const urlStr = typeof input === 'string' ? input : (input instanceof Request ? input.url : String(input));

    let sameOrigin = true;
    try {
      const parsed = new URL(urlStr, window.location.origin);
      sameOrigin = parsed.origin === window.location.origin;
    } catch (_) {
      sameOrigin = true;
    }

    if (sameOrigin && !['GET', 'HEAD', 'OPTIONS', 'TRACE'].includes(method)) {
      let token = window.getCsrfToken();
      if (!token) {
        try {
          const csrfRes = await nativeFetch('/api/auth/csrf', { credentials: 'same-origin' });
          if (csrfRes.ok) {
            const csrfData = await csrfRes.json();
            token = window.getCsrfToken() || (csrfData && csrfData.token) || '';
          }
        } catch (_) {}
      }

      const headers = new Headers(
        options.headers || (input instanceof Request ? input.headers : undefined)
      );
      if (token && !headers.has('X-XSRF-TOKEN')) {
        headers.set('X-XSRF-TOKEN', token);
      }
      options.headers = headers;
      if (!options.credentials) {
        options.credentials = 'same-origin';
      }
    }

    return nativeFetch(input, options);
  };

  // Convert GET /logout links into CSRF-protected POST /logout requests
  document.addEventListener('click', function (e) {
    const link = e.target && e.target.closest ? e.target.closest('a[href="/logout"]') : null;
    if (!link) return;
    e.preventDefault();
    window.fetch('/logout', { method: 'POST', credentials: 'same-origin' })
      .finally(() => {
        window.location.href = '/login.html';
      });
  });
})();
