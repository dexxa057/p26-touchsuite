# P26 TouchSuite 3.7.4 · Première mesure avant reclassement

Archive de la première construction locale. Les chiffres ci-dessous concernent l’APK dont l’empreinte commence par `d6509382`. Consulter la [validation du classement à douze candidats](validation-classement-v374.md) pour la construction installée ensuite.

**Décision de publication — bloquée.** Le code Android 19 est installé sur le P26. [Le contrôle numérique](gate374.py) signale treize échecs. Les neuf langues progressent sur la prédiction du prochain mot, mais chacune reste sous sa cible. Il manque dix réponses sur les 911 requêtes courtes. Le trio recule sur chacune des trois séries historiques de 90 000 positions. Aucun envoi, tag ou paquet de mise à jour 3.7.4 n’a été publié sur GitHub.

Comparaison avec la [v3.7.3](validation-v373.md), révision `3c5cc7c`. Les résultats distinguent les mesures de l’IME Android installé, les essais du DEX dans un processus de test sur le même P26 et les simulations sur ordinateur. Les gestes sont synthétiques. Le protocole ne mesure ni la vitesse au pouce, ni la latence physique de l’écran, ni la qualité relative à SwiftKey ou BB10.

## Huit chantiers intégrés

| Travail | Ce que contient la construction |
|---|---|
| Contexte | Neuf réseaux hors ligne, cinq unités de contexte, deux terminaisons et des transitions observées de longueur variable. |
| Conversations et requêtes | Entraînement séparé des essais, complément coréen, contrôles sur des requêtes et des discussions réservées. |
| Morphologie, écritures et préfixes | Radicaux en turc et coréen, continuité des caractères en chinois et japonais, formes de pluriel en français et anglais, prédiction après une ou deux lettres. |
| Langues et historique personnel | Prédiction en langue seule, en paire et à neuf langues. Refus répétés, profil local, mode privé et effacement contrôlés. |
| Taille, vitesse et chargement | Poids sur quatre et huit bits, lecture à la demande, calcul ARM64 et repli Java, réutilisation des trajectoires en cache. |
| Swipe | Regroupement des lettres de départ en une passe native, filtrage conservateur et cache borné de suites issues du dictionnaire public. |
| Enchaînement touche et Swipe | Conservation de l’origine et du temps dès les premiers points. Durant la protection de 360 ms, le parcours et la confiance du décodeur conditionnent l’acceptation. |
| Affichage et intégrité de la saisie | Aperçus en arrière-plan avec file bornée. Le résultat final est prioritaire. Le clavier vérifie le champ, le curseur, le préfixe et le contexte avant insertion. |

[Modèles, sources et reproduction](models-v374.md) · [Banc Android](device/README.md) · [Tests de la 3.7.4](Release374.java)

## Prédiction du prochain mot

Le premier choix est la colonne centrale. Le trio réussit si l’un des trois textes égale la cible sans tenir compte de la casse. Les expressions et l’historique personnel sont désactivés. L’unité attendue est le mot pour les six langues latines, le caractère pour ZH et JA et le bloc séparé par des espaces pour KO. Chaque version reçoit le même historique disponible, y compris pour les caractères. La JVM et les deux passages du DEX de la 3.7.4 donnent les mêmes comptes par langue.

| Langue | Essais | Premier choix 3.7.4 | Trio 3.7.3 | Trio 3.7.4 | Taux | Cible | Manque | Cible dans les six candidats ou le trio |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| Français | 1 000 | 191 | 300 | 328 | 32,80 % | 38 % | 52 | 418 |
| Anglais | 1 000 | 208 | 320 | 334 | 33,40 % | 42 % | 86 | 428 |
| Turc | 1 000 | 142 | 200 | 224 | 22,40 % | 28 % | 56 | 290 |
| Allemand | 1 000 | 217 | 283 | 328 | 32,80 % | 35 % | 22 | 405 |
| Espagnol | 1 000 | 211 | 312 | 355 | 35,50 % | 38 % | 25 | 456 |
| Italien | 1 000 | 193 | 286 | 334 | 33,40 % | 36 % | 26 | 419 |
| Chinois | 1 000 | 306 | 393 | 455 | 45,50 % | 48 % | 25 | 539 |
| Coréen | 664 | 65 | 63 | 109 | 16,42 % | 20 % | 24 | 129 |
| Japonais | 1 000 | 461 | 595 | 651 | 65,10 % | 68 % | 29 | 731 |
| **Total** | **8 664** | **1 994** | **2 752** | **3 118** | **35,99 %** | | **345** | **3 815** |

Le premier choix gagne 294 réponses et le trio 366. La cible est absente des six candidats et du trio dans 4 849 cas. Dans 697 autres, elle est disponible sans être affichée. En coréen, les 129 cibles accessibles restent sous les 133 nécessaires, même avec un classement parfait. En anglais, atteindre 420 exigerait de récupérer 86 des 94 cibles disponibles écartées.

Un [diagnostic à douze candidats](eval373.py) effectué dans une copie de test du décodeur retrouve **4 428 cibles**, soit 613 de plus, dont 160 en coréen et 524 en anglais. Le trio affiché reste inchangé à 3 118. Cette expérience établit que le modèle contient davantage de bonnes réponses que les six premières. Elle ne démontre pas qu’un reclassement saura les reconnaître. Le test décisif serait de comparer un classement des douze formes entraîné sur des corpus équilibrés au classement actuel, en gardant les trois séries de contrôle et les neuf seuils inchangés.

### Avec plusieurs langues et pendant la frappe

| Protocole | Positions | Premier choix 3.7.3 → 3.7.4 | Trio 3.7.3 → 3.7.4 |
|---|---:|---:|---:|
| Une langue | 8 664 | 1 700 → 1 994 | 2 752 → 3 118 |
| Une paire, sur ordinateur | 8 664 | 1 693 → 1 981 | 2 724 → 3 096 |
| Neuf langues actives, P26 | 8 664 | 1 675 → 1 956 | 2 675 → 3 046 |
| Sans lettre, sous-ensemble latin | 4 949 | 647 → 747 | 1 117 → 1 250 |
| Une lettre | 4 949 | 1 246 → 1 641 | 1 653 → 2 185 |
| Deux lettres | 4 949 | 1 574 → 2 046 | 2 136 → 2 546 |

Les essais de préfixe retiennent les mots nécessitant au moins trois lettres physiques. Les paires associent chaque langue à l’anglais et l’anglais au français. L’écriture est sélectionnée explicitement pour ZH, KO et JA. Les 30 transitions entre amorces latines reconnaissables changent de langue dès le premier mot dans les deux versions. Ce petit contrôle n’évalue pas les mots ambigus.

Le test de mémorisation présente trois fois les exemples avant de les rejouer. Il retrouve 910/911 requêtes et 765/778 échanges. Les prédictions privées restent inchangées et les listes de départ reviennent après effacement du profil de test. Ces chiffres décrivent le rappel d’exemples appris.

### Autres données de contrôle

| Série | Positions | Premier choix 3.7.3 → 3.7.4 | Trio 3.7.3 → 3.7.4 | Écart du trio |
|---|---:|---:|---:|---:|
| Requêtes MASSIVE historiques | 911 | 142 → 229 | 246 → 355 | +109, seuil de 365 manqué |
| Discussions OASST2 historiques | 778 | 117 → 121 | 199 → 205 | +6 |
| Série 3.7.1 | 90 000 | 12 935 → 13 495 | 22 145 → 21 922 | −223 |
| Série 3.7.2 | 90 000 | 12 045 → 12 058 | 21 194 → 20 354 | −840 |
| Série 3.7.3 | 90 000 | 11 880 → 12 067 | 20 783 → 20 148 | −635 |
| Dont Tatoeba | 30 000 | 4 840 → 5 820 | 8 448 → 9 627 | +1 179 |
| Dont Wikipédia | 60 000 | 7 040 → 6 247 | 12 335 → 10 521 | −1 814 |
| Nouvelles requêtes MASSIVE | 22 606 | 3 791 → 5 819 | 6 336 → 8 640 | +2 304 |
| Questions coréennes réservées | 323 | 1 → 9 | 7 → 25 | +18 |
| Nouvelles discussions courtes | 42 | 4 → 4 | 9 → 12 | +3 |
| Nouvelles discussions longues | 23 | 3 → 4 | 4 → 6 | +2 |

Les deux lignes « Dont » décomposent la série 3.7.3. Les trois grands jeux ont déjà servi aux versions précédentes. Les nouveaux lots ont été évalués après fixation des poids. Les demandes d’assistant vocal et les extraits encyclopédiques se comportent différemment. Le recul touche surtout le vocabulaire encyclopédique sur la dernière série. Les petits échantillons de discussion ne suffisent pas à établir un résultat dans neuf langues. Le lot historique de 778 échanges comprend 586 exemples anglais et aucun en turc, italien ou coréen.

## Temps de réponse sur le P26

Le temps de prédiction exclut la lecture du champ et le dessin. Avec une langue active, le premier passage donne une médiane de 0,134 à 0,143 ms et un p95 de 0,162 à 0,180 ms. La comparaison ci-dessous reprend les deux versions sur la même installation Android, après 60 requêtes de chauffe par langue. Chaque intervalle présente le plus petit et le plus grand p95 parmi les neuf langues.

| Mesure | 3.7.3 | 3.7.4 |
|---|---:|---:|
| Prochain mot, une langue | 0,530 à 0,750 ms | 0,170 à 0,198 ms |
| Prochain mot, neuf langues | 0,551 à 0,841 ms | 0,183 à 0,293 ms |
| Swipe, 1 200 tracés variés par langue | 0,208 à 0,323 ms | 0,132 à 0,231 ms |

### Swipe à chaud

Le calcul direct de la trajectoire de dix points est mesuré écran allumé. Les versions alternent en quatre blocs, 3.7.3 puis 3.7.4 deux fois et enfin 3.7.3. Chaque bloc répète trois fois les quatre configurations dans des processus neufs. Les 48 séries comprennent chacune 60 essais de chauffe et 200 essais mesurés. Les valeurs sont des médianes de six mesures par version et par configuration, en millisecondes.

| Langues | Médiane 3.7.3 | Médiane 3.7.4 | p95 3.7.3 | p95 3.7.4 | Cible de médiane |
|---|---:|---:|---:|---:|---:|
| Français | 0,126 | 0,067 | 0,278 | 0,119 | < 0,10 |
| Français et anglais | 0,171 | 0,097 | 0,303 | 0,165 | < 0,20 |
| Six langues latines | 0,372 | 0,233 | 0,479 | 0,300 | < 0,60 |
| Neuf langues | 0,559 | 0,410 | 0,658 | 0,510 | < 0,50 |

Le premier banc complet donne respectivement 0,099, 0,092, 0,199 et 0,377 ms en 3.7.4. Un contrôle français distinct a atteint 0,104 ms. La médiane respecte le seuil sans garantir que chaque essai y restera. À neuf langues, le p95 des séries répétées dépasse 0,50 ms.

La comparaison de 10 800 tracés donne les mêmes comptes par langue dans les deux versions, avec 9 505 premiers choix et 10 439 trios corrects. En tenant compte de la cadence, on obtient 9 478 et 10 432. Le japonais reste le plus difficile avec 945 trios sur 1 200 à cadence variable. Les 30 000 comparaisons entre le chemin ARM64 et le repli Java retrouvent le même ordre de réponses sur douze configurations.

Lorsque le dessin de la barre sur une image de 1 440 pixels en mémoire est inclus, le p95 français passe de 2,671 à 2,683 ms, le coréen de 3,227 à 2,810 ms et le japonais de 3,281 à 2,793 ms. En français, le gain de calcul ne réduit donc pas ici le temps total avec affichage en mémoire.

### Transition entre touche et geste

Le [test de routage](after_key374.py) fait passer 10 800 gestes synthétiques à cinq délais par le code C++ sur ordinateur, puis rejoue ses décisions sur le DEX du P26. Les rejets restent dans le dénominateur. Les 54 000 essais réutilisent les mêmes tracés.

| Délai | Trio correct sur 10 800 | Écart avec la référence |
|---|---:|---:|
| 500 ms | 10 327 | Référence |
| 300, 200, 100 et 50 ms, chacun | 10 312 | −15, soit −0,14 point |

Les tracés acceptés conservent leur début dans la simulation. À chaque délai protégé, les 162 effleurements de contrôle ne valident aucun Swipe. Le long trajet rectiligne de « pour » est accepté et le court crochet de contrôle est rejeté. Les essais de service couvrent aussi le changement de champ, de préfixe ou de contenu, l’annulation et les mots de passe. Ils ne mesurent pas la fréquence de contacts accidentels de deux pouces sur le capteur.

### Démarrage, mémoire et distribution

Le banc démarre un processus par essai et alterne 30 fois la suppression puis la réutilisation de son cache privé de trajectoires. Le cache système reste disponible. La mesure commence à la demande du moteur. Elle exclut le lancement du processus et la première image à l’écran. Le p95 est le rang 29 sur 30.

| Neuf langues | Médiane sans cache | p95 sans cache | Médiane avec cache | p95 avec cache |
|---|---:|---:|---:|---:|
| Première liste | 25,5 ms | 29 ms | 31 ms | 35 ms |
| Construction de l’index | 159 ms | 171 ms | 161 ms | 167 ms |
| Index des lectures | 10 ms | 11 ms | 11 ms | 12 ms |
| Trajectoires | 61 ms | 62 ms | 8 ms | 10 ms |
| **Moteur complet** | **262 ms** | **275 ms** | **216 ms** | **225 ms** |
| Premier Swipe après disponibilité | 3,731 ms | 11,233 ms | 3,449 ms | 13,565 ms |

Les 60 chargements restent sous 500 ms avec un maximum de 279 ms sans cache et 228 ms avec cache. Dix essais supplémentaires donnent 37 à 42 ms pour la première liste dessinée en mémoire et 4,958 à 13,788 ms pour le premier décodage avec dessin après disponibilité.

- L’APK passe de 39 035 328 à **39 367 844 octets**. Le cache occupe 18 143 944 octets. Sa reconstruction après altération, son invalidation après changement de disposition ou de langues et sa réutilisation ont été vérifiées.
- Le tas Java du banc atteint 45 Mio lors du passage complet. Une mesure distincte avec cache indique un PSS total de 77 356 Kio et un RSS de 181 248 Kio. Ces valeurs ponctuelles ne donnent pas un pic de consommation.
- Le banc compare les 268 076 entrées fusionnées entre les implémentations Java et native pour chacune des trois dispositions. Les entrées coïncident. Les dix-huit index de contexte et de prédiction ont été reconstruits à l’identique à partir des paramètres et des comptages conservés.

## Contrôles fonctionnels

Les tests de non-régression des versions 3.7.0 à 3.7.4, la vérification C++ et Java, les changements de langue, les saisies mixtes et les contrôles historiques du Swipe réussissent. Les trois dispositions totalisent 16 716 corrections et 13 284 textes préservés, complétés par 3 000 scénarios multilingues. Les 10 000 essais du filtre sur ordinateur concordent avec le parcours de référence.

Sur 1 000 phrases ASCII par langue, le nombre de textes modifiés est identique à la 3.7.3, avec 67 en français, 38 en anglais, 394 en turc, 50 en allemand, 76 en espagnol et 100 en italien. Le comptage inclut les accents rétablis. Il ne permet pas de déduire un taux de surcorrection.

Les 29 contrôles du système de mise à jour ont réussi sur des paquets de test. L’installation de la construction signée a été effectuée par ADB. Aucune mise à jour publique de bout en bout n’a été simulée depuis une publication GitHub.

## Installation et frappe sur le P26

L’appareil sous Android 17 et LineageOS 24.0 utilisait LatinIME et ne contenait plus TouchSuite lors du contrôle initial. L’APK porte le même certificat que la 3.7.3. Ce passage a donc testé une installation neuve. Le clavier système reste disponible. TouchSuite est sélectionné avec la barre de suggestions pour clavier physique activée. Le service tactile a été démarré par ADB. Aucun module de démarrage automatique n’a été installé. Après redémarrage, il peut être nécessaire de relancer le service.

Le champ de test dédié bloque l’apprentissage et intercepte les actions Envoyer et Rechercher. Chaque scénario compare le texte exact, espaces et retours à la ligne compris. L’injection des appuis et relâchements traverse la méthode de saisie Android. Les contacts mécaniques et la surface tactile physique ne sont pas actionnés.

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

Les quatre scénarios par écriture asiatique constituent un contrôle de composition limité. Les essais de prédiction et de Swipe utilisent des ensembles plus grands. En fin de test, le tableau de bord a confirmé le français seul et la disposition QWERTZ. Les trois applications temporaires ont été retirées. La version installée, le clavier virtuel du service et les deux empreintes SHA-256 ont été revérifiés.

| Élément installé | SHA-256 |
|---|---|
| P26TouchSuite.apk | `d6509382f062183b716ff6e76a86d52bca6a2e79bcd1404e17efaad65c98d76f` |
| p26-touchd | `8cb6f4f37e1323f4452b2919d81daf624a216850dca987c2436c24cafe0f1d79` |
