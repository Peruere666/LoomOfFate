# LoomOfFate

[简体中文](README.md) | [English](README_EN.md) | **Français** | [Русский](README_RU.md)

> [!NOTE]
> Le nom de ce projet est inspiré de *Genshin Impact*. Toutes les présentations et traductions autres que le chinois simplifié ont été générées par IA sans relecture humaine ; si vous repérez des erreurs, n'hésitez pas à les signaler. Merci !

Un outil client de résolution RNG, de prédiction et de lancer automatique sécurisé pour la table d'enchantement de **Minecraft Java 26.4.1 (Fabric)**.

- **Minecraft** : `26.4.1` (non obfusqué)
- **Chargeur** : Fabric Loader `>=0.20.1` + Fabric API (`0.170.1+26.4.1`)
- **Java** : `25`
- **Environnement** : Client uniquement
- **Auteur** : `Peruere666`
- **Licence** : [LGPL-3.0-or-later](LICENSE) (texte GPLv3 complet joint dans [COPYING](COPYING))

---

## Fonctionnalités clés

- **Solveur RNG 48 bits `LpVec3` sans aucune dépendance externe**
  - N'utilise pas de bibliothèque externe comme `latticg` : implémente en Java pur un codec bidirectionnel `LpVec3` pour MC 26.4.1, `VanillaDropPhysics` (table sinus de 65 536 entrées incluse) et un solveur FP-LLL en `BigInteger` + énumération sphérique bidirectionnelle de Schnorr-Euchner.
  - Combine trois contraintes par lancer — rayon horizontal (`u2`), angle sécurisé par boîte englobante à 4 coins (`u1`) et différence verticale (`u3 - u4`) — pour verrouiller le RNG joueur 48 bits en seulement **3 lancers** verticaux par défaut, avec tolérance aux pas parasites et relance automatique jusqu'à 4–5 lancers.
  - Gestionnaire RNG fantôme à 5 états explicites (Non synchro / Calcul / Synchro / À revérifier / Désynchro) : les événements à risque (sprint, nourriture, orbes d'XP, dégâts, eau) rétrogradent vers `À revérifier` au lieu de deviner des pas.
- **Panneau latéral natif et repliable dans la table d'enchantement**
  - Thème bleu nuit étoilé dessiné via l'API native `GuiGraphicsExtractor` de MC 26.4.1 ; se replie en un badge compact `LoF +` et empêche de jeter accidentellement l'objet tenu en cliquant dessus.
  - Infobulles enrichies révélant tous les enchantements cachés de chaque emplacement, avec surbrillance étoilée pulsée or/émeraude sur le slot cible.
- **Diagnostics de faisabilité en temps réel sans faux positifs**
  - Exploite l'instantané du tag `IN_ENCHANTING_TABLE` synchronisé par le serveur en Java pur pour détecter les incompatibilités, les plages de puissance disjointes et le manque de bibliothèques/slots, avec aperçu mis en cache ligne par ligne et section dédiée **Enclume / Trésor uniquement**.
- **Recherche asynchrone multithread à double phase**
  - Recherche en parallèle (`CHUNK_SIZE = 256`) et évalue optionnellement les combinaisons **« 1 enchantement tampon bas niveau + lancers »** (`4d+1` / `4d+2`) pour réduire fortement le nombre de lancers nécessaires.
- **Automatisation sûre anti-perte pour serveurs survie**
  - N'envoie jamais de clic `THROW` direct depuis l'inventaire : recharge la barre rapide via `ContainerInput.SWAP` avant de jeter vers le bas, et gère le recyclage automatique par lots si vous avez moins d'objets que nécessaire.
  - Inclut une liste blanche de 24 objets sûrs par défaut et une protection à 8 contrôles `DataComponents` (nom personnalisé, enchantements, livres enchantés, conteneurs, sacs, ornements d'armure, durabilité, incassable).
  - Interruption immédiate en cas de mouvement, écran ouvert, dégâts, eau, sprint ou désynchronisation, avec restauration de l'angle de vue et du slot initial.
  - Commande client : `/loomoffate junk add | remove | reset | list`.

---

## Prérequis et installation

1. Installez **Minecraft 26.4.1**, **Java 25** et **Fabric Loader `>=0.20.1`**.
2. Installez **Fabric API** pour MC 26.4.1 (testé avec `0.170.1+26.4.1`).
3. Placez `loomoffate-0.1.0.jar` dans votre dossier `.minecraft/mods/` puis lancez le jeu.

## Démarrage rapide

1. Ayez au moins 3 objets sûrs sur vous (ex. pierre taillée ou terre ; configurable via **Objets sûrs** ou `/loomoffate junk`), restez immobile et éloignez-vous des orbes d'XP.
2. Ouvrez une table d'enchantement, placez un objet enchantable ou un livre et cliquez sur **Résoudre**.
3. Une fois synchronisé, sélectionnez vos enchantements voulus/exclus, les emplacements autorisés, la limite de lancers et l'option **Tampon**, puis cliquez sur **Chercher**.
4. Quand un plan est trouvé, cliquez sur **Auto-lancer**, rouvrez la table à la fin et enchantez le slot mis en surbrillance.

---

## Compiler depuis les sources

Requiert **JDK 25** :

```powershell
# Windows (PowerShell)
.\gradlew.bat clean test build
```

```bash
# Linux / macOS
./gradlew clean test build
```

Le JAR compilé est généré dans `build/libs/loomoffate-0.1.0.jar`. Pour utiliser un JDK 25 portable sans modifier vos variables système, consultez [README_BUILD.md](README_BUILD.md).

---

## Avertissement sur l'équité en multijoueur

`LoomOfFate` est un outil client de prédiction RNG et d'automatisation. Il **ne modifie pas le serveur et ne contourne aucun anti-triche ni contrôle de permissions**. Avant de l'utiliser sur un serveur multijoueur, vérifiez qu'il est autorisé par les règles et les administrateurs du serveur. Toute sanction résultant d'une infraction relève de la seule responsabilité de l'utilisateur.

---

## Remerciements et déclaration d'implémentation indépendante

Merci à la communauté technique Minecraft et à **Earthcomputer** (`EnchantmentCracker` / `clientcommands`) pour leurs recherches publiques pionnières sur le LCG joueur et le mécanisme `xpSeed`.

`LoomOfFate` est une **implémentation indépendante (clean-room)** conçue pour **Minecraft 26.4.1** : il ne copie aucun code de mod de crack RNG existant et ne dépend d'aucune bibliothèque tierce comme `latticg`.

---

## Licence

Copyright (c) 2026 `Peruere666`

Publié sous licence **GNU Lesser General Public License v3.0 or later (`LGPL-3.0-or-later`)** :
- [LICENSE](LICENSE) — texte complet GNU LGPL v3.0
- [COPYING](COPYING) — texte compagnon GNU GPL v3.0 référencé par la LGPL v3.0
