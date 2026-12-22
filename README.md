# Nina Tube

Lecteur YouTube sans publicité pour Android, à usage personnel.

L'application ne bloque pas les publicités : elle lit directement le flux de la vidéo, sans passer par
le lecteur officiel qui les insère. Aucun compte ni clé d'API n'est nécessaire.

## Fonctions

- Recherche avec suggestions, et accueil par catégories (podcasts, musique, jeux vidéo, directs, bandes-annonces)
- Choix de la qualité (1080p par défaut en Wi-Fi, 720p en données mobiles)
- Son en arrière-plan et écran éteint, avec commandes dans la notification
- Abonnements à des chaînes, avec leurs dernières vidéos réunies sur une page
- Favoris et historique, avec reprise de la vidéo où on l'avait laissée
- Sponsors sautés automatiquement, et au choix autopromotion, rappels, introductions et génériques
- Sous-titres, dans la langue retenue d'une vidéo à l'autre
- Plein écran, image dans l'image, mini-lecteur
- Ouverture des liens YouTube : bouton « Partager » d'une autre application, ou lien collé dans la recherche

## Installer

Android 8.0 ou plus récent. Le dernier APK est dans les
[versions du dépôt](https://github.com/Aurelien-D/youtube-apk-no-pub/releases/latest). Ouvrir l'APK sur le téléphone et autoriser l'installation depuis cette source.

Pour ouvrir les liens YouTube directement : Paramètres > Applications > Nina Tube > Ouvrir par défaut >
Ajouter un lien.

## Compiler

Il faut un JDK 17 ou plus récent et le SDK Android 37.1.

```bash
./gradlew :app:testDebugUnitTest :app:assembleRelease
```

L'APK est créé dans `app/build/outputs/apk/release/`. Les tests enregistrent des captures des écrans dans
`app/build/screens/`.

## Publier une version

GitHub lance les tests et compile l'APK à chaque pull request et à chaque changement de `main`. Sur `main`, il le
publie aussi dans les versions du dépôt, sous le numéro `versionName` de `app/build.gradle.kts`. Pour une nouvelle
version, augmenter `versionName` et `versionCode` ; sinon, l'APK de la version actuelle est remplacé.

## Vie privée

Abonnements, favoris et historique sont enregistrés sur le téléphone, et dans sa sauvegarde Android si elle est
activée. Pour sauter les sponsors, l'application interroge [SponsorBlock](https://sponsor.ajay.app) en n'envoyant que
le début de l'empreinte de la vidéo, ce qui ne permet pas de savoir laquelle est regardée. Désactiver tous les
passages à sauter dans les réglages supprime ces requêtes.

## Quand YouTube ne marche plus

YouTube change régulièrement son fonctionnement. Le correctif est presque toujours une nouvelle version de
[NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor/releases) : mettre à jour la ligne
`newpipe` dans `gradle/libs.versions.toml`, puis recompiler et réinstaller.

## À savoir

- Lire YouTube hors de ses applications officielles est contraire à ses conditions d'utilisation.
- Les données de SponsorBlock sont sous licence CC BY-NC-SA 4.0 : usage non commercial, avec mention de la source.
- NewPipeExtractor est sous licence GPL v3 : si l'application est diffusée, son code source doit l'être aussi,
  sous la même licence.
- `app/debug.keystore` est une clé de développement sans valeur secrète. Elle permet à chaque nouvel APK de
  mettre à jour le précédent. La remplacer par une clé privée avant toute diffusion.
