#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DIST_DIR="$ROOT_DIR/dist"

if [[ ! -f "$DIST_DIR/p26-touchd" || ! -f "$DIST_DIR/P26TouchSuite.apk" ]]; then
    "$ROOT_DIR/scripts/build.sh"
fi

echo "==> Installation de P26TouchSuite.apk v3.6.0 sur le Zinwa P26..."
adb install -r "$DIST_DIR/P26TouchSuite.apk"

echo "==> Déploiement et démarrage confirmé de p26-touchd v3.6.0 (authentification mutuelle SHA-256 + UID)..."
adb push "$DIST_DIR/p26-touchd" /data/local/tmp/p26-touchd
adb shell "chmod 755 /data/local/tmp/p26-touchd && APP_UID=\$(cmd package list packages -U com.zinwa.p26touch 2>/dev/null | sed -n 's/.*uid:\([0-9][0-9]*\).*/\1/p' | head -n 1) && /data/local/tmp/p26-touchd --daemon --app-uid \"\${APP_UID:-0}\""

echo "==> Ouverture du tableau de bord P26 TouchSuite v3.6.0..."
adb shell am start -n com.zinwa.p26touch/.MainActivity

echo "==> Activation du clavier P26 Touch IME, du service contextuel SpeedKeys & de la tuile Quick Settings..."
adb shell "ime enable com.zinwa.p26touch/.P26InputMethodService && ime set com.zinwa.p26touch/.P26InputMethodService && settings put secure show_ime_with_hard_keyboard 1 && settings put secure selected_spell_checker com.zinwa.p26touch/.P26SpellCheckerService && settings put secure selected_spell_checker_subtype 0"
adb shell "CUR=\$(settings get secure enabled_accessibility_services); SVC='com.zinwa.p26touch/com.zinwa.p26touch.P26AccessibilityService'; case \"\$CUR\" in *\"\$SVC\"*) ;; null|'') settings put secure enabled_accessibility_services \"\$SVC\" ;; *) settings put secure enabled_accessibility_services \"\$CUR:\$SVC\" ;; esac; settings put secure accessibility_enabled 1"
adb shell "cmd statusbar add-tile com.zinwa.p26touch/.P26TileService 2>/dev/null || true"

echo "==> Vérification du daemon v3.6.0 en cours d'exécution :"
adb shell "cat /data/local/tmp/p26_touchd.log; ps -A | grep p26-touchd"
