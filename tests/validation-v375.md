# P26 TouchSuite 3.7.5 hybride

**Décision • Installation locale sur le P26, publication GitHub suspendue.** Les quatre langues modifiées progressent sur les cinq grandes séries réunies. Chacune perd au moins une réponse correcte sur une série prise séparément. La condition retenue pour publier exige que le nombre de premiers choix corrects et le nombre de trios corrects restent au moins égaux à ceux de la v3.7.4 pour chaque langue, chaque série et chaque mode testé.

[Résultats détaillés par langue](validation-v375.csv) · [Référence 3.7.4](validation-v374.md) · [Expérience préalable](../experiments/v375/README.md)

## Choix des modèles

Le turc, l’allemand et l’espagnol utilisent les mêmes arbres de décision. L’italien utilise ses propres arbres. La marge de reclassement vaut zéro. Le français, l’anglais, le chinois, le coréen et le japonais gardent le classement de la v3.7.4. Les deux ensembles de poids sont ceux de l’expérience précédente. Leurs empreintes sont vérifiées par [le script de préparation](../scripts/pack_hybrid375.py). Aucun réglage n’a été appris sur les réponses de cette validation.

La [seconde passe](../android/src/com/zinwa/p26touch/FinalRanker.java) intervient après la génération des douze propositions. Elle laisse en place le premier choix et préserve l’ordre en cas d’égalité. Elle est inactive pour la complétion d’un mot commencé. Sur le banc historique, la réponse attendue figure dans les douze candidats **4 525 fois sur 8 664** dans les deux versions. Les gains portent donc sur le choix des propositions visibles.

## Mot suivant

Une réussite correspond au mot ou à l’unité attendue parmi les trois suggestions visibles. Le premier choix est la proposition centrale. Les mesures suivantes activent une langue à la fois, sans apprentissage personnel. Les chiffres indiquent les réponses correctes de la v3.7.4 puis celles de la v3.7.5.

| Langue | Banc historique | Nouvelles positions | Nombre de nouvelles positions | Cinq séries de 10 000 par langue |
|---|---:|---:|---:|---:|
| Français | 346 → 346 | 991 → 991 | 2 444 | 13 407 → 13 407 |
| Anglais | 371 → 371 | 789 → 789 | 2 379 | 14 481 → 14 481 |
| Turc | 246 → 247 | 677 → 676 | 2 166 | 8 961 → 9 061 |
| Allemand | 353 → 355 | 689 → 690 | 2 356 | 10 249 → 10 337 |
| Espagnol | 383 → 385 | 971 → 983 | 2 383 | 13 944 → 13 987 |
| Italien | 360 → 366 | 829 → 839 | 2 226 | 12 492 → 12 580 |
| Chinois | 466 → 466 | 1 503 → 1 503 | 2 589 | 15 849 → 15 849 |
| Coréen | 114 → 114 | 659 → 659 | 1 988 | 5 385 → 5 385 |
| Japonais | 669 → 669 | 1 857 → 1 857 | 2 608 | 19 921 → 19 921 |
| **Total** | **3 308 → 3 319** | **8 965 → 8 987** | **21 139** | **114 689 → 115 008** |

Le banc historique compte 1 000 cas par langue, sauf le coréen qui en compte 664. Le trio passe de 38,18 % à 38,31 %. L’allemand, l’espagnol et l’italien atteignent les objectifs historiques, comme en v3.7.4. Le premier choix reste correct 2 121 fois sur 8 664.

Sur les 21 139 nouvelles positions, 58 réponses entrent dans le trio et 36 en sortent. Le taux passe de 42,41 % à 42,51 %. Le premier choix reste correct 6 195 fois. En mode bilingue, le trio passe de 8 874 à 8 895 et avec les neuf langues de 8 820 à 8 840. Les langues sont associées à l’anglais, et l’anglais au français.

## Reculs observés

| Langue | Série | v3.7.4 | Hybride | Écart |
|---|---|---:|---:|---:|
| Turc | Nouvelles positions, langue seule | 677 / 2 166 | 676 / 2 166 | −1 |
| Turc | Mêmes positions, deux langues | 666 / 2 166 | 665 / 2 166 | −1 |
| Turc | Mêmes positions, neuf langues | 663 / 2 166 | 662 / 2 166 | −1 |
| Allemand | Aya | 28 / 118 | 27 / 118 | −1 |
| Allemand | Autres positions Aya | 20 / 102 | 19 / 102 | −1 |
| Espagnol | Série initiale, held | 2 654 / 10 000 | 2 652 / 10 000 | −2 |
| Espagnol | Première série complémentaire | 3 038 / 10 000 | 3 032 / 10 000 | −6 |
| Espagnol | Deuxième série complémentaire | 2 993 / 10 000 | 2 988 / 10 000 | −5 |
| Espagnol | Requêtes MASSIVE antérieures | 1 098 / 2 553 | 1 095 / 2 553 | −3 |
| Italien | Troisième série complémentaire | 2 676 / 10 000 | 2 670 / 10 000 | −6 |

Le résultat turc correspond à neuf gains et dix pertes dans chacun des trois modes. Les trois mesures portent sur les mêmes exemples. Ces écarts suffisent à bloquer une publication exigeant zéro recul mesuré. Les petits écarts et les échantillons de quelques dizaines ou centaines de cas ne permettent pas de conclure à une baisse générale en usage quotidien.

## Portée de la validation

- Le [nouveau tirage](hybrid375.py) utilise la partition de test de MASSIVE 1.1. Il choisit une autre position dans chaque énoncé admissible et exclut les contextes déjà retenus pour l’ajustement, le développement et les évaluations listées dans le script. La comparaison porte sur les cinq dernières unités disponibles. Certaines phrases avaient déjà servi à une autre position. Ce corpus est spécialisé dans les requêtes à un assistant.
- Un contrôle séparé porte sur 108 messages rédigés pour cette validation, avec trois contextes japonais écartés car déjà présents. Le trio passe de 63 à 64 sur 105 en langue seule et en bilingue, de 62 à 63 avec neuf langues. Le seul gain est en turc. Cet échantillon est illustratif.
- Les cinq grandes séries combinent les réserves de Wikipédia, OpenAssistant et Tatoeba du [protocole historique](models-v374.md). Les quatre séries complémentaires reproduisent les anciens scores de référence dans chaque langue. Le fichier CSV conserve aussi les séries de dialogues, de phrases longues et de requêtes. Certaines séries partagent des phrases ou des positions. Les additionner donnerait un total trompeur.
- Les contrôles de routage, d’ordre des ex æquo, de saisie partielle et de permutation des douze candidats ont réussi. Les tests de frappe simulée ont validé 30 000 cas sur trois dispositions et 3 000 cas de saisie mixte. Les nombres de phrases modifiées sur 6 000 phrases naturelles sont identiques aux mesures de la v3.7.4. Ces modifications ne sont pas toutes des erreurs annotées.
- Les 10 000 comparaisons du Swipe avec le calcul exhaustif sur ordinateur ont réussi. Les 54 000 traces synthétiques après frappe couvrent cinq délais. Les contrôles PyTorch et Java ont vérifié 864 scores de séquence et 110 592 scores de sortie avec une erreur maximale inférieure à 0,000004.

## Essais sur le Zinwa P26

L’APK signé 3.7.5, code 20, pèse **39 972 490 octets**. Son empreinte SHA-256 est `44a6797c2e1ce568342205fdc3868180c7e1a589fff626e68319be5fccd4e2f9`. Il conserve le service tactile de la v3.7.4. Les deux index de classement sont intégrés dans l’APK. La compression du fichier `outputs.idx` limite la hausse à 4 256 octets.

Les **1 500 scénarios de frappe** ont reproduit exactement le texte attendu sur le clavier installé, espaces et retours à la ligne compris. Ils totalisent 33 490 événements de frappe injectés dans un éditeur de test sans apprentissage personnel. Ils couvrent 72 scénarios en français, 216 en français et anglais, 300 dans chacune des quatre langues modifiées et quatre dans chacune des trois langues asiatiques. Les essais asiatiques de frappe couvrent donc moins de cas. Les 29 vérifications du mécanisme de mise à jour ont réussi dans un paquet de test isolé.

### Prédiction

Le banc Android utilise les fichiers DEX, les bibliothèques natives et les index de chacune des deux versions dans une application de test distincte. Les 108 combinaisons de version, langue, mode et série de prédiction reproduisent exactement les scores de l’ordinateur. Les 45 tables du modèle ont les mêmes empreintes après chargement sur Android. L’écart numérique maximal entre les calculs natifs et Java reste inférieur à 0,000005 sur 6 912 scores de séquence et 884 736 scores de sortie.

Le tableau donne le temps de calcul au 95ᵉ centile, en millisecondes. La colonne « maximum » retient la plus grande des six mesures par langue, sur le banc historique et les nouvelles positions dans les trois modes. Elle ne représente pas le maximum des latences individuelles.

| Langue | Banc historique, langue seule | Nouvelles positions, langue seule | Maximum des six mesures |
|---|---:|---:|---:|
| Français | 0,322 → 0,301 | 0,317 → 0,301 | 0,402 → 0,390 |
| Anglais | 0,319 → 0,306 | 0,304 → 0,295 | 0,403 → 0,390 |
| Turc | 0,365 → 0,479 | 0,353 → 0,464 | 0,427 → 0,556 |
| Allemand | 0,337 → 0,477 | 0,332 → 0,472 | 0,416 → 0,559 |
| Espagnol | 0,323 → 0,473 | 0,313 → 0,452 | 0,400 → 0,544 |
| Italien | 0,321 → 0,471 | 0,300 → 0,452 | 0,412 → 0,539 |
| Chinois | 0,299 → 0,315 | 0,283 → 0,286 | 0,317 → 0,315 |
| Coréen | 0,282 → 0,288 | 0,276 → 0,282 | 0,297 → 0,306 |
| Japonais | 0,310 → 0,311 | 0,284 → 0,297 | 0,317 → 0,328 |

Les deux versions restent sous 0,5 ms dans chaque mesure en langue seule. En mode bilingue ou avec toutes les langues actives, l’hybride dépasse ce seuil dans 14 des 36 mesures, contre zéro pour la v3.7.4. Ces mesures concernent le calcul du prochain mot. Le délai entre le geste physique et l’affichage dépend aussi de la reconnaissance du geste, du rendu et de l’application qui reçoit le texte.

[Les 108 mesures de prédiction sur le P26](validation-v375-p26.csv) donnent le nombre de réussites et les temps de calcul pour chaque série.

### Swipe et chargement

Les deux versions reconnaissent les mêmes nombres de mots sur 10 800 gestes synthétiques. Le premier choix est correct 9 505 fois et le trio 10 439 fois. En conservant la chronologie des gestes, les comptes passent respectivement à 9 478 et 10 432. Les 30 000 comparaisons entre le calcul natif et la référence Java ont donné des listes identiques. Les trois dispositions ont chacune retrouvé les 268 076 entrées attendues.

Sur les six passages par version en français, le bon mot figure 1 196 fois sur 1 200 dans le trio à chaque passage. La médiane des six 95ᵉ centiles passe de 0,188 à 0,184 ms pour le décodage. Sur le geste fixe avec neuf langues activées, la médiane des six temps médians passe de 0,315 à 0,318 ms. Ces petits écarts de temps peuvent varier entre passages. La mesure ne couvre pas les gestes d’un utilisateur au pouce.

Le rejeu sur appareil des 54 000 traces après une frappe donne 10 327 trios corrects sur 10 800 après 500 ms, puis 10 312 sur 10 800 pour chacun des quatre autres délais de 300, 200, 100 et 50 ms.

| Chargement des neuf langues | Nombre de mesures | Médiane | 95ᵉ centile | Maximum |
|---|---:|---:|---:|---:|
| Sans cache du moteur | 30 | 337,5 ms | 350 ms | 354 ms |
| Avec cache du moteur | 30 | 278,5 ms | 295 ms | 308 ms |

Le banc mesure la disponibilité du moteur complet, dictionnaires et Swipe inclus. Le premier résultat peut apparaître avant. Les essais de cache endommagé, de reconstruction après changement de disposition ou de langue et de rendu des suggestions ont réussi. Le tas Java mesuré avec neuf langues atteint 85 Mio.

### Décision finale et vérifications

Le [contrôle de publication](gate375.py) a relevé dix baisses de score par série, langue et mode. Les mesures de prédiction sur ordinateur ont été reproduites une deuxième fois avec des résultats identiques. Les [cas de conversation](dialogue375.tsv), le [test de routage](release375.py) et le [protocole de comparaison des deux versions sur appareil](device/bench/measure375.py) sont conservés avec le code.

La v3.7.5 hybride a servi de référence locale pour tester le profil optionnel de la [v3.7.6](validation-v376.md). Le contrôle final a retrouvé l’empreinte de l’APK signé, le service de saisie actif, le service tactile inchangé, le français seul et la disposition QWERTZ. Les trois paquets temporaires ont été désinstallés et les paramètres de veille rétablis. Aucun envoi de code, de tag ou de version sur GitHub.
