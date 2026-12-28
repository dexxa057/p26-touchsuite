# P26 TouchSuite 3.7.9 · Validation

L’APK de la version 3.7.9, code Android 24, pèse 39 800 530 octets. Le Zinwa P26 testé utilise Android 17 avec un écran de 1 440 × 1 440 à 416 dpi. Les premiers contrôles de saisie et de prédiction ont été réalisés avec le noyau `5.10.198-g193b0c12eaa1`. Lors des essais physiques, Android signalait le noyau `5.10.198-gd551a97f1410`. Les deux configurations identifient le capteur et les touches par les mêmes noms. Le point de comparaison est l’APK 3.7.8 local qui avait déjà le bandeau compact. Les deux APK ont le même certificat de signature.

## Saisie dans l’éditeur local

![Ruban des symboles en accès direct](ribbon-v379.png)

L’éditeur [P26 Gestes](device/README.md) utilise des données fictives. Les essais comparent le texte du champ et les événements de saisie. Aucune conversation réelle n’est ouverte.

| Scénario | Contrôles réussis |
|---|---:|
| Trois dispositions du ruban, 23 par disposition | 69/69 |
| Contacts parasites et annulations | 17/17 |
| Majuscules, verrouillage et huit pages de symboles | 22/22 |
| Phrases françaises | 60/60 |
| Touche Entrée | 12/12 |
| Actions de l’éditeur | 4/4 |
| **Total** | **184/184** |

Le bandeau mesure 265 px, avec 0 px de marge système vide sur la configuration testée. Sur le troisième aperçu, les dix appuis courts ont donné `@.-_!$*:/?` et les dix maintiens `1234567890`. L’activation de la recherche système et les plantages de TouchSuite n’ont pas été observés pendant ces essais.

Le scénario de discussion a aussi réussi. Le rejeu produit 31 événements de navigation hors saisie et aucun pendant la frappe, la perte temporaire de focus ou la reconnexion. La liste reste à sa position initiale pendant la frappe. Le défilement volontaire reste disponible.

## Redémarrage sans USB

Les [sept gestes physiques](device/README.md#redémarrage-sans-usb-et-gestes-physiques) ont réussi sur le noyau `5.10.198-gd551a97f1410`. L’éditeur a confirmé que le câble était débranché pendant chaque essai. Les sept contrôles couvrent le Swipe « salut », le chiffre 5 par glissement, la suggestion centrale, le curseur avec Espace, la suppression suivie de la restauration d’un mot, Entrée + Q et le défilement hors saisie.

Lors du premier essai, le lanceur Android a ouvert TouchSuite à 33,65 s. Shizuku a confirmé le démarrage du service à 34,93 s. La validation des sept gestes s’est achevée à 82,89 s. Cet essai ne permet pas à lui seul de conclure à un démarrage autonome.

Lors du second essai, le [contrôle de démarrage](device/check_boot.py) confirme les sept gestes, câble débranché, sans ouverture préalable de TouchSuite ni du gestionnaire Shizuku.

| Temps depuis le démarrage | Événement |
|---:|---|
| 19,71 s | Android démarre le processus du clavier. |
| 28,73 s | Le gestionnaire Shizuku répond à la troisième tentative de connexion. |
| 29,65 s | Le service tactile confirme son démarrage. |
| 65,81 s | L’utilisateur ouvre P26 Gestes. |
| 103,05 s | Les sept gestes sont enregistrés avec succès. |

Après rebranchement, les empreintes de l’APK installé et de l’exécutable actif du service correspondent à celles des fichiers de la version 3.7.9. Le service tourne sous le compte Android `shell`. Ce test utilise Shizuku en débogage sans fil sur le Wi-Fi habituel du P26. Le démarrage en 4G seule reste à valider.

La rangée des symboles a conservé sa configuration après les deux redémarrages. Sur ce second noyau, les 138 contrôles correspondant à cette disposition ont réussi. Les 46 contrôles des deux autres dispositions ont été effectués sur le premier noyau. Le scénario de discussion a réussi sur les deux.

### Limite observée lors d’un retour du recovery

Lors d’un troisième démarrage, le gestionnaire Shizuku 13.6 s’est bien lancé en arrière-plan, mais son serveur est resté arrêté. Ouvrir TouchSuite à 81,89 s n’a pas suffi. Après un appui sur **Start** dans Shizuku, le clavier a reçu la connexion à 128,23 s. Le service tactile a confirmé son démarrage à 129,20 s, moins d’une seconde après la connexion.

Le gestionnaire disposait des autorisations nécessaires. Android ne signalait aucun Wi-Fi à 20,84 s, a lancé le processus de Shizuku à 21,67 s, puis a annoncé le débogage sans fil à 26,60 s. Le [récepteur de démarrage de Shizuku 13.6](https://github.com/RikkaApps/Shizuku/blob/v13.6.0/manager/src/main/java/moe/shizuku/manager/receiver/BootCompleteReceiver.kt#L55-L84) attend au plus trois secondes par tentative de découverte. Un décalage entre les deux services est plausible. Les journaux n’indiquent pas l’instant exact de chaque tentative ni l’erreur éventuelle de connexion.

**Le retour sans intervention dépend du démarrage du serveur Shizuku.** Si les gestes restent indisponibles, ouvrir Shizuku et toucher **Démarrer** dans la section du débogage sans fil. Le clavier déjà autorisé reprend ensuite la connexion.

## Prédiction et Swipe sur le processeur du P26

Le [banc de mesure](device/bench/Measure.java) charge le DEX, les dictionnaires et la bibliothèque ARM64 de chaque APK dans un paquet de test isolé. Les profils stable et hybride utilisent chacun les mêmes 8 664 contextes. Pour chaque langue, les nombres de réponses correctes au premier choix et parmi les trois candidats sont identiques avant et après la mise à jour, pour chaque profil comparé à sa propre référence. Les résultats du Swipe sont également inchangés sur 1 200 tracés synthétiques par langue.

Les scores sont identiques sur les deux noyaux. Les deux dernières colonnes comparent les temps de décodage de la v3.7.8 à ceux de la v3.7.9 (3.7.8 → 3.7.9). La v3.7.8 a été mesurée en premier sur le noyau initial. L’ordre a été inversé sur le second.

| Langue | Contextes par profil | Stable, 1er / top 3 | Hybride, 1er / top 3 | Swipe, 1er / top 3 | P95 initial (ms) | P95 sur le second noyau (ms) |
|---|---:|---:|---:|---:|---:|---:|
| Français | 1 000 | 214 / 346 | 214 / 346 | 1 085 / 1 196 | 0,288 → 0,200 | 0,185 → 0,185 |
| Anglais | 1 000 | 230 / 371 | 230 / 371 | 1 160 / 1 200 | 0,256 → 0,158 | 0,321 → 0,160 |
| Turc | 1 000 | 146 / 246 | 146 / 247 | 1 147 / 1 199 | 0,218 → 0,142 | 0,144 → 0,143 |
| Allemand | 1 000 | 235 / 353 | 235 / 355 | 1 166 / 1 199 | 0,259 → 0,162 | 0,163 → 0,162 |
| Espagnol | 1 000 | 225 / 383 | 225 / 385 | 1 157 / 1 200 | 0,214 → 0,144 | 0,151 → 0,145 |
| Italien | 1 000 | 208 / 360 | 208 / 366 | 1 149 / 1 200 | 0,214 → 0,144 | 0,149 → 0,146 |
| Chinois | 1 000 | 309 / 466 | 309 / 466 | 899 / 1 099 | 0,198 → 0,120 | 0,121 → 0,121 |
| Coréen | 664 | 72 / 114 | 72 / 114 | 1 133 / 1 195 | 0,242 → 0,152 | 0,150 → 0,147 |
| Japonais | 1 000 | 482 / 669 | 482 / 669 | 609 / 951 | 0,202 → 0,113 | 0,107 → 0,107 |

Le P95 indique le temps de décodage sous lequel se situent 95 % des 1 200 tracés d’une langue. Chaque série comprend 600 mots, chacun testé une fois au centre des touches et une fois avec de légers décalages. La mesure exclut le temps passé à tracer le mot et le rafraîchissement de l’écran. L’ordre de passage et l’état du processeur peuvent modifier ces durées.

La présélection native et le calcul Java ont renvoyé les mêmes listes ordonnées sur 22 500 tracés aléatoires de la v3.7.9. Ces corpus sont des tests de régression. Ils ne mesurent pas la précision dans les conversations réelles. Le chargement du décodeur avec une seule langue prend 71 à 111 ms en v3.7.9 sur le premier noyau, et 71 à 114 ms sur le second. Ce temps exclut le lancement du processus et le dessin du clavier.

### Mesures répétées sur le noyau `5.10.198-gd551a97f1410`

La v3.7.9 a terminé tous les essais avant un redémarrage volontaire du téléphone. Pour la v3.7.8, les mesures incomplètes ou manquantes ont été reprises à partir du Swipe turc sur le même noyau. Les 27 résultats par version couvrent les deux profils et le Swipe des neuf langues. La comparaison des durées a donc une valeur indicative.

Un autre test, réalisé avant ce redémarrage, répète un tracé fixe de dix points, 200 fois après 60 passages de chauffe par série. L’ordre des versions était 3.7.8, 3.7.9, 3.7.9, 3.7.8. Le français a été mesuré au début et à la fin de chaque passage. Chaque décodage a renvoyé trois candidats. En prenant la médiane des valeurs de chaque langue, le temps médian passe de 105,08 à 102,97 µs et le P95 de 196,77 à 198,66 µs. Les écarts de P95 varient selon la langue, de −6,18 µs en chinois à +21,54 µs en italien. Deux séries par version et par langue, quatre en français, ne suffisent pas à établir une différence de vitesse durable.

## Pilotes, sécurité et vérifications sur ordinateur

- Sur le P26, le service sous Shizuku a détecté `touch_kbd` (3 232 × 906, cinq contacts) et les 29 touches de `P26-keyboard`. La lecture de `key_mode_enable` est refusée au processus Android `shell`. Le diagnostic signale donc `mode=unknown`. Les permissions système ont été conservées.
- Les [63 scénarios de détection](drivers.py) et le [rejeu des événements](driver_events.cpp) couvrent notamment les deux générations, les matrices incomplètes, l’exclusion de l’écran, les flèches et les variations de pression sans déplacement. Les contrôles mémoire ASan et UBSan passent sur ordinateur. Les nouveaux pilotes `touch_keypad` et `qpnp_keypad` restent à valider sur matériel.
- Le test de [30 000 frappes synthétiques](layouts371.py) sur trois dispositions relevait 750 écarts sur la majuscule turque « İ » en 3.7.8. La v3.7.9 réussit les 16 716 corrections et les 13 284 cas à conserver. Les différentes dispositions reprennent les mêmes phrases.
- Le [banc de frappe français et anglais](language.py) passe avec et sans modèle binaire. Les [essais monolingues](multilingual.py) donnent 1 250 résultats conformes sur 1 250 pour chacune des quatre langues testées, le turc, l’allemand, l’espagnol et l’italien.
- Les [20 exemples](switching.py) et les [1 000 messages multilingues](mixed371.py) donnent le texte attendu avec les trois configurations testées, qui activent respectivement trois, six et neuf langues. Chaque configuration conserve les 750 messages corrects et corrige les 250 autres.
- Les 10 000 comparaisons du [Swipe avec le calcul exhaustif](swipe.py), les tests des deux profils et les 1 248 combinaisons de touches de la palette passent. Les 29 contrôles du [mécanisme de mise à jour hors ligne](device/updates/UpdateTests.java) passent sur le P26.
- Une seconde compilation isolée reproduit les 111 fichiers de l’APK hors signature et les cinq fichiers du module Magisk. Les 98 ressources du dossier `assets` autres que le service tactile sont identiques à celles de la v3.7.8 publiée.

Empreinte SHA-256 de l’APK testé `1f3aa5514f70a8833e15184875fc570c91222cc4841876e7f014ebd7dcfe093f`.
