# Modèles embarqués de P26 TouchSuite v3.7.2

Le dépôt contient les index prêts à compiler. Le clavier calcule les prédictions sur le téléphone. Les scripts de préparation n’utilisent aucune frappe du P26.

## Sources et licences

Les [sources de la v3.7.1](models-v371.md) restent utilisées. Les phrases courtes viennent de [Tatoeba](../android/assets/TATOEBA.txt). Le premier fragment Parquet de chaque langue de Wikipédia et les échanges OpenAssistant OASST1 fournissent des contextes complémentaires. L’élagage réduit la place des transitions isolées à faible score. La couverture encyclopédique est conservée, notamment pour le coréen où les échanges ouverts disponibles sont rares.

Les requêtes courtes viennent de [MASSIVE 1.1](https://huggingface.co/datasets/AmazonScience/massive), [FitzGerald et coll., 2022](https://arxiv.org/abs/2204.08582). MASSIVE adapte également [SLURP, Bastianelli et coll., 2020](https://aclanthology.org/2020.emnlp-main.588/). Les deux sources sont sous [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Les données subissent une normalisation, une segmentation, une déduplication et une agrégation. Les échanges avec un assistant ne représentent qu’une partie des messages de la vie quotidienne.

Les mentions [CONTEXT.txt](../android/assets/CONTEXT.txt), [TATOEBA.txt](../android/assets/TATOEBA.txt) et la [licence OpenAssistant](../android/assets/OASST-LICENSE.txt) accompagnent l’APK. Les tables dérivées de Wikipédia conservent la [licence CC BY-SA 3.0](https://creativecommons.org/licenses/by-sa/3.0/). La licence MIT couvre le code.

## Structure et chargement

- [pack_words.py](../scripts/pack_words.py) conserve l’ordre et la fréquence du dictionnaire de chaque langue. Les fichiers `words_*.idx` contiennent les formes principales, la casse et les lectures nécessaires. Un index secondaire commun `lexicon.idx` regroupe les autres formes latines. Son répertoire utilise les 16 bits de poids fort de l’empreinte et conserve les 48 autres bits dans les lignes. Les collisions sur l’empreinte complète restent théoriquement possibles.
- [pack_context.py](../scripts/pack_context.py) reconstruit les neuf tables de phrases courtes avec [train_lm.py](../scripts/train_lm.py) et vérifie leur identité binaire avec les tables sources. Un répertoire sur 12 bits et les 52 bits restants décrivent chaque contexte. Les transitions du modèle conversationnel et celles du modèle complémentaire partagent un vocabulaire UTF-8. Les deux sources gardent des scores séparés. Les transitions de base utilisent le lissage Kneser-Ney modifié et les autres des scores logarithmiques quantifiés. Chaque arête associe deux octets d’identifiant à un octet de score.
- Les anciens dictionnaires TSV et les tables `tail.idx`, `lm_*.bin` et `next_*.idx` restent dans le dépôt pour la reproduction. [build.sh](../scripts/build.sh) les exclut de l’APK. La petite amorce multilingue et les règles historiques restent disponibles. Les index sont stockés sans compression pour la projection mémoire.
- Le décodeur publie d’abord les tables de prédiction. Jusqu’à trois tâches lisent les dictionnaires, ensuite fusionnés dans un ordre déterministe. Une trajectoire par mot compatible Swipe est calculée en mémoire pour la disposition courante. Le filtre ARM64 emploie des coordonnées Q14. Java recalcule les distances des candidats retenus en pleine précision. Un index Java prend le relais si le filtre natif est indisponible.

## Classement et langues

[rank_data.py](../scripts/rank_data.py) prépare 108 113 contextes de développement. [fit_trees.py](../scripts/fit_trees.py) instrumente une copie temporaire du décodeur pour extraire jusqu’à 32 candidats et leurs 21 signaux. Seuls les choix comportant la réponse et au moins un concurrent servent au réglage. Une phrase courte de Tatoeba reçoit un poids de cinq, les autres un poids de un. Trois quarts des groupes servent à ajuster 36 arbres de profondeur maximale trois par langue. Le quart restant sert à choisir la marge de maintien des suggestions déjà bien classées. La graine est 372. Le critère additionne les réussites en première position et trois fois celles dans le trio.

[NextRanker.java](../android/src/com/zinwa/p26touch/NextRanker.java) lit les arbres dans `rank_*.idx`. Les listes courtes, les transitions apprises et les propositions contextuelles sont combinées au moment de la saisie. En japonais, les contextes avec kana conservent le trio conversationnel lorsqu’il est complet. En présence de kanji seuls, le classeur peut remplacer les deux choix secondaires. Une amorce linguistique ou une suite longue attestée peut encore être prioritaire. Les répétitions personnelles restent prioritaires sur ces suites longues.

En chinois et en japonais, le clavier segmente jusqu’à 14 caractères contigus par correspondance lexicale la plus longue, limitée à sept caractères par unité. Si l’option des groupes de mots est active, une suite lexicale peut occuper la troisième colonne. Un appui long retrouve le choix déplacé. En turc et en coréen, le modèle consulte aussi des terminaisons fréquentes. Les règles de particules et de suffixes restent ciblées.

La sélection entre langues latines tient compte d’au plus huit mots dans les 72 caractères lus avant le curseur. Les deux plus récents pèsent le plus. En mode apprentissage, le fichier privé conserve au maximum 5 000 transitions sur des contextes d’un à trois mots. Deux occurrences des deux transitions consécutives sont nécessaires pour proposer une suite personnelle de deux mots. Les compteurs sont divisés par deux tous les 1 024 enregistrements et les zéros sont retirés. Supprimer un mot purge aussi les contextes qui le contiennent. L’effacement global supprime le fichier et son compteur. Les champs privés et sensibles n’ajoutent aucun exemple.

## Séparation des jeux

La séparation utilise le premier octet du SHA-256 de la phrase normalisée, en minuscules NFC avec apostrophes harmonisées et unités jointes par des espaces. Les tables de corpus ignorent les octets 0 à 12. Les arbres utilisent uniquement les octets 0 à 2, après exclusion des premiers exemples historiques de chaque langue. Les premières séries Tatoeba et les anciens lots ont été consultés pendant le développement. Le contrôle final supplémentaire a été extrait après fixation de l’APK.

[blind_context.py](../scripts/blind_context.py) avec `--next` écarte les 22 000 premiers contextes complémentaires admissibles par langue, les premières phrases Tatoeba historiques et les 5 000 suivantes admissibles pour la comparaison précédente. Il sélectionne au maximum 5 000 nouvelles phrases Tatoeba par langue puis complète avec la suite des fragments réservés. Pour ces séries, seuls les octets 3 à 12 sont retenus. Les [résultats](validation-v372.md) distinguent les jeux et le type de texte. Les unités fréquentes ou les contextes courts peuvent naturellement se répéter entre phrases.

## Reproduction

Utiliser JDK 21, le SDK Android 35 et Python 3.11. Les versions utilisées sont NumPy 2.4.6, DuckDB 2.0.1 et scikit-learn 1.9.1. Les scripts de génération réécrivent les index dans le dépôt. Travailler dans une copie de la révision concernée. Préparer les neuf archives Tatoeba, les fichiers Parquet et `oasst.gz` comme dans les [instructions de la v3.7.1](models-v371.md). Dans un dossier de données dédié, ajouter [l’archive MASSIVE 1.1](https://amazon-massive-nlu-dataset.s3.amazonaws.com/amazon-massive-dataset-1.1.tar.gz) sous le nom `massive.tar.gz`. Son SHA-256 est `4cba5faa11c71437928e17cb1b9b3d8b8e727e7ea363a3a9a8045e19c0491577`.

Depuis la racine du dépôt, définir `DATA` avec le chemin absolu du dossier de données.

```bash
tar -xzf "$DATA/massive.tar.gz" -C "$DATA"
python3 scripts/pack_words.py
python3 scripts/pack_context.py "$DATA"
python3 scripts/rank_data.py "$DATA"
python3 scripts/fit_trees.py "$DATA"
python3 scripts/blind_context.py "$DATA" "$DATA/previous"
python3 scripts/blind_context.py "$DATA" "$DATA/next" --next
python3 tests/eval372.py "$DATA" "$DATA/previous"
python3 tests/eval372.py "$DATA" "$DATA/next"
```

Pour la comparaison, extraire le tag v3.7.1 dans un dossier vierge et y copier uniquement `tests/Predictions.java` et `tests/eval372.py` de la v3.7.2. Exécuter les deux dernières commandes depuis cette copie avec les mêmes jeux. Les évaluations s’appuient ainsi sur l’implémentation et les données de chaque édition.
