// check-android-allowlist.mjs — B73: the Android app's
// permission surface and dependency groups are an allow-list.
// A new permission or a new dependency group fails this check
// until a builder adds it here with a reason, so the surface
// grows by decision, not by drift. See apps/android/MASVS.md.
import { readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const failures = [];

// Permission -> why the wallet needs it.
const ALLOWED_PERMISSIONS = new Map([
  ['android.permission.INTERNET', 'chain data and price requests'],
  ['android.permission.VIBRATE', 'haptic confirmation feedback'],
  ['android.permission.CAMERA', 'QR scanning for addresses/requests'],
  ['android.permission.POST_NOTIFICATIONS', 'payment-settled notices'],
  [
    'android.permission.DETECT_SCREEN_CAPTURE',
    'warn when a sensitive screen is captured',
  ],
]);

const manifest = readFileSync(
  join(root, 'apps/android/app/src/main/AndroidManifest.xml'),
  'utf8',
);
const permissions = [
  ...manifest.matchAll(/uses-permission[^>]*android:name="([^"]+)"/g),
].map((match) => match[1]);
for (const permission of permissions) {
  if (!ALLOWED_PERMISSIONS.has(permission)) {
    failures.push(`permission not on the allow-list: ${permission}`);
  }
}

// Dependency groups allowed in the version catalogue. A new
// group means a new supplier in the signing app: review it,
// then extend this list in the same change.
const ALLOWED_GROUPS = [
  'androidx.',
  'com.google.',
  'com.squareup.',
  'io.coil-kt',
  'org.jetbrains',
  'org.bouncycastle',
  'com.journeyapps',
  'io.github.g0dkar',
  'junit',
  'org.robolectric',
  'org.json',
  'com.google.protobuf',
  'wallet.core',
];
const catalogue = readFileSync(
  join(root, 'apps/android/gradle/libs.versions.toml'),
  'utf8',
);
const modules = [
  ...catalogue.matchAll(/group\s*=\s*"([^"]+)"/g),
].map((match) => match[1]);
for (const moduleName of modules) {
  if (!ALLOWED_GROUPS.some((prefix) => moduleName.startsWith(prefix))) {
    failures.push(`dependency group not on the allow-list: ${moduleName}`);
  }
}

if (failures.length > 0) {
  console.error(`check-android-allowlist: ${failures.length} failure(s)`);
  for (const failure of failures) console.error(`- ${failure}`);
  process.exit(1);
}
console.log(
  `check-android-allowlist: ${permissions.length} permissions, ` +
    `${modules.length} catalogue modules, all allow-listed`,
);
