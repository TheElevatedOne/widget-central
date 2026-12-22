#!/usr/bin/env bash
# Helper for testing Widget Central on an Android Studio emulator (or any adb device).
# Usage: scripts/emulator-test.sh install|setup|scenarios|shot NAME|reset
set -euo pipefail

PKG=red.elevated.widgetcentral
LISTENER="$PKG/$PKG.LiveUpdateService"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ADB="${ADB:-adb}"

adbsh() { "$ADB" shell "$@"; }
pause() { read -r -p "  → $1 — press Enter to continue " _; }

cmd_install() {
    (cd "$ROOT" && flutter build apk --release)
    "$ADB" install -r "$ROOT/build/app/outputs/flutter-apk/app-release.apk"
    adbsh am start -n "$PKG/.MainActivity"
}

cmd_setup() {
    echo "Granting notification access (live updates + music)…"
    adbsh cmd notification allow_listener "$LISTENER"
    echo "Granting location…"
    adbsh pm grant "$PKG" android.permission.ACCESS_COARSE_LOCATION
    adbsh pm grant "$PKG" android.permission.ACCESS_FINE_LOCATION
    adbsh pm grant "$PKG" android.permission.ACCESS_BACKGROUND_LOCATION || true
    echo "Setting an emulator GPS fix (Bratislava)…"
    "$ADB" emu geo fix 17.1077 48.1486 || echo "  (not an emulator, skipped geo fix)"
    echo "Done. Now add the widget: in the app tap the add-to-home-screen button (top right),"
    echo "or long-press the home screen → Widgets → Widget Central."
    echo "The first weather fetch starts when the widget is added (or tap ↻ on it)."
}

# `cmd media_session volume --set` is ignored on recent emulator images: step with the volume keys
# (down to 0 first, then up N steps; each step is one index of the 0..15 media stream).
volume() {
    local i
    for i in $(seq 1 16); do adbsh input keyevent KEYCODE_VOLUME_DOWN; done
    for i in $(seq 1 "$1"); do adbsh input keyevent KEYCODE_VOLUME_UP; done
    adbsh input keyevent KEYCODE_BACK # close the volume panel
}

cmd_scenarios() {
    echo "1) Clock ticking (JetBrains Mono, redrawn every second)"; pause "check hh:mm:ss updates every second"

    echo "2) Battery 42 %, unplugged"
    adbsh dumpsys battery unplug; adbsh dumpsys battery set level 42
    pause "battery_3_dn icon, time '--' or an estimate"

    echo "3) Charging"
    adbsh dumpsys battery set ac 1; adbsh dumpsys battery set status 2
    pause "battery_3_up icon"

    echo "4) Full"
    adbsh dumpsys battery set level 100
    pause "battery_7_full icon"
    adbsh dumpsys battery reset

    echo "5) Brightness manual 64 → 25 %, then auto"
    adbsh settings put system screen_brightness_mode 0
    adbsh settings put system screen_brightness 64
    pause "25 %, brightness_1 icon"
    adbsh settings put system screen_brightness_mode 1
    pause "auto-brightness icon"
    adbsh settings put system screen_brightness_mode 0

    echo "6) Media volume 0 / 5 / 15"
    for v in 0 5 15; do volume "$v"; pause "media volume index $v"; done

    echo "8) Alarm in 9 h (accent colour) via the Clock app"
    local h m
    h=$(( ( $(date +%-H) + 9 ) % 24 )); m=$(date +%-M)
    adbsh am start -a android.intent.action.SET_ALARM \
        --ei android.intent.extra.alarm.HOUR "$h" --ei android.intent.extra.alarm.MINUTES "$m" \
        --ez android.intent.extra.alarm.SKIP_UI true >/dev/null
    adbsh input keyevent KEYCODE_HOME
    pause "date panel widened, alarm in accent colour"

    echo "8b) Alarm in 3 h (red mix)"
    h=$(( ( $(date +%-H) + 3 ) % 24 ))
    adbsh am start -a android.intent.action.SET_ALARM \
        --ei android.intent.extra.alarm.HOUR "$h" --ei android.intent.extra.alarm.MINUTES "$m" \
        --ez android.intent.extra.alarm.SKIP_UI true >/dev/null
    adbsh input keyevent KEYCODE_HOME
    pause "alarm text/icon red-ish (delete both alarms in the Clock app for scenario 9)"

    echo "10) Music: open Chrome and play any audio/video, then return home"
    pause "title/artist/cover, position ticking, buttons work"
    adbsh cmd media_session dispatch pause >/dev/null 2>&1 || true
    pause "paused: play icon shown, position stopped"

    # The widget buttons use a non-exported receiver, so these two are tapped by hand.
    echo "12) Weather: tap the ↻ button on the widget"
    pause "weather fields filled (needs internet)"

    echo "13) Tap the eye button"
    pause "only the eye button remains (50 % alpha); tap it again to bring the panels back"

    echo "20) Clock without notification access (ClockService)"
    adbsh cmd notification disallow_listener "$LISTENER"
    sleep 2
    adbsh dumpsys activity services "$PKG" | grep -q ClockService && echo "  ClockService running" || echo "  ClockService NOT running (open the app once)"
    pause "the clock still ticks every second"
    adbsh cmd notification allow_listener "$LISTENER"

    echo "Remaining manual checks: ringer modes (7), wallpaper change (15), resize (16), rotation (17), taps (18),"
    echo "the configuration app (21) and a reboot (22)."
}

cmd_shot() {
    mkdir -p "$ROOT/screenshots"
    "$ADB" exec-out screencap -p > "$ROOT/screenshots/${1:-shot}.png"
    echo "saved screenshots/${1:-shot}.png"
}

cmd_reset() {
    adbsh dumpsys battery reset
    adbsh settings put system screen_brightness_mode 1
}

case "${1:-}" in
    install) cmd_install ;;
    setup) cmd_setup ;;
    scenarios) cmd_scenarios ;;
    shot) cmd_shot "${2:-}" ;;
    reset) cmd_reset ;;
    *) echo "usage: $0 install|setup|scenarios|shot NAME|reset"; exit 1 ;;
esac
