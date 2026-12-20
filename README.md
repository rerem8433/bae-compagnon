# Bae Compagnon

Appli Android pour utiliser **[Bae best bae cuisine](https://github.com/rhaiza93/bae-cuisine)** depuis son téléphone, sans taper l'adresse du robot dans un navigateur.

Bae remplace l'appli d'origine du **Monsieur Cuisine Connect** (Lidl, SKMC 1200) et sert une interface web sur le Wi-Fi de la maison. Bae Compagnon l'ouvre en plein écran, comme une vraie appli.

| Tutoriel | Connexion | Bae dans l'appli |
|:---:|:---:|:---:|
| ![Tutoriel](docs/tutoriel.png) | ![Connexion](docs/connexion.png) | ![Bae](docs/bae.png) |

## Ce qu'elle fait

- **Tutoriel au premier lancement**, en 3 étapes avec des captures de l'écran du robot : où trouver l'adresse IP, le port et le code d'appairage (Réglages › Téléphone dans Bae).
- **Fenêtre de connexion** : adresse IP, port (8080 par défaut, comme Bae) et code d'appairage. Le bouton **« Chercher le robot »** parcourt le Wi-Fi et trouve Bae tout seul. L'appli vérifie que c'est bien un robot Bae avant d'enregistrer.
- **Bae en plein écran**, dans un navigateur intégré, en portrait comme en paysage, sans recharger la page quand on tourne le téléphone.
- **Bouton Retour** : il revient en arrière dans Bae. Au début de l'historique, il ouvre un menu : nouveau code d'appairage, changer de robot, revoir le tutoriel, quitter.
- **Robot injoignable** : un écran propose de réessayer ou de changer d'adresse.

Toutes les fonctions sont celles de l'interface web de Bae : recettes, lancer une recette, suivre la cuisson, mode manuel, frigo, semaine, courses.

## Le code d'appairage

Bae tire un **nouveau code à chaque démarrage** (et après 10 essais ratés), et oublie alors les téléphones appairés. Après un redémarrage du robot, Bae redemande le code dès qu'une commande en a besoin ; on peut aussi le saisir par Retour › « Saisir un nouveau code d'appairage ». L'adresse IP et le port, eux, ne changent pas.

## Installation

1. Téléchargez l'APK de la [dernière version](../../releases/latest).
2. Ouvrez-le sur le téléphone et autorisez l'installation depuis cette source si Android le demande.
3. Suivez le tutoriel.

Android 6.0 ou plus récent. Le téléphone doit être sur le même Wi-Fi que le robot.

## Compiler

```bash
./gradlew :app:assembleRelease
```

JDK 17 ou plus récent et SDK Android (plateforme 34). Sans la clé de signature des versions publiées (gardée hors du dépôt), l'APK est signé avec la clé de débogage d'Android : il ne s'installe pas par-dessus une version publiée.

L'appli est volontairement simple : une seule activité en Kotlin (`app/src/main/kotlin/app/bae/compagnon/MainActivity.kt`), sans bibliothèque AndroidX, compatible avec Android 6.

## Licence

MIT, voir [LICENSE](LICENSE). Le logo Bae vient de [rhaiza93/bae-cuisine](https://github.com/rhaiza93/bae-cuisine) (MIT). Bae Compagnon n'est pas affiliée à Lidl ni à SilverCrest.

Code écrit avec [Claude Code](https://claude.com/claude-code).
