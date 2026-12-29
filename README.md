# Bae Compagnon

Appli Android pour utiliser **[Bae best bae cuisine](https://github.com/rhaiza93/bae-cuisine)** depuis son téléphone, sans taper l'adresse du robot dans un navigateur.

Bae remplace l'appli d'origine du **Monsieur Cuisine Connect** (Lidl, SKMC 1200) et sert une interface web sur le Wi-Fi de la maison. Bae Compagnon l'ouvre en plein écran, comme une vraie appli.

| Tutoriel | Connexion | Bae dans l'appli |
|:---:|:---:|:---:|
| ![Tutoriel](docs/tutoriel.png) | ![Connexion](docs/connexion.png) | ![Bae](docs/bae.png) |

## Ce qu'elle fait

- **Tutoriel au premier lancement**, en 4 étapes avec des captures de l'écran du robot : où trouver l'adresse IP, le port et le code d'appairage (Réglages › Téléphone dans Bae).
- **Fenêtre de connexion** : adresse IP, port (8080 par défaut, comme Bae) et code d'appairage. Le bouton **« Chercher le robot »** parcourt le Wi-Fi et trouve Bae tout seul. L'appli vérifie que c'est bien un robot Bae avant d'enregistrer.
- **Bae en plein écran**, dans un navigateur intégré, en portrait comme en paysage, sans recharger la page quand on tourne le téléphone.
- **Bouton Retour** : il revient en arrière dans Bae. Au début de l'historique, il ouvre un menu : mettre le robot en veille, appairer ce téléphone, changer de robot, diagnostic des commandes vocales, revoir le tutoriel, rechercher une mise à jour, quitter.
- **Commandes vocales et lecture à voix haute** : les boutons « Commandes » et « Voix » de Bae fonctionnent dans l'appli (voir plus bas).
- **Nouvelle version** : un message prévient, au plus une fois par jour, quand une version plus récente est publiée. Le menu du bouton Retour permet de l'ouvrir, ou de « Rechercher une mise à jour » tout de suite.
- **Robot injoignable** : un écran propose de réessayer ou de changer d'adresse.

Toutes les fonctions sont celles de l'interface web de Bae : recettes, lancer une recette, suivre la cuisson, mode manuel, frigo, semaine, courses.

## La voix

Dans une recette, touchez « Commandes » et autorisez le micro. Dites « suivant », « précédent », « répète », « pause », « c'est ajouté » ou « minuteur 10 minutes ». « Voix » lit les étapes à voix haute.

- **Bouton « Commandes » pâle : le micro n'écoute pas.** C'est le cas pendant la lecture à voix haute, pour que le téléphone ne s'entende pas lui-même. Attendez que le bouton redevienne vif, ou éteignez « Voix ».
- « Stop » demande toujours une confirmation à l'écran, et « reprends » est refusé si le bol est chaud (60 °C ou plus).
- La reconnaissance vocale est celle du téléphone, le plus souvent celle de Google. L'appli demande d'abord une reconnaissance sans Internet ; si le téléphone ne la propose pas, la voix peut être envoyée au service vocal.
- Un souci ? Retour › « Diagnostic des commandes vocales ».

## Le code d'appairage

Sur le robot, touchez Réglages › Téléphone › **« Appairer un téléphone »** : un code à 6 chiffres s'affiche pendant 3 minutes, pour un seul téléphone. Laissez cet écran ouvert le temps de le saisir dans l'appli. C'est à faire **une seule fois** : le téléphone reste appairé même si le robot redémarre, et apparaît sur le robot dans la liste des téléphones appairés, où l'on peut le retirer. Pour le faire plus tard : Retour › « Appairer ce téléphone (code) ».

Avec Bae 1.6 ou plus ancien, le code est déjà affiché, mais il change à chaque redémarrage du robot : il faut alors le saisir de nouveau. L'appli accepte aussi les codes à 4 chiffres d'avant Bae 1.6.0.

## Installation

1. Téléchargez l'APK de la [dernière version](../../releases/latest).
2. Ouvrez-le sur le téléphone et autorisez l'installation depuis cette source si Android le demande.
3. Suivez le tutoriel.

Android 6.0 ou plus récent. Le téléphone doit être sur le même Wi-Fi que le robot.

## Versions

Le numéro suit celui de Bae : Compagnon 1.8.0 accompagne Bae 1.8.0. Un quatrième nombre (1.6.1.1) désigne une version de Compagnon sortie entre deux versions de Bae.

L'appli demande à GitHub, au plus une fois par heure quand on l'ouvre, le numéro de la dernière version publiée. Elle n'envoie aucune donnée sur vous ou votre robot, et n'installe rien toute seule.

## Compiler

```bash
./gradlew :app:assembleRelease
```

JDK 17 ou plus récent et SDK Android (plateforme 34). Sans la clé de signature des versions publiées (gardée hors du dépôt), l'APK est signé avec la clé de débogage d'Android : il ne s'installe pas par-dessus une version publiée.

L'appli est volontairement simple : une seule activité en Kotlin (`app/src/main/kotlin/app/bae/compagnon/MainActivity.kt`), sans bibliothèque AndroidX, compatible avec Android 6.

## Licence

MIT, voir [LICENSE](LICENSE). Le logo Bae vient de [rhaiza93/bae-cuisine](https://github.com/rhaiza93/bae-cuisine) (MIT). Bae Compagnon n'est pas affiliée à Lidl ni à SilverCrest.

Code écrit avec [Claude Code](https://claude.com/claude-code).
