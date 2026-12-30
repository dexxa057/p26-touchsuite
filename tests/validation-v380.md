# P26 TouchSuite 3.8.0 · Validation sur le Zinwa P26

Le Zinwa P26 de test utilise Android 17 et le noyau `5.10.198-g3e466ab0e436`. Après la mise à jour système, les deux versions ont été rejouées sur le même démarrage. Le banc de test charge le code et les ressources des deux APK dans une application isolée. La saisie dans l’éditeur local utilise directement le clavier 3.8.0 installé.

L’APK signée pèse **55 321 194 octets** (55,32 Mo, code Android 27). La barre conserve **trois suggestions**. Le modèle facultatif de dictée occupe 32 152 673 octets supplémentaires après téléchargement.

La référence est la [v3.7.11](validation-v3711.md). La règle de publication exige des scores au moins égaux pour chaque langue, chaque série, chaque longueur de préfixe et chaque profil testés. Les deux critères sont la présence de la réponse attendue au premier choix et sa présence dans le trio. Les temps sont mesurés séparément. Ces données ont déjà servi à comparer des versions du clavier. Les gains mesurés sur ces séries peuvent différer de ceux observés en conversation.

## Ce qui change après les premières lettres

Sur le P26 et sur ordinateur, le mot attendu apparaît dans **21 849 trios sur 45 430** contre 21 749 auparavant, soit **48,09 % contre 47,87 %**. Les deux profils donnent les mêmes résultats sur ce test. Les 16 484 réussites au centre sont toutes conservées. Les colonnes de gains et pertes portent sur les exemples individuels. Le gain net de 100 comprend 114 réussites nouvelles et 14 perdues.

| Langue | Essais par profil | Dans le trio en 3.7.11 | Dans le trio en 3.8.0 | Gains | Pertes | Bilan |
|---|---:|---:|---:|---:|---:|---:|
| Français | 7 362 | 3 753 | 3 777 | 29 | 5 | +24 |
| Anglais | 7 380 | 3 778 | 3 795 | 18 | 1 | +17 |
| Turc | 8 267 | 3 228 | 3 247 | 21 | 2 | +19 |
| Allemand | 8 384 | 4 072 | 4 081 | 11 | 2 | +9 |
| Espagnol | 6 807 | 3 342 | 3 356 | 16 | 2 | +14 |
| Italien | 7 230 | 3 576 | 3 593 | 19 | 2 | +17 |

Chaque cible de plus de deux lettres après normalisation est rejouée avec une puis deux lettres. Ces 32 334 essais par profil donnent 15 317 réussites contre 15 235. Le test à trois lettres utilise les cibles de plus de trois lettres. Une première version perdait une réussite dans l’une des deux séries allemandes. Le moteur exige désormais un contexte d’au moins deux mots avant de remplacer une suggestion à ce stade. Il retrouve le score allemand sur chaque série. Cette troisième lettre apporte 18 réussites sur 13 096 essais, sans perte individuelle.

Le test de complétion couvre les six langues à alphabet latin. L’écriture chinoise, coréenne et japonaise est évaluée sur le mot suivant et le Swipe.

## Prédiction avant la première lettre et Swipe

Les séries `eval` et `new` totalisent **29 803 contextes par profil**. Le tableau indique les réussites des deux versions, à égalité pour chaque ligne. Les deux profils placent la bonne réponse au centre 8 316 fois. Elle figure dans le trio 12 273 fois en stable et 12 306 en hybride. Les deux dernières colonnes de scores couvrent 1 200 tracés synthétiques par langue, sans minutage du doigt.

| Langue | Contextes | Centre | Trio stable | Trio hybride | Swipe premier | Swipe trio | P95 fixe en ms, 3.7.11 → 3.8.0 |
|---|---:|---:|---:|---:|---:|---:|---:|
| Français | 3 444 | 862 | 1 337 | 1 337 | 1 085 | 1 196 | 0,167 → 0,164 |
| Anglais | 3 379 | 728 | 1 160 | 1 160 | 1 160 | 1 200 | 0,204 → 0,204 |
| Turc | 3 166 | 601 | 923 | 923 | 1 147 | 1 199 | 0,207 → 0,208 |
| Allemand | 3 356 | 690 | 1 042 | 1 045 | 1 166 | 1 199 | 0,169 → 0,170 |
| Espagnol | 3 383 | 898 | 1 354 | 1 368 | 1 157 | 1 200 | 0,172 → 0,174 |
| Italien | 3 226 | 738 | 1 189 | 1 205 | 1 149 | 1 200 | 0,197 → 0,208 |
| Chinois | 3 589 | 1 457 | 1 969 | 1 969 | 899 | 1 099 | 0,211 → 0,205 |
| Coréen | 2 652 | 485 | 773 | 773 | 1 133 | 1 195 | 0,202 → 0,205 |
| Japonais | 3 608 | 1 857 | 2 526 | 2 526 | 609 | 951 | 0,200 → 0,208 |

Les [252 comparaisons entre versions](validation-v380.csv) couvrent le P26 et la JVM. Le banc Android rejoue aussi les tracés avec minutage et douze tracés de référence par langue. Les deux plateformes concordent sur chaque réussite et chaque échec après une, deux et trois lettres. Les 22 500 comparaisons du calcul Java avec le calcul natif ARM64 concordent. Les empreintes des 45 tables de référence et les vérifications numériques des deux modèles de classement existants sont identiques.

Le [rejeu étendu sur ordinateur](validation-v380-context.csv) compte 733 152 essais par profil sur 23 séries, avec une, deux ou neuf langues actives. Les 462 groupes non vides conservent leurs scores. Avant la première lettre, chaque réponse attendue reste dans la même catégorie de réussite (centre, autre position du trio ou absence). Une première variante perdait une réussite centrale dans les phrases longues en italien. En limitant la nouvelle complétion aux mots déjà commencés, on retrouve **434 sur 2 367** dans chaque profil.

## Temps de réponse sur le téléphone

Médianes de cinq séries, écran allumé, neuf langues activées. Le démarrage à froid supprime le cache du moteur et laisse Android gérer son cache système.

| Mesure | 3.7.11 | 3.8.0 | Plage en 3.8.0 |
|---|---:|---:|---:|
| Suggestions disponibles à froid | 52 ms | 54 ms | 46–65 ms |
| Moteur complet à froid | 342 ms | 343 ms | 335–346 ms |
| Moteur complet avec cache | 286 ms | 289 ms | 273–313 ms |

Le moteur a rejeté un cache volontairement endommagé et s’est chargé en 358 ms. Le P95 du tableau précédent est la médiane de cinq séries de 200 décodages du même tracé après 60 passages de chauffe par série. L’ordre de passage des deux versions alterne à chaque série. La médiane des neuf P95 passe de 0,200 à 0,205 ms. Six langues affichent un temps légèrement plus élevé, avec un écart maximal de 0,011 ms en italien. Toutes restent sous l’objectif de 0,5 ms. Les résultats par série varient avec la charge du système. Ces durées isolent le décodage et excluent le capteur, le transfert des événements et l’affichage. Elles ne garantissent pas une accélération perceptible.

## Origine et portée des changements

Les [neuf index locaux](../scripts/dialogue380.py) contiennent 603 004 entrées pour 14 762 560 octets. Le [générateur](../scripts/dialogue380.cpp) entraîne un réseau à huit caractéristiques et douze unités cachées sur une fraction réservée des données d’entraînement. Il enregistre la confiance de chaque proposition sur un octet. Le clavier consulte l’index sans relancer ce calcul à chaque frappe. Les raccourcis et les préférences apprises localement restent prioritaires.

Le contexte peut couvrir jusqu’à six unités pour la complétion et dix pour départager deux propositions secondaires proches en Swipe. Le test vérifie que ce départage conserve le premier choix et les membres du trio. Le protocole de comparaison des langues n’utilise aucun historique personnel.

## Essais complémentaires

- Sur ordinateur, les 17 suites de contrôle ont réussi, dont 45 contrôles propres à cette version, 30 000 cas de frappe et 63 scénarios de périphériques. Trois tests supplémentaires couvrent l’apprentissage, la génération et la lecture des index compacts. Les [24 000 saisies comparées](validation-v380-spacing.csv) avec ou sans espace manquant produisent exactement le même texte dans les deux versions.
- Sur le P26, l’éditeur local a reproduit 60 phrases, 12 cas de français et 4 actions, soit 1 431 touches et 76 résultats exacts. Les 17 contrôles de contacts tactiles, 22 de symboles, 23 du ruban et 2 du menu d’outils ont réussi. Le champ privé bloque l’ouverture du menu. Dans la simulation de discussion, la saisie garde le champ visible et le défilement volontaire reste possible.
- Les 30 vérifications de la palette ont réussi avec les identifiants du clavier virtuel et du clavier physique, y compris les deux sens de défilement. Le ruban compact occupe 265 pixels sans bande inférieure. La palette a rendu et sélectionné 3 944 emojis, avec 136 transitions et aucun caractère composé scindé. Le contrôle de mise à jour intégré a passé ses 29 essais hors ligne.
- Les sept gestes manuels ont été validés sur le capteur, en USB, avant les deux ajustements de classement en italien et à trois lettres. Le service tactile est identique. Après la mise à jour système, il était arrêté et a été relancé par USB. Cette série ne valide pas le démarrage autonome. Les deux profils ont ensuite passé le rejeu logiciel, dont le Swipe « salut ». Le [cas de démarrage de Shizuku](validation-v379.md) reste à prendre en compte après un redémarrage.
- La dictée locale a transcrit un extrait français de synthèse en 2,19 s dans l’APK de test. L’essai inclut le rejet d’un modèle altéré. TouchSuite n’a pas reçu l’autorisation d’utiliser le microphone. La capture réelle et la qualité de reconnaissance des neuf langues restent à mesurer.
- La compilation indépendante a produit les mêmes fichiers applicatifs hors métadonnées de signature. Le certificat de signature correspond à celui de la v3.7.11. Empreinte SHA-256 de la dernière APK installée `ab2a4fde7cf831aac4941baddd0c16dbd86196d442cbfdc48485ebfb1e5761fd`.

## Rejouer les comparaisons

Utiliser JDK 21, les [dépendances de compilation](../README.md) et les corpus locaux. `REF` contient les sources de la v3.7.11. `DATA` contient les fichiers `eval_*.tsv` et `new_*.tsv`. `EVAL_PARENT/data` contient les 23 séries archivées et `INPUTS` les six fichiers Tatoeba compressés. Préparer les journaux du [banc Android](device/README.md#banc-comparatif) dans `WORK/bench/before` et `WORK/bench/release` avec le même jeu de cibles.

```bash
python3 tests/language380.py "$REF" "$DATA" "$WORK/base.csv"
python3 tests/language380.py . "$DATA" "$WORK/final.csv"
python3 tests/gate380.py "$WORK" "$WORK/results.csv"
python3 tests/context380.py "$REF" "$EVAL_PARENT" "$WORK/contexts.csv"
python3 tests/spacing376.py "$INPUTS" "$REF" "$REF" "$WORK/spacing.csv" --hybrid-reference
python3 tests/release380.py
python3 tests/assets374.py
```

Les index sont inclus dans le dépôt. Pour les régénérer, fournir à `python3 scripts/dialogue380.py "$TRAIN" android/assets` les neuf partitions `text_*.txt` de [prepare374](../scripts/prepare374.py). Les textes de frappe et les enregistrements bruts ne figurent pas dans les rapports.
