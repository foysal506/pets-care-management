(function () {
  // Server-side HttpOnly session manages identity; do not write client-accessible identity cookies.
  window.setAuthCookies = function () {};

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
          window.location.href = res.redirect || '/index.html';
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
            '<button type="button" class="google-fallback-btn" style="width:100%; padding:0.75rem 1rem; border-radius:0.75rem; border:1px solid var(--border-color, #cbd5e1); background:var(--bg-white, #ffffff); color:var(--text-primary, #1e293b); font-weight:600; font-size:0.95rem; cursor:pointer; display:flex; align-items:center; justify-content:center; gap:0.6rem;">' +
            '<i class="fa-brands fa-google" style="color:#ea4335;"></i> Continue with Google</button>';
          container.querySelector('button').addEventListener('click', () => {
            showAuthError(
              errorElId,
              'Google Sign-In needs GOOGLE_CLIENT_ID configured on the server. Use Customer Sign Up below.'
            );
          });
        }
      })
      .catch(() => {});
  };

  window.openChangePasswordModal = function (needsPasswordSetup = false) {
    let modal = document.getElementById('sharedChangePasswordModal');
    if (!modal) {
      modal = document.createElement('div');
      modal.id = 'sharedChangePasswordModal';
      modal.className = 'modal';
      modal.innerHTML = `
        <div class="login-box" style="max-width:420px; width:95%;">
          <span class="close-modal" onclick="document.getElementById('sharedChangePasswordModal').classList.remove('active')">&times;</span>
          <div style="text-align:center; color:var(--primary); font-size:2rem; margin-bottom:0.4rem;">
            <i class="fa-solid fa-key"></i>
          </div>
          <h2 class="text-center mb-1" style="color:var(--text-primary);">Change Password</h2>
          <p class="text-center text-muted mb-3" style="font-size:0.88rem;">Use 8+ characters with letters and numbers</p>
          <form id="sharedChangePassForm">
            <div class="form-group" id="sharedCurrentPassWrap">
              <label>Current Password</label>
              <input type="password" id="sharedCurrentPass" class="form-control" placeholder="Enter current password">
            </div>
            <div class="form-group">
              <label>New Password</label>
              <input type="password" id="sharedNewPass" required minlength="8" maxlength="72" class="form-control" placeholder="8+ chars (letters & numbers)">
            </div>
            <div class="form-group">
              <label>Confirm New Password</label>
              <input type="password" id="sharedConfirmPass" required minlength="8" maxlength="72" class="form-control" placeholder="Re-enter new password">
            </div>
            <p id="sharedPassMsg" style="display:none; font-size:0.88rem; margin-bottom:0.75rem;"></p>
            <button type="submit" id="sharedPassBtn" class="btn-submit" style="width:100%; padding:0.85rem;">Update Password</button>
          </form>
        </div>
      `;
      document.body.appendChild(modal);

      modal.querySelector('#sharedChangePassForm').addEventListener('submit', (e) => {
        e.preventDefault();
        const curEl = document.getElementById('sharedCurrentPass');
        const newEl = document.getElementById('sharedNewPass');
        const confEl = document.getElementById('sharedConfirmPass');
        const msgEl = document.getElementById('sharedPassMsg');
        const btn = document.getElementById('sharedPassBtn');

        msgEl.style.display = 'none';
        const npw = newEl.value;
        if (npw.length < 8 || npw.length > 72 || !/[A-Za-z]/.test(npw) || !/[0-9]/.test(npw)) {
          msgEl.style.color = 'var(--danger, #dc2626)';
          msgEl.textContent = 'Password must be 8-72 characters with both letters and numbers.';
          msgEl.style.display = 'block';
          return;
        }
        if (npw !== confEl.value) {
          msgEl.style.color = 'var(--danger, #dc2626)';
          msgEl.textContent = 'New passwords do not match.';
          msgEl.style.display = 'block';
          return;
        }

        btn.disabled = true;
        btn.textContent = 'Updating...';

        fetch('/api/auth/change-password', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({
            currentPassword: curEl ? curEl.value : '',
            newPassword: npw,
            confirmPassword: confEl.value
          })
        })
          .then((r) => r.json())
          .then((res) => {
            btn.disabled = false;
            btn.textContent = 'Update Password';
            if (res.success) {
              msgEl.style.color = 'var(--success, #059669)';
              msgEl.textContent = res.message || 'Password updated successfully!';
              msgEl.style.display = 'block';
              e.target.reset();
              window.dispatchEvent(new CustomEvent('petscare:passwordChanged', { detail: res }));
              setTimeout(() => modal.classList.remove('active'), 1100);
            } else {
              msgEl.style.color = 'var(--danger, #dc2626)';
              msgEl.textContent = res.message || 'Failed to update password.';
              msgEl.style.display = 'block';
              if (res.passwordChanged) {
                window.dispatchEvent(new CustomEvent('petscare:passwordChanged', { detail: res }));
              }
            }
          })
          .catch(() => {
            btn.disabled = false;
            btn.textContent = 'Update Password';
            msgEl.style.color = 'var(--danger, #dc2626)';
            msgEl.textContent = 'Network error. Please try again.';
            msgEl.style.display = 'block';
          });
      });
    }

    const curWrap = document.getElementById('sharedCurrentPassWrap');
    const curInput = document.getElementById('sharedCurrentPass');
    const msgEl = document.getElementById('sharedPassMsg');
    if (msgEl) msgEl.style.display = 'none';
    if (curWrap && curInput) {
      curWrap.style.display = needsPasswordSetup ? 'none' : 'flex';
      curInput.required = !needsPasswordSetup;
      curInput.value = '';
    }
    document.getElementById('sharedNewPass').value = '';
    document.getElementById('sharedConfirmPass').value = '';
    modal.classList.add('active');
  };
})();
