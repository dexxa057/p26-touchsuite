# P26 TouchSuite 3.7.10 · Emojis Android

L’APK de la version 3.7.10 (code Android 25) pèse 39 821 144 octets, soit 20 614 octets de plus que la 3.7.9. Les deux APK portent le même certificat. L’appareil de test est un Zinwa P26 sous Android 17 avec le noyau `5.10.198-gd551a97f1410`, un écran de 1 440 × 1 440 et une densité de 416 dpi.

## Palette et confidentialité

Dans les champs de texte ordinaires, la touche **😊** se trouve à gauche de **?!#**. Elle est masquée dans les champs de mot de passe, de nombre, de téléphone, d’adresse électronique et d’URL. Le clavier charge le catalogue à la première ouverture et vérifie chaque séquence avec la police du téléphone.

![La page des récents et les neuf catégories](emoji-home.png)

Les aperçus de la palette et du ruban proviennent de la vue du clavier dessinée sur le P26 par le banc de test, avec des données fictives.

Le [catalogue](../android/assets/emoji.txt) contient 1 926 entrées regroupant 3 944 séquences complètes dans neuf catégories. Le [générateur](../scripts/emoji_catalog.py) utilise le fichier [Unicode Emoji 17.0](https://www.unicode.org/Public/17.0.0/emoji/emoji-test.txt) sous [licence Unicode](../android/assets/UNICODE-LICENSE.txt). Sur ce P26, Android reconnaît les 3 944 séquences et identifie chacune comme une seule unité de suppression. Les autres appareils peuvent en afficher moins selon la police installée.

La page 🕘 garde jusqu’à 30 choix locaux, en privilégiant la dernière variante utilisée. Son ordre reste fixe pendant les appuis successifs. Les récents réapparaissent au retour sur cette page. Quand l’apprentissage est désactivé ou que le champ demande une saisie privée, le clavier affiche la sélection courante sans consulter ni modifier les récents.

Le [test de la vue Android](device/bench/EmojiViewTrials.java) a réussi 28 contrôles dans un paquet isolé sur le P26, avec le code et les données de l’APK. Il couvre les trois suggestions, la touche des symboles, une annulation, les variantes de couleur de peau, la pagination, les récents, la confidentialité et les trois modes du bandeau en présence du sélecteur de langue asiatique. Un second parcours a sélectionné chaque emoji et variante par ses coordonnées à l’écran. Les 3 944 sélections ont renvoyé la séquence attendue.

## Saisie dans l’éditeur Android

L’installation a conservé les réglages de la 3.7.9. Le service tactile a été relancé depuis TouchSuite via Shizuku. Les empreintes SHA-256 de l’APK installé et du service actif correspondent à la distribution. Les essais suivants ont utilisé [l’éditeur local sans apprentissage](device/README.md) et le clavier de la version installée, avec des événements d’entrée simulés.

| Scénario | Contrôles réussis |
|---|---:|
| Palette, variantes, suppression tactile et physique, changement de page et reprise de la frappe | 17/17 |
| Ruban avec les symboles en accès direct | 23/23 |
| Contacts parasites et annulations | 17/17 |
| Majuscules et huit pages de symboles | 22/22 |
| Phrases françaises | 60/60 |
| Touche Entrée | 12/12 |
| Actions de l’éditeur | 4/4 |
| **Total** | **155/155** |

Le bandeau fermé mesure 265 px, avec 0 px de marge vide sous le ruban. Un appui court sur chaque touche donne `@.-_!$*:/?` et un appui long donne `1234567890`. La palette ouverte mesure 556 px. Les phrases, les entrées et les actions ont produit les mêmes textes qu’en 3.7.9.

La simulation de discussion a aussi réussi. Le rejeu produit 31 événements de navigation hors saisie et aucun pendant la frappe, la perte temporaire de focus ou la reconnexion. La liste reste immobile pendant la frappe. Le défilement volontaire reste disponible.

## Prédiction et Swipe

Le [banc Android](device/bench/Measure.java) charge le DEX, les dictionnaires et la bibliothèque ARM64 de chaque APK. Chaque profil utilise les mêmes 8 664 contextes, soit 17 328 prédictions par version. Le test Swipe utilise 1 200 tracés synthétiques par langue, soit 10 800 tracés par version. Pour chaque langue et chaque profil, les nombres de réponses correctes en première position et dans les trois premiers choix sont identiques à ceux de la 3.7.9. Les 22 500 comparaisons entre le décodeur natif et la référence Java concordent.

| Langue | Contextes par profil | Stable, 1er / top 3 | Hybride, 1er / top 3 | Swipe, 1er / top 3 | Chargement 3.7.10 (ms) | P95 du tracé fixe 3.7.9 → 3.7.10 (ms) |
|---|---:|---:|---:|---:|---:|---:|
| Français | 1 000 | 214 / 346 | 214 / 346 | 1 085 / 1 196 | 128 | 0,162 → 0,167 |
| Anglais | 1 000 | 230 / 371 | 230 / 371 | 1 160 / 1 200 | 121 | 0,184 → 0,181 |
| Turc | 1 000 | 146 / 246 | 146 / 247 | 1 147 / 1 199 | 127 | 0,200 → 0,215 |
| Allemand | 1 000 | 235 / 353 | 235 / 355 | 1 166 / 1 199 | 130 | 0,169 → 0,171 |
| Espagnol | 1 000 | 225 / 383 | 225 / 385 | 1 157 / 1 200 | 132 | 0,185 → 0,168 |
| Italien | 1 000 | 208 / 360 | 208 / 366 | 1 149 / 1 200 | 127 | 0,197 → 0,196 |
| Chinois | 1 000 | 309 / 466 | 309 / 466 | 899 / 1 099 | 102 | 0,233 → 0,213 |
| Coréen | 664 | 72 / 114 | 72 / 114 | 1 133 / 1 195 | 92 | 0,221 → 0,210 |
| Japonais | 1 000 | 482 / 669 | 482 / 669 | 609 / 951 | 98 | 0,197 → 0,202 |

Le temps de chargement correspond au moteur avec une seule langue active. Le P95 mesure le décodage d’un tracé fixe. La latence du capteur et l’affichage sont exclus. Les temps varient dans les deux sens sur cet essai.

## Autres contrôles et limites

- Sur le P26, les 29 contrôles du module de mise à jour ont réussi, y compris la comparaison numérique entre 3.7.9 et 3.7.10.
- Sur ordinateur, les tests couvrent 30 000 cas de frappe, 10 000 tracés Swipe, 63 scénarios de périphériques Linux, les trois dispositions du ruban et les 1 248 combinaisons de symboles. Les tests de l’éditeur couvrent aussi la sélection, la suppression d’une séquence complète et la restauration après un geste de suppression.
- La palette fonctionne sans connexion, sans accès à Shizuku et sans modification du noyau. Le Swipe et les gestes sur le clavier physique utilisent toujours le service tactile. Les gestes ont été rejoués par logiciel avec les deux profils. L’essai physique après redémarrage sans USB de la [3.7.9](validation-v379.md) reste la référence pour cette configuration. Si le serveur Shizuku reste arrêté, ouvrir Shizuku et toucher **Démarrer** dans la section du débogage sans fil.
