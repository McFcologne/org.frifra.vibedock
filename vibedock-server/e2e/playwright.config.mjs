import {defineConfig} from '@playwright/test';

export default defineConfig({
  testDir: './tests',
  fullyParallel: true,
  workers: 1,
  forbidOnly: Boolean(process.env.CI),
  retries: 0,
  timeout: 45_000,
  expect: {timeout: 8_000},
  reporter: [['list'], ['html', {open: 'never'}]],
  // The product keeps its navigation transition. Test captures use reduced motion so an outgoing page never overlaps
  // an incoming assertion or screenshot.
  use: {browserName: 'chromium', viewport: {width: 1024, height: 850}, reducedMotion: 'reduce', trace: 'retain-on-failure', screenshot: 'only-on-failure'}
});
