(function () {
  window.setAuthCookies = function (username, res) {
    const uname = res.username || username || '';
    document.cookie = `user=${uname}; path=/`;
    if (res.userId != null) {
      document.cookie = `userId=${res.userId}; path=/`;
    }
    if (res.type === 'doctor') {
      document.cookie = `doctorId=${res.userId}; path=/`;
      document.cookie = `specialty=${res.specialty || 'General'}; path=/`;
    } else if (res.type === 'rescue') {
      document.cookie = `rescueId=${res.userId}; path=/`;
    } else if (res.type === 'customer') {
      document.cookie = `customerId=${res.userId}; path=/`;
    }
  };

  function showAuthError(errorElId, msg) {
    const el = errorElId ? document.getElementById(errorElId) : null;
    if (el) {
      el.textContent = msg;
      el.style.display = 'block';
    } else {
      alert(msg);
    }
  }

  function handleGoogleCredential(response, errorElId) {
    fetch('/api/auth/google', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ credential: response.credential })
    })
      .then((r) => r.json())
      .then((res) => {
        if (res.success) {
          window.setAuthCookies(res.username, res);
          window.location.href = res.redirect || '/client.html';
        } else {
          showAuthError(errorElId, res.message || 'Google Sign-In failed.');
        }
      })
      .catch(() => showAuthError(errorElId, 'Network error during Google Sign-In.'));
  }

  window.initGoogleSignIn = function (containerId, errorElId) {
    const container = document.getElementById(containerId);
    if (!container) return;

    fetch('/api/auth/google-config')
      .then((r) => r.json())
      .then((cfg) => {
        if (cfg.enabled && cfg.clientId) {
          const loadAndRender = () => {
            if (!window.google || !window.google.accounts || !window.google.accounts.id) return;
            window.google.accounts.id.initialize({
              client_id: cfg.clientId,
              callback: (resp) => handleGoogleCredential(resp, errorElId)
            });
            container.innerHTML = '';
            window.google.accounts.id.renderButton(container, {
              theme: 'outline',
              size: 'large',
              width: Math.min(340, container.offsetWidth || 300),
              text: 'continue_with'
            });
          };

          if (window.google && window.google.accounts) {
            loadAndRender();
          } else {
            const s = document.createElement('script');
            s.src = 'https://accounts.google.com/gsi/client';
            s.async = true;
            s.defer = true;
            s.onload = loadAndRender;
            document.head.appendChild(s);
          }
        } else {
          container.innerHTML =
            '<button type="button" class="google-fallback-btn" style="width:100%; padding:0.75rem 1rem; border-radius:0.75rem; border:1px solid #cbd5e1; background:#ffffff; color:#1e293b; font-weight:600; font-size:0.95rem; cursor:pointer; display:flex; align-items:center; justify-content:center; gap:0.6rem;">' +
            '<i class="fa-brands fa-google" style="color:#ea4335;"></i> Continue with Google</button>';
          container.querySelector('button').addEventListener('click', () => {
            showAuthError(
              errorElId,
              'Google Sign-In needs GOOGLE_CLIENT_ID set in Render Environment Variables. Use Customer Sign Up below or add GOOGLE_CLIENT_ID to enable 1-tap Google login.'
            );
          });
        }
      })
      .catch(() => {});
  };
})();
