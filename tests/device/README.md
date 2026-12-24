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
