# P26 TouchSuite 3.7.4 · Grand modèle de contexte

Archive de la mesure de l’APK `5a59aa16`. La [validation du modèle à contexte variable](validation-learning-v374.md) présente la construction suivante.

**APK signé de 39,81 Mo, installé sur le Zinwa P26. Publication suspendue.** Le clavier propose la suite attendue dans **3 270 trios sur 8 664 (37,74 %)**, contre 3 239 avec la construction précédente. L’allemand et l’espagnol atteignent leur seuil en langue seule. Il manque encore 195 bonnes réponses réparties entre sept langues. Le surplus de deux réponses en espagnol ne peut pas compenser un déficit dans une autre langue.

[Comparaison précédente](validation-generation-v374.md) · [Modèles et reproduction](models-v374.md) · [Protocole P26](device/README.md) · [Critères de publication](gate374.py)

## Prédiction par langue

Les deux APK portent le nom 3.7.4 et le code Android 19. La comparaison passe de `cb63ea36` à `5a59aa16`. Le premier choix occupe le centre de la barre. Le trio compte une réussite si la cible figure parmi les trois suggestions visibles. Les douze candidats sont mesurés avant les règles d’affichage. Les essais désactivent la personnalisation et les expressions et ignorent la casse.

| Langue | Essais | Douze avant → après | Premier choix avant → après | Trio avant → après | Taux du trio | Cible | Manque |
|---|---:|---:|---:|---:|---:|---:|---:|
| Français | 1 000 | 518 → 519 | 208 → 210 | 336 → 340 | 34,00 % | 38 % | 40 |
| Anglais | 1 000 | 535 → 541 | 218 → 227 | 359 → 366 | 36,60 % | 42 % | 54 |
| Turc | 1 000 | 342 → 342 | 145 → 145 | 240 → 240 | 24,00 % | 28 % | 40 |
| Allemand | 1 000 | 497 → 502 | 229 → 234 | 341 → 350 | **35,00 %** | 35 % | 0 |
| Espagnol | 1 000 | 542 → 545 | 221 → 225 | 379 → 382 | **38,20 %** | 38 % | 0 |
| Italien | 1 000 | 511 → 513 | 207 → 208 | 348 → 350 | 35,00 % | 36 % | 10 |
| Chinois | 1 000 | 595 → 596 | 308 → 309 | 462 → 463 | 46,30 % | 48 % | 17 |
| Coréen | 664 | 161 → 161 | 72 → 72 | 114 → 114 | 17,17 % | 20 % | 19 |
| Japonais | 1 000 | 778 → 780 | 471 → 479 | 660 → 665 | 66,50 % | 68 % | 15 |
| **Total** | **8 664** | **4 479 → 4 499** | **2 079 → 2 109** | **3 239 → 3 270** | **37,74 %** | | **195** |

Les unités sont des mots dans les langues latines, des caractères en chinois et japonais et des blocs séparés par des espaces en coréen. Le seuil coréen exige 133 réussites. Avec les neuf langues **activées ensemble**, le premier choix passe de 2 036 à 2 065 et le trio de 3 163 à 3 193. Dans cette configuration, l’allemand obtient 341 et l’espagnol 363. Les deux seuils atteints dans le tableau concernent bien le mode à une langue.

Le mot attendu manque dans les douze propositions et dans la barre sur 4 165 positions. Il figure dans les douze sans parvenir dans le trio sur 1 229 autres. En anglais, chacune de ces catégories représente respectivement 459 et 175 cas.

## Modèle intégré et budget

L’[entraînement](../scripts/wittenbell374.cpp) traite 38 221 883 unités issues de Tatoeba et de la partition d’entraînement de MASSIVE. Il calcule les probabilités de 55 854 387 suites dans 35 163 220 contextes de une à cinq unités. Le lissage de Witten-Bell combine les observations du contexte courant avec la probabilité issue du contexte plus court.

Le P26 embarque **une sélection quantifiée du grand modèle**. Les neuf index WB74 réunissent 498 698 propositions dans 474 309 contextes et ajoutent 1 264 formes au vocabulaire partagé. Le moteur combine les scores avant de sélectionner douze formes distinctes. Les réseaux, les 112 arbres et les tables PC74 restent identiques. Les calculs de prédiction s’effectuent hors ligne. Les tests de conformité ont reproduit les neuf nouveaux index octet pour octet.

| Données dans le paquet signé | Avant, octets | Après, octets |
|---|---:|---:|
| Lexique étendu | 6 133 802 | 5 526 046 |
| Tables de contexte | 8 564 304 | 7 466 784 |
| Réseaux et index de prédiction | 16 425 148 | 15 189 213 |
| Index WB74 | 0 | 3 153 951 |
| **APK entier** | **39 594 033** | **39 811 744** |

Le [compactage réversible](../scripts/compact374.py) économise 2 941 211 octets sur les trois groupes préexistants. La taille totale, en incluant le code et l’emballage, augmente de 217 711 octets. Il reste 188 256 octets avant la limite de 40 000 000. La reconstruction des 19 fichiers de référence est identique à l’octet près. Le [test des lecteurs Java](packed374.py) confirme 912 823 recherches dans les dictionnaires, 442 161 lignes de contexte et 681 884 lignes de prédiction.

### Écart avec le calcul intégral sur ordinateur

Le [diagnostic sans élagage](full_context374.py) recalcule toutes les suites observées des préfixes à mesurer. Les préfixes servent à limiter la mémoire de l’ordinateur. Ce calcul ne produit aucun fichier pour le téléphone. La comparaison porte sur les propositions **avant** les règles d’affichage.

| Variante | Présence dans les douze | Présence dans les trois premiers |
|---|---:|---:|
| Moteur embarqué | 4 499 | 3 277 |
| Même sélection, classement combiné avec les comptages complets | 4 499 | 3 380 |
| Comptages complets seuls | 4 758 | 3 439 |
| Sélection élargie et classement combiné | 4 899 | 3 501 |

Même le dernier essai reste sous les seuils en français (360), anglais (413), turc (262) et coréen (109). Il recule en coréen par rapport aux 115 réponses du moteur avant affichage. Un classement sur ordinateur et une barre de suggestions sur téléphone ne sont pas directement interchangeables.

### Séparation et choix du modèle

Les neuf flux d’entraînement ont les mêmes empreintes que lors de la construction précédente. Le [contrôle de séparation](split374.py) avec `--wb` reproduit les 8 664 cas principaux dans le même ordre et ne détecte aucune phrase identique dans les 30 895 exemples de calibration WB74 ou les nouveaux flux d’entraînement. Les préfixes communs, les paraphrases et les recoupements avec les anciens dictionnaires restent possibles. Le jeu de calibration coréen ne comporte que 26 positions.

La pondération et le volume par langue ont été comparés sur les jeux de calibration et de régression. Ces mesures décrivent donc les performances sur des séries connues. La variante anglaise plus volumineuse portait le trio à 367 mais perdait une première réponse sur les requêtes historiques et un trio sur les discussions historiques. La variante retenue conserve ces résultats et atteint 366. La pondération prudente du turc et du coréen limite les apports du grand modèle. Les résultats du jeu principal restent stables pour ces deux langues.

## Contrôle des mêmes positions

Le [test apparié](paired374.py) compare les deux décodeurs sur **393 347 positions**. Par rapport à l’APK immédiatement précédent, aucune des onze séries ne perd de réussites par langue pour le premier choix, le trio ou la présence dans les douze. Des suggestions individuelles changent.

| Série | Positions | Douze avant → après | Premier choix avant → après | Trio avant → après |
|---|---:|---:|---:|---:|
| Principale | 8 664 | 4 479 → 4 499 | 2 079 → 2 109 | 3 239 → 3 270 |
| Requêtes MASSIVE historiques | 911 | 495 → 495 | 264 → 265 | 386 → 386 |
| Discussions OASST2 historiques | 778 | 325 → 325 | 131 → 131 | 225 → 225 |
| Requêtes supplémentaires | 22 606 | 12 218 → 12 235 | 6 257 → 6 271 | 9 347 → 9 370 |
| Questions coréennes | 323 | 45 → 45 | 10 → 10 | 25 → 25 |
| Discussions courtes | 42 | 21 → 21 | 5 → 5 | 13 → 13 |
| Discussions longues | 23 | 8 → 8 | 3 → 3 | 6 → 7 |
| Série 1 | 90 000 | 35 471 → 35 555 | 15 799 → 15 895 | 24 971 → 25 073 |
| Série 2 | 90 000 | 33 982 → 34 068 | 14 227 → 14 338 | 23 134 → 23 226 |
| Série 3 | 90 000 | 33 267 → 33 344 | 13 660 → 13 747 | 22 367 → 22 429 |
| Série 4 | 90 000 | 32 961 → 33 037 | 13 549 → 13 634 | 22 071 → 22 148 |

Sur le jeu principal, les douze propositions récupèrent 23 cibles et en perdent 3. Le premier choix gagne 40 réponses et en perd 10. Le trio en gagne 33 et en perd 2. Sans le classement par arbres, les mêmes candidats donnent 2 036 premiers choix et 3 189 trios après les règles d’affichage.

Sur les onze séries, le trio passe de 105 784 à 106 172 réussites. Il gagne 483 positions et en perd 95. Les quatre séries de 90 000 positions représentent 333 des 388 gains nets. Ces sommes mélangent des tâches et des langues différentes.

Le mode à deux langues obtient 2 096 premiers choix et 3 248 trios, contre 2 066 et 3 217. Il réutilise le jeu principal. Aucun des neuf couples de langues ne perd de réponse sur ces deux mesures.

### Préfixes saisis sur le clavier physique

Sur 4 949 cas latins, la première intégration du grand modèle réduisait le nombre de trios corrects en italien de 342 à 341 après une lettre et de 408 à 406 après deux lettres. Le clavier tient maintenant compte de la présence d’un préfixe. Si le modèle principal dispose déjà d’un contexte suffisamment représenté, il ne reçoit plus de vote supplémentaire WB74 pour ce contexte pendant la complétion. Les prédictions au début du mot conservent les mêmes scores.

| Nombre de lettres | Premier choix avant → après | Trio avant → après |
|---|---:|---:|
| Aucune | 822 → 842 | 1 339 → 1 360 |
| Une | 1 705 → 1 723 | 2 222 → 2 238 |
| Deux | 2 083 → 2 097 | 2 577 → 2 590 |

L’italien termine à 343 trios corrects après une lettre et à 408 après deux lettres sur 775 cas. Les six langues latines conservent ou améliorent les six scores mesurés. Les 30 changements de langue simulés sont détectés dès le premier mot.

### Phrases longues après fixation du modèle

Le [test complémentaire](long374.py) utilise 2 207 phrases Tatoeba de 23 à 36 unités, au-delà de la longueur d’entraînement de cette source. Il retire les couples de cinq unités et de réponse attendue déjà utilisés dans les séries fournies. Les 48 737 positions obtenues restent séparées du total précédent. Plusieurs positions d’une même phrase sont corrélées. Le coréen ne fournit aucune phrase admissible dans cet échantillon.

| Langue | Positions | Premier choix avant → après | Trio avant → après |
|---|---:|---:|---:|
| Français | 5 762 | 855 → 862 | 1 479 → 1 483 |
| Anglais | 11 419 | 1 780 → 1 786 | 2 974 → 2 979 |
| Turc | 378 | 47 → 47 | 65 → 65 |
| Allemand | 10 302 | 1 181 → 1 188 | 2 098 → 2 110 |
| Espagnol | 5 133 | 797 → 799 | 1 367 → 1 368 |
| Italien | 2 367 | 295 → 298 | 525 → 527 |
| Chinois | 2 699 | 621 → 621 | 949 → 949 |
| Japonais | 10 677 | 4 283 → 4 302 | 6 327 → 6 346 |
| **Total** | **48 737** | **9 859 → 9 903** | **15 784 → 15 827** |

Le gain du trio représente 43 réponses, soit 0,09 point de pourcentage sur ce contrôle. Il serait imprudent de promettre le même gain à chaque utilisateur.

## Mesures sur le Zinwa P26

Le [banc Android](device/README.md) exécute le DEX, les bibliothèques natives et les modèles des APK signés dans une application de test séparée. Le code et les données de prédiction du banc ont été comparés octet par octet à ceux du nouvel APK. La frappe est vérifiée séparément dans l’IME installé.

### Prédiction et Swipe

Les comptes du téléphone et de la JVM coïncident pour chaque langue utilisée seule et avec les neuf langues actives. Les valeurs suivantes donnent les bornes des neuf 95ᵉ centiles du temps de calcul, après 60 requêtes de chauffe par langue. Elles excluent la présentation à l’écran.

| Construction, dans l’ordre des essais | Une langue | Neuf langues actives |
|---|---:|---:|
| 3.7.4 WB74 | 0,251 à 0,270 ms | 0,252 à 0,364 ms |
| 3.7.4 précédente | 0,238 à 0,279 ms | 0,257 à 0,373 ms |
| 3.7.3 | 0,539 à 0,726 ms | 0,568 à 0,852 ms |
| 3.7.4 WB74, second passage | 0,242 à 0,289 ms | 0,257 à 0,385 ms |

Le test de Swipe fixe rejoue un tracé de dix points dans 48 processus. Chaque processus exécute 60 essais de chauffe puis 200 mesures. Chaque cellule donne la médiane des six valeurs de la configuration.

| Langues actives | Médiane 3.7.3 | Médiane 3.7.4 | p95 3.7.4 | Cible médiane |
|---|---:|---:|---:|---:|
| Français | 0,122 ms | 0,094 ms | 0,132 ms | < 0,10 ms |
| Français et anglais | 0,166 ms | 0,121 ms | 0,188 ms | < 0,20 ms |
| Six langues latines | 0,326 ms | 0,207 ms | 0,268 ms | < 0,60 ms |
| Neuf langues | 0,550 ms | 0,376 ms | 0,433 ms | < 0,50 ms |

Le passage complet distinct à neuf langues mesure 0,411 ms de médiane et 0,501 ms au 95ᵉ centile. Les 30 000 comparaisons des classements ARM64 et Java concordent. Les trois dispositions retrouvent les 268 076 entrées attendues.

Sur les 10 800 tracés synthétiques, soit 1 200 par langue, les versions 3.7.3 et 3.7.4 obtiennent chacune 9 505 premiers choix et 10 439 trios corrects. Le passage par la représentation temporisée donne 9 478 premiers choix et 10 432 trios dans les deux cas. Le 95ᵉ centile du calcul du tracé s’améliore dans chacune des neuf langues par rapport à la 3.7.3.

En comptant les gestes rejetés par le service tactile, le trio réussit 10 327 fois à 500 ms de la dernière touche et 10 312 fois à chacun des intervalles de 50, 100, 200 et 300 ms. La perte est de 15 sur 10 800 pour une limite de 216. Les gestes d’entrée régénérés sont identiques aux précédents après décompression.

### Chargement et mémoire

Le chronométrage commence à la demande du clavier et s’arrête quand le moteur est prêt. Il exclut le lancement du processus et la composition de la fenêtre. La série principale alterne 30 démarrages sans cache de trajectoires et 30 avec cache, neuf langues activées.

| Mesure | Médiane sans cache | p95 sans cache | Médiane avec cache | p95 avec cache |
|---|---:|---:|---:|---:|
| Première liste | 26 ms | 35 ms | 35 ms | 39 ms |
| Construction de l’index | 165 ms | 167 ms | 164 ms | 168 ms |
| Index des lectures | 11 ms | 12 ms | 11 ms | 12 ms |
| Trajectoires | 61 ms | 62 ms | 9 ms | 9 ms |
| **Moteur complet** | **290 ms** | **300 ms** | **240 ms** | **251 ms** |
| Premier Swipe après disponibilité | 3,410 ms | 10,153 ms | 3,439 ms | 11,080 ms |

Le plus long des 60 chargements prend 300 ms sans cache et 252 ms avec cache. Dix essais supplémentaires situent la première liste avec dessin en mémoire entre 36 et 50 ms. Les contrôles vérifient la reconstruction du cache de 18 143 944 octets en cas de corruption ou de modification de la configuration, puis sa réutilisation.

Un second essai compare directement les deux APK 3.7.4 sur le P26, avec quatre blocs dans l’ordre précédent, actuel, actuel, précédent. Il comporte 16 chargements par état de cache et par APK, soit 64 au total. Le maximum atteint 301 ms pour le nouvel APK.

| Mesure à neuf langues | Avant | Après | Écart |
|---|---:|---:|---:|
| Chargement médian sans cache | 286 ms | 291 ms | +5 ms |
| Chargement médian avec cache | 242 ms | 238,5 ms | −3,5 ms |
| Première liste médiane sans cache | 28,5 ms | 29,5 ms | +1 ms |
| Première liste médiane avec cache | 31 ms | 31,5 ms | +0,5 ms |
| Tas Java utilisé, deux relevés par APK | 57 Mio | 53 Mio | −4 Mio |

Le premier passage réalisé avant le correctif italien avait donné des écarts de −4 ms sans cache et de +2,5 ms avec cache. Ces variations ne permettent pas de conclure à une accélération générale du chargement. Les deux passages constatent la baisse du tas Java utilisé. Le test ne mesure pas la mémoire totale du processus.

## Contrôles fonctionnels

L’audit C++ et Java et les contrôles des versions 3.7.0 à 3.7.4 ont réussi. Les trois dispositions totalisent 16 716 corrections et 13 284 textes préservés, soit 30 000 cas conformes.

Sur 1 000 phrases naturelles en caractères ASCII par langue, le clavier modifie 67 phrases en français, 38 en anglais, 394 en turc, 50 en allemand, 76 en espagnol et 100 en italien. Ces nombres sont inchangés par rapport à la construction précédente. Ils incluent la restitution des accents et ne mesurent pas directement les surcorrections.

Le [test de génération](generation374.py) suit un mot multilingue absent du vocabulaire depuis un corpus artificiel jusqu’à la liste de douze propositions. Il vérifie les probabilités à deux profondeurs, la déduplication, l’exclusion des sources non retenues, l’invariance à l’ordre des lignes de ce corpus et l’absence de report au contexte suivant. Les tests de lecture rejettent notamment les tables tronquées et les identifiants de vocabulaire incohérents.

Les 3 000 scénarios de saisie mixte réussissent. Après répétition dans le profil de test, le clavier retrouve la cible dans le trio sur 910 des 911 requêtes et 765 des 778 discussions, comme dans la construction précédente. Les contrôles du mode privé et de l’effacement sont passés.

Les 29 contrôles des mises à jour ont réussi sur le P26 avec les paquets de test. L’installation par ADB par-dessus l’existant a conservé le code de version, le certificat et les données de l’application. Aucun téléchargement de cette construction depuis GitHub n’a été effectué.

## Frappe dans le clavier installé

La première passe Android a été interrompue pendant la série italienne pour intégrer la correction des préfixes. Les résultats ci-dessous proviennent exclusivement d’une nouvelle exécution complète sur l’APK final `5a59aa16`. L’application dédiée envoie des événements de touche à l’IME installé et compare le texte final, espaces et retours à la ligne compris.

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

Les essais en chinois, japonais et coréen couvrent quatre cas de composition chacun. La frappe mécanique, le mouvement d’un pouce et la latence de l’écran restent hors de ce protocole. Aucune comparaison directe avec SwiftKey ou BB10 n’a été réalisée.

Le français seul et la disposition QWERTZ ont été rétablis. TouchSuite est resté le clavier actif avec la barre du clavier physique activée. Le service tactile a conservé le même processus et le même binaire. Les trois applications temporaires ont été retirées. Le module de démarrage n’a pas été modifié. Les empreintes des fichiers locaux et installés coïncident.

| Fichier | SHA-256 |
|---|---|
| P26TouchSuite.apk | `5a59aa165521feb8231d51ba6cebc5be0c848e329ead8acf0665cf6307676e92` |
| p26-touchd | `8cb6f4f37e1323f4452b2919d81daf624a216850dca987c2436c24cafe0f1d79` |

## Décision de publication

La commande `python3 tests/gate374.py audit/v374-wb --compare --generation --context` retourne le code 1. Le bilan est de **219 contrôles réussis et 9 en échec**.

- Sept seuils du trio restent manqués, en français, anglais, turc, italien, chinois, coréen et japonais.
- Deux baisses de premier choix subsistent par rapport à la [première construction de la 3.7.4](validation-initiale-v374.md). L’allemand passe de 5 à 3 réussites sur 40 discussions et l’espagnol de 1 à 0 sur 3 discussions longues. Ces deux résultats étaient déjà présents sur l’APK précédent. Les petits effectifs limitent leur interprétation, mais le contrôle strict les conserve.
- Sur les 11 discussions longues en anglais, le trio revient de 1 à 2 réussites et retrouve le résultat initial.

Aucun envoi sur GitHub, tag ou paquet de mise à jour public n’a été créé. Les résultats finaux sont conservés dans `audit/v374-wb`. La référence directe, les essais de sélection et les données de reproduction sont archivés dans `audit/v374-context`.
