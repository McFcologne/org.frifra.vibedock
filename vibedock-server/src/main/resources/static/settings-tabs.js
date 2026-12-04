// Settings sub-navigation: each panel has a stable URL fragment (#network, #access, …) and the last choice also
// remains available in this browser. A deep card link (for example #sign-in) still opens its containing panel.
(() => {
  const bar = document.querySelector('[data-settings-tabs]');
  if (!bar) return;
  const tabs = [...bar.querySelectorAll('[data-tab]')];
  const panels = [...document.querySelectorAll('[data-panel]')];
  const KEY = 'vibedock-settings-tab';
  const known = name => tabs.some(tab => tab.dataset.tab === name);
  const show = (name, writeHash = false) => {
    for (const tab of tabs) {
      const active = tab.dataset.tab === name;
      tab.classList.toggle('active', active);
      tab.setAttribute('aria-selected', String(active));
    }
    for (const panel of panels) panel.hidden = panel.dataset.panel !== name;
    try { localStorage.setItem(KEY, name); } catch (e) { /* storage blocked */ }
    if (writeHash && location.hash !== '#'+name) history.replaceState(history.state, '', location.pathname + location.search + '#'+encodeURIComponent(name));
  };
  const panelOf = element => element && element.closest('[data-panel]')?.dataset.panel;
  const fromHash = () => {
    if (location.hash.length <= 1) return null;
    const fragment = decodeURIComponent(location.hash.slice(1));
    return known(fragment) ? fragment : panelOf(document.getElementById(fragment));
  };
  tabs.forEach(tab => tab.addEventListener('click', () => {
    show(tab.dataset.tab, true);
  }));
  let initial = fromHash();
  // A message or error after saving belongs to the panel that was saved
  initial ??= panelOf([...document.querySelectorAll('.notice:not([hidden])')].find(n => n.closest('[data-panel]')));
  if (!initial) { try { initial = localStorage.getItem(KEY); } catch (e) { /* storage blocked */ } }
  show(known(initial) ? initial : 'network');
  const anchor = location.hash.length > 1 && document.getElementById(decodeURIComponent(location.hash.slice(1)));
  if (anchor) anchor.scrollIntoView();
  window.addEventListener('hashchange', () => {
    const next = fromHash();
    if (next) show(next);
    const target = location.hash.length > 1 && document.getElementById(decodeURIComponent(location.hash.slice(1)));
    if (target) target.scrollIntoView();
  });
})();
