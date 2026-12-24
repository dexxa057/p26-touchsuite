# P26 TouchSuite v3.6.2

## Frappe sur Zinwa P26

L’APK v3.6.2 (code 14) a été installé en mise à jour. Les empreintes SHA-256 de l’APK installé et du service actif correspondent à celles de la distribution. Le [banc sans permissions](device/README.md) a injecté **5 632 paires d’événements d’appui et de relâchement** par le périphérique Android `p26-virtual-kbd`, avec TouchSuite comme clavier système. Les 5 632 appuis ont été vus avant le passage par le clavier. L’éditeur a demandé la désactivation de l’apprentissage personnalisé. L’évaluation vérifie le contenu exact du champ, y compris les espaces et les sauts de ligne. Elle ne mesure ni les contacts physiques, ni la prise en main, ni la compatibilité avec tous les éditeurs tiers.

| Configuration et série | v3.6.1 | v3.6.2 |
|---|---:|---:|
| FR seul, phrases françaises | 60/60 | 60/60 |
| FR seul, Entrée tenue 50 ms | 7/12 | 12/12 |
| FR + EN, 80 phrases initiales et 40 complémentaires | 120/120 | 120/120 |
| FR + EN, exemples supplémentaires | 39/40 | 40/40 |
| FR + EN, édition et champs sensibles fictifs | 23/24 | 24/24 |
| FR + EN, possessifs et contractions | 4/7 | 7/7 |
| FR + EN, Entrée brève | 1/10 | 10/10 |
| FR + EN, Entrée tenue 75 ms | 1/10 | 10/10 |
| FR + EN, actions Envoyer et Rechercher | Non mesuré | 4/4 |

Les **287 essais** de la v3.6.2 incluent des répétitions et des cas de régression connus. Ce total ne représente pas un taux général de réussite. La v3.6.1 provient du relevé antérieur sur le même P26. La ligne des phrases en français seul retient les 60 exemples français du lot bilingue.

- En multiligne, la correction et le saut de ligne sont validés ensemble. Le texte observé est `Tu es là\n`. En champ simple, chaque action testée a reçu le texte corrigé une seule fois. L’application intercepte ces actions localement.
- Après `your right to`, le moteur attend le mot suivant. Il garde `your right to vote`, `your right to privacy` et `your right to choose`. Il corrige `your right to ask` en `you're right to ask`. La règle est heuristique et certaines phrases demeurent ambiguës.

Les temporisations entre frappes sont de 31 ms pour les séries courantes, 80 ms pour Entrée en français et 85 ms pour les contrôles ciblés bilingues. Le français seul a été rétabli à la fin de la session.


## Décodage Swipe sur le P26

Le [banc Android](device/bench/Measure.java) utilise le code DEX et les dictionnaires de chaque APK dans un paquet isolé. Le même tracé QWERTZ de dix points est répété avec le contexte « je ». Chaque série comprend 60 passages de chauffe et 200 mesures, avec trois propositions à chaque passage. La v3.6.1 a été mesurée avant la v3.6.2. Les temps de chargement correspondent à une seule initialisation par configuration.

| Langues | Médiane v3.6.1 | Médiane v3.6.2 | p95 v3.6.2 | p99 v3.6.2 | Chargement v3.6.1 → v3.6.2 |
|---|---:|---:|---:|---:|---:|
| FR | 2,729 ms | 0,161 ms | 0,210 ms | 0,220 ms | 298 → 332 ms |
| FR + EN | 5,522 ms | 0,429 ms | 0,556 ms | 0,640 ms | 464 → 515 ms |
| 6 langues | 15,610 ms | 1,661 ms | 2,113 ms | 2,222 ms | 1 314 → 1 437 ms |
| 9 langues | 26,673 ms | 4,132 ms | 5,002 ms | 5,169 ms | 1 499 → 1 650 ms |

La médiane est inférieure à 0,5 ms en français et en français avec anglais sur ce tracé. Le 95ᵉ percentile dépasse déjà ce seuil en bilingue. Le chargement initial est plus long dans les quatre configurations. Ces temps isolent le calcul du décodeur et excluent le capteur tactile, le transport des événements et l’affichage du résultat.

## Prédiction du mot suivant

Le clavier charge un modèle pour chaque langue latine activée. Les modèles ajoutent 293 392 transitions aux 101 081 transitions de base. Des contextes peuvent se recouper. Le moteur privilégie les suites apprises localement, puis combine les fréquences observées avec les règles et les propositions existantes. L’entraînement s’effectue hors du téléphone. La prédiction reste hors ligne.

[Le générateur](../scripts/train_lm.py) a retenu 2 398 563 phrases des [exports détaillés Tatoeba](https://tatoeba.org/en/downloads). Il normalise et déduplique les phrases, réserve environ 5 % par empreinte avant comptage, puis estime les bigrammes et trigrammes par lissage de Kneser-Ney modifié. Il conserve jusqu’à six suites par contexte et quantifie les probabilités logarithmiques sur huit bits. [Contributeurs et empreintes des sources](../android/assets/TATOEBA.txt) · [CC BY 2.0 FR](https://creativecommons.org/licenses/by/2.0/fr/).

Pour chaque langue, les 1 000 premières phrases réservées fournissent chacune une position tirée de façon déterministe. Le banc compare **le même moteur** sans puis avec le fichier de corpus de la langue, apprentissage désactivé. Il compte le mot attendu au centre de la barre et parmi les trois suggestions, sans distinguer la casse. Les autres modèles gardent leur réglage. Les phrases proviennent de Tatoeba et ne représentent pas les conversations personnelles. Des fragments peuvent apparaître à la fois dans les phrases d’entraînement et d’évaluation.

| Langue | Centre sans | Centre avec | Trois sans | Trois avec |
|---|---:|---:|---:|---:|
| Français | 5,3 % | 13,3 % | 12,8 % | 24,9 % |
| Anglais | 7,6 % | 16,6 % | 15,3 % | 29,0 % |
| Turc | 1,2 % | 9,0 % | 5,7 % | 14,8 % |
| Allemand | 2,8 % | 13,0 % | 8,0 % | 23,9 % |
| Espagnol | 2,5 % | 17,3 % | 9,3 % | 28,0 % |
| Italien | 1,6 % | 14,7 % | 7,6 % | 25,8 % |

## Vérifications sur ordinateur

La suite Java couvre les corrections, l’annulation de groupe, les déplacements du curseur, les champs sensibles et les actions d’éditeur. Les 118 fautes anglaises du banc sont corrigées et les 102 mots témoins restent intacts. Sur les 5 000 variations synthétiques, 4 900 sorties sont exactes. Les 100 écarts concernent 50 corrections turques et 50 textes techniques à préserver. Ces limites existent également dans la v3.6.1.

L’index Swipe présélectionne des gabarits en fonction des touches initiale et finale et de la longueur du tracé. Sur 480 tracés déterministes, dont 374 avec une liste non vide, les listes ordonnées sont identiques à celles du même moteur en recherche exhaustive. La comparaison couvre trois dispositions et les masques 1, 63 et 511. Elle vérifie la présélection, sans mesurer la justesse du mot proposé.

| JVM sur Mac, tracé de 10 points | Médiane v3.6.1 | Médiane v3.6.2 | p95 v3.6.2 | Variation du tas au chargement v3.6.2 |
|---|---:|---:|---:|---:|
| FR | 0,622 ms | 0,038 ms | 0,144 ms | 23,3 Mio |
| 6 langues | 6,383 ms | 0,301 ms | 0,631 ms | 140,6 Mio |
| 9 langues | 10,478 ms | 0,900 ms | 1,469 ms | 168,6 Mio |

Ces mesures isolent le décodage. La colonne v3.6.1 reprend le [relevé antérieur](README.md). Les temps varient selon le système, la chauffe et le tracé.

## Reproduction

Depuis la racine du dépôt avec JDK 21, Android SDK 35 et Python 3, exécuter les contrôles ci-dessous. Le [banc Android](device/README.md) est séparé.

```bash
python3 scripts/verify_v3_audit.py
python3 tests/language.py
python3 tests/swipe.py
```

Pour reconstruire les modèles dans une copie de travail, déposer les six fichiers détaillés dans un dossier externe sous les noms `fra.tsv.bz2`, `eng.tsv.bz2`, `tur.tsv.bz2`, `deu.tsv.bz2`, `spa.tsv.bz2`, `ita.tsv.bz2`. Vérifier leurs empreintes avec le fichier des contributeurs. Les exports publics évoluent. La première commande réécrit les six modèles, les crédits et les fichiers d’évaluation dans leurs emplacements respectifs. La seconde utilise les fichiers d’évaluation externes.

```bash
python3 scripts/train_lm.py "$CORPUS"
python3 tests/predictions.py "$CORPUS"
```
