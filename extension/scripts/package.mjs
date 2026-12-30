#!/usr/bin/env node
// Builds separate browser packages from extension/src:
//   dist/chrome/   -> Manifest V3 service worker build for Chrome, Edge, Brave
//   dist/firefox/  -> Manifest V3 event-page build for Firefox (background.scripts)
// and zips each folder into dist/pakgrab-extension-<browser>.zip.
// No external npm dependencies. Uses `zip` when available, otherwise `tar`
// (bsdtar on Windows 10+ supports -a for .zip archives).
import { spawnSync } from 'node:child_process';
import { cpSync, existsSync, mkdirSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const src = join(root, 'src');
const dist = join(root, 'dist');

const manifest = JSON.parse(readFileSync(join(src, 'manifest.json'), 'utf8'));

mkdirSync(dist, { recursive: true });

function buildVariant(name, transformManifest) {
  const outDir = join(dist, name);
  rmSync(outDir, { recursive: true, force: true });
  cpSync(src, outDir, { recursive: true });
  const variant = structuredClone(manifest);
  transformManifest(variant);
  writeFileSync(join(outDir, 'manifest.json'), `${JSON.stringify(variant, null, 2)}\n`);
  return outDir;
}

function zipDirectory(dir, zipPath) {
  rmSync(zipPath, { force: true });
  const entries = readdirSync(dir);
  let result = spawnSync('zip', ['-qr', zipPath, ...entries], { cwd: dir, stdio: 'pipe' });
  if (result.error && result.error.code === 'ENOENT') {
    result = spawnSync('tar', ['-a', '-c', '-f', zipPath, '-C', dir, ...entries], { stdio: 'pipe' });
  }
  if (result.error) throw result.error;
  if (result.status !== 0) {
    throw new Error(`Could not create ${zipPath}: ${result.stderr?.toString().trim() || result.status}`);
  }
  if (!existsSync(zipPath)) throw new Error(`Zip was not created: ${zipPath}`);
}

const chromeDir = buildVariant('chrome', (m) => {
  // Chrome/Edge/Brave use the service worker. Drop Firefox-only keys.
  delete m.browser_specific_settings;
  m.background = { service_worker: 'background.js' };
});

const firefoxDir = buildVariant('firefox', (m) => {
  // Firefox MV3 uses an event page (background.scripts). The fixed Chrome
  // manifest `key` is not needed there; Firefox identifies the add-on with
  // browser_specific_settings.gecko.id.
  delete m.key;
  m.background = { scripts: ['background.js'] };
});

const chromeZip = join(dist, 'pakgrab-extension-chrome.zip');
const firefoxZip = join(dist, 'pakgrab-extension-firefox.zip');
zipDirectory(chromeDir, chromeZip);
zipDirectory(firefoxDir, firefoxZip);

console.log(`Chrome/Edge/Brave package: ${chromeZip}`);
console.log(`Firefox package:           ${firefoxZip}`);
