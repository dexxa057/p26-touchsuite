# Validation de P26 TouchSuite v3.7.1

Le paquet Android porte le code 16. L’APK conserve le certificat de signature de la v3.7.0. Les contrôles portent sur le clavier, son service ARM64 et les fichiers distribués. Aucun redémarrage ni installation du module Magisk n’est nécessaire pour ces essais.

## Prédiction du mot suivant

Un essai porte sur une position choisie par empreinte dans une phrase réservée. Chaque langue est évaluée seule, sans apprentissage et avec les propositions d’expressions désactivées. Le premier choix correspond à la colonne centrale. Le chinois et le japonais sont mesurés au caractère, le coréen par unité espacée. Une comparaison directe entre langues serait trompeuse.

La comparaison suivante utilise les mêmes données et le même programme avec puis sans le classement complémentaire. Les [règles de séparation](models-v371.md) réservent ce second jeu après les choix de modèle. Il contient 36 895 phrases de Tatoeba et 53 105 fragments encyclopédiques, à raison de 10 000 exemples par langue. La flèche va du classement de référence au classement de la v3.7.1.

| Langue | Premier choix | Parmi les trois | Taux final |
|---|---:|---:|---:|
| FR | 1 105 → 1 218 | 1 990 → 2 110 | 21,10 % |
| EN | 1 337 → 1 466 | 2 274 → 2 333 | 23,33 % |
| TR | 811 → 875 | 1 354 → 1 472 | 14,72 % |
| DE | 921 → 1 000 | 1 656 → 1 760 | 17,60 % |
| ES | 1 306 → 1 397 | 2 266 → 2 372 | 23,72 % |
| IT | 1 075 → 1 190 | 1 994 → 2 099 | 20,99 % |
| ZH | 1 153 → 1 196 | 1 864 → 1 980 | 19,80 % |
| KO | 55 → 249 | 248 → 483 | 4,83 % |
| JA | 2 502 → 2 521 | 4 182 → 4 232 | 42,32 % |
| **Total** | **10 265 → 11 112** | **17 828 → 18 841** | **20,93 %** |

Le taux de réussite parmi trois propositions passe de 19,81 % à 20,93 %, soit 1 013 réponses supplémentaires. Sur les six langues latines, le nombre théorique de frappes évitées passe de 37 657 à 40 794 sur 390 411, soit de 9,65 % à 10,45 %. Cette estimation suppose qu’une proposition correcte est toujours choisie en un geste, espace compris. Elle ne modélise ni le temps de lecture ni les gestes manqués. Les mesures de ce rapport ne permettent pas de conclure à une parité avec un clavier commercial.

Le premier jeu complémentaire, utilisé pour sélectionner la politique de classement, passe de 13 351 à 14 955 réponses parmi les trois sur 90 000 exemples. Le sous-ensemble OpenAssistant passe de 2 816 à 3 002 sur 13 784. Il est dominé par l’anglais et l’espagnol. Le jeu Tatoeba historique donne les résultats suivants.

| Langue | Effectif | Premier choix avant → après | Parmi les trois avant → après | Objectif parmi les trois |
|---|---:|---:|---:|---:|
| FR | 1 000 | 150 → 150 | 284 → 285 | 38 % |
| EN | 1 000 | 180 → 189 | 305 → 307 | 42 % |
| TR | 1 000 | 93 → 96 | 164 → 164 | 28 % |
| DE | 1 000 | 153 → 151 | 260 → 260 | 35 % |
| ES | 1 000 | 186 → 178 | 294 → 296 | 38 % |
| IT | 1 000 | 170 → 164 | 276 → 280 | 36 % |
| ZH | 1 000 | 267 → 270 | 379 → 387 | 48 % |
| KO | 664 | 17 → 22 | 30 → 36 | 20 % |
| JA | 1 000 | 393 → 393 | 588 → 590 | 68 % |
| **Total** | **8 664** | **1 609 → 1 613** | **2 580 → 2 605** | |

Aucune langue n’atteint sa cible sur le jeu historique. Le premier choix recule en allemand, espagnol et italien malgré la stabilité ou la progression du trio.

## Correction et édition

[layouts371.py](layouts371.py) rejoue les 5 000 cas de [language.py](language.py) et les 5 000 cas de [multilingual.py](multilingual.py) sur QWERTZ, QWERTY et AZERTY. Le banc traduit chaque lettre en position physique et compare la sortie après suppression des espaces finaux. Les 16 716 corrections et les 13 284 cas à préserver sont exacts. Ces 30 000 essais sont corrélés et réutilisent des constructions connues du développement. Ils ne suffisent pas à établir un taux d’erreur inférieur à 0,5 % dans les messages quotidiens.

[mixed371.py](mixed371.py) ajoute 1 000 combinaisons par configuration, avec 750 textes à conserver et 250 à corriger. Avant protection des pronoms français, 140 textes étaient modifiés à tort avec FR + EN + TR, 150 avec les six langues latines et 150 avec les neuf langues. La protection de « je », « on » et « il » après un changement de langue donne 1 000 sorties exactes sur 1 000 dans chacune des trois configurations. Les 20 phrases ciblées de [switching.tsv](switching.tsv) passent dans les trois configurations.

La suite de régression comprend les décisions différées, la restauration après annulation, les mots personnels, les champs sensibles, le presse-papiers, les trois colonnes de sélection, la suppression dans les deux sens, les raccourcis, le refus des expressions, la persistance et la purge du profil moteur. Le test anglais historique corrige 117 fautes sur 118 et préserve 102 formes valides sur 102.

### Préservation de phrases naturelles

[natural371.py](natural371.py) sélectionne dans chaque langue latine 1 000 phrases réservées de Tatoeba, limitées aux lettres ASCII et aux espaces après retrait de la ponctuation finale. La comparaison ignore la casse. Cette contrainte exclut les accents présents dans les entrées et peut surreprésenter des constructions particulières. Les sorties qui diffèrent sont comptées sans jugement grammatical. Une modification peut être légitime, ou constituer une surcorrection.

| Langue | Phrases modifiées en v3.7.0 | Phrases modifiées en v3.7.1 | Mots modifiés en v3.7.1 quand la longueur reste identique |
|---|---:|---:|---:|
| FR | 67 | 67 | 67 / 5 986 |
| EN | 38 | 38 | 39 / 6 679 |
| TR | 394 | 394 | 445 / 3 923 |
| DE | 50 | 50 | 50 / 5 675 |
| ES | 76 | 76 | 85 / 5 823 |
| IT | 100 | 100 | 103 / 5 522 |

Une phrase française et une allemande changent de nombre de mots. Les nombres agrégés sont identiques à ceux mesurés avec le code v3.7.0 sur le même lot. Le taux de modification reste particulièrement élevé en turc. Deux régressions ont été corrigées pendant le développement de la v3.7.1. « Di lo que piensas » et « Esto es justo la cosa que necesitas » conservent leur relatif. La règle des interrogatives s’applique en début de phrase. Le lot est donc aussi un contrôle de régression.

## Protocole logiciel

Lancer les tests depuis la racine du dépôt. Les besoins de l’environnement Android et les commandes de compilation sont dans le [README](../README.md). Les [instructions de préparation des données](models-v371.md) détaillent le contenu du répertoire externe DATA et les essais de prédiction.

```bash
bash scripts/build.sh
python3 scripts/verify_v3_audit.py
python3 tests/assets371.py
python3 tests/language.py
python3 tests/multilingual.py
python3 tests/release370.py
python3 tests/release371.py
python3 tests/switching.py
python3 tests/mixed371.py
python3 tests/layouts371.py
python3 tests/swipe.py
python3 tests/natural371.py "$DATA"
python3 tests/predictions.py "$DATA"
```

[assets371.py](assets371.py) vérifie les index, leur ordre, les références de mots, les ressources effectivement empaquetées, l’architecture ARM64 et l’identité des trois copies du service natif. [swipe.py](swipe.py) compare le classement Java à une version sans index de sélection ni abandon anticipé du calcul de distance. Sur 10 000 tracés pseudo-aléatoires, les listes ordonnées sont identiques. Les rejets géométriques de départ, d’arrivée et de longueur restent communs aux deux chemins.

Pour le P26, suivre le [protocole sur appareil](device/README.md). Les résultats de frappe proviennent du champ de l’application temporaire. Les tests de performance exécutent le DEX, les données et le filtre ARM64 de l’APK sous un identifiant Android indépendant, avec un profil vierge.

## Frappe sur le Zinwa P26

Les 1 500 essais ont été exécutés sur le P26 avec la compilation v3.7.1 identifiée par SHA-256 `7e74b218cf8c7dcf916a7b84cb2e70cd5a48ed65f31c6783d596816698ea083e`. Les séries réalisées avant les correctifs de frappe ont été rejouées. Le téléphone s’est ensuite verrouillé pendant les mesures de Swipe. La répétition supplémentaire du banc de saisie n’a donc pas démarré après l’ultime modification, limitée au classement des tracés.

L’APK final installé et distribué porte l’empreinte `bc37d84d16fc0aecfac78444b152635620cb3c69948acafe1531a3bd214def24`. La comparaison des sorties `dexdump -d` du SDK 35, hors adresses physiques et numéros de ligne source, identifie une seule différence parmi les 894 méthodes compilées, dans `GlideDecoder.scoreGlideEntry`. Toutes les ressources, les modèles et les binaires natifs sont identiques. Les tests de frappe ci-dessous ne font aucun appel à ce calcul de trajectoire. Les 30 000 essais de frappe sur ordinateur, les contrôles d’édition, les tests de prédiction et toutes les mesures de Swipe sur appareil ont été relancés après ce changement.

| Configuration | Contrôles | Sorties exactes | Appuis |
|---|---|---:|---:|
| FR | Entrée tenue et 60 phrases | 72 / 72 | 1 397 |
| FR + EN | Possessifs et Entrée brève ou tenue | 27 / 27 | 362 |
| FR + EN | Édition, annulation et champs sensibles fictifs | 25 / 25 | 355 |
| FR + EN | Phrases, Envoyer et Rechercher | 164 / 164 | 3 537 |
| TR | Corrections et conservation | 300 / 300 | 7 595 |
| DE | Corrections et conservation | 300 / 300 | 6 630 |
| ES | Corrections et conservation | 300 / 300 | 6 943 |
| IT | Corrections et conservation | 300 / 300 | 6 560 |
| ZH | Conversion pinyin | 4 / 4 | 34 |
| JA | Conversion romaji | 4 / 4 | 39 |
| KO | Composition 2-Bulsik | 4 / 4 | 38 |
| **Total** | **619 scénarios repris et 881 essais ajoutés** | **1 500 / 1 500** | **33 490** |

Les 33 490 appuis ont été vus avant le passage par l’IME. Le champ final est comparé en incluant les espaces, la casse et les sauts de ligne. L’application intercepte les actions de l’éditeur localement. Le clavier utilise le périphérique Android virtuel du P26 en disposition QWERTZ. Les événements injectés ne permettent pas de mesurer les contacts mécaniques, la prise en main ou le comportement de chaque application tierce. Le français seul a été rétabli.

## Swipe sur le P26

Les mesures sur le tracé fixe de dix points sont des temps de décodage, hors capteur et dessin du bandeau. Chaque ligne compte 60 passages de chauffe et 200 répétitions chronométrées. Les durées de chargement mesurent un seul démarrage du décodeur par configuration. La v3.7.0 passe avant la v3.7.1. La fréquence CPU, l’état de l’écran, la température et les caches peuvent affecter les résultats.

| Langues actives | Médiane v3.7.0 | Médiane v3.7.1 | p95 v3.7.1 | Cible médiane | Chargement avant → après |
|---|---:|---:|---:|---:|---:|
| FR | 0,191 ms | 0,132 ms | 0,201 ms | < 0,10 ms | 441 → 426 ms |
| FR + EN | 0,456 ms | 0,178 ms | 0,279 ms | < 0,20 ms | 725 → 678 ms |
| Six langues latines | 3,173 ms | 0,277 ms | 0,443 ms | < 0,60 ms | 2 147 → 1 812 ms |
| Neuf langues | 7,503 ms | 0,880 ms | 1,022 ms | < 1,00 ms | 2 663 → 2 370 ms |

Trois des quatre cibles de médiane sont atteintes. Le français seul reste au-dessus de 0,10 ms et le chargement à neuf langues dépasse la cible de 1 s. Les temps varient entre sessions. Par exemple, la v3.7.0 sur neuf langues a aussi donné 3,051 ms lors d’une autre série. Le même APK v3.7.1 avec le filtre natif désactivé mesure 5,852 ms en médiane sur neuf langues. La présélection native est conservée pour son bénéfice en multilingue. Les mesures sur un seul tracé n’établissent pas une accélération uniforme sur chaque geste.

Les fichiers projetés en mémoire et les trajectoires préparées ont un coût. La taille de l’APK passe de 20 924 825 à 54 070 526 octets. La lecture ponctuelle du tas Android dans le processus de mesure à neuf langues passe de 149 à 196 Mio. À six langues elle passe de 123 à 148 Mio. Ces relevés dépendent du ramasse-miettes et ne représentent pas la mémoire résidente totale. Le chargement avec une seule langue asiatique passe de 197–210 ms à 275–285 ms.

### Gestes variés

Pour chaque langue seule, 600 entrées sont tirées du dictionnaire et tracées chacune deux fois, avec et sans perturbation. Les deux versions reçoivent les mêmes trajectoires. La médiane et le p95 suivants portent sur ces 1 200 parcours variables par langue. Les lectures du pinyin, du coréen et du romaji peuvent correspondre à plusieurs mots distincts.

| Langue | Médiane v3.7.0 → v3.7.1 en ms | p95 v3.7.1 en ms | Premier choix v3.7.1 | Parmi les trois v3.7.0 → v3.7.1 |
|---|---:|---:|---:|---:|
| FR | 1,377 → 0,218 | 0,503 | 1 029 | 1 187 → 1 187 |
| EN | 1,217 → 0,189 | 0,416 | 1 130 | 1 199 → 1 199 |
| TR | 1,232 → 0,169 | 0,379 | 1 106 | 1 195 → 1 195 |
| DE | 1,557 → 0,198 | 0,433 | 1 151 | 1 198 → 1 198 |
| ES | 1,083 → 0,167 | 0,438 | 1 140 | 1 199 → 1 199 |
| IT | 1,110 → 0,176 | 0,400 | 1 115 | 1 198 → 1 198 |
| ZH | 1,077 → 0,175 | 0,380 | 840 | 1 072 → 1 072 |
| KO | 1,611 → 0,237 | 0,530 | 1 076 | 1 183 → 1 183 |
| JA | 0,924 → 0,161 | 0,377 | 556 | 896 → 895 |
| **Total** | | | **9 143 / 10 800** | **10 327 → 10 326** |

La reconnaissance au premier choix est identique en nombre dans chaque langue. Le japonais perd une réponse parmi les trois. Le petit contrôle historique à neuf langues donne 64/72 en première position et 72/72 parmi les trois dans les deux versions.

Le filtre [ARM64 NEON](../daemon/swipe_filter.cpp) présélectionne des trajectoires quantifiées, puis Java recalcule les scores en pleine précision. Lors du développement, le tracé coréen 1 250 du masque 128 a révélé que le classement pouvait ignorer une meilleure lecture d’un mot déjà présent. Le moteur conserve désormais la meilleure distance pour ce mot. Après correction, les classements Java et ARM64 de la v3.7.1 sont identiques sur les 30 000 comparaisons, soit 2 500 par configuration. Cette équivalence porte sur les deux chemins de la nouvelle version. Elle ne garantit pas les mêmes résultats que la v3.7.0.
