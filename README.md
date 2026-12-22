# Nina Tube

Lecteur YouTube sans publicité pour Android, à usage personnel.

L'application ne bloque pas les publicités : elle lit directement le flux de la vidéo, sans passer par
le lecteur officiel qui les insère. Aucun compte ni clé d'API n'est nécessaire.

## Fonctions

- Recherche avec suggestions, et accueil par catégories (podcasts, musique, jeux vidéo, directs, bandes-annonces)
- Choix de la qualité (1080p par défaut en Wi-Fi, 720p en données mobiles)
- Son en arrière-plan et écran éteint, avec commandes dans la notification
- Plein écran, image dans l'image, mini-lecteur
- Ouverture des liens YouTube : bouton « Partager » d'une autre application, ou lien collé dans la recherche

## Installer

Android 8.0 ou plus récent. Ouvrir l'APK sur le téléphone et autoriser l'installation depuis cette source.

Pour ouvrir les liens YouTube directement : Paramètres > Applications > Nina Tube > Ouvrir par défaut >
Ajouter un lien.

## Compiler

Il faut un JDK 17 ou plus récent et le SDK Android 37.1.

```bash
./gradlew :app:testDebugUnitTest :app:assembleRelease
```

L'APK est créé dans `app/build/outputs/apk/release/`. Les tests enregistrent des captures des écrans dans
`app/build/screens/`.

## Quand YouTube ne marche plus

YouTube change régulièrement son fonctionnement. Le correctif est presque toujours une nouvelle version de
[NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor/releases) : mettre à jour la ligne
`newpipe` dans `gradle/libs.versions.toml`, puis recompiler et réinstaller.

## À savoir

- Lire YouTube hors de ses applications officielles est contraire à ses conditions d'utilisation.
- NewPipeExtractor est sous licence GPL v3 : si l'application est diffusée, son code source doit l'être aussi,
  sous la même licence.
- `app/debug.keystore` est une clé de développement sans valeur secrète. Elle permet à chaque nouvel APK de
  mettre à jour le précédent. La remplacer par une clé privée avant toute diffusion.
