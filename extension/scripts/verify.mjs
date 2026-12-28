#!/usr/bin/env node
// Verifies the extension manifest, referenced files and JavaScript syntax.
// No external dependencies; used by `npm run verify` and CI.
import { execFileSync } from 'node:child_process';
import { existsSync, readFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const src = join(root, 'src');
const fail = (message) => {
  console.error(`verify: ${message}`);
  process.exitCode = 1;
};

function requireFile(relativePath, label) {
  const full = join(src, relativePath);
  if (!existsSync(full)) {
    fail(`${label} is missing: src/${relativePath}`);
    return null;
  }
  return full;
}

let manifest;
try {
  manifest = JSON.parse(readFileSync(join(src, 'manifest.json'), 'utf8'));
} catch (error) {
  fail(`manifest.json is not valid JSON: ${error.message}`);
  process.exit(1);
}

if (manifest.manifest_version !== 3) fail('manifest_version must be 3');
if (!/^\d+\.\d+\.\d+$/.test(manifest.version || '')) fail('version must be x.y.z');
if (!manifest.name) fail('name is required');

const scripts = new Set();
if (manifest.background?.service_worker) {
  const file = requireFile(manifest.background.service_worker, 'service worker');
  if (file) scripts.add(file);
}
if (manifest.background?.scripts) {
  for (const entry of manifest.background.scripts) {
    const file = requireFile(entry, 'background script');
    if (file) scripts.add(file);
  }
}
for (const contentScript of manifest.content_scripts || []) {
  for (const entry of contentScript.js || []) {
    const file = requireFile(entry, 'content script');
    if (file) scripts.add(file);
  }
}
if (manifest.action?.default_popup) {
  const popup = requireFile(manifest.action.default_popup, 'popup page');
  if (popup) {
    const html = readFileSync(popup, 'utf8');
    for (const match of html.matchAll(/<script[^>]+src="([^"]+)"/g)) {
      const script = join(dirname(popup), match[1]);
      if (!existsSync(script)) fail(`popup script is missing: ${match[1]}`);
      else scripts.add(script);
    }
  }
}
for (const size of ['16', '32', '48', '128']) {
  const icon = manifest.icons?.[size];
  if (icon) requireFile(icon, `icon ${size}`);
}

for (const script of scripts) {
  try {
    execFileSync(process.execPath, ['--check', script], { stdio: 'pipe' });
  } catch (error) {
    fail(`syntax error in ${script}: ${error.stderr?.toString().trim() || error.message}`);
  }
}

if (process.exitCode) process.exit(process.exitCode);
console.log(`verify: OK (${scripts.size} script(s), manifest ${manifest.name} ${manifest.version})`);
