# Journal des versions

Toutes les évolutions notables de i-Scan. Le format suit [Keep a Changelog](https://keepachangelog.com/fr/1.1.0/) et les versions suivent [SemVer](https://semver.org/lang/fr/).

La section d'une version devient telle quelle le texte de sa GitHub Release.

## [Non publié]

### Ajouté

- Lecture du texte et des QR codes sur le téléphone, sans réseau, dans une file qui reprend après une fermeture ou un redémarrage.
- Champs repérés dans le texte et les QR codes, champs personnalisés, et libellé tiré de la première ligne lisible.
- Corrections manuelles conservées après une nouvelle lecture, une face refaite ou un changement de catégorie, avec annulation et retour à la valeur lue.
- Recherche dans les textes et les valeurs corrigés, sans tenir compte des accents ni des majuscules.
- Import d'images et de PDF en arrière-plan, repris après une fermeture : regroupement avec aperçu modifiable, doublons signalés, progression et bilan.

## [0.2.0]

Première version qui scanne. Les documents affichent « Lecture en attente » : l'OCR arrive dans la version 0.3.0, qui lira aussi ceux scannés d'ici là.

### Ajouté

- Base locale des documents, avec les catégories Carte de visite, Flyer et Livre de salon, et les catégories personnelles.
- Numérotation par catégorie, jamais réutilisée, même après une suppression ou un changement de catégorie.
- Copie privée des images, remises à l'endroit et sans position GPS, avec miniatures. Un enregistrement interrompu est repris au démarrage suivant, et une image illisible ne fait pas perdre les autres.
- Accès au scanner de documents de Google, avec un message clair quand il n'est pas disponible.
- Accueil avec la liste des documents, les filtres par catégorie et la sélection multiple pour déplacer ou supprimer.
- Scan en série : le scanner se rouvre en un seul appui après chaque document. Un livre se continue par sessions.
- Détail d'un document : images zoomables, faces ou pages à refaire, réordonner, compléter ou supprimer.
- Gestion des catégories : création en un écran, modification, ordre, masquage et suppression.

## [0.1.0]

Première version installable. Elle sert à vérifier l'installation et les mises à jour avec Obtainium ; le scan arrive dans la version 0.2.0.

### Ajouté

- Application i-Scan, avec thèmes clair et sombre et un accueil provisoire.
- APK unique et signé pour `arm64-v8a` et `armeabi-v7a`, à partir d'Android 8.0.
- Sauvegarde automatique Android désactivée : aucune donnée de l'application ne part vers le cloud.
