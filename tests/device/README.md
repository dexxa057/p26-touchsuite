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
