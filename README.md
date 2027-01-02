# P26 TouchSuite — Physical Keyboard & Capacitive Touchpad Suite for Zinwa P26

**P26 TouchSuite** unlocks the full BlackBerry Passport experience on the **Zinwa P26** (LineageOS 24 / Android 17): combining its **29-key physical matrix (`QWERTZ` / `QWERTY` / `AZERTY`)** and its **`3232 × 906` capacitive Synaptics touch surface** into a fast, zero-ghost-touch daily keyboard and system-wide 120 Hz trackpad.

> 📥 **Download / Téléchargement :** Grab **`P26TouchSuite.apk`** (and optional **`P26-TouchSuite-Magisk.zip`** for root auto-boot) from the [**Latest GitHub Release**](https://github.com/dexxa057/p26-touchsuite/releases/latest).

### [v3.8.4](https://github.com/dexxa057/p26-touchsuite/releases/tag/v3.8.4) · Recherche d’emojis / Emoji search

**Français** — Touchez **😊 puis 🔎** et tapez « soleil » ou « sun ». La recherche filtre les emojis hors ligne dans les neuf langues. Entrée insère le premier résultat, Retour annule. Les trois suggestions restent visibles en saisie normale. Les scores du trio progressent surtout en anglais et en espagnol. Le Swipe atteint un P95 médian de 0,11939 ms sur le geste répété et de 0,136 ms sur les tracés variés.

**English** — Tap **😊 then 🔎** to search offline in all nine languages. Enter inserts the first result and Back cancels. Normal typing keeps three suggestions. Most gains come from English and Spanish. Median Swipe P95 reached 0.11939 ms for repeated geometry and 0.136 ms for varied paths.

[APK · 75,69 Mo](https://github.com/dexxa057/p26-touchsuite/releases/download/v3.8.4/P26TouchSuite.apk) · [Validation sur P26 et limites / P26 results and limitations](tests/validation-v384.md)

### [v3.8.3](https://github.com/dexxa057/p26-touchsuite/releases/tag/v3.8.3) · Suggestions plus stables / Steadier suggestions

**Français** — Le ruban garde trois suggestions. Les choix latéraux bougent moins quand vous continuez à taper. Le clavier peut proposer une suite de trois mots après plusieurs choix identiques. Les neuf langues se chargent en 355 ms à froid sur le P26 testé, contre 371 ms pour la 3.8.2.

**Léger ralentissement du Swipe (+1,84 %).** Lors du même essai, la médiane des P95 du temps de calcul passe de 0,19577 à 0,19938 ms. Les deux versions sont plus lentes que les 0,14762 ms relevées lors de la publication de la 3.8.2. Aucune des 252 comparaisons de précision ne montre de baisse au premier rang ou dans le trio. Les gains en prédiction restent modestes.

**English** — The ribbon keeps three suggestions. The two side suggestions move less as you type. Repeated choices can trigger three-word suggestions. On the test P26, all nine languages loaded in 355 ms from a cold start, down from 371 ms with 3.8.2.

**Slight Swipe slowdown (+1.84%).** In the same session, median P95 processing time rose from 0.19577 to 0.19938 ms. Both builds ran slower than the 0.14762 ms recorded when 3.8.2 shipped. First-choice and top-three accuracy held or improved across all 252 comparisons. Prediction gains remain small.

[Rapport de validation / Test report](tests/validation-v383.md) · [Résultats par langue / Per-language results](tests/validation-v383.csv) · [Temps de calcul / Timings](tests/validation-v383-times.csv)

### [v3.8.2](https://github.com/dexxa057/p26-touchsuite/releases/tag/v3.8.2) · Prédiction après Swipe / Next-word suggestions after Swipe

**Français** — Le ruban garde trois suggestions. Après un Swipe reconnu avec confiance, il propose la suite de la phrase. Maintenez la suggestion centrale pour retrouver les autres lectures du geste. Le clavier s’adapte plus vite à une suite de mots que vous choisissez plusieurs fois. Ce bonus temporaire reste en mémoire. Les nouvelles tables de contexte fonctionnent hors ligne dans les neuf langues.

Sur le P26 testé, le P95 médian du calcul du mot suivant passe de 0,395 ms en 3.8.1 à **0,3115 ms** en 3.8.2, contre 0,3135 ms en 3.8.0. Pour le Swipe, il atteint 0,14762 ms, contre 0,16285 ms en 3.8.0. Les scores du premier choix et du trio sans personnalisation restent identiques à ceux de la 3.8.1 dans les 252 comparaisons. Par rapport à la 3.8.0, les médianes de calcul restent plus élevées dans cinq langues pour le mot suivant et dans trois pour le Swipe. Le chargement à froid des neuf langues passe de 324 à 373 ms. Les conditions de démarrage du service tactile et de Shizuku restent les mêmes.

**English** — The ribbon still shows three suggestions. After a confident Swipe, it can offer the next word. Hold the centre suggestion to bring back alternatives for the previous stroke. Repeated choices get a short-lived boost in memory. The new context tables work offline in all nine languages.

On the test P26, median next-word P95 dropped from 0.395 ms in 3.8.1 to **0.3115 ms** in 3.8.2, compared with 0.3135 ms in 3.8.0. Median Swipe P95 was 0.14762 ms versus 0.16285 ms in 3.8.0. Unpersonalized first-choice and top-three accuracy matched 3.8.1 across 252 comparisons. Compared with 3.8.0, median next-word times remain higher in five languages and median Swipe times in three. Cold loading for all nine languages went from 324 to 373 ms. Touch service and Shizuku startup requirements are unchanged.

[Mesures et protocole / Measurements and test procedure](tests/validation-v382.md) · [Résultats par langue / Per-language results](tests/validation-v382.csv) · [Temps de calcul / Timings](tests/validation-v382-times.csv)

### [v3.8.1](https://github.com/dexxa057/p26-touchsuite/releases/tag/v3.8.1) · Swipe et prédiction multilingue / Swipe and multilingual prediction

**Français** — Le clavier affiche toujours **trois suggestions**. Il examine jusqu’à 32 candidats en interne avant la première lettre. Le contexte aide à choisir entre deux langues actives. Les profils stable et hybride restent disponibles.

Le Swipe tient compte du passage sur les touches et des pauses du doigt. Les aperçus suivent le rafraîchissement de l’écran. Après le geste, touchez une autre suggestion pour remplacer le mot, y compris en chinois et en japonais. Un appui immédiat sur **⌫** rétablit le premier mot et annule l’apprentissage de ce choix. Le calcul reste local.

Sur le P26, le premier choix du Swipe progresse dans les neuf langues, de 88,01 % à **90,80 %** au total sur 10 800 tracés simulés. Le classement du mot suivant prend un peu plus de temps. Sur les 22 460 prédictions du test séparé, les scores restent identiques à ceux de la v3.8.0. Si la correction reste inactive après la mise à jour, ouvrez TouchSuite une fois.

**English** — The keyboard still shows **three suggestions**. Before the first letter, it considers up to 32 candidates and uses context to resolve ambiguous language choices. Both stable and hybrid profiles remain available.

Swipe checks the sequence of keys and finger pauses. Previews follow the display refresh. Tap an alternative to replace the last word, including in Chinese and Japanese. Press **Backspace** immediately to restore the original word and discard the learning signal. Processing stays on device.

On the P26, first-choice Swipe accuracy improves in all nine languages, from 88.01% to **90.80%** overall on 10,800 simulated paths. Next-word ranking takes slightly longer. Scores on the separate set of 22,460 predictions match v3.8.0. If corrections remain inactive after updating, open TouchSuite once.

[Mesures et protocole / Measurements and test procedure](tests/validation-v381.md) · [Détail par langue et profil / Scores by language and profile](tests/validation-v381.csv)

### [v3.8.0](https://github.com/dexxa057/p26-touchsuite/releases/tag/v3.8.0) · Trois suggestions et outils du clavier / Three suggestions and keyboard tools

**Français** — La barre garde **trois suggestions**. Le modèle local exploite le début du mot et jusqu’à dix unités de contexte. Les profils stable et hybride restent disponibles. La rangée `@ . - _ ! $ * : / ?` conserve ses chiffres en appui long.

- **Touchez 😊** pour les emojis. La touche peut afficher un emoji lié au mot en cours. **Maintenez-la** pour insérer cet emoji, retrouver vos raccourcis enregistrés ou ouvrir la dictée. La barre d’espace garde ses gestes habituels.
- Dans **TouchSuite → Outils du clavier**, essayez les quatre exercices et réglez le thème, la taille du texte et la hauteur des suggestions. L’accélération du curseur et l’historique des copies sont facultatifs. L’historique garde en mémoire au plus neuf textes courts pendant trois minutes. Les contenus signalés sensibles et les suites d’au moins quatre chiffres sont écartés. Vous pouvez vider les copies à tout moment.
- Pour dicter, choisissez **Télécharger Whisper Tiny (32 Mo)** puis **Autoriser le microphone**. Le téléchargement est séparé de l’APK de **55,32 Mo**. Maintenez la touche emoji, choisissez la dictée, parlez pendant au maximum 20 secondes puis relisez avant **Insérer**. L’audio reste sur l’appareil. Le modèle se supprime depuis le même écran.

**English** — The keyboard keeps **three suggestions**, both ranking profiles and the existing spacebar gestures. Tap the emoji key to browse emoji. Hold it for the suggested emoji, saved shortcuts, clipboard history or dictation.

- Open **TouchSuite → Keyboard tools** for four practice exercises, three themes and adjustable suggestion height and text size. Cursor acceleration and clipboard history are opt-in. The history holds up to nine short texts in RAM for three minutes. It excludes clips flagged as sensitive and runs of four or more digits.
- Dictation requires a separate **32 MB Whisper Tiny** download and explicit microphone permission. Hold the emoji key and select dictation. Speak for up to 20 seconds and review the local transcript before inserting it. You can remove the model from the same settings screen. The **55.32 MB APK** works without it.

[Résultats sur le P26 et protocole / P26 validation](tests/validation-v380.md) · [Détail par langue et profil / Scores by language and profile](tests/validation-v380.csv)

### [v3.7.11](https://github.com/dexxa057/p26-touchsuite/releases/tag/v3.7.11) · Défilement des emojis / Emoji scrolling

**Français** — Ouvrez **😊** et posez le doigt sur la grille à l’écran. Glissez vers la gauche pour passer des récents aux visages, puis aux pages suivantes. Glissez vers la droite pour revenir. La grille suit le doigt et change automatiquement de catégorie. Les flèches **‹** et **›** suivent le même parcours. Touchez une icône en haut pour accéder directement à une catégorie, ou **🕘** pour retrouver les récents.

**English** — Open **😊** and swipe left on the on-screen grid to go from recents to smileys and continue through the other categories. Swipe right to go back. The grid follows your finger. The **‹** and **›** arrows navigate the same pages. Tap a category icon to jump to it, or **🕘** to return to recents.

[Validation sur le P26 et aperçu du glissement / P26 tests and swipe preview](tests/validation-v3711.md)

### [v3.7.10](https://github.com/dexxa057/p26-touchsuite/releases/tag/v3.7.10) · Emojis Android / Android emoji

![Touche emoji et ruban des symboles sur le P26 / Emoji key and symbol ribbon on P26](tests/emoji-key.png)

**Français** — Touchez **😊** à gauche de **?!#** pour ouvrir la palette. La première page réunit les emojis récents et une sélection courante. Choisissez une catégorie, puis balayez horizontalement ou utilisez **‹** et **›**. Un point bleu indique les variantes disponibles par appui long. Touchez **ABC** ou tapez une lettre physique pour reprendre la saisie.

Les emojis utilisent la police de votre téléphone et fonctionnent hors ligne. Les récents restent sur l’appareil. La palette respecte le réglage d’apprentissage et les champs qui demandent une saisie privée. Si les gestes ne reviennent pas après redémarrage, ouvrez Shizuku et touchez **Démarrer** dans la section du débogage sans fil.

**English** — Tap **😊** to the left of **?!#**. The first page combines recent and frequently used emoji. Choose a category, then swipe horizontally or tap **‹** and **›**. Hold an emoji marked with a blue dot for variants. Tap **ABC** or type a physical letter to return to the keyboard.

The picker works offline and uses your phone’s font. Recents stay on your device and respect the learning setting and private input fields. If gestures are missing after a reboot, open Shizuku and tap **Start** under wireless debugging.

[Tests sur le P26 / P26 validation](tests/validation-v3710.md) · [Données Unicode / Unicode data](https://www.unicode.org/Public/17.0.0/emoji/emoji-test.txt) · [Licence / License](android/assets/UNICODE-LICENSE.txt)

### [v3.7.9](https://github.com/dexxa057/p26-touchsuite/releases/tag/v3.7.9) · Ruban tactile / Touch ribbon

![Symboles en accès direct sur le P26 / One-tap symbols on P26](tests/ribbon-v379.png)

**Français** — Dans TouchSuite, sélectionnez **Ruban Tactile**, puis le troisième aperçu pour saisir `@ . - _ ! $ * : / ?` d’un appui. Maintenez la touche pour saisir le chiffre indiqué en dessous. Le deuxième aperçu inverse les deux gestes. Le premier conserve la disposition d’origine, sélectionnée par défaut. Les raccourcis **Entrée + Q à P** et le glissement vers le bas donnent toujours les chiffres.

**Après un redémarrage**, si les gestes restent indisponibles, vérifiez que le serveur Shizuku fonctionne. Sur le P26 testé, une tentative de démarrage automatique a échoué au retour du recovery. Touchez alors **Démarrer** dans Shizuku, dans la section du débogage sans fil. Le clavier déjà autorisé se reconnecte.

Après la mise à jour, touchez **Relancer le service tactile** si vous utilisez Shizuku. Les utilisateurs USB et Magisk peuvent récupérer le service de la même version sur la page de téléchargement. Pour le Swipe, choisissez **Touch Input Mode** dans les réglages du P26.

**English** — Select **Touch Ribbon** in TouchSuite, then choose the third preview to type `@ . - _ ! $ * : / ?` with a tap. Hold a key for the digit below it. The second preview reverses these actions. The first is the original layout and remains the default. **Enter + Q through P** and downward swipes still enter digits.

**After a reboot**, if gestures are unavailable, check that the Shizuku server is running. On the test P26, it failed to start automatically once after leaving recovery. Tap **Start** in Shizuku under wireless debugging. An authorized keyboard reconnects when the server starts.

After updating, tap **Restart touch service** if using Shizuku. USB and Magisk users can get the matching service from the release page. For Swipe, select **Touch Input Mode** in the P26 settings.

[Résultats et protocole sur le P26 / P26 validation and test procedure](tests/validation-v379.md)

### [v3.7.8](https://github.com/dexxa057/p26-touchsuite/releases/tag/v3.7.8) · Shizuku

**Français** — Démarrez [Shizuku](https://shizuku.rikka.app/guide/setup/) en mode débogage sans fil. Ouvrez TouchSuite et touchez **Autoriser Shizuku pour les gestes**. Pour retrouver les gestes après redémarrage, choisissez l’autorisation permanente. Le voyant vert confirme la connexion au service tactile. Le bouton **Relancer le service tactile** permet de redémarrer l’instance lancée par Shizuku. Aucune application de terminal supplémentaire n’est nécessaire.

Après un redémarrage, TouchSuite attend le déverrouillage et la disponibilité de Shizuku. [Shizuku 13.6](https://github.com/RikkaApps/Shizuku/releases/tag/v13.6.0) peut démarrer automatiquement sur Android 13 ou ultérieur avec un Wi-Fi de confiance. Si Shizuku ne démarre pas, ouvrez-le et lancez-le depuis le téléphone. Un service déjà lancé par USB ou Magisk garde la main jusqu’à son arrêt.

**Android 17** — [Shizuku 13.6 peut afficher une liste vide](https://github.com/RikkaApps/Shizuku/issues/1988) même après une autorisation permanente. Le bouton **Accès accordé · Ouvrir Shizuku** indique que l’autorisation Android existe mais que la connexion à Shizuku est en attente. Si le clavier démarre en premier, il redemande cette connexion pendant environ deux minutes puis à l’ouverture du clavier, au maximum une fois toutes les 30 secondes. TouchSuite ne démarre pas le serveur Shizuku lui-même.

**English** — Start [Shizuku](https://shizuku.rikka.app/guide/setup/) using wireless debugging. In TouchSuite, tap **Allow Shizuku for touch gestures**. Choose persistent access to restore gestures after a reboot. A green indicator confirms the connection. **Restart touch service** restarts the Shizuku instance. No separate terminal app is needed.

After a reboot, TouchSuite waits for unlock and for Shizuku to be available. [Shizuku 13.6](https://github.com/RikkaApps/Shizuku/releases/tag/v13.6.0) supports automatic startup on Android 13 or later with trusted Wi-Fi. If Shizuku stays offline, start it on the phone. A running USB or Magisk service stays in place until it stops.

**Android 17** — [Shizuku 13.6 can show an empty app list](https://github.com/RikkaApps/Shizuku/issues/1988) even with persistent access. **Access granted · Open Shizuku** means Android has saved the permission and the Shizuku connection is pending. If the keyboard starts first, it retries for about two minutes, then once per keyboard opening at most every 30 seconds. TouchSuite cannot start the Shizuku server itself.

[Validation sur le P26, démarrage sans USB et sept gestes / P26 validation, unplugged startup and seven gestures](tests/validation-v378.md)

### [v3.7.7](https://github.com/dexxa057/p26-touchsuite/releases/tag/v3.7.7) · Majuscules et symboles / Capitals and symbols

![Palette de symboles sur le P26 en QWERTZ / Symbol palette on the QWERTZ P26](tests/palette-v377.png)

**Français**

- En mode latin, un appui bref sur **A** écrit `a` en milieu de mot. Maintenez la touche au moins **350 ms** pour obtenir `A` à la première répétition ou au relâchement. En début de phrase, touchez **⇧ A** pour revenir en minuscule.
- Touchez **⇧** une fois pour changer la casse de la prochaine lettre. Deux appuis rapides ou un appui long verrouillent les majuscules. Touchez **⇪** pour déverrouiller. Dans un mot de passe, utilisez **⇧** avant la lettre.
- Touchez **?!#** puis le caractère à l’écran ou la touche physique indiquée dans son coin. Sur le QWERTZ du P26, **T** donne `{` et **Z** donne `}`. Sur QWERTY et AZERTY, utilisez **T** et **Y**. **ABC** revient aux lettres sans ajouter d’espace.
- Les huit onglets donnent accès aux signes courants, chiffres, caractères de programmation, devises et maths, ponctuation typographique, deux pages de lettres accentuées et ponctuation asiatique. Dans **éàç**, **⇧** transforme aussi `é` en `É`. La page de programmation insère ses symboles sans corriger le mot précédent.
- Le service tactile v3.7.7 évite qu’un pouce posé sur le clavier déclenche un défilement lorsque le champ de discussion perd brièvement le focus. L’application signale les déconnexions du service.

**English**

- In Latin mode, tap **A** for `a` mid-word or hold for **350 ms** to get `A` on repeat or release. Tap **⇧ A** to start a sentence in lowercase.
- Tap **⇧** once to switch case for one letter. Double-tap or hold to lock capitals and tap **⇪** to unlock. In password fields, use **⇧** before the letter.
- Tap **?!#**, then tap a symbol or press the physical letter in its corner. Use **T** and **Z** for `{}` on QWERTZ, **T** and **Y** on QWERTY or AZERTY. **ABC** returns to letters without adding a space. The code tab inserts symbols literally. Use **⇧** on the accent tabs for uppercase letters.
- The v3.7.7 touch service prevents a resting thumb from scrolling a conversation when its text field briefly loses focus. The app warns when the service is disconnected.

[Tests sur le P26 / Test results](tests/validation-v377.md) · [Service tactile par USB / USB touch service](#usb-touch)

### [v3.7.6](https://github.com/dexxa057/p26-touchsuite/releases/tag/v3.7.6) · Frappe physique / Physical typing

**Français** — Un contact du pouce sur la rangée de chiffres est annulé si une touche physique intervient. La rangée est remontée au-dessus de la zone de navigation d’Android. Pour saisir un symbole, maintenir le chiffre puis relâcher. Si un espace manque, le clavier peut maintenant rétablir « je fais juste un test » à partir de « je fais juste untest ». Un retour arrière immédiat restaure la saisie.

Le **classement stable** de la v3.7.4 est le réglage par défaut. Activer **Classement hybride des prédictions** pour essayer le classement de la v3.7.5 en turc, allemand, espagnol et italien. Il gagne des réponses sur l’ensemble des essais et en perd sur certaines séries. Les deux profils utilisent les mêmes protections de frappe. Le français, l’anglais, le chinois, le coréen et le japonais gardent le même classement.

**English** — A physical key cancels an overlapping touch on the number row. The row now sits above the Android gesture area. Hold a number and release it to insert its symbol. Missing spaces can be restored in common phrases. Press Backspace immediately to undo a correction.

The default **stable** setting keeps v3.7.4 suggestions. Enable **Hybrid prediction ranking** to use the v3.7.5 ranking in Turkish, German, Spanish and Italian. It does better overall and loses some answers on individual test sets. The other five languages keep the same ranking. Both profiles include the typing fixes.

[Mesures sur le P26, limites et reproduction / Test results](tests/validation-v376.md) · [Détail des deux profils / Per-language results](tests/validation-v376.csv)

### [v3.7.4](https://github.com/dexxa057/p26-touchsuite/releases/tag/v3.7.4) · Prédiction hors ligne / Offline prediction

**Français** — Le clavier combine les sorties du réseau récurrent et les fréquences de contexte pour proposer des mots absents de la liste initiale. La suite attendue figure dans **3 308 trios sur 8 664 (38,18 %)**, contre 3 296 pour la construction d’essai précédente. Le réseau seul ne procure aucun gain visible sur ce jeu. Sur le P26, les 1 500 scénarios de frappe automatisée ont réussi. Le chargement complet des neuf langues a pris au maximum 347 ms sur 60 essais. L’APK signé pèse **39,97 Mo**.

**English** — The keyboard combines recurrent network outputs with context frequencies to add candidates beyond the initial list. The expected continuation appears in **3,308 of 8,664 visible trios (38.18%)**, up from 3,296 on the previous test build. The neural generator alone yields no visible gain on this set. All 1,500 automated typing scenarios passed on the P26. Full startup with nine languages took at most 347 ms in 60 trials. The signed APK weighs **39.97 MB**.

**Limites / Known limitations** — L’allemand, l’espagnol et l’italien atteignent leur cible. Six langues restent sous leur objectif, trois reculs historiques persistent et le Swipe français atteint exactement 100 µs au contrôle principal qui exige moins de 100 µs. German, Spanish and Italian meet their targets. Six languages fall short, three historical regressions remain and the main French Swipe measurement reached 100 µs, missing the strict sub-100 µs target.

[Validation sur P26 / Test results](tests/validation-v374.md) · [Modèles et reproduction / Models and reproduction](tests/models-v374.md)

### v3.7.3

**Français** — Les neuf langues se chargent en moins de 500 ms sur les 60 essais du moteur réalisés sur un P26. Le 95ᵉ centile atteint 273 ms sans cache de trajectoires et 225 ms avec cache. Ces durées excluent le lancement du processus et le dessin de la barre. L’APK pèse 39,04 Mo.

- Le clavier combine les exemples de dialogue, les terminaisons et un petit réseau par langue pour sélectionner trois propositions hors ligne. Sur 90 000 nouveaux exemples réservés, le trio gagne 1 190 réponses. Les objectifs de prédiction par langue restent à atteindre.
- Le Swipe tient compte de la cadence, des angles et des pauses. Pour choisir une suggestion, glisser vers le haut dans sa colonne. Le service tactile v3.7.3 fige le choix au début du geste. Un retour arrière immédiat retrouve le préfixe. Si l’apprentissage est actif, le refus influe sur les prochaines propositions.
- Depuis la v3.7.2, ouvrir **Mises à jour** pour installer l’APK. Pour bénéficier du verrouillage dès le contact, relancer le service tactile fourni dans cette version. Si le service provient du module Magisk ou KernelSU, mettre aussi à jour le module, puis redémarrer.

[Résultats sur le P26 et limites](tests/validation-v373.md) · [Données, modèles et licences](tests/models-v373.md) · [Crédits Tatoeba complémentaires](tests/TATOEBA-v373.txt)

**English** — A compact dictionary, cached gesture templates and nine offline ranking models bring full decoder loading below 500 ms in all 60 P26 trials. The top three predictions improve in every language on the new 90,000-example set. Swipe now accounts for timing, pauses and turns. Flick up to select the suggestion visible at first contact and press Backspace immediately to restore your prefix. Open **Updates** to install the APK. Restart the bundled touch service for gesture locking. If using the optional Magisk or KernelSU module, update it separately and reboot.

### v3.7.2

**Français** — Ouvrir le tableau de bord pour voir si une version stable est disponible. **Télécharger** récupère l’APK sans compte GitHub. **Plus tard** reporte le rappel d’une journée. Android demande confirmation avant l’installation. Le bouton **Mises à jour** donne accès au contrôle manuel et au réglage des vérifications automatiques.

- La saisie et la prédiction fonctionnent hors ligne dans neuf langues. La première suggestion est disponible pendant le chargement des dictionnaires. Les index binaires font passer l’APK de 54,07 à 37,65 Mo.
- Le classement utilise un ensemble d’arbres par langue, des requêtes courtes et jusqu’à huit mots de contexte. Les expressions apprises localement perdent du poids avec le temps. Les suggestions chinoises et japonaises peuvent contenir plusieurs caractères.
- Le Swipe tient compte d’une pause sur une lettre doublée. Un appui maintient la proposition sous le doigt pendant le rafraîchissement du dictionnaire. Les [mesures sur le P26](tests/validation-v372.md) détaillent la vitesse, les neuf langues et les objectifs à poursuivre.

**English** — Open the dashboard to check for a stable update. Choose **Download** or **Later**. No GitHub account is required. Android asks before installing. The **Updates** button also offers manual checks and a switch for automatic checks.

Typing stays offline. The APK includes nine language-specific rankers and compact binary dictionaries. Word suggestions start before the entire Swipe index is ready. Short queries, recent language history, local phrase learning and repeated letters in Swipe contribute to the new predictions. See [measurements](tests/validation-v372.md), [training and licenses](tests/models-v372.md) and [in-app updates](#updates).

### v3.7.1

**Français** — Le clavier classe jusqu’à 32 propositions hors ligne avant d’en afficher trois. Il peut exploiter jusqu’à huit mots de contexte et une deuxième langue latine. La saisie de « merci abi a demain » donne « Merci abi à demain ». Les pronoms français restent protégés lors du passage de l’anglais au français.

- Pour insérer une expression, glisser vers le haut dans sa colonne. Si un autre mot est affiché en petit, maintenir la suggestion à l’écran pour le choisir. Un retour arrière immédiat annule l’insertion de l’expression.
- Dans **Raccourcis de saisie**, saisir une règle par ligne, par exemple `rdv=rendez-vous` ou `jarr=j’arrive`. Utiliser 2 à 24 lettres latines sans accent pour le raccourci et 120 caractères au maximum pour le texte. Aucun raccourci n’est préinstallé. Laisser la liste vide pour tout retirer. Ces règles sont distinctes de l’apprentissage et restent désactivées en mode privé, dans les mots de passe et les champs d’adresse. Elles utilisent le mode de correction choisi.
- L’adaptation facultative tient compte des inversions de lettres, de la cadence, du côté du clavier et de la direction du geste. L’option reste désactivée par défaut.
- Le Swipe utilise un filtre ARM64 avec calcul final en Java. L’APK grossit pour inclure les index directement lisibles en mémoire. Les [résultats par langue](tests/validation-v371.md) détaillent les gains, les limites et les essais sur le P26.

**English** — The keyboard ranks up to 32 offline suggestions, uses up to eight words of history and can consult a second Latin-script language. An ARM64 shortlist accelerates Swipe while keeping the Java scorer. Flick up to insert a phrase, or hold the suggestion on screen to choose the smaller alternate word. Backspace immediately to undo a phrase. **Text shortcuts** accepts one entry per line, such as `brb=be right back`. Clear the list to remove shortcuts. Optional motor learning remains off by default. See [measurements and limitations](tests/validation-v371.md) and [model sources](tests/models-v371.md).

### v3.7.0

**Français** — Cette version réunit les améliorations multilingues dans une seule mise à jour. Le clavier utilise neuf modèles de corpus hors ligne et propose des groupes de mots dans la barre de suggestions. Il s’appuie sur les mots suivants pour départager certaines formes en allemand, espagnol, italien et turc. La conversion du pinyin et du romaji peut enchaîner des lectures. Le mode coréen propose des variantes de particules et d’espacement.

- **Prudent** affiche des suggestions sans appliquer les corrections automatiques du moteur latin. **Équilibré** est le réglage initial. **Intensif** accepte aussi certaines corrections de mots inconnus proches d’une suite attendue.
- **Suggérer des groupes de mots** permet de choisir une suite entière dans la barre. Une suite de mots demande une sélection explicite.
- **Adapter les touches et le Swipe en local** est désactivé par défaut. Activer aussi l’apprentissage des mots pour utiliser cette option. Les compteurs de frappe restent sur l’appareil. « Mes Mots » permet de purger l’apprentissage.
- **¿ ¡** peut ajouter le signe ouvrant dans un champ initialement vide avec l’espagnol seul. Cette option est désactivée par défaut.

**English** — Nine offline corpus models, longer context and optional phrase suggestions. German, Spanish, Italian and Turkish gain contextual rules. Continuous Pinyin and Romaji readings use segmentation, while Korean offers spacing and particle suggestions. Choose Careful, Balanced (default) or Intensive. Local key and Swipe adaptation requires learning and is off by default. Clear learning under My Words to reset the counters.

[Mesures, exemples et limites / Test results](tests/validation-v370.md) · [Android test suite](tests/device/README.md)

### v3.6.2

Entrée valide le mot corrigé et le saut de ligne ensemble dans un champ multiligne. Le clavier attend le mot après « your right to » et préserve « your right to vote ». Six modèles de prédiction hors ligne complètent les règles existantes. Le Swipe filtre les candidats par touches de départ et d’arrivée et par longueur du tracé.

Enter commits a corrected word and its newline together in multiline fields. The keyboard waits for more context after “your right to”, keeping “your right to vote” intact. Six offline prediction models complement the existing rules. Swipe now indexes candidates by start key, end key and path length.

[Mesures et protocole v3.6.2](tests/validation-v362.md) · [Device tests](tests/device/README.md)

### v3.6.1

Le clavier attend la suite de certaines phrases ambiguës. Il garde « tu aurais du temps » et corrige « tu aurais du venir » en « tu aurais dû venir ». La barre de suggestions permet de choisir une autre lecture. Un seul retour arrière annule le groupe immédiatement après la correction. Si l’apprentissage est autorisé, le clavier mémorise ce refus localement. La commande d’effacement de l’apprentissage réinitialise aussi les refus.

The keyboard now waits for context before changing ambiguous words. It preserves “your right hand” and corrects “your right about that” to “you're right about that”. Press Backspace immediately to undo the whole edit. With learning enabled, the keyboard remembers rejected corrections locally. Clear learning to reset this history.

[Mesures, limites et reproduction des tests](tests/README.md)

---

## 🇫🇷 Fonctionnalités principales (v3.7.3)

1. **9 Langues cumulables + Interface & Auto-Détection traduites en 9 langues** :
   - Toute l'application, la barre HUD, les dialogues et la tuile Quick Settings s'adaptent automatiquement à la langue système du téléphone (`English` par défaut international + `Français`, `Türkçe`, `Deutsch`, `Español`, `Italiano`, `简体中文`, `한국어`, `日本語`), et pré-activent automatiquement le bon dictionnaire et mode CJK au premier lancement.
   - **Européennes & Turc (Dictionnaires étendus + Modèle de Langue Contextuel v3.7 — ~910 000 formes + 101 081 transitions de base et 934 431 transitions de corpus pour ces six langues)** : `🇫🇷 Français` (155 946 mots), `🇬🇧 English` (131 882 mots US+UK), `🇹🇷 Türkçe` (145 000 mots), `🇩🇪 Deutsch` (165 000 mots), `🇪🇸 Español` (165 000 mots), `🇮🇹 Italiano` (150 000 mots) + **correcteur orthographique multilingue simultané intégré (`P26SpellCheckerService`)** pour la vérification orthographique Android.
   - **Asiatiques (CJK)** :
     - `🇨🇳 中文` (**Pinyin → Hanzi**, 22 000 entrées + validation directe par `Espace` en mode `拼`).
     - `🇰🇷 한국어` (**Hangul 2-Bulsik `두벌식` temps réel** avec composition syllabique `ㅎ+ㅏ+ㄴ → 한`, retour arrière Jamo par Jamo + romanisation, 21 818 entrées en mode `한`).
     - `🇯🇵 日本語` (**Romaji → Kanji / Hiragana / Katakana** déterministe + dictionnaire 21 958 entrées en mode `あ`).
   - Bascule instantanée entre `ABC`, `拼`, `한` et `あ` via **`Shift + Espace`** ou le bouton dédié sur la barre HUD.
2. **Frappe mécanique à 2 pouces 100 % pure & sans gestes parasites** :
   - **Moteur Contextuel Hybride v3.7 (N-grammes de base et de corpus + Accords Morpho-Syntaxiques + Décisions différées, actif par défaut, bouton On/Off)** :
     - **Accords grammaticaux & morpho-syntaxiques vérifiés par paradigmes** : distinction automatique infinitif `-er` / participe passé `-é/-ée/-és/-ées` / `vous -ez` / imparfait & conditionnel `-ais` vs `-ait` / pluriels nominaux (`je vais mangé → je vais manger`, `il aurais du le corrigé → il aurait dû le corriger`, `j'ai manger → j'ai mangé`, `elle est arrivé → elle est arrivée`, `des probleme → des problèmes`), tout en préservant les formes justes (`j'ai envie`, `je suis arrivée`, `je veux le livre`).
     - **Correction contextuelle et révision de groupes de mots** : corrige `this us → this is`, `tu est → tu es`, `bien sur! → bien sûr!`, `tu es ou → tu es où`, ainsi que `a cote → à côté`, `A demain → À demain`, `des que → dès que`, `la bas → là-bas`, `peut etre → peut-être`, `c est → c'est`, `a apple / a hour → an apple / an hour`, `its working well → it's working well`, `your welcome! → you're welcome!`, `their going home → they're going home`.
     - **Prise en compte du dictionnaire** de mots modernes (`texting`, `chargers`, `wallpapers`), protection du slang/tech (`idk`, `tbh`, `apk`, `adb`, `rtk`, `mdr`, `tkt`), séparation des espaces oubliés & des `V`/`B` voisins de `SPACE` (`thisis → this is`, `thevbest → the best`), complétion tolérante aux fautes (`keyvo → keyboard`), et **annulation atomique immédiate via un seul `⌫`**.
   - **Immunité 2 pouces posés** + **verrouillage anti-effleurement réglable (`360 ms`)** + coupure automatique des modes `Scroll` / `Souris` / `D-Pad` dès qu'une zone de texte est active.
3. **Chiffres `1..0` & Gestes BlackBerry Passport** :
   - Choisissez le **Ruban Tactile** avec chiffres ou symboles en accès direct, la **Micro-Frise** ou le mode **Masqué**. Maintenez `?!#` pour ouvrir le sélecteur de clavier Android.
   - **Pavé mécanique `Maintenir ↵ Entrée + Q..P = 1..0`** en rafale + **Glisser `↓` depuis la 1ʳᵉ ligne (`Q..P`) = Chiffres `1..0`** avec prévisualisation HUD en direct et bascule automatique en Swipe de mot dès que le doigt bifurque horizontalement (chacun avec son option On/Off).
   - **Curseur Trackpad 2D façon iPhone (`Maintenir ESPACE + glisser`, option On/Off)** : maintenez la barre `ESPACE` physique ~0,26 s pour transformer les 29 touches capacitives en trackpad de curseur 2D fluide (fonctionne aussi bien **à 1 seul pouce** en continuant de glisser sur tout le clavier qu'**à 2 pouces**, avec maintien de `Mute` ou `Shift` pour sélectionner du texte, sans jamais quitter la zone de saisie ni gêner la frappe rapide).
   - **Glisser `←` depuis `⌫` (option On/Off)** : suppression mot par mot active instantanément même juste après avoir frappé un mot, avec glissement `→` pour restaurer un mot effacé par erreur, et **`Mute + C/V/X/A/Z/Y`** = raccourcis `Ctrl`.
   - **Hors zone de texte** : défilement tactile 120 Hz, molette inertielle, souris, D-Pad terminal, contrôle média et **SpeedKeys (`A–Z`)** par application.
4. **Sécurité & Confidentialité auditées** :
   - **Isolation stricte des mots de passe** (`PASSWORD`, `VISIBLE_PASSWORD`, `WEB_PASSWORD`, `NUMBER_VARIATION_PASSWORD`) et du mode privé (`IME_FLAG_NO_PERSONALIZED_LEARNING`) : zéro apprentissage, zéro prédiction, zéro majuscule auto et coupure du flux radar.
   - **Authentification mutuelle IPC (`127.0.0.1:26026`)** : vérification de l'UID noyau (`/proc/net/tcp*`) + défi-réponse mutuel SHA-256 256 bits (`android.permission.DUMP`).
   - Dictionnaire personnel **`📖 Mes Mots`** stocké dans `getNoBackupFilesDir()` (`allowBackup="false"`, compatible **Direct Boot**) avec purge complète des suites N-grammes.

---

## 🇬🇧 Key Features (v3.7.3)

- **Full 9-Language UI Localization & First-Launch Auto-Detection**: The entire dashboard, dialogs, HUD toasts, and Quick Settings tile automatically translate to your phone's system language (`EN` universal default + `FR`, `TR`, `DE`, `ES`, `IT`, `ZH`, `KO`, `JA`), and automatically enable your device language's dictionary & CJK input mode on first launch.

- **9 Simultaneously Active Languages (931,004 Indexed Lexicon Entries + 101,081 Base + 3,348,594 Corpus Transitions + Built-in Multilingual `P26SpellCheckerService`)**: Expanded `131k–165k`-word inflected dictionaries for **`EN` (131,882 US+UK words)**, **`FR` (155,946)**, **`TR` (145,000)**, **`DE` (165,000)**, **`ES` (165,000)**, and **`IT` (150,000)** with integrated spell checking, plus native physical-keyboard **`ZH` (Pinyin → Hanzi)**, **`KO` (Real-time 2-Bulsik `두벌식` Hangul composition + Romanization)**, and **`JA` (Hepburn/Kunrei Romaji → Kanji/Hiragana/Katakana)** — switch scripts anytime with **`Shift + Space`** or the HUD badge (`ABC / 拼 / 한 / あ`).
- **Hybrid Contextual Language Model, Morpho-Syntactic Agreement & Deferred Correction Engine v3.7.3 (ON by default, 1-tap On/Off toggle)**:
  - **101,081-Transition Quantized Binary N-gram LM + Number-Agreed Next-Word Predictions** (`ngrams_v36.bin`; e.g. `keyboard → is` vs `keyboards → are`, `maison → est` vs `maisons → sont`).
  - **Contextual Real-Word Error Decoding & Deferred Corrections**: Fixes `this us → this is`, `a apple / a hour → an apple / an hour` (preserving `a user`), `its working well → it's working well` (preserving `its battery`), `your welcome! → you're welcome!` (preserving `your phone`), `their going home → they're going home` (preserving `their house`), `don t → don't`, plus full French paradigm-verified agreement (`je vais mangé → je vais manger`, `il aurais du le corrigé → il aurait dû le corriger`, `elle est arrivé → elle est arrivée`, `des probleme → des problèmes`, `a cote → à côté`, `des que → dès que`, `peut etre → peut-être`).
  - **Dictionary checks** for existing words (`texting`, `chargers`, `keyboards`, `wallpapers`) + **Protected Slang & Tech Set** (`idk`, `tbh`, `ngl`, `apk`, `adb`, `rtk`, `pkb`, `zinwa`).
  - **Missing-Space & Zinwa P26 `V`/`B`-for-`Space` Splitter** (`thisis → this is`, `thevbest → the best`), **Auto-Detected `QWERTY` / `QWERTZ` Hardware Mapping**, **Mid-Word Typo-Tolerant `Flick ↑` Completions** (`keyvo → keyboard`), and **1-press `⌫ Backspace` atomic undo**.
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
- **Shizuku on the device** — Start Shizuku in wireless debugging mode and authorize **P26 TouchSuite** using the button under the touch service indicator. The app uses the Shizuku UserService API to launch its bundled `p26-touchd`. The app requests permission only from this button. Access can be revoked in Shizuku.
- **Via ADB from computer**:
  ```bash
  ./scripts/deploy_adb.sh
  ```

<a id="usb-touch"></a>

#### Relancer le service tactile par USB / Restart the touch service over USB

**Français** — La mise à jour intégrée installe uniquement l’APK. Pour bénéficier du correctif de défilement, utilisez aussi le service tactile de la même version. En mode USB, le service s’arrête au redémarrage du téléphone. Dans les sources de la version installée, placez `P26TouchSuite.apk` et `p26-touchd` de la [même version](https://github.com/dexxa057/p26-touchsuite/releases/latest) dans `dist/`. Avec ADB autorisé et TouchSuite sélectionné, lancez `bash scripts/restore_touch.command`. Le script laisse un service déjà actif en place. Pour passer d’un ancien service USB au nouveau, lancez-le après le prochain redémarrage du P26.

**English** — The in-app updater installs the APK only. The scrolling fix also requires the matching touch service. A USB-started service stops when the phone reboots. In the source tree for the installed version, place the matching release files `P26TouchSuite.apk` and `p26-touchd` in `dist/`. With ADB authorized and TouchSuite selected, run `bash scripts/restore_touch.command`. This leaves a running service alone. When upgrading an older USB service, run the script after the next P26 reboot.

<a id="updates"></a>

### Mises à jour dans l’application · In-app updates

**Français** — Depuis la v3.7.2, ouvrir le tableau de bord lance une vérification des versions stables sur GitHub, sans compte. Les vérifications réussies sont réutilisées pendant 15 minutes dans le même processus. **Plus tard** reporte le rappel pour cette version de 24 heures. Le bouton **Mises à jour** permet de la retrouver, de vérifier manuellement ou de couper les contrôles automatiques. La saisie et le démarrage du téléphone ne lancent aucune requête de mise à jour. Android attribue les permissions Internet et de demande d’installation à l’ensemble de l’application. Les requêtes adressées à GitHub ne contiennent ni frappe ni dictionnaire personnel.

Choisir **Télécharger** pour obtenir l’APK. L’application contrôle sa taille, son empreinte SHA-256, son nom de paquet, sa version et son certificat de signature. Si Android demande l’autorisation d’installer depuis cette source, ouvrir **Réglages** et revenir pour confirmer. Seule l’application est mise à jour. Le module Magisk ou KernelSU éventuel reste indépendant. La v3.7.1 publiée ne possède pas encore ce bouton et nécessite une première mise à niveau manuelle.

**English** — Starting with v3.7.2, opening the dashboard checks public GitHub releases without signing in. Successful checks are reused for 15 minutes in the same process. **Later** snoozes the same version for 24 hours. Open **Updates** to return to the offer, check manually or disable automatic checks. Typing and device boot never trigger update requests. The Internet and install-request permissions apply to the entire app. Update requests to GitHub carry no keystrokes or personal dictionary data.

**Download** fetches only the APK. The app verifies the size, SHA-256, package, version and signing certificate. Android may ask you to allow installs from this source before you confirm. The optional Magisk or KernelSU module is separate. Users of the published v3.7.1 need one manual upgrade to get this feature.

---

## 🛠 Building from Source / Compilation

Requires Android SDK 35 (`build-tools/35.0.0`, `platforms/android-35`), Android NDK 28 (`aarch64-linux-android35-clang++`), CMake 3.31.1 (Android SDK Manager), JDK 21 and Python 3.10+ to build and test.

```bash
./scripts/build.sh
python3 scripts/verify_v3_audit.py
python3 tests/language.py
```

Outputs are generated in `dist/`:
- `dist/P26TouchSuite.apk`
- `dist/P26-TouchSuite-Magisk.zip`
- `dist/p26-touchd`
- `dist/SHA256SUMS.txt`

The SDK-only build downloads the [Shizuku API](https://github.com/RikkaApps/Shizuku-API) libraries from Maven Central and AndroidX Annotation from Google Maven on the first build. [The dependency script](scripts/shizuku_deps.py) pins each SHA-256 digest and verifies cached files in `build/shizuku-13.1.5/` before use.

The [voice build](scripts/voice380.sh) compiles [whisper.cpp v1.9.6](https://github.com/ggml-org/whisper.cpp/releases/tag/v1.9.6) from a pinned source archive using the Android SDK CMake and Ninja tools. Its [MIT license](android/assets/WHISPER-LICENSE.txt) ships inside the APK. The optional [quantized multilingual Whisper Tiny model](https://huggingface.co/ggerganov/whisper.cpp/blob/main/ggml-tiny-q5_1.bin) downloads from Hugging Face when requested. The app checks its size and SHA-256 digest before use. [Whisper model license](https://github.com/openai/whisper/blob/main/LICENSE).

## 📄 License

Shizuku API 13.1.5 and AndroidX Annotation 1.3.0 are distributed under their [respective licenses](android/assets/SHIZUKU-LICENSE.txt).

The code is released under the [MIT License](LICENSE).

The nine `context_*.idx` models include the statistics from `lm_*.bin` and contain aggregated, quantized statistics derived from [Tatoeba](https://en.wiki.tatoeba.org/articles/show/using-the-tatoeba-corpus) sentences. See [contributors, changes and source checksums](android/assets/TATOEBA.txt) and the [CC BY 2.0 FR license](https://creativecommons.org/licenses/by/2.0/fr/).

The context tables and rankers also draw on [MASSIVE 1.1](https://huggingface.co/datasets/AmazonScience/massive) and [SLURP](https://github.com/pswietojanski/slurp) under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). The supplemental `next_*.idx` source tables use [OpenAssistant OASST1](https://huggingface.co/datasets/OpenAssistant/oasst1) and [Wikipedia contributors](https://huggingface.co/datasets/wikimedia/wikipedia). See the [data notices](android/assets/CONTEXT.txt), [Apache 2.0 license](android/assets/OASST-LICENSE.txt), [CC BY-SA 3.0 license](https://creativecommons.org/licenses/by-sa/3.0/) and [training procedure](tests/models-v372.md).
