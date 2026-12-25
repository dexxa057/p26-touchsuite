# P26 TouchSuite v3.7.3 · Modèles, licences et reproduction

L’APK contient les index des neuf langues. La prédiction, la correction, l’apprentissage et le Swipe fonctionnent hors ligne. Les téléchargements du tableau de bord concernent les mises à jour de l’application. Les modèles distribués ont été préparés à partir de corpus publics. Aucune frappe du téléphone n’a servi à cet entraînement.

## Sources

Les [modèles de la v3.7.2](models-v372.md) fournissent les dictionnaires, les arbres et les tables de contexte. Les sources communes sont [Tatoeba](../android/assets/TATOEBA.txt), les extraits de Wikipédia, OpenAssistant OASST1 et les requêtes [MASSIVE 1.1](https://huggingface.co/datasets/AmazonScience/massive). Les [mentions du paquet](../android/assets/CONTEXT.txt) précisent les transformations et les licences. Les tables dérivées de Wikipédia conservent la licence CC BY-SA 3.0. Les requêtes MASSIVE, qui adaptent également SLURP, sont sous CC BY 4.0. Les [crédits Tatoeba supplémentaires](TATOEBA-v373.txt) complètent ceux de l’APK pour les phrases anglaises au-delà du premier lot de 1 200 000. Tatoeba est sous CC BY 2.0 FR.

Les nouveaux échanges proviennent des contributeurs d’[OpenAssistant OASST2](https://huggingface.co/datasets/OpenAssistant/oasst2), sous [licence Apache 2.0](../android/assets/OASST-LICENSE.txt). Utiliser [2023-11-05_oasst2_ready.messages.jsonl.gz](https://huggingface.co/datasets/OpenAssistant/oasst2/blob/main/2023-11-05_oasst2_ready.messages.jsonl.gz) sous le nom `oasst2.gz`. Le fichier utilisé contient 54 301 900 octets et son SHA-256 est `a9f240c4c77aa1378364f70d37e753c07ba284e247b019d700e1947a0e5da751`.

## Préparation des dialogues et séparation

[dialogue.py](../scripts/dialogue.py) exclut les identifiants déjà présents dans OASST1 et les messages signalés comme supprimés, synthétiques ou refusés. Pour ces nouveaux échanges, le premier octet du SHA-256 de l’identifiant de conversation réserve les valeurs 0 à 31 à l’évaluation. Les segments trop longs et ceux qui contiennent notamment `@`, `http` ou un accent grave sont exclus. Les tables déjà publiées restent inchangées. Un autre message d’une même discussion peut donc exister dans OASST1.

Les textes sont normalisés en NFC et en minuscules avec une apostrophe commune. L’unité est le mot en alphabet latin, le caractère en chinois et japonais et le bloc séparé par des espaces en coréen. Chaque langue déduplique ses séquences de 3 à 22 unités par les 12 premiers octets de leur empreinte. Les phrases de Tatoeba déjà rencontrées ont priorité. Les tables apprennent les empreintes commençant par 13 à 255, avec un plafond de 1 250 000 séquences par source et langue. Seule la partition d’entraînement de MASSIVE alimente ces tables.

Les exemples de réglage des réseaux et des arbres utilisent les valeurs 0 à 2, en excluant les premiers exemples historiques. Le test complémentaire de dialogues retient les conversations réservées dont les segments commencent par un octet de 3 à 12. Il comporte 778 exemples, dont 586 en anglais. Le turc, le coréen et l’italien n’ont aucun nouvel exemple OASST2 après ces filtres. Les phrases Tatoeba, les requêtes MASSIVE et des règles locales restent disponibles dans ces langues.

| Langue | Phrases Tatoeba | Segments OASST2 | Requêtes MASSIVE | Transitions DG73 | Contextes retenus pour le réseau |
|---|---:|---:|---:|---:|---:|
| FR | 662 091 | 3 653 | 10 129 | 14 645 | 6 131 |
| EN | 1 250 000 | 93 086 | 10 048 | 14 862 | 7 458 |
| TR | 664 617 | 0 | 9 706 | 15 130 | 4 087 |
| DE | 726 842 | 10 845 | 9 980 | 14 666 | 5 450 |
| ES | 398 563 | 17 531 | 10 035 | 14 420 | 4 368 |
| IT | 854 122 | 0 | 9 745 | 15 061 | 6 469 |
| ZH | 80 878 | 7 188 | 9 949 | 16 047 | 3 149 |
| KO | 11 953 | 0 | 9 620 | 7 853 | 616 |
| JA | 121 299 | 448 | 8 842 | 18 178 | 1 609 |

## Prédiction et stockage

- **Dialogues.** Les neuf fichiers `dialog_*.idx` occupent 1 110 176 octets. Ils contiennent 130 862 transitions. Selon la langue, les clés représentent le dernier mot, une paire, un historique de trois unités, une terminaison ou un début de phrase. La taille des listes varie avec la fréquence, jusqu’à douze suites pour un mot. Des listes de terminaisons permettent notamment de rapprocher des formes turques et coréennes. En chinois et japonais, le classement utilise les caractères et les propositions lexicales gardent la segmentation de la v3.7.2.
- **Classement.** [fit_dialogue.py](../scripts/fit_dialogue.py) extrait les candidats du décodeur Java. Il conserve les contextes avec une réponse et au moins un concurrent. Chaque réseau a 31 entrées, 16 unités cachées ReLU et une sortie. Les 36 arbres de la langue fournissent aussi un signal au réseau. Les poids sont quantifiés en entiers signés de huit bits avec une échelle par couche. Les neuf fichiers `net_*.idx` occupent 5 013 octets. [Dialogue.java](../android/src/com/zinwa/p26touch/Dialogue.java) les lit sans dépendance de calcul externe.
- **Réglage.** Une permutation de graine 373 réserve un quart des groupes à la sélection du mélange et de la marge appliquée aux trois candidats initiaux. Les autres groupes servent à l’apprentissage. Un groupe Tatoeba pèse trois fois un groupe encyclopédique. Le critère additionne les réussites en tête et trois fois celles dans le trio avec les poids déjà quantifiés. Le modèle donne un poids direct de 0,75 au réseau en espagnol et en chinois, et de 1 dans les autres langues. Les arbres restent le repli si le réseau manque. Les marges sont 0,6 en coréen, 0,12 en japonais et zéro ailleurs.
- **Dictionnaires.** Les tables `words_*.idx` au format WD73 conservent la forme en minuscules quand elle diffère du mot affiché. [CompactWords.java](../android/src/com/zinwa/p26touch/CompactWords.java) et [swipe_filter.cpp](../daemon/swipe_filter.cpp) construisent les index numériques à partir des fichiers projetés en mémoire. Les objets des mots sont créés à la demande. Le chemin Java reste disponible.
- **Trajectoires.** À partir de 100 000 lignes sources, un fichier privé `swipe-373.bin` peut contenir les trajectoires publiques et leurs métadonnées. Le cache utilise la disposition, les géométries, l’ordre et les données de l’index. Un contrôle de longueur, deux sommes CRC et une comparaison des métadonnées précèdent la réutilisation. La sauvegarde remplace le fichier de façon atomique. Le cache ne contient aucun mot personnel. Les neuf langues demandent 18 143 944 octets de cache sur le P26 testé.

## Reproduction

La compilation ordinaire utilise les index versionnés et ne nécessite aucun téléchargement de corpus. Pour régénérer les données, utiliser une copie de travail dédiée, JDK 21, SDK Android 35, Python 3.11, DuckDB 2.0.1, NumPy 2.4.6 et scikit-learn 1.9.1. Préparer `DATA` selon les fiches [v3.7.1](models-v371.md) et [v3.7.2](models-v372.md), y ajouter `oasst2.gz` et décompresser MASSIVE dans ce dossier.

```bash
python3 scripts/pack_words.py
python3 scripts/pack_context.py "$DATA"
python3 scripts/rank_data.py "$DATA"
python3 scripts/dialogue.py "$DATA"
python3 scripts/fit_dialogue.py "$DATA"
python3 scripts/blind_context.py "$DATA" "$DATA/first"
python3 scripts/blind_context.py "$DATA" "$DATA/second" --next
python3 scripts/blind_context.py "$DATA" "$DATA/third" --third
python3 tests/eval373.py "$DATA"
python3 tests/eval373.py "$DATA" --trees
python3 tests/language_matrix.py "$DATA"
python3 tests/profile373.py "$DATA"
for block in first second third; do
    python3 tests/eval372.py "$DATA" "$DATA/$block"
done
```

Conserver les arbres de la v3.7.2 pour ce protocole. Pour comparer à cette version, extraire le tag `v3.7.2`, passer ce dossier en second argument à `eval373.py` et à `language_matrix.py`, puis exécuter `tests/eval372.py` depuis l’ancienne copie avec les mêmes données. Le contrôle `--trees` désactive le réseau dans un dossier temporaire en conservant les nouveaux candidats. Le mode `--third` de [blind_context.py](../scripts/blind_context.py) exclut les deux séries supplémentaires précédentes et conserve les valeurs 3 à 12. Des fins de phrase fréquentes peuvent se répéter. La séparation ne porte pas sur les auteurs.

Les séries historiques ont servi pendant le développement. Le dernier lot de 90 000 positions a été évalué après fixation du paquet. Le [rapport de validation](validation-v373.md) sépare les résultats sans apprentissage et les tests de mémorisation volontaire.
