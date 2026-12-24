# P26 TouchSuite v3.7.0

## Saisie sur le P26

L’APK signé et le service natif v3.7.0 ont été installés sur un Zinwa P26 en QWERTZ. Le [banc sans autorisations](device/README.md) a injecté 13 098 paires d’appuis et de relâchements avec les codes de balayage du périphérique Android `p26-virtual-kbd`. Les 13 098 appuis ont été vus avant le passage par le clavier. L’éditeur demandait de désactiver l’apprentissage personnalisé. L’application intercepte elle-même les actions Envoyer et Rechercher. Aucun message ni aucune recherche n’est transmis.

| Configuration | Série | Sorties exactes |
|---|---|---:|
| FR | Entrée tenue 50 ms | 12/12 |
| FR | Phrases en français | 60/60 |
| FR + EN | Possessifs et contractions | 7/7 |
| FR + EN | Entrée brève et tenue 75 ms | 20/20 |
| FR + EN | Édition, annulation et champs sensibles fictifs | 24/24 |
| FR + EN | Exemples supplémentaires | 40/40 |
| FR + EN | Phrases initiales et complémentaires | 120/120 |
| FR + EN | Envoyer et Rechercher | 4/4 |
| TR, DE, ES, IT séparément | 80 variations par langue | 320/320 |
| ZH, JA, KO séparément | 4 conversions ou compositions par langue | 12/12 |
| **Total** | **Neuf langues représentées** | **619/619** |

Les essais comparent le champ final en tenant compte des espaces, de la casse, des accents et des sauts de ligne. Les temporisations sont de 14 ms entre les paires d’événements ordinaires, 35 ms pour les trois langues asiatiques et 80 ou 85 ms pour les contrôles ciblés d’Entrée et de possessifs. Les 320 variations supplémentaires proviennent du jeu synthétique. Le total inclut des répétitions et quatre cas seulement par mode asiatique. Ces contrôles ne reproduisent pas les contacts mécaniques, la prise en main ni toutes les applications tierces. Le français seul a été rétabli à la fin de la session.

## Swipe sur le processeur du P26

Le [banc sans interface](device/bench/Measure.java) charge le DEX et les dictionnaires extraits de chaque APK dans un paquet isolé. Le premier passage utilise la v3.6.2, le second la v3.7.0. Les temps sont mesurés après 60 passages de chauffe sur 200 répétitions du même tracé de dix points. Une nouvelle série est lancée pour chaque masque. Les chargements correspondent à une seule initialisation. La mesure exclut le capteur et le rendu.

| Langues actives | Médiane v3.6.2 | Médiane v3.7.0 | p95 v3.7.0 | Chargement v3.6.2 → v3.7.0 | Premier choix, deux versions | Trois choix, deux versions |
|---|---:|---:|---:|---:|---:|---:|
| FR | 0,164 ms | 0,141 ms | 0,285 ms | 331 → 365 ms | 12/12 | 12/12 |
| FR + EN | 0,426 ms | 0,295 ms | 0,369 ms | 516 → 555 ms | 23/24 | 24/24 |
| Six langues latines | 1,661 ms | 1,247 ms | 1,569 ms | 1 419 → 1 537 ms | 65/72 | 72/72 |
| Neuf langues | 4,172 ms | 2,984 ms | 3,878 ms | 1 662 → 1 958 ms | 64/72 | 72/72 |

Les deux dernières colonnes utilisent six mots par langue latine active, une fois au centre des touches puis avec une perturbation reproductible. Avec neuf langues actives, les mots testés restent ceux des six langues latines. Le nombre de mots reconnus est identique dans les deux versions sur ce jeu. Le geste personnalisé est désactivé pendant la mesure.

Les médianes baissent dans les quatre configurations, avec un coût de chargement initial plus élevé. En français seul, le p95 passe de 0,206 à 0,285 ms. Les objectifs de médiane de 0,75 ms en six langues et 1,50 ms en neuf langues restent à atteindre. Sur Mac, la variation de tas Java mesurée lors du chargement des neuf langues passe de 168,6 Mio au relevé précédent à 191,7 Mio.

## Portée

Cette version unique (code 15) regroupe les règles multilingues, les modèles de contexte, les propositions de groupes de mots, les profils de correction et l’adaptation facultative aux touches et au Swipe. Tout le calcul de saisie est local. Le menu du clavier propose Prudent, Équilibré et Intensif. Le réglage initial est Équilibré. Le mode Prudent conserve les suggestions. L’option Intensif ajoute des corrections pour certains mots inconnus proches d’une suite attendue.

Les corrections restent heuristiques. En turc, le clavier distingue par exemple « bende para var » et « ben de geliyorum ». En allemand, il peut conserver « ihr seid » ou corriger « seid gestern » en « seit gestern ». En espagnol, le deuxième mot aide à distinguer « tu casa » de « tú puedes ». En italien, « un anno » et « hanno fatto » suivent des règles différentes. Le chinois et le japonais utilisent un découpage des lectures avec classement contextuel. Les règles de conjugaison japonaises et les propositions coréennes de particules et d’espaces couvrent un ensemble limité de formes.

## Modèles et prédictions

Les statistiques proviennent des [exports détaillés de Tatoeba](https://tatoeba.org/en/downloads), sous [CC BY 2.0 FR](https://creativecommons.org/licenses/by/2.0/fr/). Les [crédits des contributeurs et les empreintes des archives](../android/assets/TATOEBA.txt) sont fournis avec l’application.

Le générateur déduplique les phrases normalisées, réserve environ 5 % des phrases par empreinte avant comptage et limite le nombre de phrases retenues par langue. Il utilise un lissage de Kneser-Ney modifié pour les bigrammes et trigrammes. Pour les langues latines, il ajoute des suites fréquentes issues de trois à cinq mots précédents parmi les mots courants. Le moteur peut proposer une suite dans la barre à partir de ces statistiques ou d’expressions prédéfinies. Le choix reste explicite.

| Langue | Phrases retenues | Transitions | Taille du test | Premier choix | Trois choix sans modèle de corpus | Trois choix avec modèle et contexte |
|---|---:|---:|---:|---:|---:|---:|
| Français | 662 091 | 176 609 | 1 000 | 150 | 128 | 284 |
| Anglais | 1 200 000 | 176 045 | 1 000 | 180 | 153 | 305 |
| Turc | 664 617 | 122 203 | 1 000 | 93 | 57 | 164 |
| Allemand | 726 842 | 161 455 | 1 000 | 153 | 80 | 260 |
| Espagnol | 398 563 | 136 907 | 1 000 | 186 | 93 | 294 |
| Italien | 854 122 | 161 212 | 1 000 | 170 | 76 | 276 |
| Chinois | 80 878 | 46 914 | 1 000 | 267 | 102 | 379 |
| Coréen | 11 953 | 1 509 | 664 | 17 | 3 | 30 |
| Japonais | 121 299 | 58 783 | 1 000 | 393 | 72 | 588 |

Le banc mesure sur ordinateur une position par phrase réservée. Le premier choix correspond à la suggestion centrale avec le modèle actif. Le chinois et le japonais comptent le caractère suivant. Les autres langues comptent le mot suivant, sans distinction de casse. Les scores entre ces deux tâches ne sont pas directement comparables. Le banc isole la prédiction du prochain mot sans remplacer la troisième place par une expression, avec l’apprentissage désactivé.

Sur les 6 000 contextes latins, le passage de deux à cinq mots de contexte donne respectivement 275 → 284 réussites en français, 297 → 305 en anglais, 164 → 164 en turc, 255 → 260 en allemand, 295 → 294 en espagnol et 271 → 276 en italien. La progression varie selon la langue. Les cibles initiales de 35 % en français et 40 % en anglais ne sont pas atteintes. Les neuf corpus fournissent 4 720 365 phrases et 1 041 637 transitions, en plus des 101 081 transitions de base. Tatoeba ne représente pas les conversations personnelles. Le corpus coréen est particulièrement petit.

## Apprentissage local des erreurs

L’adaptation physique requiert l’apprentissage des mots et une activation distincte. Elle est inactive au départ. Les compteurs de substitutions, de lettres doublées et d’espaces omis sont séparés par disposition. La correction est prise en compte après validation ou poursuite de la frappe. Une annulation immédiate empêche la prise en compte de la correction automatique. Après plusieurs observations, un bonus privilégie les candidats concernés. Le rythme de frappe module ce bonus. Pour le Swipe, les sélections explicites après un geste ajustent le décalage moyen du point de départ.

Le fichier privé `motor-v1.bin` contient des compteurs et des valeurs agrégées. Aucun texte ni tracé brut n’y est stocké. Le dictionnaire et les suites de mots personnels ont leurs propres fichiers. Le mode privé bloque l’adaptation et la purge de l’apprentissage réinitialise les compteurs. Le clavier ne déduit pas la main de l’utilisateur à partir de la seule position des touches.

## Contrôles sur ordinateur

- Les [5 000 variations existantes](language.py) et les [5 000 variations supplémentaires](multilingual.py) donnent les sorties attendues en configuration normale. Le test turc utilise désormais « İyi » avec le I majuscule pointé. La casse du terme technique « android » est conservée. Ces 10 000 exemples combinent des débuts de phrase et des fins synthétiques, parfois artificielles. Ils ont servi à régler les règles et ne constituent pas une mesure indépendante.
- Le [lot exploratoire multilingue](switching.tsv) donne 19/20 avec trois, six et neuf langues. La même omission se produit dans les trois configurations. Après « merci abi », le moteur laisse « a demain » sans accent. Ce lot est compté séparément.
- Les 480 tracés déterministes du Swipe donnent le même classement que le calcul exhaustif sans présélection ni arrêt anticipé, dont 374 listes non vides.
- La suite vérifie aussi le service natif, les retours arrière, les champs sensibles, la sélection, la persistance et la purge des refus, les dispositions, le mode prudent, les suggestions de groupes de mots, les marques espagnoles, la composition asiatique, les compteurs et la calibration.

## Reproduction

Depuis la racine du dépôt, utiliser le SDK Android 35, JDK 21, les outils de compilation C++ et Python 3.

```bash
python3 scripts/verify_v3_audit.py
python3 tests/language.py
python3 tests/multilingual.py
python3 tests/release370.py
python3 tests/switching.py
python3 tests/swipe.py
```

Le [banc Android](device/README.md) fournit le protocole de frappe et de mesure. Pour les modèles, déposer les neuf archives détaillées dans un dossier externe sous les noms `fra.tsv.bz2`, `eng.tsv.bz2`, `tur.tsv.bz2`, `deu.tsv.bz2`, `spa.tsv.bz2`, `ita.tsv.bz2`, `cmn.tsv.bz2`, `kor.tsv.bz2` et `jpn.tsv.bz2`. Contrôler les empreintes, car les exports publics évoluent. Ces commandes régénèrent les cas d’évaluation hors du dépôt et mesurent les modèles fournis.

```bash
python3 scripts/train_lm.py "$CORPUS" --eval-only
python3 tests/predictions.py "$CORPUS"
```

Pour réentraîner tous les modèles dans une copie de travail, supprimer l’option `--eval-only`. Cette opération remplace les neuf fichiers binaires et les crédits.
