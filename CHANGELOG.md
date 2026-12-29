# Journal des versions

Toutes les évolutions notables de i-Scan. Le format suit [Keep a Changelog](https://keepachangelog.com/fr/1.1.0/) et les versions suivent [SemVer](https://semver.org/lang/fr/).

La section d'une version devient telle quelle le texte de sa GitHub Release.

## [1.4.0]

Les écrans vides s'illustrent de photos.

### Ajouté

- Des photos sur les écrans vides : bibliothèque sans document, aucun dossier, dossier vide, aucun libellé. Photos [Unsplash](https://unsplash.com/license) en WebP, 54 Ko en tout.

## [1.3.0]

Tes scans se rangent dans des dossiers, et chaque flyer s'ouvre sur l'écran qui suit un scan.

### Ajouté

- Dossiers et sous-dossiers. L'application s'ouvre sur la liste des dossiers ; un scan fait depuis un dossier y est rangé. Sélectionne des scans puis **Ranger dans un dossier** pour les déplacer. Les scans hors dossier sont dans **Non classés**.
- Mode **Photo libre**, à côté de **Scanner (cadre auto)** quand tu choisis la catégorie : l'appareil photo du téléphone, sans cadre. Tu recadres ensuite.
- **Recadrer**, dans le menu ⋮ d'une face ou d'une page, à tout moment. Le texte est relu après.
- **Ajouter du texte** sous le texte d'une image, et la corbeille pour supprimer les lignes choisies.
- Dans **Utiliser comme…** : Instagram, Facebook, TikTok, LinkedIn, WhatsApp, Site web, E-mail. Le texte écrit à côté d'un logo devient la bonne adresse, par exemple `@monsalon` donne `instagram.com/monsalon`.
- Les QR codes lus s'affichent sur l'écran qui suit un scan, avec **Ouvrir** pour un lien.

### Modifié

- Toucher un flyer dans la liste ouvre l'écran qui suit un scan, avec **Terminer**. Toucher une image l'ouvre en grand ; le retour y ramène.
- Les libellés s'affichent en pastilles dans la liste.

À la première ouverture, i-Scan propose de ranger tes scans actuels dans un dossier, ou de les laisser dans **Non classés**.

## [1.2.0]

Les libellés suivent tes documents dans les exports.

### Ajouté

- L'écran qui suit un scan précise que les libellés sont facultatifs.
- Colonne **Libellés** (`libelles`) dans le CSV, et liste `libelles` dans les fichiers JSON. Un libellé rangé dans un autre s'écrit avec lui : `Salons › Lyon`.

Si tu avais choisi tes colonnes, ou si un modèle d'export a les siennes, ton choix ne change pas : coche **Libellés** dans les colonnes du CSV.

## [1.1.0]

Tes documents se rangent avec des libellés, se retrouvent plus vite, et ont autant de faces que tu veux.

### Ajouté

- Libellés : range un document sous un client, un salon, une ville… juste après le scan, depuis son détail, ou plusieurs à la fois depuis la liste. Un document peut en avoir plusieurs, un libellé peut en contenir d'autres, et tu peux en créer un sans quitter l'écran.
- Filtre par libellé dans la liste, en plus des catégories. Un libellé montre aussi ce qui est rangé dans ses sous-libellés.
- Recherche ciblée : partout, dans l'entreprise, dans les téléphones et e-mails, ou dans le texte.
- Bouton « + » à côté des faces, et sur l'écran qui suit un scan : prends une photo ou importe des images de la galerie.
- Touche une ligne du texte, puis **Modifier**, pour corriger cette ligne seule.

### Modifié

- Les faces ne sont plus limitées. Le nombre de faces d'une catégorie sert seulement à préparer les imports et les noms de faces.
- Un long PDF importé peut rester entier au lieu d'être découpé.
- Un texte corrigé s'affiche ligne par ligne, avec un crayon sur les lignes corrigées. Le texte d'origine revient avec **Rétablir le texte OCR**.
- Une valeur se corrige d'un toucher, sans passer d'abord par **Modifier**.
- Le nom d'un document s'appelle maintenant « titre », pour ne pas le confondre avec les libellés.

La mise à jour garde tous tes documents. Pendant quelques minutes, la recherche ciblée ne trouve pas encore les anciens : i-Scan refait son index en arrière-plan.

## [1.0.1]

Version de vérification : i-Scan fonctionne exactement comme la 1.0.0, et tes documents restent en place.

### Vérifié

- L'APK publié de la 1.0.0 a été essayé de bout en bout : scanner de Google, import d'images et de PDF, lecture du texte, recherche, correction, export ZIP, puis sauvegarde et restauration après une réinstallation.
- Un scan est bien enregistré quand Android ferme i-Scan derrière le scanner, et un import interrompu par un arrêt brutal reprend sans document en double.

### Corrigé

- Les contrôles automatiques du projet sont plus fiables.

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
