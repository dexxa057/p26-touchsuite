# P26 TouchSuite 3.7.4 · Classement de douze candidats

Archive de la mesure de l’APK `c2e2b1e2`. La [validation de la génération des douze candidats](validation-generation-v374.md) présente la construction suivante.

**Publication bloquée.** La v3.7.4, code Android 19, est réinstallée sur le Zinwa P26. Sur 8 664 positions, la bonne suite apparaît dans le trio **3 204 fois (36,98 %)**, contre 3 118 avant cette optimisation et 2 752 en v3.7.3. Les neuf langues progressent. Aucune n’atteint sa cible individuelle. Il manque 259 réponses au total et le contrôle par langue relève des baisses sur trois lots complémentaires. Aucun envoi sur GitHub, tag ou paquet de mise à jour public pour cette construction.

[Première mesure de la 3.7.4](validation-initiale-v374.md) · [V3.7.3 publiée](validation-v373.md) · [Entraînement et reproduction](models-v374.md) · [Banc P26](device/README.md) · [Critères automatisés](gate374.py)

## Prédiction du prochain mot

Le premier choix occupe le centre de la barre. Le trio réussit si l’un des trois textes égale la cible sans tenir compte de la casse. Les expressions et l’apprentissage personnel sont désactivés pour ces mesures. Le test attend un mot dans les six langues latines, un caractère en chinois et japonais et un bloc séparé par des espaces en coréen. Ces unités différentes limitent les comparaisons entre langues.

| Langue | Essais | Premier choix avant → après | Trio avant → après | Taux du trio | Cible | Manque | Cible dans les 12 ou le trio |
|---|---:|---:|---:|---:|---:|---:|---:|
| Français | 1 000 | 191 → 203 | 328 → 331 | 33,10 % | 38 % | 49 | 515 |
| Anglais | 1 000 | 208 → 212 | 334 → 354 | 35,40 % | 42 % | 66 | 533 |
| Turc | 1 000 | 142 → 145 | 224 → 239 | 23,90 % | 28 % | 41 | 342 |
| Allemand | 1 000 | 217 → 225 | 328 → 337 | 33,70 % | 35 % | 13 | 494 |
| Espagnol | 1 000 | 211 → 215 | 355 → 375 | 37,50 % | 38 % | 5 | 542 |
| Italien | 1 000 | 193 → 201 | 334 → 341 | 34,10 % | 36 % | 19 | 508 |
| Chinois | 1 000 | 306 → 308 | 455 → 462 | 46,20 % | 48 % | 18 | 595 |
| Coréen | 664 | 65 → 69 | 109 → 111 | 16,72 % | 20 % | 22 | 159 |
| Japonais | 1 000 | 461 → 461 | 651 → 654 | 65,40 % | 68 % | 26 | 774 |
| **Total** | **8 664** | **1 994 → 2 039** | **3 118 → 3 204** | **36,98 %** | **3 463 réponses** | **259** | **4 462** |

La JVM et le DEX du P26 donnent les mêmes comptes par langue, seule et avec neuf langues actives. Le total de 3 463 correspond à la somme des neuf minima arrondis au nombre entier supérieur, dont 133 en coréen. Un surplus dans une langue ne compense pas une autre langue.

### Ce que change le classement

Le moteur estime les douze propositions à partir des cinq unités précédentes, des terminaisons et des continuations observées. Un modèle de 112 arbres évalue chaque proposition à partir de 64 caractéristiques. Le tri est stable. Les règles d’accord, les réponses aux salutations isolées et les préférences personnelles interviennent séparément.

Le [test apparié](paired374.py) compare les mêmes positions dans trois processus Java isolés. Le passage central désactive uniquement le nouveau tri dans une copie temporaire. Il conserve les nouveaux index, les douze propositions et les mêmes règles finales.

| Configuration | Premier choix | Trio |
|---|---:|---:|
| Première 3.7.4 | 1 994 | 3 118 |
| Nouveaux modèles et règles, ordre initial des douze | 1 977 | 3 128 |
| Nouveaux modèles et classement complet | **2 039** | **3 204** |

- Le classement seul fait entrer 142 bonnes réponses dans le trio et en écarte 66. Le gain net est de **76**. Le premier choix gagne 62 réponses.
- Par rapport à la première 3.7.4, 224 positions deviennent correctes et 138 cessent de l’être. Le gain net du trio est de **86**, soit 0,99 point. Il ne garantit pas la conservation de chaque suggestion.
- Sur 4 202 positions, la cible manque parmi les douze candidats et dans le trio. Sur 1 258 autres, elle est disponible sans être affichée. En anglais, il faudrait récupérer 66 des 179 bonnes réponses écartées sans perdre de réponse correcte. En coréen, il en faudrait 22 sur 48. La couverture seule ne prédit pas le résultat du tri.

Le [contrôle de séparation](split374.py) reproduit les 8 664 lignes historiques dans leur ordre d’origine. Aucune phrase normalisée de ce jeu ne figure dans les 88 397 exemples de calibration ou dans les nouveaux flux d’entraînement vérifiés. Ce contrôle ne garantit pas la séparation des préfixes, des paraphrases ou des anciens dictionnaires. Les résultats des différentes séries ont été consultés durant le développement. Il s’agit de contrôles de régression.

### Deux essais supplémentaires sur ordinateur

Avant les règles d’affichage de l’IME, le classement embarqué obtient 3 211 trios corrects. Un réseau entraîné à comparer directement les douze scores en obtient 3 213, avec 382 réussites sur les 911 requêtes contre 386 pour le classement embarqué avant ces règles. Le réseau n’a pas été retenu.

Le [diagnostic sans élagage](full_context374.py) recompte toutes les continuations d’entraînement de Tatoeba et MASSIVE pour les contextes demandés. Il ne lit les cibles pour la notation qu’après avoir fixé les classements. Avec les mêmes douze candidats, le classement par ces seuls comptages atteint 3 278. Leur combinaison avec le rang existant atteint **3 345**. Cette combinaison franchit les cibles allemande, espagnole et italienne dans ce diagnostic. Elle reste à 351 en français, 385 en anglais, 244 en turc, 473 en chinois, 109 en coréen et 670 en japonais. Ce calcul garde de très grandes tables sur ordinateur. Aucune de ces deux variantes ne fait partie de l’APK.

## Résultats complémentaires

| Jeu | Positions | Premier choix avant → après | Trio avant → après | Trio v3.7.3 |
|---|---:|---:|---:|---:|
| Deux langues actives | 8 664 | 1 981 → 2 026 | 3 096 → 3 183 | 2 724 |
| Neuf langues actives | 8 664 | 1 956 → 1 997 | 3 046 → 3 129 | 2 675 |
| Sous-ensemble latin sans lettre | 4 949 | 747 → 800 | 1 250 → 1 315 | 1 117 |
| Après une lettre | 4 949 | 1 641 → 1 691 | 2 185 → 2 210 | 1 653 |
| Après deux lettres | 4 949 | 2 046 → 2 073 | 2 546 → 2 569 | 2 136 |
| Requêtes MASSIVE historiques | 911 | 229 → 264 | 355 → **386** | 246 |
| Discussions OASST2 historiques | 778 | 121 → 130 | 205 → 225 | 199 |
| Série 1 | 90 000 | 13 495 → 15 519 | 21 922 → 24 730 | 22 145 |
| Série 2 | 90 000 | 12 058 → 13 976 | 20 354 → 22 904 | 21 194 |
| Série 3 | 90 000 | 12 067 → 13 454 | 20 148 → 22 181 | 20 783 |
| Série 4 | 90 000 | 11 924 → 13 367 | 19 932 → 21 900 | 20 766 |
| Requêtes supplémentaires | 22 606 | 5 819 → 6 215 | 8 640 → 9 316 | 6 336 |
| Questions coréennes | 323 | 9 → 10 | 25 → 25 | 7 |
| Discussions courtes | 42 | 4 → 5 | 12 → 13 | 9 |
| Discussions longues | 23 | **4 → 3** | 6 → 6 | 4 |

La cible de 365 sur 911 est franchie avec 386 réponses (42,37 %). Chaque langue progresse en premier choix et dans le trio sur chacune des quatre séries de 90 000 positions par rapport à la première 3.7.4. Sur la troisième série, le trio passe de 9 627 à 9 862 sur 30 000 positions Tatoeba et de 10 521 à 12 319 sur 60 000 positions Wikipédia. Ce dernier résultat reste inférieur de 16 à celui de la v3.7.3.

**Reculs mesurés face à la première 3.7.4**

| Lot et langue | Mesure | Avant → après |
|---|---|---:|
| Requêtes supplémentaires en coréen | Premier choix | 399 → 397 sur 2 395 |
| Requêtes supplémentaires en coréen | Trio | 644 → 640 sur 2 395 |
| Discussions historiques en allemand | Premier choix | 5 → 3 sur 40 |
| Discussions longues en anglais | Trio | 2 → 1 sur 11 |
| Discussions longues en espagnol | Premier choix | 1 → 0 sur 3 |

Le contrôle strict signale ces cinq baisses, y compris les très petits échantillons. Ces derniers ne suffisent pas à établir une tendance générale. Dans les 2 395 requêtes coréennes, le trio sans reclassement obtient 645 réponses. Le reclassement en retire huit et en ajoute trois. Cette baisse localisée justifie de mieux calibrer la conservation des mots déjà proposés en coréen.

Après trois présentations de chaque exemple, le profil local retrouve 910 requêtes sur 911 et 765 échanges sur 778. Le mode privé conserve ses prédictions et l’effacement rétablit les résultats de départ. Ce test mesure le rappel des exemples appris. Les 30 transitions entre amorces reconnaissables changent de langue dès le premier mot.

## Vitesse sur le Zinwa P26

Les mesures de calcul utilisent le DEX et les ressources de l’APK signé dans un processus de test distinct sur le même P26. Elles excluent la lecture du champ de texte, le capteur et l’affichage physique. La frappe automatisée dans l’IME installé est contrôlée séparément.

### Prédiction

Les intervalles donnent le minimum et le maximum des neuf p95 après 60 requêtes de chauffe par langue. Chaque ligne compare deux constructions pendant la même séance.

| Comparaison | Une langue | Neuf langues actives |
|---|---:|---:|
| Première 3.7.4 | 0,171 à 0,192 ms | 0,180 à 0,288 ms |
| 3.7.4 reclassée, même passage | 0,232 à 0,275 ms | 0,257 à 0,367 ms |
| 3.7.3 | 0,527 à 0,763 ms | 0,533 à 0,918 ms |
| 3.7.4 reclassée, passage comparatif avec la 3.7.3 | 0,245 à 0,277 ms | 0,272 à 0,374 ms |

Le classement ajoute du temps par rapport à la première 3.7.4. Le p95 maximal de 0,374 ms respecte le seuil de 0,5 ms. Certains appels individuels peuvent prendre plus longtemps, notamment en anglais où le p99 atteint 0,544 ms.

### Swipe

Le tracé fixe de dix points est mesuré dans 48 processus, avec 60 passages de chauffe et 200 mesures chacun. Les versions alternent en quatre blocs dans l’ordre 3.7.3, 3.7.4, 3.7.4, 3.7.3. Chaque cellule donne la médiane de six séries pour la configuration. Les seuils portent sur la médiane.

| Langues | Médiane 3.7.3 | Médiane 3.7.4 | p95 3.7.4 | Cible |
|---|---:|---:|---:|---:|
| Français | 0,122 ms | 0,079 ms | 0,120 ms | < 0,10 ms |
| Français et anglais | 0,173 ms | 0,102 ms | 0,179 ms | < 0,20 ms |
| Six langues latines | 0,372 ms | 0,219 ms | 0,300 ms | < 0,60 ms |
| Neuf langues | 0,580 ms | 0,402 ms | 0,477 ms | < 0,50 ms |

Le passage complet distinct donne 0,069, 0,097, 0,242 et 0,414 ms de médiane. Son p95 atteint 0,542 ms avec neuf langues. La vérification des 30 000 classements ARM64 et Java concorde sur douze configurations. Les 268 076 entrées fusionnées sont identiques pour les trois dispositions.

- Sur 10 800 tracés synthétiques variés, les deux versions donnent 9 505 premiers choix et 10 439 trios corrects. À cadence variable, elles donnent 9 478 et 10 432. Le p95 du calcul direct va de 0,130 à 0,217 ms contre 0,210 à 0,321 ms en 3.7.3.
- Les mêmes 10 800 gestes sont rejoués à cinq délais après une touche. Sur le P26, le trio obtient 10 327 réponses à 500 ms et 10 312 à chacun des délais de 300, 200, 100 et 50 ms, rejets compris.
- Avec dessin de la barre dans une image de 1 440 pixels en mémoire, le p95 passe de 2,896 à 2,806 ms en français, de 3,158 à 2,914 ms en coréen et de 3,078 à 2,975 ms en japonais par rapport à la première 3.7.4.

### Chargement, cache et distribution

Le test alterne 30 démarrages après suppression du cache privé des trajectoires et 30 avec sa réutilisation, dans des processus neufs. Le cache système reste disponible. La mesure commence à la demande du moteur. Elle exclut le lancement de l’application et la première image à l’écran.

| Mesure avec neuf langues | Médiane sans cache | p95 sans cache | Médiane avec cache | p95 avec cache |
|---|---:|---:|---:|---:|
| Première liste | 26 ms | 36 ms | 30 ms | 38 ms |
| Construction de l’index | 167 ms | 169 ms | 167 ms | 169 ms |
| Index des lectures | 11 ms | 12 ms | 11 ms | 12 ms |
| Trajectoires | 62 ms | 62 ms | 8,5 ms | 9 ms |
| **Moteur complet** | **270 ms** | **276 ms** | **222,5 ms** | **231 ms** |
| Premier Swipe après disponibilité | 3,030 ms | 10,947 ms | 3,023 ms | 10,089 ms |

Les 60 démarrages restent sous 500 ms. Le maximum atteint 276 ms sans cache et 232 ms avec cache. Les dix mesures avec dessin en mémoire donnent 37 à 51 ms pour la première liste. Le cache de 18 143 944 octets se reconstruit après altération, changement de disposition ou changement de langues. Le tas Java du banc atteint 45 Mio à neuf langues.

L’APK signé passe de 39 367 844 à **39 953 638 octets**, pour une limite de 40 000 000. Le certificat est conservé. La vérification de signature, de l’alignement, des index et des empreintes réussit. Les neuf index de prédiction et le modèle de classement se reconstruisent à l’identique à partir des paramètres et des comptages conservés.

## Contrôles fonctionnels

Les tests de non-régression 3.7.0 à 3.7.4, l’audit C++ et Java, les changements de langue et les contrôles du Swipe réussissent. Les trois dispositions totalisent 16 716 corrections et 13 284 textes préservés. Les 3 000 scénarios de saisie mixte réussissent. Sur ordinateur, les 10 000 tracés du test du filtre retrouvent les mêmes classements que le calcul de référence.

Sur 1 000 phrases ASCII par langue, le nombre de textes modifiés reste de 67 en français, 38 en anglais, 394 en turc, 50 en allemand, 76 en espagnol et 100 en italien. Ces résultats incluent les accents rétablis. Ils ne mesurent pas un taux de surcorrection.

Les 29 contrôles du système de mise à jour réussissent avec des paquets de test. L’installation sur le P26 s’est faite par ADB. Il n’y a pas eu de téléchargement de la 3.7.4 depuis une publication GitHub.

## Frappe dans le clavier installé et état final

Le P26 sous Android 17 et LineageOS 24.0 avait déjà la 3.7.4. L’installation par-dessus l’existant conserve la version, le certificat et les données de l’application. Une première passe a servi à la mise au point. Le tableau reprend uniquement les seize groupes rejoués depuis le début sur le dernier APK signé.

Un champ de test dédié bloque l’apprentissage et intercepte les actions Envoyer et Rechercher. Chaque scénario vérifie le texte final, y compris les espaces et les retours à la ligne. Les appuis et relâchements sont injectés dans la méthode de saisie Android.

| Langues | Scénarios exacts | Appuis injectés |
|---|---:|---:|
| Français | 72/72 | 1 397 |
| Français et anglais | 216/216 | 4 254 |
| Turc | 300/300 | 7 595 |
| Allemand | 300/300 | 6 630 |
| Espagnol | 300/300 | 6 943 |
| Italien | 300/300 | 6 560 |
| Chinois | 4/4 | 34 |
| Japonais | 4/4 | 39 |
| Coréen | 4/4 | 38 |
| **Total** | **1 500/1 500** | **33 490** |

Les quatre cas par écriture asiatique constituent un contrôle de composition limité. Ces essais ne mesurent ni la frappe mécanique, ni les gestes humains sur le capteur, ni la latence de l’écran. Ils ne permettent pas de conclure à une qualité équivalente à celle de SwiftKey ou de BB10.

Le français seul et la disposition QWERTZ ont été rétablis. TouchSuite est le clavier sélectionné, la barre du clavier physique est activée et le service tactile est actif. Les trois applications temporaires ont été retirées. Aucun module de démarrage automatique n’a été installé. Un redémarrage peut nécessiter la relance du service tactile.

| Fichier vérifié sur l’appareil | SHA-256 |
|---|---|
| P26TouchSuite.apk | `c2e2b1e2bf0e008742a254e067946fa5797d647d1224be20a57c6474b3919847` |
| p26-touchd | `8cb6f4f37e1323f4452b2919d81daf624a216850dca987c2436c24cafe0f1d79` |

## Décision de publication

La commande `python3 tests/gate374.py audit/v374-final --compare` rend un code non nul. Les neuf seuils individuels et les cinq baisses sur les lots complémentaires bloquent la publication. Le seuil des requêtes courtes, les quatre grandes séries, le calcul du prochain mot, le Swipe, les chargements, la taille et la frappe automatisée passent leurs contrôles. Les résultats détaillés sont conservés localement dans `audit/v374-final`.
