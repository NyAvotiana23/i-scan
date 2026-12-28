# Journal des versions

Toutes les évolutions notables de i-Scan. Le format suit [Keep a Changelog](https://keepachangelog.com/fr/1.1.0/) et les versions suivent [SemVer](https://semver.org/lang/fr/).

La section d'une version devient telle quelle le texte de sa GitHub Release.

## [1.0.1]

Version de vérification : i-Scan fonctionne exactement comme la 1.0.0, et tes documents restent en place.

### Vérifié

- L'APK publié de la 1.0.0 a été essayé de bout en bout sur un émulateur Android 15 avec Google Play : scanner de Google, import d'images et de PDF, lecture du texte, recherche, correction, export ZIP, puis sauvegarde et restauration après une réinstallation.
- Un scan est bien enregistré quand Android ferme i-Scan derrière le scanner, et un import interrompu par un arrêt brutal reprend sans document en double.

### Corrigé

- Les contrôles automatiques du projet n'échouent plus à cause de l'émulateur : l'écran d'accueil d'Android ne prend plus la place de l'application, et les mesures attendent la base de données.

## [1.0.0]

i-Scan sauvegarde et restaure toute ta bibliothèque, et devient plus confortable en paysage et avec TalkBack.

### Ajouté

- Sauvegarde complète dans un fichier ZIP : documents, images, corrections, champs, réglages, prompts, modèles et numéros.
- Restauration après vérification complète du fichier. La bibliothèque actuelle reste en place tant que la nouvelle n'est pas ouverte, même si le téléphone s'éteint.
- Réglages : espace utilisé par les images, les textes et les fichiers temporaires, données techniques envoyées par ML Kit, et licences des bibliothèques.

### Corrigé

- En paysage ou avec une très grande police, les boutons du bas des écrans principaux ne cachent plus le contenu, ni le champ pendant la saisie. En paysage, une marge évite l'appareil photo du téléphone.
- La fin d'un export, une recherche sans résultat, une liste vide et un import sans fichier lisible sont signalés à TalkBack. Le champ de recherche garde son nom une fois rempli.
- Les cadres des lignes laissent plus de place au début du texte, et réagissent sur toute leur largeur.
- La lecture d'une image cherche le texte et les codes en même temps.

## [0.5.0]

i-Scan exporte tes documents dans un dossier clair, avec les données et un prompt prêts pour rechercher les entreprises.

### Ajouté

- Export de tous les documents, par catégorie, par période ou d'une sélection : ZIP avec ou sans images, CSV ou TXT seul.
- Images rangées par document et par face ou page, avec les valeurs corrigées dans le CSV, le TXT et le JSON. Le JSON garde aussi le texte d'origine.
- Découpage en lots de 25 documents, au choix, sans jamais couper un document.
- CSV pour Excel et LibreOffice : accents, points-virgules, téléphones lisibles et formules neutralisées. Colonnes à choisir et à ordonner, champs personnalisés compris.
- Prompt de recherche d'entreprises joint à l'export et à copier en un appui. Il se modifie, se duplique et se choisit par catégorie, avec retour au texte d'origine.
- Modèles d'export, relancés en un appui.
- Export en arrière-plan avec progression et annulation, repris après une fermeture. Il peut attendre les textes pas encore lus.
- Enregistrement à l'emplacement choisi ou partage. Un fichier incomplet n'est jamais laissé à la place d'un export réussi.

## [0.4.0]

i-Scan importe les scans que tu as déjà. Les fichiers d'origine ne sont jamais modifiés.

### Ajouté

- Import d'images JPEG, PNG, WebP et HEIC, et de PDF, depuis l'accueil ou le bouton Scanner.
- Regroupement au choix : un fichier par document, plusieurs images à la suite (recto-verso) ou tout dans un seul document. Un PDF trop long pour la catégorie est découpé.
- Aperçu avant l'import : réordonner, séparer, fusionner ou retirer. Un aperçu modifié n'est pas perdu sans confirmation.
- Doublons signalés et laissés de côté, avec la possibilité de les remettre. Un fichier laissé de côté ne décale pas les recto-verso suivants : son document est marqué « Groupe incomplet ».
- Import en arrière-plan, repris après une fermeture sans document en double, avec progression, arrêt et bilan. Un fichier illisible n'arrête pas les autres.
- Téléphone plein : l'import se met en pause, puis reprend à la demande.
- Nom et date du fichier d'origine gardés avec chaque image importée.

## [0.3.0]

i-Scan lit les documents, et tout ce qu'il lit se corrige. Les documents scannés avec la version 0.2.0 sont lus aussi.

### Ajouté

- Lecture du texte et des QR codes sur le téléphone, sans réseau, dans une file qui reprend après une fermeture ou un redémarrage.
- Champs repérés dans le texte et les QR codes, champs personnalisés, et libellé tiré de la première ligne lisible.
- Corrections manuelles conservées après une nouvelle lecture, une face refaite ou un changement de catégorie, avec annulation et retour à la valeur lue.
- Recherche dans les textes et les valeurs corrigés, sans tenir compte des accents ni des majuscules.
- Détail : texte à copier, et boutons pour appeler, écrire ou ouvrir un site, sans aucune permission. L'OCR se relance image par image.
- Correction rapide : toucher une ligne sur l'image ou dans la liste, puis « Utiliser comme… ». Corriger l'entreprise prend trois appuis.
- Bouton « Modifier » dans le détail, et dans la confirmation dès que le texte est lu. L'image reste visible et zoomable pendant la saisie, et une saisie interrompue se reprend.
- Champ libre dans un document, qui peut devenir un champ personnalisé.
- Accueil : recherche dans la catégorie choisie ou dans tous les documents.
- Réglages : champs personnalisés avec essai en direct, champs par catégorie, pays des téléphones et longueur du libellé.

### Modifié

- Dans le détail, « Refaire », « Autre image » et « Ajouter une face » sont dans le menu.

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
