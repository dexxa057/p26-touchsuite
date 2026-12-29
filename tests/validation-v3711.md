# P26 TouchSuite 3.7.11 · Défilement des emojis

Le Zinwa P26 de test utilise Android 17 et le noyau `5.10.198-g560b53b9094f`. L’écran mesure 1 440 × 1 440 à 416 dpi. La mise à jour de la version 3.7.10 vers la 3.7.11 a conservé les réglages. L’APK signé (code Android 26) pèse 39 821 144 octets, comme celui de la version précédente.

## Défilement sur l’écran

![À mi-glissement, les récents occupent la moitié gauche et les visages arrivent par la droite](emoji-slide-v3711.png)

Capture de la partie clavier de [l’éditeur de test](device/README.md#palette-demojis-android), avec une saisie fictive sans apprentissage. Les onglets et les commandes restent fixes. La grille suit le mouvement et le numéro de page change au relâchement.

Les 30 contrôles de la palette ont réussi deux fois sur l’appareil. Le premier passage a utilisé le périphérique `P26-keyboard` alors que Shizuku et le service tactile étaient arrêtés. Le second a utilisé `p26-virtual-kbd` après le démarrage de `p26-touchd` par USB. Android a rejoué les contacts sur l’écran et les appuis du clavier dans l’éditeur local.

- En glissant vers la gauche, le test passe des récents aux visages puis à leur deuxième page. Le glissement inverse revient aux récents. La première touche donne successivement 😂, 😀, 🤭, 😀 et 😂.
- Entre les visages et les personnes, le retour à la page précédente puis le glissement vers la suivante donnent 🩵 et 👋. Les flèches permettent aussi de quitter les récents et d’y revenir.
- Les mouvements trop courts, interrompus ou dirigés au-delà de la première page ne valident aucun emoji. L’appui long permet toujours de choisir 👋🏽.
- La [vue Android isolée](device/bench/EmojiViewTrials.java) a réussi 30 vérifications complémentaires et les 136 transitions entre les 69 pages dans les deux sens. Les 3 944 séquences reconnues par la police ont toutes été sélectionnées. Android les identifie chacune comme une seule unité de suppression.

## Saisie dans l’éditeur local

| Scénario | Contrôles réussis |
|---|---:|
| Palette d’emojis, y compris les glissements | 30/30 |
| Ruban avec symboles en accès direct | 23/23 |
| Contacts parasites et annulations | 17/17 |
| Majuscules et huit pages de symboles | 22/22 |
| Phrases françaises | 60/60 |
| Touche Entrée | 12/12 |
| Actions de l’éditeur | 4/4 |
| **Total des contrôles distincts** | **168/168** |

Les 30 contrôles de la palette ne sont comptés qu’une fois. Sur le ruban de 265 px, les appuis courts ont donné `@.-_!$*:/?` et les appuis longs `1234567890`, sans marge vide sous les touches. Le texte des 76 scénarios de phrases, d’entrée et d’actions correspond à celui de la 3.7.10.

La discussion simulée a aussi réussi. Le rejeu du service produit 31 événements de navigation hors saisie et aucun pendant la frappe, une perte de focus ou une reconnexion. La liste est restée en place pendant la frappe. Un geste volontaire sur l’écran l’a fait défiler.

## Prédiction et Swipe

Le [banc de mesure](device/bench/Measure.java) a rejoué les deux versions sur le même P26 et le même noyau, dans des paquets isolés. Le DEX, les données linguistiques et la bibliothèque ARM64 ont été comparés octet par octet à ceux de chaque APK. Les deux profils ont chacun reçu 8 664 contextes, soit 17 328 prédictions par version. Le Swipe a été testé sur 1 200 tracés synthétiques par langue, soit 10 800 par version.

Les scores en première position et dans les trois premiers choix sont identiques entre les deux versions pour chaque langue et chaque profil. Les 22 500 comparaisons entre le décodeur natif et la référence Java concordent.

| Langue | Contextes par profil | Stable, 1er / top 3 | Hybride, 1er / top 3 | Swipe, 1er / top 3 | Chargement 3.7.11 (ms) | P95 du tracé fixe 3.7.10 → 3.7.11 (ms) |
|---|---:|---:|---:|---:|---:|---:|
| Français | 1 000 | 214 / 346 | 214 / 346 | 1 085 / 1 196 | 88 | 0,163 → 0,167 |
| Anglais | 1 000 | 230 / 371 | 230 / 371 | 1 160 / 1 200 | 90 | 0,170 → 0,183 |
| Turc | 1 000 | 146 / 246 | 146 / 247 | 1 147 / 1 199 | 91 | 0,211 → 0,214 |
| Allemand | 1 000 | 235 / 353 | 235 / 355 | 1 166 / 1 199 | 104 | 0,174 → 0,157 |
| Espagnol | 1 000 | 225 / 383 | 225 / 385 | 1 157 / 1 200 | 83 | 0,182 → 0,174 |
| Italien | 1 000 | 208 / 360 | 208 / 366 | 1 149 / 1 200 | 91 | 0,202 → 0,205 |
| Chinois | 1 000 | 309 / 466 | 309 / 466 | 899 / 1 099 | 72 | 0,212 → 0,207 |
| Coréen | 664 | 72 / 114 | 72 / 114 | 1 133 / 1 195 | 70 | 0,207 → 0,190 |
| Japonais | 1 000 | 482 / 669 | 482 / 669 | 609 / 951 | 70 | 0,201 → 0,198 |

Le chargement est celui du moteur avec une seule langue active. Le P95 correspond au décodage d’un tracé fixe, avec 60 passages de chauffe et 200 mesures. Le tableau présente la médiane des P95 de cinq séries par version et par langue. Après la comparaison initiale, quatre séries supplémentaires par version ont été réalisées en inversant l’ordre de passage. Les mesures fluctuent dans les deux sens et excluent la latence du capteur et de l’affichage.

## Distribution et limites

- L’APK installé et l’exécutable actif du service tactile ont les mêmes empreintes SHA-256 que les fichiers de la distribution. Les 29 tests hors ligne du module de mise à jour ont réussi. Une deuxième compilation a produit les mêmes 113 entrées de l’APK hors métadonnées de signature, les cinq entrées du module Magisk et le même exécutable tactile.
- Sur ordinateur, les tests couvrent 30 000 cas de frappe, 10 000 tracés Swipe, 63 scénarios de périphériques Linux et les trois dispositions du ruban. Les deux profils ont aussi passé les tests de gestes par rejeu logiciel.
- Le défilement des emojis utilise l’écran. Les gestes sur les touches physiques restent tributaires du service tactile. Ce contrôle automatisé ne comprend ni geste manuel ni redémarrage du téléphone. Le [test de démarrage de la 3.7.9](validation-v379.md) décrit le cas où Shizuku nécessite un appui sur **Démarrer**. Le service lancé par USB doit être relancé après redémarrage.
