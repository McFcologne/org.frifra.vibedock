// Screenshots of the user manual (docs/manual/images), started by scripts/docs.sh. Starts the server with demo data
// (org.frifra.vibedock.server.DocsDemo: fixed clock, made-up usage and weather), brings the demo devices into their states over
// the device API and photographs every administration page. The same sources always give the same pictures.
import {chromium, expect} from '@playwright/test';
import {mkdtemp, mkdir, writeFile, readFile, rm} from 'node:fs/promises';
import {createHash} from 'node:crypto';
import {tmpdir} from 'node:os';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {spawn} from 'node:child_process';
import {createServer} from 'node:net';
import {once} from 'node:events';
import {deviceScreens} from './device-screens.mjs';

const server = fileURLToPath(new URL('../../', import.meta.url));
const out = path.join(server, '../docs/manual/images');
const version = process.env.DOCS_VERSION || '0.1.0';
const password = 'docs-only-password';
// scripts/docs.sh serve: the same demo server stays up on the usual ports for local work, without screenshots.
const serve = process.argv.includes('--serve');
// DEMO_DATA=<data directory> with serve: that directory's settings and devices instead of the manual's (kept on exit).
const own = serve && process.env.DEMO_DATA ? path.resolve(server, process.env.DEMO_DATA) : null;
const sha256 = text => createHash('sha256').update(text).digest('hex');
async function freePort() {
  const socket = createServer(); socket.listen(0, '127.0.0.1'); await once(socket, 'listening');
  const port = socket.address().port; await new Promise(resolve => socket.close(resolve)); return port;
}

// ---- demo data: like a typical installation with work and private accounts and three VibeDock displays ----
const id = n => `00000000-0000-4000-8000-00000000000${n}`;
const sources = [
  {id: id(1), type: 'claude', label: 'Claude ACME', token: 'demo-claude-work'},
  {id: id(2), type: 'codex', label: 'Codex ACME', token: 'demo-codex-work'},
  {id: id(3), type: 'claude', label: 'Claude Private', token: 'demo-claude-private', suspended: true},
  {id: id(4), type: 'codex', label: 'Codex Private', token: 'demo-codex-private'},
  {id: id(5), type: 'grok', label: 'Grok', token: 'demo-grok'},
  {id: id(6), type: 'gemini', label: 'Gemini', token: 'demo-unavailable'}
];
const settings = {allowedIps: [], devices: [], accounts: sources.map(s => ({id: s.id, type: s.type, label: s.label,
  manual: {token: s.token, accountId: ''}, folder: 'accounts/' + s.id, suspended: !!s.suspended}))};
const place = name => ({name, latitude: 40.71, longitude: -74.01});
const usage = (list, compact) => ({type: 'usage', sources: list, ...(compact ? {compact: true} : {})});
// themeIcon: the display shows the icon of its theme instead of the mood emoji; the web display keeps the emoji,
// because the pictures of the emoji picker are taken on its design page.
const design = (scheme, mood, weather, bands, moodLeft = false, ipOnly = false, themeIcon = true) => ({scheme, mood, weather: place(weather),
  ...(themeIcon ? {icon: {mode: 'theme-default'}} : {}),
  layout: {bands: [...bands, {type: 'context', moodLeft, ...(ipOnly ? {ipOnly: true} : {})}]}});
const key = 'd'.repeat(64);
const webSecret = 'e'.repeat(64);
const now = Date.parse('2026-10-14T07:41:00Z') / 1000;  // DocsDemo.NOW
const device = (identifier, name, extra = {}) => ({identifier, name, keyHash: sha256(key), ip: '0.0.0.0', port: 80, pairedAt: now - 30 * 86400,
  lastPullAt: null, lastPullIp: null, design: null, serverFooter: true, firmware: null, display: null, web: null, board: null, ...extra});
const clients = {
  version: 3, server: {internalUrl: 'http://192.168.1.10:10002', externalUrl: 'https://vibedock.example.com', pollSeconds: 30},
  defaultDesign: design('midnight', '🥳', 'New York, US', [usage([id(1)]), usage([id(2)])]),
  devices: [
    device('vibedock-0a1b2c000001', 'Living room', {design: design('classic_windows', '😎', 'New York, US', [usage([id(1)]), usage([id(2)])])}),
    device('vibedock-0a1b2c000002', 'Home office', {design: design('classic_mac', '🤖', 'New York, US', [usage([id(1)]), usage([id(2)], true), usage([id(4)], true)])}),
    device('vibedock-0a1b2c000003', 'Test bench', {design: design('ocean', '😎', 'London, GB', [usage([id(1)]), usage([id(2)])])}),
    // The e-paper is 200 px wide and has no weather or mood: its context band shrinks to the IP row, which leaves
    // room for two full usage bands.
    device('vibedock-0a1b2c000004', 'Studio', {design: design('classic_mac', '🤖', 'New York, US', [usage([id(1)]), usage([id(2)])], false, true)}),
    device('web-0123456789ab', 'Kitchen tablet', {keyHash: sha256(webSecret), design: design('paper', '🎉', 'New York, US', [usage([id(2), id(1)]), usage([id(4), id(5)])], false, false, false),
      display: '320x240', web: {secret: webSecret, external: false, reloadSeconds: 30}, lastPullAt: now - 3600, lastPullIp: '192.168.1.40'})
  ]
};
const boards = ['vibedock-m1', 'esp32-cyd', 'lilygo-t-display', 'lilygo-t-display-s3', 'waveshare-s3-lcd-169', 'waveshare-s3-touch-lcd-147', 'waveshare-s3-touch-lcd-154', 'waveshare-c6-touch-lcd-169', 'esp32-c3-st7789'];

// ---- server ----
const dir = own || await mkdtemp(path.join(tmpdir(), 'vibedock-docs-'));
if (!own) {
  await writeFile(path.join(dir, 'settings.json'), JSON.stringify(settings));
  await writeFile(path.join(dir, 'clients.json'), JSON.stringify(clients));
}
const firmware = path.join(dir, 'firmware');
// Made-up firmware for the pictures only; the demo server for local work offers none, so nothing can be installed from it.
if (!serve) {
  for (const board of boards) {
    await mkdir(path.join(firmware, board), {recursive: true});
    const image = Buffer.alloc(board === 'vibedock-m1' ? 563664 : 1201920, 0xe9);  // sizes of real builds, content made up
    await writeFile(path.join(firmware, board, 'flash.bin'), image); await writeFile(path.join(firmware, board, 'firmware.bin'), image);
  }
  await writeFile(path.join(firmware, 'version'), version + '\n');
  await writeFile(path.join(dir, 'manual.pdf'), '%PDF-1.7\n');  // so that the footer links the manual, as in the image
  await writeFile(path.join(firmware, 'esptool.js'), 'export class ESPLoader {} export class Transport {}');
}
const [admin, api] = serve ? [10001, 10002] : [await freePort(), await freePort()];
const classpath = ['target/classes', 'target/test-classes', (await readFile(path.join(server, 'target/docs-classpath.txt'), 'utf8')).trim()].join(path.delimiter);
const java = spawn('java', ['-cp', classpath, 'org.frifra.vibedock.server.DocsDemo', '--server.address=127.0.0.1', `--server.port=${api}`,
  `--vibedock.admin-port=${admin}`, '--vibedock.admin-address=127.0.0.1', '--vibedock.admin-user=admin', `--vibedock.admin-password=${password}`,
  `--vibedock.data-dir=${dir}`, `--vibedock.log-dir=${path.join(dir, 'logs')}`, `--vibedock.firmware-dir=${firmware}`,
  `--vibedock.emoji-dir=${process.env.EMOJI_DIR}`, `--vibedock.manual-file=${path.join(dir, 'manual.pdf')}`, '--vibedock.certificate-log=http://127.0.0.1:9', `--vibedock.license-inventory=${path.join(dir, 'none.json')}`],
  {cwd: server, stdio: ['ignore', 'pipe', 'pipe']});
let log = ''; java.stdout.on('data', c => { log += c; }); java.stderr.on('data', c => { log += c; });
const B = `http://127.0.0.1:${admin}`, API = `http://127.0.0.1:${api}`;
let browser;
try {
  for (let i = 0; ; i++) {
    try { if ((await fetch(B + '/login')).status === 200) break; } catch { /* starting */ }
    if (java.exitCode !== null || i > 120) throw new Error('Server did not start:\n' + log);
    await new Promise(r => setTimeout(r, 500));
  }
  // Devices report their state with a pull, as real ones do.
  const pull = (identifier, headers) => fetch(`${API}/api/v1/clients/${identifier}/image`, {headers: {Authorization: 'Bearer ' + key, 'X-VibeDock-Footer': 'server', ...headers}});
  const m1 = {'X-VibeDock-Ota': '1', 'X-VibeDock-Board': 'vibedock-m1', 'X-VibeDock-Display': '240x240'};
  if (!own) {
    await pull('vibedock-0a1b2c000001', {...m1, 'X-VibeDock-Device-IP': '192.168.1.21', 'X-VibeDock-Firmware': version, 'X-VibeDock-Diag': 'boot=0000a001;up=86400;rssi=-52;ssid=Home'});
    await pull('vibedock-0a1b2c000002', {...m1, 'X-VibeDock-Device-IP': '192.168.1.22', 'X-VibeDock-Firmware': '0.0.9', 'X-VibeDock-Diag': 'boot=0000a002;up=86400;rssi=-63;ssid=Home'});  // older than any release: offered an update
    await pull('vibedock-0a1b2c000003', {...m1, 'X-VibeDock-Device-IP': '192.168.1.23', 'X-VibeDock-Firmware': version, 'X-VibeDock-Diag': 'boot=0000a003;up=86400;rssi=-79;ssid=Workshop'});  // weak signal
    const epaper = {'X-VibeDock-Ota': '1', 'X-VibeDock-Board': 'waveshare-s3-epaper-154', 'X-VibeDock-Display': '200x200'};
    await pull('vibedock-0a1b2c000004', {...epaper, 'X-VibeDock-Device-IP': '192.168.1.24', 'X-VibeDock-Firmware': version, 'X-VibeDock-Diag': 'boot=0000a004;up=86400;rssi=-58;ssid=Home;batt=3840'});
  }

  if (serve) {
    java.stdout.pipe(process.stdout); java.stderr.pipe(process.stderr);
    console.log(`Demo server: ${B}/index.html (admin / ${password}), devices on ${API}. Data in ${dir}${own ? '' : ', removed on exit'}. Ctrl+C stops it.`);
    await new Promise(resolve => { process.once('SIGINT', resolve); process.once('SIGTERM', resolve); java.once('exit', resolve); });
  } else {
    browser = await chromium.launch(process.env.PLAYWRIGHT_CHROMIUM ? {executablePath: process.env.PLAYWRIGHT_CHROMIUM} : {});
    // Dates and times the pages format in the browser: the same zone and language on every machine (also in Docker).
    const context = await browser.newContext({viewport: {width: 1280, height: 900}, deviceScaleFactor: 2, reducedMotion: 'reduce', colorScheme: 'light',
      timezoneId: 'Europe/Berlin', locale: 'en-US'});
    // No request leaves the demo server (fonts, provider sign-in, weather).
    await context.route('**/*', route => new URL(route.request().url()).hostname === '127.0.0.1' ? route.continue() : route.abort());
    // example.com has no live TLS endpoint. Show a successful, made-up inspection in the manual,
    // just like its demo usage and weather; never probe a real certificate service for screenshots.
    await context.route('**/internal/tls-pin', route => route.fulfill({json: {
      known: true, fingerprint: '0123456789abcdef0123456789abcdef01234567',
      message: 'TLS pin available for https://vibedock.example.com',
      route: 'configured-probe', target: '192.168.1.20:10002', cached: false,
      certificate: {subject: 'CN=vibedock.example.com', issuer: 'CN=Example Certificate Authority',
        notBefore: '2026-10-01T10:00:00Z', notAfter: '2026-12-30T10:00:00Z',
        sha256: '0123456789abcdef'.repeat(4), protocol: 'TLSv1.3'}
    }}));
    const page = await context.newPage();
    await rm(out, {recursive: true, force: true}); await mkdir(out, {recursive: true});
        // A card or dialog is cut out on its own: the page background and the element's own drop shadow are taken out
    // first, so the cut-out sits on nothing instead of on grey corners.
    const shot = async (name, target = page, options = {}) => {
      await page.waitForTimeout(250);
      let style = null;
      if (target !== page) {
        style = await page.addStyleTag({content: 'html,body{background:transparent !important}dialog::backdrop{background:transparent !important}'});
        await target.evaluate(e => { e.dataset.vdShadow = e.style.boxShadow || ''; e.style.boxShadow = 'none'; });
      }
      await target.screenshot({path: path.join(out, name + '.png'), animations: 'disabled',
        ...(target === page ? {} : {omitBackground: true}), ...options});
      if (target !== page) {
        await style.evaluate(e => e.remove());
        await target.evaluate(e => { e.style.boxShadow = e.dataset.vdShadow; delete e.dataset.vdShadow; });
      }
      console.log('  ' + name); };
    // The sticky app bar would cover the top of element shots further down the page, so it is un-stuck with
    // position:relative, not position:static: .appbar::before (the header's ring/dot motif) is position:absolute
    // with inset:0, so it needs .appbar to stay a positioned ancestor or it blows up to the size of the whole
    // page instead of just the header strip. The footer's version is left out, so the pictures do not show one
    // release's number.
    const go = async url => {
      const response = await page.goto(B + url);
      if (!response?.ok()) throw new Error(`Screenshot page ${url} returned HTTP ${response?.status() ?? 'unknown'}`);
      await expect(page).toHaveURL(B + url); // Never photograph a login redirect as a successful administration page.
      await page.waitForLoadState('networkidle'); await page.evaluate(() => document.fonts.ready);
      // The administration deliberately pins its gradients, dot raster and rings to the browser viewport. A manual
      // figure is a full-page image instead: pinning makes Chromium paint those motifs only for the first viewport,
      // leaving cut-off colour fields further down the image. Let the decorative layers belong to this capture's
      // document, without changing the live administration page.
      await page.addStyleTag({content: '.appbar{position:relative!important}.app-footer-inner>span>span{display:none}body{position:relative!important;background-attachment:scroll!important}body::before,body::after{position:absolute!important}'});
      if (await page.locator('[data-tls-pin-status]').count()) {
        await expect(page.locator('[data-tls-pin-value]').first()).toHaveText('0123456789abcdef0123456789abcdef01234567');
        await expect(page.locator('[data-tls-pin-refresh]').first()).toBeEnabled();
        // The status line shows the browser's clock and the request's duration: fixed, like DocsDemo.NOW (07:41 UTC).
        await page.locator('[data-tls-pin-action]').evaluateAll(lines => lines.forEach(line => { line.textContent = 'Last refresh: 9:41:00 AM · Pin available · 18 ms'; }));
      }
    };
    const main = () => page.locator('main');

    // Sign-in
    await go('/login');
    await expect(page.getByRole('checkbox', {name: 'Stay signed in'})).toBeVisible();
    await expect(page.getByRole('checkbox', {name: 'Stay signed in'})).toBeChecked();
    await shot('01-login');
    await page.getByLabel('Username', {exact: true}).fill('admin'); await page.getByLabel('Password', {exact: true}).fill(password);
    // login-recovery.js submits with fetch and navigates only after that response. Network idle on the login
    // document is not a successful sign-in: wait for the real destination before starting another navigation.
    await Promise.all([
      page.waitForURL(B + '/index.html'),
      page.getByRole('button', {name: 'Sign in', exact: true}).click()
    ]);
    await page.waitForLoadState('networkidle');

    // Overview
    await go('/index.html'); await shot('02-overview', page, {fullPage: true});
    await page.evaluate(() => { document.documentElement.dataset.theme = 'dark';
      // As after a click: the switch then offers the light mode.
      for (const toggle of document.querySelectorAll('[data-theme-toggle]')) toggle.dispatchEvent(new Event('vibedock-theme')); }); await shot('03-overview-dark', page, {fullPage: true});
    await page.evaluate(() => { delete document.documentElement.dataset.theme; });

    // Devices
    await go('/devices.html'); await shot('10-devices', page, {fullPage: true});
    await shot('11-device-card', page.locator('#device-vibedock-0a1b2c000002'));
    await shot('12-web-display-card', page.locator('#device-web-0123456789ab'));
    await page.locator('[data-create-open="invite"]').click();
    await expect(page.locator('#invite [data-tls-pin-status]')).toHaveCount(0);
    await shot('13-pair-device', page.locator('#invite'));
    await page.keyboard.press('Escape');
    await page.locator('[data-create-open="web"]').click(); await page.locator('#web-name').fill('Kitchen tablet');
    await shot('14-add-web-display', page.locator('#web')); await page.keyboard.press('Escape');
    await page.locator('#device-vibedock-0a1b2c000001 .device').click(); await page.waitForTimeout(400); await shot('15-enlarged-preview');
    await page.keyboard.press('Escape');

    // Firmware
    await go('/firmware.html');
    await shot('21-firmware-card', page.locator('.firmware-card'));
    await shot('22-firmware-flasher', page.locator('#web-flasher'));
    await shot('23-firmware-esptool', page.locator('main > section.card').last());
    await go('/firmware.html?board=esp32-cyd'); await shot('24-firmware-esp32', page.locator('.firmware-card'));
    // The flasher after an installation over USB, while the new display is paired over the same cable. A browser without
    // a display attached cannot get there, so the page is set to that state as firmware-flasher.js leaves it.
    await go('/firmware.html');
    await page.evaluate(([v, size]) => {
      const card = document.querySelector('#web-flasher'), $ = s => card.querySelector(s);
      $('[data-flasher-unsupported]').hidden = true;
      $('[data-flash-device]').textContent = 'Not connected.';
      $('[data-flash="connect"]').disabled = false; $('[data-flash-confirm]').checked = true;
      Object.assign($('[data-flash-progress]'), {hidden: false, max: 100, value: 100});
      Object.assign($('[data-flash-log]'), {hidden: false, style: 'max-height:none', textContent: [
        'Connecting....', 'Chip is ESP8266EX', 'MAC: 0a:1b:2c:00:00:02', 'Stub running...',
        'Reading 4194304 bytes of flash …', 'Backup saved as vibedock-backup-0a1b2c000002-2026-10-14.bin. Keep it private.',
        `Writing firmware ${v} (${size} bytes) at 0x0 …`, 'Compressed 563664 bytes to 397212...', 'Wrote 563664 bytes (397212 compressed) at 0x00000000 in 37.9 seconds.',
        'Hash of data verified.', 'Done. Restarting the device …',
        `Firmware ${v} installed. The device shows the version while it starts.`, ''].join('\n')});
      const pair = $('[data-pair]'), form = pair.querySelector('[data-pair-form]');
      pair.hidden = false; pair.querySelector('[data-pair-ask]').hidden = true; form.hidden = false;
      form.elements.name.value = 'Desk display'; form.elements.ssid.value = 'Example-WiFi'; form.elements.password.value = 'not-a-real-password';
      pair.querySelector('[data-net-value]').textContent = 'Example-WiFi';
      pair.querySelector('[data-pair-state]').textContent = 'vibedock-0a1b2c000002 · firmware ' + v + ' · 7 networks found';
    }, [version, 563664]);
    await expect(page.locator('[data-pair-form] [data-tls-pin-status]')).toHaveCount(0);
    await shot('25-firmware-installed', page.locator('#web-flasher'));

    // Display editor
    // The theme gallery below the editor gets a picture of its own (its first two rows); the editor pictures leave it out.
    const withoutThemes = () => page.addStyleTag({content: '.theme-catalog{display:none!important}'});
    await go('/display.html'); await page.waitForTimeout(800);
    await page.locator('#design-themes .theme-card').nth(5).scrollIntoViewIfNeeded();
    await expect.poll(() => page.locator('#design-themes img').evaluateAll(images => images.slice(0, 10).every(img => img.complete && img.naturalWidth > 0))).toBe(true);
    await page.evaluate(() => scrollTo({top: 0, behavior: 'instant'}));
    // The gallery as the administration shows it, with the name and the switch of every theme: the text explains
    // exactly those switches.
    const catalog = await page.locator('#design-themes').boundingBox(), secondRow = await page.locator('#design-themes .theme-card').nth(5).boundingBox();
    await shot('35-theme-catalog', page, {fullPage: true, clip: {x: catalog.x, y: catalog.y, width: catalog.width, height: secondRow.y + secondRow.height - catalog.y + 16}});
    // The collection of all themes for the chapter Appearance and mood (docs/manual/themes.png): every theme with
    // its name, in a grid of its own that fills a page of the PDF.
    await page.evaluate(async () => {
      for (const img of document.querySelectorAll('#design-themes img')) { img.loading = 'eager'; img.decoding = 'sync'; }
      for (let y = 0; y < document.body.scrollHeight; y += 400) { scrollTo({top: y, behavior: 'instant'}); await new Promise(r => setTimeout(r, 40)); }
      scrollTo({top: 0, behavior: 'instant'});
    });
    await expect.poll(() => page.locator('#design-themes img').evaluateAll(images => images.filter(i => i.complete && i.naturalWidth > 0).length),
      {timeout: 20000}).toBeGreaterThan(40);
    await page.locator('main').evaluate(main => {
      const cards = [...document.querySelectorAll('#design-themes .theme-card')].map(card =>
        ({src: card.querySelector('img').src, name: (card.querySelector('h4') || {}).textContent || ''}));
      document.documentElement.style.background = 'none'; document.body.style.background = 'none';
      document.querySelectorAll('.appbar,.admin-nav,footer').forEach(e => e.remove());
      main.style.padding = '0';
      main.innerHTML = '<div id="theme-grid" style="display:grid;grid-template-columns:repeat(7,150px);gap:8px 10px;'
        + 'background:none;width:max-content;font:500 11px/1.3 system-ui,sans-serif;color:#16202f">'
        + cards.map(c => `<figure style="margin:0"><img src="${c.src}" width="150" height="150" style="display:block;border-radius:3px">`
          + `<figcaption style="padding-top:3px;text-align:center">${c.name}</figcaption></figure>`).join('')
        + '</div>';
    });
    await page.waitForTimeout(600);
    await page.locator('#theme-grid').screenshot({path: path.join(out, '..', 'themes.png'), omitBackground: true});
    console.log('  themes (collection)');
    // The grid replaced the content of the page, so the editor is loaded again for the pictures that follow.
    await go('/display.html'); await page.waitForTimeout(800);
    await withoutThemes(); await shot('30-display-default', page, {fullPage: true});
    await go('/display.html?device=vibedock-0a1b2c000002'); await page.waitForTimeout(800); await withoutThemes(); await shot('31-display-device', page, {fullPage: true});
    await page.locator('.design-band-add').click(); await page.waitForTimeout(800); await shot('32-display-hidden-band', page.locator('#design-bands'));
    await go('/display.html?device=web-0123456789ab'); await page.waitForTimeout(800);
    await withoutThemes(); await shot('33-display-type', page, {fullPage: true});
    await page.locator('#design-mood-button').click(); await page.waitForTimeout(400); await shot('34-emoji-picker');
    await page.keyboard.press('Escape');

    // Authoring: design controls first; metadata and raw drawing operations start collapsed.
    const editorViewport = page.viewportSize();
    await page.setViewportSize({width: editorViewport.width, height: 1100});
    await go('/theme-editor.html?theme=classic_windows');
    await expect(page.locator('#te-status')).toHaveText('Current draft · device renderer');
    await page.evaluate(() => scrollTo({top: 0, behavior: 'instant'}));
    await shot('36-theme-editor', page, {fullPage: false});
    await page.setViewportSize(editorViewport);

    // Data sources
    await go('/sources.html'); await shot('40-sources', page, {fullPage: true});
    await page.locator(`[data-dialog-open="manage-${id(1)}"]`).click(); await page.waitForTimeout(300);
    await shot('41-source-manage', page.locator(`#manage-${id(1)}`)); await page.keyboard.press('Escape');
    await page.locator('[data-create-open="add-source"]').click(); await shot('42-add-source', page.locator('#add-source')); await page.keyboard.press('Escape');
    await page.locator('[data-create-open="export-sources"]').click(); await shot('43-export-sources', page.locator('#export-sources')); await page.keyboard.press('Escape');
    await page.locator('[data-create-open="import-sources"]').click(); await shot('44-import-sources', page.locator('#import-sources')); await page.keyboard.press('Escape');

    // Settings
    await go('/settings.html'); await page.locator('details').evaluateAll(d => d.forEach(x => { x.open = true; }));
    // Settings are grouped into tabs; the manual pictures need every card visible.
    await page.locator('[data-panel]').evaluateAll(panels => panels.forEach(x => { x.hidden = false; }));
    // The demo runs in a fresh temporary directory; show the Docker image's paths instead, so the picture stays the same.
    await page.locator('code').evaluateAll((codes, temp) => codes.forEach(c => { c.textContent = c.textContent.replace(temp, '/data'); }), dir);
    // One picture per block, next to its explanation in the manual.
    const cards = page.locator('main section.card');
    await shot('50-settings-network', page.locator('#addresses'));
    await shot('50-settings-api', cards.nth(1));
    await shot('50-settings-legacy', cards.nth(2));
    await shot('50-settings-sign-in', page.locator('#sign-in'));
  await shot('50-settings-storage', page.locator('#storage'));

    // Web display page as a browser shows it; last, because its pull records this browser's address
    const tablet = await context.newPage(); await tablet.setViewportSize({width: 900, height: 600});
    await tablet.goto(`${API}/web/${webSecret}`);
    await expect(tablet.locator('.screen')).toHaveCSS('background-image', /url\(/);
    await expect(tablet.locator('body')).toHaveCSS('background-color', 'rgb(244, 244, 240)');
    await tablet.screenshot({path: path.join(out, '16-web-display-page.png')}); console.log('  16-web-display-page'); await tablet.close();

    // Display images of the demo devices, as the devices show them
    for (const [name, identifier] of [['60-image-living-room', 'vibedock-0a1b2c000001'], ['61-image-home-office', 'vibedock-0a1b2c000002'],
      ['62-image-test-bench', 'vibedock-0a1b2c000003'], ['63-image-kitchen-320x240', 'web-0123456789ab'],
      ['64-image-studio-200x200', 'vibedock-0a1b2c000004']]) {
      const image = await page.request.get(`${B}/internal/clients/${identifier}/preview.png`);
      await writeFile(path.join(out, name + '.png'), await image.body()); console.log('  ' + name);
    }
    // The three kinds of display in the cases of the administration, which are modelled on the real boards: for the
    // title page of the manual, at three times the screen size and with a transparent background.
    for (const [name, identifier, width] of [['65-case-lcd', 'vibedock-0a1b2c000003', 240],
      ['65-case-epaper', 'vibedock-0a1b2c000004', 200], ['65-case-web', 'web-0123456789ab', 320]]) {
      await go('/devices.html');
      const image = await page.request.get(`${B}/internal/clients/${identifier}/preview.png`);
      const markup = await page.locator(`#device-${identifier} .device`).evaluate((device, [src, s]) => {
        const copy = device.cloneNode(true); copy.style.setProperty('--s', s + 'px');
    const front=copy.querySelector('.device-front');
    // No outer ring and no drop shadow: the cut-out keeps clean, fully transparent corners. The inner
    // modelling of the case stays.
    front.style.boxShadow='inset 0 '+Math.max(1,s*0.006)+'px 0 #fff, inset 0 '+(-s*0.012)+'px '+(s*0.018)+'px rgba(0,0,0,.06)';
        copy.querySelectorAll('[data-live],[data-client-preview]').forEach(e => { e.removeAttribute('data-live'); e.removeAttribute('data-client-preview'); });
        const img = copy.querySelector('img'); img.src = src; img.removeAttribute('width'); img.removeAttribute('height'); return copy.outerHTML;
      }, ['data:image/png;base64,' + (await image.body()).toString('base64'), width * 3]);
      await page.locator('main').evaluate((main, markup) => {
        document.documentElement.style.background='none'; document.body.style.background='none';
    document.querySelectorAll('.appbar,.admin-nav,footer').forEach(e=>e.remove());
        main.innerHTML = '<div id="case-shot" style="display:inline-block;background:none">' + markup + '</div>';
      }, markup);
      await page.locator('#case-shot .device').screenshot({path: path.join(out, name + '.png'), omitBackground: true});
      console.log('  ' + name);
    }
    // Every board in its case with a real image in its screen size, one screen pixel per CSS pixel: the test bench
    // reports one board after the other, and the devices page's own markup and styles show them side by side.
    const shown = [];
    for (const [board, display, name, tested] of [
      ['vibedock-m1', 'vibedock-m1', 'VibeTV M1', true], ['waveshare-s3-touch-lcd-154', 'vibedock-m1', 'Waveshare ESP32-S3-Touch-LCD-1.54', true],
      ['waveshare-s3-touch-lcd-147', '172x320', 'Waveshare ESP32-S3-Touch-LCD-1.47', true], ['waveshare-c6-touch-lcd-169', '240x280', 'Waveshare ESP32-C6-Touch-LCD-1.69', true],
      ['esp32-cyd', '320x240', 'Cheap Yellow Display', false], ['lilygo-t-display', '135x240', 'LilyGO T-Display', false],
      ['lilygo-t-display-s3', '170x320', 'LilyGO T-Display-S3', false], ['waveshare-s3-lcd-169', '240x280', 'Waveshare ESP32-S3-LCD-1.69', false],
      ['esp32-c3-st7789', 'vibedock-m1', 'ESP32-C3 with ST7789', false]]) {
      const bench = 'vibedock-0a1b2c000003';
      await go('/devices.html');
      const saved = await page.evaluate(async ([bench, display]) => {
        const meta = n => document.querySelector(`meta[name="csrf-${n}"]`).content;
        const response = await fetch(`/internal/designs/${bench}`, {method: 'POST', headers: {'Content-Type': 'application/json', [meta('header')]: meta('token')},
          body: JSON.stringify({mood: '😎', scheme: 'midnight', weatherLocation: 'London, GB', inherit: false, display,
            layout: {bands: [{type: 'usage', sources: ['00000000-0000-4000-8000-000000000001']}, {type: 'usage', sources: ['00000000-0000-4000-8000-000000000002']}, {type: 'context', moodLeft: false}]}})});
        return response.status;
      }, [bench, display]);
      if (saved !== 200) throw new Error(`Display ${display} not saved: ${saved}`);
      await pull(bench, {'X-VibeDock-Ota': '1', 'X-VibeDock-Board': board, 'X-VibeDock-Device-IP': '192.168.1.23', 'X-VibeDock-Firmware': version, 'X-VibeDock-Diag': 'boot=0000a003;up=86400;rssi=-79;ssid=Workshop'});  // weak signal
      await go('/devices.html');
      const image = await page.request.get(`${B}/internal/clients/${bench}/preview.png`);
      const [width] = display === 'vibedock-m1' ? [240] : display.split('x').map(Number);
      const markup = await page.locator(`#device-${bench} .device`).evaluate((device, [src, width]) => {
        const copy = device.cloneNode(true); copy.style.setProperty('--s', width + 'px');
        copy.querySelectorAll('[data-live],[data-client-preview]').forEach(e => { e.removeAttribute('data-live'); e.removeAttribute('data-client-preview'); });
        const img = copy.querySelector('img'); img.src = src; img.removeAttribute('width'); img.removeAttribute('height'); return copy.outerHTML;
      }, ['data:image/png;base64,' + (await image.body()).toString('base64'), width]);
      shown.push({markup, name, display: display === 'vibedock-m1' ? '240×240' : display.replace('x', '×'), tested});
    }
    await go('/devices.html');
    await page.locator('main').evaluate((main, shown) => {
      main.innerHTML = '<div class="board-renderings" style="display:flex;flex-wrap:wrap;gap:40px 36px;align-items:flex-end;justify-content:center;padding:36px 28px">'
        + shown.map(b => `<figure style="margin:0;text-align:center;font-size:13px;line-height:1.4">${b.markup}<figcaption style="margin-top:18px"><strong>${b.name}</strong><br>${b.display} · `
          + (b.tested ? 'tested' : '<span style="color:#b45309;font-weight:600">prepared, untested</span>') + '</figcaption></figure>').join('') + '</div>';
    }, shown);
    await page.waitForFunction(() => [...document.querySelectorAll('.board-renderings img')].every(i => i.complete));
    await shot('26-boards', page.locator('.board-renderings'));
    // The logo for the title page and the page header of the PDF (docs/logo.svg, transparent background)
    const logo = await context.newPage(); await logo.setViewportSize({width: 256, height: 256});
    const svg = await readFile(path.join(server, '../docs/logo.svg'), 'utf8');
    await logo.setContent(`<!doctype html><style>html,body{margin:0;background:transparent}img{width:256px;height:256px;display:block}</style>
      <img src="data:image/svg+xml;base64,${Buffer.from(svg).toString('base64')}">`);
    await logo.locator('img').screenshot({path: path.join(out, 'logo.png'), omitBackground: true}); console.log('  logo'); await logo.close();
    // The device's own screens while it starts, is set up, paired and updated
    await deviceScreens(context, out, '70-screen', version);
    console.log(`Screenshots in ${out}`);
  }
} finally {
  await browser?.close();
  java.kill('SIGTERM'); await Promise.race([once(java, 'exit'), new Promise(r => setTimeout(r, 4000))]);
  if (java.exitCode === null) java.kill('SIGKILL');
  if (!own) await rm(dir, {recursive: true, force: true});
}
