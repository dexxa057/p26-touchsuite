# P26 TouchSuite 3.7.4 · Réseau séquentiel et Swipe

Archive du test de la construction `81aba76c`. La [validation de la génération neuronale](validation-v374.md) présente la construction suivante.

**APK signé installé sur le Zinwa P26. Publication GitHub suspendue.** Les trois propositions contiennent la suite attendue **3 296 fois sur 8 664 (38,04 %)**. Le gain est de deux réponses. Le turc et l’italien progressent chacun d’une réponse. L’allemand et l’espagnol atteignent leur seuil en langue seule. Il manque 173 bonnes réponses réparties entre les sept autres langues.

Le Swipe français atteint **90 µs** sur la trajectoire de référence, sous le seuil de 100 µs. La reconnaissance des gestes simulés reste stable. Le chargement complet des neuf langues reste sous 500 ms, avec une hausse mesurée de la mémoire et du temps de démarrage.

[Version installée auparavant](validation-learning-v374.md) · [Données et modèles](models-v374.md) · [Protocole sur P26](device/README.md) · [Contrôle de publication](gate374.py)

## Prédiction par langue

La comparaison porte sur les APK `6fa5b12c` et `81aba76c` de la version 3.7.4, code Android 19. Le premier choix occupe le centre de la barre. Le trio est celui affiché après les règles du clavier. La personnalisation et les expressions sont désactivées. Le comptage ignore la casse. Les unités sont les mots pour les six langues latines, les caractères pour le chinois et le japonais et les blocs délimités par des espaces pour le coréen.

| Langue | Essais | Dans les douze | Premier choix | Trio avant → après | Taux | Cible | Manque |
|---|---:|---:|---:|---:|---:|---:|---:|
| Français | 1 000 | 521 | 214 | 346 → 346 | 34,60 % | 38 % | 34 |
| Anglais | 1 000 | 541 | 230 | 369 → 369 | 36,90 % | 42 % | 51 |
| Turc | 1 000 | 342 | 146 | 243 → 244 | 24,40 % | 28 % | 36 |
| Allemand | 1 000 | 503 | 235 | 353 → 353 | 35,30 % | 35 % | 0 |
| Espagnol | 1 000 | 547 | 225 | 383 → 383 | 38,30 % | 38 % | 0 |
| Italien | 1 000 | 519 | 208 | 355 → 356 | 35,60 % | 36 % | 4 |
| Chinois | 1 000 | 596 | 309 | 463 → 463 | 46,30 % | 48 % | 17 |
| Coréen | 664 | 161 | 72 | 114 → 114 | 17,17 % | 20 % | 19 |
| Japonais | 1 000 | 783 | 482 | 668 → 668 | 66,80 % | 68 % | 12 |
| **Total** | **8 664** | **4 513** | **2 121** | **3 294 → 3 296** | **38,04 %** | | **173** |

Les essais en paire passent de 3 272 à 3 274 trios corrects. Avec neuf langues activées, le résultat passe de 3 216 à 3 218. Les premiers choix restent à 2 108 et 2 077 respectivement. Les résultats du téléphone correspondent à ceux de la JVM pour chaque langue seule puis avec les neuf activées. Les objectifs du tableau concernent la langue seule.

## Ce qui limite la progression

Le réseau GRU partage ses paramètres entre les neuf langues. Il lit jusqu’à huit unités et tient compte des fragments de mots en turc et en coréen. Il départage les propositions secondaires dans les situations où la calibration et les contrôles historiques permettent de le faire. Il conserve le premier choix et les douze formes proposées. L’application continue à fonctionner hors ligne pour la saisie.

Sur le jeu principal, **4 151 réponses sont absentes des douze candidats**. Sur les 1 217 autres erreurs, le réseau n’intervient que dans une partie des cas. La [mesure du potentiel](reach374.py) compte les positions où il intervient, puis celles où le trio échoue alors que la réponse est disponible parmi les douze. Le maximum optimiste suppose qu’on récupère toutes ces réponses sans en perdre aucune, à activation et liste constantes. Les règles finales peuvent encore limiter ce gain. Les réponses du test ne sont jamais fournies au modèle.

| Langue | Interventions | Trios modifiés avant affichage | Erreurs avec réponse accessible | Maximum optimiste | Seuil |
|---|---:|---:|---:|---:|---:|
| Français | 61 | 16 | 11 | 357 | 380 |
| Anglais | 8 | 1 | 1 | 370 | 420 |
| Turc | 160 | 49 | 11 | 255 | 280 |
| Allemand | 210 | 18 | 24 | 377 | 350 |
| Espagnol | 65 | 7 | 10 | 393 | 380 |
| Italien | 9 | 4 | 2 | 358 | 360 |
| Chinois | 45 | 5 | 6 | 469 | 480 |
| Coréen | 182 | 1 | 6 | 120 | 133 |
| Japonais | 95 | 0 | 6 | 674 | 680 |

**Aucun des sept écarts ne peut être comblé par le seul reclassement des positions actuellement traitées.** En anglais, une seule erreur est accessible sur les 51 à récupérer. En coréen, les fragments apportent une représentation des entrées inconnues, tandis que le vocabulaire de sortie reste identique. Un modèle capable de proposer ses propres candidats et une activation validée sur davantage de contextes seraient nécessaires pour dépasser cette limite. La faisabilité des neuf seuils sous les contraintes de taille et de latence reste à démontrer.

## Comparaison des mêmes positions

Les [onze séries historiques](paired374.py) comparent 393 347 positions. Chaque couple langue et série conserve ou améliore le nombre de premiers choix et de trios corrects face à la construction immédiatement précédente. Le trio progresse de 110 réponses au total, avec 230 gains et 120 pertes individuelles. Un gain dans une langue ne compense pas une baisse dans une autre dans le contrôle de publication.

| Série | Positions | Premier choix | Trio avant → après | Gains | Pertes |
|---|---:|---:|---:|---:|---:|
| Principale | 8 664 | 2 121 | 3 294 → 3 296 | 2 | 0 |
| Requêtes MASSIVE historiques | 911 | 265 | 386 → 386 | 0 | 0 |
| Discussions OASST2 historiques | 778 | 133 | 230 → 231 | 1 | 0 |
| Autres requêtes | 22 606 | 6 288 | 9 384 → 9 390 | 8 | 2 |
| Questions coréennes | 323 | 10 | 25 → 25 | 0 | 0 |
| Discussions courtes | 42 | 5 | 13 → 13 | 0 | 0 |
| Discussions longues | 23 | 3 | 7 → 7 | 0 | 0 |
| Série 1 | 90 000 | 15 996 | 25 212 → 25 237 | 58 | 33 |
| Série 2 | 90 000 | 14 441 | 23 355 → 23 373 | 53 | 35 |
| Série 3 | 90 000 | 13 817 | 22 543 → 22 573 | 57 | 27 |
| Série 4 | 90 000 | 13 706 | 22 241 → 22 269 | 51 | 23 |

Sur les 4 949 cas latins de [complétion](prefix374.py), le trio avant la première lettre passe de 1 381 à 1 382. Après une puis deux lettres, les scores restent à 2 238 et 2 590. Les premiers choix restent à 852, 1 723 et 2 097. Les trente changements de langue simulés sont détectés dès le premier mot.

### Contrôles complémentaires

Le [second tirage des phrases courtes](reserve374.py) gagne trois trios au total. Il révèle deux baisses par rapport à la référence immédiate. En anglais, le trio passe de 1 858 à 1 857 sur 5 000. En chinois, il passe de 1 191 à 1 189 sur 2 973. Ces baisses figurent dans le contrôle de publication, même si les faibles écarts ne suffisent pas à démontrer une dégradation générale.

Les [phrases longues](long374.py) gagnent neuf réponses sur 48 737. Les [échanges Aya réservés](dialogues374.py) se répartissent en 490 cas au tirage restreint et 10 863 cas complémentaires. Ces derniers gagnent sept réponses, six en turc et une en français. Aucune saisie personnelle du P26 ne sert à l’entraînement. Les phrases complètes sont séparées par empreinte. Des fragments ou paraphrases peuvent être partagés et les contrôles historiques ont servi à écarter des variantes. Les résultats ne prouvent pas une parité avec SwiftKey ou BB10.

## Contribution des trois changements

Le [flux enrichi](../scripts/dialogues374.py) ajoute **402 538 séquences** à celles du modèle précédent. Il utilise des échanges OpenAssistant et le lot d’entraînement [Aya](https://huggingface.co/datasets/CohereLabs/aya_dataset), en complément des sources antérieures. Le tirage équilibré retient 1 837 034 séquences dont 192 010 issues des ajouts. Le GRU apprend sur 15 590 070 transitions, en cinq époques. Le [détail des sources et des règles d’activation](models-v374.md) et le [banc des variantes](recurrent374.py) permettent de reproduire les essais.

Les colonnes indiquent le nombre de trios corrects. Le témoin sans nouveaux dialogues réapprend aussi les vocabulaires et modifie le volume d’entraînement. Celui sans fragments conserve les mêmes fenêtres et désactive les trois entrées supplémentaires en turc et coréen. Tous les poids récurrents sont réentraînés pour chaque témoin. Une différence sur une autre langue est donc possible. Les écarts ne s’additionnent pas.

| Série | Positions | Sans GRU | GRU sans nouveaux dialogues | GRU sans fragments | GRU complet |
|---|---:|---:|---:|---:|---:|
| Principale | 8 664 | 3 294 | 3 297 | 3 292 | 3 296 |
| Requêtes historiques | 911 | 386 | 386 | 386 | 386 |
| Discussions historiques | 778 | 230 | 230 | 231 | 231 |
| Autres requêtes | 22 606 | 9 384 | 9 392 | 9 387 | 9 390 |
| Questions coréennes | 323 | 25 | 25 | 25 | 25 |
| Aya, tirage restreint | 490 | 139 | 139 | 139 | 139 |
| Aya, tirage complémentaire | 10 863 | 3 192 | 3 194 | 3 195 | 3 199 |
| Phrases courtes | 37 954 | 13 605 | 13 599 | 13 606 | 13 608 |
| Phrases longues | 48 737 | 16 203 | 16 211 | 16 204 | 16 212 |

En turc, le modèle complet obtient 244 trios sur le jeu principal, contre 241 sans fragments et 246 sans nouveaux dialogues. En coréen, les quatre variantes obtiennent 114. Sur les 323 questions coréennes, la couche récurrente intervient 143 fois et ne modifie aucun trio avant affichage. Le bénéfice des nouvelles données dépend du type de texte. Le lot Aya complémentaire et les phrases courtes en bénéficient davantage que les requêtes historiques.

### Diagnostic sur ordinateur sans limite de taille

Le [calcul sans élagage](full_context374.py) garde toutes les suites contiguës observées pour les contextes utiles aux mesures. Le classement fusionne les fréquences et les rangs du clavier avant les règles d’affichage. Cette expérience utilise les contextes du banc pour limiter la mémoire sur ordinateur. Elle ne produit aucun modèle distribué. Les scores avant affichage peuvent différer de ceux du P26 en chinois et coréen.

| Langue | Liste actuelle avant affichage | Liste élargie, flux SK74 | Liste élargie, flux avec dialogues | Seuil |
|---|---:|---:|---:|---:|
| Français | 346 | 360 | 360 | 380 |
| Anglais | 369 | 410 | 410 | 420 |
| Turc | 244 | 262 | 261 | 280 |
| Allemand | 353 | 378 | 378 | 350 |
| Espagnol | 383 | 397 | 393 | 380 |
| Italien | 356 | 404 | 407 | 360 |
| Chinois | 469 | 489 | 489 | 480 |
| Coréen | 115 | 108 | 106 | 133 |
| Japonais | 668 | 692 | 690 | 680 |
| **Total** | **3 303** | **3 500** | **3 494** | |

Cette simulation franchit cinq seuils sur neuf. La [mesure du vocabulaire](support374.py) relève en coréen 181 positions sur 664 dont la cible est absente du vocabulaire de sortie et 476 paires consécutives jamais observées, même dans le flux enrichi complet. Pour l’anglais, seules deux cibles sont absentes du flux. L’amélioration des choix entre plusieurs suites plausibles est donc aussi importante que l’élargissement du vocabulaire.

## Validation sur le P26

L’APK signé occupe **39 857 510 octets**, soit 39,86 Mo en unités décimales. L’augmentation est de 53 313 octets. L’index GR74 de 1 334 508 octets est en grande partie compensé par la compression réversible de deux familles de tables, qui économise 1 289 856 octets avant empaquetage. Les 45 tables relues sur Android sont identiques aux index sources. Les empreintes du DEX, des ressources de modèle et de la bibliothèque native ont été contrôlées dans le banc isolé.

### Prédictions

Le [test Java contre PyTorch](sequence374.py) compare 864 scores à partir des poids quantifiés. Le [test ARM64 contre Java](sections374.py) en compare 6 912 directement sur l’appareil. Dans les deux cas, l’écart absolu maximal est de 0,0000024. Le seuil fixé est 0,0002. Les intervalles ci-dessous correspondent au minimum et au maximum des 95ᵉ centiles des neuf langues, en millisecondes.

| Passage | Langue seule | Neuf langues activées |
|---|---:|---:|
| 3.7.4 actuelle, première passe | 0,264 à 0,320 | 0,278 à 0,397 |
| 3.7.4 précédente | 0,252 à 0,292 | 0,270 à 0,392 |
| 3.7.3 | 0,535 à 0,740 | 0,545 à 0,895 |
| 3.7.4 actuelle, deuxième passe | 0,279 à 0,351 | 0,278 à 0,407 |

Le plus haut 95ᵉ centile de la nouvelle construction reste inférieur à 0,5 ms. Ce seuil ne garantit pas que chaque prédiction individuelle arrive en moins de 0,5 ms.

### Swipe

Le [filtre ARM64](../daemon/swipe_filter.cpp) écarte les trajets dont le coût minimal est déjà trop élevé. La [phase Java](../android/src/com/zinwa/p26touch/GlideDecoder.java) réutilise la géométrie des mots du dictionnaire public. Le service tactile est inchangé. Le tableau donne les médianes de six essais répétés et la médiane de la série principale. Chaque processus mesure deux cents passages après soixante passages de chauffe sur un tracé de dix points.

| Langues actives | 3.7.3 répétée | 3.7.4 répétée | 3.7.4 série principale | Seuil |
|---|---:|---:|---:|---:|
| Français | 122,3 µs | 90,2 µs | **90 µs** | < 100 µs |
| Français et anglais | 161,9 µs | 90,0 µs | 85 µs | < 200 µs |
| Six langues latines | 333,7 µs | 168,5 µs | 191 µs | < 600 µs |
| Neuf langues | 532,6 µs | 320,0 µs | 333 µs | < 500 µs |

La série principale française était à 106 µs sur l’APK précédent. Les six mesures françaises répétées lors de cet ancien passage étaient à 86,5 µs en médiane. Ces chiffres varient entre sessions. La [comparaison alternée](device/bench/french374.sh) reprend les deux APK dans une même session, en quatre blocs dans l’ordre précédent, actuel, actuel, précédent. Deux séries incomplètes arrêtées lors de la mise en veille sont archivées à part. La série complète comporte 36 passages, écran allumé. Le tableau donne la médiane des six valeurs de chaque indicateur par APK.

| Français seul | 3.7.4 précédente | 3.7.4 actuelle |
|---|---:|---:|
| Tracé fixe, médiane | 103,0 µs | **96,1 µs** |
| Tracé fixe, 95ᵉ centile | 200,2 µs | 162,8 µs |
| 1 200 gestes variés, médiane | 95,5 µs | **83,0 µs** |
| 1 200 gestes variés, 95ᵉ centile | 214,0 µs | 185,5 µs |
| Prédiction du mot suivant, 95ᵉ centile | 274,5 µs | 279,0 µs |

Le temps médian baisse de 6,7 % sur le tracé fixe et de 13,1 % sur les tracés variés. Les deux APK obtiennent à chaque passage 1 085 premiers choix et 1 196 trios justes sur les mêmes 1 200 gestes. Avec la chronologie, les scores restent à 1 075 et 1 195. Les prédictions du mot suivant restent à 214 premiers choix et 346 trios sur 1 000.

Sur le tracé fixe, cinq médianes de la version actuelle passent sous 100 µs et la sixième atteint 100 µs. Une dernière série séparée de six essais avec le protocole de la série principale donne 100, 100, 90, 96, 99 et 100 µs, soit 99,5 µs en médiane. Sur les gestes variés de cette série, la médiane vaut 84 µs. Le passage sous le seuil sur la médiane globale ne garantit donc pas un temps inférieur à 100 µs à chaque essai.

### Reconnaissance dans les neuf langues

Sur 10 800 tracés synthétiques, soit 1 200 par langue, les versions 3.7.3 et 3.7.4 obtiennent chacune 9 505 premiers choix et 10 439 trios corrects. Les résultats tenant compte de la chronologie du geste sont de 9 478 premiers choix et 10 432 trios. Les 30 000 comparaisons entre le classement ARM64 et Java sont identiques. Les trois dispositions retrouvent les mêmes 268 076 entrées du lexique.

| Langue | Premier choix | Trio | Trio avec chronologie | 95ᵉ centile des trajets 3.7.3 → 3.7.4 |
|---|---:|---:|---:|---:|
| Français | 1 085 | 1 196 | 1 195 | 305 → 206 µs |
| Anglais | 1 160 | 1 200 | 1 200 | 260 → 170 µs |
| Turc | 1 147 | 1 199 | 1 199 | 218 → 139 µs |
| Allemand | 1 166 | 1 199 | 1 199 | 266 → 171 µs |
| Espagnol | 1 157 | 1 200 | 1 200 | 259 → 151 µs |
| Italien | 1 149 | 1 200 | 1 200 | 227 → 148 µs |
| Chinois | 899 | 1 099 | 1 099 | 215 → 121 µs |
| Coréen | 1 133 | 1 195 | 1 195 | 277 → 167 µs |
| Japonais | 609 | 951 | 945 | 209 → 111 µs |

Les 54 000 relectures des gestes après une touche physique comprennent les rejets du service tactile. La cible figure dans les trois propositions 10 327 fois à 500 ms et 10 312 fois aux intervalles de 50, 100, 200 et 300 ms. La perte est de 15 sur 10 800 pour chaque intervalle rapproché. Les flux de test des deux constructions concordent.

### Chargement et mémoire

| Neuf langues, 30 mesures par état | Médiane | 95ᵉ centile | Maximum |
|---|---:|---:|---:|
| Première liste sans cache | 48,5 ms | 61 ms | 62 ms |
| Chargement complet sans cache | 325,5 ms | 337 ms | 337 ms |
| Première liste avec cache | 51 ms | 61 ms | 63 ms |
| Chargement complet avec cache | 279 ms | 292 ms | 297 ms |

La première liste peut provenir de la seule langue principale. Le chargement complet inclut les dictionnaires et le Swipe. Le cache des trajectoires publiques occupe 18 143 944 octets. Les vérifications de corruption, de changement de disposition, de changement de langues et de réutilisation sont passées.

Les **64 mesures alternées** montrent une hausse du coût. Les médianes sans cache passent de 316 à 330 ms, celles avec cache de 265,5 à 283 ms. La valeur maximale sur la nouvelle construction est de 348 ms. Les deux relevés de mémoire Java par version passent de 79 à 85 Mio. Cette mesure exclut notamment les mappages natifs et ne représente pas la mémoire totale du processus.

## Contrôles fonctionnels

Les dix-sept séries d’évaluation sur ordinateur sont terminées. Les contrôles de version 3.7.0 à 3.7.4 et l’audit Java et C++ sont passés. Les trois dispositions de clavier cumulent 16 716 corrections et 13 284 textes préservés sur 30 000 cas contrôlés. Les 3 000 scénarios de saisie mixte sont conformes. Les tests de mode privé, d’annulation et d’effacement ont réussi.

La première compilation du [test exhaustif du Swipe](swipe.py) a échoué. En supprimant les étapes d’élimination anticipée, le banc retirait également la création du tracé de référence. Le banc corrigé recalcule ce tracé sans cache et sans élimination anticipée. Sur 10 000 comparaisons, toutes les listes concordent avec celles du décodeur optimisé. La correction concerne uniquement le test. Le binaire installé reste celui évalué sur l’appareil.

Sur 1 000 phrases naturelles ASCII par langue, le clavier modifie 67 phrases en français, 38 en anglais, 394 en turc, 50 en allemand, 76 en espagnol et 100 en italien. Ces résultats sont identiques à la référence et incluent la restitution des accents. Ils ne mesurent pas directement les surcorrections.

Les 29 contrôles du mécanisme de mise à jour intégré ont réussi dans l’application de test. L’installation sur le P26 passe par ADB en conservant les données et le certificat de signature.

### Frappe dans l’application installée

L’application de validation envoie des événements de touche au clavier actif dans un éditeur dédié. Elle compare le texte obtenu à la chaîne attendue, espaces et retours à la ligne compris.

| Configuration | Scénarios réussis | Touches simulées |
|---|---:|---:|
| Français | 72/72 | 1 397 |
| Français et anglais | 216/216 | 4 254 |
| Turc | 300/300 | 7 595 |
| Allemand | 300/300 | 6 630 |
| Espagnol | 300/300 | 6 943 |
| Italien | 300/300 | 6 560 |
| Chinois | 4/4 | 34 |
| Japonais | 4/4 | 39 |
| Coréen | 4/4 | 38 |
| **Total** | **1 500/1 500** | **33 490** |

En chinois, japonais et coréen, la saisie se limite à quatre vérifications de composition par langue. Les gestes d’un pouce, la mécanique des touches et la latence de l’écran restent hors de ce protocole.

Après les essais, le français seul et la disposition QWERTZ ont été rétablis. Les trois applications temporaires ont été retirées. L’empreinte de l’APK installé correspond à celle du fichier local. Le service tactile a conservé le même binaire et le même processus.

## Décision de publication

La commande `python3 tests/gate374.py audit/v374-sequence --compare --generation --context --learning --sequence` renvoie le code 1. Le bilan comporte **272 contrôles réussis et 10 en échec**.

- Sept cibles de prédiction du trio restent manquées, en français, anglais, turc, italien, chinois, coréen et japonais.
- Deux reculs du premier choix face à la [première construction 3.7.4](validation-initiale-v374.md) persistent. Les discussions allemandes passent de 5 à 3 réussites sur 40. Les discussions longues espagnoles passent de 1 à 0 sur 3. Ces deux écarts étaient déjà présents sur `6fa5b12c`.
- Le contrôle des phrases courtes complémentaires signale ensemble les deux reculs du trio face à `6fa5b12c`, en anglais et en chinois.

L’APK reste installé pour essai. Aucun envoi sur GitHub, tag ou paquet de mise à jour public n’a été créé. Les relevés du téléphone, les sorties des variantes, les poids et les APK sont conservés localement dans `audit/v374-sequence`.

| Fichier | SHA-256 |
|---|---|
| P26TouchSuite.apk | `81aba76c59cfa142e9ad30b0acda7294ab9991e4f2cafc40508094ce7428c2e3` |
| sequence.idx | `659a143124cf1e08f6626cbbe5bacdfd40f1645917c47d9b2d1e181d293198fa` |
| p26-touchd | `8cb6f4f37e1323f4452b2919d81daf624a216850dca987c2436c24cafe0f1d79` |
