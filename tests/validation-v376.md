# P26 TouchSuite 3.7.6

La version 3.7.6 (code Android 21) corrige la frappe physique et propose deux classements du mot suivant. L’APK signé occupe 39 972 490 octets, soit 39,97 Mo. Il utilise le même service tactile que la v3.7.4.

## Reproduction du défaut

L’essai combine des événements du clavier physique avec deux contacts maintenus sur l’écran, au-dessus de la barre d’espace. L’éditeur de test utilise le vrai clavier du P26 et désactive l’apprentissage. La vidéo montre le résultat à l’écran. Elle ne contient pas la trace des touches et des doigts. Ce scénario reproduit le résultat observé sans établir la trajectoire exacte des pouces.

| Saisie dans l’éditeur | v3.7.5 hybride | v3.7.6 |
|---|---|---|
| Deux contacts au bord de l’écran et `untest` | Je -fais -juste unités | Je fais juste un test |
| `untest` sans les contacts | Je fais juste unités | Je fais juste un test |
| `un test` sans les contacts | Je fais juste un test | Je fais juste un test |

Les assertions comparent aussi l’espace final. Le clavier réserve au minimum 34 dp en bas de l’écran. La hauteur totale rapportée par Android passe de 203 à 328 pixels sur le P26 testé. La zone consacrée au texte est donc un peu plus petite. Un contact sur la rangée de chiffres démarré dans les 90 ms suivant une touche, ou dans les 175 ms suivant Espace, est ignoré. Une frappe pendant un appui annule ce contact. Un appui maintenu au moins 280 ms sur un chiffre en mode tactile écrit son symbole au relâchement. Cette temporisation peut aussi filtrer un chiffre volontaire tapé très vite après une touche physique.

La détection de l’espace oublié utilise des déterminants fréquents et deux entrées exactes du dictionnaire actif. Le second mot doit avoir au moins quatre lettres. Si les scores de la séparation et de la correction orthographique sont trop proches, la nouvelle règle garde la saisie. Elle concerne le français, l’anglais, le turc, l’allemand, l’espagnol et l’italien. Le chinois, le coréen et le japonais gardent leur segmentation.

## Classement des prédictions

Chaque profil est comparé à sa propre référence, sur les mêmes entrées et dans le même ordre. Le contrôle compte les réponses en première position, les réponses dans les trois propositions et les échecs. Il ne prouve pas l’identité de chaque proposition secondaire.

| Langue | Cas historiques | Stable, v3.7.4 et v3.7.6 | Hybride, v3.7.5 et v3.7.6 | Seuil historique |
|---|---:|---:|---:|---:|
| Français | 1 000 | 346 | 346 | 380 |
| Anglais | 1 000 | 371 | 371 | 420 |
| Turc | 1 000 | 246 | 247 | 280 |
| Allemand | 1 000 | 353 | 355 | 350 |
| Espagnol | 1 000 | 383 | 385 | 380 |
| Italien | 1 000 | 360 | 366 | 360 |
| Chinois | 1 000 | 466 | 466 | 480 |
| Coréen | 664 | 114 | 114 | 133 |
| Japonais | 1 000 | 669 | 669 | 680 |
| **Total** | **8 664** | **3 308** | **3 319** | |

Sur ordinateur, chaque profil retrouve le même résultat pour chacun des **733 152 essais** de sa référence. Les [231 séries non vides](validation-v376.csv) par profil comprennent les essais en langue seule et, pour trois jeux, les essais en paire et à neuf langues. Certains contextes sont donc comptés dans plusieurs modes. Sur les 21 139 positions supplémentaires en langue seule, 8 965 trios sont corrects en stable et 8 987 en hybride. Sur les 105 exemples de conversation, les scores sont de 63 et 64.

L’allemand, l’espagnol et l’italien atteignent les objectifs historiques. Les six autres langues restent en dessous. Comparer les profils entre eux donne toujours [dix baisses par langue, série et mode](validation-v375.md), dont 677 à 676 en turc sur les 2 166 positions supplémentaires. L’hybride reste donc facultatif. Décocher **Classement hybride des prédictions** rétablit le classement stable. Le changement s’applique sans réinstallation.

## Espaces oubliés et corrections indésirables

Le [test de frappe](spacing376.py) reprend 1 000 phrases Tatoeba par langue latine, en minuscules ASCII. Il frappe chaque phrase une première fois telle quelle, puis enlève un espace choisi par l’empreinte de la phrase. Le succès exige de retrouver la phrase entière, à la casse près. L’entrée peut déjà avoir des défauts d’accentuation ou de grammaire. Ce protocole mesure la restitution du texte, sans établir le taux d’erreur sur des conversations réelles.

| Langue | Phrases restituées avant sur 1 000 | Avec la v3.7.6 | Gain | Réussites perdues |
|---|---:|---:|---:|---:|
| Français | 296 | 310 | +14 | 0 |
| Anglais | 322 | 367 | +45 | 0 |
| Turc | 48 | 76 | +28 | 0 |
| Allemand | 235 | 243 | +8 | 0 |
| Espagnol | 189 | 207 | +18 | 0 |
| Italien | 152 | 165 | +13 | 0 |
| **Total** | **1 242** | **1 368** | **+126** | **0** |

Les [deux profils](validation-v376-spacing.csv) donnent les mêmes comptes. **20,7 % à 22,8 %** des phrases avec espace manquant sont restituées. Sur 140 sorties modifiées, 126 deviennent exactes et 14 restent différentes de la cible. Des erreurs persistent, par exemple `thetest` donne encore « There's » en anglais et `eintest` donne « Eines » en allemand. Sur les **6 000 entrées originales** par profil, les sorties restent identiques caractère par caractère à celles de la référence. Parmi elles, 5 275 restituent le texte attendu à la casse près.

Les [tests ciblés](Release376.java) couvrent aussi la désactivation de l’autocorrection, l’annulation par retour arrière, le refus de la correction suivante, le dictionnaire personnel, les identifiants, les champs sensibles et le changement de profil en cours de session.

## Résultats sur le P26

L’APK de la v3.7.6 a été installé par mise à jour. Le réglage stable, désactivant le reclassement hybride, a servi au premier essai tactile. Le profil hybride a ensuite été activé dans TouchSuite pour les essais de frappe. Le choix de profil et celui des langues actives sont indépendants.

| Essai | Résultat |
|---|---|
| Frappe dans l’éditeur Android | **1 500 / 1 500**, soit 33 490 touches simulées |
| Français seul | 72 / 72 |
| Français et anglais ensemble | 216 / 216 |
| Turc, allemand, espagnol, italien | 300 / 300 dans chaque langue |
| Chinois, japonais, coréen | 4 / 4 dans chaque langue |
| Appuis combinés à la frappe, profil hybride | 17 / 17 à chaque délai de 8, 24, 35 et 55 ms |
| Mise à jour intégrée | 29 / 29 vérifications hors ligne |

Le test à 35 ms reprend la temporisation utilisée pour reproduire le défaut sur la v3.7.5. Les 17 scénarios incluent la frappe correcte, le contact simultané, le déplacement d’un doigt entre les touches, un appui annulé après 280 ms, le chiffre 6, le tiret volontaire, l’annulation de la correction et « plusieurs unités ». Ces essais utilisent des événements injectés. Ils ne mesurent pas la pression réelle des pouces. Les quatre cas de frappe par langue d’Asie de l’Est donnent une couverture limitée du texte libre.

### Prédiction et Swipe

- Les [mesures de prédiction](validation-v376-p26.csv) portent sur 108 lignes par profil, références incluses. Elles croisent neuf langues, trois configurations linguistiques, deux jeux de données et deux versions. Tous les nombres de réussites en première position et dans le trio sont identiques aux résultats sur ordinateur.
- Les [10 800 gestes synthétiques](validation-v376-swipe.csv) par version et profil donnent les mêmes comptes dans chaque langue. Le bon mot arrive en tête **9 505** fois et figure **10 439** fois dans le trio. En tenant compte de la cadence, les résultats passent à **9 478** et **10 432**. Le rejeu après une frappe donne 10 327 trios corrects à 500 ms et 10 312 pour chacun des quatre autres délais de 300, 200, 100 et 50 ms.
- Pour chaque profil, les 30 000 comparaisons entre le calcul natif et la référence Java concordent. Les trois dispositions retrouvent chacune 268 076 entrées. Le décodeur Android restitue les 45 sections linguistiques attendues. La comparaison numérique porte aussi sur 6 912 scores de séquence et 884 736 scores de génération, avec un écart maximal inférieur à 0,000005.

Le critère de non-régression linguistique porte sur les bonnes réponses. Les temps varient entre passages. Sur les six répétitions en français, les médianes des 95ᵉ centiles du Swipe sont passées de 0,187 à 0,182 ms pour le profil stable et de 0,184 à 0,182 ms pour l’hybride. Pour le mot suivant, elles passent respectivement de 0,321 à 0,325 ms et de 0,323 à 0,324 ms. Ces petits écarts n’établissent pas une accélération générale.

### Chargement des neuf langues

| Profil | Cache du moteur | Essais | Médiane | 95ᵉ centile | Maximum |
|---|---|---:|---:|---:|---:|
| Stable | Vide | 30 | 336 ms | 347 ms | 347 ms |
| Stable | Disponible | 30 | 283,5 ms | 293 ms | 295 ms |
| Hybride | Vide | 30 | 333,5 ms | 348 ms | 350 ms |
| Hybride | Disponible | 30 | 281,5 ms | 290 ms | 305 ms |

Les 120 mesures correspondent au chargement du décodeur complet, dictionnaires et Swipe inclus. Le premier résultat arrive plus tôt. Les tests de reconstruction après corruption du cache et après changement de langue ou de disposition ont réussi. Le tas Java relevé avec neuf langues était de 85 Mio en stable et 86 Mio en hybride.

## Vérification et reproduction

- Les [tests du clavier](release376.py) utilisent les classes Android de la version de travail et un éditeur simulé. Les tests précédents de la v3.7.0 à la v3.7.5 sont aussi exécutés. Le banc de saisie couvre 30 000 cas sur trois dispositions et 3 000 cas de saisie mixte.
- La [comparaison par profil](gate376.py) charge les sources de référence depuis des dossiers distincts. La v3.7.4 est le commit `71ae937`. La v3.7.5 est une construction locale conservée pour cette comparaison, sans publication GitHub. Les essais utilisent les positions déjà figées pour la v3.7.5. Le [jeu de conversations](dialogue375.tsv), le [protocole de sélection](hybrid375.py) et les [empreintes des corpus publics](../experiments/v375/sources.sha256) sont disponibles dans le dépôt. Les résultats par série restent consultables sans disposer de ces archives locales.
- Pour refaire le scénario sur un appareil de test, sélectionner le clavier TouchSuite, le français seul, la disposition QWERTZ et la rangée tactile des chiffres. [Construire l’éditeur](device/build.sh) dans un nouveau dossier et installer son APK de test. Utiliser uniquement cet éditeur au premier plan sur un P26 déverrouillé de 1 440 × 1 440 pixels. Le mode `observe` relève les trois phrases de référence. Le mode `contacts` vérifie les résultats attendus et les gestes de contrôle. Les [événements](device/ContactTrials.java) sont injectés dans le champ de test et la fenêtre du clavier. La vidéo et les journaux personnels ne font pas partie du dépôt.
- Le [banc Android](device/bench/build.sh) place le DEX du clavier et ses ressources linguistiques dans une application de test isolée. Les vérifications comparent les octets de chaque DEX, de chaque fichier de modèle et de la bibliothèque native aux APK signés. Les [mesures appariées](device/bench/measure375.py) alternent les versions pour les mesures françaises et répètent les essais de cache. L’option `--profile stable` s’emploie avec les APK de test issus des versions 3.7.4 et 3.7.6. L’option `--profile hybrid` s’emploie avec ceux des versions 3.7.5 et 3.7.6.

```sh
python3.11 tests/release376.py
python3.11 tests/assets374.py
python3.11 tests/spacing376.py "$INPUTS" "$REF374" "$REF375" "$WORK/spacing.csv"
python3.11 tests/gate376.py host "$WORK" --ref374 "$REF374" --ref375 "$REF375"
adb -s "$SERIAL" shell am instrument -w -r -e mode contacts -e delay 35 local.p26.validation/.Run
python3.11 tests/device/bench/measure375.py "$SERIAL" "$BENCH374" "$BENCH376" "$WORK/stable/device" --profile stable
python3.11 tests/device/bench/measure375.py "$SERIAL" "$BENCH375" "$BENCH376" "$WORK/hybrid/device" --profile hybrid
python3.11 tests/gate376.py device "$WORK"
```

Le dossier `$INPUTS` contient les fichiers de phrases Tatoeba compressés. Les lots TSV par langue sont placés dans `$WORK/data`. Les APK du banc sont signés avec la même clé de test temporaire. Les commandes de mesure sont réservées aux appareils de test. Le profil de prédiction du clavier personnel reste indépendant de celui du banc.

| APK de référence | SHA-256 |
|---|---|
| 3.7.4 | `a57e02cb187e3e8bc43d8bcaffb7f0a4ead51b5c0e7407281de9edd29763661a` |
| 3.7.5 hybride | `44a6797c2e1ce568342205fdc3868180c7e1a589fff626e68319be5fccd4e2f9` |
| 3.7.6, les deux profils | `e3a6ec56d1e2c5f34d2dbc25a2d5e10688ad5745fa99d30d1870bc9afacccc7c` |
