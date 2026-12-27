# P26 TouchSuite 3.7.7

L’APK de la version 3.7.7 pèse 39 976 586 octets. Son code de version passe de 21 à 22 et le certificat de signature reste celui de la v3.7.6. Le service `p26-touchd` distribué séparément est identique à celui de l’APK et du module Magisk.

## Vérifications sur le Zinwa P26

Les essais automatisés utilisent la disposition QWERTZ et le français, dans un éditeur Android temporaire qui désactive l’apprentissage personnalisé. Les séquences d’appuis utilisent les codes du clavier virtuel du service. Les contacts sur la palette sont simulés sur l’écran du P26. Chaque séquence est vérifiée en lisant le contenu du champ.

| Essai | Résultat |
| --- | --- |
| Appuis courts et longs, verrouillage, huit pages de symboles, retour aux lettres | 22/22 |
| Contacts accidentels, glissements, rangée de chiffres et annulation | 17/17 |
| Corpus français | 60/60, 1 264 touches |
| Entrée et fin de phrase | 12/12, 133 touches |
| Actions Envoyer et Rechercher interceptées localement | 4/4, 34 touches |
| Discussion locale | Saisie visible, aucun défilement involontaire, défilement volontaire conservé |

Dans la discussion de test, la même trajectoire synthétique a généré 31 événements en navigation et aucun pendant la saisie, une perte de focus ou une déconnexion. Le texte final était « Regarde comment ». Le déplacement volontaire sur l’écran a ensuite fait défiler la conversation.

Ces essais ne mesurent pas la pression réelle du pouce ni le confort du délai de 350 ms. Le scénario de discussion utilise un historique fictif. Il n’ouvre aucune application de messagerie. Les mesures de prédiction et de Swipe de la [v3.7.6](validation-v376.md) restent les dernières mesures complètes sur les neuf langues.

## Vérifications sur ordinateur

- Les [tests du clavier](Symbols.java) couvrent les 26 lettres dans les trois dispositions et les deux états d’inversion Y/Z, soit 156 paires d’appuis courts et longs. Les essais incluent 349 et 350 ms, la répétition, le déplacement du curseur, le changement de champ et le i turc.
- Les huit pages de la [palette](../android/src/com/zinwa/p26touch/SymbolPalette.java) couvrent 1 248 combinaisons de position, page, disposition et inversion Y/Z. On compte 153 caractères distincts avant changement de casse, dont les 32 signes de ponctuation ASCII.
- Les contrôles de correction passent avec les deux profils pour les six langues latines. Les tests de composition en chinois, coréen et japonais passent également.

## Reproduction

Avec le JDK, le SDK et le NDK indiqués dans le [guide de compilation](../README.md), exécuter depuis la racine du dépôt les commandes suivantes.

```bash
./scripts/build.sh
python3 tests/symbols.py
python3 tests/assets374.py
python3 scripts/verify_v3_audit.py
python3 tests/release376.py
python3 tests/release370.py
```

Le [guide du banc Android](device/README.md) décrit les modes `symbols`, `contacts`, `chat`, `actions` et le corpus français. Compiler l’éditeur avec l’option `--chat` pour inclure le rejeu du service tactile. La [palette du P26](palette-v377.png) montre les touches utilisées pendant l’essai.
