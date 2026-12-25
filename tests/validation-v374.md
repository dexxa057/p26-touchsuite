# P26 TouchSuite 3.7.4 · Génération neuronale de nouvelles suggestions

**La [v3.7.4](https://github.com/dexxa057/p26-touchsuite/releases/tag/v3.7.4) atteint trois des neuf objectifs de prédiction.** Les trois suggestions contiennent la suite attendue **3 308 fois sur 8 664 (38,18 %)**, contre 3 296 auparavant. Le premier choix reste correct 2 121 fois. L’italien atteint désormais sa cible. Il manque encore 161 réponses correctes dans les six langues sous leur seuil, sans compter les éventuelles pertes.

[Construction précédente](validation-sequence-v374.md) · [Données et modèles](models-v374.md) · [Protocole sur P26](device/README.md) · [Contrôle de publication](gate374.py)

## Prédiction par langue

La comparaison porte sur les APK `81aba76c` et `a57e02cb`, version Android 3.7.4, code 19. Le premier choix occupe le centre de la barre. Le trio est celui affiché après les règles du clavier. La personnalisation et les expressions sont désactivées. Le comptage ignore la casse. Les unités sont les mots pour les six langues latines, les caractères pour le chinois et le japonais et les blocs délimités par des espaces pour le coréen. Les objectifs s’appliquent en langue seule.

| Langue | Essais | Dans les douze avant → après | Premier choix | Trio avant → après | Taux | Cible | Manque |
|---|---:|---:|---:|---:|---:|---:|---:|
| Français | 1 000 | 521 → 521 | 214 | 346 → 346 | 34,60 % | 38 % | 34 |
| Anglais | 1 000 | 541 → 543 | 230 | 369 → 371 | 37,10 % | 42 % | 49 |
| Turc | 1 000 | 342 → 344 | 146 | 244 → 246 | 24,60 % | 28 % | 34 |
| Allemand | 1 000 | 503 → 503 | 235 | 353 → 353 | **35,30 %** | 35 % | 0 |
| Espagnol | 1 000 | 547 → 547 | 225 | 383 → 383 | **38,30 %** | 38 % | 0 |
| Italien | 1 000 | 519 → 522 | 208 | 356 → 360 | **36,00 %** | 36 % | 0 |
| Chinois | 1 000 | 596 → 600 | 309 | 463 → 466 | 46,60 % | 48 % | 14 |
| Coréen | 664 | 161 → 161 | 72 | 114 → 114 | 17,17 % | 20 % | 19 |
| Japonais | 1 000 | 783 → 784 | 482 | 668 → 669 | 66,90 % | 68 % | 11 |
| **Total** | **8 664** | **4 513 → 4 525** | **2 121** | **3 296 → 3 308** | **38,18 %** | | **161** |

En mode bilingue, le trio passe de 3 274 à 3 286 réussites sur les mêmes 8 664 cas. Avec les neuf langues activées, il passe de 3 218 à 3 230. Les premiers choix restent à 2 108 et 2 077 respectivement.

## Ce que le réseau ajoute

Le réseau récurrent GR74 conserve ses poids. Il peut maintenant calculer un score pour les 1 535 formes connues de la langue, au-delà des douze proposées par les tables. Le [générateur](../android/src/com/zinwa/p26touch/SequenceModel.java) écarte la classe inconnue, combine les scores avec les observations disponibles et garde au plus une nouvelle forme. Il protège les deux premiers rangs et maintient douze formes distinctes. Les prédictions restent locales. Aucun texte personnel du P26 ne sert à préparer le modèle.

Le [diagnostic](proposals374.py) distingue le calcul complet du réseau, l’admission dans les douze et le résultat à l’écran. Une nouvelle forme est une proposition absente de la liste de la requête concernée. La colonne « hors vocabulaire » compte les réponses attendues sans classe connue dans la langue.

| Langue | Projections | Formes ajoutées | Visibles | Ajouts justes dans les douze | Ajouts justes visibles | Hors vocabulaire | Gain potentiel brut* |
|---|---:|---:|---:|---:|---:|---:|---:|
| Français | 52 | 6 | 1 | 0 | 0 | 192 | 31 |
| Anglais | 69 | 14 | 5 | 2 | 2 | 142 | 23 |
| Turc | 277 | 55 | 7 | 2 | 2 | 432 | 11 |
| Allemand | 58 | 7 | 1 | 0 | 0 | 225 | 18 |
| Espagnol | 71 | 2 | 0 | 0 | 0 | 219 | 19 |
| Italien | 67 | 19 | 11 | 3 | 3 | 229 | 19 |
| Chinois | 26 | 12 | 6 | 4 | 2 | 52 | 30 |
| Coréen | 5 | 0 | 0 | 0 | 0 | 351 | 23 |
| Japonais | 31 | 8 | 3 | 1 | 0 | 6 | 13 |
| **Total** | **656** | **123** | **34** | **12** | **9** | **1 848** | **187** |

\* Après chaque prédiction réelle, le banc calcule séparément les douze meilleures sorties brutes du réseau, sans pondération contextuelle supplémentaire. Il compte celles qui récupéreraient la cible absente de l’ancienne liste. Les douze sorties brutes contiennent 3 667 réponses justes. Leur union avec l’ancienne liste en contient 4 700, avec jusqu’à 24 candidats. Cette expérience ne mesure pas la qualité du trio affiché.

**Les douze gains visibles se décomposent en neuf nouvelles formes correctes et trois réponses déjà présentes parmi les douze.** Aucune réponse juste n’a été perdue sur la série principale. Les trois bonnes réponses ajoutées aux douze qui n’atteignent pas l’écran sont deux cas chinois et un japonais.

En français, anglais et turc, même une sélection parfaite des seules réponses supplémentaires de la projection brute ne couvrirait pas les écarts initiaux de 34, 51 et 36. Il reste aussi des réponses récupérables par le classement des candidats déjà disponibles. En coréen, le modèle n’a proposé aucune nouvelle forme sur la série principale et 351 des 664 réponses sont hors de son vocabulaire. Il peut néanmoins intervenir dans les autres séries. Ces résultats ne démontrent ni l’impossibilité des neuf objectifs ni une parité avec SwiftKey ou BB10.

## Comparaisons sur les mêmes positions

Les [onze séries historiques](paired374.py) totalisent 393 347 positions. Face à `81aba76c`, chaque couple langue et série conserve ou améliore le nombre de premiers choix et de trios corrects. Le contenu des douze récupère 183 réponses et en perd 23, pour un gain net de 160. Le trio gagne 137 réponses et en perd 27, pour un gain net de 110. Le premier choix reste juste ou faux aux mêmes positions.

| Série | Positions | Premiers choix corrects | Trio avant → après | Gains | Pertes |
|---|---:|---:|---:|---:|---:|
| Principale | 8 664 | 2 121 | 3 296 → 3 308 | 12 | 0 |
| Requêtes MASSIVE historiques | 911 | 265 | 386 → 386 | 0 | 0 |
| Discussions OASST2 historiques | 778 | 133 | 231 → 231 | 0 | 0 |
| Autres requêtes | 22 606 | 6 288 | 9 390 → 9 401 | 12 | 1 |
| Questions coréennes | 323 | 10 | 25 → 26 | 1 | 0 |
| Discussions courtes | 42 | 5 | 13 → 13 | 0 | 0 |
| Discussions longues | 23 | 3 | 7 → 7 | 0 | 0 |
| Série 1 | 90 000 | 15 996 | 25 237 → 25 257 | 26 | 6 |
| Série 2 | 90 000 | 14 441 | 23 373 → 23 402 | 37 | 8 |
| Série 3 | 90 000 | 13 817 | 22 573 → 22 586 | 21 | 8 |
| Série 4 | 90 000 | 13 706 | 22 269 → 22 293 | 28 | 4 |
| **Total** | **393 347** | **66 785** | **106 800 → 106 910** | **137** | **27** |

Sur les 4 949 cas latins de [complétion](prefix374.py), le trio avant la première lettre passe de 1 382 à 1 389 réussites. Après une puis deux lettres, les scores restent à 2 238 et 2 590. Les premiers choix restent à 852, 1 723 et 2 097. Les trente changements de langue simulés sont détectés dès le premier mot.

### Vérifications complémentaires

Le [test des variantes](recurrent374.py) désactive uniquement la nouvelle génération, en conservant le reclassement GR74. Ses scores de référence reproduisent la construction antérieure. Les quatre séries ci-dessous conservent leurs scores de premier choix. Aucun total par langue ne baisse face à `81aba76c`.

| Série | Positions | Avant GR74 | GR74 seul | Avec génération |
|---|---:|---:|---:|---:|
| Aya, tirage restreint | 490 | 139 | 139 | 140 |
| Aya, tirage complémentaire | 10 863 | 3 192 | 3 199 | 3 201 |
| Phrases courtes | 37 954 | 13 605 | 13 608 | 13 636 |
| Phrases longues | 48 737 | 16 203 | 16 212 | 16 248 |

Sur les phrases courtes, l’anglais retrouve ses 1 858 trios corrects sur 5 000. Le chinois reste à 1 189 sur 2 973, deux de moins qu’avant GR74. Les résultats des 30 895 positions de calibration et de certaines séries historiques ont servi au choix des variantes et des seuils. Ces contrôles sont utiles pour déceler des régressions et ne suffisent pas à mesurer la généralisation à de nouveaux messages.

### Quelle part du gain vient du réseau ?

Le [test d’isolement](holdout_outputs374.py) compare quatre configurations. Toutes conservent le reclassement de la construction précédente. La colonne « réseau seul » désactive les observations OB74 pour la nouvelle étape. Le témoin « scores égaux » conserve OB74 et donne le même score neuronal à toutes les sorties de cette étape. Les valeurs sont des nombres de trios justes.

| Série | Positions | Sans génération | Réseau seul | Scores égaux avec OB74 | Système complet |
|---|---:|---:|---:|---:|---:|
| Principale | 8 664 | 3 296 | 3 296 | 3 308 | 3 308 |
| Autres contextes OpenAssistant | 58 425 | 17 218 | 17 218 | 17 231 | 17 227 |
| Autres contextes Aya | 9 662 | 2 709 | 2 709 | 2 711 | 2 711 |

**Le réseau seul peut introduire des candidats, mais aucun gain visible ne peut lui être attribué sur la série principale.** Sans OB74, il introduit 75 formes dans les douze. Elles restent au dernier rang et aucune ne correspond à la cible. Avec les observations de contexte et les scores neuronaux neutralisés, le total rejoint déjà 3 308. Le réseau complet obtient même quatre réussites de moins que ce témoin sur les autres contextes OpenAssistant. Ces différences concernent la nouvelle projection et ne mesurent pas la valeur du reclassement antérieur.

Les 68 087 positions supplémentaires ont été choisies après construction de l’APK. Les contextes des essais antérieurs et les phrases d’entraînement de la langue sont exclus. Une autre position d’une même phrase ou des formulations voisines peuvent subsister. Les contextes sont très inégalement répartis. OpenAssistant fournit ici 35 709 cas anglais, 18 turcs et un seul coréen. La version complète gagne neuf réponses sur OpenAssistant et deux sur Aya par rapport au reclassement seul. Aucune langue ne recule en nombre de trios face à ce dernier sur ces deux séries. L’ampleur du gain et la composition des échantillons invitent à rester prudent.

## Construction et intégrité

L’APK signé occupe **39 968 234 octets**, soit 39,97 Mo en unités décimales et 110 724 octets de plus que `81aba76c`. La marge sous 40 Mo est de 31 766 octets. Les deux nouveaux index occupent 119 382 et 1 617 540 octets. Le rangement en colonnes SC74 économise 1 631 880 octets sur les 45 tables de l’APK précédent. Les index ont été régénérés à l’identique à partir des données publiques. Le [contrôle de séparation](split374.py) reproduit les positions historiques et vérifie aussi la provenance des ajouts de dialogues.

La [vérification des sorties](outputs374.py) parcourt les 294 000 associations, les répertoires invalides, les formes corrompues, la classe inconnue, les égalités, le repli sans observations et le maintien des choix en saisie partielle. Elle compare aussi le chargement direct et le chargement parallèle avec un et cinq lecteurs dans les neuf langues. La vérification [PyTorch contre Java](sequence374.py) couvre les 13 815 formes connues et les huit longueurs de contexte. Les 110 592 scores de la projection complète présentent un écart absolu maximal inférieur à 0,000004. Le [test ARM64](sections374.py) exige que les 45 tables restaurées sur le P26 correspondent aux fichiers sources. Les 884 736 scores de sortie ARM64 diffèrent de Java de moins de 0,000005 au maximum. Le test vérifie aussi 6 912 scores de reclassement sur le P26, et 864 sur ordinateur. Le seuil numérique est de 0,0002. Le DEX, les index et la bibliothèque ARM64 de l’application de mesure isolée correspondent à ceux de l’APK signé.

### Temps de prédiction sur le P26

Les intervalles donnent le minimum et le maximum des 95ᵉ centiles par langue. Le calcul du vocabulaire complet est sélectif. Ces mesures n’impliquent pas que chaque requête dure moins de 0,5 ms.

| Passage | Langue seule | Neuf langues activées |
|---|---:|---:|
| 3.7.4 avec génération, première passe | 0,295 à 0,362 ms | 0,308 à 0,438 ms |
| 3.7.4 précédente | 0,274 à 0,324 ms | 0,282 à 0,403 ms |
| 3.7.3 | 0,521 à 0,749 ms | 0,526 à 0,848 ms |
| 3.7.4 avec génération, deuxième passe | 0,301 à 0,355 ms | 0,309 à 0,442 ms |

Le temps de prédiction augmente par rapport à la construction précédente. Le maximum observé de ces 95ᵉ centiles passe de 0,403 à 0,442 ms avec les neuf langues. La prédiction en langue seule et avec les neuf langues actives reproduit les décomptes de la machine virtuelle Java pour chacune des neuf langues.

### Swipe

Le [banc Android](device/bench/measure374.sh) réchauffe le décodeur sur soixante passages puis chronomètre deux cents passages sur le tracé fixe. Les colonnes de répétitions donnent la médiane des médianes de six essais par APK. Le passage principal est distinct et reste soumis à sa propre limite.

| Langues actives | 3.7.3 répétée | 3.7.4 répétée | 3.7.4 principale | Seuil |
|---|---:|---:|---:|---:|
| Français | 136,0 µs | 93,8 µs | **100 µs** | < 100 µs |
| Français et anglais | 163,3 µs | 109,7 µs | 90 µs | < 200 µs |
| Six langues latines | 312,8 µs | 159,4 µs | 160 µs | < 600 µs |
| Neuf langues | 520,7 µs | 316,9 µs | 315 µs | < 500 µs |

**Le tracé fixe en français échoue au contrôle principal.** Le banc donne 0,100 ms à sa précision d’affichage. La limite est strictement inférieure à 0,100 ms. Les six mesures répétées vont de 87,62 à 100,39 µs. Cinq passent sous le seuil. Leur médiane favorable ne remplace pas le résultat principal.

Sur les 10 800 gestes synthétiques, les deux versions obtiennent 9 505 premiers choix et 10 439 trios corrects. En tenant compte de la chronologie, elles obtiennent 9 478 premiers choix et 10 432 trios.

| Langue | Premier choix sur 1 200 | Trio | Trio avec chronologie | 95ᵉ centile des gestes 3.7.3 → 3.7.4 |
|---|---:|---:|---:|---:|
| Français | 1 085 | 1 196 | 1 195 | 297 → 186 µs |
| Anglais | 1 160 | 1 200 | 1 200 | 257 → 162 µs |
| Turc | 1 147 | 1 199 | 1 199 | 230 → 135 µs |
| Allemand | 1 166 | 1 199 | 1 199 | 267 → 163 µs |
| Espagnol | 1 157 | 1 200 | 1 200 | 244 → 145 µs |
| Italien | 1 149 | 1 200 | 1 200 | 232 → 142 µs |
| Chinois | 899 | 1 099 | 1 099 | 212 → 117 µs |
| Coréen | 1 133 | 1 195 | 1 195 | 253 → 148 µs |
| Japonais | 609 | 951 | 945 | 206 → 112 µs |

### Comparaison française dans la même session

Le [test français](device/bench/french374.sh) alterne les deux APK 3.7.4 sur 36 passages. Le tableau donne la médiane des six valeurs de chaque indicateur par APK. Les deux versions retrouvent 1 085 premiers choix et 1 196 trios justes sur les mêmes 1 200 gestes à chaque passage. Avec la chronologie, les scores restent à 1 075 et 1 195.

| Français seul | `81aba76c` | `a57e02cb` |
|---|---:|---:|
| Tracé fixe, médiane | 96,19 µs | 95,20 µs |
| Tracé fixe, 95ᵉ centile | 164,66 µs | 164,16 µs |
| Gestes variés, médiane | 82 µs | 83 µs |
| Gestes variés, 95ᵉ centile | 184,5 µs | 186 µs |
| Prédiction du mot suivant, 95ᵉ centile | 288 µs | 319 µs |

Les petits écarts de temps du Swipe changent de sens selon le tracé. Six passages séparés du protocole principal sur l’APK actuel donnent 90, 99, 99, 100, 93 et 100 µs, soit 99 µs en médiane. Cette dispersion ne permet pas de garantir une médiane strictement inférieure à 100 µs à chaque passage.

### Chargement et mémoire

Le premier essai avec projection complète à chaque requête a atteint 0,501 ms au 95ᵉ centile en français avec les neuf langues actives, au-dessus du seuil de 0,5 ms. La version retenue déclenche la projection de façon sélective. Un premier APK sélectif, `9da38d7d`, atteignait 88 ms au 95ᵉ centile pour la première liste avec cache. La version installée `a57e02cb` lit les tables de la langue principale en parallèle et prépare l’index public du Swipe pendant le chargement des langues secondaires. Les fichiers de modèles sont identiques entre ces deux essais.

| Neuf langues, 30 mesures par état | Médiane | 95ᵉ centile | Maximum |
|---|---:|---:|---:|
| Première liste sans cache | 47 ms | 54 ms | 57 ms |
| Chargement complet sans cache | 335,5 ms | 344 ms | 347 ms |
| Première liste avec cache | 52 ms | 61 ms | 61 ms |
| Chargement complet avec cache | 280 ms | 291 ms | 291 ms |

La première liste peut provenir de la seule langue principale. Le chargement complet inclut les dictionnaires et le Swipe. Les dix rendus du bandeau de suggestions ont pris de 65 à 81 ms depuis le début du chargement. Le cache des trajectoires publiques occupe 18 143 944 octets. Les contrôles de corruption, de changement de disposition, de changement de langues et de réutilisation sont passés.

La comparaison alterne les deux APK dans l’ordre précédent, actuel, actuel, précédent. Elle comprend **64 démarrages supplémentaires** et deux relevés de mémoire par APK. Les nombres du tableau sont les médianes de seize essais par version et par état.

| Indicateur | `81aba76c` | `a57e02cb` |
|---|---:|---:|
| Première liste sans cache | 58 ms | 51,5 ms |
| Première liste avec cache | 60 ms | 52 ms |
| Chargement complet sans cache | 342,5 ms | 340 ms |
| Chargement complet avec cache | 285,5 ms | 282,5 ms |
| Premier Swipe sans cache | 8,05 ms | 8,23 ms |
| Premier Swipe avec cache | 9,88 ms | 11,14 ms |
| Mémoire du tas Java | 85 Mio | 85 Mio |

La première invocation du Swipe coûte davantage dans cette série, avant les mesures à chaud. Le tas exclut notamment les mappages natifs. Il ne représente pas la mémoire totale du processus.

## Vérifications fonctionnelles

Les 20 séries d’évaluation et 18 séries de contrôles fonctionnels sur ordinateur sont terminées. Les contrôles de version 3.7.0 à 3.7.4 et l’audit Java et C++ sont passés. Les trois dispositions cumulent 16 716 corrections et 13 284 textes préservés sur 30 000 cas attendus. Les 3 000 scénarios de saisie mixte sont conformes. Les tests de mode privé, d’annulation et d’effacement ont réussi. L’outil de mise à jour intégré passe ses 29 contrôles dans une application de test.

Sur 1 000 phrases naturelles ASCII par langue, le clavier modifie 67 phrases en français, 38 en anglais, 394 en turc, 50 en allemand, 76 en espagnol et 100 en italien. Ces résultats sont identiques à la référence et incluent la restitution des accents. Ils ne mesurent pas directement les surcorrections.

Le [test exhaustif du Swipe](swipe.py) sur ordinateur reproduit 10 000 listes sur 10 000. Sur le P26, les 30 000 comparaisons entre le classement ARM64 et Java sont identiques. Les trois dispositions retrouvent les mêmes 268 076 entrées du lexique. Les 54 000 relectures des gestes après une touche physique comprennent les rejets du service tactile. La cible figure dans les trois propositions 10 327 fois à 500 ms et 10 312 fois aux intervalles de 50, 100, 200 et 300 ms. Les flux d’entrée et les décisions du service sont identiques à ceux des essais précédents.

### Frappe sur le clavier installé

L’application de validation adresse des événements de touche au clavier actif dans un éditeur dédié. Elle compare le texte obtenu à la chaîne attendue, espaces et retours à la ligne compris. Le résultat est identique sur les deux passages des APK `9da38d7d` et `a57e02cb`, y compris les décomptes de touches, d’insertions et de suppressions.

| Configuration | Scénarios réussis | Touches simulées |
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
| **Total par passage** | **1 500/1 500** | **33 490** |

En chinois, japonais et coréen, la saisie se limite à quatre vérifications de composition par langue. Les gestes d’un pouce, la mécanique des touches et la latence de l’écran restent hors de ce protocole.

Après les essais, le français seul, la disposition QWERTZ et le réglage de veille initial ont été rétablis. Les trois applications temporaires ont été retirées. L’empreinte de l’APK installé correspond à celle du fichier local. Le certificat de signature, le clavier par défaut et le binaire du service tactile sont inchangés. Le service a conservé le même processus.

## Décision de publication

La commande `python3 tests/gate374.py audit/v374-primary --compare --generation --context --learning --sequence --outputs` renvoie le code 1. Elle compte **305 contrôles réussis et 10 en échec**.

- Les six objectifs de prédiction manqués concernent le français, l’anglais, le turc, le chinois, le coréen et le japonais.
- La médiane du passage principal de Swipe français atteint 100 µs, pour un objectif strictement inférieur à 100 µs.
- Deux reculs du premier choix face à la [première construction 3.7.4](validation-initiale-v374.md) persistent. Les discussions allemandes passent de 5 à 3 réussites sur 40. Les discussions longues espagnoles passent de 1 à 0 sur 3.
- Le trio sur les phrases courtes chinoises reste inférieur de deux réponses à la [construction antérieure à GR74](validation-learning-v374.md), avec 1 189 contre 1 191 sur 2 973.

La version est publiée avec ces dix limites connues. L’APK signé est identique à celui qui a été testé sur le P26. Les relevés du téléphone, les sorties des variantes et l’APK signé sont conservés localement dans `audit/v374-primary`. Les résultats d’exploration dans `audit/v374-neural` et `audit/v374-outputs` restent séparés de la validation de l’APK final.

| Fichier | SHA-256 |
|---|---|
| P26TouchSuite.apk | `a57e02cb187e3e8bc43d8bcaffb7f0a4ead51b5c0e7407281de9edd29763661a` |
| sequence.idx | `659a143124cf1e08f6626cbbe5bacdfd40f1645917c47d9b2d1e181d293198fa` |
| outputs.idx | `b1222d2080f0cc1f796b7e1275f7ecdaa9cad90f3a3649f6a3050450896a8192` |
| output_bias.idx | `b5154822fb7f6358e2bdbce052ac05c5f7da1b7c2cc2f0c50652bb9e07395c95` |
| p26-touchd | `8cb6f4f37e1323f4452b2919d81daf624a216850dca987c2436c24cafe0f1d79` |
