# Validation de P26 TouchSuite

[Validation v3.7.3](validation-v373.md) · [Modèles v3.7.3](models-v373.md) · [Validation v3.7.2](validation-v372.md) · [Modèles v3.7.2](models-v372.md) · [Validation v3.7.1](validation-v371.md) · [Données et modèles](models-v371.md) · [Validation v3.7.0](validation-v370.md) · [Résultats et protocole de la v3.6.2](validation-v362.md) · [Banc de frappe sur appareil](device/README.md)

## Historique de la v3.6.1

Le banc rejoue des frappes physiques avec le décodeur Java, les méthodes de saisie extraites du service et des doublures Android. Les scénarios utilisent un éditeur vide, un espace final et une comparaison exacte après retrait des espaces de fin. Les tests de qualité utilisent QWERTZ et désactivent l’apprentissage. La suite d’édition vérifie aussi QWERTY et AZERTY.

## Reproduction

Utiliser Python 3, JDK 21, le SDK Android 35 et un compilateur C++ sur Mac. Les variables `JAVA_HOME` et `ANDROID_SDK_ROOT` permettent de choisir les chemins locaux. Exécuter depuis la racine du dépôt.

```sh
python3 scripts/verify_v3_audit.py
python3 tests/language.py
```

L’option `--verbose` de la seconde commande imprime les différences synthétiques. `--holdout-only` limite le rejeu aux deux fichiers de phrases en mode monolingue avec modèle binaire. `--report-only` désactive les seuils de qualité pour les comparaisons historiques. Les deux commandes travaillent dans des dossiers temporaires. Elles n’utilisent ni ADB ni les données de l’utilisateur.

## Résultats de saisie

La référence est le code de la v3.6.0 au commit `fcecb7e`. Pour le comparer, le même banc de frappe a été lancé sur une copie de cette révision avec le fichier Perf.java fourni et la compilation Java séparée des autres vérifications.

| Comparaison exacte | v3.6.0 | v3.6.1 |
|---|---:|---:|
| Phrases correctes préservées, FR | 15/20 | 20/20 |
| Phrases correctes préservées, EN | 12/20 | 20/20 |
| Phrases fautives corrigées, FR | 18/20 | 20/20 |
| Phrases fautives corrigées, EN | 15/20 | 20/20 |
| Total du jeu initial | 60/80 | 80/80 |
| Lot complémentaire, FR | 12/20 | 20/20 |
| Lot complémentaire, EN | 9/20 | 20/20 |

Le [jeu initial](phrases.tsv) donne les mêmes scores avec les deux langues actives. Les [40 phrases supplémentaires](holdout.tsv) ont été rédigées séparément et testées en monolingue. Elles ciblent les mêmes familles grammaticales. Les résultats restent propres à ces exemples.

### Variantes synthétiques

[Le générateur](language.py) combine 100 débuts avec 50 fins chacun. Les phrases servent à tester les décisions répétées dans des contextes variés. Certaines combinaisons sont artificielles. Ces variantes ont servi à régler le moteur et leurs résultats sont corrélés. Le taux de réussite ne mesure donc pas la précision dans des conversations réelles.

| Groupe | v3.6.0 | v3.6.1 |
|---|---:|---:|
| FR à conserver | 500/1 000 | 1 000/1 000 |
| FR à corriger | 950/1 000 | 1 000/1 000 |
| EN à conserver | 350/750 | 750/750 |
| EN à corriger | 500/750 | 750/750 |
| Turc | 405/500 | 450/500 |
| Mélanges, FR/EN/TR activés | 415/500 | 500/500 |
| Noms, abréviations et technique, FR/EN/TR activés | 400/500 | 450/500 |
| **Total** | **3 520/5 000** | **4 900/5 000** |

Les 100 écarts en v3.6.1 correspondent à 50 occurrences de `aksam` conservé pour `akşam` attendu et à 50 occurrences de `Android` pour `android` attendu. La casse compte dans ce test. Les deux formes turques figurent au dictionnaire.

### Modèle binaire et suggestions

Sur le jeu initial, activer les 101 081 transitions du fichier `ngrams_v36.bin` laisse les scores de correction inchangés. Pour les deux versions, le décodeur place le mot suivant dans ses trois propositions dans 67 cas sur 248 avec le binaire et 66 sans, en monolingue. En bilingue, les comptes sont de 64 et 63. Cette mesure utilise le contexte attendu et interroge directement `predictNextWords`. La barre peut réserver une place à une correction différée dans l’application.

## Édition et confidentialité

Les règles comparent la saisie à une alternative avec des poids heuristiques. Certaines décisions tiennent compte de deux mots précédents et de deux mots suivants. Les cas jugés suffisamment clairs peuvent encore être corrigés immédiatement. Les tests [Editing.java](Editing.java) couvrent notamment la sélection, la modification externe du texte, la ponctuation, la validation depuis la barre, l’annulation du groupe, la reprise après redémarrage et la purge.

Quand l’apprentissage est autorisé, une annulation réduit la correction dans le même contexte à une suggestion. Un refus répété peut masquer la suggestion. Accepter explicitement la proposition et poursuivre la frappe rétablit le comportement initial. Le fichier privé `refusals.tsv` conserve au plus 256 empreintes SHA-256 du contexte et des deux lectures, avec leurs compteurs. Ces empreintes ne sont pas chiffrées. La purge depuis « Mes Mots » efface également ces données. Le mode privé ignore ces pénalités.

## Mesures sur Mac

Une exécution de [Perf.java](Perf.java) sous JDK 21, avec 60 passages de chauffe et 200 mesures, donne les valeurs ci-dessous. Chaque cellule de temps présente p50, p95 et p99 en millisecondes. La mémoire indique la variation du tas Java après chargement et collecte des objets inutilisés.

| Langues | Tas en Mio | Préfixe s | Swipe de 10 points | Espace après « tu aurais du venir » |
|---|---:|---:|---:|---:|
| FR | 22,1 | 0,152 / 0,266 / 0,562 | 0,622 / 1,075 / 1,431 | 0,009 / 0,033 / 0,135 |
| 6 langues latines | 133,7 | 1,167 / 4,799 / 8,225 | 6,383 / 7,150 / 7,456 | 0,017 / 0,034 / 0,085 |
| 9 langues | 161,4 | 0,996 / 1,934 / 2,620 | 10,478 / 11,374 / 12,301 | 0,019 / 0,051 / 0,207 |

La dernière colonne isole le traitement du dernier espace sur un éditeur simulé, sans barre de suggestions ni apprentissage. La mesure ne comprend ni les échanges entre processus Android ni le rendu. Le Swipe multilingue et les suggestions restent des pistes pour la v3.6.2. La validation sur le matériel du P26 reste à faire.
