// Cria o projeto Android (se não existir) e aplica: tela deitada, tela sempre ligada,
// modo imersivo (sem barra de status/navegação) e área do notch usada.
import { execSync } from 'node:child_process';
import { existsSync, readFileSync, writeFileSync, cpSync } from 'node:fs';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
if (!existsSync(join(root, 'android'))) execSync('npx cap add android', { cwd: root, stdio: 'inherit' });

// Ícone do app (ícones já redimensionados em icons/res).
cpSync(join(root, 'icons/res'), join(root, 'android/app/src/main/res'), { recursive: true });

const manifestPath = join(root, 'android/app/src/main/AndroidManifest.xml');
let m = readFileSync(manifestPath, 'utf8');
if (!m.includes('android:screenOrientation')) {
  m = m.replace('<activity', '<activity\n            android:screenOrientation="sensorLandscape"');
}
if (!m.includes('ACCESS_NETWORK_STATE')) {
  m = m.replace('</manifest>', '    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />\n</manifest>');
}
writeFileSync(manifestPath, m);

const SHIM = JSON.stringify(readFileSync(join(root, 'scripts/gamepad-shim.js'), 'utf8'));
const mainPath = join(root, 'android/app/src/main/java/com/gabinha/gh3web/MainActivity.java');
if (!existsSync(mainPath)) { console.error('MainActivity.java não encontrado:', mainPath); process.exit(1); }
writeFileSync(mainPath, `package com.gabinha.gh3web;

import android.os.Build;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.widget.LinearLayout;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.webkit.WebSettings;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 28) {
            getWindow().getAttributes().layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        enterImmersive();
        addBackPad();
        addFrets();
    }

    // Único botão na tela (canto inferior direito): funciona como o botão "voltar" de um gamepad
    // (aperta o B de um gamepad virtual). Só aparece depois que a intro termina e o jogo abre.
    private TextView pad;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());

    private void addBackPad() {
        float d = getResources().getDisplayMetrics().density;
        pad = new TextView(this);
        pad.setText("\uD83C\uDFAE");
        pad.setTextSize(24);
        pad.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Color.argb(150, 20, 20, 20));
        bg.setStroke((int) (2 * d), Color.argb(200, 245, 166, 35));
        pad.setBackground(bg);
        pad.setVisibility(View.GONE);
        pad.setOnClickListener(v -> { animateClick(); sendBack(); });
        int size = (int) (60 * d), margin = (int) (20 * d);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size, size, Gravity.BOTTOM | Gravity.END);
        lp.setMargins(0, 0, margin, margin);
        addContentView(pad, lp);
        uiHandler.post(new Runnable() {
            @Override public void run() {
                WebView w = getBridge() != null ? getBridge().getWebView() : null;
                String u = w != null ? w.getUrl() : null;
                boolean game = u != null && u.startsWith("https://") && u.contains("thediaryofchris.net");
                pad.setVisibility(game ? View.VISIBLE : View.GONE);
                if (frets != null) frets.setVisibility(game ? View.VISIBLE : View.GONE);
                if (w != null) setOfflineCache(w);
                if (game && w != null) w.evaluateJavascript(SHIM, null); // gamepad virtual (idempotente)
                uiHandler.postDelayed(this, 500);
            }
        });
    }

    // Modo offline: sem internet usa o que o WebView já guardou em cache (precisa ter aberto o jogo online antes)
    private void setOfflineCache(WebView w) {
        boolean online = false;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            Network n = cm.getActiveNetwork();
            NetworkCapabilities c = n != null ? cm.getNetworkCapabilities(n) : null;
            online = c != null && c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Exception ignored) { online = true; }
        w.getSettings().setCacheMode(online ? WebSettings.LOAD_DEFAULT : WebSettings.LOAD_CACHE_ELSE_NETWORK);
    }

    // Cinco botões de guitarra na tela (verde, vermelho, amarelo, azul, laranja) = teclas 1..5 do teclado.
    // Cada toque vibra (haptic) e a animação afunda o botão. Multi-toque: segura vários ao mesmo tempo.
    private LinearLayout frets;
    private static final String[] FRET_KEY = {"1", "2", "3", "4", "5"};
    private static final String[] FRET_CODE = {"Digit1", "Digit2", "Digit3", "Digit4", "Digit5"};
    private static final int[] FRET_KEYCODE = {49, 50, 51, 52, 53};
    private static final int[] FRET_COLOR = {0xFF22C55E, 0xFFEF4444, 0xFFEAB308, 0xFF3B82F6, 0xFFF97316};

    private void addFrets() {
        float d = getResources().getDisplayMetrics().density;
        frets = new LinearLayout(this);
        frets.setOrientation(LinearLayout.HORIZONTAL);
        frets.setVisibility(View.GONE);
        for (int i = 0; i < 5; i++) {
            final int idx = i;
            View b = new View(this);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor((FRET_COLOR[i] & 0x00FFFFFF) | 0x99000000);
            g.setStroke((int) (3 * d), 0xFFFFFFFF);
            b.setBackground(g);
            b.setOnTouchListener((v, ev) -> {
                int a = ev.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    v.animate().cancel();
                    v.animate().scaleX(0.82f).scaleY(0.82f).setDuration(40).start();
                    g.setColor(FRET_COLOR[idx]);
                    fretKey(idx, true);
                } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    v.animate().cancel();
                    v.animate().scaleX(1f).scaleY(1f).setDuration(160)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(3f)).start();
                    g.setColor((FRET_COLOR[idx] & 0x00FFFFFF) | 0x99000000);
                    fretKey(idx, false);
                }
                return true;
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((int) (62 * d), (int) (62 * d));
            lp.setMargins((int) (6 * d), 0, (int) (6 * d), 0);
            frets.addView(b, lp);
        }
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
        flp.setMargins((int) (16 * d), 0, 0, (int) (14 * d));
        addContentView(frets, flp);
    }

    private void fretKey(int i, boolean down) {
        WebView w = getBridge().getWebView();
        w.evaluateJavascript(SHIM + ";window.__gh3pad.key('" + FRET_KEY[i] + "','" + FRET_CODE[i] + "'," + FRET_KEYCODE[i] + "," + down + ");", null);
    }

    private static final String SHIM = ${SHIM};

    private void animateClick() {
        pad.animate().cancel();
        pad.setScaleX(1f); pad.setScaleY(1f);
        pad.animate().scaleX(0.78f).scaleY(0.78f).setDuration(70).withEndAction(() ->
            pad.animate().scaleX(1f).scaleY(1f).setDuration(220)
                .setInterpolator(new android.view.animation.OvershootInterpolator(3f)).start()).start();
        GradientDrawable g = (GradientDrawable) pad.getBackground();
        g.setColor(Color.argb(230, 245, 166, 35));
        uiHandler.postDelayed(() -> g.setColor(Color.argb(150, 20, 20, 20)), 180);
    }

    // Aperta o botão B (voltar) do gamepad virtual que o site enxerga como controle conectado
    private void sendBack() {
        WebView w = getBridge().getWebView();
        w.evaluateJavascript(SHIM + ";window.__gh3pad.press(1,200);", null);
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
