# i-Scan

Application Android pour scanner des cartes de visite, des flyers et des livres de salon, en extraire le texte sur le téléphone, puis exporter le tout dans un ZIP structuré.

- Les documents restent sur le téléphone : ni compte, ni serveur, ni synchronisation.
- L'OCR et la lecture des QR codes fonctionnent hors ligne.
- Les recherches sur les entreprises se font **en dehors** de l'application, à partir de l'export.

Les versions publiées et leurs nouveautés sont dans [CHANGELOG.md](CHANGELOG.md).

Android 8.0 (API 26) ou plus récent, sur un téléphone ARM.

| Accueil | Scan enregistré | Lecture | Correction | Export |
|---|---|---|---|---|
| ![Liste des documents](docs/images/accueil.webp) | ![Confirmation après un scan](docs/images/confirmation.webp) | ![Champs reconnus sur une carte](docs/images/detail.webp) | ![Choix du champ pour une ligne de texte](docs/images/correction.webp) | ![Choix de l'export](docs/images/export.webp) |

Ces captures viennent des tests automatiques. Les entreprises sont inventées.

## Lecture automatique

Chaque image scannée est lue en arrière-plan, sans bloquer le scan suivant. La file reprend après une fermeture ou un redémarrage.

- i-Scan retient le texte, les QR codes et les champs reconnus : entreprise, téléphone, e-mail, site, SIRET, etc. Les réglages permettent d'en ajouter.
- L'entreprise est la première ligne lisible d'une carte. Elle reste « À vérifier » jusqu'à ta confirmation, car l'OCR peut se tromper.
- Tout se corrige. Tes corrections sont enregistrées à part : relancer l'OCR ne les remplace pas, et le texte d'origine se rétablit d'un toucher.

## Ranger et retrouver

- Un document a autant de faces que nécessaire. Le « + » à côté des faces prend une photo ou importe des images.
- Les libellés rangent les documents de toutes les catégories. Un document peut en avoir plusieurs, et un libellé peut en contenir d'autres.
- La liste se filtre par catégorie et par libellé. La recherche porte sur tout, ou seulement sur l'entreprise, les téléphones et e-mails, ou le texte.

## Importer des scans existants

Menu de l'accueil, puis **Importer** : images JPEG, PNG, WebP ou HEIC (si le téléphone sait le lire), et PDF. Un aperçu montre les documents avant de les créer.

- L'ordre suit le nom des fichiers : `2` vient avant `10`. Avec deux images par document, nomme le recto puis le verso à la suite.
- Un fichier déjà importé est laissé de côté, mais tu peux le remettre.
- L'import continue en arrière-plan. Application fermée, Android peut le ralentir ; il reprend ensuite.
- Les images sont supposées déjà cadrées. Pour une photo brute, passe par **Scanner**.

## Exporter

Menu de l'accueil, puis **Exporter** ; ou une sélection de documents, puis **Exporter**.

```text
export_20261205_143210_tout.zip
├── prompt-recherche.txt
├── resultats.csv
├── resultats.txt
├── index.json
└── flyers/
    └── 20261205_flyer-001_boulangerie-martin/
        └── face-1/image-1/
            ├── 20261205_flyer-001_boulangerie-martin_face-1_image-1.jpg
            └── meta-data-ocr.json
```

- Le nom de l'entreprise corrigé donne le nom des dossiers et des fichiers.
- Le CSV et le TXT contiennent les valeurs corrigées. `meta-data-ocr.json` garde le texte lu, avec les corrections à part.
- `libelles` contient les libellés, chacun avec ses parents : `Salons › Lyon`. `libelle` est le titre du document.
- `prompt-recherche.txt` est à donner à une IA avec l'export. Il se modifie dans les réglages.
- Le CSV s'ouvre d'un double-clic dans Excel en français. Une apostrophe précède une cellule que le tableur prendrait pour une formule.
- L'export continue en arrière-plan. Si Android l'interrompt, il reprend après le dernier lot terminé.

## Sauvegarder et restaurer

**Réglages**, puis **Sauvegarde et restauration**. La sauvegarde est un seul fichier ZIP avec toute la bibliothèque : documents, images, textes, corrections, catégories, champs, prompts, modèles d'export, réglages et numéros. L'export, lui, sert à travailler avec les documents : il ne se restaure pas.

- **Le fichier n'est pas chiffré.** Il contient tous les documents en clair : garde-le dans un endroit sûr, hors du téléphone.
- Les scans encore en attente n'y sont pas. L'écran le signale : termine-les d'abord sur l'accueil.
- Une image déjà introuvable n'empêche pas la sauvegarde. Elle est comptée et signalée.
- Si tu choisis le fichier d'une ancienne sauvegarde, elle est perdue dès que l'écriture commence, même en cas d'échec ensuite. Choisis plutôt un nouveau nom.
- La restauration vérifie d'abord tout le fichier, puis demande ton accord. Elle **remplace** toute la bibliothèque, sans fusion. Les scans en attente et un import ou un export en cours sont perdus.
- i-Scan redémarre pour restaurer. Si la nouvelle bibliothèque ne s'ouvre pas, l'ancienne revient. Prévois assez de place pour les deux.
- Une sauvegarde faite par une version plus récente de i-Scan est refusée : mets d'abord l'application à jour.
- La sauvegarde et la vérification continuent en arrière-plan. Android peut montrer une notification pendant ce temps : c'est l'usage de l'autorisation `FOREGROUND_SERVICE_DATA_SYNC`. i-Scan ne demande pas le droit de notifier ; sans lui, le travail se fait quand même.

## Compiler

Il faut un JDK 21 et le SDK Android avec `platforms;android-37.0` et `build-tools;36.0.0`. Indique le chemin du SDK dans `ANDROID_HOME` ou dans `local.properties`.

```bash
./gradlew assembleDebug
```

L'APK est dans `app/build/outputs/apk/debug/`. Il s'installe à côté de la version publiée, sans toucher à ses données.

Contrôles lancés par la CI :

```bash
./gradlew :build-logic:ktlintCheck :build-logic:detekt :build-logic:test
./gradlew ktlintCheck detekt lint testDebugUnitTest assembleDebug
```

`./gradlew ktlintFormat` corrige la plupart des erreurs de mise en forme.

## Organisation

| Dossier | Contenu |
|---|---|
| `app` | Assemblage, navigation, thème |
| `core/*` | Modèles, base, stockage, scanner, OCR, extraction, import, export, sauvegarde, composants partagés |
| `feature/*` | Un module par écran ou parcours |
| `build-logic` | Configuration Gradle commune et calcul de la version |
| `docs` | [Décisions](docs/DECISIONS.md) |

## Signature

Toutes les versions doivent être signées avec **la même clé**. Android refuse une mise à jour signée avec une autre.

### Créer la clé

Une seule fois, **hors du dépôt** :

```bash
keytool -genkeypair -v -storetype PKCS12 -keystore i-scan-release.p12 \
  -alias i-scan -keyalg RSA -keysize 4096 -validity 10000
```

`keytool` demande un mot de passe. En PKCS12, celui de la clé est le même que celui du fichier. Le nom saisi est visible dans chaque APK : `CN=i-Scan` suffit.

### Garder une copie

> **Garde une copie de la clé et de son mot de passe hors de GitHub**, par exemple dans un gestionnaire de mots de passe et sur un support chiffré. GitHub ne permet pas de relire un secret. Sans cette clé, plus aucune mise à jour n'est possible : il faudrait désinstaller l'application, donc perdre les données qui n'ont pas été sauvegardées.

### Secrets GitHub

Dans **Settings → Secrets and variables → Actions** :

| Secret | Valeur |
|---|---|
| `KEYSTORE_BASE64` | Le fichier `.p12` encodé en base64 |
| `KEYSTORE_PASSWORD` | Mot de passe du fichier |
| `KEY_ALIAS` | Alias de la clé, ici `i-scan` |
| `KEY_PASSWORD` | Mot de passe de la clé, identique à `KEYSTORE_PASSWORD` en PKCS12 |

Ou avec GitHub CLI, qui demande les valeurs sans les afficher :

```bash
base64 < i-scan-release.p12 | gh secret set KEYSTORE_BASE64
gh secret set KEYSTORE_PASSWORD
gh secret set KEY_ALIAS
gh secret set KEY_PASSWORD
```

### Signer sur son poste

```bash
export KEYSTORE_FILE=/chemin/vers/i-scan-release.p12
export KEYSTORE_PASSWORD=… KEY_ALIAS=i-scan KEY_PASSWORD=…
./gradlew :app:assembleRelease -PappVersion=1.2.3 --no-configuration-cache
```

Sans `KEYSTORE_FILE`, l'APK release est construit mais non signé.

## Publier une version

1. Ajoute une section `## [1.2.3]` dans `CHANGELOG.md`. Elle devient le texte de la release.
2. Fusionne dans `main` et attends que la CI soit verte.
3. Crée et pousse le tag :

   ```bash
   git switch main && git pull
   git tag v1.2.3
   git push origin v1.2.3
   ```

Le workflow `release.yml` contrôle le tag, lance les tests, signe l'APK, vérifie sa signature et publie `i-scan-v1.2.3.apk` avec son empreinte `i-scan-v1.2.3.apk.sha256`.

Le tag a la forme `vMAJEUR.MINEUR.CORRECTIF`, avec mineur et correctif sous 100. `versionCode` = majeur × 10 000 + mineur × 100 + correctif.

Pour vérifier un APK téléchargé, avec les deux fichiers dans le même dossier :

```bash
sha256sum --check i-scan-v1.2.3.apk.sha256
```

## Installer avec Obtainium

[Obtainium](https://github.com/ImranR98/Obtainium) installe l'application depuis les releases GitHub et signale les nouvelles versions.

1. Installe Obtainium et ouvre **Ajouter une application**.
2. Colle `https://github.com/NyAvotiana23/i-scan` dans **URL de la source de l'application**, puis touche **Ajouter**.
3. Installe i-Scan et autorise Obtainium à installer des applications quand Android le demande.

Chaque release ne contient qu'un seul APK : il n'y a rien à choisir.

### Si le dépôt devient privé

Obtainium a alors besoin d'un jeton GitHub en lecture seule :

1. Sur GitHub, ouvre **Settings → Developer settings → Personal access tokens → Fine-grained tokens** et crée un jeton.
2. Limite-le à ce seul dépôt, avec la permission **Contents : Read-only** et une date d'expiration.
3. Dans Obtainium, colle-le dans **Paramètres → Spécifique à la source → Jeton d'accès GitHub**.

N'utilise jamais un jeton qui peut écrire : il est stocké sur le téléphone. Pense à le renouveler, sinon les mises à jour s'arrêtent.

## Données et confidentialité

- Les documents sont dans le stockage privé de l'application. Ils n'en sortent que par un export ou une sauvegarde que tu demandes.
- Le texte lu et tes corrections restent dans ce même stockage. Appeler, écrire ou ouvrir un site transmet seulement la valeur touchée à l'application qui s'ouvre.
- La sauvegarde automatique Android et le transfert vers un nouveau téléphone sont désactivés pour l'application.
- Les bibliothèques ML Kit de Google traitent les images **sur le téléphone**, mais envoient à Google des données techniques de diagnostic et d'usage. D'après [leur documentation](https://developers.google.com/ml-kit/android-data-disclosure) : modèle et version de l'appareil, nom et version de l'application, identifiants d'installation, identifiant de l'appareil pour le scanner fourni par les services Google Play, performances, configuration, taille des entrées et sorties, version de la fonction, type d'événement et codes d'erreur. Ces données sont chiffrées pendant l'envoi et ne sont pas transmises à des tiers. Les images et le texte lu ne sont [jamais envoyés](https://developers.google.com/ml-kit/terms). Google ne documente pas de moyen d'arrêter ces mesures.
