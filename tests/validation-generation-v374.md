# P26 TouchSuite 3.7.4 · Génération des douze candidats

Archive de la mesure de l’APK `cb63ea36`. Voir la [validation du modèle de contexte plus volumineux](validation-wb-v374.md) pour la construction suivante.

**Réinstallée sur le P26, publication bloquée.** Le clavier affiche la suite attendue dans **3 239 trios sur 8 664 (37,38 %)**, contre 3 204 avec le classement précédent (36,98 %) et 2 752 en v3.7.3. Huit langues progressent sur cette mesure. Le chinois reste à 462 sur 1 000. Chacune des neuf cibles reste à atteindre. Il manque 224 réponses au total, dont une en espagnol et 61 en anglais.

[Mesure initiale](validation-initiale-v374.md) · [Classement précédent](validation-classement-v374.md) · [Modèles et reproduction](models-v374.md) · [Banc P26](device/README.md) · [Critères de validation](gate374.py)

## Résultat par langue

Les deux APK comparés portent la version 3.7.4 et le code Android 19. Les empreintes commencent par `c2e2b1e2` avant et `cb63ea36` après. Le premier choix occupe le centre de la barre. Le trio compte une réussite si la cible figure parmi les trois suggestions visibles. La colonne des douze compte la présence de la cible dans les douze propositions avant les règles d’affichage.

| Langue | Essais | Parmi les douze avant → après | Premier choix avant → après | Trio avant → après | Taux du trio | Cible | Manque |
|---|---:|---:|---:|---:|---:|---:|---:|
| Français | 1 000 | 515 → 518 | 203 → 208 | 331 → 336 | 33,60 % | 38 % | 44 |
| Anglais | 1 000 | 533 → 535 | 212 → 218 | 354 → 359 | 35,90 % | 42 % | 61 |
| Turc | 1 000 | 342 → 342 | 145 → 145 | 239 → 240 | 24,00 % | 28 % | 40 |
| Allemand | 1 000 | 494 → 497 | 225 → 229 | 337 → 341 | 34,10 % | 35 % | 9 |
| Espagnol | 1 000 | 542 → 542 | 215 → 221 | 375 → 379 | 37,90 % | 38 % | 1 |
| Italien | 1 000 | 508 → 511 | 201 → 207 | 341 → 348 | 34,80 % | 36 % | 12 |
| Chinois | 1 000 | 595 → 595 | 308 → 308 | 462 → 462 | 46,20 % | 48 % | 18 |
| Coréen | 664 | 159 → 161 | 69 → 72 | 111 → 114 | 17,17 % | 20 % | 19 |
| Japonais | 1 000 | 774 → 778 | 461 → 471 | 654 → 660 | 66,00 % | 68 % | 20 |
| **Total** | **8 664** | **4 462 → 4 479** | **2 039 → 2 079** | **3 204 → 3 239** | **37,38 %** | **3 463 réussites** | **224** |

Les essais désactivent l’apprentissage personnel et les expressions. Ils ignorent la casse et utilisent un mot dans les six langues latines, un caractère en chinois et japonais et un bloc séparé par des espaces en coréen. La cible coréenne est arrondie au nombre entier supérieur, soit 133 réponses. Chaque langue doit atteindre son propre seuil.

## Ce qui a changé

Le clavier cherche jusqu’à deux suites supplémentaires pour chaque contexte de une à cinq unités. Il réunit les scores des propositions identiques et sélectionne douze formes distinctes avant de les classer avec les 112 arbres existants. Les [neuf index supplémentaires](models-v374.md) contiennent 523 753 propositions et 6 161 formes supplémentaires par rapport au vocabulaire des modèles principaux. Ils utilisent exclusivement les textes publics d’entraînement sélectionnés. Le clavier calcule les prédictions sur l’appareil.

Sur les 8 664 positions, la présence de la cible dans les douze passe de 51,50 % à 51,70 %. **4 185 cibles manquent dans les douze et le trio.** Sur 1 240 autres positions la cible est disponible et le clavier la laisse hors du trio. Les deux limites se cumulent. En anglais, 465 cibles manquent et 176 sont proposées sans parvenir dans le trio.

Le [contrôle de séparation](split374.py) a reproduit les 8 664 cas dans le même ordre et ne relève aucune phrase identique dans les 88 397 exemples de calibration ni dans les nouveaux flux d’entraînement vérifiés. Ce contrôle laisse possibles des préfixes communs, des paraphrases et des recoupements avec les anciens dictionnaires. Les résultats ont été consultés pendant les choix de pondération. Ce sont des contrôles de régression.

### Choix entre les variantes

- En espagnol, renforcer la part du réseau portait le trio à 382 sur 1 000. Le premier choix reculait de 25 à 24 sur les 104 requêtes historiques et le trio de 1 094 à 1 093 sur 2 553 requêtes supplémentaires. La variante installée conserve ces deux scores et obtient 379 sur 1 000.
- En chinois, les contextes très courts faisaient reculer plusieurs des grandes séries. L’index exige désormais au moins trois caractères et quatre observations.
- En coréen, un poids plus fort donné aux suites rares abaissait le premier choix de 610 à 609 sur les 10 000 positions de la troisième série. Le poids réduit rétablit 610 et conserve les 114 trios corrects du jeu principal. La validation de frappe de la variante précédente a été interrompue, puis reprise intégralement sur le nouvel APK.

## Que donnerait un modèle de contexte plus volumineux ?

Le [diagnostic sur ordinateur](full_context374.py) avec l’option `--expand` parcourt 5 459 063 lignes des mêmes sources d’entraînement. Pour chaque contexte à évaluer, il garde toutes les suites observées, y compris les occurrences uniques. Il utilise les mots des préfixes pour choisir les tables à calculer et ne consulte les réponses attendues qu’après le classement. Il s’agit d’un essai de faisabilité sur ordinateur. Ces tables ne sont pas embarquées sur le P26.

| Mode de génération et de classement | Parmi douze | Dans le trio |
|---|---:|---:|
| Moteur embarqué avant règles d’affichage | 4 479 | 3 246 |
| Même sélection, classement combiné avec les comptages complets | 4 479 | 3 360 |
| Comptages complets seuls | 4 758 | 3 439 |
| Choix élargi et classement combiné | 4 899 | 3 494 |

L’ajout de nouveaux mots au classement combiné apporte 134 réussites dans le trio par rapport aux mêmes comptages limités aux douze propositions de départ. Le classement combiné élargi atteint les seuils en allemand (377), espagnol (399), italien (403), chinois (489) et japonais (686). Il reste en dessous en français (360), anglais (409), turc (262) et coréen (109). Le coréen perd même six réponses par rapport aux 115 du moteur avant les règles d’affichage. La somme dépasse 3 463 alors que quatre objectifs individuels restent manqués.

Les textes traités occupent 225 092 251 octets, ou 68 839 788 avec gzip au niveau 6. Il reste 405 967 octets dans le budget de l’APK. Ces volumes concernent les textes bruts et ne donnent aucune borne inférieure sur la taille d’un futur modèle. L’essai utilise les préfixes des jeux de mesure pour limiter la mémoire de l’ordinateur. Distribuer ces seules tables rendrait les résultats dépendants du test.

Le résultat sur les 911 requêtes historiques passe de 386 à 393 trios avant règles d’affichage. Ce diagnostic ne mesure ni la vitesse sur le téléphone, ni le bénéfice attendu en conversation réelle.

## Comparaison des mêmes positions

Le [test apparié](paired374.py) compare les deux décodeurs sur **393 347 positions réparties en onze séries**. Pour chaque langue dans chaque série, le nombre de réussites est stable ou meilleur qu’avec l’APK précédemment installé pour les trois mesures. Cela ne garantit pas la conservation de chaque suggestion.

- Sur les 8 664 cas principaux, les douze propositions récupèrent **17 cibles sans en perdre**. Le premier choix gagne 46 réponses et en perd 6. Le trio en gagne 37 et en perd 2, soit un gain net de 35.
- Les mêmes candidats, affichés sans le modèle de classement mais avec les règles finales, donnent 2 012 premiers choix et 3 163 trios corrects. Les arbres portent les résultats à 2 079 et 3 239.
- Sur les 360 000 positions des quatre grandes séries, le gain net atteint 532 réponses parmi les douze candidats, 919 en premier choix et 828 dans le trio. Sur 17 positions, la normalisation du dernier élément ne déclenche pas la génération dans les deux constructions. Le dénominateur les conserve, y compris après un symbole comme `½`.
- Le contrôle par rapport à la **première** 3.7.4, avant le reclassement, signale encore trois baisses héritées. Le premier choix en allemand passe de 5 à 3 sur 40 discussions. Sur les discussions longues, le trio anglais passe de 2 à 1 sur 11 et le premier choix espagnol de 1 à 0 sur 3. Ces petits lots sont conservés dans le contrôle strict. Les deux baisses coréennes sur les requêtes ont été résorbées. Le premier choix passe de 399 initialement à 397 puis 407, et le trio de 644 à 640 puis 645.

| Série | Positions | Parmi les douze avant → après | Premier choix avant → après | Trio avant → après |
|---|---:|---:|---:|---:|
| Principale | 8 664 | 4 462 → 4 479 | 2 039 → 2 079 | 3 204 → 3 239 |
| Requêtes MASSIVE historiques | 911 | 494 → 495 | 264 → 264 | 386 → 386 |
| Discussions OASST2 historiques | 778 | 325 → 325 | 130 → 131 | 225 → 225 |
| Requêtes supplémentaires | 22 606 | 12 197 → 12 218 | 6 215 → 6 257 | 9 316 → 9 347 |
| Questions coréennes | 323 | 45 → 45 | 10 → 10 | 25 → 25 |
| Discussions courtes | 42 | 21 → 21 | 5 → 5 | 13 → 13 |
| Discussions longues | 23 | 8 → 8 | 3 → 3 | 6 → 6 |
| Série 1 | 90 000 | 35 314 → 35 471 | 15 519 → 15 799 | 24 730 → 24 971 |
| Série 2 | 90 000 | 33 848 → 33 982 | 13 976 → 14 227 | 22 904 → 23 134 |
| Série 3 | 90 000 | 33 135 → 33 267 | 13 454 → 13 660 | 22 181 → 22 367 |
| Série 4 | 90 000 | 32 852 → 32 961 | 13 367 → 13 549 | 21 900 → 22 071 |

Sur la série principale, le mode à deux langues passe de 2 026 à 2 066 premiers choix et de 3 183 à 3 217 trios corrects. Avec les neuf langues activées, les résultats passent de 1 997 à 2 036 et de 3 129 à 3 163. Ces modes réutilisent les mêmes phrases et n’ajoutent aucun cas aux 393 347 positions.

Le contrôle des 4 949 préfixes latins donne 1 339 trios corrects sans lettre saisie, 2 222 après une lettre et 2 577 après deux lettres. Les résultats précédents étaient respectivement de 1 315, 2 210 et 2 569. Après trois répétitions, le profil local retrouve 910 requêtes sur 911 et 765 échanges sur 778. Le mode privé ignore l’apprentissage et l’effacement rétablit les réponses initiales.

## Mesures sur le Zinwa P26

Le [banc Android](device/README.md) exécute le DEX et les ressources des APK signés dans une application de test séparée. Le contrôle réutilise le mode de stockage des fichiers de chaque APK. Il compare le même matériel et les mêmes entrées, écran allumé. Les essais de frappe se déroulent en parallèle. Le système peut faire varier la charge processeur, la fréquence et les délais de démarrage.

### Prédiction

Les comptes du téléphone et de la JVM coïncident pour chaque langue utilisée seule et pour chacune avec les neuf langues actives. Les valeurs du tableau sont les bornes des neuf 95ᵉ centiles, après 60 requêtes de chauffe par langue. Elles portent sur le calcul et excluent le dessin, le capteur et la lecture du champ de texte.

| APK dans l’ordre des comparaisons | Une langue | Neuf langues actives |
|---|---:|---:|
| 3.7.4 avec les nouveaux candidats | 0,240 à 0,259 ms | 0,243 à 0,383 ms |
| 3.7.4 avec le classement précédent | 0,236 à 0,279 ms | 0,251 à 0,413 ms |
| 3.7.3 | 0,510 à 0,738 ms | 0,523 à 0,878 ms |
| 3.7.4 avec les nouveaux candidats, deuxième passage | 0,247 à 0,284 ms | 0,259 à 0,375 ms |

### Swipe

Le banc mesure un tracé fixe de dix points dans 48 processus, après 60 essais de chauffe et avec 200 mesures par processus. Chaque valeur ci-dessous est la médiane de six résultats par version et par configuration. La dernière colonne indique la cible sur la médiane.

| Langues actives | Médiane 3.7.3 | Médiane 3.7.4 | p95 3.7.4 | Cible |
|---|---:|---:|---:|---:|
| Français | 0,122 ms | 0,078 ms | 0,123 ms | < 0,10 ms |
| Français et anglais | 0,170 ms | 0,099 ms | 0,171 ms | < 0,20 ms |
| Six langues latines | 0,364 ms | 0,230 ms | 0,306 ms | < 0,60 ms |
| Neuf langues | 0,580 ms | 0,392 ms | 0,463 ms | < 0,50 ms |

Le passage complet distinct à neuf langues mesure 0,411 ms de médiane et 0,537 ms au 95ᵉ centile. Les 30 000 comparaisons des classements issus des implémentations ARM64 et Java concordent. Les trois dispositions retrouvent les 268 076 entrées attendues.

Sur les 10 800 tracés synthétiques, soit 1 200 par langue, les versions 3.7.3 et 3.7.4 donnent chacune 9 505 premiers choix et 10 439 trios corrects. Le passage par la représentation temporisée du clavier donne 9 478 premiers choix et 10 432 trios dans les deux cas. Chaque langue améliore le 95ᵉ centile du calcul du tracé par rapport à la 3.7.3.

En comptant également les gestes rejetés par le service tactile, le trio réussit 10 327 fois à 500 ms de la dernière touche et 10 312 fois à chacun des intervalles de 50, 100, 200 et 300 ms. La perte est de 15 sur 10 800 pour une limite de 216. Le protocole rejoue des gestes synthétiques. Il ne permet pas de mesurer la précision de la saisie au pouce.

### Chargement, mémoire et taille

La mesure du moteur commence à la demande du clavier et se termine quand les dictionnaires sont prêts. Elle exclut le lancement du processus et la composition de la fenêtre. La série principale alterne 30 démarrages après suppression du cache privé des trajectoires et 30 avec réutilisation de ce cache. Le cache système reste disponible. Le p95 est le 29ᵉ résultat dans chaque série triée.

| Mesure à neuf langues | Médiane sans cache | p95 sans cache | Médiane avec cache | p95 avec cache |
|---|---:|---:|---:|---:|
| Première liste | 26 ms | 46 ms | 34 ms | 51 ms |
| Construction de l’index | 164,5 ms | 176 ms | 161,5 ms | 181 ms |
| Index des lectures | 11 ms | 12 ms | 10,5 ms | 12 ms |
| Trajectoires | 61 ms | 62 ms | 9 ms | 9 ms |
| **Moteur complet** | **289 ms** | **306 ms** | **240 ms** | **261 ms** |
| Premier Swipe après disponibilité | 3,388 ms | 19,327 ms | 3,215 ms | 13,834 ms |

Les 60 démarrages prennent au plus **312 ms sans cache et 283 ms avec cache**. La première liste avec dessin en mémoire prend 33 à 47 ms dans dix mesures distinctes. Le cache de 18 143 944 octets se reconstruit après une altération, un changement de disposition ou de langues. Les trois dispositions réutilisent un cache valide.

Les nouveaux index occupent 3,36 Mo. Pour rester sous 40 000 000 octets, la construction compresse les dictionnaires et les décompresse en parallèle dans des tampons directs. Le premier essai sans parallélisme prenait 525 à 536 ms sur trois mesures écran éteint. Avec les lectures parallèles, cinq mesures écran éteint ont donné 297 à 312 ms sur le prototype.

**Le chargement est plus lent et le tas Java augmente par rapport à la construction précédente.** Pour isoler cette différence, une seconde expérience alterne quatre blocs sur le P26, dans l’ordre précédent, actuel, actuel, précédent. Chaque bloc compte huit paires sans et avec cache. Les 64 chargements sont distincts des 60 essais principaux.

| Mesure à neuf langues | Avant | Après | Écart |
|---|---:|---:|---:|
| Chargement médian sans cache | 272 ms | 293 ms | +21 ms |
| Chargement médian avec cache | 221,5 ms | 245 ms | +23,5 ms |
| Première liste médiane sans cache | 27,5 ms | 29 ms | +1,5 ms |
| Première liste médiane avec cache | 29,5 ms | 32 ms | +2,5 ms |
| Tas Java utilisé, deux relevés par APK | 45 Mio | 57 Mio | +12 Mio |
| APK signé | 39 953 638 octets | 39 594 033 octets | −359 605 octets |

Le tas correspond à la mémoire utilisée signalée par le runtime pendant la mesure. La mémoire totale du processus n’est pas mesurée ici. Les limites de 90 Mio pour ce relevé, 80 ms au p95 pour la première liste et 500 ms pour le chargement complet restent respectées.

## Contrôles fonctionnels

Les contrôles des versions 3.7.0 à 3.7.4, l’audit C++ et Java, les changements de langue et la comparaison des classements du Swipe sont passés. Les trois dispositions totalisent 16 716 corrections et 13 284 textes préservés, soit 30 000 cas conformes. Les 3 000 scénarios de saisie mixte réussissent.

Le [test de génération](generation374.py) suit une forme UTF-8 absente du vocabulaire depuis un corpus artificiel jusqu’à la liste de douze propositions. Il vérifie la déduplication, l’exclusion des sources non retenues, l’invariance à l’ordre des lignes de ce corpus et l’absence de report au contexte suivant. Les neuf fichiers PC74 ont été reproduits octet par octet. La comparaison des trois bancs avec leurs APK d’origine vérifie le DEX, les données des modèles et le mode de stockage des fichiers binaires.

Les 29 contrôles des mises à jour ont réussi sur le P26 avec les paquets de test. L’installation par ADB par-dessus l’existant a conservé le code de version, le certificat et les données de l’application. Aucun téléchargement de cette construction depuis GitHub n’a été effectué.

Le contrôle de texte naturel a soumis 1 000 phrases ASCII par langue. Le nombre de phrases modifiées est de 67 en français, 38 en anglais, 394 en turc, 50 en allemand, 76 en espagnol et 100 en italien. Ces changements incluent le rétablissement des accents. Ils ne mesurent pas directement les surcorrections.

## Frappe dans le clavier installé

Sur le P26, un champ de test dédié bloque l’apprentissage et intercepte les actions Envoyer et Rechercher. Le protocole injecte des appuis et relâchements dans le clavier Android, puis vérifie le texte final, espaces et retours à la ligne compris. Seule la passe complète après la correction coréenne est comptée.

| Langues | Scénarios exacts | Appuis injectés |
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

Les essais en chinois, japonais et coréen couvrent quatre cas de composition chacun. La frappe mécanique, le mouvement d’un pouce et la latence de l’écran restent hors de ce protocole. Aucune mesure comparative directe de SwiftKey ou de BB10 n’a été réalisée.

Le français seul et la disposition QWERTZ ont été rétablis. TouchSuite est le clavier actif, la barre du clavier physique est activée et le service tactile est resté en fonctionnement. Les trois applications temporaires de test ont été retirées. Le module de démarrage n’a pas été modifié. Les empreintes ci-dessous correspondent aux fichiers sur le P26 et à ceux du répertoire `dist`.

| Fichier | SHA-256 |
|---|---|
| P26TouchSuite.apk | `cb63ea3696f9280396de9cbd736c9adeb6b112a195a979cd9b137e158582718c` |
| p26-touchd | `8cb6f4f37e1323f4452b2919d81daf624a216850dca987c2436c24cafe0f1d79` |

## Décision de publication

La commande `python3 tests/gate374.py audit/v374-confirmed --compare --generation` retourne le code 1. Le bilan est de **179 contrôles réussis et 12 en échec**. Les neuf seuils du trio et les trois baisses historiques en allemand, espagnol et anglais bloquent la publication. Le contrôle conserve les mêmes cibles et ajoute les comparaisons des douze propositions. Aucun envoi sur GitHub, tag ou paquet de mise à jour public n’a été créé. Les rapports détaillés restent dans `audit/v374-confirmed`.
