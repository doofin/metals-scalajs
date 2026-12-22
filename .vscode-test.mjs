import { defineConfig } from '@vscode/test-cli';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const workspaceRoot = path.dirname(fileURLToPath(import.meta.url));
export default defineConfig({
  files: 'out/test/**/*.test.js',
  version: '1.147.0', // fix VS Code version
  workspaceFolder: path.join(workspaceRoot, 'test-fixtures', 'metals-mvp'),
  launchArgs: [
    '--disable-telemetry',
    '--disable-gpu',
    '--hidden-window', // Keeps the test instance hidden or minimized off-screen
    '--disable-extensions' // Disables other installed extensions that trigger background telemetry/auth checks
  ],
  mocha: {
    timeout: 180000
  }
});

