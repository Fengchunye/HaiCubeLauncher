#!/usr/bin/env node
/**
 * Publish a built Android APK to the HCL server's static downloads and update
 * the native update manifest.
 *
 * Usage:
 *   npm run publish:android -- \
 *     --apk android/app/build/outputs/apk/debug/app-debug.apk \
 *     --version-code 1 --version-name 1.0.0 --notes "首个版本"
 *
 * The manifest is served by GET /api/app/android and the APK by
 * /downloads/HaiCubeLauncher.apk. The file name carries no version number;
 * the version stays in the manifest and release tag.
 */
import { createHash } from 'node:crypto';
import {
  chmodSync,
  copyFileSync,
  existsSync,
  mkdirSync,
  readFileSync,
  statSync,
  writeFileSync,
} from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = path.resolve(fileURLToPath(new URL('.', import.meta.url)), '..');
const PUBLIC_DIR = path.join(ROOT, 'public');
const DOWNLOADS_DIR = path.join(PUBLIC_DIR, 'downloads');
const MANIFEST_FILE = path.join(PUBLIC_DIR, 'android-release.json');

function printHelp() {
  console.log(`HCL publish-android

Usage:
  npm run publish:android -- --apk <file> --version-code <n> --version-name <x.y.z> [options]

Required:
  --apk <path>            Built APK file (relative to the repository root or absolute)
  --version-code <n>      Positive integer matching versionCode in the APK
  --version-name <text>   Version name matching the APK (for example 1.0.0)

Options:
  --title <text>          Release title (default "HaiCubeLauncher <versionName>")
  --notes <text>          Release note; repeat for multiple notes
  --notes-file <path>     Read release notes from a UTF-8 text file (one per line)
  --min-version-code <n>  Optional minimum version allowed to update in-app
  --github-apk-url <url>  Override the default GitHub Releases APK URL
  --help                  Show this help
`);
}

function parseArgs(argv) {
  const options = {
    apk: '',
    versionCode: '',
    versionName: '',
    title: '',
    notes: [],
    notesFile: '',
    minVersionCode: '',
    githubApkUrl: '',
    help: false,
  };
  for (let index = 0; index < argv.length; index += 1) {
    const argument = argv[index];
    const next = () => {
      index += 1;
      if (index >= argv.length) throw new Error(`Missing value for ${argument}`);
      return argv[index];
    };
    if (argument === '--help' || argument === '-h') options.help = true;
    else if (argument === '--apk') options.apk = next();
    else if (argument === '--version-code') options.versionCode = next();
    else if (argument === '--version-name') options.versionName = next();
    else if (argument === '--title') options.title = next();
    else if (argument === '--notes') options.notes.push(next());
    else if (argument === '--notes-file') options.notesFile = next();
    else if (argument === '--min-version-code') options.minVersionCode = next();
    else if (argument === '--github-apk-url') options.githubApkUrl = next();
    else throw new Error(`Unknown option: ${argument}`);
  }
  return options;
}

function main() {
  const options = parseArgs(process.argv.slice(2));
  if (options.help) {
    printHelp();
    return;
  }
  if (!options.apk) throw new Error("--apk is required");
  const apkPath = path.resolve(ROOT, options.apk);
  if (!existsSync(apkPath) || !statSync(apkPath).isFile()) {
    throw new Error(`APK not found: ${apkPath}`);
  }
  const versionCode = Number(options.versionCode);
  if (!Number.isInteger(versionCode) || versionCode <= 0) {
    throw new Error("--version-code must be a positive integer");
  }
  const versionName = String(options.versionName || "").trim();
  if (!versionName) throw new Error("--version-name is required");
  const minVersionCode = options.minVersionCode ? Number(options.minVersionCode) : null;
  if (minVersionCode !== null && (!Number.isInteger(minVersionCode) || minVersionCode <= 0)) {
    throw new Error("--min-version-code must be a positive integer");
  }

  const notes = [...options.notes];
  if (options.notesFile) {
    const notesPath = path.resolve(ROOT, options.notesFile);
    for (const line of readFileSync(notesPath, "utf8").split(/\r?\n/)) {
      const note = line.trim().replace(/^[-*]\s+/, "");
      if (note) notes.push(note);
    }
  }
  const cleanedNotes = notes
    .map((note) => String(note).trim().slice(0, 400))
    .filter(Boolean)
    .slice(0, 24);
  if (cleanedNotes.length === 0) cleanedNotes.push("常规改进与修复");

  const apk = readFileSync(apkPath);
  const sha256 = createHash("sha256").update(apk).digest("hex");
  mkdirSync(DOWNLOADS_DIR, { recursive: true });
  const fileName = "HaiCubeLauncher.apk";
  const target = path.join(DOWNLOADS_DIR, fileName);
  if (existsSync(target)) {
    try { chmodSync(target, 0o666); } catch {}
  }
  copyFileSync(apkPath, target);
  try { chmodSync(target, 0o666); } catch {}
  const githubApkUrl = String(options.githubApkUrl || "").trim()
    || `https://github.com/Fengchunye/HaiCubeLauncher/releases/download/v${encodeURIComponent(versionName)}/HaiCubeLauncher.apk`;

  const manifest = {
    available: true,
    versionCode,
    versionName,
    title: String(options.title || `HaiCubeLauncher ${versionName}`).trim().slice(0, 120),
    apkUrl: `/downloads/${fileName}`,
    sha256,
    size: apk.length,
    publishedAt: new Date().toISOString(),
    minVersionCode,
    notes: cleanedNotes,
    githubApkUrl,
  };
  writeFileSync(MANIFEST_FILE, `${JSON.stringify(manifest, null, 2)}\n`, "utf8");
  console.log(`[publish-android] Published v${versionName} (versionCode ${versionCode})`);
  console.log(`[publish-android] APK: ${path.relative(ROOT, target)} (${apk.length} bytes)`);
  console.log(`[publish-android] SHA-256: ${sha256}`);
  console.log(`[publish-android] Manifest: ${path.relative(ROOT, MANIFEST_FILE)}`);
  console.log("[publish-android] Served by GET /api/app/android and GET /downloads/<file>.");
}

try {
  main();
} catch (error) {
  console.error(`[publish-android] ${error.message}`);
  process.exitCode = 1;
}
