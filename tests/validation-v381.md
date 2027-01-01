# P26 TouchSuite 3.8.1 · Prédiction et Swipe

Comparaison avec la [v3.8.0](validation-v380.md), révision `91a2a71`, sur Mac et sur un Zinwa P26 sous Android 17. Les [252 comparaisons entre versions](validation-v381.csv) donnent les mêmes scores de précision le 30 décembre 2026 et le 1ᵉʳ janvier 2027, sur deux noyaux différents. Aucune langue ne perd de précision par profil et par série. Les temps de calcul et les pertes sur des exemples individuels sont détaillés ci-dessous.

Le gain le plus net concerne le premier mot choisi par le Swipe. Les résultats de prédiction avant la première lettre restent proches de la référence. Le clavier propose toujours **trois choix**. Le profil stable reste le profil par défaut. Le réglage hybride reste disponible. L’APK signée occupe 59 667 774 octets (59,67 Mo, code Android 28). Sa signature et le service tactile embarqué correspondent à ceux de la v3.8.0.

## Protocole

Chaque groupe est défini par la langue, le profil, la série et la configuration de langues actives. Les critères sont le nombre de bonnes réponses au premier rang et dans les trois propositions. Toute diminution de l’un de ces scores dans un groupe bloque la publication. Des gains et des pertes peuvent coexister dans un groupe. Les temps de réponse font l’objet de mesures distinctes.

Les essais automatiques utilisent des données publiques et des tracés simulés, sans apprentissage personnel. Ils ne mesurent ni la vitesse de frappe d’une personne, ni la précision relative à un autre clavier.

## Prédiction

Les [480 comparaisons](validation-v381-context.csv) comprennent 462 groupes historiques et 18 groupes issus de la partition de développement de MASSIVE. Aucune baisse de score par groupe. Les 23 séries historiques comprennent des contextes répétés dans plusieurs configurations. Une position testée correspond à un mot dans sept langues et à un caractère en chinois et en japonais.

| Profil et langues actives | Essais | Centre 3.8.0 → 3.8.1 | Trio 3.8.0 → 3.8.1 | Gains dans le trio | Pertes dans le trio |
|---|---:|---:|---:|---:|---:|
| Stable, une | 673 336 | 120 034 → 120 034 | 190 995 → 191 012 | 17 | 0 |
| Stable, deux | 29 908 | 8 273 → 8 298 | 12 223 → 12 255 | 32 | 0 |
| Stable, neuf | 29 908 | 8 206 → 8 234 | 12 112 → 12 147 | 36 | 1 |
| Hybride, une | 673 336 | 120 034 → 120 034 | 191 527 → 191 547 | 20 | 0 |
| Hybride, deux | 29 908 | 8 273 → 8 298 | 12 257 → 12 290 | 33 | 0 |
| Hybride, neuf | 29 908 | 8 206 → 8 234 | 12 145 → 12 181 | 37 | 1 |

La réponse perdue dans chaque profil est en anglais avec les neuf langues actives. Sur le sous-ensemble habituel `eval` et `new` à une langue, le gain dans le trio est de **1 sur 29 803 en stable** et **2 sur 29 803 en hybride**. Seuls l’allemand, l’espagnol et l’italien atteignent leur cible historique en stable. Les complétions après une à trois lettres dans les six langues à alphabet latin conservent les mêmes réponses correctes au centre (16 484) et dans le trio (21 849 sur 45 430) dans les deux profils.

Sur 15 773 positions de développement distinctes des phrases d’entraînement, le taux moyen des neuf langues dans le trio reste à 41,84 % en stable et à 41,88 % en hybride. Sur la [partition de test séparée](validation-v381-test.csv), les deux versions placent la bonne réponse dans le trio 9 197 fois en stable et 9 211 fois en hybride sur 22 460 positions par profil. Les moyennes par langue restent à 40,87 % et 40,93 %. **L’objectif de trois points supplémentaires n’est pas atteint.** MASSIVE contient des demandes adressées à un assistant vocal. Ce corpus ne représente qu’une partie des usages d’un clavier de messagerie.

## Swipe

Le [rejeu sur ordinateur](validation-v381-swipe.csv) reprend les deux passages des 600 mots par langue du banc Android, au centre des touches et avec un léger décalage. Le premier choix gagne 301 réussites sur 10 800 sans minutage et 251 avec minutage. Les taux de présence de la réponse dans le trio restent identiques par langue. Le français atteint 93,25 % sans minutage, sous la cible de 95 %.

| Langue | Premier choix sur 1 200 | Avec minutage sur 1 200 |
|---|---:|---:|
| Français | 1 085 → 1 119 | 1 075 → 1 107 |
| Anglais | 1 160 → 1 173 | 1 158 → 1 169 |
| Turc | 1 147 → 1 190 | 1 144 → 1 182 |
| Allemand | 1 166 → 1 189 | 1 166 → 1 181 |
| Espagnol | 1 157 → 1 180 | 1 157 → 1 176 |
| Italien | 1 149 → 1 178 | 1 145 → 1 169 |
| Chinois | 899 → 962 | 899 → 955 |
| Coréen | 1 133 → 1 174 | 1 132 → 1 165 |
| Japonais | 609 → 641 | 602 → 625 |
| **Total** | **9 505 → 9 806** | **9 478 → 9 729** |

Le [test en contexte](validation-v381-swipe-dev.csv) utilise des positions, durées et pauses variables. Les lectures chinoises et japonaises portent sur des mots complets du dictionnaire. Le générateur retire le mot entier du contexte avant de tracer ses touches. La première variante perdait six premiers choix nets en espagnol. La vérification du passage sur les touches dans l’ordre et la protection des trajets déjà expliqués ont permis de retrouver les 1 034 réussites et d’en ajouter une. Ce lot a servi au diagnostic. Il totalise 8 627 premiers choix corrects contre 8 554 sur 10 737, sans perte individuelle.

Sur le [second lot en contexte](validation-v381-swipe-test.csv), la première passe a fait disparaître une réponse du trio japonais. Le contexte long pouvait ajouter un caractère à la place d’un mot de même lecture. La version corrigée ne fait que réordonner les trois résultats. Le banc vérifie l’identité de cet ensemble sur chaque tracé. Le lot a été rejoué après ce changement et ne constitue donc plus une évaluation indépendante de la mise au point.

| Langue | Tracés | Premier choix 3.8.0 → 3.8.1 | Gains | Pertes | Réussites dans le trio, deux versions |
|---|---:|---:|---:|---:|---:|
| Français | 1 956 | 1 555 → 1 562 | 8 | 1 | 1 615 |
| Anglais | 2 053 | 1 849 → 1 852 | 7 | 4 | 1 895 |
| Turc | 2 182 | 1 362 → 1 381 | 19 | 0 | 1 433 |
| Allemand | 2 243 | 1 743 → 1 753 | 11 | 1 | 1 784 |
| Espagnol | 1 894 | 1 544 → 1 553 | 10 | 1 | 1 604 |
| Italien | 1 937 | 1 536 → 1 552 | 16 | 0 | 1 591 |
| Chinois | 784 | 702 → 716 | 14 | 0 | 760 |
| Coréen | 1 285 | 1 238 → 1 256 | 18 | 0 | 1 283 |
| Japonais | 1 057 | 676 → 688 | 16 | 4 | 892 |
| **Total** | 15 391 | 12 205 → 12 313 | 119 | 11 | 12 857 |

## Vérifications sur le P26

L’installation par mise à jour a conservé le choix du clavier par défaut et le processus tactile. L’empreinte SHA-256 du paquet installé correspond à celle de la version signée. Le banc Android utilise les mêmes fichiers DEX, bibliothèques et modèles que chaque APK dans un processus de test séparé. Les essais de frappe utilisent directement le clavier installé.

Lors du premier essai après installation, Android indiquait que le service de saisie était en attente. Le champ recevait les touches directement, sans correction. Ouvrir TouchSuite a rétabli la liaison. Une autre application a ensuite pris le premier plan, ce qui a arrêté le test. Le 1ᵉʳ janvier 2027, après le passage à la ROM `24.0-20270101-UNOFFICIAL-P26` et au noyau `5.10.198-g517591b3d0e8`, la même APK était toujours installée et les deux services étaient déjà actifs. Ce constat ne démontre pas que le clavier se reconnecte automatiquement lors de toutes les mises à jour.

### Frappe dans l’éditeur local

Sur la ROM du 1ᵉʳ janvier, les 60 phrases françaises, 12 essais de correction et 4 actions de l’éditeur ont donné les 76 textes attendus, espaces et retours à la ligne compris, sur 1 431 touches. Les 17 scénarios de contact, les 22 essais de symboles et les 23 contrôles du ruban ont réussi.

Lors d’un essai supplémentaire, deux phrases anglaises ont donné « Tank toi » et « Your right août that » sur le téléphone. Le même essai sur Mac reproduit ces erreurs avec le français seul en 3.8.0 comme en 3.8.1. Avec le français et l’anglais actifs ensemble, les deux versions produisent « Thank you » et « You're right about that ». Les langues du téléphone ont été laissées telles quelles.

La simulation locale du champ de discussion garde le texte visible et la liste immobile pendant la frappe. Le défilement intentionnel fonctionne. Les deux contrôles du menu des outils ont réussi. La palette d’emojis a passé 30 contrôles avec l’identifiant du clavier virtuel et 30 avec celui du clavier physique, y compris les glissements dans les deux sens. Le ruban occupe 265 pixels sans bande inférieure. Le module de mise à jour a passé ses 29 contrôles hors ligne.

Les **sept exercices physiques** ont été réussis sur la v3.8.1 installée, avec le câble branché. Le parcours vérifie le Swipe « salut », le chiffre 5 par glissement, le choix d’une suggestion, le déplacement du curseur, l’effacement suivi de la restauration d’un mot, le chiffre 1 par combinaison de touches et le défilement hors saisie. Le rapport du capteur indique `passed=127/127`, `usbTest=1` et `virtual=true` pendant la même session Android. Ce parcours ne teste pas le démarrage sans USB.

### Comparaison des deux APK

L’empreinte de la v3.8.0 de référence correspond à celle de [l’APK publiée sur GitHub](https://github.com/dexxa057/p26-touchsuite/releases/tag/v3.8.0). Chacune des deux sessions a produit 57 journaux de précision par version. Le second passage a remplacé uniquement l’application de mesure entre les essais. L’IME installé est resté en v3.8.1.

Les résultats du P26 concordent avec ceux du Mac sur les neuf langues. Les deux profils obtiennent 8 316 premiers choix corrects sur 29 803, comme en 3.8.0. Le trio stable passe de 12 273 à 12 274 et le trio hybride de 12 306 à 12 308. Les essais de complétion après une à trois lettres concordent exemple par exemple. Le Swipe conserve ses 108 premiers choix de référence, avec et sans minutage. Sur les 10 800 tracés, les deux versions placent le bon mot dans le trio 10 439 fois sans minutage et 10 432 fois avec minutage. Les 22 500 comparaisons entre Java et le calcul natif ARM64 concordent. Les 45 tables de référence et les contrôles numériques des deux modèles de classement antérieurs donnent les mêmes résultats dans les deux versions.

Sur la ROM du 1ᵉʳ janvier, la grille a affiché et sélectionné 3 944 emojis avec 136 transitions, sans scinder de caractère composé. Le banc de dictée a transcrit un extrait français de synthèse hors ligne en 2,21 s et rejeté un modèle altéré. L’accès au microphone de TouchSuite est resté désactivé. L’essai ne mesure pas la reconnaissance de la voix réelle dans les neuf langues.

### Temps de calcul du 1ᵉʳ janvier

Les [mesures de la nouvelle ROM](validation-v381-times-20270101.csv) suivent le protocole détaillé ci-dessous. Le tableau compare les versions sur le même noyau. Les chiffres du Swipe représentent la médiane des neuf P95 par langue et ceux de la prédiction la médiane des 36 P95 par langue, profil et série. Un P95 est la durée sous laquelle se terminent 95 % des calculs d’une série.

| Mesure | 3.8.0 | 3.8.1 |
|---|---:|---:|
| Premières suggestions à froid | 58 ms | 57 ms |
| Moteur complet à froid, neuf langues | 348 ms | 347 ms |
| Moteur complet avec cache, neuf langues | 285 ms | 288 ms |
| Mot suivant, P95 médian | 0,316 ms | 0,396 ms |
| Swipe, P95 médian | 0,201 ms | 0,211 ms |

Le calcul du mot suivant ralentit dans les neuf langues. Le P95 maximal en 3.8.1 atteint 0,447 ms en stable et 0,569 ms en hybride. En hybride, les deux séries en turc, allemand, espagnol et italien dépassent 0,5 ms. Pour le Swipe, les P95 des 45 séries de la 3.8.1 restent sous 0,226 ms. La médiane s’améliore en turc et augmente dans les huit autres langues. Le gain de précision ne s’accompagne donc pas d’une accélération globale du calcul.

Les cinq chargements à froid de la 3.8.1 prennent de 335 à 348 ms, les cinq avec cache de 282 à 306 ms. Après détection d’un cache endommagé, le chargement complet prend 356 ms. Le téléphone a conservé la v3.8.1 et son service tactile après retrait des trois applications temporaires et rétablissement du réglage de veille initial.

### Temps de calcul du 30 décembre

Sur le noyau `5.10.198-g3e466ab0e436`, avec une seule langue active, la médiane des 36 valeurs du 95ᵉ centile (P95) pour la prédiction du mot suivant passe de **0,305 à 0,379 ms**. Ces valeurs couvrent deux séries par langue et par profil, chacune après 60 prédictions de chauffe. Dans le profil hybride, le P95 dépasse 0,5 ms sur les deux séries en turc, en allemand, en espagnol et en italien. Le maximum atteint 0,573 ms en allemand. En stable, il reste sous 0,5 ms dans toutes les langues. Ce relevé unique par série n’isole pas les variations de charge du système.

Le [détail des mesures](validation-v381-times.csv) inclut cinq passages du Swipe par langue et par version. L’ordre des versions alterne à chaque passage. Chaque série comprend 60 répétitions de chauffe, puis 200 décodages du même tracé. Le tableau donne la médiane des cinq P95. Ces durées isolent le calcul du moteur et excluent le capteur, la communication avec l’éditeur et le rendu.

| Langue | P95 du Swipe 3.8.0 (ms) | P95 du Swipe 3.8.1 (ms) |
|---|---:|---:|
| Français | 0,184 | 0,198 |
| Anglais | 0,216 | 0,229 |
| Turc | 0,227 | 0,229 |
| Allemand | 0,185 | 0,187 |
| Espagnol | 0,189 | 0,204 |
| Italien | 0,213 | 0,227 |
| Chinois | 0,230 | 0,245 |
| Coréen | 0,233 | 0,228 |
| Japonais | 0,231 | 0,233 |
| **Médiane** | **0,216** | **0,228** |

Le P95 reste inférieur à 0,5 ms sur les 45 séries de Swipe de la v3.8.1. La médiane augmente dans huit langues et diminue en coréen. Ces essais ne montrent aucune accélération globale du décodage. Le délai entre le doigt et l’affichage reste à mesurer.

| Démarrage avec les neuf langues | Médiane 3.8.0 | Médiane 3.8.1 | Plage en 3.8.1 |
|---|---:|---:|---:|
| Premières suggestions à froid | 50 ms | 49 ms | 46–52 ms |
| Chargement complet à froid | 336 ms | 323 ms | 317–337 ms |
| Chargement complet avec cache | 273 ms | 270 ms | 268–288 ms |

Les dix mesures de chargement en 3.8.1 restent sous 500 ms. À froid, le banc efface le cache des trajectoires dans l’application de test. Le cache système reste géré par Android. Pour tester la récupération, le banc a d’abord dû créer le cache multilingue et vérifier qu’il était relu. Après altération d’un octet, le moteur a écarté le cache et terminé son chargement en 342 ms.

## Vérifications locales

La compilation de contrôle reproduit les 135 fichiers applicatifs de l’APK en excluant les métadonnées de signature, les cinq entrées du module facultatif et l’exécutable du service tactile. Les 21 suites principales ont réussi, dont 30 000 cas de frappe sur les trois dispositions et 63 scénarios de périphériques. Les [24 000 saisies comparées](validation-v381-spacing.csv), avec ou sans espace manquant, produisent exactement le même texte dans les deux versions. Le banc d’édition couvre les annulations, les modifications de l’application pendant le geste, les changements de contexte, l’exclusion des champs privés et la suppression de l’historique.

Empreinte SHA-256 de l’APK installée `2e9f00a3f54566d02405adceeca927622b022fb8ffedfaa6e566fd4e94d46b50`.

## Fonctionnement

1. Le moteur élargit la recherche jusqu’à 32 propositions internes avant la première lettre. Le premier et le deuxième choix du classement monolingue sont protégés.
2. Trois petits réseaux entraînés sur une fraction des phrases réservée à la calibration estiment la fiabilité des continuations. La valeur retenue dans les tables tient sur un octet.
3. Le classement combine des indices à distance sur huit unités avec la mémoire de dialogue existante. Il réserve la troisième place aux alternatives qui franchissent les seuils de confiance.
4. Les terminaisons et les racines fournissent des indices pour les formes fléchies, les particules et les composés. Le modèle propose des formes observées.
5. Le choix de langue confronte les coûts de six modèles à alphabet latin et la fréquence du couple de mots. Les scripts asiatiques conservent leur chemin dédié.
6. Le Swipe compare le trajet brut, les arrêts, les répétitions et le contexte. Les mots partageant une même lecture physique peuvent être départagés par l’historique de la phrase.
7. Le clavier vérifie la position et le texte de l’éditeur avant de remplacer le dernier Swipe. Une annulation immédiate abandonne l’apprentissage du choix. Les champs privés restent exclus.
8. Les aperçus suivent le rafraîchissement de l’écran, avec un intervalle minimal de 14 ms au lieu de 40. Le calcul final ignore les aperçus périmés. Le test d’éditeur sur « salut » sans préfixe passe de cinq lectures à deux, une lecture initiale et une vérification au lever du doigt. Cette réduction des échanges ne permet pas de déduire la durée du geste jusqu’à l’affichage.

Les neuf tables BR81 contiennent 250 986 entrées et occupent 3 632 152 octets. L’index de langue LI81 contient 50 139 entrées. Le réseau de classement utilise 24 caractéristiques, 12 unités cachées et 313 paramètres. Les partitions de classement comptent 103 927 exemples d’entraînement et 23 833 de développement. Deux positions sans liste complète ont été écartées à l’entraînement. Les sources et attributions restent celles des corpus des [modèles de langue](../scripts/prepare374.py) et du [classement](../experiments/v375/README.md).

## Reproduction locale

JDK 21 et les dépendances décrites dans le [README](../README.md) sont requis. Les index sont livrés avec les sources. Pour les régénérer, utiliser les neuf fichiers normalisés `text_*.txt` de `prepare374.py` dans `TRAIN` et les partitions `train_*.tsv` et `dev_*.tsv` de `experiments/v375/prepare.py` dans `RANK`. Utiliser un dossier temporaire `WORK`. Les outils écrivent dans des fichiers temporaires et remplacent les index terminés par renommage pour préserver les lectures en cours.

```bash
python3 scripts/bridge381.py "$TRAIN" android/assets
python3 scripts/language381.py "$TRAIN" android/assets/route.idx
python3 scripts/bridge_samples381.py "$RANK" "$WORK/samples"
c++ -O3 -ffp-contract=off -std=c++17 scripts/bridge_rank381.cpp -o "$WORK/rank"
"$WORK/rank" "$WORK/samples" android/assets/bridge_rank.idx
bash scripts/build.sh
python3 tests/assets374.py
python3 tests/release381.py
```

`REF` contient les sources de la v3.8.0. `EVAL/data` contient les séries d’évaluation archivées. `INPUTS` contient les fichiers Tatoeba compressés et l’archive MASSIVE. Suivre le [banc Android](device/README.md#banc-comparatif) avec `before` pour la 3.8.0 et `release` pour la 3.8.1. Les journaux de précision vont dans `WORK/bench/before` et `WORK/bench/release`.

```bash
python3 tests/language380.py "$REF" "$EVAL/data" "$WORK/base.csv"
python3 tests/language380.py . "$EVAL/data" "$WORK/final.csv"
python3 tests/blind381.py "$INPUTS/massive.tar.gz" "$TRAIN" "$WORK/dev"
python3 tests/blind381.py "$INPUTS/massive.tar.gz" "$TRAIN" "$WORK/test" --partition test
python3 tests/check381.py "$REF" "$EVAL" "$WORK/dev" "$WORK/context.csv"
python3 tests/check381.py "$REF" "$EVAL" "$WORK/test" "$WORK/test.csv" --blind-only
python3 tests/swipe381.py "$REF" "$WORK/dev" "$WORK/swipe-dev.csv"
python3 tests/swipe381.py "$REF" "$WORK/test" "$WORK/swipe-test.csv"
python3 tests/spacing376.py "$INPUTS" "$REF" "$REF" "$WORK/spacing.csv" --hybrid-reference
python3 tests/gate380.py "$WORK" "$WORK/results.csv" --versions 380 381
```

Pour les durées, utiliser le même banc sur chacune des deux versions en alternant l’ordre de passage. Répéter cinq fois, en numérotant les passages de 0 à 4. Dans chaque passage, avec `VARIANT` et `t` définis, relever les neuf temps de Swipe et les deux démarrages, écran allumé. Le script de lecture vérifie la présence de trois réponses par décodage et l’état du cache.

```bash
DIR="$WORK/awake/$VARIANT"
mkdir -p "$DIR"
for m in 1 2 4 8 16 32 64 128 256; do
    measure_p26 -e mask "$m" -e fixed 1 > "$DIR/$t-$m.txt"
done
measure_p26 -e mask 511 -e quick 1 -e fresh 1 > "$DIR/$t-cold.txt"
measure_p26 -e mask 511 -e quick 1 > "$DIR/$t-warm.txt"
```

Une fois les deux versions mesurées, lancer `python3 tests/timings381.py "$WORK" "$WORK/times.csv"`.
