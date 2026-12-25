# P26 TouchSuite v3.7.3 · Validation sur Zinwa P26

Cette édition porte le code Android 18. Les comparaisons vont de la [v3.7.2](validation-v372.md) à la v3.7.3. Les résultats distinguent les mesures du clavier installé, celles du DEX dans un banc Android isolé et les essais sur ordinateur.

**Bilan.** Les 60 chargements du moteur avec les neuf langues restent sous 500 ms. Le trio de suggestions progresse dans les neuf langues sur les phrases historiques et sur une nouvelle série de 90 000 positions. Les neuf cibles de prédiction restent à atteindre. Le Swipe progresse sur les tracés synthétiques. Le premier choix historique recule en espagnol et en italien. Ces essais ne mesurent ni la vitesse au pouce ni la parité avec SwiftKey ou BB10.

## Huit chantiers

| Travail | Changement vérifié |
|---|---|
| Couverture du prochain mot | Jusqu’à douze suites par contexte simple dans le nouvel index. La réponse est disponible dans 4 232 cas historiques contre 3 877. |
| Dialogues | 130 862 transitions supplémentaires de dialogue, de début de phrase et de formes apparentées. Évaluation séparée sur les requêtes courtes et les échanges réservés. |
| Classement | Neuf réseaux quantifiés, 31 signaux et mélange avec les arbres par langue. Le test sans réseau garde les mêmes candidats. |
| Morphologie et écritures | Suggestions de formes ciblées dans les six langues latines, terminaisons et expressions coréennes, contextes de caractères en chinois et japonais. |
| Chargement | Dictionnaire numérique ARM64, décodage à la demande et cache de trajectoires. Contrôle du repli Java, de la corruption du cache et des trois dispositions. |
| Swipe | Mesure des pauses avant filtrage des points, préservation des virages et du point final, contrôle à trois cadences. |
| Clavier physique | Capture des trois colonnes dès le début du geste, annulation en cas de changement du champ, du curseur ou du préfixe, retour arrière et contrôle du presse-papiers. |
| Personnalisation et coexistence des langues | Refus explicites, historique local, essais de mémorisation, effacement et tests en langue seule, en paire et à neuf langues. |

## Temps de chargement

Le [banc Android](device/README.md) exécute le DEX, les index et la bibliothèque ARM64 du paquet signé dans un processus de test neuf par essai. Les 30 paires alternent suppression du cache de trajectoires du banc et réutilisation. Le cache disque Android reste en place. Le temps part de la demande du décodeur. Le banc demande une première liste après « je », puis attend les dictionnaires, les lectures et le Swipe. Le contrôle final exige un premier décodage non vide. La surveillance de disponibilité se fait à intervalles de 1 ms puis 10 ms. Le lancement du processus et l’affichage sont exclus.

| Neuf langues | Sans cache, médiane | Sans cache, p95 | Avec cache, médiane | Avec cache, p95 |
|---|---:|---:|---:|---:|
| Première liste | 25 ms | 29 ms | 29 ms | 33 ms |
| Construction de l’index | 161 ms | 165 ms | 161,5 ms | 164 ms |
| Index des lectures | 11 ms | 12 ms | 11 ms | 12 ms |
| Trajectoires | 61 ms | 62 ms | 9 ms | 10 ms |
| **Moteur complet** | **261 ms** | **273 ms** | **213,5 ms** | **225 ms** |
| Premier Swipe après disponibilité | 5,322 ms | 15,295 ms | 5,161 ms | 17,138 ms |

Le maximum atteint 273 ms sans cache et 228 ms avec cache. Le p95 est la valeur de rang 29 sur 30. La v3.7.2 avait donné **1 177 ms sur un seul passage**. Les phases ne s’additionnent pas directement et ne couvrent pas toute la préparation. Les mesures Android ont eu lieu pendant les scénarios automatiques de frappe dans un autre processus. Les durées dépendent de la charge et du téléphone.

Dix essais supplémentaires dessinent la barre de production sur le fil principal, dans une image de 1 440 pixels en mémoire. La première liste dessinée prend 29 à 46 ms depuis la demande du moteur. Le premier Swipe, dessin compris, prend 7,033 à 21,172 ms après disponibilité. La latence entre le lever du doigt et l’image sur la dalle reste à mesurer.

### Taille et mémoire

- L’APK passe de 37 645 623 à **39 035 328 octets**. Le cache des trajectoires des neuf langues occupe 18 143 944 octets supplémentaires sur disque. Un essai avec un octet altéré provoque sa reconstruction. Un changement de disposition ou le passage entre six et neuf langues l’invalide aussi. La seconde lecture de chaque disposition le réutilise.
- Le tas Java observé au passage à neuf langues passe de 76 à 46 Mio. Lors d’un autre passage à neuf langues avec cache, `dumpsys meminfo` rapporte un PSS total de 72 068 Kio, un RSS de 176 396 Kio et 2 540 Kio en mémoire privée du tas natif. Ces lectures ponctuelles du banc ont des périmètres différents. Elles ne donnent pas la consommation maximale du clavier en usage prolongé.
- Le banc compare les **268 076 entrées fusionnées** entre l’index natif et la construction Java en QWERTZ, QWERTY puis AZERTY. Formes affichées, lectures, fréquences par langue, masques, casse et listes de trajectoires coïncident.

## Prédiction sans apprentissage

Le premier choix est la colonne centrale. Le trio réussit si l’un des trois textes égale la cible sans tenir compte de la casse. Les expressions sont désactivées. On mesure le mot dans les six langues latines, le caractère en chinois et japonais et le bloc séparé par des espaces en coréen. Les taux entre langues portent donc sur des unités différentes.

### Référence historique et objectifs

La JVM et le DEX du P26 ont donné les mêmes nombres de réussites par langue. La colonne « disponible » compte la présence de la réponse avant filtrage ou dans le trio final, y compris les replis. Les deux dernières colonnes donnent les durées sur le P26, après 60 requêtes de chauffe par langue, hors lecture du champ et dessin.

| Langue | Essais | Premier choix | Disponible | Parmi les trois | Taux du trio | Cible | Médiane en ms | p95 en ms |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| FR | 1 000 | 156 → 163 | 448 → 493 | 293 → 300 | 30,00 % | 38 % | 0,253 | 0,757 |
| EN | 1 000 | 184 → 193 | 482 → 511 | 319 → 320 | 32,00 % | 42 % | 0,232 | 0,714 |
| TR | 1 000 | 104 → 122 | 287 → 314 | 178 → 200 | 20,00 % | 28 % | 0,226 | 0,694 |
| DE | 1 000 | 162 → 174 | 401 → 452 | 267 → 283 | 28,30 % | 35 % | 0,233 | 0,714 |
| ES | 1 000 | 189 → 188 | 430 → 487 | 302 → 312 | 31,20 % | 38 % | 0,218 | 0,690 |
| IT | 1 000 | 173 → 165 | 414 → 461 | 280 → 286 | 28,60 % | 36 % | 0,231 | 0,723 |
| ZH | 1 000 | 261 → 262 | 541 → 592 | 388 → 393 | 39,30 % | 48 % | 0,197 | 0,612 |
| KO | 664 | 35 → 37 | 130 → 137 | 57 → 63 | 9,49 % | 20 % | 0,203 | 0,635 |
| JA | 1 000 | 393 → 396 | 744 → 785 | 592 → 595 | 59,50 % | 68 % | 0,155 | 0,558 |
| **Total** | **8 664** | **1 657 → 1 700** | **3 877 → 4 232** | **2 676 → 2 752** | **31,76 %** | — | — | — |

La couverture passe de 44,75 % à 48,85 %. Il reste 4 432 cas sans la cible dans les candidats ou le trio et 1 480 autres où elle était accessible. En coréen, l’objectif de 20 % demande 133 réponses parmi les trois, pour seulement 137 disponibles. Les neuf médianes de prédiction sont sous 0,5 ms. **Les neuf p95 dépassent 0,5 ms.**

Dans une copie du moteur avec les nouveaux candidats et les arbres seuls, on obtient 1 660 premiers choix et 2 685 réponses parmi les trois. L’ajout des réseaux donne 40 premiers choix et 67 réponses de plus parmi les trois au total. Le trio japonais perd deux réponses par rapport à cette variante. Ces écarts mesurent le classement sur cette série déjà connue.

### Nouvelle série de 90 000 positions

Le [protocole de séparation](models-v373.md) réserve 10 000 positions par langue, distinctes des deux séries supplémentaires précédentes. La série a été évaluée après fixation de l’APK. Chacune des six langues latines fournit 5 000 phrases de Tatoeba et 5 000 fragments encyclopédiques. Les 30 000 positions chinoises, coréennes et japonaises sont exclusivement encyclopédiques.

| Langue | Premier choix | Parmi les trois | Taux final |
|---|---:|---:|---:|
| FR | 1 432 → 1 537 | 2 522 → 2 673 | 26,73 % |
| EN | 1 513 → 1 600 | 2 605 → 2 708 | 27,08 % |
| TR | 857 → 954 | 1 475 → 1 599 | 15,99 % |
| DE | 1 097 → 1 277 | 1 876 → 2 100 | 21,00 % |
| ES | 1 388 → 1 440 | 2 367 → 2 486 | 24,86 % |
| IT | 1 151 → 1 292 | 2 112 → 2 346 | 23,46 % |
| ZH | 1 595 → 1 696 | 2 480 → 2 630 | 26,30 % |
| KO | 491 → 493 | 715 → 731 | 7,31 % |
| JA | 1 567 → 1 591 | 3 441 → 3 510 | 35,10 % |
| **Total** | **11 091 → 11 880** | **19 593 → 20 783** | **23,09 %** |

Le trio passe de 21,77 % à 23,09 %, soit 1 190 réponses de plus. Les neuf langues progressent dans les deux colonnes. En coréen le gain se limite à deux premiers choix et seize réponses dans le trio. Sur les six langues latines, la sélection systématique d’une bonne proposition en un geste, espace compris, économiserait 48 315 appuis sur 390 583 contre 44 276. Cette projection ignore le temps de lecture, les gestes manqués et les annulations.

### Régressions, requêtes et profils isolés

| Série | Essais | Premier choix | Parmi les trois |
|---|---:|---:|---:|
| Ancienne série v3.7.1 | 90 000 | 12 171 → 12 935 | 21 050 → 22 145 |
| Ancienne série v3.7.2 | 90 000 | 11 228 → 12 045 | 20 037 → 21 194 |
| Requêtes MASSIVE | 911 | 140 → 142 | 230 → 246 |
| Échanges réservés OASST2 | 778 | 112 → 117 | 183 → 199 |
| Une paire de langues | 8 664 | 1 654 → 1 693 | 2 659 → 2 724 |
| Neuf langues simultanées | 8 664 | 1 645 → 1 675 | 2 600 → 2 675 |

Le lot OASST2 contient 586 exemples anglais et aucun en turc, italien ou coréen. Il perd une réponse en chinois. La [matrice multilingue](language_matrix.py) associe chaque langue à l’anglais et teste l’anglais avec le français. Les trois écritures asiatiques utilisent leur mode dédié. L’écart entre le trio à une langue et les neuf simultanées est de 77 réponses. Les 20 phrases alternant les langues ont aussi été conservées ou corrigées comme prévu dans les trois configurations essayées.

Le [test de profil](profile373.py) présente volontairement trois fois les transitions à mémoriser puis rejoue ces mêmes exemples. Le trio atteint 910/911 pour MASSIVE et 765/778 pour OASST2. Ce test contrôle la mémorisation. Il ne donne aucune estimation des performances sur de nouvelles phrases. Les listes privées restent inchangées après apprentissage et toutes les listes initiales sont retrouvées après effacement du profil temporaire.

## Swipe sur le P26

Le banc utilise des mots de 3 à 12 touches sélectionnés dans les dictionnaires, avec un parcours idéal et un parcours perturbé pour chacun des 600 mots par langue. Ce choix favorise les mots connus. La mesure directe permet la comparaison avec la v3.7.2. Le second passage arrondit les points sur la surface 3 232 × 906, applique [GestureTrace](../android/src/com/zinwa/p26touch/GestureTrace.java) et alterne 5, 12 et 21 ms d’intervalle entre les tracés. Les deux passages emploient les mêmes 10 800 parcours synthétiques.

| Langue | Premier choix direct | Trio direct | Premier choix filtré | Trio filtré | Médiane directe en ms | p95 direct en ms |
|---|---:|---:|---:|---:|---:|---:|
| FR | 1 059 → 1 085 | 1 190 → 1 196 | 1 075 | 1 195 | 0,142 | 0,308 |
| EN | 1 137 → 1 160 | 1 199 → 1 200 | 1 158 | 1 200 | 0,126 | 0,266 |
| TR | 1 114 → 1 147 | 1 195 → 1 199 | 1 144 | 1 199 | 0,120 | 0,225 |
| DE | 1 153 → 1 166 | 1 199 → 1 199 | 1 166 | 1 199 | 0,145 | 0,273 |
| ES | 1 143 → 1 157 | 1 199 → 1 200 | 1 157 | 1 200 | 0,116 | 0,250 |
| IT | 1 125 → 1 149 | 1 198 → 1 200 | 1 145 | 1 200 | 0,120 | 0,237 |
| ZH | 841 → 899 | 1 072 → 1 099 | 899 | 1 099 | 0,112 | 0,218 |
| KO | 1 082 → 1 133 | 1 184 → 1 195 | 1 132 | 1 195 | 0,130 | 0,269 |
| JA | 579 → 609 | 914 → 951 | 602 | 945 | 0,107 | 0,212 |
| **Total** | **9 233 → 9 505** | **10 350 → 10 439** | **9 478** | **10 432** | — | — |

La présence du mot dans le trio atteint **96,66 % en direct** et **96,59 % après filtrage**. Il manque 255 réponses sur les 1 200 gestes japonais après filtrage. Les 30 000 comparaisons entre le filtrage ARM64 et Java renvoient les mêmes listes ordonnées dans les douze configurations. Sur ordinateur, 10 000 tracés comparent la recherche Java à une version sans index ni abandon anticipé.

### Trace fixe de dix points

Chaque mesure suit 60 passages de chauffe et porte sur 200 répétitions. Les colonnes de temps sont en millisecondes. Les chargements de cette table correspondent à un seul passage par configuration.

| Langues | Première liste | Chargement | Tas Java en Mio | Médiane du Swipe | p95 du Swipe |
|---|---:|---:|---:|---:|---:|
| FR | 29 | 176 → 59 | 24 | 0,129 → 0,120 | 0,278 → 0,254 |
| FR + EN | 14 | 243 → 65 | 14 | 0,162 → 0,180 | 0,252 → 0,460 |
| Six latines | 29 | 550 → 192 | 37 | 0,237 → 0,370 | 0,326 → 0,433 |
| Neuf langues | 28 | 1 177 → 263 | 46 | 0,500 → 0,555 | 0,743 → 0,653 |

La médiane augmente sur les trois configurations multilingues. À neuf langues, le p95 s’améliore. Le petit contrôle de 72 tracés latins avec les neuf langues activées passe de 64 à 66 premiers choix et conserve 72 réponses dans le trio. Un essai complémentaire à la suite du japonais conservait ce mode d’écriture et donnait 66/72 dans le trio. Le pilote choisit maintenant explicitement le mode latin pour cette série. Le rejeu avec cache retrouve 66 premiers choix et 72 réponses dans le trio.

## Correction et confidentialité sur ordinateur

- Les [30 000 essais de disposition](layouts371.py) reproduisent 16 716 corrections et 13 284 textes à conserver sur QWERTZ, QWERTY et AZERTY. Le contrôle multilingue supplémentaire réussit 3 000 scénarios. Plusieurs séries réemploient les mêmes structures.
- Le test historique anglais corrige 117 fautes sur 118 et préserve 102 mots sur 102. Les essais couvrent aussi les accents, les contractions, le curseur UTF-16, le mode privé, le presse-papiers, les refus et la suppression de l’apprentissage.
- Sur 1 000 phrases ASCII par langue, [natural371.py](natural371.py) relève 67 phrases modifiées en français, 38 en anglais, 394 en turc, 50 en allemand, 76 en espagnol et 100 en italien. Le protocole compte toutes les modifications, y compris les diacritiques rétablis. Il ne permet pas de déduire un taux de surcorrection.
- [Release373.java](Release373.java) couvre les neuf réseaux, les formes suggérées, la pause avant filtrage, la fin des tracés longs, les changements de colonne, le délai de sélection, le changement de champ, le presse-papiers, le retour arrière, le refus et la purge. Les tests C++ vérifient l’ancien protocole de geste et le protocole à identifiant de contact.

## Vérification de l’installation

L’APK signé s’installe en mise à jour de la v3.7.2 avec le même certificat. Le service tactile ARM64 a également été mis à niveau par ADB. Le [banc de frappe](device/README.md) ouvre un champ dédié sans apprentissage et utilise les codes de balayage du clavier P26. Chaque sortie inclut les espaces et les sauts de ligne. Les actions Envoyer et Rechercher sont interceptées dans l’application de test. L’injection des appuis et relâchements traverse la méthode de saisie Android. Les contacts mécaniques et le capteur tactile restent hors de ce périmètre.

| Langues | Scénarios exacts | Appuis |
|---|---:|---:|
| FR | 72/72 | 1 397 |
| FR et EN | 216/216 | 4 254 |
| TR | 300/300 | 7 595 |
| DE | 300/300 | 6 630 |
| ES | 300/300 | 6 943 |
| IT | 300/300 | 6 560 |
| ZH | 4/4 | 34 |
| JA | 4/4 | 39 |
| KO | 4/4 | 38 |
| **Total** | **1 500/1 500** | **33 490** |

Les essais bilingues couvrent les possessifs, Entrée brève et maintenue, l’édition, l’annulation, les champs sensibles et les actions. Les quatre exemples de composition de chaque écriture asiatique établissent un contrôle de fonctionnement limité. Le tableau de bord confirme le retour au français seul et au QWERTZ. Les trois applications temporaires ont été retirées. Les empreintes de l’APK installé et du service tactile sur le P26 correspondent aux deux fichiers de distribution.

Les 29 contrôles du [banc de mise à jour](device/updates/UpdateTests.java) vérifient les versions, les métadonnées, les redirections, la taille, le paquet, le certificat, les empreintes, l’annulation et le cache avec des fichiers de test. Le contrôle manuel dans le tableau de bord a indiqué que la v3.7.3 était à jour, sans proposer un retour à la v3.7.2. L’installation sur le P26 a utilisé ADB. La mise à niveau complète par le programme d’installation Android depuis le tableau de bord n’a pas été rejouée.

## Distribution et reproduction

| Fichier | SHA-256 |
|---|---|
| `P26TouchSuite.apk` | `2b802cc9d72926d2eeb5bbcee0516625e851dc1145125d7f087e42d034344e36` |
| `P26-TouchSuite-Magisk.zip` | `81931a245ae9d0937f1987203deedd43fe8eadae4dbd875243f8a378b3c1a5cf` |
| `p26-touchd` | `bf6e46efc27c9466d56c2bc875f17e1ed17ac4effcb10b0ecafebd4d7229ad85` |

La reconstruction indépendante des neuf dictionnaires, des neuf index de dialogue et des neuf réseaux a produit les mêmes fichiers. Une deuxième compilation a livré un contenu identique pour chaque entrée de l’APK et pour le service ARM64. Le module Magisk a été inspecté dans l’archive. Les essais n’incluent aucune installation du module ni redémarrage du téléphone.

Utiliser JDK 21, SDK Android 35 et NDK 28. Les commandes de préparation de `DATA` et les comparaisons de prédiction figurent dans la [fiche des modèles](models-v373.md). Les [commandes Android](device/README.md) reproduisent les essais sur P26.

```bash
bash scripts/build.sh
python3 scripts/verify_v3_audit.py
for suite in assets373 release370 release371 release372 release373 switching language multilingual mixed371 layouts371 swipe; do
    python3 "tests/$suite.py"
done
python3 tests/natural371.py "$DATA"
python3 tests/predictions.py "$DATA"
```

Le dernier script suit les tables de prédiction historiques. Les mesures du classement courant utilisent `eval372.py`, `eval373.py` et le DEX de production.
