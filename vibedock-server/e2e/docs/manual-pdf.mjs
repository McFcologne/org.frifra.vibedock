// The PDF manual as HTML: pandoc turns docs/manual/MANUAL.md into one HTML page with the template, filter and look of
// docs/manual/style-html, Chromium (Playwright, as for the screenshots) lays it out with the versioned Paged.js browser
// distribution in e2e/vendor/pagedjs and prints it. It is kept outside npm so the manual renderer does not install the
// retired Babel/core-js polyfill chain; see e2e/vendor/pagedjs/LICENSE.md and VERSION.
//   node docs/manual-pdf.mjs --out ../target/vibedock-manual.pdf --version 0.6.3 --build "c45be6c, 2026-12-02" [extra.md …]
// Run it from e2e/ (docs.sh does, with DOCS_PDF=…); PLAYWRIGHT_CHROMIUM and PANDOC are as in docs.sh.
import {chromium} from '@playwright/test';
import {spawnSync} from 'node:child_process';
import {createServer} from 'node:http';
import {existsSync, mkdirSync, readFileSync} from 'node:fs';
import {dirname, extname, join, normalize, resolve} from 'node:path';
import {fileURLToPath} from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const manual = resolve(here, '../../../docs/manual');
const style = resolve(manual, 'style-html');
const fonts = resolve(process.env.FONTS_DIR || resolve(here, '../../../third-party/fonts'));
const args = process.argv.slice(2), opt = {}, extra = [];
for (let i = 0; i < args.length; i++) args[i].startsWith('--') ? (opt[args[i].slice(2)] = args[++i]) : extra.push(resolve(args[i]));
if (!opt.out) { console.error('--out file.pdf missing'); process.exit(2); }
// The fonts are web fonts from third-party/fonts; without them Chromium would quietly take another font. Stop instead.
const missing = ['SpaceGrotesk', 'Inter', 'JetBrainsMono'].filter((name) => !existsSync(resolve(fonts, name + '.woff2')));
if (missing.length) { console.error(`Fonts missing in ${fonts}: ${missing.join(', ')} (in the Docker build: build context "fonts", see compose.yaml)`); process.exit(2); }
const out = resolve(opt.out), work = resolve(dirname(out), 'manual-html');
mkdirSync(work, {recursive: true});

// A small local web server (Paged.js reads the style sheets with XHR, which file:// does not allow): /style, /fonts
// (third-party/fonts), /m (the manual's folder with its images) and /work (the generated HTML).
const roots = {'/style/': style, '/fonts/': fonts, '/m/': manual, '/work/': work};
const types = {'.html': 'text/html', '.css': 'text/css', '.png': 'image/png', '.svg': 'image/svg+xml', '.woff2': 'font/woff2', '.js': 'text/javascript'};
const server = createServer((req, res) => {
  const url = decodeURIComponent((req.url || '/').split('?')[0]);
  const prefix = Object.keys(roots).find((p) => url.startsWith(p));
  const file = prefix && normalize(join(roots[prefix], url.slice(prefix.length)));
  try {
    if (!file || !file.startsWith(roots[prefix])) throw new Error('outside');
    const body = readFileSync(file);
    res.writeHead(200, {'content-type': types[extname(file)] || 'application/octet-stream'}).end(body);
  } catch { res.writeHead(404).end(); }
}).listen(0, '127.0.0.1');
await new Promise((ok) => server.once('listening', ok));
const origin = `http://127.0.0.1:${server.address().port}`;
const html = resolve(work, 'manual.html');
const pandoc = spawnSync(process.env.PANDOC || 'pandoc', [
  resolve(manual, 'MANUAL.md'), ...extra, '--from', 'markdown', '--to', 'html5', '--standalone',
  '--template', resolve(style, 'template.html'), '--lua-filter', resolve(style, 'manual.lua'),
  '--metadata-file', resolve(style, 'manual.yaml'), '--highlight-style', 'breezedark', '--wrap=none',
  '-V', `styledir=${origin}/style`, '-V', `base=${origin}/m/`,
  '-V', `version=${opt.version || 'dev'}`, '-V', `build=${opt.build || 'local'}`, '-V', 'icon=images/logo.png',
  '-V', `cover-art=${readFileSync(resolve(style, 'cover-art.html'), 'utf8')}`, '-o', html], {stdio: 'inherit'});
if (pandoc.status !== 0) { server.close(); process.exit(pandoc.status || 1); }

const paged = resolve(here, '../vendor/pagedjs/paged.js');
const browser = await chromium.launch(process.env.PLAYWRIGHT_CHROMIUM ? {executablePath: process.env.PLAYWRIGHT_CHROMIUM} : {});
try {
  const page = await browser.newPage();
  await page.goto(`${origin}/work/manual.html`, {waitUntil: 'load'});
  await page.evaluate(async () => { await document.fonts.ready; });
  const unloaded = await page.evaluate(async () => {
    const wanted = ['700 16px "Space Grotesk"', '400 16px "Inter"', '500 16px "JetBrains Mono"'];
    return (await Promise.all(wanted.map(async (f) => [f, (await document.fonts.load(f)).length]))).filter(([, n]) => !n).map(([f]) => f);
  });
  if (unloaded.length) throw new Error(`Fonts not loaded (404 from /fonts?): ${unloaded.join(', ')}`);
  await page.addScriptTag({path: paged});
  const pages = await page.evaluate(async () => (await new window.Paged.Previewer().preview()).total);
  await page.pdf({path: out, preferCSSPageSize: true, printBackground: true, outline: true, tagged: true});
  console.log(`Manual (HTML design) in ${out}: ${pages} pages`);
} finally { await browser.close(); server.close(); }
