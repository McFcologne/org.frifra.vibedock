// Settings sub-navigation: the cards are grouped into panels (Network, Access, Display, Data). The open panel follows
// an anchor in the address (#sign-in opens Access), a message shown after saving, or the last panel used.
(() => {
  const bar = document.querySelector('[data-settings-tabs]');
  if (!bar) return;
  const tabs = [...bar.querySelectorAll('[data-tab]')];
  const panels = [...document.querySelectorAll('[data-panel]')];
  const KEY = 'vibedock-settings-tab';
  const show = name => {
    for (const tab of tabs) {
      const active = tab.dataset.tab === name;
      tab.classList.toggle('active', active);
      tab.setAttribute('aria-selected', String(active));
    }
    for (const panel of panels) panel.hidden = panel.dataset.panel !== name;
    try { sessionStorage.setItem(KEY, name); } catch (e) { /* storage blocked */ }
  };
  const panelOf = element => element && element.closest('[data-panel]')?.dataset.panel;
  tabs.forEach(tab => tab.addEventListener('click', () => {
    show(tab.dataset.tab);
    if (location.hash) history.replaceState(history.state, '', location.pathname + location.search);
  }));
  let initial = null;
  if (location.hash.length > 1) initial = panelOf(document.getElementById(decodeURIComponent(location.hash.slice(1))));
  // A message or error after saving belongs to the panel that was saved
  initial ??= panelOf([...document.querySelectorAll('.notice:not([hidden])')].find(n => n.closest('[data-panel]')));
  if (!initial) { try { initial = sessionStorage.getItem(KEY); } catch (e) { /* storage blocked */ } }
  show(tabs.some(t => t.dataset.tab === initial) ? initial : 'network');
  const anchor = location.hash.length > 1 && document.getElementById(decodeURIComponent(location.hash.slice(1)));
  if (anchor) anchor.scrollIntoView();
})();
