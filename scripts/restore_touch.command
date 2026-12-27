#!/bin/bash
# Manual recovery after a reboot. No APK installation, system settings or background job.
set -euo pipefail
export PATH="/opt/homebrew/bin:/usr/local/bin:$HOME/Library/Android/sdk/platform-tools:$PATH"
here="$(cd "$(dirname "$0")/.." && pwd)"
fail() { printf '%s\n' "$*" >&2; exit 1; }
command -v adb >/dev/null || fail "ADB introuvable. Installer les outils Android platform-tools."
device_args=(-d)
if [[ -n "${ANDROID_SERIAL:-}" ]]; then device_args=(-s "$ANDROID_SERIAL"); fi
phone() { adb "${device_args[@]}" "$@"; }
[[ "$(phone shell getprop ro.product.device)" == P26 ]] || fail "Connecter le P26 par USB et autoriser ADB."
ime="$(phone shell settings get secure default_input_method)"
[[ "$ime" == com.zinwa.p26touch/* ]] || fail "Sélectionner le clavier TouchSuite sur le P26."
app_uid="$(phone shell cmd package list packages -U com.zinwa.p26touch | sed -n 's/^package:com\.zinwa\.p26touch uid:\([0-9][0-9]*\)$/\1/p')"
[[ "$app_uid" =~ ^[0-9]+$ ]] || fail "Installation de TouchSuite introuvable."
daemon=/data/local/tmp/p26-touchd
ready() {
    phone shell 'pidof p26-touchd >/dev/null && dumpsys input | grep "Device [0-9]*: p26-virtual-kbd" >/dev/null'
}
if ready; then echo "Le service tactile du P26 fonctionne déjà."; exit 0; fi
if phone shell 'pidof p26-touchd >/dev/null'; then
    fail "Un service est actif mais le clavier virtuel est indisponible. Vérifier TouchSuite."
fi
[[ -f "$here/dist/p26-touchd" && -f "$here/dist/P26TouchSuite.apk" ]] || fail "Fichiers de compilation introuvables dans dist."
installed="$(phone shell 'p=$(pm path com.zinwa.p26touch | sed -n "1s/^package://p"); sha256sum "$p"' | awk '{print $1}')"
[[ "$installed" == "$(shasum -a 256 "$here/dist/P26TouchSuite.apk" | awk '{print $1}')" ]] || fail "L’APK du téléphone diffère de la version locale. Aucun changement."
expected="$(shasum -a 256 "$here/dist/p26-touchd" | awk '{print $1}')"
current="$(phone shell 'if test -f /data/local/tmp/p26-touchd; then sha256sum /data/local/tmp/p26-touchd; fi' | awk '{print $1}')"
if [[ "$expected" != "$current" ]]; then
    temp="$(phone shell 'mktemp /data/local/tmp/p26-touchd.XXXXXXXX')"
    [[ "$temp" =~ ^/data/local/tmp/p26-touchd\.[a-zA-Z0-9]+$ ]] || fail "Fichier de transfert indisponible."
    trap 'phone shell "rm -f $temp" >/dev/null || true' EXIT
    phone push "$here/dist/p26-touchd" "$temp"
    [[ "$(phone shell sha256sum "$temp" | awk '{print $1}')" == "$expected" ]] || fail "Transfert incomplet."
    phone shell "chmod 755 $temp && ! pidof p26-touchd >/dev/null && mv $temp $daemon"
    trap - EXIT
fi
phone shell "$daemon --daemon --no-replace --app-uid $app_uid"
for attempt in {1..10}; do
    if ready; then echo "Service tactile du P26 démarré."; exit 0; fi
    sleep 0.4
done
fail "Service tactile indisponible. Vérifier TouchSuite sur le téléphone."
