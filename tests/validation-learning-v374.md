# P26 TouchSuite 3.7.4 · Contextes à mot variable

Archive du test de la construction `6fa5b12c`. La [validation du modèle récurrent](validation-sequence-v374.md) présente la construction suivante.

**Publication GitHub suspendue.** Les trois suggestions visibles contiennent la suite attendue **3 294 fois sur 8 664 (38,02 %)**. Le gain est de 24 réponses, soit 0,28 point de pourcentage. L’allemand et l’espagnol franchissent leur seuil en langue seule. Il manque encore **175 réponses** correctes réparties sur sept langues. Un surplus dans une langue ne couvre aucun déficit ailleurs.

[Construction précédente](validation-wb-v374.md) · [Données et reproduction](models-v374.md) · [Banc P26](device/README.md) · [Critères de publication](gate374.py)

## Prédiction par langue

La référence est l’APK `5a59aa16`. La construction installée est `6fa5b12c`. Les deux portent le code Android 19. Le premier choix occupe le centre de la barre. Les mesures du trio utilisent les suggestions finales et celles des douze candidats précèdent les règles d’affichage. La personnalisation et les expressions sont désactivées. Le comptage ignore la casse. Les unités sont des mots dans les langues latines, des caractères en chinois et japonais et des blocs séparés par des espaces en coréen.

| Langue | Essais | Douze avant → après | Premier choix avant → après | Trio avant → après | Trio | Cible | Manque |
|---|---:|---:|---:|---:|---:|---:|---:|
| Français | 1 000 | 519 → 521 | 210 → 214 | 340 → 346 | 34,60 % | 38 % | 34 |
| Anglais | 1 000 | 541 → 541 | 227 → 230 | 366 → 369 | 36,90 % | 42 % | 51 |
| Turc | 1 000 | 342 → 342 | 145 → 146 | 240 → 243 | 24,30 % | 28 % | 37 |
| Allemand | 1 000 | 502 → 503 | 234 → 235 | 350 → 353 | 35,30 % | 35 % | 0 |
| Espagnol | 1 000 | 545 → 547 | 225 → 225 | 382 → 383 | 38,30 % | 38 % | 0 |
| Italien | 1 000 | 513 → 519 | 208 → 208 | 350 → 355 | 35,50 % | 36 % | 5 |
| Chinois | 1 000 | 596 → 596 | 309 → 309 | 463 → 463 | 46,30 % | 48 % | 17 |
| Coréen | 664 | 161 → 161 | 72 → 72 | 114 → 114 | 17,17 % | 20 % | 19 |
| Japonais | 1 000 | 780 → 783 | 479 → 482 | 665 → 668 | 66,80 % | 68 % | 12 |
| **Total** | **8 664** | **4 499 → 4 513** | **2 109 → 2 121** | **3 270 → 3 294** | **38,02 %** | | **175** |

Avec deux langues activées, le premier choix passe de 2 096 à 2 108 et le trio de 3 248 à 3 272. Avec les neuf langues activées ensemble, le premier choix passe de 2 065 à 2 077 et le trio de 3 193 à 3 216. L’allemand et l’espagnol obtiennent alors respectivement 344 et 364 trios corrects. Les deux objectifs du tableau concernent la configuration à une langue.

### Peut-on atteindre les neuf seuils ?

Les douze candidats contiennent assez de bonnes réponses dans chaque langue pour que les seuils soient mathématiquement possibles. Cette observation suppose un classement parfait des bonnes réponses et ne démontre pas qu’un modèle puisse reconnaître les intentions des utilisateurs. La cible manque entièrement dans 4 151 listes. Sur 1 219 autres positions, elle est dans la liste mais reste hors du trio.

À liste constante et sans aucune perte de réponse actuelle, il faudrait récupérer 5 des 164 occasions restantes en italien, 51 sur 172 en anglais, 37 sur 99 en turc et 19 sur 47 en coréen. Le coréen gagnerait à être évalué avec davantage de données de conversation propres à la langue et une représentation qui sépare la racine des particules. Une extension du même tableau de fréquences ne suffit pas à démontrer la faisabilité.

## Effet de l’architecture et des données

Le [préparateur](../scripts/enrich374.py) complète 5 592 629 phrases de base avec 62 514 phrases longues de Tatoeba et 13 805 énoncés coréens de Chatbot_data. Le nouvel index exploite aussi les discussions publiques présentes dans le flux de base. Cet enrichissement est propre à cette couche du modèle. La version antérieure utilisait déjà certaines sources, dont les dialogues coréens, dans d’autres composants.

Le [compteur](../scripts/skip374.cpp) traite 5 668 948 séquences, soit 41 630 727 unités. Il associe les suites littérales de une à cinq unités à quatre motifs où un seul mot précédent varie. Le [compacteur](../scripts/pack_skip374.py) ajoute 613 697 votes dans 556 512 contextes et 1 422 formes au vocabulaire partagé. Le classificateur à 112 arbres et les poids du réseau restent identiques. La génération des neuf tables a été reproduite à l’octet près.

Le [contrôle de séparation](split374.py) reproduit les 8 664 cas principaux et vérifie que les empreintes des 30 895 phrases de calibration et du flux d’entraînement restent dans les partitions prévues. L’entraînement et le compactage de l’index ne lisent pas les réponses du banc. Les choix de pondération et de volume ont utilisé la calibration et les séries de régression connues. Les résultats sur ces séries ne constituent donc pas une estimation indépendante des performances futures. Des fragments ou des paraphrases peuvent être présents dans d’autres sources.

### Comparaison après fixation de l’APK

Le [test des variantes](experts374.py) conserve le même réseau, les mêmes règles d’affichage et les mêmes entrées. Chaque case compte les trios contenant la bonne réponse. Les deux variantes intermédiaires sont des expériences en mémoire sur ordinateur.

| Jeu | Positions | Référence | Suites contiguës enrichies | Motifs et flux d’origine | Modèle complet |
|---|---:|---:|---:|---:|---:|
| Principal | 8 664 | 3 270 | 3 288 | 3 294 | 3 294 |
| Requêtes historiques | 911 | 386 | 386 | 386 | 386 |
| Discussions historiques | 778 | 225 | 230 | 230 | 230 |
| Autres requêtes | 22 606 | 9 370 | 9 389 | 9 388 | 9 384 |
| Questions coréennes | 323 | 25 | 25 | 25 | 25 |
| Nouveau tirage | 37 954 | 13 487 | 13 590 | 13 591 | 13 605 |

Les motifs à mot variable apportent six réponses sur le jeu principal par rapport aux seules suites contiguës enrichies. À architecture identique, l’apport net des nouvelles phrases est nul sur ce jeu. Le japonais gagne quatre réponses, le français et l’allemand en perdent chacun une et l’italien deux. Le flux enrichi gagne quatorze réponses sur le nouveau tirage et en perd quatre sur les autres requêtes par rapport au flux d’origine. Les 323 questions coréennes n’enregistrent aucun gain.

## Comparaison des mêmes positions

Le [contrôle apparié](paired374.py) porte sur 393 347 positions. Face à `5a59aa16`, chaque langue conserve ou améliore le nombre de réussites dans les onze séries pour le premier choix, le trio et les douze candidats. Ce bilan par série n’implique pas que chaque suggestion soit conservée. Sur le jeu principal, les douze candidats récupèrent 18 réponses et en perdent 4. Le premier choix en gagne 17 et en perd 5. Le trio en gagne 26 et en perd 2. Avant le classement par arbres, on obtient 2 046 premiers choix et 3 211 trios corrects.

| Série | Positions | Douze avant → après | Premier choix avant → après | Trio avant → après |
|---|---:|---:|---:|---:|
| Principale | 8 664 | 4 499 → 4 513 | 2 109 → 2 121 | 3 270 → 3 294 |
| Requêtes MASSIVE historiques | 911 | 495 → 495 | 265 → 265 | 386 → 386 |
| Discussions OASST2 historiques | 778 | 325 → 327 | 131 → 133 | 225 → 230 |
| Autres requêtes | 22 606 | 12 235 → 12 253 | 6 271 → 6 288 | 9 370 → 9 384 |
| Questions coréennes | 323 | 45 → 45 | 10 → 10 | 25 → 25 |
| Discussions courtes | 42 | 21 → 21 | 5 → 5 | 13 → 13 |
| Discussions longues | 23 | 8 → 8 | 3 → 3 | 7 → 7 |
| Série 1 | 90 000 | 35 555 → 35 667 | 15 895 → 15 996 | 25 073 → 25 212 |
| Série 2 | 90 000 | 34 068 → 34 178 | 14 338 → 14 441 | 23 226 → 23 355 |
| Série 3 | 90 000 | 33 344 → 33 431 | 13 747 → 13 817 | 22 429 → 22 543 |
| Série 4 | 90 000 | 33 037 → 33 119 | 13 634 → 13 706 | 22 148 → 22 241 |

### Frappe des premières lettres

Sur 4 949 cas latins, le premier choix passe de 842 à 852 et le trio de 1 360 à 1 381 avant la première lettre. Après une lettre, les deux scores restent à 1 723 et 2 238. Après deux lettres, ils restent à 2 097 et 2 590. Les trente changements de langue simulés sont détectés dès le premier mot.

### Mesures complémentaires

Le [tirage complémentaire](reserve374.py) change la position à prédire dans les phrases courtes réservées. Il exclut les couples entre les cinq dernières unités disponibles et la réponse qui apparaissent dans les jeux fournis. Le tirage a eu lieu après la compilation de l’APK. Les phrases peuvent être communes à plusieurs contrôles. Les résultats sont présentés séparément.

| Langue | Positions | Premier choix avant → après | Trio avant → après |
|---|---:|---:|---:|
| Français | 5 000 | 1 036 → 1 053 | 1 669 → 1 689 |
| Anglais | 5 000 | 1 131 → 1 148 | 1 840 → 1 858 |
| Turc | 5 000 | 774 → 780 | 1 228 → 1 235 |
| Allemand | 5 000 | 914 → 917 | 1 440 → 1 449 |
| Espagnol | 5 000 | 877 → 882 | 1 481 → 1 486 |
| Italien | 5 000 | 1 082 → 1 097 | 1 720 → 1 758 |
| Chinois | 2 973 | 768 → 768 | 1 191 → 1 191 |
| Coréen | 491 | 41 → 41 | 70 → 70 |
| Japonais | 4 490 | 2 001 → 2 010 | 2 848 → 2 869 |
| **Total** | 37 954 | 8 624 → 8 696 | 13 487 → 13 605 |

Le [contrôle des phrases longues](long374.py) utilise les positions réservées de 2 207 phrases Tatoeba de 23 à 36 unités. Les nouvelles données d’entraînement utilisent la même plage de longueurs sur une partition distincte. Le coréen ne fournit aucune phrase admissible dans ce contrôle. Plusieurs positions d’une même phrase sont corrélées.

| Langue | Positions | Premier choix avant → après | Trio avant → après |
|---|---:|---:|---:|
| Français | 5 762 | 862 → 896 | 1 483 → 1 516 |
| Anglais | 11 419 | 1 786 → 1 812 | 2 979 → 3 020 |
| Turc | 378 | 47 → 47 | 65 → 66 |
| Allemand | 10 302 | 1 188 → 1 251 | 2 110 → 2 176 |
| Espagnol | 5 133 | 799 → 817 | 1 368 → 1 397 |
| Italien | 2 367 | 298 → 434 | 527 → 657 |
| Chinois | 2 699 | 621 → 621 | 949 → 949 |
| Japonais | 10 677 | 4 302 → 4 331 | 6 346 → 6 422 |
| **Total** | 48 737 | 9 903 → 10 209 | 15 827 → 16 203 |

### Ce que les exemples permettent de prédire

Le [diagnostic de couverture](support374.py) compare uniquement les cibles du jeu principal aux formes des quatre tables de sortie et aux séquences observées dans le flux d’entraînement enrichi. Chaque colonne compte des positions et les catégories peuvent se recouper. Le dictionnaire utilisateur et les règles d’affichage peuvent faire apparaître d’autres mots.

| Langue | Positions | Cible absente des vocabulaires de sortie | Cible absente du flux | Unité précédente absente du flux | Paire précédente et cible jamais observée |
|---|---:|---:|---:|---:|---:|
| Français | 1 000 | 69 | 5 | 4 | 88 |
| Anglais | 1 000 | 50 | 2 | 3 | 85 |
| Turc | 1 000 | 145 | 20 | 28 | 334 |
| Allemand | 1 000 | 76 | 13 | 5 | 125 |
| Espagnol | 1 000 | 78 | 4 | 4 | 111 |
| Italien | 1 000 | 81 | 5 | 3 | 98 |
| Chinois | 1 000 | 10 | 1 | 1 | 82 |
| Coréen | 664 | 181 | 120 | 114 | 476 |
| Japonais | 1 000 | 2 | 1 | 0 | 19 |

En coréen, 71,7 % des paires consécutives du banc n’existent pas dans le flux. Le turc atteint 33,4 %. En anglais, seules deux cibles manquent dans les données et le modèle doit néanmoins récupérer 51 trios. Il faut donc distinguer la couverture des formes et la capacité à classer plusieurs suites plausibles.


## Diagnostic sur ordinateur sans limite de taille

Le [calcul sans élagage](full_context374.py) compte toutes les suites contiguës du flux enrichi dans les contextes utiles aux mesures. Il fusionne leurs probabilités avec le rang des suggestions du clavier. Il utilise les contextes à mesurer pour limiter la mémoire et ne fournit aucun fichier déployable. Cette expérience précède les règles d’affichage, ce qui explique notamment les écarts en chinois et coréen avec les résultats Android. Elle ne constitue pas un plafond théorique.

| Langue | Trio embarqué avant affichage | Même liste reclassée | Liste élargie et reclassée | Objectif |
|---|---:|---:|---:|---:|
| Français | 346 | 359 | 360 | 380 |
| Anglais | 369 | 390 | 410 | 420 |
| Turc | 243 | 244 | 262 | 280 |
| Allemand | 353 | 365 | 378 | 350 |
| Espagnol | 383 | 388 | 397 | 380 |
| Italien | 355 | 379 | 404 | 360 |
| Chinois | 469 | 475 | 489 | 480 |
| Coréen | 115 | 108 | 108 | 133 |
| Japonais | 668 | 680 | 692 | 680 |
| **Total** | **3 301** | **3 388** | **3 500** | |

Cette variante élargie place la réponse dans les douze candidats sur 4 904 positions. Cinq langues franchissent leur seuil avant affichage. Le français, l’anglais, le turc et le coréen restent sous leur cible. En coréen, le calcul intégral dégrade le résultat. Cette comparaison rend peu convaincante la piste d’un simple accroissement de la taille des tables.

## Stockage et fidélité

| Élément dans l’APK | Avant, octets | Après, octets |
|---|---:|---:|
| Tables de contexte | 7 466 784 | 6 203 070 |
| Prédicteurs et index principaux | 15 189 213 | 13 270 669 |
| Nouvel index de contextes à mot variable | 0 | 3 159 142 |
| **APK entier** | **39 811 744** | **39 804 197** |

Les 27 tables combinent des parties directement lisibles et des votes regroupés par colonnes avant compression. L’APK reste 195 803 octets sous 40 000 000. Le test du [lecteur Java](learning374.py) vérifie la restitution de chaque fichier, le rejet des sections corrompues et la reconnaissance d’un mot intermédiaire inédit dans une expérience artificielle. Le test isole les motifs en fournissant au repli à un seul mot deux suites plus fréquentes. Il vérifie aussi qu’un espace de deux mots n’active pas le motif et que la saisie d’un préfixe reste inchangée.

Le contrôle des lecteurs précédents reproduit 912 823 recherches lexicales, 442 161 lignes de contexte et 681 884 lignes de prédiction. Le DEX de production, la bibliothèque native et les données de prédiction sont identiques entre l’APK signé et le banc Android dédié. Le service tactile est inchangé.


Le [test Android](sections374.py) a comparé les empreintes des 27 fichiers décodés sur le P26 aux index de travail. Toutes les empreintes coïncident.

## Performances sur le P26

Les mesures de calcul s’effectuent dans le banc isolé. Le chronométrage exclut l’affichage à l’écran et le démarrage du processus. La saisie dans l’IME installé est contrôlée séparément.

### Prédiction et Swipe

Chaque plage ci-dessous donne le plus petit et le plus grand des neuf 95ᵉ centiles de prédiction après soixante passages de chauffe par langue. Les résultats du premier choix et du trio coïncident avec ceux de la JVM en langue seule et avec les neuf langues actives.

| APK | Langue seule | Neuf langues actives |
|---|---:|---:|
| 3.7.4 actuelle, premier passage | 0,262 à 0,285 ms | 0,258 à 0,381 ms |
| 3.7.4 précédente | 0,248 à 0,283 ms | 0,266 à 0,372 ms |
| 3.7.3 | 0,560 à 0,724 ms | 0,548 à 0,861 ms |
| 3.7.4 actuelle, second passage | 0,255 à 0,290 ms | 0,266 à 0,380 ms |

La série répétée du Swipe rejoue un tracé de dix points après soixante passages de chauffe, puis mesure deux cents passages par processus. Le tableau indique la médiane des six valeurs de chaque configuration et, dans une colonne distincte, le résultat de la série complète. Les temps sont en millisecondes.

| Langues actives | 3.7.3 répétée | 3.7.4 répétée | 3.7.4 série complète | Seuil |
|---|---:|---:|---:|---:|
| Français | 0,122 | 0,087 | **0,106** | < 0,100 |
| Français et anglais | 0,165 | 0,102 | 0,114 | < 0,200 |
| Six langues latines | 0,335 | 0,219 | 0,204 | < 0,600 |
| Neuf langues | 0,543 | 0,392 | 0,402 | < 0,500 |

La série complète dépasse le seuil français de 0,006 ms. Son 95ᵉ centile à neuf langues est de 0,481 ms. Les résultats de chaque série sont conservés dans le rapport de contrôle.

Sur 10 800 tracés synthétiques, soit 1 200 par langue, les versions 3.7.3 et 3.7.4 obtiennent chacune 9 505 premiers choix et 10 439 trios corrects. En tenant compte du temps du tracé, elles obtiennent 9 478 premiers choix et 10 432 trios corrects. Les 30 000 comparaisons entre le classement ARM64 et Java sont identiques. Les trois dispositions retrouvent les mêmes 268 076 entrées lexicales.

Les 54 000 relectures des gestes après une touche physique comprennent les rejets du service tactile. La cible figure dans les trois propositions 10 327 fois à 500 ms et 10 312 fois aux intervalles de 50, 100, 200 et 300 ms. La perte est de 15 sur 10 800 pour chaque intervalle rapproché. Les flux de test des deux constructions concordent.

### Chargement et mémoire

La compression intégrale essayée initialement demandait 120 à 156 ms avant la première liste sur cinq démarrages avec l’écran allumé. La compression par sections et le chargement parallèle ramènent cette durée sous les 80 ms. Durant le démarrage multilingue, la langue principale du mode actif peut déjà produire une liste avant que les autres terminent leur chargement. Les changements de configuration conservent le précédent état complet pendant la préparation.

| Mesure sur 30 démarrages par état | Médiane sans cache | p95 sans cache | Médiane avec cache | p95 avec cache |
|---|---:|---:|---:|---:|
| Première liste utilisable | 38 ms | 45 ms | 43,5 ms | 54 ms |
| Neuf modèles chargés, horloge interne | 43 ms | 49 ms | 44 ms | 49 ms |
| Construction de l’index | 163 ms | 168 ms | 163 ms | 166 ms |
| Index des lectures | 11 ms | 11 ms | 11 ms | 11 ms |
| Trajectoires | 61 ms | 62 ms | 9 ms | 9 ms |
| **Moteur complet** | **320 ms** | **329 ms** | **272 ms** | **281 ms** |
| Premier Swipe après disponibilité | 5,459 ms | 17,505 ms | 5,181 ms | 16,834 ms |

Les deux premières lignes ont des origines de temps légèrement différentes. Le délai interne part de l’initialisation de l’objet du décodeur. Le délai de première liste part de la demande du clavier et inclut le calcul des suggestions. Les temps ne s’additionnent pas. Le maximum des 60 démarrages est de 329 ms sans cache et 291 ms avec cache. Dix essais supplémentaires situent la première liste avec dessin en mémoire entre 52 et 81 ms. Les contrôles du cache de 18 143 944 octets vérifient sa reconstruction après corruption ou changement de configuration et sa réutilisation lorsqu’il reste valable.

Un essai séparé alterne les deux APK 3.7.4 dans l’ordre précédent, actuel, actuel, précédent. Il comprend 64 chargements et quatre relevés mémoire.

| Mesure à neuf langues | Précédent | Actuel | Écart |
|---|---:|---:|---:|
| Chargement médian sans cache | 291 ms | 321 ms | +30 ms |
| Chargement médian avec cache | 240 ms | 270 ms | +30 ms |
| Première liste médiane sans cache | 29,5 ms | 41 ms | +11,5 ms |
| Première liste médiane avec cache | 34,5 ms | 43 ms | +8,5 ms |
| Tas Java utilisé, deux relevés par APK | 53 Mio | 79 Mio | +26 Mio |

Ces mesures montrent un recul de la rapidité de chargement et une hausse de mémoire malgré le respect des plafonds de 500 ms et 90 Mio. Le tas Java ne représente pas toute la mémoire du processus.

## Tests fonctionnels

Les dix-sept séries d’évaluation sur ordinateur sont terminées. Les suites 3.7.0 à 3.7.4 et l’audit Java et C++ sont passés. Les trois dispositions de clavier cumulent 16 716 corrections et 13 284 textes préservés sur 30 000 cas contrôlés. Les 3 000 scénarios de saisie mixte sont conformes. Les tests de mode privé, d’annulation et d’effacement ont réussi.

Sur 1 000 phrases naturelles ASCII par langue, le clavier modifie 67 phrases en français, 38 en anglais, 394 en turc, 50 en allemand, 76 en espagnol et 100 en italien. Ces résultats sont identiques à la référence et incluent la restitution des accents. Ils ne mesurent pas directement les surcorrections.

Après répétition dans le profil de test, la cible figure dans le trio sur 910 des 911 requêtes et 765 des 778 discussions. Les 29 vérifications de la mise à jour intégrée ont réussi dans l’application de test. L’installation sur le P26 utilise ADB avec le même certificat, le même code de version et conservation des données.


### Frappe dans l’IME installé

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

En chinois, japonais et coréen, la saisie est limitée à quatre vérifications de composition par langue. Les gestes d’un pouce, la mécanique des touches et la latence de l’écran restent hors de ce protocole. Aucune comparaison directe avec SwiftKey ou BB10 n’a été réalisée.

Six passages complets du Swipe français ont ensuite été effectués sans frappe simultanée. Leurs médianes sont 0,104, 0,098, 0,106, 0,103, 0,093 et 0,096 ms. La médiane de ces six valeurs est **0,1005 ms**. Trois passages sur six atteignent le critère strict de moins de 0,100 ms. Le résultat initial reste dans le bilan.

Le français seul et la disposition QWERTZ ont été rétablis. Le clavier actif est TouchSuite. La barre du clavier physique reste activée. Le service tactile a gardé le même binaire et le même processus. Les trois applications temporaires ont été retirées. Les empreintes locales et installées concordent.

| Fichier | SHA-256 |
|---|---|
| P26TouchSuite.apk | `6fa5b12c5aba09335d9433c87c1d7ec75970a389e7ba5fa47c0fec9084a2d426` |
| p26-touchd | `8cb6f4f37e1323f4452b2919d81daf624a216850dca987c2436c24cafe0f1d79` |

## Décision de publication

La commande `python3 tests/gate374.py audit/v374-learning --compare --generation --context --learning` retourne le code 1. Le bilan comporte **240 contrôles réussis et 10 en échec**.

- Sept seuils de prédiction du trio sont manqués, en français, anglais, turc, italien, chinois, coréen et japonais.
- La série complète du Swipe français dépasse le seuil de 0,100 ms.
- Deux reculs du premier choix par rapport à la [première construction de la 3.7.4](validation-initiale-v374.md) subsistent. Les discussions allemandes passent de 5 à 3 réussites sur 40. Les discussions longues espagnoles passent de 1 à 0 sur 3. Les deux écarts étaient déjà présents sur l’APK de référence immédiat. Les petits effectifs limitent la portée de la comparaison.

La construction reste sur le téléphone pour les essais. Aucun envoi sur GitHub, tag ou paquet de mise à jour public n’a été créé. Les sorties détaillées, les artefacts avant et après et la copie des sources de référence sont conservés localement dans `audit/v374-learning`.
