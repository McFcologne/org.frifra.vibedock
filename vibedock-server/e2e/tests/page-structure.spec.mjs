import {test,expect} from './fixtures.mjs';

async function settled(page){
  if(await page.locator('#design-target').count())await expect(page.locator('#design-target')).toBeEnabled();
  await page.locator('[data-tls-pin-action]').evaluateAll(nodes=>nodes.forEach(node=>node.style.visibility='hidden'));
}

test('named pages are the administration entry points',async ({page,app}) => {
  for(const named of ['/index.html','/devices.html','/display.html','/sources.html','/settings.html','/firmware.html','/readme.html','/licenses.html']){
    const response=await page.goto(app.baseURL+named);await page.locator('body').waitFor();await settled(page);
    expect(response?.ok()).toBeTruthy();
    await expect(page).toHaveURL(app.baseURL+named);
  }
});

test('the retired admin route is not an alias',async ({page,app}) => {
  const response=await page.goto(app.baseURL+'/admin');
  expect(response?.status()).toBe(404);
});

test('settings tabs have stable URLs and persist in this browser',async ({page,app}) => {
  await page.goto(app.baseURL+'/settings.html#access');
  await expect(page.locator('[data-tab="access"]')).toHaveClass(/active/);
  await page.locator('[data-tab="display"]').click();
  await expect(page).toHaveURL(app.baseURL+'/settings.html#display');
  await page.reload();
  await expect(page.locator('[data-tab="display"]')).toHaveClass(/active/);
});

test('the visible navigation uses the named page structure',async ({page,app}) => {
  await page.goto(app.baseURL+'/index.html');
  await expect(page.locator('.brand')).toHaveAttribute('href','/index.html');
  await expect(page.getByRole('link',{name:'Overview'})).toHaveAttribute('href','/index.html');
  await expect(page.getByRole('link',{name:'Devices',exact:true})).toHaveAttribute('href','/devices.html');
  await expect(page.getByRole('link',{name:'Display'})).toHaveAttribute('href','/display.html');
  await expect(page.getByRole('link',{name:'Data sources'})).toHaveAttribute('href','/sources.html');
  await expect(page.getByRole('link',{name:'Settings'})).toHaveAttribute('href','/settings.html');
  await expect(page.getByRole('contentinfo').getByRole('link',{name:'Licenses & notices'})).toHaveAttribute('href','/licenses.html');
});
