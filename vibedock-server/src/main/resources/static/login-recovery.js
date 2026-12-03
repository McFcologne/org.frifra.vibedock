// The login form is the one page in VibeDock that is not covered by admin-session.js's
// refresh-before-submit pattern (it cannot be: /internal/csrf needs an authenticated session,
// and this page is reached precisely when there is none yet). A CSRF token rendered into this
// page can go stale before it is submitted - most commonly right after signing out, or when
// another tab changes the session in the meantime. Mirror the same idea here with the one page
// this form can always reach without being signed in: a fresh GET of /login itself.
(() => {
  const form = document.querySelector('.auth-card');
  if (!form) return;
  let retried = false;

  async function freshCsrfField() {
    const html = await fetch('/login', { credentials: 'same-origin', cache: 'no-store' }).then(r => r.text());
    const input = new DOMParser().parseFromString(html, 'text/html').querySelector('.auth-card input[type="hidden"]');
    return input ? { name: input.name, value: input.value } : null;
  }

  form.addEventListener('submit', async event => {
    if (retried) { retried = false; return; } // let the already-refreshed retry go through as a normal submit
    event.preventDefault();
    const data = new FormData(form);
    let response;
    try {
      response = await fetch(form.action, { method: 'POST', body: data, credentials: 'same-origin' });
    } catch (error) {
      form.submit(); // offline or similar: fall back to a plain submit rather than get stuck
      return;
    }
    if (response.url.includes('/login?expired')) {
      try {
        const field = await freshCsrfField();
        if (field) {
          let hidden = form.querySelector(`input[type="hidden"][name="${CSS.escape(field.name)}"]`);
          if (!hidden) { hidden = document.createElement('input'); hidden.type = 'hidden'; hidden.name = field.name; form.append(hidden); }
          hidden.value = field.value;
          retried = true;
          form.requestSubmit();
          return;
        }
      } catch (error) { /* fall through and show the expired page as before */ }
    }
    location.href = response.url;
  });
})();
