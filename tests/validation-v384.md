# P26 TouchSuite 3.8.4 · Validation sur le Zinwa P26

L’APK signée occupe **75 689 235 octets**. Elle porte le code Android 31. La comparaison de précision utilise la v3.8.3 publiée, commit `ac2117e`. La comparaison de vitesse utilise la v3.8.2, commit `356cb08`, mesurée à nouveau sur le même P26 déverrouillé. Ces tests ne comparent pas directement TouchSuite aux claviers commerciaux.

## Rechercher un emoji

Touchez 😊 puis 🔎 entre les flèches. Tapez un nom, un mot-clé ou un début de mot sur le clavier physique. Les neuf langues sont interrogées ensemble. **Entrée** choisit le premier résultat de la page. Pour choisir une variante, maintenez le doigt sur le résultat voulu. Faites défiler les pages horizontalement ou utilisez les flèches. **Retour** ou **×** annule la recherche. **ABC** revient à la frappe.

La requête est limitée à 48 caractères et disparaît à la sélection, à la fermeture ou au changement de champ. Entrée sans résultat et l’effacement à vide restent sans effet sur le message. L’index local de 57 053 clés associe noms et mots-clés Unicode CLDR 48, synonymes et lectures des dictionnaires du projet. Les formes latines de recherche en chinois, japonais et coréen dépendent des lectures disponibles. Les variantes dépendent des glyphes du téléphone.

## Les huit chantiers

1. **Messages et corpus.** Le [prétraitement](../scripts/dialogue_data384.py) segmente et déduplique 734 570 propositions de Tatoeba en complément des ressources de la v3.8.3. Les 108 [messages originaux](messages384.tsv) ont été rédigés après l’entraînement. Aucun ne correspond à une ligne complète du flux d’entraînement après retrait des espaces. Ils constituent un petit test de conversations simulées.
2. **Génération.** Le [modèle de sous-mots](../scripts/subword384.cpp) associe des fragments de début et de fin de mots, des fréquences et plusieurs longueurs de contexte. Le réseau à 16 unités est entraîné sur ordinateur. Le téléphone charge des lignes indexées et des scores sur huit bits. Les propositions restent limitées aux formes attestées et le calcul ne requiert aucun serveur.
3. **Langues.** Les candidats utilisent notamment les suffixes et radicaux, les paires de terminaisons turques, coréennes et allemandes et le contexte des formes accentuées. Le [test de lectures](validation-v384-readings.csv) est complété par un [test de mots en contexte](validation-v384-words.csv) pour les homophones chinois et japonais. Ce dernier donne 23 trios corrects sur 24 en chinois et 22 sur 24 en japonais dans les deux versions.
4. **Classement.** 459 386 exemples issus du lot d’apprentissage réservé au classement fournissent les réponses du modèle figé 3.8.3. Le [sélecteur](../android/src/com/zinwa/p26touch/SubwordModel.java) tient compte des gains et pertes observés sur ce lot, de la fréquence et de l’accord entre les sources. La récupération élargie du troisième choix est réservée aux deux profils anglais et au profil stable espagnol. Les autres profils conservent une sélection plus stricte. L’allemand conserve son classement sans préfixe. Les critères ont été sélectionnés avec les comparaisons historiques, qui ne constituent donc pas une mesure indépendante de généralisation.
5. **Session locale.** Annuler immédiatement un choix explicite peut le déplacer temporairement du centre pour le même contexte et la même saisie. Ce souvenir est limité à quatre validations, disparaît sur nouvelle sélection volontaire ou changement de champ et respecte la désactivation de l’apprentissage. Il complète les mécanismes de refus antérieurs.
6. **Trois emplacements.** Une complétion déjà au centre peut y rester si le préfixe s’allonge d’une lettre et si les deux complétions restent plausibles et de longueurs proches. Les corrections affichées et la saisie littérale sont protégées. Les contrôles unitaires couvrent la stabilité, l’annulation et l’isolation des champs.
7. **Swipe.** Les points d’arrêt sont indexés pendant le geste. Le filtre ARM64 parcourt les longueurs les plus probables en premier et élimine les formes hors limites en tenant compte des mots attendus dans le contexte. Lorsque la géométrie rééchantillonnée et les conditions du classement sont identiques, la prévisualisation et la validation peuvent partager les distances aux modèles publics en mémoire vive. Le moteur réévalue le contexte, les pauses et le trajet brut. Le test varié et celui avec contexte localisé complètent donc le rejeu historique.
8. **Emojis.** Le [générateur](../scripts/emoji_search384.py) crée un index compact de 1 086 533 octets avant compression. Il est lu à l’ouverture du panneau dans un fil séparé. La touche 🔎 prend la place du compteur de la palette. Le compteur reste visible pendant la recherche.

## Précision

La première place reste identique en nombre de succès. Le gain concerne surtout la présence de la réponse dans les trois propositions. Un gain net sur une série peut masquer des réponses individuelles perdues. Les tables fournissent ces deux comptes séparément lorsque le banc les produit.

| Épreuve | Positions par profil | Trio stable 3.8.3 → 3.8.4 | Trio hybride 3.8.3 → 3.8.4 |
|---|---:|---:|---:|
| [Contextes historiques](validation-v384-context.csv) | 733 152 | 215 414 → 215 533 | 216 018 → 216 064 |
| [MASSIVE test](validation-v384-test.csv) | 22 460 | 9 198 → 9 199 | 9 212 → 9 213 |
| [MASSIVE développement](validation-v384-dev.csv) | 15 773 | 6 628 → 6 628 | 6 635 → 6 635 |
| [Conversations courtes](validation-v384-conversations.csv) | 988 | 363 → 363 | 362 → 362 |

Dans les 462 groupes historiques, le profil stable trouve 135 réponses supplémentaires et en perd 16. L’hybride en gagne 57 et en perd 11. Les gains nets viennent de l’anglais et de l’espagnol. MASSIVE conserve 6 293 premiers choix corrects sur 22 460 positions. Les objectifs de +1 point au premier rang et +3 points dans le trio sont loin d’être atteints. En chinois et japonais, cette mesure porte sur des caractères.

Sur les [108 nouveaux messages](validation-v384-dialogues.csv), le profil stable économise 496 frappes sur 2 223 et l’hybride 495, comme en 3.8.3. Les [72 messages précédents](validation-v384-messages.csv) restent à 443 et 444 frappes économisées sur 1 426. La simulation compte une sélection comme une frappe, omet la ponctuation et utilise le coût de la lecture connue pour les écritures asiatiques.

### Résultats par langue

Les gains nets du trio comparent la 3.8.4 à la 3.8.3 sur les contextes historiques. Les deux colonnes de droite donnent le nombre de succès sur 1 200 tracés simulés par langue, sans minutage. Les 1 200 essais avec minutage figurent dans [le détail du Swipe](validation-v384-swipe.csv).

| Langue | Positions par profil | Gain net stable | Gain net hybride | Swipe au premier rang | Swipe dans le trio |
|---|---:|---:|---:|---:|---:|
| Français | 76 668 | 0 | 0 | 1 121 | 1 198 |
| Anglais | 121 422 | +46 | +46 | 1 173 | 1 200 |
| Turc | 70 855 | 0 | 0 | 1 190 | 1 200 |
| Allemand | 80 704 | 0 | 0 | 1 190 | 1 200 |
| Espagnol | 91 151 | +73 | 0 | 1 180 | 1 200 |
| Italien | 70 618 | 0 | 0 | 1 178 | 1 200 |
| Chinois | 75 927 | 0 | 0 | 962 | 1 099 |
| Coréen | 62 177 | 0 | 0 | 1 174 | 1 195 |
| Japonais | 83 630 | 0 | 0 | 641 | 951 |

## Mesures sur l’APK installée

L’empreinte SHA-256 de l’APK installée et signée est `a6dab3e54a1873dc3823fa8efa1c94fd49e75906821ce2462d22894b7ffd71eb`. Le certificat et le binaire du service tactile sont identiques à ceux de la v3.8.3.

[Les 252 comparaisons](validation-v384.csv) vérifient séparément le premier choix et le trio face à la v3.8.3, sur ordinateur et sur le P26. Sur le téléphone, les réponses présentes dans le trio sans préfixe passent de 12 274 à 12 277 sur 29 803 en stable, et restent à 12 308 en hybride. Après une à trois lettres, les deux profils passent de 21 852 à 21 857 sur 45 430. Le [test de personnalisation](validation-v384-adaptation.csv) est inchangé.

Les [10 800 tracés](validation-v384-swipe.csv) produisent 9 809 premiers choix et 10 443 trios corrects sans minutage, 9 732 et 10 436 avec minutage, comme en 3.8.3. Le français reste à 1 121/1 200 au premier rang sans minutage, soit 93,42 % pour un objectif de 95 %. [Les 15 391 cas de test](validation-v384-swipe-test.csv) et [10 737 cas de développement](validation-v384-swipe-dev.csv) du Swipe contextuel ne perdent aucun succès.

### Vitesse du Swipe sur le même P26

[Temps par série](validation-v384-times.csv). Le P95 correspond au temps que 95 % des mesures ne dépassent pas. Les valeurs sont exprimées en millisecondes.

| Langue | Geste répété 3.8.2 | Geste répété 3.8.4 | Tracés variés 3.8.2 | Tracés variés 3.8.4 |
|---|---:|---:|---:|---:|
| Français | 0,15969 | 0,11262 | 0,19 | 0,154 |
| Anglais | 0,21392 | 0,12039 | 0,17 | 0,145 |
| Turc | 0,19323 | 0,11562 | 0,147 | 0,133 |
| Allemand | 0,16277 | 0,07508 | 0,17 | 0,148 |
| Espagnol | 0,18746 | 0,12554 | 0,153 | 0,136 |
| Italien | 0,20608 | 0,11577 | 0,146 | 0,132 |
| Chinois | 0,20715 | 0,12246 | 0,121 | 0,111 |
| Coréen | 0,20208 | 0,145 | 0,163 | 0,136 |
| Japonais | 0,20562 | 0,11939 | 0,106 | 0,106 |
| **Médiane** | **0,20208** | **0,11939** | **0,153** | **0,136** |

Sur le geste répété, chaque langue est testée cinq fois par version en alternance. Chaque passage comprend 60 essais d’échauffement et 200 mesures du même tracé de dix points après « je ». Le résultat inclut la réutilisation des distances pour une géométrie identique. La cible historique de la 3.8.2 est de 0,14762 ms. La comparaison utilise aussi la 3.8.2 mesurée à nouveau pendant cette session.

Sur les tracés variés, chaque passage utilise deux trajectoires synthétiques pour chacun des 600 mots par langue. L’ordre des versions alterne sur les deux passages de confirmation. Les médianes par passage sont 0,151 / 0,155 / 0,153 ms en 3.8.2 et 0,136 / 0,136 / 0,136 ms en 3.8.4. Pour chaque épreuve, le tableau retient la médiane des P95 pour chaque langue puis la médiane entre langues. La charge et la température peuvent faire varier ces temps.

Deux compilations locales antérieures à la version retenue ont permis d’isoler le coût du calcul. La première atteignait 0,17777 ms pour le tracé répété. La suivante ramenait ce délai à 0,11115 ms mais restait à 0,159 ms sur les tracés variés, contre 0,154 ms en 3.8.2. La dernière compilation resserre la sélection native selon les mots réellement attendus et vérifie que les bonus restent valides avant toute réutilisation.

Le [test avec contexte localisé](validation-v384-localized.csv) emploie trois mots précédents par langue et des durées variables sans réutilisation des distances. À la première mesure, le temps avec dessin passe de 4,962 à 5,164 ms. Deux mesures supplémentaires avec alternance des versions ont été ajoutées à ce stade. En incluant ces trois passages de 10 800 tracés et en conservant la même méthode de calcul, la médiane des P95 passe de 1,09 à 1,082 ms pour le calcul, et de 5,08 à 5,097 ms en incluant le dessin du ruban dans une image en mémoire. Avec dessin, les médianes de chaque passage valent 4,962 / 5,189 / 5,065 ms pour la 3.8.2 et 5,164 / 5,097 / 5,058 ms pour la 3.8.4. L’écart change de signe selon la série. Ce test ne permet donc pas de conclure à un gain perceptible à l’écran. Il exclut la transmission physique du capteur et la présentation de l’image à l’écran.

Le P95 médian du mot suivant passe de 0,318 à 0,3275 ms face à la 3.8.2, avec un maximum de 0,474 ms en 3.8.4. Toutes les séries restent sous 0,5 ms.

Les cinq chargements à froid des neuf langues prennent de 347 à 364 ms, avec une médiane à 355 ms contre 375 ms. Le premier décodage après un chargement à froid dure 7,745 ms en médiane (6,176 à 8,092 ms), contre 6,453 ms (6,16 à 9,757 ms) sur la 3.8.2. Le test de récupération après corruption du cache se termine en 357 ms.

## Contrôles fonctionnels

- Le test sur le P26 a validé les sept exercices physiques, dont « salut », sur la compilation finale. Le téléphone est resté branché. Le protocole ne teste pas le retour automatique de Shizuku après un redémarrage.
- Les 25 suites sur ordinateur et les 10 suites complémentaires passent. Les tableaux de validation comparent la dernière compilation aux références indiquées. Les [24 000 cas de saisie et d’espacement](validation-v384-edits.csv) conservent les textes de référence. Le fichier ne liste que les différences. Le contrôle ARM64 sur ordinateur compare 10 000 gestes au calcul exhaustif et ajoute 1 000 relectures avec changement de contexte.
- Sur le P26, 76 scénarios de saisie restituent exactement les chaînes attendues sur 1 431 frappes. Les contrôles de discussion, de défilement, de contacts, des outils, des symboles et du ruban passent.
- Les 3 944 glyphes et 136 transitions de page sont reconnus. Les deux chemins de touches, physique et virtuel, passent chacun 30 contrôles de palette et 13 de recherche. Les essais incluent la requête corrigée, les variantes, les pages, le changement de champ, Entrée sans résultat et l’effacement à vide. Sur la deuxième compilation locale, au premier passage virtuel, une vérification de réouverture après ABC a relevé 265 pixels au lieu de 556. La séquence complète a réussi à la reprise sans modification de l’APK ni des délais. Le problème ne s’est pas reproduit sur l’APK publiée. La cause du premier échec reste indéterminée.
- Les 29 contrôles du système de mise à jour et l’essai de dictée sur un enregistrement synthétique passent sans activer le microphone.

Les trois applications d’essai ont été retirées. La veille initiale est rétablie et TouchSuite est resté le clavier actif avec le service tactile en marche.

## Reproduction

Le [générateur de données](../scripts/dialogue_data384.py) réutilise le flux de la 3.8.2, les compléments publics de la 3.8.3 et les archives de phrases détaillées de Tatoeba. Les empreintes des neuf archives et les contributeurs figurent dans [les crédits](../android/assets/TATOEBA-384.txt). Les nouvelles données issues de ces archives ne servent pas à construire les tests. Les index sont déjà fournis. Les commandes suivantes permettent de régénérer les données dans une copie de travail.

```bash
mkdir -p "$WORK"
python3 scripts/residual_samples383.py "$REF383" "$TRAIN382" "$WORK/training"
python3 scripts/dialogue_data384.py "$EXTRA383" "$TRAIN382" "$TATOEBA" "$WORK/mixed" "$WORK/credits.txt"
bash scripts/train384.sh "$WORK/mixed" "$WORK/training" "$WORK/models"
for f in "$WORK"/models/subword_*.idx; do cmp "$f" "android/assets/$(basename "$f")" || exit 1; done
python3 scripts/emoji_search384.py "$CLDR48/common"
```

Utiliser le tag `v3.8.3` pour `REF383`, les données historiques dans `EVAL/data` et les partitions de MASSIVE dans `DEV` et `TEST`. La comparaison des lectures en contexte est séparée des lectures sans contexte. Les scores du mot suivant et du Swipe sont exportés avec leur numéro de version.

```bash
bash scripts/build.sh
python3 tests/assets374.py
python3 tests/release384.py
python3 tests/swipe.py
python3 tests/contexts384.py "$REF383" "$EVAL" "$WORK/context.csv"
python3 tests/check381.py "$REF383" "$EVAL" "$TEST" "$WORK/test.csv" --blind-only --versions 383 384
python3 tests/check381.py "$REF383" "$EVAL" "$DEV" "$WORK/dev.csv" --blind-only --versions 383 384
python3 tests/messages383.py "$REF383" "$WORK/messages.csv" messages383.tsv 383 384
python3 tests/messages383.py "$REF383" "$WORK/dialogues.csv" messages384.tsv 383 384
python3 tests/readings382.py "$REF383" "$WORK/words.csv" --context384
python3 tests/swipe381.py "$REF383" "$TEST" "$WORK/swipe-test.csv" --versions 383 384
python3 tests/swipe381.py "$REF383" "$DEV" "$WORK/swipe-dev.csv" --versions 383 384
python3 tests/language380.py "$REF383" "$EVAL/data" "$WORK/base.csv"
python3 tests/language380.py . "$EVAL/data" "$WORK/final.csv"
```

Le [banc Android](device/bench/build.sh) utilise le code compilé et les ressources des APK signées. Conserver les mesures de précision sous `bench/before` pour la 3.8.3 et `bench/release` pour la 3.8.4. Pour la vitesse, conserver les mesures de la 3.8.2 sous `bench/speed`, puis alterner cinq fois les deux versions sous `awake/speed` et `awake/release`. Reprendre deux fois les essais de tracés variés `-e mask M` dans les ordres 3.8.4 puis 3.8.2 et 3.8.2 puis 3.8.4, où M vaut 1, 2, 4, …, 256. Conserver les sorties dans `varied/{speed,release}/{2,3}-M.txt`. L’option `-e localPaths 1` du [banc de mesure](device/bench/Measure.java) mesure des gestes minutés avec des mots précédents propres à la langue et dessine le ruban en mémoire. Conserver les trois passages de ce test dans `local-results` sous les noms `382-fr.log`, `2-382-fr.log`, `3-382-fr.log` et leurs équivalents pour chaque version et langue. Le mode `search` de l’éditeur de validation s’utilise avec les mêmes paramètres que `emoji`, avec et sans `-e physical 1`.

```bash
python3 tests/gate380.py "$WORK" "$WORK/precision.csv" --versions 383 384
python3 tests/speed384.py "$WORK" "$WORK/speed.csv" "$WORK/localized.csv"
```
