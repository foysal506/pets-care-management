(function () {
  const THEME_KEY = 'petscare_theme';

  function getStoredTheme() {
    try {
      return localStorage.getItem(THEME_KEY) === 'dark' ? 'dark' : 'light';
    } catch (_) {
      return 'light';
    }
  }

  function applyTheme(theme) {
    const resolved = theme === 'dark' ? 'dark' : 'light';
    document.documentElement.setAttribute('data-theme', resolved);
    const metaTheme = document.querySelector('meta[name="theme-color"]');
    if (metaTheme) {
      metaTheme.setAttribute('content', resolved === 'dark' ? '#0b1120' : '#2563eb');
    }
    document.querySelectorAll('.theme-toggle-btn').forEach((btn) => {
      const icon = resolved === 'dark' ? 'fa-sun' : 'fa-moon';
      const label = resolved === 'dark' ? 'Light' : 'Dark';
      btn.setAttribute('aria-label', `Switch to ${label} mode`);
      btn.setAttribute('title', `Switch to ${label} mode`);
      if (btn.dataset.compact === 'true') {
        btn.innerHTML = `<i class="fa-solid ${icon}"></i>`;
      } else {
        btn.innerHTML = `<i class="fa-solid ${icon}"></i><span>${label}</span>`;
      }
    });
  }

  // Apply saved theme immediately before paint
  applyTheme(getStoredTheme());

  window.toggleTheme = function () {
    const next = getStoredTheme() === 'dark' ? 'light' : 'dark';
    try {
      localStorage.setItem(THEME_KEY, next);
    } catch (_) {}
    applyTheme(next);
  };

  if ('serviceWorker' in navigator) {
    window.addEventListener('load', () => {
      navigator.serviceWorker.register('/sw.js').catch((err) => {
        console.warn('ServiceWorker registration failed:', err);
      });
    });
  }

  let deferredPrompt = null;

  function isStandalone() {
    return (
      window.matchMedia('(display-mode: standalone)').matches ||
      window.navigator.standalone === true
    );
  }

  function ensureThemeControls() {
    applyTheme(getStoredTheme());
    // If page has neither a theme-toggle-btn nor a mobile-topbar button, inject a neat corner pill
    if (!document.querySelector('.theme-toggle-btn')) {
      const btn = document.createElement('button');
      btn.type = 'button';
      btn.className = 'theme-toggle-btn floating-theme-toggle';
      btn.addEventListener('click', window.toggleTheme);
      document.body.appendChild(btn);
      applyTheme(getStoredTheme());
    }
  }

  function initMobileSidebar() {
    const layout = document.querySelector('.admin-layout');
    const sidebar = layout ? layout.querySelector('.sidebar') : null;
    if (!layout || !sidebar || document.querySelector('.mobile-topbar')) {
      ensureThemeControls();
      return;
    }

    const logoEl = sidebar.querySelector('.sidebar-header .logo');
    const titleHtml = logoEl ? logoEl.innerHTML : 'Pets Care';

    const topbar = document.createElement('div');
    topbar.className = 'mobile-topbar';
    topbar.innerHTML =
      `<button type="button" class="mobile-menu-btn" aria-label="Open menu"><i class="fa-solid fa-bars"></i> Menu</button>` +
      `<div style="font-weight:700; font-size:0.98rem; display:flex; align-items:center; gap:0.45rem; white-space:nowrap;">${titleHtml}</div>` +
      `<button type="button" class="theme-toggle-btn mobile-theme-btn" data-compact="true" onclick="window.toggleTheme()"></button>`;

    const backdrop = document.createElement('div');
    backdrop.className = 'sidebar-backdrop';

    layout.insertBefore(topbar, layout.firstChild);
    document.body.appendChild(backdrop);

    function toggleDrawer(open) {
      sidebar.classList.toggle('active', open);
      backdrop.classList.toggle('active', open);
    }

    topbar.querySelector('.mobile-menu-btn').addEventListener('click', () => {
      toggleDrawer(!sidebar.classList.contains('active'));
    });

    backdrop.addEventListener('click', () => toggleDrawer(false));

    sidebar.querySelectorAll('.nav-item').forEach((item) => {
      item.addEventListener('click', () => {
        if (window.innerWidth <= 768) toggleDrawer(false);
      });
    });

    ensureThemeControls();
  }

  function showInstallButton() {
    if (isStandalone() || document.getElementById('pwaInstallBtn')) return;

    const btn = document.createElement('button');
    btn.id = 'pwaInstallBtn';
    btn.type = 'button';
    btn.innerHTML = '<i class="fa-solid fa-mobile-screen-button"></i> Install App';
    btn.setAttribute('aria-label', 'Install Pets Care App');
    Object.assign(btn.style, {
      position: 'fixed',
      bottom: '16px',
      right: '16px',
      zIndex: '9998',
      background: 'linear-gradient(135deg, #2563eb 0%, #1d4ed8 100%)',
      color: '#ffffff',
      border: 'none',
      borderRadius: '999px',
      padding: '10px 16px',
      fontSize: '0.88rem',
      fontWeight: '600',
      fontFamily: 'inherit',
      cursor: 'pointer',
      boxShadow: '0 8px 25px rgba(37, 99, 235, 0.45)',
      display: 'flex',
      alignItems: 'center',
      gap: '7px'
    });

    btn.addEventListener('click', async () => {
      if (!deferredPrompt) return;
      deferredPrompt.prompt();
      const { outcome } = await deferredPrompt.userChoice;
      if (outcome === 'accepted') {
        btn.remove();
      }
      deferredPrompt = null;
    });

    document.body.appendChild(btn);
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', initMobileSidebar);
  } else {
    initMobileSidebar();
  }

  window.addEventListener('beforeinstallprompt', (e) => {
    e.preventDefault();
    deferredPrompt = e;
    showInstallButton();
  });

  window.addEventListener('appinstalled', () => {
    const btn = document.getElementById('pwaInstallBtn');
    if (btn) btn.remove();
    deferredPrompt = null;
  });
})();
