import {test as base, expect} from '@playwright/test';
import {mkdtemp, writeFile, rm} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {spawn} from 'node:child_process';
import {createServer} from 'node:net';
import {once} from 'node:events';

const serverDir = fileURLToPath(new URL('../../', import.meta.url));
const jar = path.join(serverDir, 'target/vibedock-server.jar');
const password = 'local-browser-tests-only';
async function freePort() {
  const socket = createServer();
  socket.listen(0, '127.0.0.1');
  await once(socket, 'listening');
  const port = socket.address().port;
  await new Promise(resolve => socket.close(resolve));
  return port;
}

// The suite deliberately changes real administration data.  Restore that data through the same authenticated
// endpoints the UI uses, so one server can safely serve every test without adding a test-only production endpoint.
async function restoreBaseline(page, app) {
  if (!app.baseline) {
    const catalog = await page.evaluate(async () => (await fetch('/internal/designs')).json());
    const input = design => ({mood:design.mood||'',scheme:design.scheme,weatherLocation:design.weather?.name||'',layout:design.layout,inherit:false,photos:design.photos||null,icon:design.icon||null});
    app.baseline = {defaultDesign:input(catalog.defaults)};
  }
  await page.evaluate(async baseline => {
    const token = document.querySelector('meta[name="csrf-token"]').content;
    const header = document.querySelector('meta[name="csrf-header"]').content;
    const json = async (url, body) => {
      const response = await fetch(url,{method:'POST',headers:{'Content-Type':'application/json',[header]:token},body:JSON.stringify(body)});
      if (!response.ok) throw new Error(`Could not reset ${url}: ${response.status} ${await response.text()}`);
    };
    await json('/internal/designs/default',baseline);
    for (const identifier of ['vibedock-e2e-shelf','vibedock-e2e-desk']) await json('/internal/designs/'+identifier,{inherit:true});
    for (const photo of await (await fetch('/internal/photos')).json()) {
      const response = await fetch('/internal/photos/'+encodeURIComponent(photo.id)+'/delete',{method:'POST',headers:{[header]:token}});
      if (!response.ok) throw new Error(`Could not remove test photo: ${response.status}`);
    }
    const catalog = await (await fetch('/internal/designs')).json();
    for (const scheme of catalog.schemes) {
      if (!scheme.builtin) await json('/internal/themes/'+encodeURIComponent(scheme.id)+'/delete',null);
      else await json('/internal/themes/'+encodeURIComponent(scheme.id),{enabled:true});
    }
    const response = await fetch('/internal/ui-theme',{method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded',[header]:token},body:'dark=false'});
    if (!response.ok) throw new Error(`Could not reset appearance: ${response.status}`);
  },app.baseline.defaultDesign);
  await page.evaluate(() => localStorage.removeItem('vibedock-theme'));
  await page.reload();
}

export const test = base.extend({
  // One isolated server serves the whole browser suite. Each test still receives a fresh browser context and signs in
  // again, while the expensive Spring Boot start happens once instead of once for every test.
  app: [async ({}, use) => {
    const dir = await mkdtemp(path.join(tmpdir(), 'vibedock-browser-'));
    const port = await freePort();
    const design = {scheme:'midnight',mood:'',weather:null,layout:{bands:[{type:'usage',sources:['codex']},{type:'usage',sources:['claude']},{type:'context',moodLeft:false}]}};
    const device = {identifier:'vibedock-e2e-office',name:'Office',keyHash:'0'.repeat(64),ip:'127.0.0.1',port:9,pairedAt:1,lastPullAt:null,lastPullIp:null,design:null,serverFooter:true};
    await writeFile(path.join(dir,'clients.json'),JSON.stringify({version:3,server:{internalUrl:'http://127.0.0.1:9',externalUrl:'',pollSeconds:30},defaultDesign:design,devices:[device,{...device,identifier:'vibedock-e2e-shelf',name:'Shelf',board:'waveshare-s3-touch-lcd-147',display:'172x320'},
      {...device,identifier:'vibedock-e2e-desk',name:'Desk',board:'waveshare-s3-touch-lcd-154',display:'vibedock-m1'}]}));
    const processHandle = spawn('java', ['-jar',jar,'--server.address=127.0.0.1','--server.port=0',`--vibedock.admin-port=${port}`,'--vibedock.admin-address=127.0.0.1','--vibedock.admin-user=admin',`--vibedock.admin-password=${password}`,'--vibedock.polling=false',`--vibedock.emoji-dir=${path.resolve(serverDir,'../third-party/twemoji/svg')}`,`--vibedock.data-dir=${dir}`,`--vibedock.log-dir=${path.join(dir,'logs')}`,`--vibedock.license-inventory=${path.join(dir,'no-container-inventory.json')}`],{stdio:['ignore','pipe','pipe']});
    let output = '', startupError;
    processHandle.stdout.on('data', chunk => {output += chunk;});
    processHandle.stderr.on('data', chunk => {output += chunk;});
    processHandle.on('error', error => {startupError=error;});
    const baseURL = `http://127.0.0.1:${port}`;
    try {
      await expect.poll(async () => {
        if (startupError) throw startupError;
        if (processHandle.exitCode !== null) throw new Error(`Test server exited: ${output}`);
        try {return (await fetch(baseURL+'/login')).status;} catch {return 0;}
      },{timeout:25_000,message:'Isolated server starts from the packaged JAR'}).toBe(200);
      await use({baseURL,password,dir,baseline:null,serverLog:()=>output});
    } finally {
      const exited = once(processHandle,'exit').catch(()=>{});
      if (processHandle.exitCode===null) processHandle.kill('SIGTERM');
      await Promise.race([exited,new Promise(resolve=>setTimeout(resolve,4000))]);
      if (processHandle.exitCode===null) {processHandle.kill('SIGKILL');await exited;}
      await rm(dir,{recursive:true,force:true});
    }
  }, {scope:'worker'}],
  page: async ({page,app},use,testInfo) => {
    try {
      // Browsers cannot contact provider sign-in, weather services or real devices in this suite.
      await page.context().route('**/*', route => {
        const url = new URL(route.request().url());
        return url.origin===app.baseURL||['data:','blob:'].includes(url.protocol) ? route.continue() : route.abort();
      });
      await page.goto(app.baseURL+'/login');
      await page.getByLabel('Username',{exact:true}).fill('admin');
      await page.getByLabel('Password',{exact:true}).fill(app.password);
      await page.getByRole('button',{name:'Sign in',exact:true}).click();
      await expect(page).toHaveURL(app.baseURL+'/index.html');
      await restoreBaseline(page,app);
      await use(page);
    } finally {
      if (testInfo.status!==testInfo.expectedStatus) await testInfo.attach('isolated-server.log',{body:app.serverLog(),contentType:'text/plain'});
    }
  }
});
export {expect};
export async function editor(page,app) {
  await page.goto(app.baseURL+'/display.html');
  await expect(page.locator('#design-scheme')).toBeEnabled();
  await expect(page.locator('#preview-status')).toContainText('device renderer');
}
