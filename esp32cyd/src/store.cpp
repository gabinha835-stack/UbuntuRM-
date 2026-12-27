#include "dayos.h"
#include <Preferences.h>

Settings S;
static Preferences pr;

void storeLoad() {
    pr.begin("dayos", true);
    S.launcher = pr.getUChar("launcher", 3);   // One UI é o padrão
    S.glass = pr.getUChar("glass", 45);
    S.bright = pr.getUChar("bright", 85);
    S.wall = pr.getUChar("wall", 0);
    S.invert = pr.getBool("invert", false);
    S.flip = pr.getBool("flip", false);
    S.ssid = pr.getString("ssid", "");
    S.pass = pr.getString("pass", "");
    S.bubbleBest = pr.getInt("bbest", 0);
    S.setupDone = pr.getBool("setup", false);
    S.autoBright = pr.getBool("abright", false);
    S.ldrInv = pr.getBool("ldrinv", true);
    S.touchCal = pr.getBool("tcal", false);
    S.swapXY = pr.getInt("tswap", 0);
    S.xa = pr.getFloat("txa", 0); S.xk = pr.getFloat("txk", 0);
    S.ya = pr.getFloat("tya", 0); S.yk = pr.getFloat("tyk", 0);
    pr.end();
    if (S.launcher > 3) S.launcher = 0;
    if (S.wall > 3) S.wall = 0;
    if (S.bright < 5) S.bright = 5;
}

void storeSave() {
    pr.begin("dayos", false);
    pr.putUChar("launcher", S.launcher);
    pr.putUChar("glass", S.glass);
    pr.putUChar("bright", S.bright);
    pr.putUChar("wall", S.wall);
    pr.putBool("invert", S.invert);
    pr.putBool("flip", S.flip);
    pr.putString("ssid", S.ssid);
    pr.putString("pass", S.pass);
    pr.putInt("bbest", S.bubbleBest);
    pr.putBool("setup", S.setupDone);
    pr.putBool("abright", S.autoBright);
    pr.putBool("ldrinv", S.ldrInv);
    pr.putBool("tcal", S.touchCal);
    pr.putInt("tswap", S.swapXY);
    pr.putFloat("txa", S.xa); pr.putFloat("txk", S.xk);
    pr.putFloat("tya", S.ya); pr.putFloat("tyk", S.yk);
    pr.end();
}
