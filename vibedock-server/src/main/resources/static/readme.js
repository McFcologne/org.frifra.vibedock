// Shows the project documents (README, AGENTS, protocol, ... as the Docker image carries them) inside the
// administration: /readme.html?doc=<path in the repository>, README.md by default. Pictures come from the image; links
// to other documents open in this page, links to anything else of the repository open on GitHub.
(() => {
  const BASE = 'https://github.com/McFcologne/org.frifra.vibedock/blob/main/';
  const FILES = '/internal/readme/files/';
  const PLAIN = ['LICENSE', 'NOTICE'];
  const content = document.getElementById('readme-content');
  const requested = (new URLSearchParams(location.search).get('doc') || 'README.md').replace(/^\/+/, '');
  const doc = /^[\w./-]+$/.test(requested) && !requested.includes('..') ? requested : 'README.md';
  const resolve = (href, from) => {
    const parts = from.split('/').slice(0, -1);
    for (const part of href.split('/')) {
      if (part === '..') parts.pop(); else if (part && part !== '.') parts.push(part);
    }
    return parts.join('/');
  };
  fetch(FILES + doc, {credentials: 'same-origin'})
    .then(r => { if (!r.ok) throw new Error('HTTP ' + r.status); return r.text(); })
    .then(async md => {
      if (PLAIN.includes(doc)) {
        content.innerHTML = '<p><a href="/readme.html">&larr; README</a></p><pre></pre>';
        content.querySelector('pre').textContent = md;
        return;
      }
      // the banner of the repository page is left out: the header of the administration has the brand
      content.innerHTML = marked.parse(md.replace(/<p align="center">\s*<img src="docs\/banner.svg"[^>]*>\s*<\/p>/, ''));
      content.querySelectorAll('img[src]').forEach(img => {
        const src = img.getAttribute('src');
        if (!/^(https?:|\/|data:)/.test(src)) img.setAttribute('src', FILES + resolve(src, doc));
      });
      // Which documents does this installation carry? Those open here, the rest goes to GitHub.
      const links = [...content.querySelectorAll('a[href]')].filter(a => {
        const href = a.getAttribute('href');
        return !href.startsWith('#') && !/^[a-z][a-z0-9+.-]*:/i.test(href);
      });
      const known = new Map();
      await Promise.all([...new Set(links.map(a => resolve(a.getAttribute('href').split('#')[0], doc)))].map(async path => {
        if (!path || !(/\.md$/.test(path) || PLAIN.includes(path))) return known.set(path, false);
        known.set(path, (await fetch(FILES + path, {method: 'HEAD', credentials: 'same-origin'})).ok);
      }));
      links.forEach(a => {
        const href = a.getAttribute('href');
        const [file, anchor] = href.split('#');
        const path = resolve(file, doc);
        if (!file) return;
        if (known.get(path)) {
          a.setAttribute('href', '/readme.html?doc=' + encodeURIComponent(path).replace(/%2F/g, '/') + (anchor ? '#' + anchor : ''));
        } else {
          a.setAttribute('href', BASE + path + (anchor ? '#' + anchor : ''));
          a.setAttribute('target', '_blank');
          a.setAttribute('rel', 'noopener noreferrer');
        }
      });
      if (doc !== 'README.md') content.insertAdjacentHTML('afterbegin', '<p><a href="/readme.html">&larr; README</a></p>');
      if (location.hash) document.getElementById(decodeURIComponent(location.hash.slice(1)))?.scrollIntoView();
    })
    .catch(err => { content.innerHTML = '<p class="notice error">The document could not be loaded: ' + err.message + '</p>'; });
})();
