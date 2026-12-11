// Cria o projeto Android (se ainda não existir) e aplica os ajustes do UbuntuRM:
//  - permissão de câmera (fundo de Realidade Mista + MediaPipe)
//  - tela sempre deitada (landscape) e sempre ligada
//  - modo imersivo (sem barras do sistema)
// Pode ser rodado várias vezes: os ajustes são idempotentes.
import { execSync } from 'node:child_process';
import { existsSync, readFileSync, writeFileSync } from 'node:fs';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const run = (cmd) => execSync(cmd, { cwd: root, stdio: 'inherit' });

if (!existsSync(join(root, 'android'))) run('npx cap add android');

// ---- AndroidManifest.xml ----
const manifestPath = join(root, 'android/app/src/main/AndroidManifest.xml');
let m = readFileSync(manifestPath, 'utf8');

const addBeforeApplication = (line) => {
  if (!m.includes(line.trim())) m = m.replace('<application', `${line}\n    <application`);
};
addBeforeApplication('    <uses-permission android:name="android.permission.CAMERA" />');
addBeforeApplication('    <uses-feature android:name="android.hardware.camera" android:required="false" />');
addBeforeApplication('    <uses-feature android:name="android.hardware.sensor.gyroscope" android:required="false" />');

if (!m.includes('android:screenOrientation')) {
  m = m.replace('<activity', '<activity\n            android:screenOrientation="sensorLandscape"');
}
writeFileSync(manifestPath, m);

// ---- MainActivity.java: imersivo + tela ligada ----
const javaDir = join(root, 'android/app/src/main/java/com/gabinha/ubunturm');
const mainPath = join(javaDir, 'MainActivity.java');
if (!existsSync(mainPath)) {
  console.error('MainActivity.java não encontrado em', mainPath);
  process.exit(1);
}
writeFileSync(mainPath, `package com.gabinha.ubunturm;

import android.os.Bundle;
import android.view.WindowManager;

import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        enterImmersive();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) enterImmersive();
    }

    private void enterImmersive() {
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        WindowInsetsControllerCompat controller =
            WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.hide(WindowInsetsCompat.Type.systemBars());
        controller.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
    }
}
`);
console.log('Android configurado.');
