# Journal des versions

Toutes les évolutions notables de i-Scan. Le format suit [Keep a Changelog](https://keepachangelog.com/fr/1.1.0/) et les versions suivent [SemVer](https://semver.org/lang/fr/).

La section d'une version devient telle quelle le texte de sa GitHub Release.

## [Non publié]

### Ajouté

- Base locale des documents, avec les catégories Carte de visite, Flyer et Livre de salon, et les catégories personnelles.
- Numérotation par catégorie, jamais réutilisée, même après une suppression ou un changement de catégorie.
- Copie privée des images, remises à l'endroit et sans position GPS, avec miniatures. Un enregistrement interrompu est repris au démarrage suivant, et une image illisible ne fait pas perdre les autres.
- Accès au scanner de documents de Google, avec un message clair quand il n'est pas disponible.
- Règles d'extraction des champs, champs personnalisés et noms de documents, pas encore reliées aux écrans.

## [0.1.0]

Première version installable. Elle sert à vérifier l'installation et les mises à jour avec Obtainium ; le scan arrive dans la version 0.2.0.

### Ajouté

- Application i-Scan, avec thèmes clair et sombre et un accueil provisoire.
- APK unique et signé pour `arm64-v8a` et `armeabi-v7a`, à partir d'Android 8.0.
- Sauvegarde automatique Android désactivée : aucune donnée de l'application ne part vers le cloud.
