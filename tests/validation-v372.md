# P26 TouchSuite v3.7.2 · Résultats de validation

La comparaison porte sur la [v3.7.1](validation-v371.md) et la v3.7.2, code Android 17. Les flèches vont de la v3.7.1 vers la v3.7.2. L’APK installé a pour SHA-256 `b47f4dd9338e3f607f2f395e1b4c00fee8804525c4e878d9129a4ada32d28133`. Le certificat de signature est identique à celui de la v3.7.1.

## Ce qui change

| Chantier | Réalisation | Vérification principale |
|---|---|---|
| Dictionnaires binaires | Fusion des tables et retrait des copies inutiles de l’APK | 54 070 526 → 37 645 623 octets |
| Chargement et mémoire | Prédiction anticipée, lecture parallèle et trajectoires compactes | Première liste en 41 ms à neuf langues |
| Classement | 36 arbres et une marge par langue | 21 816 octets pour les neuf classeurs |
| Contexte conversationnel | Ajout de 89 929 requêtes MASSIVE retenues à l’entraînement et de transitions OpenAssistant | 193 → 230 réponses dans le trio sur 911 requêtes réservées |
| Morphologie | Règles ciblées pour les six langues latines, terminaisons turques et coréennes | Cas positifs et contre-exemples, suivi des retouches |
| Langues asiatiques | Segmentation chinoise et japonaise, espaces et particules coréennes | Tests du texte inséré et des unités proposées |
| Adaptation | Historique de langue, transitions personnelles sur trois mots, oubli et purge | Tests de persistance, refus, confidentialité et effacement |
| Swipe et barre de suggestions | Pause sur les lettres doubles, filtre ARM64 et choix maintenu pendant le toucher | 30 000 comparaisons Java et ARM64, 10 800 tracés de mots |

Le bouton **Mises à jour** donne accès aux versions stables publiques. Les [sources, licences et règles de séparation](models-v372.md) détaillent le contenu des index.

## Prédiction du mot suivant

Chaque essai porte sur une position choisie par empreinte dans une phrase réservée. Une seule langue est active à la fois, sans apprentissage ni suggestion de groupes de mots. La colonne centrale compte comme premier choix. On mesure le prochain caractère en chinois et japonais et la prochaine unité espacée en coréen. Les taux entre langues ne sont donc pas directement comparables.

### Nouveau lot après fixation du modèle

Les 90 000 essais contiennent 30 000 phrases de Tatoeba et 60 000 fragments encyclopédiques. Les six langues latines comportent chacune 5 000 phrases de chaque source. Pour les trois langues asiatiques, les exemples réservés de Tatoeba avaient déjà été utilisés dans les séries précédentes. Le nouveau lot y mesure exclusivement le texte encyclopédique.

| Langue | Essais | Premier choix | Parmi les trois | Taux du trio |
|---|---:|---:|---:|---:|
| FR | 10 000 | 1 375 → 1 477 | 2 340 → 2 544 | 25,44 % |
| EN | 10 000 | 1 417 → 1 437 | 2 428 → 2 548 | 25,48 % |
| TR | 10 000 | 872 → 913 | 1 463 → 1 586 | 15,86 % |
| DE | 10 000 | 1 018 → 1 075 | 1 742 → 1 852 | 18,52 % |
| ES | 10 000 | 1 412 → 1 416 | 2 354 → 2 451 | 24,51 % |
| IT | 10 000 | 1 222 → 1 251 | 2 113 → 2 317 | 23,17 % |
| ZH | 10 000 | 864 → 1 602 | 1 574 → 2 531 | 25,31 % |
| KO | 10 000 | 290 → 488 | 500 → 703 | 7,03 % |
| JA | 10 000 | 1 551 → 1 569 | 2 779 → 3 505 | 35,05 % |
| Total | 90 000 | 10 021 → 11 228 | 17 293 → 20 037 | 22,26 % |

Le trio gagne **2 744 réponses**, de 19,21 % à 22,26 %. Les neuf langues progressent en première position et dans le trio sur ce lot. Les gains sont faibles dans certaines langues, dont l’espagnol en première position. Pour les six langues latines, le nombre théorique de frappes évitées passe de 41 772 à 46 034 sur 390 744, si chaque proposition correcte est choisie en un geste, espace compris. La mesure ne tient pas compte du temps de lecture.

### Régression sur les 90 000 exemples de la v3.7.1

| Langue | Essais | Premier choix | Parmi les trois | Taux du trio |
|---|---:|---:|---:|---:|
| FR | 10 000 | 1 218 → 1 364 | 2 110 → 2 431 | 24,31 % |
| EN | 10 000 | 1 466 → 1 451 | 2 333 → 2 460 | 24,60 % |
| TR | 10 000 | 875 → 883 | 1 472 → 1 539 | 15,39 % |
| DE | 10 000 | 1 000 → 1 048 | 1 760 → 1 861 | 18,61 % |
| ES | 10 000 | 1 397 → 1 467 | 2 372 → 2 484 | 24,84 % |
| IT | 10 000 | 1 190 → 1 181 | 2 099 → 2 202 | 22,02 % |
| ZH | 10 000 | 1 196 → 1 760 | 1 980 → 2 784 | 27,84 % |
| KO | 10 000 | 249 → 477 | 483 → 684 | 6,84 % |
| JA | 10 000 | 2 521 → 2 540 | 4 232 → 4 605 | 46,05 % |
| Total | 90 000 | 11 112 → 12 171 | 18 841 → 21 050 | 23,39 % |

Les trois propositions gagnent 2 209 réponses. Le premier choix recule de 15 en anglais et de 9 en italien. Ce lot a servi à comparer les choix de classement pendant le développement.

### Phrases courtes historiques

| Langue | Essais | Premier choix | Parmi les trois | Taux du trio | Objectif |
|---|---:|---:|---:|---:|---:|
| FR | 1 000 | 150 → 156 | 285 → 293 | 29,30 % | 38 % |
| EN | 1 000 | 189 → 184 | 307 → 319 | 31,90 % | 42 % |
| TR | 1 000 | 96 → 104 | 164 → 178 | 17,80 % | 28 % |
| DE | 1 000 | 151 → 162 | 260 → 267 | 26,70 % | 35 % |
| ES | 1 000 | 178 → 189 | 296 → 302 | 30,20 % | 38 % |
| IT | 1 000 | 164 → 173 | 280 → 280 | 28,00 % | 36 % |
| ZH | 1 000 | 270 → 261 | 387 → 388 | 38,80 % | 48 % |
| KO | 664 | 22 → 35 | 36 → 57 | 8,58 % | 20 % |
| JA | 1 000 | 393 → 393 | 590 → 592 | 59,20 % | 68 % |
| Total | 8 664 | 1 613 → 1 657 | 2 605 → 2 676 | 30,89 % | — |

Le trio progresse dans huit langues et reste stable en italien. Aucune des neuf cibles n’est atteinte. Le premier choix perd cinq réponses en anglais et neuf en chinois. La progression du coréen reste insuffisante, avec 57 réponses parmi trois sur 664. Ces résultats ne démontrent aucune parité avec un clavier commercial.

### Requêtes courtes MASSIVE

| Langue | Essais | Premier choix | Parmi les trois | Taux du trio |
|---|---:|---:|---:|---:|
| FR | 93 | 16 → 20 | 26 → 29 | 31,18 % |
| EN | 99 | 13 → 18 | 18 → 23 | 23,23 % |
| TR | 111 | 9 → 11 | 16 → 20 | 18,02 % |
| DE | 110 | 10 → 13 | 14 → 21 | 19,09 % |
| ES | 104 | 15 → 16 | 25 → 28 | 26,92 % |
| IT | 106 | 10 → 14 | 22 → 28 | 26,42 % |
| ZH | 96 | 21 → 22 | 28 → 29 | 30,21 % |
| KO | 102 | 0 → 5 | 0 → 9 | 8,82 % |
| JA | 90 | 20 → 21 | 44 → 43 | 47,78 % |
| Total | 911 | 114 → 140 | 193 → 230 | 25,25 % |

Les 911 exemples proviennent de la partition de test, après filtrage par empreinte. Les petits effectifs imposent de rester prudent. Le japonais perd une réponse dans le trio. Les demandes adressées à un assistant ne constituent pas une mesure de conversation privée.

## Swipe et chargement sur le P26

Le [banc isolé](device/README.md) réutilise le DEX, les index et la bibliothèque ARM64 de l’APK signé. Il ne consulte pas le profil utilisateur. Chaque masque est testé dans un nouveau processus. Les durées de chargement partent de la demande du décodeur. La première liste mesure le retour de trois suggestions pour « je » sans attendre que le Swipe soit prêt. Elle exclut le lancement du processus et le dessin de la barre. Le temps par geste sur la trace fixe de dix points est relevé après 60 passages de chauffe sur 200 répétitions.

| Langues | Première liste en ms | Chargement en ms | Tas Java en Mio | Médiane en ms | p95 en ms |
|---|---:|---:|---:|---:|---:|
| FR | 41 | 426 → 176 | 40 → 26 | 0,132 → 0,129 | 0,201 → 0,278 |
| FR + EN | 41 | 678 → 243 | 47 → 21 | 0,178 → 0,162 | 0,279 → 0,252 |
| Six latines | 46 | 1812 → 550 | 148 → 56 | 0,277 → 0,237 | 0,443 → 0,326 |
| Neuf langues | 41 | 2370 → 1177 | 196 → 76 | 0,880 → 0,500 | 1,022 → 0,743 |

L’APK baisse de 30,4 %. Les seuils de 40 Mo pour l’APK, de 90 Mio de tas Java et de 80 ms pour la première liste sont respectés dans ce relevé à neuf langues. Le chargement complet baisse de 50,3 % et dépasse encore la cible de 500 ms. Le tas Java est une lecture ponctuelle dépendante du ramasse-miettes. Il exclut notamment les index projetés et la mémoire native. Le français dépasse la cible de 0,10 ms sur la trace fixe et son p95 augmente. Les autres cibles de médiane sont respectées pour les configurations ci-dessus. Les temps ne mesurent pas la latence de bout en bout ressentie par l’utilisateur.

Le second banc suit les centres de touches de 600 mots par langue puis ajoute une perturbation reproductible. Chaque ligne porte sur 1 200 tracés. Les mots sont tirés des dictionnaires, ce qui favorise le moteur. Ces résultats ne couvrent pas les trajectoires spontanées au pouce.

| Langue | Première place | Parmi les trois | Médiane en ms | p95 en ms |
|---|---:|---:|---:|---:|
| FR | 1029 → 1059 | 1187 → 1190 | 0,218 → 0,164 | 0,503 → 0,382 |
| EN | 1130 → 1137 | 1199 → 1199 | 0,189 → 0,151 | 0,416 → 0,342 |
| TR | 1106 → 1114 | 1195 → 1195 | 0,169 → 0,139 | 0,379 → 0,278 |
| DE | 1151 → 1153 | 1198 → 1199 | 0,198 → 0,170 | 0,433 → 0,335 |
| ES | 1140 → 1143 | 1199 → 1199 | 0,167 → 0,127 | 0,438 → 0,292 |
| IT | 1115 → 1125 | 1198 → 1198 | 0,176 → 0,133 | 0,400 → 0,289 |
| ZH | 840 → 841 | 1072 → 1072 | 0,175 → 0,133 | 0,380 → 0,255 |
| KO | 1076 → 1082 | 1183 → 1184 | 0,237 → 0,161 | 0,530 → 0,335 |
| JA | 556 → 579 | 895 → 914 | 0,161 → 0,128 | 0,377 → 0,250 |

Au total, le bon mot en tête passe de 9 143 à **9 233 sur 10 800**, et sa présence dans le trio de 10 326 à **10 350 sur 10 800**. Le petit contrôle historique à neuf langues conserve 64/72 en première place et 72/72 parmi trois. Sur les douze tracés japonais de ce petit contrôle, la première place passe de 12 à 11. Les douze restent dans le trio.

Les listes ordonnées sont identiques sur 2 500 tracés aléatoires dans chacune des douze configurations Android avec et sans le filtre ARM64. Sur ordinateur, [swipe.py](swipe.py) compare 10 000 tracés au calcul Java sans index ni abandon anticipé de distance. Les rejets géométriques de départ, d’arrivée et de longueur restent communs.

## Corrections et confidentialité

Les 30 000 cas synthétiques sur QWERTZ, QWERTY et AZERTY comprennent 16 716 corrections et 13 284 textes à conserver. Les 3 000 cas mixtes et 60 essais ciblés de changement de langue sont exacts. Ces variantes sont corrélées et servent de tests de régression. L’ancien test anglais corrige 117 fautes sur 118 et préserve 102 formes valides sur 102.

Sur 1 000 phrases naturelles ASCII par langue, la sortie diffère de l’entrée pour 67 phrases françaises, 38 anglaises, 394 turques, 50 allemandes, 76 espagnoles et 100 italiennes. Les comptes restent identiques à la v3.7.1. Une retouche peut rétablir un accent ou modifier un mot déjà correct. La réduction des retouches en turc n’est donc pas démontrée malgré le resserrement de la règle « yor ».

[Release372.java](Release372.java) contrôle aussi les neuf classeurs, les expressions apprises, le choix alternatif, la désactivation de l’apprentissage, le stockage limité aux derniers mots, l’oubli, l’effacement d’un mot et les suggestions lexicales asiatiques.

## Rejeu Android

L’APK final a été installé par-dessus la v3.7.1. L’empreinte du paquet installé et celle du service actif ont été vérifiées. Le français seul et la disposition QWERTZ ont été rétablis. Les trois applications temporaires ont été retirées. Le [banc de frappe](device/README.md) ouvre uniquement son propre champ, demande la désactivation de l’apprentissage et injecte les appuis et relâchements avec les codes de balayage du clavier P26. Chaque sortie est comparée avec les espaces et les sauts de ligne. Les champs sensibles reçoivent des chaînes fictives. Ces essais traversent la méthode de saisie Android. Ils ne mesurent ni les contacts mécaniques ni les erreurs de détection du capteur capacitif.

| Réglage | Vérifications | Résultats exacts | Appuis |
|---|---|---:|---:|
| FR | Entrée tenue et 60 phrases | 72 / 72 | 1 397 |
| FR + EN | Possessifs et Entrée brève ou tenue | 27 / 27 | 362 |
| FR + EN | Édition, annulation et champs sensibles | 25 / 25 | 355 |
| FR + EN | Phrases, Envoyer et Rechercher | 164 / 164 | 3 537 |
| TR | Corrections et conservation | 300 / 300 | 7 595 |
| DE | Corrections et conservation | 300 / 300 | 6 630 |
| ES | Corrections et conservation | 300 / 300 | 6 943 |
| IT | Corrections et conservation | 300 / 300 | 6 560 |
| ZH | Conversion pinyin | 4 / 4 | 34 |
| JA | Conversion romaji | 4 / 4 | 39 |
| KO | Composition 2-Bulsik | 4 / 4 | 38 |
| **Total** | **Neuf langues** | **1 500 / 1 500** | **33 490** |

Ces scénarios de régression sont concentrés sur les langues latines. Quatre essais de composition par langue asiatique ne suffisent pas à établir la qualité générale de la saisie.

### Vitesse de prédiction sur le P26

[PredictionTrials.java](device/bench/PredictionTrials.java) rejoue les 8 664 phrases courtes historiques sur le DEX de production dans un paquet isolé, sans accès au profil de l’utilisateur. Le test effectue 60 requêtes de chauffe par langue avant de mesurer chaque prédiction. Il exclut la lecture du champ et le rendu visuel. Les nombres de réussites en tête et parmi les trois concordent avec la JVM dans les neuf langues. Les médianes sont inférieures à 0,5 ms. Le 95ᵉ percentile dépasse cette valeur en français, anglais, turc, allemand et italien.

| Langue | Essais | Premier choix | Parmi les trois | Médiane en ms | p95 en ms | p99 en ms |
|---|---:|---:|---:|---:|---:|---:|
| FR | 1 000 | 156 | 293 | 0,176 | 0,595 | 0,789 |
| EN | 1 000 | 184 | 319 | 0,167 | 0,575 | 0,757 |
| TR | 1 000 | 104 | 178 | 0,156 | 0,583 | 0,765 |
| DE | 1 000 | 162 | 267 | 0,165 | 0,538 | 0,690 |
| ES | 1 000 | 189 | 302 | 0,161 | 0,499 | 0,690 |
| IT | 1 000 | 173 | 280 | 0,161 | 0,561 | 0,702 |
| ZH | 1 000 | 261 | 388 | 0,129 | 0,485 | 0,650 |
| KO | 664 | 35 | 57 | 0,131 | 0,487 | 0,605 |
| JA | 1 000 | 393 | 592 | 0,112 | 0,419 | 0,582 |

### Mises à jour

Les 29 contrôles du [banc isolé](device/updates/UpdateTests.java) passent sur le P26. Ils couvrent les métadonnées, les versions, les destinations réseau autorisées, l’empreinte, la taille, le nom du paquet, le certificat, l’annulation et le cache. Une vérification manuelle dans le tableau de bord du P26 confirme que la version est à jour, sans proposer de retour à la v3.7.1. L’autorisation d’installer depuis cette source n’a pas été activée pour les essais.

Le téléchargement et le passage au programme d’installation Android ont été exercés séparément sur un émulateur Android 15 avec une version inférieure de test et la publication v3.7.1. Le P26 a reçu la v3.7.2 par ADB, la version publique précédente ne disposant pas du mécanisme intégré. Aucune version intermédiaire n’a été publiée.

### Vérification des livrables

Une compilation dans un répertoire vierge à partir des fichiers Git préparés reproduit les 46 entrées utiles de l’APK en dehors des signatures, les cinq entrées du module et le service ARM64. Les neuf classeurs, les dictionnaires et les index de contexte ont été régénérés dans une copie séparée, avec des résultats identiques octet par octet. Le module Magisk ou KernelSU est vérifié hors ligne. Il n’a pas été flashé sur le téléphone.

## Reproduction des contrôles

Les commandes suivantes utilisent le SDK 35, le NDK 28 et JDK 21. Les jeux de données externes sont décrits dans [la fiche des modèles](models-v372.md). Les [commandes ADB](device/README.md) couvrent le rejeu de frappe, le Swipe, les prédictions et la mise à jour.

```bash
bash scripts/build.sh
python3 scripts/verify_v3_audit.py
for suite in assets372 release370 release371 release372 language multilingual switching mixed371 layouts371 swipe; do
    python3 "tests/$suite.py" || exit 1
done
python3 tests/natural371.py "$DATA"
python3 tests/predictions.py "$DATA"
python3 tests/eval372.py "$DATA" "$DATA/previous"
python3 tests/eval372.py "$DATA" "$DATA/next"
(cd dist && shasum -a 256 -c SHA256SUMS.txt)
```
