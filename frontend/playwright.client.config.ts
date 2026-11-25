import { defineConfig } from '@playwright/test';

export default defineConfig({
  testDir: './e2e',
  testMatch: /client.*\.spec\.ts/,
  timeout: 45_000,
  workers: 1,
  use: {
    baseURL: 'http://localhost:5173',
    browserName: 'chromium',
    actionTimeout: 12_000,
  },
});
