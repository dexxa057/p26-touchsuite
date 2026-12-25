# P26 TouchSuite 3.7.4 · Modèles et reproduction

La v3.7.4 porte le code Android 19. Les [résultats de validation](validation-v374.md) détaillent les mesures et les limites connues. La compilation utilise directement les index présents dans `android/assets`. Le clavier n’envoie aucune frappe à un service de prédiction. Le calcul du modèle, l’apprentissage personnel et le Swipe se font sur l’appareil.

## Origine et séparation des données

Les dictionnaires et les index de départ viennent de la [v3.7.3](models-v373.md), révision `3c5cc7c`. Préparer les mêmes neuf archives de phrases détaillées Tatoeba, les fichiers de Wikipédia, `oasst.gz`, `oasst2.gz` et `1.1/data` de MASSIVE. Les [mentions du paquet](../android/assets/CONTEXT.txt) couvrent les transformations. Les [crédits supplémentaires](../android/assets/TATOEBA-374.txt) complètent les [crédits d’origine](../android/assets/TATOEBA.txt). La préparation coréenne utilise aussi [Chatbot_data de Youngsook Song](https://github.com/songys/Chatbot_data), distribué sous [licence MIT](../android/assets/SONG-LICENSE.txt). Placer `ChatbotData.csv` sous le nom `ko_chat.csv` dans le même répertoire. Son empreinte SHA-256 est `287eb129695b577321c80ad397bb3c2279164d4ca577874d129fd3db5b30afe2`.

[prepare374.py](../scripts/prepare374.py) normalise le texte en NFC et en minuscules, unifie l’apostrophe et déduplique les séquences par langue. L’unité est le mot pour les six langues latines, le caractère pour ZH et JA, le bloc délimité par des espaces pour KO. Le premier octet de l’empreinte SHA-256 de la suite d’unités doit être supérieur ou égal à 13 pour l’entraînement. Les autres séquences restent réservées. Les requêtes d’entraînement proviennent de la partition `train` de MASSIVE. Le partage d’OASST2 reprend la séparation des discussions de la v3.7.3. Les sources ne contiennent aucune saisie collectée sur le P26.

[extra374.py](../scripts/extra374.py) adapte les réseaux coréen, chinois et japonais. Le coréen ajoute 13 805 énoncés issus de questions et de réponses. La préparation mélange également des segments d’OASST1 et de Wikipédia, avec la même frontière sur les empreintes. Les répétitions ne portent que sur les séquences d’entraînement. Les annotations et la sélection des modèles de développement restent distinctes des données distribuées.

## Calcul hors ligne

- Le [réseau](../scripts/learn374.py) combine les cinq unités précédentes et deux terminaisons du dernier mot. Chaque vecteur compte 40 dimensions. Après projection sur 160 puis 80 dimensions, il attribue une note à 2 048 sorties au maximum, marqueurs compris. Le logiciel écarte les deux marqueurs avant l’affichage.
- Les vecteurs sont quantifiés sur quatre bits et les poids denses sur huit bits avec une échelle par ligne. Le [lecteur](../android/src/com/zinwa/p26touch/WindowModel.java) décompresse les sept vecteurs utiles. La [routine ARM64](../daemon/swipe_filter.cpp) et le repli Java lisent les mêmes paramètres.
- Les [comptages observés](../scripts/ngram374.cpp) conservent jusqu’à trois continuations par contexte de une à cinq unités. Le mélange revient aux contextes plus courts selon les observations et le nombre de suites distinctes. Les [variantes de radical](../scripts/stems374.py) s’appliquent en turc et coréen si le contexte exact a peu d’exemples. Il faut avoir vu plus d’une terminaison sur ce radical. Le moteur suggère des formes observées.
- Avant les deux compactages décrits plus bas, les neuf fichiers `predict_*.idx` occupent 16 425 148 octets. Ils contiennent 681 884 contextes et 1 571 321 transitions en plus des poids. La table paginée utilise une empreinte de 44 bits, avec un risque résiduel de collision. Les neuf fichiers `context_*.idx` occupent 8 564 304 octets. Ils conservent les 1 041 637 transitions de base, les réserves coréennes et les entrées lexicales chinoises et japonaises, soit 1 142 983 transitions au total.

## Classement des douze candidats

[rank_corpus374.py](../scripts/rank_corpus374.py) sépare les phrases pour le classement. Les phrases dont le premier octet est compris entre 0 et 2 sont éligibles après exclusion des mille premières phrases réservées de chaque langue dans Tatoeba, ou de la totalité des 664 en coréen. Les quatre séries de 90 000 positions utilisent les octets 3 à 12. Les poids du réseau initial et les nouveaux comptages utilisent les octets 13 à 255. Les requêtes pour le classement viennent de la partition de développement de MASSIVE. Des préfixes identiques peuvent apparaître dans des phrases distinctes. Les anciens index publics de la 3.7.3 restent une source de fréquences auxiliaire.

[evidence374.cpp](../scripts/evidence374.cpp) traite le début de phrase et les contextes de longueur 1 à 5. Il pondère les sources, la diversité des continuations et l’apport du contexte long. La variante conversationnelle atténue les répétitions de mots dans deux phrases consécutives et réduit le poids du texte encyclopédique. Le format LQ74 réserve deux bits à la contribution de ce texte et six bits au retour vers un contexte plus court. Les six langues latines utilisent cette variante avec les poids d’origine. Le chinois combine les comptages ordinaires et le réseau [adapté](../scripts/adapt374.py).

En japonais et en coréen, [assemble374.py](../scripts/assemble374.py) garde les contextes de départ au format LM74. Les lignes ajoutées ont au moins six observations estimées, au moins 97 % du poids issu des articles et au moins 10 % pour leur première continuation. L’espace supplémentaire est plafonné à 172 000 octets en japonais et 225 000 en coréen.

[RankSamples374.java](RankSamples374.java) exécute le générateur Java dans sa configuration de départ, sans les extensions PC74 ajoutées ensuite. Il produit les douze mots et leurs 64 caractéristiques avant la comparaison au mot attendu. Les caractéristiques incluent les probabilités du réseau et des comptages, les fréquences des anciens index, la longueur, les répétitions, la langue et les écarts de score. [fit_shortlist374.py](../scripts/fit_shortlist374.py) répartit 88 397 exemples en 66 301 pour l’ajustement et 22 096 pour le contrôle interne. Il tire une variante par exemple d’entraînement, soit 795 612 lignes. Le partage reste identique pour les quatre variantes.

Le [lecteur Java](../android/src/com/zinwa/p26touch/ShortlistRanker.java) partage 112 arbres entre les langues. Le fichier `shortlist.idx` occupe 18 896 octets pour 3 128 nœuds. Les ex æquo conservent leur ordre. En LM74, une proposition située hors du trio doit dépasser de plus de log(2) le score d’une proposition visible pour l’évincer. Si le fichier est indisponible, le moteur conserve l’ordre du générateur. Les réponses aux expressions isolées, les accords, les choix personnels et les refus restent séparés du modèle. Le mode privé ignore les informations personnelles.

## Génération des douze candidats

Le [compteur C++](../scripts/continuations374.cpp) traite uniquement les lignes de type 1 et 3 du flux normalisé de chaque langue, issues de Tatoeba et de la partition d’entraînement de MASSIVE. Il compte les suites observées après une à cinq unités. Il écarte les prolongements qui conservent le même nombre d’exemples que leur suffixe. Il estime la probabilité sur le suffixe par interpolation de Witten-Bell, puis privilégie les suites qui gagnent en probabilité lorsque le contexte s’allonge. Il garde au plus 430 000 contextes par langue.

Le [compactage](../scripts/pack_continuations374.py) examine les deux premières suites de chaque contexte, en retire les couples déjà présents dans le modèle principal et limite le volume par langue. Les neuf fichiers `phrases_*.idx` contiennent **523 753 propositions**, dont les formes utilisent **6 161 entrées lexicales supplémentaires** par rapport aux vocabulaires des fichiers `predict_*.idx`. Les fichiers occupent 3 362 732 octets. L’ordre de génération importe car les identifiants des mots communs viennent du fichier de prédiction de la même langue.

Chaque entrée PC74 occupe six octets. Le répertoire désigne les 12 bits de poids fort d’une empreinte de 36 bits. Les 24 bits restants, un identifiant sur 16 bits, trois bits pour l’ordre de grandeur des occurrences et cinq bits pour la probabilité logarithmique complètent l’entrée. Le compactage écarte une collision entre deux contextes enregistrés. Une collision avec un contexte inconnu reste possible.

[WindowModel](../android/src/com/zinwa/p26touch/WindowModel.java) réutilise les empreintes des contextes du modèle principal. Il additionne les contributions portant sur le même identifiant avant de sélectionner douze formes distinctes. Les contextes déjà bien représentés reçoivent moins de votes supplémentaires. En chinois, la nouvelle table exige trois caractères et quatre occurrences au minimum. En coréen, le faible volume de texte justifie de garder les observations uniques avec un poids limité. En espagnol, les couples observés deux ou trois fois doivent aussi obtenir un appui du réseau. Les arbres du classement précédent restent inchangés. Les règles et pondérations ont été comparées sur les jeux de développement et de régression. Ces jeux servent désormais à la non-régression et ne constituent plus une évaluation indépendante.

À cette étape, le paquet compresse uniquement les index des dictionnaires `words_*.idx` et `lexicon.idx` parmi les modèles binaires. Le chargement lit en parallèle le lexique étendu et les listes de mots, puis attend les deux résultats avant publication du dictionnaire complet. À partir de quatre langues, deux fils se partagent les listes de mots. Les modèles de prédiction restent accessibles directement depuis le fichier APK. Le [test de génération](generation374.py) vérifie le parcours d’un petit corpus artificiel jusqu’aux douze choix, les doublons, les sources exclues et le changement de contexte.

## Grand modèle de contexte

Le [programme d’entraînement](../scripts/wittenbell374.cpp) traite toutes les transitions observées de longueur de contexte 1 à 5 dans les mêmes deux sources que PC74. Le modèle de départ contient 38 221 883 unités, 35 163 220 contextes et 55 854 387 couples contexte-suite. Pour un contexte de fréquence totale N et de T suites distinctes, la probabilité d’un mot de fréquence c vaut `(c + T × p) / (N + T)`. Le calcul part de la fréquence du mot dans la langue et reprend à chaque étape la probabilité p du contexte plus court. Les contextes répétant le même ensemble d’occurrences participent à cette récurrence.

Le [générateur WB74](../scripts/pack_wb374.py) sélectionne les suites selon la fréquence, la probabilité estimée et l’apport du contexte. Il réutilise les deux vocabulaires précédents et exclut les couples déjà représentés. Chaque ligne occupe six octets. Les cinq bits de probabilité représentent quatre niveaux par facteur deux. Le lecteur accepte jusqu’à trois propositions par contexte. Il combine les contributions avant la sélection des douze candidats. Les poids des réseaux et des arbres sont inchangés. Le modèle sans élagage sert à l’entraînement sur ordinateur. Le paquet distribue une sélection de ses probabilités. Aucun préfixe du banc de mesure ne sert à choisir les contextes à encoder.

Le [compactage réversible](../scripts/compact374.py) sépare les 48 bits inférieurs des clés du lexique dans `tailkeys.idx`, consulté directement en mémoire. Les 16 autres bits proviennent du répertoire. CX74 garde un point de départ pour les transitions de chaque groupe de clés et stocke la longueur des lignes. Les index de prédiction conservent un point de départ toutes les seize lignes. Le bit de poids fort du champ de longueur du réseau identifie ce format. Les lecteurs acceptent également les anciens fichiers. L’option `--restore` reconstruit les fichiers précédents dans un autre dossier.

En complément du filtre appliqué à la génération des index, la complétion après une ou deux lettres conserve la priorité du modèle principal quand son niveau de support atteint au moins 3. Ce niveau correspond à un poids d’au moins quatre observations avant quantification. Le garde-fou porte sur les contributions WB74 de cette longueur de contexte. Les prédictions au début d’un nouveau mot continuent à utiliser les autres règles de pondération. Le [test des préfixes](prefix374.py) distingue le mot suivant et les complétions après une et deux lettres.

## Contextes à mot variable et données enrichies

Le [préparateur](../scripts/enrich374.py) relit les 5 592 629 phrases normalisées utilisées pour les prédictions. Il ajoute les phrases Tatoeba de 23 à 36 unités sur 240 caractères au plus et les questions et réponses coréennes de 3 à 30 blocs de Chatbot_data. Après contrôle de l’empreinte et élimination des doublons dans chaque langue, le nouveau flux compte 62 514 phrases longues et 13 805 énoncés coréens supplémentaires. Certaines sources, notamment Chatbot_data, avaient déjà servi à d’autres composants du clavier. Les [crédits des phrases longues](../android/assets/TATOEBA-LONG.txt) sont inclus dans l’APK.

Le [compteur SK74](../scripts/skip374.cpp) traite 41 630 727 unités. Il estime deux types de probabilités.

- Pour une suite contiguë de une à cinq unités, il lisse les fréquences avec la probabilité issue de la suite plus courte. Le calcul conserve les observations même quand la ligne ne sera pas exportée.
- Pour les quatre motifs `A _ C`, `A B _ D`, `A _ C D` et `A B _`, il remplace exactement une unité déjà tapée par un symbole réservé. Ainsi `je prends le` et `je cherche le` peuvent contribuer à la même distribution `je _ le`. La position à prédire ne fait jamais partie de la clé. Ces estimations reviennent à la fréquence du mot et exigent plusieurs observations concordantes.

Le [compacteur](../scripts/pack_skip374.py) privilégie les suites qui apportent de l’information par rapport au contexte de repli. Il réduit la priorité des motifs déjà bien expliqués par les contextes littéraux, écarte les couples déjà représentés et réutilise le vocabulaire partagé. Le format SK74 garde au plus deux votes de six octets par clé de 36 bits. Il partage avec les autres index le risque résiduel de collision. Les neuf fichiers représentent 613 697 votes dans 556 512 contextes, avec 1 422 formes supplémentaires.

Le [lecteur](../android/src/com/zinwa/p26touch/WindowModel.java) consulte au maximum cinq clés littérales et quatre clés à trou. Il applique les votes avant la sélection des douze propositions. En anglais, turc, espagnol et dans les trois langues asiatiques, les scores complémentaires ne renforcent pas une forme déjà appuyée par les autres tables. En chinois, ils sont suspendus si le contexte principal a un support élevé. La complétion après une ou deux lettres conserve le chemin de calcul précédent. Les poids du réseau et des 112 arbres ne changent pas.

### Réseau séquentiel partagé GR74

Le [préparateur de dialogues](../scripts/dialogues374.py) vérifie les deux instantanés OpenAssistant déjà utilisés et le [lot d’entraînement Aya](https://huggingface.co/datasets/CohereLabs/aya_dataset/blob/main/data/train-00000-of-00001.parquet). Enregistrer ce dernier sous `aya.parquet`. Son empreinte SHA-256 est `51baa85043b569ba117f41516b32d1b0e4e2647fb203a08933f98a556fb1fb06`. La [fiche Aya](https://huggingface.co/datasets/CohereLabs/aya_dataset) décrit les questions et les réponses annotées et la licence Apache 2.0. Les mentions figurent aussi dans [CONTEXT.txt](../android/assets/CONTEXT.txt). Ces sources couvrent surtout des échanges avec un assistant. Elles ne représentent qu’une partie des conversations sur téléphone.

Le partage réserve les arbres OpenAssistant et les paires Aya dont le premier octet de l’empreinte de l’identifiant d’arbre ou de la question est inférieur à 32. Chaque segment compte 3 à 48 unités. Les doublons sont retirés par langue. Seuls les segments dont le premier octet de l’empreinte normalisée vaut au moins 13 peuvent rejoindre l’entraînement. Les apports au flux de SK74 comprennent 288 131 segments d’OASST1, 36 665 d’OASST2 et 77 742 d’Aya. Cela porte le flux disponible à 6 071 486 séquences. Ces ajouts servent à GR74 et à la reconstruction de son vocabulaire de sortie.

La [préparation des entrées](../scripts/inputs374.py) limite par tirage déterministe la contribution des grandes sources. La fréquence des mots pour le vocabulaire est calculée avant ce tirage. Le lot utilisé contient 1 837 034 séquences dont 192 010 ajouts. Il produit 15 590 070 transitions, réparties en 2 763 434 fenêtres de huit pas au maximum. Chaque fenêtre conserve la dernière unité comme début de la suivante. L’état récurrent repart de zéro à chaque fenêtre. Les cases de remplissage ne contribuent pas à la perte. Le coréen est présenté deux fois par époque compte tenu du faible volume.

L’[entraînement](../scripts/sequence374.py) partage une cellule GRU à 48 composantes et une projection à 32 composantes entre les neuf langues. Chaque langue a une tête de sortie à 1 536 classes, dont la classe inconnue. Les formes sont reconnues par une empreinte de 32 bits. Les collisions au sein du vocabulaire sont vérifiées avant export. Une forme extérieure pourrait néanmoins partager une empreinte. Les vecteurs d’entrée et de sortie utilisent un entier signé sur huit bits par composante et une échelle par ligne. Le cœur récurrent conserve la précision simple. Le fichier `sequence.idx` occupe 1 334 508 octets.

En turc et coréen, l’entrée du mot reçoit aussi trois vecteurs de fragments. Le début couvre jusqu’à trois caractères en turc et deux syllabes en coréen. La fin couvre séparément le dernier caractère et les deux derniers caractères disponibles. Les fragments sont regroupés par hachage dans 2 048 cases par langue. Des mots inconnus peuvent ainsi partager des indices sans qu’une nouvelle forme soit inventée. Il ne s’agit pas d’une analyse linguistique complète des racines et des affixes.

Le [lecteur](../android/src/com/zinwa/p26touch/SequenceModel.java) reconstruit le contexte depuis les huit dernières unités au plus. Au début du classement, les douze candidats proviennent du générateur de fenêtres et d’index. Le réseau ajuste les écarts entre les scores des candidats en comparant ses probabilités relatives aux probabilités du réseau précédent. Il ignore les sorties inconnues ou trop peu probables, limite la correction à trois unités logarithmiques avant pondération, puis préserve la première suggestion. Les entrées personnelles, les règles finales du clavier et la complétion après une lettre restent séparées. La construction `81aba76c` s’arrêtait à ce reclassement. Le repli sans GR74 conserve le classement par arbres.

| Langue | Quand GR74 reclasse les douze | Poids |
|---|---|---:|
| Français | Une des deux dernières unités est inconnue du réseau de fenêtres | 0,12 |
| Anglais | Moins de trois unités de contexte et niveau de support inférieur à quatre | 0,04 |
| Turc | Dernière unité inconnue du réseau de fenêtres | 0,25 |
| Allemand | Masse des sorties inconnues d’au moins 24 % | 0,04 |
| Espagnol | Une des deux dernières unités est inconnue du réseau de fenêtres | 0,04 |
| Italien | Au moins trois unités et niveau de support inférieur à deux | 0,25 |
| Chinois | Niveau de support inférieur à quatre | 0,12 |
| Coréen | Moins de trois unités et niveau de support inférieur à quatre | 0,12 |
| Japonais | Niveau de support inférieur à quatre | 0,04 |

Le niveau de support est le code quantifié du contexte principal. Les variantes ont été examinées sur la calibration et filtrées avec les contrôles historiques. Cette sélection limite la portée des résultats historiques. Les deux lots Aya et les variantes témoins ont été mesurés après fixation du paquet.

### Génération de nouvelles propositions à partir de GR74

Le [générateur](../android/src/com/zinwa/p26touch/SequenceModel.java) fonctionne après le classement, avant les règles d’affichage. Il conserve les deux premiers rangs et remplace au plus une des douze formes. Il intervient uniquement sur la prédiction du mot suivant. La saisie partielle, l’apprentissage et la validation d’un mot par la touche Espace gardent leurs propres règles.

- [GO74](../scripts/outputs374.py) reconstruit les 1 535 formes de chaque langue à partir du même flux public que le réseau. L’export compare les couples empreinte et identifiant à ceux des poids GR74. La classe zéro, réservée aux inconnus, est exclue. À la lecture, chaque forme doit redonner son identifiant dans la langue active. Sans cet index, le clavier conserve le reclassement de la construction précédente.
- [OB74](../scripts/output_bias374.py) contient 294 000 associations entre un contexte et une classe de sortie. Le [compteur](../scripts/wittenbell374.cpp) en mode `--outputs` utilise les sources 1 à 5 de SK74 et le lissage de Witten-Bell. L’export élimine les couples déjà représentés dans les index consultés, les contextes d’une seule unité et les probabilités inférieures à 7 %. Une observation unique exige au moins trois unités et 12 %. Les limites par langue, en milliers, sont 38, 65, 40, 24, 20, 46, 23, 8 et 30 dans l’ordre FR, EN, TR, DE, ES, IT, ZH, KO et JA.
- Une entrée occupe cinq octets. Les douze bits supérieurs de sa clé de 32 bits adressent un répertoire. L’enregistrement contient les vingt autres bits, onze bits de classe, quatre de probabilité quantifiée et un indicateur de répétition. On conserve au plus trois associations par clé. L’export écarte les collisions détectées. Un contexte absent peut toujours partager l’empreinte d’un contexte connu.

La projection complète évalue les 1 536 scores avec les mêmes poids en [Java](../android/src/com/zinwa/p26touch/SequenceModel.java) et en [ARM64](../daemon/swipe_filter.cpp). Elle se déclenche si un contexte apporte un vote ou si le douzième choix latin est connu de GR74, sans observation directe et de score inférieur à −2,3. L’état récurrent est limité à huit unités et reconstruit à chaque requête.

Avec un vote, le score additionne le logarithme naturel de la probabilité quantifiée, 0,22 fois l’écart au meilleur score neuronal connu et un bonus de 0,45 dès trois unités. On ignore les écarts inférieurs à −10. Un score combiné d’au moins −3,5 permet de concourir au dernier rang. Pour atteindre le troisième rang, il faut dépasser −1,75 plus la moitié du troisième score, ou −2,5 plus cette moitié en italien. Le chinois et le japonais utilisent respectivement des seuils absolus de −2 et −2,5. La proposition déjà en troisième position est protégée dès 12,5 % de masse observée, ou 3 % en chinois. L’espagnol exige aussi une observation répétée pour avancer dans le trio.

En l’absence de vote suffisamment fort, le réseau peut encore compléter les listes latines. Le meilleur mot absent parmi ses treize meilleures classes doit rester à 2,5 unités du maximum au plus et dépasser de plus de 3 le score neuronal de la dernière forme. Ce remplacement reste au douzième rang. Treize classes suffisent à trouver au moins une forme extérieure à une liste de douze lorsque le vocabulaire est valide. En cas d’égalité, la classe de plus petit indice passe en premier.

Les règles d’activation ont été examinées sur la calibration et sur les régressions observées pendant les essais. Les jeux historiques servent donc aussi à choisir entre des variantes. Les résultats décrivent ces jeux et ne donnent pas une estimation indépendante de l’usage quotidien.

### Calcul du Swipe

Le [filtre ARM64](../daemon/swipe_filter.cpp) traite en premier les touches de fin les plus proches. Pour chaque point il utilise le plus grand écart absolu des deux axes comme borne inférieure de la distance euclidienne. Le cumul conserve 32 bits et la marge inclut l’arrondi de la trajectoire quantifiée. Seuls les candidats qui ne peuvent plus rejoindre les trois meilleurs sont éliminés par cette étape. Les candidats restants passent par le calcul original de distance et le classement Java dans l’ordre du dictionnaire.

Le [décodeur](../android/src/com/zinwa/p26touch/GlideDecoder.java) calcule les distances des coordonnées normalisées en double précision. Un cache de 256 emplacements par fil réutilise le tracé théorique de mots publics. Il est invalidé au changement de géométrie du clavier. Il ne contient ni trajectoire de l’utilisateur ni mot appris. Le service `p26-touchd` reste inchangé.

### Stockage et chargement

Les index de travail restent lisibles sur ordinateur. Lors de la compilation, [sections374.py](../scripts/sections374.py) place les répertoires, les clés à largeur fixe et les votes en colonnes, puis compresse chaque fichier entier avec zlib. Les 45 tables `predict`, `context`, `skip`, `wb` et `phrases` utilisent le conteneur SC74, stocké sans deuxième compression dans le ZIP. Les autres index, notamment GO74 et OB74, restent directement accessibles. [ModelData](../android/src/com/zinwa/p26touch/ModelData.java) contrôle la taille et la disjonction des plages. Le [décodeur ARM64](../daemon/swipe_filter.cpp) ou son repli Java restaure les octets dans un tampon direct. La lecture de l’ancien format SZ74 reste disponible. La reconstruction est vérifiée au moment de la compilation et sur Android.

Au premier démarrage multilingue, le chargeur prépare en parallèle jusqu’à cinq modèles. Il publie d’abord une liste calculée par le modèle complet de la langue principale du mode de saisie actif, puis active la détection parmi toutes les langues sélectionnées. Lors d’un démarrage à froid avec plusieurs langues, le [chargeur](../android/src/com/zinwa/p26touch/GlideDecoder.java) soumet les quatre lectures indépendantes de la langue principale avant le travail qui consomme leurs résultats. Le nombre de lecteurs reste plafonné à cinq. Les calculs gardent leur ordre habituel et les tables restent privées jusqu’à la publication de la liste complète de la langue. À partir de quatre modèles à charger avec la bibliothèque native, l’index public WD73 se construit pendant la préparation des langues secondaires, dès que la première langue est prête. L’application attend toutes les lectures avant de publier le dictionnaire Swipe complet. Lors d’un changement de réglage, le clavier conserve l’état précédent jusqu’au remplacement complet. Le banc distingue le délai avant la première liste, le délai interne de préparation de tous les modèles et le délai jusqu’au Swipe utilisable.


## Régénération

Utiliser une copie dédiée à la génération et une copie intacte de la v3.7.3 pour `PREVIOUS`. `DATA` et `PREVIOUS` désignent des chemins absolus. La préparation utilise Python 3.11.15, NumPy 2.4.6, PyTorch 2.16.0, scikit-learn 1.9.1, PyArrow 27.0.0, DuckDB, Clang C++20, JDK 21 et le SDK Android 35. Le réentraînement peut changer les poids selon le matériel et les bibliothèques. À partir des poids et des comptages conservés, les 36 index intermédiaires, les 36 fichiers de caractéristiques puis les dix fichiers finaux de prédiction et de classement ont été reproduits octet par octet.

```bash
python3 scripts/prepare374.py "$DATA"
python3 scripts/extra374.py "$DATA"
python3 scripts/learn374.py "$DATA" tr fr es de it en --device mps
python3 scripts/learn374.py "$DATA/mixed" ko zh ja --epochs 4 --device mps
clang++ -O3 -std=c++20 -isysroot "$(xcrun --show-sdk-path)" scripts/ngram374.cpp -o "$DATA/ng"
for lang in fr en tr de es it zh ko ja
do
    "$DATA/ng" "$DATA/text_$lang.txt" "$DATA/residual_$lang.txt" 190000
done
python3 scripts/stems374.py "$DATA"
for lang in ko zh ja
do
    cp "$DATA/mixed/lm_$lang.npz" "$DATA/lm_$lang.npz"
done
python3 scripts/pack374.py "$DATA" --base "$PREVIOUS/android/assets"
WORK="$(mktemp -d)"
mkdir -p "$DATA/conv"
python3 scripts/rank_corpus374.py "$DATA"
python3 scripts/adapt374.py "$DATA" de zh tr ja fr es it ko en --device mps
# Après génération des eval_*.tsv décrits plus bas
python3 tests/split374.py "$DATA"
clang++ -O3 -std=c++20 -isysroot "$(xcrun --show-sdk-path)" scripts/evidence374.cpp -o "$WORK/evidence"
for lang in fr en tr de es it zh ko ja
do
    "$WORK/evidence" "$DATA/text_$lang.txt" "$DATA/nonfiction_$lang.txt" "$DATA/evidence_$lang.txt"
    "$WORK/evidence" "$DATA/text_$lang.txt" "$DATA/nonfiction_$lang.txt" "$DATA/conv/evidence_$lang.txt" --conversation
done
python3 scripts/assemble374.py variants "$DATA" "$WORK"
python3 scripts/samples374.py "$DATA" "$WORK"/opt{1,2,4,5}
OMP_NUM_THREADS=4 LOKY_MAX_CPU_COUNT=4 python3 scripts/fit_shortlist374.py "$WORK/shortlist.idx" "$WORK"/opt{1,2,4,5}
python3 scripts/assemble374.py assemble "$DATA" "$WORK"
cp "$WORK"/assets/*.idx android/assets/
clang++ -O3 -std=c++20 -Wall -Wextra -Werror -isysroot "$(xcrun --show-sdk-path)" scripts/continuations374.cpp -o "$WORK/continuations"
for lang in fr en tr de es it zh ko ja
do
    "$WORK/continuations" "$DATA/text_$lang.txt" "$WORK/counts_$lang.txt"
done
python3 scripts/pack_continuations374.py "$WORK"
mkdir -p "$WORK/wb"
python3 scripts/rank_corpus374.py "$DATA" --wb --output "$WORK/dev"
python3 tests/split374.py "$DATA" "$WORK/dev" --wb
clang++ -O3 -std=c++20 -Wall -Wextra -Werror -isysroot "$(xcrun --show-sdk-path)" scripts/wittenbell374.cpp -o "$WORK/teacher"
for lang in fr en tr de es it zh ko ja
do
    "$WORK/teacher" "$DATA/text_$lang.txt" "$WORK/wb/$lang"
done
python3 scripts/pack_wb374.py "$WORK/wb"
python3 scripts/compact374.py android/assets "$WORK/packed"
cp "$WORK/packed/"*.idx android/assets/
python3 scripts/enrich374.py "$DATA" "$WORK/full"
cp "$WORK/full/TATOEBA-LONG.txt" android/assets/
python3 tests/split374.py "$DATA" "$WORK/dev" --wb --enriched "$WORK/full"
mkdir -p "$WORK/counts"
clang++ -O3 -std=c++20 -Wall -Wextra -Werror -isysroot "$(xcrun --show-sdk-path)" scripts/skip374.cpp -o "$WORK/skip374"
for lang in fr en tr de es it zh ko ja
do
    "$WORK/skip374" "$WORK/full/text_$lang.txt" "$WORK/counts/$lang"
done
python3 scripts/pack_skip374.py "$WORK/counts"
python3 scripts/dialogues374.py "$DATA" "$WORK/full" "$WORK/dialogue"
python3 scripts/inputs374.py "$WORK/dialogue" "$WORK/seq"
python3 scripts/sequence374.py "$WORK/seq" --device mps
cp "$WORK/seq/sequence.idx" android/assets/
python3 tests/split374.py "$DATA" "$WORK/dev" --wb --enriched "$WORK/dialogue"
python3 scripts/outputs374.py "$WORK/dialogue" android/assets/sequence.idx android/assets/outputs.idx
mkdir -p "$WORK/outbias"
for lang in fr en tr de es it zh ko ja
do
    "$WORK/teacher" "$WORK/full/text_$lang.txt" "$WORK/outbias/$lang" --outputs
done
python3 scripts/output_bias374.py "$WORK/outbias" android/assets/outputs.idx android/assets/output_bias.idx
python3 tests/outputs374.py
python3 tests/packed374.py
python3 tests/generation374.py
python3 tests/sequence374.py
bash scripts/build.sh
python3 tests/assets374.py
python3 tests/learning374.py
```

Pour une exécution sans MPS, utiliser `--device cpu`. Les contrôles de [tests/assets374.py](assets374.py) portent notamment sur les répertoires, les adresses, la taille et la validité UTF-8 des index, la distribution, les langues et les composants natifs.

## Mesures comparables

Produire `eval_*.tsv` dans une copie de la v3.7.3 avec `python3 scripts/train_lm.py "$DATA" --eval-only`. Utiliser cette même copie pour `scripts/dialogue.py` et les trois exécutions de `scripts/blind_context.py` décrites dans la [fiche précédente](models-v373.md). Conserver les fichiers `chat_test_*.tsv` de 778 positions pour la comparaison. Les fichiers `conversation_*.tsv` sont un diagnostic voisin. Ils ne constituent pas une seconde série indépendante. Pour les bancs historiques, copier chaque `assistant_test_LANG.tsv` sous le nom `assistant_LANG.tsv`. Utiliser des dossiers distincts pour les deux versions du code.

```bash
python3 scripts/independent374.py "$DATA"
python3 scripts/blind374.py "$DATA"
python3 scripts/blind_context.py "$DATA" "$DATA/fourth" --fourth
python3 tests/eval374.py "$DATA" "$DATA/third"
python3 tests/eval374.py "$DATA" "$DATA/fourth"
python3 tests/eval374.py "$DATA/third" split
python3 tests/eval374.py "$DATA" new
python3 tests/eval374.py "$DATA" blind
python3 tests/eval373.py "$DATA"
python3 tests/full_context374.py "$DATA"
python3 tests/full_context374.py "$DATA" --expand
python3 tests/prefix374.py "$DATA"
python3 tests/language_matrix.py "$DATA"
python3 tests/profile373.py "$DATA"
python3 tests/eval372.py "$DATA" "$DATA/first"
python3 tests/eval372.py "$DATA" "$DATA/second"
python3 tests/after_key374.py --export "$DATA"
```

Pour comparer les anciens poids, appeler le chemin absolu du même `tests/eval374.py` depuis la copie de la v3.7.3. Le script compile le décodeur du répertoire courant. [independent374.py](../scripts/independent374.py) retire les correspondances exactes avec les flux d’entraînement et les corpus antérieurs parcourus. Cette procédure ne supprime pas toutes les paraphrases ni les contextes communs. Les 22 606 requêtes courtes supplémentaires décrivent des instructions adressées à un assistant vocal. Les petits lots de discussions sont rapportés séparément. Les tests Android sont décrits dans le [guide du banc](device/README.md).

Le [contrôle de séparation](split374.py) reconstitue les 8 664 cas historiques dans l’ordre et vérifie leurs empreintes contre les empreintes des phrases de calibration. Ces dernières restent hors de l’APK. Le [contrôle apparié](paired374.py) nécessite une copie de la construction de référence avec ses propres sources, scripts et index. Il désactive les arbres et les deux étapes récurrentes pour le témoin brut dans une JVM temporaire, maintient les règles d’affichage dans les trois passages et compte les gains et pertes sur les mêmes positions. Avec `--pool`, les deux constructions doivent renvoyer douze candidats. Voir la [comparaison des générateurs](device/README.md).

Le [diagnostic sans élagage](full_context374.py) mesure les douze candidats avant les règles d’affichage et sans apprentissage personnel. Il matérialise les contextes utiles sur ordinateur et ne produit aucun index embarqué. L’option `--expand` évalue aussi une liste élargie. Les douze mots les plus fréquents de l’ensemble d’entraînement et toutes les suites observées des suffixes de chaque préfixe concourent pour les douze premières places du modèle de comptage. Le classement combiné réunit ces gagnants avec les propositions du moteur embarqué. Il ajoute au logarithme du rang initial une pénalité égale à la moitié du logarithme négatif de la probabilité interpolée. Les candidats extérieurs au classement initial reçoivent le rang 13. Le score le plus faible l’emporte.

### Contrôle complémentaire sur les phrases longues

[long374.py](long374.py) sélectionne dans chaque langue les 500 premières phrases Tatoeba distinctes de 23 à 36 unités au maximum, en limitant le texte à 240 caractères et le premier octet de l’empreinte aux valeurs 3 à 12. Les phrases utilisées par WB74 pour Tatoeba comptent 3 à 22 unités. SK74 utilise aussi les phrases longues dans la tranche 13 à 255, séparée des phrases de ce contrôle. Le test retient chaque position après cinq unités. Il exclut tout couple « cinq unités précédentes, suite attendue » déjà vu dans les jeux fournis ou dans ce test. Il écrit les entrées dans un nouveau dossier temporaire. Une langue sans phrase admissible ne fournit aucune mesure.

```bash
python3 tests/long374.py "$DATA" "$WORK/long" "$DATA"/{first,second,third,fourth}
scorer="$PWD/tests/eval374.py"
(cd "$INITIAL" && python3 "$scorer" "$WORK/long" blind)
python3 "$scorer" "$WORK/long" blind
```

### Contrôle après fixation de SK74 et variantes

Le [second tirage](reserve374.py) retient une autre position de chaque phrase courte Tatoeba réservée dont le premier octet est compris entre 3 et 12. Il exclut tout couple entre les cinq dernières unités disponibles et la réponse qui apparaît déjà dans les jeux fournis. Il garde au plus 5 000 positions par langue, triées par empreinte. Les phrases peuvent avoir déjà servi lors des précédentes évaluations. Ces positions ne constituent donc pas un corpus indépendant.

Le [test des variantes](experts374.py) reconstruit le décodeur sur l’ordinateur. Il mesure successivement le modèle précédent sans SK74, le modèle enrichi limité aux suites contiguës, le modèle avec les quatre motifs entraîné sur le flux d’origine de `prepare374.py`, puis la construction complète. La variante contiguë ne réattribue pas l’espace des motifs retirés. Le contrôle [learning374.py](learning374.py) vérifie séparément le passage d’un exemple artificiel au lecteur Java et la reconstruction des 45 fichiers de l’APK.

Les commandes ci-dessous supposent que `$DATA` désigne une copie du dossier de mesure et que `$WORK/long` existe. La calibration de ce dossier est celle de WB74, sur quatre colonnes.

```bash
cp "$WORK"/dev/calibrate_*.tsv "$DATA/"
python3 tests/reserve374.py "$DATA" "$WORK/long" "$WORK/reserve" "$DATA"/{first,second,third,fourth}
scorer="$PWD/tests/eval374.py"
(cd "$INITIAL" && python3 "$scorer" "$WORK/reserve" blind)
python3 "$scorer" "$WORK/reserve" blind
mkdir -p "$WORK/basecounts"
for lang in fr en tr de es it zh ko ja
do
    "$WORK/skip374" "$DATA/text_$lang.txt" "$WORK/basecounts/$lang"
done
python3 scripts/pack_skip374.py "$WORK/basecounts" "$WORK/baseassets"
python3 tests/experts374.py "$DATA" "$WORK/baseassets" "$WORK/reserve"
python3 tests/full_context374.py "$DATA" --expand --enriched "$WORK/full"
python3 tests/support374.py "$DATA" "$WORK/full"
```

### Validation du réseau après fixation de l’APK

Les poids GR74 ont été entraînés avec PyTorch 2.16.0 sur Metal, cinq époques et des lots de 1 024 fenêtres. La graine des deux générateurs est 374. Les poids intermédiaires sont des fichiers de travail locaux et le lecteur charge `sequence.idx`, `outputs.idx` et `output_bias.idx` pour la branche récurrente. Le paramètre `--export-only` reconstruit cet index depuis le fichier `weights.pt` et les fichiers `words_*.npy`. Le contrôle [sequence374.py](sequence374.py) compare le lecteur Java au calcul d’une cellule PyTorch construite depuis les poids **déjà quantifiés**. Il couvre chaque langue et chaque longueur de une à huit unités, les fragments de mots inconnus, les entrées vides et les erreurs de format.

Le [tirage Aya](dialogues374.py) prend les questions et les réponses dans les paires réservées du seul lot public `train`. Il vérifie qu’aucune séquence complète retenue n’appartient à l’entraînement de GR74 dans la langue mesurée. Il conserve séparément 490 cas dont l’octet d’empreinte de phrase va de 3 à 12 et 10 863 autres dont l’octet vaut au moins 13 mais dont la paire a été réservée en amont. Ces séries ne constituent pas le lot de test officiel Aya. Des formulations voisines et des fragments peuvent exister ailleurs.

Sans `--outputs`, le [banc des variantes](recurrent374.py) désactive GO74 et OB74 pour reproduire les comparaisons historiques. Il désactive GR74 dans une copie temporaire, évalue le reclassement GR74 puis charge séparément un témoin sans fragments turcs et coréens et un témoin sans les nouveaux dialogues. Les deux derniers entraînements sont lancés par les commandes ci-dessous. Le témoin sans fragments conserve les mêmes lots et désactive les entrées supplémentaires à l’entraînement comme à l’inférence. Le témoin sans données supplémentaires recalcule aussi les vocabulaires et les fenêtres. L’effet mesuré inclut cette différence de volume et de composition. Les variantes partagent les mêmes paramètres de classement. Le contrôle refuse toute modification du premier choix ou du contenu des douze candidats par GR74 avant les règles d’affichage.

```bash
python3 tests/dialogues374.py "$WORK/dialogue" "$WORK/held"
python3 tests/recurrent374.py "$DATA" "$WORK/held" "$WORK/reserve" "$WORK/long" > "$OUT/ablation-gr74.log"
mkdir "$WORK/no_parts"
cp "$WORK/seq/"*.npy "$WORK/no_parts/"
python3 scripts/sequence374.py "$WORK/no_parts" --device mps --words-only
python3 scripts/inputs374.py "$WORK/full" "$WORK/no_aug"
python3 scripts/sequence374.py "$WORK/no_aug" --device mps
python3 tests/recurrent374.py "$DATA" "$WORK/held" "$WORK/reserve" "$WORK/long" --controls-only --words "$WORK/no_parts" --base "$WORK/no_aug" > "$OUT/ablation-controls.log"
python3 tests/sequence374.py > "$OUT/sequence.log"
python3 tests/reach374.py "$DATA" > "$OUT/reach.log"
python3 tests/recurrent374.py "$DATA" "$WORK/held" "$WORK/reserve" "$WORK/long" --outputs > "$OUT/ablation-main.log"
python3 tests/proposals374.py "$DATA" > "$OUT/proposals.log"
python3 tests/full_context374.py "$DATA" --expand --enriched "$WORK/dialogue"
python3 tests/support374.py "$DATA" "$WORK/dialogue"
```

Dans [paired374.py](paired374.py), `raw` désactive les arbres, le reclassement récurrent et la nouvelle génération. La comparaison `previous` contre `release` de [recurrent374.py](recurrent374.py) avec `--outputs` isole l’ajout de GO74 et OB74 à GR74. Elle exige douze formes distinctes et un premier choix inchangé avant affichage. Les témoins entraînés avec d’autres vocabulaires restent réservés au reclassement.

[reach374.py](reach374.py) reproduit la limite de l’ancien reclassement seul. [proposals374.py](proposals374.py) distingue les projections effectuées, les formes réellement ajoutées et leur présence après affichage. Pour son diagnostic, il évalue aussi la sortie brute systématiquement, après avoir enregistré la réponse réelle du clavier. Il ne transmet jamais la réponse attendue au décodeur. [outputs374.py](outputs374.py) confronte toutes les entrées de contexte au lecteur Java et teste les défauts de format, les égalités, la classe inconnue et la génération sans OB74.

### Contrôle de l’apport des scores du réseau

Lancer ce [contrôle](holdout_outputs374.py) après avoir fixé les paramètres et l’APK. Le script écrit ses échantillons dans un dossier temporaire. Il sélectionne les arbres OpenAssistant et les paires Aya réservés en amont, puis écarte les phrases d’entraînement de la langue, les doublons et les contextes déjà testés. Pour la comparaison des contextes, on retient les cinq dernières unités au plus. Une seule nouvelle position est tirée dans chaque phrase, à partir des octets 8 à 11 de son empreinte en comptant depuis zéro. Une phrase déjà évaluée à une autre position peut être conservée. Le jeu reste dépendant des corpus existants.

```bash
python3 tests/proposals374.py "$DATA" --without-bias > "$OUT/head-only.log"
python3 tests/holdout_outputs374.py "$DATA" "$WORK/dialogue" "$WORK/held" "$WORK/reserve" "$WORK/long" \
    "$DATA"/{first,second,third,fourth} > "$OUT/independent.log"
```

Le test évalue quatre configurations dans une JVM temporaire. Toutes conservent le reclassement initial de GR74 et les règles d’affichage.

| Identifiant | Étape de génération |
|---|---|
| `previous` | Désactivée |
| `head` | Sorties récurrentes et formes GO74 sans les observations OB74 |
| `flat` | Même génération avec OB74 et scores des 1 536 classes ramenés à zéro uniquement pour cette étape |
| `full` | Sorties récurrentes et observations OB74 comme dans l’APK |

Le témoin `flat` conserve les règles de sélection et les seuils choisis pour le système complet. Il neutralise aussi les filtres qui reposent sur les écarts entre scores. Comparer les totaux de réussite ne garantit pas que les mêmes positions réussissent. Les totaux de `previous` et `full` sur la série principale doivent reproduire ceux du banc des variantes.
