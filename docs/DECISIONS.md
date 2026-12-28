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

## Import

- **PDF dans un lot :** avec « un fichier » ou « N images », un PDF n'est jamais mélangé à d'autres fichiers. Il termine le groupe d'images en cours, signalé s'il est incomplet. Avec « tout », images et pages se suivent dans un seul document.
- **Fichiers écartés :** un doublon ou un fichier illisible garde sa place dans le regroupement, puis sort de son document, marqué « incomplet ». Sinon, tous les recto-verso suivants mélangeraient deux cartes. Un fichier retiré à la main ne garde pas de place.
- **Regroupement par défaut d'une catégorie à pages :** « tout = un document », sauf si le lot ne contient que des PDF : chacun donne alors son document (règle PDF de la section 3.2).
- **Une seule conversion :** `ImageStore` copie et convertit toutes les images. Le module d'import n'écrit que les pages de PDF.
- **PDF reçu en flux** (certaines applications de cloud) : `PdfRenderer` demande un vrai fichier. Une copie temporaire est ouverte puis aussitôt supprimée.
- **Écran d'import :** un seul écran à étapes. Le brouillon complet, aperçu compris, est dans un fichier privé, car un très gros lot dépasse l'état sauvegardé d'Android : rien n'est perdu si Android ferme i-Scan pendant le choix des fichiers.
- **Un import à la fois :** le menu Importer montre l'import en cours, puis son bilan tant qu'il n'a pas été vu.
- **Fichiers non repris :** doublons, retraits et erreurs sont dans une même liste. Un fichier remis avant toute modification reprend sa place ; après, il arrive à la fin.
- **Bilan :** si une image échoue, son document n'est pas créé et toutes ses images sont citées.
- **Reprise d'un import :** le plan est écrit une seule fois et ne contient pas d'avancement. Chaque document a une clé unique, enregistrée dans la même transaction que lui, dans une table liée à `ImportBatch` et sans lien vers le document : un document supprimé pendant l'import ne revient pas.
- **Reprise d'un long PDF :** ses pages déjà écrites sont gardées jusqu'à la création du document. Un arrêt par Android ne fait donc pas tout recommencer.
- **Fichier qui arrête l'application :** après trois départs sans progrès, il est abandonné et cité dans le bilan.
- **Lots d'images d'un import :** ils passent par `ImageTransaction`, mais seul l'import les termine. Ils n'apparaissent jamais dans les scans en attente ou récupérés.
- **« Choisir des photos » :** ouvre le sélecteur de fichiers limité aux images, pas celui des photos d'Android. Ce dernier cache le vrai nom des fichiers, dont dépendent l'ordre, les recto-verso et le JSON.
- **Téléphone plein :** l'import se met en pause au premier manque de place, au lieu de mettre chaque document en erreur. Il ne reprend qu'à la demande.
- **Très grandes images à redresser ou convertir :** au-delà de 16 mégapixels, elles sont lues par bandes et ramenées juste sous cette limite, donc au-dessus de la taille gardée par les catégories. Un format qu'Android ne lit pas par bandes est divisé par deux.
- **Pas de service de premier plan :** l'import n'affiche pas de notification et ne demande pas de permission. Application fermée, Android peut le ralentir ou le mettre en pause ; il reprend ensuite.

## Export

- **Une seule lecture des documents :** un ZIP s'écrit entrée par entrée. CSV, TXT et index grandissent donc dans des fichiers temporaires, ajoutés à la fin du ZIP.
- **Fichiers partiels :** tout est préparé dans un dossier `.part`, puis déplacé. Un lot en échec retire aussi les autres lots, mais une interruption les garde.
- **Nouvelle tentative :** `exportedAt` doit rester le même, car il donne le nom des fichiers. Un seul export à la fois, chacun dans son dossier. WorkManager arrête un travail après 10 minutes : l'émulateur de la CI écrit environ 155 Mo/s (1,2 Go en 7,2 à 7,7 s, images déjà lues), soit plus de 90 Go. Pas de service de premier plan pour l'instant ; un téléphone lent reste à mesurer.
- **Nom des lots :** `export_…_tout_lot-001.zip`, seulement s'il y a plusieurs lots. CSV seul et TXT seul ne sont pas découpés.
- **`corrections` du JSON :** `null` pour un champ non corrigé, liste vide si l'utilisateur a tout supprimé. En mode faces, les champs corrigés sont ceux du document et se répètent dans le JSON de chaque image. `corrections.libelle` n'est rempli qu'en mode pages, où le libellé se corrige à part ; il marque alors toutes les pages comme corrigées.
- **`source` :** celle de l'image dans le JSON (une face importée peut être refaite au scanner), celle du document dans le CSV.
- **CSV :** `date_ajout` au format `2026-12-05`. Les cellules commençant par une tabulation, un retour à la ligne ou une variante pleine chasse de `=`, `+`, `-`, `@` sont aussi neutralisées ([OWASP](https://owasp.org/www-community/attacks/CSV_Injection)). Un champ personnalisé qui porte le nom d'une colonne fournie devient `champ_<nom>`.
- **Téléphones du CSV :** `01 23 45 67 89` pour un numéro français, `+44 20 7946 0958` pour un autre, d'après le pays choisi dans les réglages. Une cellule de cette forme n'est pas neutralisée, car elle ne peut rien calculer. `+33123456789` et `+33 612 345 678` reçoivent l'apostrophe : un tableur y lirait un seul grand nombre et perdrait le `+`.
- **TXT, mode pages :** les champs suivent leur page, sous `[CHAMPS PAGE 1]`. Sans aucune valeur, le bloc des champs est absent.

### Écrans d'export

- **Un seul écran** pour les choix, la progression et le résultat : il n'y a qu'un export à la fois, et rouvrir l'écran montre où il en est. Quitter la progression ne l'arrête pas.
- **Prompt présélectionné** d'après les catégories réellement présentes dans l'export, et non d'après le filtre : une sélection de flyers prend le prompt des flyers.
- **Modèles :** ils gardent des catégories, pas une période ni une sélection. Un modèle dont toutes les catégories ont été supprimées n'exporte rien, au lieu de tout exporter. Le lancer demande un appui, plus un second s'il reste des textes à lire.
- **Colonnes et taille des lots :** le dernier choix est gardé pour l'export suivant. Tant que les colonnes sont celles par défaut, un nouveau champ personnalisé s'y ajoute.
- **Rétablir l'original** remplit le champ sans enregistrer : on peut encore revenir en arrière.
- **Plusieurs lots** s'enregistrent dans un dossier choisi, un fichier seul sous un nom choisi.
- **Langue :** l'activité est toujours en français, comme les textes. Sans cela, le calendrier de Material s'affiche dans la langue du téléphone.
- **Partage :** `FileProvider` limité à `cache/exports`, en lecture. Un export enregistré ou abandonné est supprimé du cache à la fermeture de son résultat. Un export partagé l'est au plus tôt une heure plus tard, même si un autre export le remplace : l'application qui le reçoit peut encore être en train de le lire. Le partage est noté quand une application est choisie, pas à l'ouverture de la liste.
- **Reprise :** la demande est gardée dans `export.json`, avec sa date. Une tentative interrompue garde les lots déjà terminés, si les documents choisis et les options n'ont pas changé, et reprend au suivant. Une valeur corrigée entre-temps n'apparaît pas dans un lot déjà terminé. Sans découpage, elle recommence du début. Ouvrir l'application la relance tout de suite. Si un document change pendant l'export, il recommence une seule fois.
- **Enregistrement :** la taille copiée est vérifiée, et un fichier incomplet est supprimé de l'emplacement choisi. Les adresses sont notées avant la copie, avec une permission persistante rendue à la fin : si l'application est fermée au milieu, le démarrage suivant supprime ces fichiers et l'écran le dit.
- **Champ désactivé :** un champ personnalisé désactivé dans toutes les catégories exportées n'a ni colonne ni clé, sauf si l'utilisateur y a saisi une valeur.
- **`champs` du JSON :** ce sont les valeurs lues sur la face ou la page. Une face photographiée en plusieurs images les répète dans le JSON de chacune.
- **Position des blocs :** le moteur donne la position des lignes. Un bloc prend le rectangle qui les entoure et la moyenne de leurs confiances.
- **Prompt fourni :** son texte n'est écrit en base que si l'utilisateur le change. Sinon, il suit les mises à jour de l'application.

## Extraction

- **SIRET :** la clé de Luhn est contrôlée sur les 14 chiffres et sur le SIREN qu'ils contiennent. Exception de La Poste (`356 000 000`) : somme des chiffres multiple de 5. Sources, deux dépôts de l'État : [Annuaire des Entreprises](https://github.com/annuaire-entreprises-data-gouv-fr/site/blob/main/src/utils/helpers/siren-and-siret.ts) pour l'exception, [SignalConso](https://github.com/betagouv/signalconso-siret-extractor/blob/main/src/siret.ts) pour la règle.
- **SIREN :** neuf chiffres annoncés comme un téléphone (`Tél : 732 829 320`) ne donnent pas de SIREN.
- **TVA :** format et clé pour la France, clé en chiffres seulement. Pour les autres pays, format seul, et uniquement après un libellé comme « TVA » sur la même ligne.
- **Sites :** un domaine sans `www.` ni `http` doit avoir une extension courante. Une extension inconnue (`.corn`) est refusée. Les réseaux sociaux vont dans leur propre champ.
- **Ville :** elle doit commencer par une majuscule, sinon `12000 visiteurs` serait une adresse.
- **Champ par mot-clé :** la valeur est tout le reste de la ligne après le premier mot-clé.
- **Libellé sans lettre latine :** `sans-texte`, car il n'y a pas de translittération.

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
- **Essai manuel du 28 décembre 2026 :** APK signé v1.0.0 sur un émulateur API 35 avec Google Play. Scanner réel, import, export, sauvegarde et restauration fonctionnent, y compris après la fermeture du processus. Juste après le premier démarrage, le scanner s'est annoncé une fois indisponible, puis « Réessayer » a suffi ; non reproduit sur deux autres installations. Un vrai téléphone reste à essayer.
- **Mesures de performance :** `.github/scripts/measure.sh` mesure à chaque PR le démarrage, l'OCR, la recherche et le défilement de la version passée par R8. Une valeur lente ne fait rien échouer, une mesure absente si : un émulateur sans carte graphique ne dit pas si un téléphone est assez rapide.
- **Écarts avec les cibles de performance :** valeurs du commit `481a8a4`, le 25 décembre 2026, sur l'**émulateur** de la CI, sans carte graphique. Un téléphone reste à mesurer.

  | Mesure | Cible | Émulateur | Écart |
  |---|---|---|---|
  | Démarrage à froid, sans document | 2 s | 1,40 à 2,07 s, médiane 1,76 s | Dépassée 1 fois sur 10 |
  | Démarrage à froid, 1 000 documents | 2 s | 1,48 à 2,15 s, médiane 1,80 s | Dépassée 2 fois sur 10 ; documents affichés en 2,12 s, médiane |
  | Lecture d'une carte de 7 mégapixels, texte et codes | 2 s | 2,44 à 3,19 s, médiane 2,59 s | **Manquée** |
  | Recherche, 1 000 documents | 300 ms | 19 à 469 ms, médiane 54 ms | **Dépassée** 2 fois sur 10 |
  | Défilement, 1 000 documents | Fluide | 83 % d'images en retard ; fil principal : médiane 1,1 ms, 90 % sous 8,1 ms | Non concluant sans carte graphique |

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
- **Détail et correction :** un seul écran, avec l'image au-dessus et le contenu dessous (côte à côte en paysage). « Modifier » ajoute les actions de correction sans déplacer l'image. Toucher une ligne marche dans les deux cas, d'où les trois appuis.
- **Lignes sur l'image :** chacune réagit sur au moins 48 dp ; entre deux lignes proches, la plus proche du doigt gagne. La liste du texte propose les mêmes lignes, pour TalkBack et les grandes polices.
- **Saisie en cours :** écrite en base à chaque frappe. « Retour » la garde et le détail propose de la reprendre ; « Annuler » l'efface.
- **« Annuler » d'un message :** il annule l'action que le message annonce, pas la dernière en date. Le dépôt renvoie cette action, ou rien si la saisie ne change rien.
- **Renommer un champ libre :** toutes ses valeurs changent ensemble, avec la valeur saisie, et s'annulent ensemble. Une valeur modifiée depuis garde sa modification et reprend seulement l'ancien nom.
- **Liens :** seules les adresses web s'ouvrent, quel que soit le contenu d'un QR code. « Appeler » ouvre le clavier du téléphone sans lancer l'appel.
- **Champ libre devenu réutilisable :** sa règle simple cherche son propre nom comme mot-clé ; elle se modifie dans les réglages.
- **Licences :** la liste vient du plugin Gradle de Google `oss-licenses-plugin`, à partir des bibliothèques réellement placées dans l'APK, y compris celles que contiennent ML Kit et les services Google Play. Seule une version release la contient ; un build debug affiche un texte de remplacement. Le plugin ne lit pas les POM parents : `libphonenumber` et `listenablefuture` sont ajoutés à la main dans `Licenses.kt`, comme les icônes Material Symbols. Son écran tout prêt n'est pas utilisé : il ajouterait une bibliothèque et un autre style.
- **Espace utilisé :** les images mises de côté, le travail en cours, le dernier export et une sauvegarde en cours de vérification ou de restauration comptent comme fichiers temporaires.
- **Accessibilité :** les visites en images passent les écrans principaux aux contrôles du scanner d'accessibilité de Google (noms, cibles, contrastes), en clair, en sombre, en police 200 % et en paysage. Une erreur fait échouer la CI. Les avertissements sont dans les captures publiées.
- **Actions du bas :** elles prennent au plus la moitié de la fenêtre, puis défilent. En paysage, elles cacheraient sinon le contenu ; elles laissent même leur place au champ tant que le clavier est ouvert.
- **Icônes :** Material Symbols de Google (licence Apache 2.0), copiées une à une dans `:core:ui`. La bibliothèque complète n'est plus maintenue.

## Lecture et corrections

- **Une seule table pour les corrections :** chaque ligne est une décision de l'utilisateur (texte, libellé, valeur ajoutée, changée ou supprimée). Rien d'automatique n'y écrit. Les valeurs trouvées par les règles sont dans une autre table, et la fusion se fait à la lecture (`mergeValues`).
- **Valeur supprimée ou remplacée :** elle est reconnue par sa forme comparable et par sa forme écrite, car la première change avec la région des téléphones.
- **Rétablir une valeur que l'OCR ne trouve plus :** elle revient comme valeur manuelle, sinon elle disparaîtrait.
- **Annuler :** historique de 50 modifications par document. Il est vidé quand une face est refaite ou supprimée, et quand la catégorie change.
- **Texte corrigé d'une face refaite :** il reste en place, « à vérifier », et les règles continuent de le lire. Si la face avait plusieurs photos, leurs textes sont réunis.
- **Libellé pendant l'attente :** tant qu'une image non lue précède la première ligne lisible, l'ancien libellé reste.
- **Faces vers pages :** le nom corrigé de l'entreprise devient aussi le libellé manuel, sinon le nom des fichiers exportés reviendrait au texte mal lu. Les champs libres vont sur la page de leur source, sinon sur la page 1.
- **Champ désactivé pour une catégorie :** l'effet est immédiat, car les valeurs sont filtrées à l'affichage. Une valeur manuelle reste visible.
- **Champ personnalisé supprimé :** ses valeurs manuelles deviennent des champs libres.
- **Ordre de la file :** document le plus récent d'abord, pour qu'une carte n'attende pas la fin d'un livre. Une image en échec passe après les autres ; après 3 essais, elle attend une relance manuelle.
- **Réduction impossible** (mémoire ou place) : l'image reste à sa taille d'origine, sans nouvel essai.
- **Recherche :** FTS4 avec contenu externe, entretenu par les déclencheurs de Room. Une entrée par document en mode faces, une par page en mode pages, pour ne pas indexer tout un livre à chaque page lue.
- **`OcrWorker` sans `HiltWorkerFactory` :** il prend ses dépendances par un `EntryPoint`, ce qui évite de remplacer l'initialisation de WorkManager.
- **Règle R8 pour ML Kit** (`core/ocr/consumer-rules.pro`) : sans elle, R8 retire les constructeurs que ML Kit appelle par réflexion, et la lecture échoue seulement dans l'APK publié.
- **Erreur imprévue de ML Kit :** elle compte comme un essai raté de l'image et la file continue. Seul le type de l'erreur est journalisé.
- **Téléphone plein :** toutes les écritures des corrections, champs et brouillons renvoient une erreur au lieu de fermer l'application.
- **Décision prise pendant une nouvelle lecture :** elle s'applique à la valeur que l'utilisateur avait sous les yeux, même si le texte a changé entre-temps.
- **Pages vers faces, valeur supprimée d'une seule page :** elle reste visible si une autre page l'affiche encore.
- **Pages vers faces, libellé manuel :** en mode faces, le libellé suit l'entreprise. Le libellé tapé reste en base et revient si le document repasse en pages.
- **Réduction et nouvelles règles :** 3 essais au maximum, comme la lecture. Ensuite, l'image garde sa taille ou ses valeurs. Une nouvelle image passe avant l'application des règles aux anciens documents.
- **File en attente après une erreur :** un nouveau scan ou l'ouverture de l'application relance la lecture tout de suite, sans attendre le délai de WorkManager, qui peut atteindre 5 heures.
- **Confiance de ML Kit :** la valeur 0 est lue comme « inconnue ». À vérifier sur un vrai téléphone.

## Sauvegarde et restauration

- **Un module `:core:backup`** en plus de ceux du PRD : il ne connaît la base, les images et les réglages que par des interfaces.
- **Bascule au démarrage :** après la confirmation, i-Scan écrit une demande, se ferme et se rouvre. Les fichiers sont déplacés avant que quoi que ce soit ait ouvert la base. Aucune lecture, aucun import, export ou nettoyage ne peut donc tourner pendant le remplacement.
- **Coupure :** chaque groupe de déplacements est suivi d'une étape écrite sur le disque, et le démarrage suivant reprend là. L'ancienne bibliothèque n'est supprimée qu'après l'ouverture de la nouvelle. Si l'application s'arrête pendant cette ouverture, l'ancienne revient.
- **Accès aux fichiers de l'utilisateur :** les permissions durables de l'ancienne bibliothèque sont rendues après l'ouverture de la nouvelle. Un export en cours d'enregistrement se termine avant la fermeture : son journal part avec l'ancienne bibliothèque, donc plus rien n'effacerait un fichier coupé.
- **Ce qui part avec l'ancienne bibliothèque :** les scans en attente, l'import préparé ou en cours, l'export en cours, les travaux de WorkManager et le cache. Un import commencé dans la bibliothèque sauvegardée n'est pas repris : ses fichiers ne sont plus lisibles.
- **Copie de la base :** `VACUUM INTO`, donc une seule transaction. Les images supprimées pendant la sauvegarde ne quittent le disque qu'à la fin.
- **Manifeste en dernier :** le ZIP s'écrit d'une traite, même vers un stockage en ligne, et un fichier coupé n'a pas de manifeste.
- **Fichier non fiable :** seuls les noms attendus sont écrits, tout est mesuré et comparé au manifeste, et la base doit avoir exactement les tables et les déclencheurs de l'application. Chaque document est relu avant la confirmation.
- **Image déjà perdue :** elle n'empêche pas la sauvegarde. Elle est comptée et signalée.
- **Durée :** Android arrête un travail ordinaire après environ 10 minutes, et chaque essai repart du début. La sauvegarde et la vérification passent donc au premier plan (type `dataSync`, notification discrète). L'autorisation de notifier n'est pas demandée : le service tourne sans elle. Si Android refuse le premier plan, le travail continue comme avant, avec 3 essais. L'export reste un travail ordinaire.
- **Remplacer une ancienne sauvegarde :** le journal note le début de l'écriture. Avant, un échec ou une annulation laisse le fichier choisi intact.
- **Téléphone plein pendant la bascule :** l'étape est le nom d'un fichier vide, donc la changer ne demande pas de place, et 1 Mo est réservé à la confirmation. Si un déplacement échoue malgré tout, l'ancienne bibliothèque revient et l'accueil l'annonce. Si même ce retour échoue, l'application s'arrête au lieu d'ouvrir une bibliothèque incomplète, et réessaie au prochain démarrage.
- **Limites du fichier :** 150 000 fichiers et un manifeste de 32 Mo, soit 75 000 images avec leurs miniatures.
