# P26 TouchSuite 3.8.3 · Validation sur le Zinwa P26 du 2 janvier 2027

**La 3.8.3 est publiée avec un léger ralentissement du Swipe (+1,84 %).** Les neuf langues conservent ou améliorent leurs scores de précision sur les séries comparées, dans les deux profils. La prédiction du mot suivant est légèrement plus rapide dans la comparaison directe et reste au-dessus du temps publié pour la [3.8.2](validation-v382.md). Le gain en précision est trop faible pour conclure à une amélioration en conversation.

La référence est la 3.8.2 du dépôt (`356cb08`, code 29). La 3.8.3 porte le code 30 et occupe 58 903 087 octets. L’empreinte SHA-256 de l’APK signée correspond à celle du fichier installé après les essais.

```text
6d6b2aaa0b1c26ec06955bc828d08a19da29e754be7242d11b14ab328ce5d536
```

Le certificat et le binaire du service tactile sont identiques à ceux de la 3.8.2. L’installation par mise à jour conserve le clavier actif. La validation a eu lieu sous Android 17, noyau `5.10.198-g517591b3d0e8`, dans la même session de démarrage. La [publication GitHub](https://github.com/dexxa057/p26-touchsuite/releases/tag/v3.8.3) reprend exactement l’APK testée.

## Vitesse et décision

Les [182 mesures](validation-v383-times.csv) ont été prises sur le même P26 déverrouillé. Le banc isolé reprend le code et les ressources des deux APK. Les temps de calcul excluent le geste de l’utilisateur et l’affichage. Le [contrôle de vitesse](speed383.py) retient la plus exigeante des deux références pour chaque mesure. Il se termine avec le code 1. La publication de cette version constitue une exception au critère de vitesse. Les seuils restent inchangés.

| Mesure | 3.8.2 publiée | 3.8.2 remesurée | 3.8.3 installée | Bilan |
|---|---:|---:|---:|---|
| Mot suivant, médiane des P95 | 0,3115 ms | 0,3225 ms | 0,3190 ms | Seuil publié dépassé |
| Swipe, médiane des P95 | 0,14762 ms | 0,19577 ms | 0,19938 ms | Deux seuils dépassés |
| Chargement à froid des neuf langues, médiane | 373 ms | 371 ms | 355 ms | Atteint |
| Avec cache, médiane | 324 ms | 313 ms | 304 ms | Indicateur complémentaire |

Sur cette session, le mot suivant prend 3,5 microsecondes de moins et le Swipe 3,61 microsecondes de plus (+1,84 %). La 3.8.2 elle-même tourne plus lentement que lors des essais précédents. On ne peut donc pas attribuer tout l’écart historique à la 3.8.3. Les mesures ne permettent pas non plus de conclure que l’écart entre les deux APK est perceptible au doigt.

Le P95 est la durée sous laquelle se terminent 95 % des calculs d’une série. Pour le mot suivant, le bilan utilise les 36 P95 des neuf langues, deux profils et deux corpus. Pour le Swipe, chaque langue a cinq passages de 200 décodages fixes, en alternant l’ordre des versions entre passages. Le bilan utilise la médiane des neuf médianes par langue. Les démarrages ont été répétés cinq fois avec et sans cache. La 3.8.3 atteint au maximum 358 ms à froid et 0,473 ms pour le P95 du mot suivant.

| Langue | Mot suivant 3.8.2 (ms) | 3.8.3 (ms) | Swipe 3.8.2 (ms) | 3.8.3 (ms) |
|---|---:|---:|---:|---:|
| Français | 0,3575 | 0,3285 | 0,16239 | 0,16146 |
| Anglais | 0,3240 | 0,3120 | 0,21515 | 0,19969 |
| Turc | 0,4915 | 0,4075 | 0,19577 | 0,20146 |
| Allemand | 0,3895 | 0,3965 | 0,16185 | 0,16315 |
| Espagnol | 0,3785 | 0,3800 | 0,18746 | 0,18715 |
| Italien | 0,3750 | 0,3790 | 0,20769 | 0,20431 |
| Chinois | 0,3030 | 0,3015 | 0,21008 | 0,20254 |
| Coréen | 0,2980 | 0,2920 | 0,19300 | 0,19692 |
| Japonais | 0,3035 | 0,3145 | 0,20454 | 0,19938 |

Deux variantes natives ont ensuite été essayées uniquement dans le banc temporaire. La première regroupe les calculs du réseau et précalcule une partie de la géométrie. La seconde regroupe aussi les recherches et les parcours d’arbres. Elles ont conservé les scores des 36 séries de prédiction. Leurs médianes exploratoires atteignent respectivement 0,316 et 0,314 ms pour le mot suivant, 0,18308 et 0,18492 ms pour le Swipe. Chaque variante n’a eu qu’un passage de Swipe par langue. Elles sont exclues des mesures de l’APK installée.

## Précision

Les [252 comparaisons](validation-v383.csv) couvrent 108 séries sur Mac et 144 sur P26. Le contrôle compare séparément chaque langue, profil et série. Il vérifie le premier choix et la présence de la réponse dans les trois propositions. Les compteurs de pertes sont nuls sur les séries détaillées par exemple. Une cellule vide indique que seuls les totaux de la série sont disponibles. Les essais répétés entre profils et plateformes ne constituent pas des observations indépendantes.

| Série sur P26 | Positions | Premier choix 3.8.2 → 3.8.3 | Dans le trio 3.8.2 → 3.8.3 |
|---|---:|---:|---:|
| Mot suivant, stable | 29 803 | 8 316 → 8 316 | 12 274 → 12 274 |
| Mot suivant, hybride | 29 803 | 8 316 → 8 316 | 12 308 → 12 308 |
| Préfixe de 1 à 3 lettres, par profil | 45 430 | 16 484 → 16 484 | 21 849 → 21 852 |
| Swipe simulé, tous lots et minutages | 21 816 | 19 751 → 19 757 | 21 087 → 21 095 |

Le gain sur préfixes vient d’un cas allemand et de deux cas espagnols après trois lettres. Cette mesure couvre les six langues à alphabet latin. Sur les [10 800 tracés simples](validation-v383-swipe.csv), les premiers choix passent de 9 806 à 9 809 et les trios de 10 439 à 10 443. Avec minutage, ils passent de 9 729 à 9 732 et de 10 432 à 10 436. Le français gagne deux premiers choix et atteint 1 121/1 200 (93,42 %). Il en manque 19 pour atteindre 95 %.

| Série sur ordinateur | Positions par profil | Premier choix, deux profils | Trio stable | Trio hybride |
|---|---:|---:|---:|---:|
| [Historique, 462 groupes](validation-v383-context.csv) | 733 152 | 136 566 | 215 414 | 216 018 |
| [MASSIVE développement](validation-v383-dev.csv) | 15 773 | 4 518 | 6 628 | 6 635 |
| [MASSIVE test](validation-v383-test.csv) | 22 460 | 6 293 | 9 197 → 9 198 | 9 211 → 9 212 |
| [Échanges courts](validation-v383-conversations.csv) | 988 | 224 | 363 | 362 |

Les valeurs seules sont identiques entre versions. MASSIVE test apporte une réponse allemande supplémentaire dans le trio par profil, soit +0,00445 point. Les objectifs de +1 point au premier rang et +3 points dans le trio restent hors d’atteinte sur cette série. Ces corpus ont servi aux comparaisons précédentes. Ils ne mesurent pas la qualité relative à SwiftKey ou BB10.

En chinois et japonais, les tests de prédiction par caractère sont complétés par les [lectures de mots entiers](validation-v383-readings.csv). Les trios retrouvent 24/24 en chinois et 22/24 en japonais dans les deux versions. Les [27 essais d’adaptation](validation-v383-adaptation.csv) restent réussis. En Swipe contextualisé, le [développement](validation-v383-swipe-dev.csv) reste identique sur 10 737 tracés. Le [test](validation-v383-swipe-test.csv) gagne un trio en turc, soit 12 858/15 391, avec 12 313 premiers choix inchangés.

### Frappes économisées sur des messages complets

Le [nouveau jeu de 72 messages](messages383.tsv) contient huit messages par langue. Le [rejeu](Messages383.java) compte une action pour choisir une proposition exacte et exclut ponctuation et séparateurs. L’apprentissage est coupé. Les six langues latines autorisent jusqu’à trois lettres de préfixe. Les autres utilisent la longueur d’une lecture du dictionnaire. Sur 392 unités, 367 ont une lecture exploitable. Six unités coréennes et dix-neuf japonaises restent hors calcul.

Les [résultats](validation-v383-messages.csv) donnent 443 actions économisées sur 1 426 en stable et 444 en hybride, sans changement entre versions. Il s’agit d’une estimation du nombre de touches évitées, sans mesure du temps de lecture ni de la vitesse réelle de frappe.

## Les huit chantiers dans l’APK installée

1. **Génération conditionnelle.** Le classement garde ses parcours à 12 et 32 candidats et peut en examiner 64 lorsqu’un indice le justifie. Le ruban affiche toujours trois propositions. Un préfixe latin de deux lettres ou plus peut compléter une place libre.
2. **Apprentissage à partir des erreurs.** La [3.8.2 figée](../scripts/ResidualSamples.java) fournit 459 386 exemples issus d’une partition d’entraînement réservée. Un [réseau de 24 unités cachées](../scripts/residual383.cpp) apprend hors téléphone à estimer l’intérêt d’un mot absent des trois choix initiaux. Les neuf index embarquent 105 781 entrées sur 1 445 061 octets, avec un score sur un octet par entrée. Le passage au centre exige plusieurs indices concordants.
3. **Traitement par langue.** Les clés exploitent le contexte proche et éloigné, des terminaisons, des racines et la fin des composés allemands. Les formes proposées ont été observées dans les données. Le chinois et le japonais gardent un seuil prudent pour les indices indirects.
4. **Données de conversation.** Le [prétraitement](../scripts/dialogue_data383.py) a ajouté 273 414 segments distincts après filtrage, à partir d’OpenAssistant et de Chatbot_data_for_Korean. Les sources et licences figurent dans [CONTEXT.txt](../android/assets/CONTEXT.txt). Les 33 873 362 positions d’entraînement incluent le corpus existant. Les ajouts sont inégaux, avec 149 344 segments anglais, 84 063 espagnols, 15 462 coréens, 9 405 allemands, 7 328 chinois, 5 930 français, 1 391 italiens, 410 japonais et 81 turcs. L’objectif de plusieurs millions de nouveaux échanges reste à atteindre.
5. **Adaptation temporaire.** Jusqu’à 64 associations restent en mémoire pendant la saisie. Deux confirmations d’une même alternative peuvent la faire remonter au centre. Les changements d’éditeur effacent cet état et les champs sensibles sont exclus.
6. **Swipe.** Le décodeur vérifie les arrêts du doigt et l’ordre des touches sur le tracé brut pour récupérer un mot supplémentaire. Il peut aussi ajuster la fin du tracé après quatre confirmations selon le sens, la touche et la disposition. L’ajustement de fin expire avec l’éditeur.
7. **Trois emplacements stables.** Les deux choix latéraux peuvent conserver leur côté quand le préfixe s’allonge. Des suites répétées peuvent étendre une suggestion à trois mots. L’appui long permet de retrouver l’alternative.
8. **Calcul et chargement.** Le réseau réutilise le dernier calcul pour des entrées identiques, puis réévalue les votes personnels. Le calcul ARM64 regroupe les normalisations avec NEON. La représentation compacte DL83 économise 2 470 616 octets avant empaquetage. Les 603 004 lignes ont été relues avec le code Java de l’application et comparées à la source.

## Contrôles fonctionnels

Sur le P26, l’utilisateur a validé les **sept gestes** en commençant par « salut », câble branché. Les journaux du test confirment les sept bits de réussite et le même démarrage Android. Cet essai ne mesure pas la reprise après un redémarrage sans USB.

Le clavier installé a réussi 76 scénarios de saisie (1 431 touches), les contrôles de discussion et de défilement, 17 contrôles de contact, 2 d’outils, 22 de symboles et 23 du ruban. Deux problèmes de préparation du banc, un chemin de ressources et une bibliothèque de discussion manquante, ont été corrigés dans les outils de test avant le passage complet.

Les contrôles comprennent également 30 essais d’emojis dans chacune des deux configurations, 3 944 glyphes et 136 transitions de page, 29 vérifications de mise à jour et une dictée locale sur un échantillon synthétique sans usage du micro. Après endommagement volontaire du cache du banc isolé, le chargement complet a abouti en 357 ms. Les empreintes des 45 tables décompressées correspondent aux sources pour chaque version. Les 1 104 contrôles des arbres de décision passent.

Sur le Mac, les 23 suites de contrôle ont abouti. Les 24 000 essais de frappe et d’espaces dans les six langues latines, deux profils réunis, ont reproduit les textes de la 3.8.2. Le [journal des différences](validation-v383-edits.csv) contient donc seulement son en-tête. Les vérifications natives comparent 10 215 015 normalisations au calcul scalaire, 1 000 classements à un tri de référence et 10 000 tracés au filtre exhaustif. Toutes les valeurs comparées concordent.

Les trois applications de test ont été retirées. La veille a retrouvé sa valeur initiale. La vérification finale confirme la 3.8.3 comme méthode de saisie active et le service `p26-touchd` en fonctionnement.

## Reproduire les contrôles

Les index nécessaires sont fournis avec les sources locales. Les prérequis sont décrits dans le [README](../README.md). Pour régénérer les index, utiliser un répertoire de travail distinct dans `WORK`, une copie de la 3.8.2 dans `REF`, son corpus normalisé dans `TRAIN382` et les deux fichiers `oasst.gz` et `ko_chat.csv` dans `EXTRA`. Les empreintes attendues figurent dans le prétraitement. Le processus d’entraînement est facultatif pour compiler l’APK.

```bash
mkdir -p "$WORK"
python3 scripts/residual_samples383.py "$REF" "$TRAIN382" "$WORK/training"
python3 scripts/dialogue_data383.py "$EXTRA" "$TRAIN382" "$WORK/mixed"
bash scripts/train383.sh "$WORK/mixed" "$WORK/training" "$WORK/models"
for f in "$WORK"/models/residual_*.idx; do cmp "$f" "android/assets/$(basename "$f")" || exit 1; done
```

Le répertoire `EVAL/data` contient les jeux historiques. Les répertoires `DEV` et `TEST` contiennent les deux partitions MASSIVE préparées par [blind381.py](blind381.py). Les scripts historiques d’adaptation, de conversations, de lecture et d’espacement utilisent des en-têtes fixes. Dans les tableaux joints, les suffixes des colonnes sont renommés selon les deux versions effectivement évaluées.

```bash
bash scripts/build.sh
python3 tests/assets374.py
python3 tests/packed383.py
python3 tests/release383.py
python3 tests/contexts383.py "$REF" "$EVAL" "$WORK/context.csv"
python3 tests/messages383.py "$REF" "$WORK/messages.csv"
python3 tests/spacing382.py "$EVAL/inputs" "$REF" "$WORK/edits.csv"
for test in conversations readings adaptation; do
    python3 "tests/${test}382.py" "$REF" "$WORK/$test.csv"
done
python3 tests/check381.py "$REF" "$EVAL" "$DEV" "$WORK/dev.csv" --blind-only --versions 382 383
python3 tests/check381.py "$REF" "$EVAL" "$TEST" "$WORK/test.csv" --blind-only --versions 382 383
python3 tests/swipe381.py "$REF" "$DEV" "$WORK/swipe-dev.csv" --versions 382 383
python3 tests/swipe381.py "$REF" "$TEST" "$WORK/swipe-test.csv" --versions 382 383
python3 tests/language380.py "$REF" "$EVAL/data" "$WORK/base.csv"
python3 tests/language380.py . "$EVAL/data" "$WORK/final.csv"
```

Le [banc Android](device/README.md#banc-comparatif) fournit les journaux sous `WORK/bench/{before,release}` pour la précision et `WORK/awake/{before,release}` pour les cinq passages chronométrés de chaque version. Le dernier contrôle doit signaler que la vitesse visée n’est pas atteinte avec les mesures de cette session.

```bash
python3 tests/gate380.py "$WORK" "$WORK/results.csv" --versions 382 383
python3 tests/speed383.py "$WORK" "$WORK/times.csv"
```
