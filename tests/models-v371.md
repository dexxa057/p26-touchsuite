# Modèles embarqués de la v3.7.1

Le calcul des suggestions se fait sur le téléphone. La compilation utilise les tables déjà présentes dans le dépôt. La préparation des corpus est facultative et se fait sur ordinateur, sans données personnelles du P26.

## Provenance

- Les [modèles de la v3.7.0](validation-v370.md) restent la source de référence pour les phrases courtes. Le fichier [TATOEBA.txt](../android/assets/TATOEBA.txt) donne les contributeurs, les empreintes des archives et les conditions de réutilisation.
- Les messages proviennent de [OpenAssistant OASST1](https://huggingface.co/datasets/OpenAssistant/oasst1/tree/main), fichier [2023-04-12_oasst_ready.messages.jsonl.gz](https://huggingface.co/datasets/OpenAssistant/oasst1/blob/main/2023-04-12_oasst_ready.messages.jsonl.gz), SHA-256 `286a6e9a5a413b3272ae9c0b5a20d327983dea1c24342ae28cb244a6da65185c`. La [licence Apache 2.0](../android/assets/OASST-LICENSE.txt) est embarquée avec les tables. Il s’agit d’échanges avec un assistant. Ils ne représentent pas tous les usages de la messagerie entre proches.
- Les autres textes proviennent des contributeurs de [Wikipédia](https://huggingface.co/datasets/wikimedia/wikipedia), [instantané du 1er novembre 2023](https://huggingface.co/datasets/wikimedia/wikipedia/tree/b04c8d1ceb2f5cd4588862100d08de323dccfbaa). Le premier fichier Parquet de chaque langue est utilisé dans son ordre de lecture. Il ne constitue pas un échantillon aléatoire de l’encyclopédie. Les tables dérivées `next_*.idx` sont distribuées sous [CC BY-SA 3.0](https://creativecommons.org/licenses/by-sa/3.0/). Les [mentions intégrées](../android/assets/CONTEXT.txt) distinguent la licence des données de celle du code.

| Langue | Phrases Tatoeba | Segments OASST1 | Segments Wikipédia | Transitions supplémentaires |
|---|---:|---:|---:|---:|
| FR | 662 091 | 7 553 | 1 360 000 | 356 563 |
| EN | 1 200 000 | 193 682 | 1 360 000 | 331 467 |
| TR | 664 617 | 108 | 1 360 000 | 322 269 |
| DE | 726 842 | 11 813 | 1 360 000 | 347 042 |
| ES | 398 563 | 109 862 | 1 360 000 | 355 990 |
| IT | 854 122 | 2 006 | 1 360 000 | 352 341 |
| ZH | 80 878 | 13 237 | 1 360 000 | 241 911 |
| KO | 11 953 | 22 | 1 360 000 | 104 937 |
| JA | 121 299 | 869 | 1 360 000 | 236 159 |
| **Total** | **4 720 365** | **339 152** | **12 240 000** | **2 648 679** |

Les 17 299 517 entrées comptées additionnent les phrases du modèle précédent et les segments du nouveau corpus. La déduplication se fait par langue dans chaque entraînement, sans garantie d’unicité entre les deux éditions. Les 3 791 397 transitions comprennent 101 081 transitions initiales, 1 041 637 issues de Tatoeba et 2 648 679 supplémentaires. Une transition peut figurer dans plusieurs tables.

## Fonctionnement

1. [train_context.py](../scripts/train_context.py) découpe les textes, ignore les fragments contenant notamment des liens HTTP ou un signe @, normalise les apostrophes et applique NFC et les minuscules. Le chinois et le japonais sont découpés en caractères, le coréen en unités séparées par des espaces. Les chiffres sont exclus. Un segment de dialogue a un poids de cinq contre un pour un segment encyclopédique. Les compteurs de suites rares sont élagués pendant le comptage. Le vocabulaire de sortie reste borné par les dictionnaires.
2. Chaque contexte est représenté par une empreinte sur 64 bits. Chaque transition stocke un score logarithmique sur un octet et un identifiant de mot sur deux octets. L’index ordonné et le répertoire des chaînes sont lus par projection mémoire. Les fichiers `bin` et `idx` ne sont pas compressés dans l’APK pour permettre cet accès.
3. [fit_ranker.py](../scripts/fit_ranker.py) utilise les candidats du décodeur Java. Le modèle conditionnel apprend onze poids sur 20 256 exemples de développement où la réponse est présente avec au moins une alternative. Les signaux comprennent les rangs, les scores de transition, la longueur de contexte, la fréquence et la longueur du mot. Un mot plus long ne reçoit pas systématiquement de bonus. Les poids sont dans [NextRanker.java](../android/src/com/zinwa/p26touch/NextRanker.java).
4. Le clavier combine jusqu’à 32 candidats. Il peut consulter une deuxième langue latine lorsque le contexte est ambigu. Les suites personnelles restent prioritaires. Les suggestions attestées du modèle conversationnel gardent leurs places dans le trio avant le remplissage par le modèle complémentaire. Les suites longues du modèle précédent peuvent encore passer en premier. La barre propose une expression uniquement sur sélection explicite.
5. [pack_lexicon.py](../scripts/pack_lexicon.py) mutualise les mots des six dictionnaires latins au-delà des 36 000 premières entrées. Le fichier `tail.idx` contient des empreintes, des masques de langue et de casse et les formes utiles à la restauration d’accents. La lecture des TSV reste disponible si cet index manque.

## Séparation des exemples

La première valeur de l’empreinte SHA-256 de la phrase normalisée est comprise entre 0 et 255. Les valeurs 13 à 255 servent à l’entraînement des tables. Les valeurs 0 à 2 servent au réglage du classement. Pour Tatoeba, les 1 000 premières phrases réservées de chaque langue, ou les 664 disponibles en coréen, restent exclues du réglage. Le premier lot complémentaire de 90 000 exemples utilise les valeurs 3 à 12. Il a servi à constater un recul du classement initial et à choisir la politique de conservation des suggestions.

[blind_context.py](../scripts/blind_context.py) produit ensuite un autre lot de 90 000 phrases, avec le code de classement figé. Il exclut les premiers lots et le développement par empreinte. Il choisit jusqu’à 5 000 phrases supplémentaires de Tatoeba par langue puis complète avec les segments réservés suivants. Deux phrases distinctes peuvent partager une même fin de phrase. Aucun découpage par auteur n’est effectué.

## Reproduction

Utiliser Python 3 avec DuckDB 2.0.1, JDK 21 et le SDK Android du projet. Dans un répertoire externe `DATA`, placer les neuf archives Tatoeba sous leurs codes à trois lettres, par exemple `fra.tsv.bz2`, les fichiers `20231101.<lang>/train-00000-of-*.parquet` sous les noms `fr.parquet`, `en.parquet`, etc. et l’archive OpenAssistant sous le nom `oasst.gz`. Vérifier les empreintes avant la génération. Les archives Tatoeba courantes peuvent différer de celles utilisées ici.

```bash
python3 scripts/train_lm.py "$DATA" --eval-only
python3 scripts/train_context.py "$DATA"
python3 scripts/pack_lexicon.py
python3 scripts/fit_ranker.py "$DATA"
python3 tests/eval371.py "$DATA" "$DATA"
python3 scripts/blind_context.py "$DATA" "$DATA/blind"
python3 tests/eval371.py "$DATA" "$DATA/blind"
```

Les deux scripts de génération des index réécrivent les actifs du dépôt. Le script de réglage imprime les coefficients sans modifier le code Java. La comparaison charge les mêmes dictionnaires et le même code avec et sans les tables complémentaires. Les fichiers de phrases réservées ne sont pas publiés.
