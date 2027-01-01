# P26 TouchSuite 3.8.2 · Validation sur le Zinwa P26

La référence de précision est la [3.8.1 publiée](validation-v381.md), révision `0addc5d`. La référence de vitesse est la [3.8.0](validation-v380.md), révision `91a2a71`. Le clavier conserve trois suggestions, le profil stable par défaut et le profil hybride en option.

L’APK signée porte le code Android 29 et occupe 59 918 283 octets. Son empreinte SHA-256 est `de5886fbf567d200a8bf45e655f0ed9ac3134d79712a6d5b40b7e3cef9d1d3e1`. Son certificat et le binaire du service tactile correspondent à ceux de la 3.8.1.

## Ce qui change

1. **Temps de calcul.** Le classement étendu passe de douze à trente-deux candidats uniquement quand un indice de contexte le justifie. Le moteur retarde le décodage des formes supplémentaires et réutilise la projection du réseau récurrent. Sur ARM64, il calcule les scores normalisés et évalue les arbres par lots. La version Java sert de solution de repli. La bibliothèque ARM64 déploie les poids entiers sur 16 bits sans perte, conserve les accumulations sur 32 bits et utilise un classement stable en cas d’égalité. Les nouveaux index utilisent uniquement les dictionnaires publics.
2. **Données.** Le générateur utilise les partitions publiques d’entraînement existantes et des répliques courtes extraites de Tatoeba. Il contrôle les empreintes des phrases normalisées et le pli de la phrase parente. L’attribution complémentaire se trouve dans [TATOEBA-382.txt](../android/assets/TATOEBA-382.txt). Ces sources ne fournissent pas un historique de conversations personnelles.
3. **Génération.** Neuf tables de 215 495 octets au total mémorisent des suites observées, avec des clés de contexte, de racine et de terminaison. Le modèle garde les graphies observées. Les mesures sur lectures complètes en chinois et en japonais complètent les anciens tests par caractère.
4. **Classement.** Un réseau entraîné hors téléphone calibre un score par forme. Les tables embarquent ce score sur un octet et le nombre d’observations plafonné. Un déplacement du centre exige aussi deux signaux concordants, l’un littéral et l’autre indirect. Les essais initiaux moins restrictifs avaient perdu huit premiers choix par profil sur les lots historiques.
5. **Langues.** Le routage existant compare deux langues plausibles. Une correction qui changerait les lettres d’un fragment probablement étranger peut être suspendue. La casse, les accents et les apostrophes restent possibles. Les mots personnels gardent la priorité.
6. **Habitudes.** Un bonus temporaire apparaît après deux transitions identiques en huit choix au plus. Il diminue après huit transitions et expire après vingt-quatre. Les 96 repères récents restent en mémoire, sans sauvegarde supplémentaire du texte. L’effacement des apprentissages les retire.
7. **Swipe.** Le filtre natif examine d’abord les longueurs proches du tracé et élimine les plages hors de portée. Le décodeur réutilise la trajectoire si le lissage ne l’a pas déplacée.
8. **Ruban.** Après un Swipe jugé sûr, le clavier peut proposer la suite. Un appui long au centre retrouve les alternatives du Swipe. Une sélection se vérifie contre le texte et la position de l’éditeur. Les champs privés et les tracés ambigus conservent le comportement prudent.

## Précision sur ordinateur

La comparaison porte sur la réponse au centre et sur sa présence dans le trio. Un recul d’une langue, d’un profil ou d’une série reste visible séparément. Les positions peuvent être répétées entre configurations. La colonne du centre est identique dans les deux profils des séries suivantes.

| Échantillon | Positions par profil | Centre | Trio stable | Trio hybride |
|---|---:|---:|---:|---:|
| [Historique, 462 groupes](validation-v382-context.csv) | 733 152 | 136 566 | 215 414 | 216 018 |
| [MASSIVE développement, 18 groupes](validation-v382-context.csv) | 15 773 | 4 518 | 6 628 | 6 635 |
| [MASSIVE test](validation-v382-test.csv) | 22 460 | 6 293 | 9 197 | 9 211 |
| [Échanges courts](validation-v382-conversations.csv) | 988 | 224 | 363 | 362 |

Ces scores restent identiques à la 3.8.1. Le gain visé de trois points dans le trio et d’un point au centre reste à démontrer. Les [douze échanges par langue](conversations382.tsv) ont été rédigés pour un test fonctionnel. L’échantillon est trop limité pour estimer les performances de la conversation réelle. Les tours sont évalués séparément. Le test chinois et japonais demande le caractère suivant. Sur les [lectures complètes avec homophones](validation-v382-readings.csv), le trio retrouve 24 mots chinois sur 24 et 22 mots japonais sur 24, comme en 3.8.1.

Sur les [27 changements d’habitude simulés](validation-v382-adaptation.csv), après trois choix initiaux et une pause de 26 transitions, une exception laisse le premier choix intact. Après deux choix rapprochés, la nouvelle habitude arrive au centre dans 27 cas contre 0 en 3.8.1. Le trio contient les deux formes dans les deux versions. Ce scénario vérifie la règle d’apprentissage, sans prédire sa fréquence en usage réel.

## Saisie et Swipe sur ordinateur

Les [12 000 essais de frappe par profil](validation-v382-spacing.csv) comprennent des phrases intactes et des espaces volontairement omis dans six langues. Le test historique `spacing376.py` signale tout changement sur du texte intact. Il se termine donc avec le code 1. Les deux changements par profil sont des corrections réussies en turc et en espagnol. Aucune phrase auparavant exacte ne devient fausse. Le total passe de 6 643 à 6 645 réponses exactes par profil. Quatre essais avec espace manquant changent par profil sans devenir exacts.

Les [10 800 tracés simples](validation-v382-swipe.csv) donnent 9 806 premiers choix corrects et 10 439 bonnes réponses dans le trio. Avec le minutage, les résultats sont de 9 729 et 10 432. Le français reste à 1 119 sur 1 200 au premier rang, soit 93,25 %. Le [lot en contexte](validation-v382-swipe-test.csv) retrouve 12 313 premières réponses et 12 857 trios sur 15 391. Le [lot de développement](validation-v382-swipe-dev.csv) couvre également 10 737 tracés. Les scores restent identiques à la 3.8.1.

Le filtre ARM64 compilé pour le Mac a été comparé au calcul exhaustif sur 10 000 tracés aléatoires avec quatre configurations. Les dix mille réponses concordent. Les 108 séries JVM sur deux corpus, avec et sans préfixes latins, donnent les mêmes indicateurs individuels avec et sans la bibliothèque native. Ces contrôles ne permettent pas de conclure sur la vitesse sous Android ni de classer TouchSuite face à SwiftKey ou BB10.

Le passage aux index a révélé une hypothèse du test `Release380`. Il modifiait une clé dans le même tampon après chargement du dictionnaire. Le test construit maintenant un nouvel index pour le second dictionnaire, comme lors d’un chargement de modèle. Il garde ses 45 vérifications. Le [contrôle supplémentaire](selection382.py) a vérifié la position de chacune des 603 004 lignes de dialogue et des 267 586 entrées de contexte, ainsi que 1 000 classements face à un tri de référence.

## Sur le Zinwa P26

L’installation par mise à jour a conservé le clavier par défaut et le service tactile. La vérification a porté sur le noyau `5.10.198-g517591b3d0e8`, dans la même session Android. Le banc temporaire réutilise le DEX, les dictionnaires et les bibliothèques de chaque APK. Il sépare les phrases d’essai de l’apprentissage du clavier installé.

Les [252 comparaisons de précision](validation-v382.csv) incluent 108 séries sur le Mac et 144 sur le P26. Les neuf langues sont évaluées séparément. Les deux classements sont comparés à la 3.8.1. Aucune série ne perd de réponse au centre ni dans le trio. Lorsque le banc dispose du détail par exemple, aucun succès du trio n’a été perdu. Les autres séries comparent les totaux.

| P26, résultats identiques à la 3.8.1 | Positions | Centre | Trio |
|---|---:|---:|---:|
| Mot suivant, stable | 29 803 | 8 316 | 12 274 |
| Mot suivant, hybride | 29 803 | 8 316 | 12 308 |
| Avec préfixe dans les six langues latines, par profil | 45 430 | 16 484 | 21 849 |
| Swipe, mots et échantillons avec et sans minutage | 21 816 | 19 751 | 21 087 |

Les 76 scénarios de saisie dans l’éditeur local sont exacts après 1 431 frappes. Les contrôles des contacts (17), des outils (2), des symboles (22), du ruban (23) et du scénario de discussion passent. Les 30 essais de la palette d’emojis passent dans chacun des deux modes. Le parcours du panneau couvre 3 944 sélections et 136 changements de page. Les 29 vérifications de mise à jour et les 1 104 comparaisons de scores des arbres en Java et en code natif passent. La dictée a traité un enregistrement synthétique sans ouvrir le micro. Après corruption volontaire du cache du banc, le moteur a reconstruit les données en 394 ms.

L’utilisateur a validé les sept exercices physiques sur le P26, câble connecté. Le rapport du banc confirme les sept résultats sur la première compilation 3.8.2, avant la mise à jour système. Les optimisations suivantes conservent le même exécutable tactile et le même code de gestion des gestes. Les tests automatiques de l’éditeur ont été répétés avec l’APK finale. Aucun second passage manuel n’est comptabilisé. Cette manipulation ne teste pas le démarrage de Shizuku après un redémarrage sans USB.

### Conditions de publication

La référence de vitesse est la mesure de la 3.8.0 sur le P26, avec vérification supplémentaire des seuils publiés le 1ᵉʳ janvier. Pour chaque moteur, on retient la plus exigeante des deux références. Le P95 correspond au temps sous lequel se terminent 95 % des calculs d’une série. Le résultat de prédiction est la médiane des 36 P95 des neuf langues, deux profils et deux corpus. Pour le Swipe, chaque langue a cinq passages de 200 tracés fixes. On calcule la médiane de ses cinq P95, puis la médiane des neuf langues. Ces temps mesurent le moteur, sans inclure le mouvement du doigt ni l’affichage du résultat.

### Comparaison du calcul sur le P26

Les [182 mesures](validation-v382-times.csv) comprennent la prédiction, le Swipe et les démarrages à froid et avec cache. Toutes les valeurs du tableau sont en millisecondes. Les mesures comparées proviennent du même démarrage après la mise à jour système. Les passages interrompus et les mesures sous l’écran de verrouillage ont été écartés.

| Langue | Mot suivant 3.8.0 | Mot suivant 3.8.2 | Swipe 3.8.0 | Swipe 3.8.2 |
|---|---:|---:|---:|---:|
| Français | 0,3085 | 0,311 | 0,16285 | 0,11715 |
| Anglais | 0,3105 | 0,3005 | 0,15208 | 0,14915 |
| Turc | 0,4185 | 0,396 | 0,16308 | 0,13269 |
| Allemand | 0,4125 | 0,3885 | 0,129 | 0,10823 |
| Espagnol | 0,3875 | 0,374 | 0,12523 | 0,14685 |
| Italien | 0,3715 | 0,3765 | 0,14892 | 0,14762 |
| Chinois | 0,29 | 0,2935 | 0,19177 | 0,20123 |
| Coréen | 0,2835 | 0,2905 | 0,18031 | 0,16854 |
| Japonais | 0,306 | 0,31 | 0,16485 | 0,17239 |
| **Ensemble** | **0,3135** | **0,3115** | **0,16285** | **0,14762** |

Le mot suivant passe de [0,395 ms en 3.8.1](validation-v382-previous.csv) à 0,3115 ms en 3.8.2. La médiane s’améliore dans chacune des neuf langues par rapport à la 3.8.1. Par rapport à la 3.8.0, la médiane du mot suivant reste plus élevée en français, italien, chinois, coréen et japonais. Celle du Swipe reste plus élevée en espagnol, chinois et japonais. Le P95 maximal est de 0,47 ms. Les références publiées pour la 3.8.0 étaient de 0,316 ms et 0,20115 ms. Le temps global peut masquer des écarts dans les deux sens selon la langue. Quelques microsecondes de différence ne permettent pas de conclure à un gain perceptible. Le chargement des neuf langues prend 373 ms à froid en médiane (maximum de 396 ms) et 324 ms avec cache, contre 324 et 273 ms pour la 3.8.0.

La 3.8.2 satisfait les deux seuils de vitesse globaux et les contrôles de précision par langue. Le résultat ne signifie pas que chaque langue est plus rapide que la 3.8.0. Les deux modèles de comparaison ont été rejoués dans des applications isolées. Les 45 tables décompressées sur le téléphone correspondent aux empreintes des fichiers sources.

## Reproduire les mesures

Les dépendances de compilation figurent dans le [README](../README.md). Les tables embarquées permettent de compiler directement. Pour les régénérer, `TRAIN` contient les neuf fichiers normalisés `text_<langue>.txt`, `INPUTS` les archives Tatoeba et MASSIVE utilisées pour les versions précédentes. Utiliser un répertoire de travail distinct dans `WORK`.

```bash
mkdir -p "$WORK"
python3 scripts/turns382.py "$TRAIN" "$INPUTS" "$WORK/turns" android/assets
bash scripts/train382.sh "$WORK/turns" android/assets
bash scripts/build.sh
python3 tests/assets374.py
python3 tests/release382.py
```

`REF` contient les sources de la 3.8.1. `EVAL/data` contient les deux séries d’évaluation par langue. Les exemples privés ne sont pas nécessaires. Le [banc Android](device/README.md#banc-comparatif) fournit les journaux de précision sous `WORK/bench/before` pour la 3.8.1 et `WORK/bench/release` pour la 3.8.2.

```bash
python3 tests/language380.py "$REF" "$EVAL/data" "$WORK/base.csv"
python3 tests/language380.py . "$EVAL/data" "$WORK/final.csv"
python3 tests/blind381.py "$INPUTS/massive.tar.gz" "$TRAIN" "$WORK/dev"
python3 tests/blind381.py "$INPUTS/massive.tar.gz" "$TRAIN" "$WORK/test" --partition test
python3 tests/check381.py "$REF" "$EVAL" "$WORK/dev" "$WORK/context.csv" --versions 381 382
python3 tests/check381.py "$REF" "$EVAL" "$WORK/test" "$WORK/test.csv" --blind-only --versions 381 382
python3 tests/swipe381.py "$REF" "$WORK/dev" "$WORK/swipe-dev.csv" --versions 381 382
python3 tests/swipe381.py "$REF" "$WORK/test" "$WORK/swipe-test.csv" --versions 381 382
python3 tests/spacing382.py "$INPUTS" "$REF" "$WORK/edits.csv"
python3 tests/adaptation382.py "$REF" "$WORK/adaptation.csv"
python3 tests/conversations382.py "$REF" "$WORK/conversations.csv"
python3 tests/readings382.py "$REF" "$WORK/readings.csv"
python3 tests/gate380.py "$WORK" "$WORK/results.csv" --versions 381 382
```

Pour la comparaison de vitesse, réserver un second dossier `SPEED`. Reprendre le [protocole des cinq passages](validation-v381.md#reproduction-locale) avec la **3.8.0** dans `SPEED/bench/before` et `SPEED/awake/before`, la **3.8.2** dans les sous-dossiers `release`. Conserver l’écran allumé et déverrouillé. La commande suivante vérifie les 36 séries de prédiction, les 45 séries de Swipe et les dix démarrages de chaque version.

```bash
python3 tests/speed382.py "$SPEED" "$WORK/times.csv"
```

Pour tester aussi le code natif sur un Mac ARM64 avec le JDK 21, utiliser une bibliothèque compilée pour la machine hôte.

```bash
export P26_SWIPE_LIBRARY="$WORK/native"
mkdir -p "$P26_SWIPE_LIBRARY"
clang++ -O3 -std=c++20 -Wall -Werror -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/darwin" -dynamiclib daemon/swipe_filter.cpp -lz -o "$P26_SWIPE_LIBRARY/libp26swipe.dylib"
python3 tests/selection382.py
python3 tests/swipe.py
```
