# P26 TouchSuite — expérience v3.7.5

**Première expérience, avant la [variante hybride](../../tests/validation-v375.md).** La candidate atteint trois objectifs sur neuf. Elle gagne 67 prédictions et en perd 67 sur la série principale. Les trois variantes reculent sur les positions de dialogue réservées. Les conditions d’installation et de publication ne sont donc pas remplies. Aucun changement sur le P26, aucun envoi vers GitHub.

[Tableau des résultats](resultats.csv) · [Critères de la v3.7.4](../../tests/validation-v374.md)

## Prédiction du mot suivant

Chaque score compte les cas où le prochain mot, caractère ou bloc attendu figure dans les trois propositions affichées. Chaque langue est testée seule, sans personnalisation. Le premier choix est resté correct 2 121 fois sur 8 664 dans chaque variante.

| Langue | Essais | v3.7.4 | Modèle partagé | Modèles dédiés | Candidate | Écart | Minimum |
|---|---:|---:|---:|---:|---:|---:|---:|
| Français | 1 000 | 346 | 346 | 352 | 352 | +6 | 380 |
| Anglais | 1 000 | 371 | 373 | 375 | 373 | +2 | 420 |
| Turc | 1 000 | 246 | 247 | 237 | 237 | −9 | 280 |
| Allemand | 1 000 | 353 | 355 | 352 | **355** | +2 | 350 |
| Espagnol | 1 000 | 383 | 385 | 384 | **385** | +2 | 380 |
| Italien | 1 000 | 360 | 360 | 366 | **366** | +6 | 360 |
| Chinois | 1 000 | 466 | 466 | 463 | 466 | 0 | 480 |
| Coréen | 664 | 114 | 112 | 105 | 110 | −4 | 133 |
| Japonais | 1 000 | 669 | 670 | 664 | 664 | −5 | 680 |
| **Total** | **8 664** | **3 308** | **3 314** | **3 298** | **3 308** | **0** | |

Le modèle partagé obtient le meilleur total, avec 37 gains et 31 pertes. Il reste sous six seuils et perd deux réponses en coréen. La candidate exige encore 171 réussites supplémentaires réparties entre six langues. Le surplus d’une langue ne compense pas le déficit d’une autre.

Même en choisissant après coup le meilleur résultat de chaque ligne, la somme atteindrait 3 330, avec un déficit de 149 réponses. Ce calcul décrit uniquement les variantes testées. Il ne constitue pas un score de validation ni une limite théorique de la prédiction.

## Contrôles indépendants du choix du modèle

| Série | Cas | v3.7.4 | Candidate | Gains | Pertes |
|---|---:|---:|---:|---:|---:|
| Deux langues actives | 8 664 | 3 286 | 3 287 | 67 | 66 |
| Neuf langues actives | 8 664 | 3 230 | 3 231 | 66 | 65 |
| Requêtes MASSIVE | 911 | 386 | 390 | 8 | 4 |
| Discussions historiques | 778 | 231 | 228 | 2 | 5 |
| Questions coréennes | 323 | 26 | 29 | 3 | 0 |
| Nouvelles positions OpenAssistant et Aya | 1 503 | 479 | 473 | 4 | 10 |

Les nouvelles positions de dialogue donnent 477 réussites avec le modèle partagé et 474 avec les modèles dédiés. Elles écartent les deux règles de tirage antérieures et les contextes exacts des nouveaux lots d’apprentissage et de sélection. Une autre position d’une phrase peut avoir été évaluée auparavant. Le lot comprend 790 exemples anglais et seulement 10 coréens. Ces écarts ne permettent pas d'estimer précisément la qualité en usage quotidien.

## Construction de l’expérience

- La référence est le [commit publié 71ae937](https://github.com/dexxa057/p26-touchsuite/commit/71ae937ae2077c35b92438f946072072b8bf138a). Les scores historiques par langue ont été reproduits pour les trois séries principales Tatoeba, MASSIVE et discussions.
- [Préparation](prepare.py) sur les instantanés publics vérifiés de Tatoeba, MASSIVE 1.1, OpenAssistant, Aya et Chatbot_data. La séparation repose sur les empreintes des phrases normalisées. Les phrases historiques sont exclues avant le tirage. Le téléphone n’a fourni aucun texte.
- [Extraction Java](Examples375.java) de 112 caractéristiques par proposition, sur les douze formes réellement produites après la génération OB74 et GR74. Le [classement supplémentaire](FinalRanker.java) utilise les contributions PC74, WB74 et SK74, les votes OB74, les scores GR74 et des indices grammaticaux, morphologiques et de particules adaptés aux neuf langues. Ces indices restent des heuristiques. Le premier choix et les complétions après une lettre sont protégés.
- Sur 103 929 positions de préparation, 29 528 avaient une cible classée entre la deuxième et la douzième place. Ces positions permettent d’apprendre à départager les onze choix modifiables. En coréen, seules 135 positions sur 802 remplissent cette condition.
- [Entraînement](fit.py) de dix modèles de 112 arbres. La sélection sur 23 833 autres positions compare les gains, les pertes et six marges de promotion. La candidate retient les modèles dédiés pour FR, TR, IT, KO et JA, et le modèle partagé ailleurs. Seul le coréen retient une marge de 1,5. La politique est figée avant le test de la candidate.
- La sélection faisait passer les trios corrects de 8 603 à 8 715. Ce gain ne se reproduit pas sur la série principale. La vérification de l’export Java reproduit les nombres de gains, pertes et réussites des 27 combinaisons de modèle et langue.

## Effet des composants et contrôles fonctionnels

Les désactivations isolées partent du moteur publié. Sans les contributions PC74, WB74 ou SK74, le trio perd respectivement 36, 27 ou 23 réussites sur 8 664. Sans la génération, il en perd 12. Sans le reclassement récurrent et la génération, il en perd 14. Neutraliser les seuls scores neuronaux de génération en gardant OB74 conserve les 3 308 réussites. Ces effets ne s’additionnent pas.

Désactiver `ngrams_v36.bin` laisse les comptes de prédiction et de correction inchangés sur ces séries, mais change trois listes Swipe sur 9 802 tracés en contexte. Le taux de réussite du trio reste stable. Tous les composants sont conservés dans l’expérience.

- Frappe et Swipe — mêmes sorties pour les 5 200 saisies simulées et les 20 602 tracés comparés. Parmi ces tracés, 10 439 sur 10 800 sans contexte et 8 580 sur 9 802 avec contexte contiennent le mot attendu.
- Comparaison exhaustive — les 10 000 tracés supplémentaires donnent les mêmes listes avec le filtrage rapide et le calcul exhaustif.
- Complétions — résultats inchangés après une et deux lettres sur 4 949 cas latins. Les 30 changements de langue simulés sont détectés dès le premier mot.
- Contrôles Java et C++ et tests fonctionnels de la v3.7.4 réussis. L’APK expérimental Android 3.7.5, code 20, occupe 40 069 965 octets **avant signature**. Le modèle supplémentaire occupe 112 772 octets.
- Les mesures sont réalisées sur ordinateur. Le contrôle préalable relève six objectifs manqués et seize reculs par langue, mode ou série. Plusieurs contrôles portent sur les mêmes phrases. Le protocole sur le P26, y compris les mesures de temps de chargement, de latence et de consommation mémoire, n’a pas été lancé.

## Reproduction locale

Les scripts travaillent dans une copie de la version publiée. Les résultats, le modèle et les lots de test locaux se trouvent dans `audit/v375`. Les fichiers bruts téléchargés et les matrices temporaires d'entraînement ont été retirés. Les [empreintes des entrées](sources.sha256), [versions des bibliothèques](requirements.txt) et empreintes des résultats sont conservées.

Pour rejouer les contrôles avec les artefacts existants, exécuter depuis la racine du dépôt avec Python 3.11, JDK 21 et le SDK Android 35. La dernière commande renvoie 1 lorsque les seuils ne sont pas atteints.

```bash
P=experiments/v375
W=audit/v375
python3.11 "$P/verify.py" "$W"
python3.11 "$P/measure.py" "$W" compare
python3.11 "$P/measure.py" "$W" candidate
```

Pour reconstruire dans un nouveau dossier, préparer les [instantanés publics](../../tests/models-v374.md) dans `$W/data` sous les noms de la [liste vérifiée](sources.sha256). Les neuf archives Tatoeba sont les fichiers détaillés `{code}.tsv.bz2`. La reconstruction de l’APK utilise également le NDK 28 et les outils Android 35.0.0. Les scripts ne signent ni ne déploient le paquet.

```bash
P=experiments/v375
W=audit/v375-reproduction
mkdir -p "$W/logs" "$W/data"
python3.11 -m venv "$W/env"
PY="$W/env/bin/python"
"$PY" -m pip install -r "$P/requirements.txt"
"$PY" "$P/overlay.py" "$W" --export
"$PY" "$P/prepare.py" "$W/data"
"$PY" "$P/examples.py" "$W"
OMP_NUM_THREADS=3 LOKY_MAX_CPU_COUNT=3 "$PY" "$P/fit.py" "$W"
"$PY" "$P/compile.py" "$W"
"$PY" "$P/measure.py" "$W" controls
"$PY" "$P/measure.py" "$W" compare
"$PY" "$P/gestures.py" "$W"
"$PY" "$P/measure.py" "$W" candidate
"$PY" "$P/verify.py" "$W"
"$PY" "$P/results.py" "$W" "$W/resultats.csv"
```
