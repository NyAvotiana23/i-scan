# Décisions

Choix qui ne se déduisent pas du code, avec leur raison.

## Projet

- **Nom et identifiant :** i-Scan, `com.iscan.app`. L'identifiant ne change plus après la première release : Android y verrait une autre application, avec d'autres données.
- **Build debug :** identifiant `com.iscan.app.debug`, pour l'installer à côté de l'application réelle sans toucher à ses données.
- **Namespace de `:feature:import` :** `com.iscan.feature.importer`, car `import` est un mot réservé.

## Interprétation de la spécification

- **Libellé :** recalculé quand les faces changent (refaire, réordonner, ajouter, supprimer). Le numéro ne change jamais, sauf changement de catégorie.
- **Date du nom :** date d'ajout, dans le fuseau du téléphone au moment de l'ajout.
- **OCR :** une image donne un résultat. Le texte d'une partie est celui de ses images, dans l'ordre, séparées par un saut de ligne.
- **`confiance` d'un bloc :** ML Kit ne la donne que par ligne. Valeur = moyenne des lignes qui en ont une, sinon `null`.
- **JSON et CSV :** le JSON garde les valeurs d'origine. Le CSV les met en forme (téléphones nationaux, SIRET et SIREN avec espaces).
- **CSV, mode faces :** `partie` contient la liste `face-1 | face-2` et `texte_page` est vide.
- **CSV, mode pages :** `partie` contient `page-001` et les colonnes `texte_face_*` sont vides.
- **Statut OCR d'un document**, par priorité : `ERREUR`, `EN_COURS`, `EN_ATTENTE`, `TERMINE`, puis `SANS_TEXTE` si toutes les images le sont.
- **`adresses` :** « code postal + ville ».
- **TXT, mode pages :** les titres sont `[PAGE 1]`, `[PAGE 2]`…
- **Doublons d'import :** empreinte du fichier source (le PDF entier pour un PDF), comparée aux documents encore présents.

## Export

- **Une seule lecture des documents :** un ZIP s'écrit entrée par entrée. CSV, TXT et index grandissent donc dans des fichiers temporaires, ajoutés à la fin du ZIP.
- **Fichiers partiels :** tout est préparé dans un dossier `.part`, puis déplacé. Un lot en échec retire aussi les autres lots.
- **Nouvelle tentative :** `exportedAt` doit rester le même, car il donne le nom des fichiers. Un seul export à la fois : chacun commence par supprimer les dossiers `.part` abandonnés.
- **Nom des lots :** `export_…_tout_lot-001.zip`, seulement s'il y a plusieurs lots. CSV seul et TXT seul ne sont pas découpés.
- **`corrections` du JSON :** `null` pour un champ non corrigé, liste vide si l'utilisateur a tout supprimé. En mode faces, les champs corrigés sont ceux du document et se répètent dans le JSON de chaque image. `corrections.libelle` n'est rempli qu'en mode pages, où le libellé se corrige à part ; il marque alors toutes les pages comme corrigées.
- **`source` :** celle de l'image dans le JSON (une face importée peut être refaite au scanner), celle du document dans le CSV.
- **CSV :** `date_ajout` au format `2026-12-05`. Les cellules commençant par une tabulation, un retour à la ligne ou une variante pleine chasse de `=`, `+`, `-`, `@` sont aussi neutralisées ([OWASP](https://owasp.org/www-community/attacks/CSV_Injection)). Un champ personnalisé qui porte le nom d'une colonne fournie devient `champ_<nom>`.
- **Téléphones du CSV :** seuls les numéros français sont mis en forme, sans libphonenumber. Les autres restent tels quels.
- **TXT, mode pages :** les champs suivent leur page, sous `[CHAMPS PAGE 1]`. Sans aucune valeur, le bloc des champs est absent.

### Écrans d'export

- **Un seul écran** pour les choix, la progression et le résultat : il n'y a qu'un export à la fois, et rouvrir l'écran montre où il en est. Quitter la progression ne l'arrête pas.
- **Prompt présélectionné** d'après les catégories réellement présentes dans l'export, et non d'après le filtre : une sélection de flyers prend le prompt des flyers.
- **Modèles :** ils gardent des catégories, pas une période ni une sélection. Un modèle dont toutes les catégories ont été supprimées n'exporte rien, au lieu de tout exporter. Le lancer demande un appui, plus un second s'il reste des textes à lire.
- **Colonnes et taille des lots :** le dernier choix est gardé pour l'export suivant. Tant que les colonnes sont celles par défaut, un nouveau champ personnalisé s'y ajoute.
- **Rétablir l'original** remplit le champ sans enregistrer : on peut encore revenir en arrière.
- **Plusieurs lots** s'enregistrent dans un dossier choisi, un fichier seul sous un nom choisi.
- **Langue :** l'activité est toujours en français, comme les textes. Sans cela, le calendrier de Material s'affiche dans la langue du téléphone.
- **Partage :** `FileProvider` limité à `cache/exports`, en lecture. Les fichiers sont supprimés au début de l'export suivant, car l'application qui les reçoit peut encore être en train de les lire.

## Versions des outils et bibliothèques

Vérifiées le 2026-12-24 sur `maven.google.com`, `repo1.maven.org`, `plugins.gradle.org` et `services.gradle.org`. Dernière version stable, sauf :

| Outil | Retenu | Dernière stable | Raison |
|---|---|---|---|
| AGP | 9.4.1 | 9.5.3 | Dernière prise en charge par Kotlin 2.5.0 d'après sa [table de compatibilité](https://kotlinlang.org/docs/gradle-configure-project.html) |
| Gradle | 9.8.2 | 9.9.4 | Même table : série 9.8 |
| Compose BOM | 2026.09.00 | 2026.12.00 | Les BOM suivantes exigent `compileSdk` 37.1, absent du poste de développement |
| Coil | 3.6.3 | 3.7.0 | Même raison : la 3.7 exige `compileSdk` 37.1 |
| detekt | 1.23.8 | 1.23.8 | La 2.0 n'existe qu'en alpha |

- **Room 3** (`androidx.room3`) plutôt que Room 2 : c'est la version stable actuelle, et la base est neuve. Elle demande un `SQLiteDriver` et n'expose plus les API `SupportSQLite`.
- **Hilt 2.61** ne sait pas lire les classes compilées par Kotlin 2.5. `iscan.hilt` impose donc `kotlin-metadata-jvm` 2.5.0 à son processeur. À retirer dès qu'une version de Hilt prend en charge Kotlin 2.5.
- **API 37** est stable : `compileSdk` 37.0 et `targetSdk` 37.
- Le catalogue contient les versions de toutes les bibliothèques prévues. Un module ne déclare que ce qu'il utilise.

## Build et qualité

- **Version :** `versionCode` = majeur × 10 000 + mineur × 100 + correctif, calculé et contrôlé dans `build-logic` (`AppVersion.kt`), à partir de la propriété Gradle `appVersion`. Sans elle, la version est `0.0.1`, inférieure à toute version publiée.
- **ABI :** `arm64-v8a` et `armeabi-v7a` en release. Le debug ajoute `x86_64` pour l'émulateur.
- **detekt :** 300 lignes par classe et 40 par fonction, composables compris. detekt 1.x n'a pas de règle sur la longueur d'un fichier : ce repère se contrôle en relecture.
- **Android Lint :** tout avertissement est une erreur. Seules sont désactivées les règles qui signalent qu'une version plus récente existe, car leur résultat dépend de la date et non du code.
- **Couleurs :** palette fixe « encre et papier », sans couleurs dynamiques, pour garder une identité propre.
- **Tests instrumentés :** émulateur API 35 dans GitHub Actions.
- **Build `minified` :** même code que la release, passé par R8, avec la clé debug et `x86_64`. La vérification (`SelfCheck`) est dans l'application et non dans un APK de test, qui imposerait de garder du code que R8 retire de la version publiée.
- **Cache Gradle en CI :** fournisseur `basic` de `setup-gradle`, fondé sur `actions/cache` et libre, plutôt que le fournisseur propriétaire par défaut.
- **Release en deux jobs :** celui qui exécute le code du projet a la clé mais ne peut pas écrire dans le dépôt ; celui qui publie peut écrire mais n'exécute aucun code du projet.

## Données et images

- **SQLite embarqué** (`BundledSQLiteDriver`) plutôt que celui du téléphone : même version, donc même comportement, d'Android 8 à la dernière version.
- **Table `Counter` :** elle porte aussi le préfixe et le dossier, et survit à sa catégorie. C'est ce qui réserve ces identifiants à vie. Un préfixe changé avant le premier document redevient libre, car aucun export n'a pu l'utiliser.
- **Fréquence d'usage :** nombre de numéros attribués par la catégorie, documents supprimés ou déplacés compris.
- **Lots d'images :** chaque enregistrement passe par un dossier de travail, dont la description est écrite avant la première copie. Toutes les images sont copiées, puis traitées, publiées et ajoutées à la base en une transaction. Un lot interrompu est repris au démarrage, dans l'ordre des scans ; la table `SavedBatch` évite d'enregistrer deux fois le même.
- **Lot qui échoue :** faute de place ou à cause de la base, il est gardé et l'utilisateur peut réessayer. S'il arrête l'application trois fois de suite pendant sa reprise, il attend une demande de l'utilisateur, pour ne pas empêcher l'application de s'ouvrir.
- **Lot repris mais refusé :** si son document a disparu ou est plein, il reste en attente avec la raison. L'utilisateur peut réessayer ou abandonner chaque lot, sans choisir une autre destination. Une catégorie visée par un lot en attente ne peut pas être supprimée.
- **Ordre des lots :** un ajout attend les lots plus anciens du même document ou de la même face, que « Réessayer » relance aussi. Refaire une face annule au contraire ses lots plus anciens : un vieux scan ne remplace jamais un scan plus récent.
- **Image illisible :** elle est signalée par sa position, et les autres images du lot sont enregistrées. Si l'image semble valable mais que son décodage échoue, un second essai a lieu avant de la déclarer illisible. Sa copie est mise en quarantaine.
- **Résultat d'une reprise :** il est gardé en base jusqu'à ce que l'utilisateur l'ait vu, avec les pages manquantes.
- **Journal `TRUNCATE` :** le journal par défaut de Room peut perdre les dernières transactions lors d'une coupure de courant. Celui-ci est plus lent en écriture, sans effet visible à ce volume.
- **Quarantaine :** une image publiée que la base ne mentionne pas est mise de côté sept jours avant d'être supprimée, ou moins si la place manque pour un scan. Abandonner un lot supprime ses images tout de suite.
- **Préfixe et dossier :** 30 caractères au plus, et aucun nom réservé par Windows (`con`, `aux`, `nul`…), car les exports y sont ouverts.
- **Contrat d'activité pour le scanner :** Android peut fermer i-Scan pendant que le scanner de Google est ouvert. Un contrat enregistré reçoit quand même les images, contrairement à une fonction suspendue.
- **Image à l'envers :** ses pixels sont tournés et le JPEG est réécrit en qualité 95, y compris en qualité Maximum. Une image déjà droite garde ses pixels intacts.
- **Très grande image à tourner ou à convertir :** au-delà de 16 millions de pixels, elle est décodée à une résolution inférieure pour ne pas saturer la mémoire.
- **Qualité Léger :** comme en Standard, une image déjà assez petite n'est pas recompressée.

## Interface

- **Un seul écran de capture :** il ouvre le scanner et enregistre, pour un nouveau document comme pour refaire, compléter ou continuer. La cible du scan est dans la route, donc dans l'état sauvegardé : les images sont enregistrées même si Android a fermé i-Scan entre-temps.
- **Scan interrompu :** chaque ouverture du scanner a un identifiant de lot, gardé dans l'état sauvegardé. Un résultat reçu ou enregistré deux fois ne crée donc qu'un document. L'accueil signale les scans récupérés et ceux qui attendent.
- **Espace insuffisant :** l'alerte propose de réessayer ou de scanner quand même.
- **Réordonner :** la poignée se glisse, et s'ouvre aussi en menu (monter, descendre, premier, dernier) pour ceux qui ne peuvent pas glisser. TalkBack reçoit les mêmes actions.
- **Options avancées d'une catégorie :** un seul bouton rétablit les valeurs par défaut, sauf le préfixe et le dossier, dont dépendent les exports.
- **Faux dépôts des tests :** dans les `testFixtures` de `:core:ui`, partagés par les modules d'écran.
- **Icônes :** Material Symbols de Google (licence Apache 2.0), copiées une à une dans `:core:ui`. La bibliothèque complète n'est plus maintenue.
