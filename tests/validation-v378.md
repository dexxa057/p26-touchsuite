# TouchSuite 3.7.8 · Validation Shizuku

Sur un Zinwa P26 sous Android 17, avec Shizuku 13.6.0 en mode débogage sans fil, le clavier et le gestionnaire de gestes démarrent dans des processus différents. Le [protocole de test](device/README.md) mesure séparément la disponibilité des gestes et leur retour après un redémarrage.

## Redémarrage sans USB après correction

Le P26 a redémarré sans câble sur son Wi-Fi de confiance. L’utilisateur a ouvert uniquement **P26 Gestes**. Les deux contrôles du [script de validation](device/check_boot.py) ont réussi.

| Temps depuis le démarrage | Événement |
| --- | --- |
| 19,9 s | Android charge le clavier. |
| 33,2 s | Le gestionnaire Shizuku renvoie la connexion à la quatrième tentative. |
| 34,1 s | Le service tactile confirme son démarrage. |
| 40,0 s | L’utilisateur ouvre P26 Gestes. |
| 101,8 s | Les sept gestes sont validés, câble toujours débranché. |

**7/7** — Swipe « salut », chiffre 5 par glissement, suggestion centrale, déplacement du curseur avec Espace, suppression et restauration d’un mot, Entrée + Q et défilement hors saisie. Aucune activité TouchSuite ou Shizuku n’a été ouverte avant le démarrage du service. Après rebranchement, le tableau de bord a confirmé la connexion à la même instance sous l’utilisateur Android `shell`. Le retrait de l’éditeur temporaire a laissé le clavier et le service actifs.

Ce résultat concerne le réseau et le téléphone testés. TouchSuite peut récupérer la connexion à un serveur Shizuku disponible. Le [démarrage de Shizuku lui-même](https://github.com/RikkaApps/Shizuku/releases/tag/v13.6.0) dépend notamment du Wi-Fi de confiance et du débogage sans fil.

L’APK installé correspond au fichier signé de la version 3.7.8, code 23. Son empreinte SHA-256 est `39fe7a82c73ed63574a1d57f696676de7308fb12ee14c4f629e14deaaf4eaefd`.

## Essai initial

Les sept gestes ont réussi après débranchement et redémarrage, une fois TouchSuite ouverte manuellement. Les journaux placent le lancement du clavier à 21,6 s et l’ouverture de TouchSuite à 79,8 s. Shizuku a fourni la connexion à ce moment-là. Le service tactile a confirmé son démarrage à 81,0 s. Ce premier essai échoue donc au contrôle du démarrage autonome.

Android indiquait que l’autorisation permanente était accordée. Le gestionnaire Shizuku indiquait zéro application autorisée, une [anomalie documentée sur Android 17](https://github.com/RikkaApps/Shizuku/issues/1988). Ce compteur ne suffit pas pour décider si le clavier est connecté.

## Reconnexion du clavier

En cas de connexion manquée sur Android 17, après déverrouillage du téléphone, le clavier déjà autorisé demande le service au [récepteur de Shizuku 13.6](https://github.com/RikkaApps/Shizuku/blob/v13.6.0/manager/src/main/java/moe/shizuku/manager/receiver/ShizukuReceiver.kt). Il vérifie l’identité de l’émetteur de la réponse, puis passe par les contrôles d’accès du SDK. La demande ne contient aucune donnée de saisie. Elle n’ouvre aucune fenêtre.

Lors de l’essai de reprise, Shizuku a été relancé depuis son interface sans fil alors que le clavier tournait déjà. L’arrêt contrôlé du service tactile a déclenché une reconnexion au premier essai. La nouvelle instance a démarré environ 0,94 s après la réponse du gestionnaire. Le clavier est resté en mémoire pendant tout le test. Le câble servait à piloter cet essai de reprise.

## Régressions sur le téléphone

| Contrôle | Résultat |
| --- | --- |
| Majuscules, verrouillage et palette de symboles | 22/22 |
| Contacts parasites et saisie | 17/17 |
| Phrases françaises | 60/60 |
| Touche Entrée | 12/12 |
| Actions de l’éditeur | 4/4 |
| Conversation locale | Défilement involontaire bloqué, défilement volontaire conservé |

Les tests utilisent un éditeur Android temporaire. Ils n’envoient aucun message. Les 115 contrôles et la conversation ont été rejoués après la correction de la reconnexion.

## Contrôles sur ordinateur

- Les tests des langues et des deux profils de prédiction passent. Les 98 ressources et bibliothèques de saisie comparées à la v3.7.7 sont identiques.
- Le rejeu logiciel couvre le tracé « salut », le chiffre 5, la suggestion centrale, le déplacement du curseur, l’effacement avec restauration et Entrée + Q avec les deux profils.
- Le service USB ou Magisk ignore la commande de redémarrage réservée à l’instance Shizuku. Le test vérifie aussi le refus d’une commande sans authentification.
- Le contrôle d’intégrité rejette une dépendance altérée. La construction isolée reproduit les 111 fichiers de l’APK hors signature et les 5 fichiers du module Magisk.
