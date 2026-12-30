# Rejeu de frappe sur P26

Cette application temporaire de test sans autorisations ouvre son propre champ Android. Elle exige TouchSuite comme clavier actif, le périphérique `p26-virtual-kbd`, un écran déverrouillé et la disposition QWERTZ du P26. Activer les corrections et les majuscules de début de phrase. Le champ interdit l’apprentissage personnalisé. Les actions Envoyer et Rechercher sont interceptées localement. Les champs sensibles ne reçoivent que du texte fictif.

Le banc envoie les événements d’appui et de relâchement à Android avec les codes de balayage des touches, puis compare le texte réellement présent, espaces et sauts de ligne compris. Il s’arrête si le champ perd le focus. Il ne teste ni les contacts mécaniques ni le capteur tactile.

Depuis la racine du dépôt, définir `SERIAL` avec l’identifiant du P26 visible dans `adb devices`. Vérifier que le paquet de test est absent. Le script utilise JDK 21, Android SDK 35 et les Build Tools 35.0.0. La clé de test reste dans le dossier temporaire.

```bash
out="$(mktemp -d)"
bash tests/device/build.sh "$out"
cd "$out"
adb -s "$SERIAL" install -t --no-incremental validation.apk
```

Activer uniquement le français puis exécuter la première série. Laisser le téléphone connecté et ne pas intervenir pendant les frappes.

```bash
python3 check.py fr --serial "$SERIAL"
```

Ajouter l’anglais dans TouchSuite avant la seconde série.

```bash
python3 check.py both --serial "$SERIAL"
```

Depuis la v3.7.0, les séries supplémentaires couvrent quatre autres langues latines et trois modes asiatiques. Pour chaque commande, activer uniquement la langue correspondante dans TouchSuite. En mode coréen, les codes représentent les positions physiques 2-Bulsik. Sur le QWERTZ testé avec inversion Y/Z, la touche physique du haut située après T est notée `z`. La comparaison vérifie aussi l’absence d’espace après les conversions chinoises et japonaises.

```bash
python3 check.py tr --serial "$SERIAL"
python3 check.py de --serial "$SERIAL"
python3 check.py es --serial "$SERIAL"
python3 check.py it --serial "$SERIAL"
python3 check.py zh --serial "$SERIAL"
python3 check.py ja --serial "$SERIAL"
python3 check.py ko --serial "$SERIAL"
```

Rétablir les langues initiales. Retirer le paquet temporaire même en cas d’échec. La comparaison hors ligne relit les journaux et régénère les tableaux TSV sans utiliser ADB.

```bash
adb -s "$SERIAL" uninstall local.p26.validation
python3 check.py all
```

Dans les scénarios, `~` indique Entrée, `<` un retour arrière, `|` un déplacement du curseur suivi de son retour, et `#` une modification externe du préfixe. Les durées incluent les pauses entre les événements et les échanges Android.

## Mesure du Swipe sur le processeur du téléphone

Le banc sans interface [Measure.java](bench/Measure.java) charge le DEX et les dictionnaires de l’APK fourni dans un paquet de test distinct. Le script contrôle la signature de l’APK et l’identité des octets du DEX recopié. Utiliser uniquement une compilation de confiance. La disposition QWERTZ et les masques sont enregistrés dans le paquet temporaire. Aucune préférence du clavier installé ne change. Les masques 1, 3, 63 et 511 correspondent au français, au français avec anglais, aux six langues latines et aux neuf langues.

Depuis la racine du dépôt, après avoir vérifié que le paquet de mesure est absent, lancer la séquence suivante pour chaque APK à comparer.

```bash
bench="$(mktemp -d)"
bash tests/device/bench/build.sh dist/P26TouchSuite.apk "$bench"
adb -s "$SERIAL" install -t --no-incremental "$bench/benchmark.apk"
for mask in 1 3 63 511; do
    adb -s "$SERIAL" shell am instrument -w -r -e mask "$mask" local.p26.benchmark/.Measure
done
adb -s "$SERIAL" uninstall local.p26.benchmark
```

Le résultat WORDS donne le nombre de tracés synthétiques et les réussites au premier choix ou parmi les trois candidats. Six mots par langue latine active sont tracés deux fois, avec et sans décalages. Chaque lancement mesure un processus neuf, avec 60 passages de chauffe et 200 mesures du même tracé de 10 points. Vérifier la présence de `SWIPE` et du code final `-1` dans chaque sortie.

## Comparaison v3.7.1 et v3.7.2

Exécuter cette section depuis le tag `v3.7.2`. Le pilote v3.7.3 utilise des méthodes et des classes apparues dans la nouvelle version. Conserver les sorties historiques pour les comparaisons.

Le banc de frappe comprend 1 500 essais. Les quatre séries TR, DE, ES et IT utilisent chacune 300 variantes générées, avec une pause demandée de 8 ms par touche. La série d’édition contient une vérification de « merci abi a demain ». Les séries FR et FR + EN conservent leurs temporisations longues pour les essais de la touche Entrée.

Pour comparer les deux versions de Swipe, conserver les sorties de chaque version séparément. Le paquet de test réutilise la même clé temporaire pour les deux APK. Les masques individuels suivent l’ordre FR, EN, TR, DE, ES, IT, ZH, KO et JA. Le banc charge aussi la bibliothèque ARM64 si elle est présente dans l’APK.

```bash
bench="$(mktemp -d)"
for version in 371 372; do
    bash tests/device/bench/build.sh "$APKS/$version.apk" "$bench"
    adb -s "$SERIAL" install -t -r --no-incremental "$bench/benchmark.apk"
    for mask in 1 3 63 511 2 4 8 16 32 64 128 256; do
        adb -s "$SERIAL" shell am instrument -w -r -e mask "$mask" local.p26.benchmark/.Measure > "$bench/$version-$mask.txt"
    done
done
adb -s "$SERIAL" uninstall local.p26.benchmark
python3 tests/device/bench/report.py "$bench"
```

Pour chaque langue seule, SAMPLE donne les résultats sur 600 entrées tirées de manière reproductible parmi les 20 000 premières, limitées aux séquences de 3 à 12 lettres. Chaque mot suit les centres des touches puis une variante avec perturbation. Les lectures explicites des dictionnaires fournissent les positions pour les trois langues asiatiques. Les dictionnaires servent ici de source des trajectoires idéales. Cette mesure favorise les mots connus du moteur et ne mesure pas la reconnaissance de gestes spontanés. Les indicateurs path50 et path95 portent sur ces parcours variés. Les temps p50_ms et p95_ms utilisent le tracé fixe historique.

Pour les deux versions, le banc active et désactive la présélection native sur 2 500 tracés aléatoires par masque puis compare les listes ordonnées. Un écart, l’absence de la bibliothèque ou un nombre insuffisant de résultats non vides fait échouer la série.

Le répertoire de mesure intègre les premières entrées des dictionnaires sources comme données de test sous des noms distincts. Le DEX exécuté et les index de production viennent de l’APK signé. En v3.7.2, `early_ms` mesure le temps depuis la demande de chargement du décodeur jusqu’au retour de la première liste après « je ». Le masque de langues change, la requête reste fixe. Ce temps exclut le lancement du processus et le dessin de la barre. `load_ms` inclut les dictionnaires, le Swipe et les lectures. Un argument `-e quick 1` limite le banc au démarrage. Sur un ancien DEX, `early_ms=0` indique l’absence de ce signal.

## Vérification des mises à jour hors ligne

Le banc utilise un paquet de test distinct sans permission réseau ni droit d’installation. Il génère deux clés temporaires et plusieurs APK fictifs. Il teste le tri des versions, les métadonnées, les redirections autorisées, les erreurs de taille, d’empreinte, de signature, de paquet et de version ainsi que l’annulation et le nettoyage du cache. Définir `SERIAL` pour un téléphone de test ou un émulateur Android 15.

```bash
out="$(mktemp -d)"
bash tests/device/updates/build.sh "$out"
adb -s "$SERIAL" install -t --no-incremental "$out/updates.apk"
adb -s "$SERIAL" shell am instrument -w -r local.p26.updates/com.zinwa.p26touch.UpdateTests
adb -s "$SERIAL" uninstall local.p26.updates
```

Le résultat attendu est `PASS 29 updater checks` avec le code final `-1`. Pour le parcours complet, utiliser un émulateur isolé et une compilation de test portant un numéro et un code de version inférieurs à ceux de la publication stable. La signature doit être identique. Vérifier le report, le retour par le bouton **Mises à jour**, le téléchargement, le refus et la confirmation de l’installation Android. Comparer ensuite l’empreinte du paquet installé avec celle de la publication. Ne pas distribuer cette compilation de test.

## Latence des prédictions sur le DEX de production

La commande suivante utilise les fichiers `eval_*.tsv` décrits dans [la préparation des données](../models-v372.md). Le troisième argument du script les place uniquement dans le paquet temporaire. Le test sans permission exécute la méthode de prédiction du DEX de production, avec l’historique et sans les groupes de mots. Les durées excluent la création des lignes de test, le dessin de la barre et la lecture dans l’éditeur. Les compteurs de réussite doivent être identiques à ceux de la JVM sur le même lot.

```bash
bench="$(mktemp -d)"
bash tests/device/bench/build.sh dist/P26TouchSuite.apk "$bench" "$DATA"
adb -s "$SERIAL" install -t --no-incremental "$bench/benchmark.apk"
for mask in 1 2 4 8 16 32 64 128 256; do
    adb -s "$SERIAL" shell am instrument -w -r -e predictions 1 -e mask "$mask" local.p26.benchmark/.Measure
done
adb -s "$SERIAL" uninstall local.p26.benchmark
```

## Banc de la v3.7.3

Les trois paquets temporaires utilisent des données de test. Les commandes ci-dessous supposent un appareil autorisé et dépourvu de `local.p26.benchmark`. Définir `DATA` selon les [instructions de reproduction](../models-v373.md). Le pilote appelle le DEX et la bibliothèque de l’APK signé. Il sélectionne explicitement le mode latin pour les essais multilingues. Les douze configurations utilisent QWERTZ pour les gestes. Les masques individuels suivent l’ordre FR, EN, TR, DE, ES, IT, ZH, KO et JA.

```bash
set -eu
bench="$(mktemp -d)"
bash tests/device/bench/build.sh dist/P26TouchSuite.apk "$bench" "$DATA"
adb -s "$SERIAL" install -t --no-incremental "$bench/benchmark.apk"
measure_p26() {
    local output="$1"
    shift
    adb -s "$SERIAL" shell am instrument -w -r "$@" local.p26.benchmark/.Measure > "$bench/$output.txt"
    grep -q '^INSTRUMENTATION_CODE: -1' "$bench/$output.txt"
}
for layout in 0 1 2; do
    measure_p26 "dict-$layout" -e audit 1 -e mask 511 -e layout "$layout"
done
for mask in 1 2 4 8 16 32 64 128 256 3 63 511; do
    measure_p26 "373-$mask" -e mask "$mask"
done
for i in $(seq 1 30); do
    for fresh in 1 0; do
        measure_p26 "load-$fresh-$i" -e quick 1 -e mask 511 -e fresh "$fresh"
    done
done
for mask in 1 2 4 8 16 32 64 128 256; do
    measure_p26 "predict-$mask" -e predictions 1 -e mask "$mask"
done
for i in 1 2 3 4 5; do
    for fresh in 1 0; do
        measure_p26 "hud-$i-$fresh" -e mask 511 -e quick 1 -e fresh "$fresh" -e draw 1
    done
done
measure_p26 damage -e mask 511 -e quick 1 -e damage 1
for layout in 0 1 2; do
    for phase in change stable; do
        measure_p26 "$phase-$layout" -e mask 511 -e quick 1 -e layout "$layout"
    done
    grep -q 'cached=true' "$bench/stable-$layout.txt"
    if test "$layout" -gt 0; then grep -q 'cached=false' "$bench/change-$layout.txt"; fi
done
measure_p26 latin-63 -e mask 63 -e quick 1
measure_p26 back-511 -e mask 511 -e quick 1
measure_p26 cached-swipe -e mask 511
adb -s "$SERIAL" uninstall local.p26.benchmark
python3 tests/eval373.py "$DATA" > "$bench/coverage373.log"
python3 tests/device/bench/report.py "$bench"
```

- `audit` compare le dictionnaire numérique ARM64 à la construction Java, y compris les fréquences par langue et les listes de trajectoires. Les dispositions 0, 1 et 2 correspondent à QWERTZ, QWERTY et AZERTY.
- `fresh` retire uniquement le cache privé de trajectoires du banc de test. Les caches disque d’Android restent en place. `damage` modifie un octet du fichier de test et exige sa reconstruction. Le délai de 350 ms pour laisser finir une sauvegarde asynchrone intervient après la mesure.
- `draw` exécute la vue de production sur le fil principal, dans une image de 1 440 pixels de large en mémoire. `hud_ms` inclut la première liste et son dessin. `swipe_hud_us` inclut le premier décodage et le dessin de son résultat. La composition de la fenêtre Android et le capteur sont exclus.
- `timed1` et `timed3` passent les points par la même classe `GestureTrace` que le service. Le pilote arrondit les coordonnées sur 3 232 × 906 et alterne 5, 12 et 21 ms d’intervalle entre les tracés. Les temps `path50` et `path95` restent ceux du calcul direct.
- Le rapport vérifie les compteurs d’Android avec `coverage373.log` si ce fichier existe. Ajouter les douze sorties `372-*.txt` au même dossier pour le comparatif historique. Les 30 relevés de chaque groupe donnent le 95ᵉ centile au rang 29.

## Construction 3.7.4

Le [banc de comparaison](bench/measure374.sh) utilise les deux APK signés pour créer deux applications de test portant le même identifiant temporaire `local.p26.benchmark` et le même certificat de test. L’IME installé reste actif. La sonde lit les données d’évaluation uniquement depuis le paquet de test. Les modèles et le DEX de production restent inchangés.

Préparer `DATA` selon la [fiche des modèles](../models-v374.md). Placer dans `OUT` les sorties de `eval374.py` sur la troisième série sous le nom `score.log`, de `eval372.py` sur les deux premières séries sous les noms `first.log` et `second.log`, et de `language_matrix.py` dans `matrix.log`. Définir `OLD_APK` comme le chemin absolu de la version 3.7.3 signée. Garder l’écran allumé pendant les mesures.

```bash
python3 tests/after_key374.py --export "$DATA"
bench="$(mktemp -d)"
bash tests/device/bench/build.sh "$OLD_APK" "$bench/old" "$DATA"
mkdir -p "$bench/current"
cp "$bench/old/signing.jks" "$bench/current/signing.jks"
bash tests/device/bench/build.sh dist/P26TouchSuite.apk "$bench/current" "$DATA"
bash tests/device/bench/measure374.sh "$SERIAL" "$bench/old" "$bench/current" "$OUT"
adb -s "$SERIAL" uninstall local.p26.benchmark
python3 tests/gate374.py "$OUT"
```

- `-e fixed 1` isole le décodage de la trajectoire à dix points. Le banc effectue 60 passages de chauffe puis 200 mesures dans un processus neuf. Il compare six séries par version et par masque dans l’ordre 3.7.3, 3.7.4, 3.7.4, 3.7.3, avec trois répétitions par bloc. La médiane des médianes de séries diffère du calcul sur les temps individuels réunis.
- `-e predictions 1 -e mask 511 -e target 64` conserve les neuf langues et choisit le jeu chinois. La cible désigne un seul bit du masque. Le mode d’écriture est explicite pour les trois écritures asiatiques.
- `-e replay 1` rejoue sur le DEX les coordonnées, durées et décisions obtenues par le code C++ de l’hôte. Le dénominateur comprend les rejets. La cadence après une touche est de 50, 100, 200, 300 ou 500 ms.
- `-e paths 1` inclut le dessin sur une image en mémoire. Les essais du capteur au pouce ainsi que la présentation réelle de l’image exigent une observation distincte.
- `gate374.py` retourne un code non nul si un critère numérique échoue ou si des données indispensables manquent. Ce programme ne publie rien. Les tests de frappe dans le champ dédié, les contrôles de mise à jour et l’observation des gestes réels restent distincts.

### Comparaison des deux constructions 3.7.4

Pour rejouer la comparaison complète, préparer les dossiers `old` et `current` ci-dessus et ajouter le dossier de la première 3.7.4 comme cinquième argument de `measure374.sh`. Le script compare les prédictions des deux DEX en langue seule et à neuf langues, examine le dessin en mémoire, puis effectue les contrôles de cache en plus du protocole 3.7.3. Les commandes ci-dessous remplacent la dernière invocation du banc. Placer les résultats initiaux dans le dossier `v374-p26` situé à côté de `OUT`. `INITIAL` contient les sources de la première 3.7.4 et `INITIAL_APK` son APK signé.

```bash
mkdir -p "$bench/initial" "$OUT"
cp "$bench/old/signing.jks" "$bench/initial/signing.jks"
bash tests/device/bench/build.sh "$INITIAL_APK" "$bench/initial" "$DATA"
bash tests/device/bench/measure374.sh "$SERIAL" "$bench/old" "$bench/current" "$OUT" "$bench/initial"
adb -s "$SERIAL" uninstall local.p26.benchmark
python3 tests/paired374.py "$DATA" "$INITIAL" "$DATA"/{first,second,third,fourth} > "$OUT/paired.log"
python3 tests/eval374.py "$DATA" new > "$OUT/new.log"
python3 tests/eval374.py "$DATA" "$DATA/fourth" > "$OUT/fourth.log"
scorer="$PWD/tests/eval374.py"
(cd "$PREVIOUS" && python3 "$scorer" "$DATA" "$DATA/fourth") > "$OUT/fourth-prev.log"
(cd "$INITIAL" && python3 "$scorer" "$DATA" "$DATA/fourth") > "$OUT/fourth-before.log"
```

Sauvegarder le résultat Android brut du contrôle des mises à jour dans `updates.txt` et la sortie complète de `check.py all` dans `typing.txt` après les seize groupes de frappe. Exécuter alors `python3 tests/gate374.py "$OUT" --compare`. Les contrôles supplémentaires signalent les baisses par langue pour le premier choix et le trio, même quand les résultats cumulés augmentent. Ils conservent les tailles de chaque échantillon, y compris les très petits lots de conversation.

### Comparaison de la génération des douze candidats

Utiliser le protocole à trois APK ci-dessus avec la 3.7.3 publiée, la 3.7.4 qui a introduit le classement à douze candidats et la 3.7.4 qui ajoute les fichiers PC74. Dans ce cas, `INITIAL` et `INITIAL_APK` désignent la construction reclassée dont l’empreinte commence par `c2e2b1e2`. Les répertoires voisins `v374-p26` et `v374-final` contiennent les mesures de la toute première 3.7.4 et de la construction reclassée. Conserver les rapports précédents intacts. Dans chaque cas, le banc réutilise la méthode de stockage des fichiers de dictionnaire de l’APK correspondant.

```bash
python3 tests/generation374.py
python3 tests/eval373.py "$DATA" --twelve > "$OUT/coverage.log"
python3 tests/paired374.py "$DATA" "$INITIAL" "$DATA"/{first,second,third,fourth} \
    --pool "$OUT/pool.log" > "$OUT/paired.log"
python3 tests/gate374.py "$OUT" --compare --generation
```

Le rapport `pool.log` compte les cibles présentes dans les douze propositions avant les règles d’affichage. La colonne `bypass` indique combien de positions ont contourné le générateur dans les deux constructions. Ces positions restent dans le dénominateur. Les colonnes de gains et pertes portent sur les mêmes positions dans le même ordre. Le contrôle confronte les nouveaux résultats à la construction reclassée et vérifie aussi les résultats visibles par rapport à la première 3.7.4. Toute baisse du nombre de réussites par langue ou série est signalée.

Pour isoler l’effet du stockage des dictionnaires, le contrôle complémentaire charge les applications de banc dans l’ordre `initial current current initial`. Il prend huit paires de mesures par bloc avec le masque 511, d’abord sans le cache des trajectoires puis avec ce cache. Une exécution complète après chaque bloc relève aussi `heapMiB` dans les mêmes conditions. Ces 64 mesures sont indépendantes des 60 chargements du contrôle de publication.

```bash
mkdir -p "$OUT/loads"
phase=0
for build in initial current current initial
do
    phase=$((phase+1))
    adb -s "$SERIAL" install -r -t --no-incremental "$bench/$build/benchmark.apk"
    for run in {1..8}
    do
        for fresh in 1 0
        do
            adb -s "$SERIAL" shell am instrument -w -r -e mask 511 -e quick 1 -e fresh "$fresh" \
                local.p26.benchmark/.Measure > "$OUT/loads/$build-$phase-$run-$fresh.txt"
        done
    done
    adb -s "$SERIAL" shell am instrument -w -r -e mask 511 local.p26.benchmark/.Measure \
        > "$OUT/loads/heap-$build-$phase.txt"
done
adb -s "$SERIAL" uninstall local.p26.benchmark
```

Vérifier le code d’instrumentation `-1` et la valeur de `cached` dans chaque résultat avant le calcul des médianes. La consommation du tas est la différence entre `Runtime.totalMemory()` et `Runtime.freeMemory()` ramenée en Mio.

### Comparaison du modèle WB74

La référence directe est maintenant la construction PC74 dont l’empreinte commence par `cb63ea36`. Conserver ses sources dans `INITIAL` et son APK dans `INITIAL_APK`. Les résultats des passages précédents restent dans `v374-p26`, `v374-final` et `v374-confirmed` à côté du nouveau dossier de mesures. Refaire la comparaison à trois APK et les contrôles de frappe et de mise à jour décrits plus haut. Vérifier que les fichiers générés par `after_key374.py`, une fois décompressés, sont identiques pour les deux constructions.

```bash
python3 tests/generation374.py
python3 tests/assets374.py
python3 tests/eval373.py "$DATA" --twelve > "$OUT/coverage.log"
python3 tests/paired374.py "$DATA" "$INITIAL" "$DATA"/{first,second,third,fourth} \
    --pool "$OUT/pool.log" > "$OUT/paired.log"
python3 tests/gate374.py "$OUT" --compare --generation --context
```

Le contrôle vérifie la continuité des mesures au passage de chaque construction à la suivante. Il compare le premier choix et le trio aux résultats des trois constructions antérieures sur chacune des onze séries. Le rappel parmi les douze candidats est comparé à PC74. Pour chaque APK, conserver aussi la sortie de `python3 tests/prefix374.py "$DATA"` dans `prefix.log`. Le contrôle compare les neuf configurations bilingues et, dans chaque langue latine, les complétions après zéro, une et deux lettres. Une hausse de la somme des réussites ne compense aucune baisse par langue.

### Comparaison du modèle à contexte variable SK74

Pour cette construction, `INITIAL` et `INITIAL_APK` désignent la 3.7.4 WB74 dont l’empreinte commence par `5a59aa16`. Conserver les résultats de cette référence dans `v374-wb` avec les dossiers des trois passages antérieurs. Utiliser le même protocole à trois APK et les mêmes entrées publiques. Le DEX de production figure dans `classes2.dex` du banc. Les 27 tables SZ74 restent dans leur format de distribution. Leurs octets doivent correspondre à ceux de l’APK signé.

`early_ms` mesure le délai avant la première liste utilisable. Au démarrage, la première liste peut provenir de la seule langue principale du mode actif. `models_ms` part de la création du décodeur et indique quand tous les modèles activés sont chargés. `load_ms` mesure depuis l’appel au décodeur le délai jusqu’à la disponibilité du dictionnaire et du Swipe. Les points de départ sont légèrement différents. La mesure complète et les prédictions de chaque langue restent obligatoires.

```bash
python3 tests/assets374.py
python3 tests/learning374.py
python3 tests/gate374.py "$OUT" --compare --generation --context --learning
```

Le dernier argument ajoute la comparaison avec WB74 à la chaîne des contrôles. Les résultats d’un passage supplémentaire doivent rester dans des fichiers distincts. Conserver les échecs du passage principal même si les mesures suivantes sont meilleures.

Pour vérifier les tables à l’octet près dans le processus Android, installer le banc fabriqué à partir de l’APK SK74, puis lancer les commandes suivantes. Le banc calcule une empreinte par table après lecture par le décodeur de production. Le script compare le résultat aux 27 fichiers de référence de `android/assets`.

```bash
adb -s "$SERIAL" shell am instrument -w -r -e sections 1 local.p26.benchmark/.Measure > "$OUT/device-sections.txt"
python3 tests/sections374.py "$OUT/device-sections.txt"
```

### Comparaison du modèle récurrent GR74

Pour le passage actuel, utiliser l’APK SK74 `6fa5b12c` comme `INITIAL_APK` et sa copie de sources comme `INITIAL`. Conserver les rapports antérieurs dans `v374-p26`, `v374-final`, `v374-confirmed`, `v374-wb` et `v374-learning`, à côté du nouveau répertoire de résultats. L’option `--sequence` relie cette comparaison à la précédente. Les contrôles `--learning` sans `--sequence` concernent les archives antérieures.

Le banc de la nouvelle construction compare les 45 tables de l’APK aux fichiers de travail et calcule 6 912 scores par Java puis par appel direct à la bibliothèque ARM64. Un repli silencieux ne peut pas valider le second calcul. Le test doit être lancé sur la nouvelle construction. Les archives de 27 tables utilisent les scripts de leur propre révision. Ajouter les fichiers `sequence.log` et `ablation-main.log` du [protocole des variantes](../models-v374.md). Les mesures supplémentaires comprennent les essais réservés d’Aya, de phrases courtes et de phrases longues. Une baisse par langue est indiquée même si le total des neuf langues progresse.

```bash
adb -s "$SERIAL" install -t -r --no-incremental "$CURRENT/benchmark.apk"
adb -s "$SERIAL" shell am instrument -w -r -e sections 1 local.p26.benchmark/.Measure > "$OUT/device-sections.txt"
python3 tests/sections374.py "$OUT/device-sections.txt"
python3 tests/gate374.py "$OUT" --compare --generation --context --learning --sequence
```

Le [test français complémentaire](bench/french374.sh) s’exécute après les scénarios de frappe sur le tableau de bord de TouchSuite, écran allumé. Le banc vérifie que TouchSuite est au premier plan puis éteint et rallume l’écran entre les blocs pour garder le même délai de veille. Il requiert un appareil de test qui puisse retrouver le tableau de bord sans code de déverrouillage. `BEFORE` et `CURRENT` contiennent les bancs des deux APK 3.7.4 signés avec la même clé de test. Chaque bloc lance trois mesures sur la trajectoire fixe, trois sur les prédictions et trois sur les gestes variés. Les blocs suivent l’ordre précédent, actuel, actuel, précédent. Ce protocole n’efface aucun relevé de la série principale.

```bash
bash tests/device/bench/french374.sh "$SERIAL" "$BEFORE" "$CURRENT" "$OUT/paired-fr" > "$OUT/french-comparison.log"
adb -s "$SERIAL" uninstall local.p26.benchmark
```

### Génération neuronale GO74 et OB74

La référence de cette comparaison est le GR74 qui se limitait au reclassement, APK `81aba76c`. Utiliser ses sources dans `INITIAL` et son APK dans `INITIAL_APK`. Conserver les anciens résultats, y compris `v374-sequence`, à côté du nouveau répertoire. Les archives se relisent avec les scripts de leur révision. Pour la suite actuelle, reprendre la comparaison des trois APK, les profils de démarrage, les tests de frappe et les contrôles de mise à jour. Utiliser un dossier distinct par construction pour séparer les essais.

Le [protocole des variantes](../models-v374.md) produit `ablation-main.log` avec `--outputs`, `proposals.log` et `sequence.log`. La commande d’instrumentation avec `-e sections 1` vérifie les 45 tables SC74 sur le téléphone, 6 912 scores de reclassement et 884 736 scores de sortie complète. L’option `--outputs` du contrôle de publication compare les décomptes de la liste de douze et du trio à ceux de GR74 et conserve les comparaisons plus anciennes.

```bash
python3 tests/outputs374.py
python3 tests/paired374.py "$DATA" "$INITIAL" "$DATA"/{first,second,third,fourth} \
    --pool "$OUT/pool.log" > "$OUT/paired.log"
python3 tests/recurrent374.py "$DATA" "$WORK/held" "$WORK/reserve" "$WORK/long" --outputs > "$OUT/ablation-main.log"
python3 tests/proposals374.py "$DATA" > "$OUT/proposals.log"
python3 tests/sequence374.py > "$OUT/sequence.log"
adb -s "$SERIAL" shell am instrument -w -r -e sections 1 local.p26.benchmark/.Measure > "$OUT/device-sections.txt"
python3 tests/sections374.py "$OUT/device-sections.txt"
python3 tests/gate374.py "$OUT" --compare --generation --context --learning --sequence --outputs
```

Le test de génération doit constater de nouvelles formes correctes à l’écran. Un appel de calcul seul ne suffit pas. Le nombre de nouvelles réponses correctes dans les douze est rapproché du nombre de gains du test apparié. Les formes hors vocabulaire et le résultat d’une projection systématique sont des mesures de diagnostic sur ordinateur. Le clavier utilise le déclenchement sélectif du modèle testé sur Android.

## Préparation des deux générations de pilotes P26

Ces contrôles visent la version 3.7.9. Le binaire de la publication 3.7.8 ne connaît pas `--check-inputs` et pourrait démarrer le service si on lui passe cette option.

| Fonction | Pilotes d’origine | Pilotes en revue |
|---|---|---|
| Touches | `P26-keyboard` (AW95016) | `qpnp_keypad` ([matrice GPIO](https://review.lineageos.org/c/LineageOS/android_kernel_xelex_mt6789/+/523105/7)) |
| Surface du clavier | `touch_kbd` | `touch_keypad` ([profil Android](https://review.lineageos.org/c/LineageOS/android_device_xelex_P26/+/523304/1)) |
| Écran principal | Exclu | `touch_display` exclu |

Sur ordinateur, lancer `python3 tests/drivers.py` pour la découverte des périphériques simulés et les filtres Android. Lancer `python3 scripts/verify_v3_audit.py` pour les 29 touches, les flèches et la comparaison des tracés avec et sans [pression F11](https://review.lineageos.org/c/LineageOS/android_kernel_xelex_mt6789/+/524501/1). Les tests utilisent les codes d’entrée du NDK pour les capacités matérielles et des événements synthétiques pour la saisie.

Sur la future ROM d’essai, utiliser le binaire issu de cette compilation sous un nom distinct. Le diagnostic inspecte les capacités en lecture seule. Il ne lit aucune frappe, ne réserve aucun périphérique et laisse le service existant en place.

```bash
set -e
test -n "$SERIAL"
strings "$OUT/p26-touchd" | grep -Fx -- '--check-inputs'
adb -s "$SERIAL" push "$OUT/p26-touchd" /data/local/tmp/p26-check-inputs
adb -s "$SERIAL" shell 'chmod 700 /data/local/tmp/p26-check-inputs && /data/local/tmp/p26-check-inputs --check-inputs'
```

`OUT` désigne le dossier des binaires compilés. Attendre une seule matrice et un seul capteur. Le service traite chaque pilote indépendamment pour permettre une migration par étapes. Un périphérique requis absent, ambigu ou incompatible bloque la prise de contrôle. `pressure=no` est acceptable. `mode=unknown` signifie que le réglage n’a pas pu être lu. Vérifier alors le mode sur le téléphone. Un résultat positif ne démontre ni l’accès exclusif ni le fonctionnement de Shizuku.

1. Sans service, vérifier le [mode directionnel](https://review.lineageos.org/c/LineageOS/android_kernel_xelex_mt6789/+/523305/7) dans une liste. Avec `mode=arrows`, le diagnostic doit refuser le démarrage. Passer en **Touch Input Mode** et recommencer le diagnostic.
2. Avec le service de cette compilation, tester les 29 touches, Y/Z, les majuscules, Entrée, Espace, Retour arrière, la touche latérale et les gestes de la section suivante. Vérifier l’écran principal en parallèle. Aucune frappe, prédiction ou navigation ne doit être doublée.
3. Rejouer les scénarios `ribbon`, `symbols` et `chat`, puis contrôler la veille et le réveil. Basculer temporairement en mode directionnel pendant que le service tourne. Vérifier chaque flèche une fois, puis le retour du Swipe en mode tactile.
4. Après redémarrage, confirmer que le service Shizuku démarre et que les sept gestes physiques passent sans lancer TouchSuite à la main. Consigner séparément les résultats des deux ROM.

## Redémarrage sans USB et gestes physiques

Sur ordinateur, `python3 tests/release378.py` rejoue la partie logicielle des gestes avec les deux profils de prédiction. Ce test ne mesure pas le redémarrage du service ni les contacts physiques.

Avec l’éditeur temporaire installé, le clavier QWERTZ en français et le service connecté par Shizuku, vérifier que les options de chiffres, de curseur et de suppression par mot sont activées. Préparer l’essai sur le P26 avant de débrancher le câble.

```bash
adb -s "$SERIAL" shell am instrument -w -r -e mode hands-arm local.p26.validation/.Run | tee arm.log
```

Débrancher le câble, redémarrer le téléphone et le déverrouiller sur le réseau Wi-Fi de confiance. Ouvrir **P26 Gestes** sans ouvrir TouchSuite ni Shizuku. Suivre les consignes pour tracer « salut », tirer un chiffre, sélectionner une suggestion, déplacer le curseur, supprimer et rétablir un mot, saisir un chiffre avec Entrée et faire défiler hors saisie. Les boutons permettent de réessayer ou de passer une étape. Une étape passée reste à valider.

Rebrancher le téléphone après l’essai et lire les résultats avant d’ouvrir les réglages. Pour distinguer un démarrage autonome d’une ouverture manuelle, relever les horaires depuis le démarrage du téléphone.

```bash
adb -s "$SERIAL" shell am instrument -w -r -e mode hands-report local.p26.validation/.Run | tee after.log
adb -s "$SERIAL" shell 'logcat -d -b main -v monotonic -s P26Shizuku:I ShizukuProvider:D' > service.log
adb -s "$SERIAL" shell 'logcat -d -b events -v monotonic -s am_proc_start:I wm_create_activity:I wm_restart_activity:I wm_resume_activity:I wm_on_create_called:I | grep -E "com.zinwa.p26touch|moe.shizuku.privileged.api|moe.shizuku.manager|local.p26.validation"' > events.log
python3 tests/device/check_boot.py arm.log after.log service.log events.log
```

Vérifier que `testedBoot` est supérieur à `before`, que `usbTest=0` et que `passed=127/127`. Le masque de sept bits décrit les étapes réussies. Un état USB inconnu (`-1`) ne prouve pas l’absence du câble. Vérifier également l’origine Shizuku sur le tableau de bord. Aucun texte saisi ni tracé n’est enregistré. Retirer le paquet temporaire après la dernière série.

Pour valider le démarrage autonome, `Touch starter result=0` doit précéder `readyAt` (en millisecondes), sans lancement d’activité TouchSuite ou Shizuku au préalable. Contrôler que les journaux couvrent le démarrage et que le processus tactile appartient à `shell`. Une intervention manuelle permet de valider les gestes séparément. Si le clavier démarre avant Shizuku sur Android 17, `Manager returned service binder on attempt` indique la reprise de connexion sans ouvrir TouchSuite.

## Rangée de chiffres et bord de l’écran

Sur le P26 à 416 dpi, activer le ruban tactile et masquer les boutons Android dans TouchSuite. Utiliser le clavier français QWERTZ et l’éditeur temporaire décrit en début de document. Sélectionner la disposition dans TouchSuite avant chaque essai. Le paramètre `ribbon` indique au banc les caractères attendus et ne modifie aucun réglage.

| Aperçu | Valeur de `ribbon` | Appui court | Appui long |
|---|---|---|---|
| Gauche | `classic` (par défaut) | `1234567890` | `@#€%&-+()/` |
| Centre | `digits` | `1234567890` | `@.-_!$*:/?` |
| Droite | `symbols` | `@.-_!$*:/?` | `1234567890` |

```bash
RIBBON=symbols
adb -s "$SERIAL" shell am instrument -w -r -e mode ribbon -e ribbon "$RIBBON" -e dock compact local.p26.validation/.Run
adb -s "$SERIAL" shell am instrument -w -r -e mode contacts -e ribbon "$RIBBON" -e dock compact -e delay 35 local.p26.validation/.Run
```

Le mode `ribbon` vérifie les dix appuis courts, les dix maintiens de 550 ms, deux contacts au dernier pixel de l’écran et les appuis brefs en bas des touches. Le mode `contacts` vérifie notamment les appuis parasites pendant la frappe et les glissements annulés. Les résultats attendus sont `RIBBON_OK 23` et `CONTACTS_OK 17`. Chaque commande doit aussi retourner le code d’instrumentation `-1`.

Avec `-e dock compact`, la hauteur mesurée doit être la somme des deux rangées, soit 265 pixels sur ce P26. Pour saisir le petit caractère, maintenir le doigt sur le grand caractère en haut de la touche. Un appui long tout en bas au centre reste réservé à la recherche Android. Pour tester avec les boutons Android visibles, désactiver le masquage et employer `-e dock visible`. Rétablir ensuite le réglage de départ.

## Palette d’emojis Android

Pour la v3.7.11, lancer `python3 tests/symbols.py` sur ordinateur. Le catalogue est construit à partir des entrées entièrement qualifiées du [fichier officiel Unicode Emoji 17.0](https://www.unicode.org/Public/17.0.0/emoji/emoji-test.txt). Pour le régénérer, lancer `python3 scripts/emoji_catalog.py /chemin/vers/emoji-test.txt`. La compilation courante utilise les données déjà présentes dans le dépôt.

Sur le P26 à 416 dpi avec ruban tactile compact et français QWERTZ, installer l’éditeur de test décrit plus haut et lancer le scénario suivant.

```bash
adb -s "$SERIAL" shell am instrument -w -r -e mode emoji -e dock compact -e ribbon symbols -e delay 35 local.p26.validation/.Run
```

Le résultat attendu est `EMOJI_OK 30` avec le code final `-1`. Les glissements partent de la grille de l’écran. Ils vérifient l’aller-retour depuis les récents, la transition entre les visages et les personnes, les deux flèches, les mouvements trop courts et les annulations. Ajouter `-e samples 1` pour voir notamment les deux pages à mi-parcours. Si le service tactile est arrêté, ajouter `-e physical 1` pour rejouer uniquement ce scénario avec les codes du clavier physique du P26.

Le test vérifie aussi les appuis, les variantes, la suppression d’une séquence complète avec les deux touches d’effacement, le retour à la saisie physique et le changement de champ. Le champ interdit l’apprentissage personnalisé. L’ordre de la première page doit donc rester stable après fermeture et réouverture.

Le banc isolé permet aussi de vérifier la couverture de la police, les limites de suppression des caractères et l’affichage de la palette avec des récents fictifs. Lancer les commandes depuis la racine du dépôt en vérifiant d’abord que le paquet de test est absent. Le banc utilise le DEX de la version 3.7.11 et son propre stockage.

```bash
out="$(mktemp -d)"
bash tests/device/bench/build.sh dist/P26TouchSuite.apk "$out"
adb -s "$SERIAL" install -t --no-incremental "$out/benchmark.apk"
adb -s "$SERIAL" shell am instrument -w -r -e emoji 1 local.p26.benchmark/.Measure
adb -s "$SERIAL" uninstall local.p26.benchmark
```

Vérifier `EMOJI_VIEW_OK 30`, `GLYPHS_OK`, `split=0` et le code final `-1`. La valeur de `selected` doit correspondre à `supported`, le nombre de séquences reconnues par la police installée. Les 30 contrôles de la vue utilisent un catalogue préchargé et un récepteur de test. Le parcours vérifie aussi les 136 transitions entre les 69 pages dans les deux sens lorsque tous les emojis sont disponibles. Le scénario précédent vérifie le chargement à l’ouverture et la communication avec l’éditeur Android.

## Appuis longs, verrouillage des majuscules et caractères spéciaux

Sur ordinateur, `python3 tests/symbols.py` vérifie la limite entre 349 et 350 ms, la répétition, les annulations, les champs sensibles et les cas où le curseur ou le clavier change. Les 26 lettres sont rejouées sur trois dispositions avec et sans inversion Y/Z, puis les huit pages de symboles sont vérifiées position par position.

Sur le P26, activer le français et QWERTZ et installer l’éditeur temporaire selon le début de ce guide. Le test démarre avec la barre normale et utilise les dimensions du clavier Android sur l’écran carré.

```bash
adb -s "$SERIAL" shell am instrument -w -r -e mode symbols -e delay 35 local.p26.validation/.Run
```

Le résultat attendu est `SYMBOL_TRIALS_OK 22` suivi du code `-1`. Les contrôles comparent le texte du champ après chaque séquence, dont `XaA`, les deux méthodes de verrouillage, les accolades sur T et Z et à l’écran, les huit onglets et le retour aux lettres. Le mode facultatif `-e samples 1` ajoute au journal les images PNG de la barre de saisie et de la palette en base64, limitées à la zone du clavier. Pour finir, retirer le paquet temporaire avec `adb -s "$SERIAL" uninstall local.p26.validation`.

## Défilement dans une conversation pendant la frappe

Le scénario utilise un historique fictif dans une application de test locale. Il n’ouvre aucun client de messagerie. Le test exige la disposition QWERTZ et le français. Compiler avec le NDK 28 en ajoutant `--chat` au script de construction de cette page.

```bash
out="$(mktemp -d)"
bash tests/device/build.sh "$out" --chat
adb -s "$SERIAL" install -t --no-incremental "$out/validation.apk"
adb -s "$SERIAL" shell am instrument -w -r -e mode chat -e delay 118 local.p26.validation/.Run
```

- Le mode `chat-direct` utilise le périphérique physique et envoie un mouvement directement à la liste locale. Celle-ci masque le clavier lorsqu’elle défile, ce qui reproduit le comportement de la messagerie. Ce témoin attend donc une liste déplacée et un clavier masqué.
- Le mode `chat` exige le clavier virtuel du service. Le [rejeu natif](chat_replay.cpp) exécute la logique de production sur des coordonnées synthétiques. Un tube privé recueille les événements de souris et d’écran que le service aurait émis. Le mouvement doit produire des événements en navigation et aucun pendant la saisie, lors de la perte de focus ou d’une déconnexion. La saisie dans le [champ de discussion](ChatTrials.java) doit rester visible et la liste immobile. Un glissement volontaire sur la liste doit encore la faire défiler.

Le test ne réinjecte rien dans le pilote physique. Le champ et le filtre sont testés séparément. Vérifier `CHAT_OK` et le code final `-1`. Retirer ensuite le paquet temporaire avec `adb -s "$SERIAL" uninstall local.p26.validation`.

## v3.8.0 · Suggestions, outils et contrôles sur le P26

Utiliser le téléphone de test autorisé et sélectionner le numéro de série dans `SERIAL`. L’éditeur temporaire vérifie que le clavier actif est TouchSuite. Les essais de frappe utilisent un champ sans apprentissage. Le contrôle `tools` utilise aussi un champ ordinaire vide, sans frappe, pour ouvrir et fermer le menu de la touche emoji.

```bash
adb -s "$SERIAL" shell am instrument -w -r -e mode tools -e dock compact -e ribbon symbols -e delay 35 local.p26.validation/.Run
adb -s "$SERIAL" shell am instrument -w -r -e mode hands-arm -e wired 1 local.p26.validation/.Run
adb -s "$SERIAL" shell am start -W --ez wired true -n local.p26.validation/.Hands
# Effectuer les sept gestes physiques et attendre l’écran 7/7.
adb -s "$SERIAL" shell am instrument -w -r -e mode hands-report -e wired 1 local.p26.validation/.Run
```

Le parcours câblé a son propre stockage de résultats. Il doit indiquer `usbTest=1`, un démarrage inchangé et `passed=127/127`. Pour contrôler le démarrage sans USB, garder le [parcours après redémarrage](#redémarrage-sans-usb-et-gestes-physiques) sans les paramètres `wired`. Les deux résultats ne sont pas interchangeables.

### Banc comparatif

Préparer les deux APK signées, les fichiers de test `eval_*.tsv` et `new_*.tsv` et deux répertoires de sortie. Construire les deux bancs à partir du script de la 3.8.0 et de la même clé de test temporaire. Le dossier de sortie du second banc peut être le même si l’on a conservé la première APK ailleurs. Les paquets de mesure sont isolés et sans permission de microphone ni d’accès au réseau.

```bash
bash tests/device/bench/build.sh "$APK" "$OUT" "$EVAL"
adb -s "$SERIAL" install --no-incremental -t -r "$OUT/benchmark.apk"
# VARIANT vaut before pour la 3.7.11, release pour la 3.8.0.
DIR="$WORK/bench/$VARIANT"
mkdir -p "$DIR"
measure_p26() {
    adb -s "$SERIAL" shell am instrument -w -r "$@" local.p26.benchmark/.Measure
}
for m in 1 2 4 8 16 32 64 128 256; do
    for r in 0 1; do
        measure_p26 -e mask "$m" -e ranking "$r" -e predictions 1 > "$DIR/predict-$r-$m.txt"
        measure_p26 -e mask "$m" -e ranking "$r" -e predictions 1 -e novel 1 > "$DIR/new-$r-$m.txt"
        if [ "$m" -lt 64 ]; then
            measure_p26 -e mask "$m" -e ranking "$r" -e prefixes 1 > "$DIR/prefix-$r-$m.txt"
        fi
    done
    measure_p26 -e mask "$m" > "$DIR/swipe-$m.txt"
done
measure_p26 -e mask 511 -e quick 1 -e fresh 1
measure_p26 -e mask 511 -e quick 1
measure_p26 -e mask 511 -e quick 1 -e damage 1
measure_p26 -e sections 1
measure_p26 -e emoji 1
```

Le contrôle des complétions utilise des ensembles de numéros de lignes de corpus. Il mesure séparément les réussites perdues et gagnées après une, deux et trois lettres. Le rapport compare les mêmes exemples sur la JVM et le P26, y compris les rangs de la réponse attendue au centre et dans le trio. Sur la v3.8.0, les essais chronométrés de mots rejouent aussi le classement contextuel du Swipe sur les mêmes tracés avec trois unités de contexte. Le test exige le même premier choix et le même ensemble de candidats.

Pour la dictée, préparer dans `VOICE` une copie de [ggml-tiny-q5_1.bin](https://huggingface.co/ggerganov/whisper.cpp/blob/main/ggml-tiny-q5_1.bin) nommée `tiny.bin` et une voix française de synthèse en PCM 16 bits signé, petit-boutiste, 16 kHz, mono, sans en-tête, nommée `sample.pcm`. Texte utilisé pour l’essai « Bonjour, je suis en route. Je vais arriver dans cinq minutes. » Le test recherche les mots « bonjour », « route » et « minute », puis vérifie le rejet d’un modèle corrompu. Seule l’APK de test contient les deux fichiers.

```bash
bash tests/device/bench/build.sh "$APK380" "$OUT" "$EVAL" "$VOICE"
adb -s "$SERIAL" install --no-incremental -t -r "$OUT/benchmark.apk"
measure_p26 -e tools 1
```

Les commandes de vérification côté ordinateur et les résultats agrégés figurent dans la [fiche 3.8.0](../validation-v380.md).
