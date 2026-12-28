# LoomOfFate

[简体中文](README.md) | [English](README_EN.md) | **Français** | [Русский](README_RU.md)

> [!NOTE]
> Le nom de ce projet est inspiré de *Genshin Impact*. Toutes les présentations et traductions autres que le chinois simplifié ont été générées par IA sans relecture humaine ; si vous repérez des erreurs, n'hésitez pas à les signaler. Merci !

Un outil client multi-versions de résolution RNG, de prédiction et de lancer automatique sécurisé pour la table d'enchantement de **Minecraft Java 1.12.2 → 26.4.1**.

- **Auteur** : `Peruere666`
- **Environnement** : Client uniquement (aucune installation serveur requise)
- **Architecture** : Bibliothèque partagée `core/` en Java 8 pur + source unique de traductions `common-lang/` (4 langues, 121 clés) + adaptateurs légers dans `versions/`
- **Licence** : [LGPL-3.0-or-later](LICENSE) (texte GPLv3 complet joint dans [COPYING](COPYING))

---

## Matrice des versions supportées

| Minecraft | Chargeur | Archive JAR | Java | Codage / Trig | Synchro `xpSeed` | Détails clés |
| :--- | :--- | :--- | :---: | :--- | :--- | :--- |
| **26.4.1** | Fabric (`0.170.1+26.4.1`) | `loomoffate-0.2.0+mc26.4.1-fabric.jar` | 25 | `LP_VEC3` + `MODERN_DOUBLE_ROUND` | 16 bits bas | Non obfusqué, `GuiGraphicsExtractor`, infobulles différées |
| **1.21.11** | Fabric (`0.141.7+1.21.11`) | `loomoffate-0.2.0+mc1.21.11-fabric.jar` | 21 | `LP_VEC3` + `MODERN_DOUBLE_TRUNC` | 16 bits bas | Table sinus tronquée exacte 1.21.11, infobulles différées |
| **1.21.4** | Fabric (`0.119.4+1.21.4`) | `loomoffate-0.2.0+mc1.21.4-fabric.jar` | 21 | `SHORT_8000` + `CLASSIC_FLOAT_TRUNC` | 16 bits bas | `DataComponents`, calque d'infobulle immédiat |
| **1.21.1** | Fabric (`0.116.19+1.21.1`) | `loomoffate-0.2.0+mc1.21.1-fabric.jar` | 21 | `SHORT_8000` + `CLASSIC_FLOAT_TRUNC` | 16 bits bas | `Item.getEnchantmentValue()`, paquet `Rot` à 3 arguments |
| **1.20.1** | Fabric (`0.92.13+1.20.1`) | `loomoffate-0.2.0+mc1.20.1-fabric.jar` | 17 | `SHORT_8000` + `CLASSIC_FLOAT_TRUNC` | 16 bits bas | `Enchantment` classique et protection NBT |
| **1.12.2** | **Forge** (`14.23.5.x`) | `loomoffate-0.2.0+mc1.12.2-forge.jar` | 8 | `SHORT_8000` + `CLASSIC_FLOAT_TRUNC` | Masque 4 bits bas à 0 + `short` | **0 Mixin, 0 réflexion** (écoute Netty + événements Forge + `ForgeHooks.getEnchantPower`) |

---

## Fonctionnalités clés

- **Solveur RNG LCG 48 bits sans dépendance externe** : codecs `LP_VEC3` / `SHORT_8000`, trois tables trigonométriques exactes (`MODERN_DOUBLE_ROUND`, `MODERN_DOUBLE_TRUNC`, `CLASSIC_FLOAT_TRUNC`), solveur FP-LLL en `BigInteger` + énumération Schnorr-Euchner (3 lancers sur `26.4.1`/`1.21.11`, 4 lancers sur `1.12.2`–`1.21.4` par défaut).
- **Suivi RNG fantôme à 5 états explicites** : rétrograde en `À revérifier` face aux risques (sprint, nourriture, orbes d'XP, dégâts, eau) sans deviner de pas.
- **Panneau latéral repliable & infobulles complètes** : affiche tous les enchantements cachés, met en surbrillance le slot cible et empêche de jeter l'objet tenu par erreur.
- **Diagnostics en temps réel sans faux positifs** : détecte incompatibilités, plages de puissance disjointes et manque de bibliothèques (coûts explicites par niveau pour `1.12.2` / `1.20.1`).
- **Recherche asynchrone & auto-lancer sécurisé** : combo tampon optionnel (`4d+1`/`4d+2`), recharge `SWAP` sans clic `THROW`, recyclage par lots, listes blanches par défaut moderne (24) et 1.12.2 (15), arrêt d'urgence et commande `/loomoffate junk add | remove | reset | list`.

---

## Installation rapide et compilation

1. Copiez le JAR correspondant depuis [GitHub Releases](https://github.com/Peruere666/LoomOfFate/releases) dans `.minecraft/mods/` (Fabric nécessite Fabric API correspondant ; Forge `1.12.2` fonctionne seul sans Mixin).
2. Gardez 3–4 objets sûrs sur vous, restez immobile loin des orbes d'XP, ouvrez la table d'enchantement et cliquez sur **Résoudre**.
3. Pour compiler les 6 versions depuis les sources avec `build-all.ps1`, consultez [README_BUILD.md](README_BUILD.md).

---

## Avertissement sur l'équité en multijoueur

`LoomOfFate` est un outil client de prédiction RNG et d'automatisation. Il **ne modifie pas le serveur et ne contourne aucun anti-triche ni contrôle de permissions**. Avant de l'utiliser sur un serveur multijoueur, vérifiez qu'il est autorisé par les règles et les administrateurs du serveur.

---

## Remerciements et licence

Merci à la communauté technique Minecraft et à **Earthcomputer** (`EnchantmentCracker` / `clientcommands`) pour leurs recherches pionnières. `LoomOfFate` est une **implémentation indépendante (clean-room)** sans dépendance à `latticg`.

Copyright (c) 2026 `Peruere666` — Licence **GNU LGPL v3.0 or later (`LGPL-3.0-or-later`)** : [LICENSE](LICENSE) et [COPYING](COPYING).
