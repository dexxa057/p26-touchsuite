# P26 TouchSuite v3.4.1 — Physical Keyboard & Capacitive Touchpad Suite for Zinwa P26

**P26 TouchSuite** unlocks the full BlackBerry Passport experience on the **Zinwa P26** (LineageOS 24 / Android 17): combining its **29-key physical matrix (`QWERTZ` / `QWERTY` / `AZERTY`)** and its **`3232 × 906` capacitive Synaptics touch surface** into a fast, zero-ghost-touch daily keyboard and system-wide 120 Hz trackpad.

> 📥 **Download / Téléchargement :** Grab **`P26TouchSuite.apk`** (and optional **`P26-TouchSuite-Magisk.zip`** for root auto-boot) from the [**Latest GitHub Release**](https://github.com/dexxa057/p26-touchsuite/releases/latest).

---

## 🇫🇷 Fonctionnalités principales (v3.4.1)

1. **9 Langues cumulables + Interface & Auto-Détection traduites en 9 langues** :
   - Toute l'application, la barre HUD, les dialogues et la tuile Quick Settings s'adaptent automatiquement à la langue système du téléphone (`English` par défaut international + `Français`, `Türkçe`, `Deutsch`, `Español`, `Italiano`, `简体中文`, `한국어`, `日本語`), et pré-activent automatiquement le bon dictionnaire et mode CJK au premier lancement.
   - **Européennes & Turc** : `🇫🇷 Français` (34 000 mots), `🇬🇧 English`, `🇹🇷 Türkçe`, `🇩🇪 Deutsch`, `🇪🇸 Español`, `🇮🇹 Italiano` (26 000 mots chacune).
   - **Asiatiques (CJK)** :
     - `🇨🇳 中文` (**Pinyin → Hanzi**, 22 000 entrées + validation directe par `Espace` en mode `拼`).
     - `🇰🇷 한국어` (**Hangul 2-Bulsik `두벌식` temps réel** avec composition syllabique `ㅎ+ㅏ+ㄴ → 한`, retour arrière Jamo par Jamo + romanisation, 21 818 entrées en mode `한`).
     - `🇯🇵 日本語` (**Romaji → Kanji / Hiragana / Katakana** déterministe + dictionnaire 21 958 entrées en mode `あ`).
   - Bascule instantanée entre `ABC`, `拼`, `한` et `あ` via **`Shift + Espace`** ou le bouton dédié sur la barre HUD.
2. **Frappe mécanique à 2 pouces 100 % pure & sans gestes parasites** :
   - **Auto-correction sur `Espace` & ponctuation (option On/Off)** : corrige automatiquement les accents manquants (`deja → déjà`), les lettres inversées (`teh → the`), les touches voisines sur la grille 29 touches (`bonjout → bonjour`) et les lettres doublées/oubliées, avec **annulation immédiate via `⌫`** pour rétablir le mot exact que vous aviez tapé (et respect total de `📖 Mes Mots`).
   - **Immunité 2 pouces posés** + **verrouillage anti-effleurement réglable (`360 ms`)** + coupure automatique des modes `Scroll` / `Souris` / `D-Pad` dès qu'une zone de texte est active.
3. **Chiffres `1..0` & Gestes BlackBerry Passport** :
   - **3 modes HUD au choix** : `Ruban Tactile 1..0` (appui court = chiffre, appui long = symbole), `Micro-Frise 1..0`, ou `Masqué` (suppression propre de la barre système `⌄` / `🌐` d'Android 15+ ; appui long sur `?!#` = sélecteur de clavier).
   - **Pavé mécanique `Maintenir ↵ Entrée + Q..P = 1..0`** en rafale + **Glisser `↓` depuis la 1ʳᵉ ligne (`Q..P`) = Chiffres `1..0`** avec prévisualisation HUD en direct et bascule automatique en Swipe de mot dès que le doigt bifurque horizontalement (chacun avec son option On/Off).
   - **Curseur Trackpad 2D façon iPhone (`Maintenir ESPACE + glisser`, option On/Off)** : maintenez la barre `ESPACE` physique ~0,26 s pour transformer les 29 touches capacitives en trackpad de curseur 2D fluide (fonctionne aussi bien **à 1 seul pouce** en continuant de glisser sur tout le clavier qu'**à 2 pouces**, avec maintien de `Mute` ou `Shift` pour sélectionner du texte, sans jamais quitter la zone de saisie ni gêner la frappe rapide).
   - **Glisser `←` depuis `⌫` (option On/Off)** : suppression mot par mot active instantanément même juste après avoir frappé un mot, avec glissement `→` pour restaurer un mot effacé par erreur, et **`Mute + C/V/X/A/Z/Y`** = raccourcis `Ctrl`.
   - **Hors zone de texte** : défilement tactile 120 Hz, molette inertielle, souris, D-Pad terminal, contrôle média et **SpeedKeys (`A–Z`)** par application.
4. **Sécurité & Confidentialité auditées** :
   - **Isolation stricte des mots de passe** (`PASSWORD`, `VISIBLE_PASSWORD`, `WEB_PASSWORD`, `NUMBER_VARIATION_PASSWORD`) et du mode privé (`IME_FLAG_NO_PERSONALIZED_LEARNING`) : zéro apprentissage, zéro prédiction, zéro majuscule auto et coupure du flux radar.
   - **Authentification mutuelle IPC (`127.0.0.1:26026`)** : vérification de l'UID noyau (`/proc/net/tcp*`) + défi-réponse mutuel SHA-256 256 bits (`android.permission.DUMP`).
   - Dictionnaire personnel **`📖 Mes Mots`** stocké dans `getNoBackupFilesDir()` (`allowBackup="false"`, compatible **Direct Boot**) avec purge complète des suites N-grammes.

---

## 🇬🇧 Key Features (v3.4.1)

- **Full 9-Language UI Localization & First-Launch Auto-Detection**: The entire dashboard, dialogs, HUD toasts, and Quick Settings tile automatically translate to your phone's system language (`EN` universal default + `FR`, `TR`, `DE`, `ES`, `IT`, `ZH`, `KO`, `JA`), and automatically enable your device language's dictionary & CJK input mode on first launch.

- **9 Simultaneously Active Languages**: `FR`, `EN`, `TR`, `DE`, `ES`, `IT`, plus native physical-keyboard **`ZH` (Pinyin → Hanzi)**, **`KO` (Real-time 2-Bulsik `두벌식` Hangul composition + Romanization)**, and **`JA` (Hepburn/Kunrei Romaji → Kanji/Hiragana/Katakana)** — switch scripts anytime with **`Shift + Space`** or the HUD badge (`ABC / 拼 / 한 / あ`).
- **2-Thumb Ghost-Free Typing & Optional Force Auto-Correct on Space**: Unified 29-key `QWERTZ / QWERTY / AZERTY` hardware mapping, adjustable `360 ms` anti-brush lockout, 2-thumb resting immunity, and an **On/Off "Force Auto-Correct on Space" toggle** (fixes missing accents/umlauts, transposed letters like `teh → the`, and physical neighbor-key typos, with instant `⌫ Backspace` undo).
- **Classic BlackBerry & iPhone Trackpad Gestures (Individually Toggleable On/Off)**: **iPhone-style Long-Press `SPACE` 2D Cursor Trackpad**, **Top-Row (`Q..P`) Vertical Pull-Down `↓` for `1..0` Digits** (with live HUD preview & automatic promotion to Swipe-to-Type if your finger turns horizontally), lockout-proof **`⌫ ←` word-by-word swipe delete** (slide back `→` to undo), 3-column `Flick ↑` predictions, `Hold ↵ Enter + Q..P` mechanical `1..0` burst digits, 3 HUD digit styles (`Tactile Ribbon`, `Micro-Strip`, `Hidden`), `Mute` side-key `Ctrl` shortcuts, and 120 Hz system-wide scrolling + SpeedKeys outside text fields.
- **Audited Security**: Mutual 256-bit SHA-256 + kernel-UID loopback IPC authentication, strict isolation on all password & incognito fields, monotonic 3-minute clipboard expiry honoring `EXTRA_IS_SENSITIVE`, and Direct-Boot awareness.

---

## 🚀 Installation (Zinwa P26 / LineageOS 24)

Ensure Capacitive Touch Mode is enabled in LineageOS Settings (*Settings → System → Physical Keyboard / Advanced Keyboard Settings → Capacitive touch*).

### Option A — With Root (Magisk / KernelSU) *(Recommended for auto-start on boot)*
1. Install **`P26TouchSuite.apk`**.
2. Flash **`P26-TouchSuite-Magisk.zip`** in Magisk or KernelSU and reboot.
3. Open **P26 TouchSuite**, enable **P26 Touch IME** as your active keyboard (with *Show virtual keyboard while physical keyboard is active* enabled), and optionally enable the **P26 TouchSuite Accessibility Service** for automatic per-app profiles and SpeedKeys.

### Option B — Without Root (ADB or Shizuku)
- **Via Shizuku on device**: Start Shizuku, grant shell access (`rish`), and open **P26 TouchSuite** — the bundled `p26-touchd` daemon starts automatically.
- **Via ADB from computer**:
  ```bash
  ./scripts/deploy_adb.sh
  ```

---

## 🛠 Building from Source / Compilation

Requires Android SDK 35 (`build-tools/35.0.0`, `platforms/android-35`), Android NDK 28 (`aarch64-linux-android35-clang++`), and JDK 21:

```bash
./scripts/build.sh
python3 scripts/verify_v3_audit.py
```

Outputs are generated in `dist/`:
- `dist/P26TouchSuite.apk`
- `dist/P26-TouchSuite-Magisk.zip`
- `dist/p26-touchd`

## 📄 License

Released under the [MIT License](LICENSE).
