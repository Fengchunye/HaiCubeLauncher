#!/usr/bin/env node
/**
 * Publish a built single-file Windows EXE to the HCL server's static downloads and update
 * the Windows update manifest. The optional portable ZIP is an internal update payload
 * for existing clients and is not uploaded to GitHub Releases by this script.
 *
 * Usage:
 *   npm run publish:windows -- \
 *     --exe desktop/dist/HaiCubeLauncher-2.2.0-windows-x64.exe \
 *     --portable-zip desktop/app/build/compose/binaries/main/app/HaiCubeLauncher-2.2.0-windows-x64-portable.zip \
 *     --version-code 55 --version-name 2.2.0 --notes "Windows 单文件版"
 */
import { createHash } from "node:crypto";
import {
  chmodSync,
  copyFileSync,
  existsSync,
  mkdirSync,
  readFileSync,
  statSync,
  writeFileSync,
} from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const ROOT = path.resolve(fileURLToPath(new URL(".", import.meta.url)), "..");
const PUBLIC_DIR = path.join(ROOT, "public");
const DOWNLOADS_DIR = path.join(PUBLIC_DIR, "downloads");
const MANIFEST_FILE = path.join(PUBLIC_DIR, "windows-release.json");

function printHelp() {
  console.log(`HaiCubeLauncher publish-windows

Usage:
  npm run publish:windows -- --exe <file> --version-code <n> --version-name <x.y.z> [options]

Required:
  --exe <path>            Built single-file EXE (relative to the repository root or absolute)
  --version-code <n>      Positive integer matching the app's update version code
  --version-name <text>   Version name matching the app (for example 2.0.17)

Options:
  --title <text>          Release title (default "HaiCubeLauncher <versionName>")
  --notes <text>          Release note; repeat for multiple notes
  --notes-file <path>     Read release notes from a UTF-8 text file (one per line)
  --min-version-code <n>  Optional minimum version allowed to update
  --github-exe-url <url>  Override the default GitHub Releases EXE URL
  --portable-zip <path>   Internal engine update ZIP for 2.0.15+ clients (server only)
  --github-portable-url <url>  Optional GitHub Releases URL for the portable ZIP
  --help                  Show this help
`);
}

function parseArgs(argv) {
  const options = {
    exe: "",
    versionCode: "",
    versionName: "",
    title: "",
    notes: [],
    notesFile: "",
    minVersionCode: "",
    githubExeUrl: "",
    portableZip: "",
    githubPortableUrl: "",
    help: false,
  };
  for (let index = 0; index < argv.length; index += 1) {
    const argument = argv[index];
    const next = () => {
      index += 1;
      if (index >= argv.length) throw new Error(`Missing value for ${argument}`);
      return argv[index];
    };
    if (argument === "--help" || argument === "-h") options.help = true;
    else if (argument === "--exe") options.exe = next();
    else if (argument === "--version-code") options.versionCode = next();
    else if (argument === "--version-name") options.versionName = next();
    else if (argument === "--title") options.title = next();
    else if (argument === "--notes") options.notes.push(next());
    else if (argument === "--notes-file") options.notesFile = next();
    else if (argument === "--min-version-code") options.minVersionCode = next();
    else if (argument === "--github-exe-url") options.githubExeUrl = next();
    else if (argument === "--portable-zip") options.portableZip = next();
    else if (argument === "--github-portable-url") options.githubPortableUrl = next();
    else throw new Error(`Unknown option: ${argument}`);
  }
  return options;
}

function safeName(value) {
  return String(value).replace(/[^0-9A-Za-z._-]/g, "-");
}

function main() {
  const options = parseArgs(process.argv.slice(2));
  if (options.help) {
    printHelp();
    return;
  }
  if (!options.exe) throw new Error("--exe is required");
  const exePath = path.resolve(ROOT, options.exe);
  if (!existsSync(exePath) || !statSync(exePath).isFile()) {
    throw new Error(`EXE not found: ${exePath}`);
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

  const bytes = readFileSync(exePath);
  const sha256 = createHash("sha256").update(bytes).digest("hex");
  mkdirSync(DOWNLOADS_DIR, { recursive: true });
  const fileName = `HaiCubeLauncher-${safeName(versionName)}-windows-x64.exe`;
  const target = path.join(DOWNLOADS_DIR, fileName);
  if (existsSync(target)) {
    try { chmodSync(target, 0o666); } catch {}
  }
  copyFileSync(exePath, target);
  try { chmodSync(target, 0o666); } catch {}
  const githubExeUrl = String(options.githubExeUrl || "").trim()
    || `https://github.com/Fengchunye/HaiCubeLauncher/releases/download/v${encodeURIComponent(versionName)}/${encodeURIComponent(fileName)}`;
  let portable = null;
  if (options.portableZip) {
    const portablePath = path.resolve(ROOT, options.portableZip);
    if (!existsSync(portablePath) || !statSync(portablePath).isFile()) {
      throw new Error(`Portable ZIP not found: ${portablePath}`);
    }
    const portableBytes = readFileSync(portablePath);
    const portableSha256 = createHash("sha256").update(portableBytes).digest("hex");
    const portableFileName = `HaiCubeLauncher-${safeName(versionName)}-windows-x64-portable.zip`;
    const portableTarget = path.join(DOWNLOADS_DIR, portableFileName);
    if (existsSync(portableTarget)) {
      try { chmodSync(portableTarget, 0o666); } catch {}
    }
    copyFileSync(portablePath, portableTarget);
    try { chmodSync(portableTarget, 0o666); } catch {}
    portable = {
      portableUrl: `/downloads/${portableFileName}`,
      portableSha256,
      portableSize: portableBytes.length,
      portableTarget,
    };
  } else {
    console.warn("[publish-windows] WARNING: no --portable-zip supplied; in-app engine updates will not be available.");
  }
  const githubPortableUrl = String(options.githubPortableUrl || "").trim();

  const manifest = {
    available: true,
    versionCode,
    versionName,
    title: String(options.title || `HaiCubeLauncher ${versionName}`).trim().slice(0, 120),
    exeUrl: `/downloads/${fileName}`,
    sha256,
    size: bytes.length,
    publishedAt: new Date().toISOString(),
    minVersionCode,
    notes: cleanedNotes,
    githubExeUrl,
    ...(portable ? {
      portableUrl: portable.portableUrl,
      portableSha256: portable.portableSha256,
      portableSize: portable.portableSize,
      ...(githubPortableUrl ? { githubPortableUrl } : {}),
    } : {}),
  };
  writeFileSync(MANIFEST_FILE, `${JSON.stringify(manifest, null, 2)}\n`, "utf8");
  console.log(`[publish-windows] Published v${versionName} (versionCode ${versionCode})`);
  console.log(`[publish-windows] EXE: ${path.relative(ROOT, target)} (${bytes.length} bytes)`);
  console.log(`[publish-windows] SHA-256: ${sha256}`);
  if (portable) {
    console.log(`[publish-windows] Portable ZIP: ${path.relative(ROOT, portable.portableTarget)} (${portable.portableSize} bytes)`);
    console.log(`[publish-windows] Portable SHA-256: ${portable.portableSha256}`);
  }
  console.log(`[publish-windows] Manifest: ${path.relative(ROOT, MANIFEST_FILE)}`);
  console.log("[publish-windows] Served by GET /api/app/windows and GET /downloads/<file>.");
}

try {
  main();
} catch (error) {
  console.error(`[publish-windows] ${error.message}`);
  process.exitCode = 1;
}
