# Blainville Lieux · Essai indépendant

Cette branche contient un APK d’essai distinct de Stationnement Blainville. L’onglet **Stationnement** s’ouvre au démarrage. Le paquet Android se termine par `.lieux.v318` pour permettre la coexistence avec les essais précédents, signés avec d’autres clés. Ses données restent séparées et les alertes de stationnement sont désactivées par défaut. La compilation d’essai utilise une clé de test et ne publie aucune mise à jour.

Depuis **Stationnement**, touche **Historique** pour ouvrir le calendrier ou la liste. L’aperçu montre les sept nuits précédentes lorsqu’au moins une est confirmée. Un tiret indique une nuit sans donnée confirmée. Les notifications Android et Bark affichent le côté autorisé dans le titre, selon la consigne publiée par la Ville. La ligne suivante indique « 🟢 Autorisé » ou « 🟡 Autorisé sauf certaines rues ». Dans ce dernier cas, vérifie les rues exclues.

**Explorer** réunit **Lieux**, **Patinoires** et **Baseball**. La vue Liste ou Carte est commune aux trois sections. Les recherches et les filtres restent propres à chacune.

Dans **Carte → Couches**, coche un ou plusieurs districts et touche **Voir la carte** pour les cadrer ensemble. **Tous les districts** rétablit les 12 zones sans modifier les pistes cyclables ni les repères. Les interrupteurs des districts et des repères sont indépendants. Même sans autre couche, tu peux masquer les lieux et les réafficher avec le bouton **Repères** sur la carte. Touche une zone pour l’ajouter à la sélection. Pour la retirer, décoche-la dans **Couches**. Touche un tracé pour en lire le type. Les lignes rouges en pointillés correspondent aux tronçons classés « Non conviviale » par la Ville.

**Réglages → Explorer** affiche séparément la dernière vérification des lieux et celle des districts et pistes cyclables. Touche **Actualiser maintenant** pour vérifier à nouveau ces deux sources, sans limite quotidienne. La flèche de Lieux et le geste de rafraîchissement vérifient le catalogue et mettent à jour les tracés si les liens de la Ville ont changé.

À la première ouverture de la journée, l’application vérifie les données d’Explorer. Une seule tentative automatique est lancée par date de Blainville, même après un redémarrage ou un échec. Si tu es hors ligne, réessaie depuis Réglages dès le retour du réseau. Les patinoires et les terrains de baseball conservent leur vérification à l’ouverture de leur section. Les fiches détaillées se chargent à la demande. Les alertes de stationnement restent indépendantes.

La carte reste disponible pendant le contrôle. Lorsqu’un fichier est inchangé, la Ville peut le confirmer sans renvoyer les coordonnées. En cas d’échec, la dernière carte validée reste disponible. La copie intégrée comprend les 12 districts et 178 tronçons de la [carte interactive de Blainville](https://blainville.ca/carte-interactive). Elle ne renseigne pas sur les fermetures, les travaux ou le déneigement. Pour renouveler la copie intégrée et les identifiants de version des fichiers, lance `python3 scripts/map_layers.py` à la racine du dépôt.

La liste générale regroupe les lieux par catégorie principale, avec les favoris en haut. « Tout replier » affiche les sections. Dans une fiche, toucher une étiquette sous « Sur place » ajoute ou retire un filtre. Chaque résultat doit répondre à tous les critères choisis. On peut fermer les filtres et les légendes en les faisant glisser vers le bas.

La carte cadre aussi les lieux hors de la limite approximative de Blainville. En vue d’ensemble, les lieux extérieurs ont la priorité. Au dézoom, les repères trop proches se regroupent sur un lieu réel. Touche deux fois pour agrandir la carte, ou une fois avec deux doigts pour réduire le zoom. Pour ajuster le zoom à une main, garde le doigt posé au deuxième toucher et glisse vers le bas pour agrandir ou vers le haut pour réduire. « Légende » est à côté de « Favoris », comme dans **Patinoires** et **Baseball**.

Dans **Filtres**, choisis un type de lieu ou explore les six sections d’activités et de services. La recherche accepte les mots sans accents. Le bouton du bas indique le nombre de résultats, en tenant compte de la recherche de lieux et des favoris. Fermer sans confirmer conserve les filtres précédents.

La [carte interactive de la Ville de Blainville](https://blainville.ca/carte-interactive) fournit les noms, les coordonnées et les catégories. L’extrait hors ligne du 31 décembre 2026 contient 119 points municipaux et de parcs, regroupés en 103 fiches. Les tracés et les supports à vélos isolés sont exclus. Les horaires et les coordonnées de contact sont chargés à la demande. La présence d’un équipement ne garantit pas son ouverture. Consultez **Patinoires** ou **Baseball** pour l’état des glaces et des terrains de baseball.

Les liens de téléchargement de la documentation ci-dessous visent uniquement la version publique. Pour tester cette branche, utilisez l’artefact **Blainville-Lieux** du workflow d’essai.

---

# Stationnement Blainville

Application Android gratuite, sans compte et sans publicité. Consultez les règles de stationnement hivernal de nuit à Blainville, du **15 novembre au 21 mars** de **minuit à 7 h**, et retrouvez les patinoires et les terrains de baseball dans l’onglet **Loisirs**.

> **Avis important :** Cette application est un projet indépendant et **non officiel**, sans affiliation avec la Ville de Blainville. Les renseignements publiés sur le [site officiel de la Ville de Blainville](https://blainville.ca/services/environnement-et-voirie/stationnement-nuit) ainsi que la signalisation sur rue ont toujours préséance.

---

## Fonctionnalités principales

- **Statut instantané** extrait directement du *Calendrier récapitulatif* officiel de la Ville de Blainville (autorisé côté pair/impair, autorisé partiellement avec lien vers les rues exclues, interdit, en attente de publication ou hors saison).
- **Notifications Android quotidiennes** dès **17 h 05** (heure de Blainville / `America/Toronto`), avec reprises automatiques jusqu'à 19 h, rappel local si le statut reste non confirmé, et préférences d'alertes configurables.
- **Notifications iPhone optionnelles via Bark (locales à votre appareil)** : désactivées par défaut sur chaque installation, sans destinataire prédéfini et sans synchronisation infonuagique. Les clés Bark sont chiffrées localement via Android Keystore, exclues des sauvegardes système et protégées contre les doublons persistants (Room + WorkManager).
- **Calendrier et historique mensuel** : vue calendrier et vue liste des statuts confirmés, sélection intelligente de la nuit applicable et statistiques mensuelles en français canadien.
- **Mises à jour depuis GitHub** : vérification automatique (au plus une fois par 24 h) ou manuelle à partir du dépôt officiel [`imBigo/Stationnement-Blainville`](https://github.com/imBigo/Stationnement-Blainville/releases/latest), avec affichage des nouveautés avant le téléchargement de `Stationnement-Blainville.apk`.
- **Widget d'écran d'accueil Material 3 (Jetpack Glance)** en formats **2×2** et **4×2**, avec thèmes clair/sombre et actualisation rapide.
- **Thèmes** Système, Clair et Sombre OLED.
- **Outils de diagnostic** intégrés (inspecteur de date sans notification, journal local, test de notification).

---

## Loisirs

- Passez de la liste à la carte pour consulter l’état des [patinoires](https://blainville.ca/activites/installations-recreatives/etat-des-patinoires) et des [terrains de baseball](https://blainville.ca/activites/installations-recreatives/etat-des-terrains-de-baseball). Touchez un parc pour comparer ses surfaces. La fiche met en évidence le jour en cours et les horaires spéciaux publiés par la Ville.
- L’étoile ajoute un parc à vos favoris. Vous pouvez combiner **Ouvert** et **Favoris**, puis chercher un parc, une rue ou une activité. La **Légende** explique les symboles et les groupes. Les marqueurs sont grisés si aucun parc ne correspond aux filtres.
- **Fermé** reprend une fermeture municipale. **Hors horaire** indique qu’une installation annoncée ouverte se trouve en dehors des heures publiées. **À vérifier** indique un état incertain. Confirmez les conditions dans la fiche officielle avant de vous déplacer.
- La date **Ville** vient du bulletin municipal. **Consulté** indique la dernière récupération sur ce téléphone. Tirez la liste vers le bas pour l’actualiser. Si le réseau est indisponible, la dernière copie valide peut rester en mémoire. Les loisirs ne déclenchent aucune alerte.

### Carte et confidentialité

**Ma position** est facultative. L’application demande une position approximative ou précise uniquement après un appui sur ce bouton. Le point disparaît après deux minutes ou en quittant la carte. L’application ne conserve aucun historique de position et ne suit pas vos déplacements en arrière-plan.

La carte charge les images de la zone visible auprès de [© contributeurs OpenStreetMap](https://www.openstreetmap.org/copyright). Ces requêtes indiquent la zone consultée au fournisseur. Les favoris sont propres à l’application installée. Si vous avez utilisé la version d’essai indépendante **Blainville Loisirs**, vos favoris d’essai ne sont pas transférés.

Les repères proviennent des [points d’intérêt de la Ville](https://blainville.ca/api/v1/pois). Le contour de Blainville est indicatif. Adapté de Statistique Canada, [Fichier des limites des subdivisions de recensement](https://geo.statcan.gc.ca/geo_wa/rest/services/2025/lcsd000a25s_e/MapServer/0), 2025. Cela ne constitue pas une approbation de ce produit par Statistique Canada.

---

## Installation sur Android (sans ordinateur)

1. Ouvrez la page des [**dernières versions (Releases)**](https://github.com/imBigo/Stationnement-Blainville/releases/latest) sur votre téléphone Android.
2. Sous **Assets**, touchez **`Stationnement-Blainville.apk`** pour le télécharger.
3. Ouvrez le fichier téléchargé depuis votre navigateur ou l'application **Fichiers**.
4. Si Android le demande, autorisez **Installer des applis inconnues** pour votre navigateur ou gestionnaire de fichiers, puis confirmez l'installation.

### Passer à la signature permanente

Les anciennes versions GitHub jusqu’à la 2.1 ont été signées avec des clés temporaires distinctes. Android peut afficher **Application non installée**. Si vous utilisez une de ces anciennes versions, notez vos réglages et assurez-vous de pouvoir récupérer vos clés Bark sur les iPhone concernés avant de désinstaller l’ancienne version. La désinstallation efface les données locales, y compris les destinataires. Installez ensuite le dernier APK et reconfigurez vos alertes une seule fois.

### Mettre à jour l'application

- L'application vérifie automatiquement la présence d'une nouvelle version sur GitHub (désactivable dans **Réglages → À propos**).
- Depuis la version **2.1.1**, ouvrez une dernière fois l’APK de la version 2.2 ou d’une version ultérieure. Choisissez **Mettre à jour** sans désinstaller l’application.
- Dès la **2.2**, touchez la notification ou ouvrez **Réglages → À propos → Vérifier les mises à jour**. Choisissez **Mettre à jour** pour lancer le téléchargement. Les vérifications automatiques ne téléchargent jamais l’APK.
- Sur Android 8 ou plus récent, si Android le demande, autorisez l’installation depuis **Stationnement Blainville** et revenez dans l’application. Confirmez la mise à jour dans la fenêtre Android.
- Le téléchargement est écrit directement dans la session d’installation Android. Il faut de l’espace temporaire, mais aucune copie supplémentaire n’est créée dans **Téléchargements**. La taille et l’empreinte SHA-256 de l’APK sont comparées aux données de GitHub avant de demander l’installation.
- Si l’installation intégrée est indisponible, ouvrez **Voir les nouveautés → Voir sur GitHub** pour effectuer une installation manuelle.
- Vos préférences, votre historique et votre configuration locale sont conservés lors d'une mise à jour tant que l'APK provient de la même signature officielle.

---

## Configuration recommandée après l'installation

1. **Notifications Android :** Acceptez la permission de notifications Android pour recevoir l'alerte quotidienne dès 17 h 05.
2. **Batterie (Pixel / Android) :** Dans **Réglages → Paramètres Android → Batterie**, choisissez **Non restreinte** pour limiter les retards de vérification en arrière-plan.
3. **Widget d'écran d'accueil :** Maintenez votre doigt sur l'écran d'accueil → **Widgets → Stationnement Blainville** (**2×2** ou **4×2**).
4. **Notifications iPhone avec Bark (facultatif) :** Ouvrez **Réglages → Notifications à distance → Configurer un iPhone**, installez l'application gratuite **Bark** sur l'iPhone, puis collez la clé ou l'URL `https://api.day.app/...` dans l'application.

---

## Compiler localement (Android Studio ou ligne de commande)

### Prérequis
- **JDK 21** (ou Android Studio récent)
- **Android SDK** (API 37)

### Étapes

```bash
# 1. Cloner le dépôt
git clone https://github.com/imBigo/Stationnement-Blainville.git
cd Stationnement-Blainville

# 2. Créer une clé de développement locale si nécessaire. Ne pas la publier.
if [ ! -f debug.keystore ]; then
  keytool -genkeypair -keystore debug.keystore -alias androiddebugkey \
    -storepass android -keypass android -keyalg RSA -keysize 2048 \
    -validity 10000 -dname "CN=Android Debug,O=Android,C=CA"
fi

# 3. Exécuter les tests unitaires et Robolectric
./gradlew :app:testDebugUnitTest

# 4. Générer l'APK installable
./gradlew :app:assembleDebug
```

L'APK généré se trouve à :
`app/build/outputs/apk/debug/app-debug.apk`

Pour installer sur un appareil connecté en USB (débogage USB activé) :

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

---

## Publication Android (propriétaire du dépôt)

Les APK distribués proviennent de la variante `release`. Un APK de développement signé localement ne peut pas remplacer la version distribuée.

1. Sur un appareil de confiance muni de Bash, GitHub CLI et du JDK, se connecter à GitHub avec `gh auth login`. À la première configuration, lancer `bash scripts/setup-signing.sh`. Ce script crée une clé PKCS12 privée et place `ANDROID_KEYSTORE_BASE64` et `ANDROID_KEYSTORE_PASSWORD` dans les secrets du dépôt pour GitHub Actions. Il préserve les secrets déjà configurés.
2. Sauvegarder **les deux fichiers** du dossier `~/.local/share/Stationnement-Blainville/signature` dans un coffre chiffré hors du téléphone. Ne jamais les envoyer dans Git. Si la clé est perdue, restaurer la sauvegarde d’origine.
3. Augmenter `versionName` et `versionCode` dans `app/build.gradle.kts` pour chaque publication sur `main`. Le workflow peut aussi être relancé depuis Actions sur `main`. Ne pas réexécuter les anciens workflows qui créaient des clés temporaires.

La publication exige des tests réussis et une signature valide. La première migration est limitée au certificat connu de la 2.1. Les versions suivantes doivent utiliser le même certificat que l’APK précédent et un code supérieur. Une version déjà publiée est conservée.

---

## Source des données officielles

- Statut quotidien : `https://blainville.ca/services/environnement-et-voirie/stationnement-nuit`
- Règlementation et rues exclues : `https://blainville.ca/services/environnement-et-voirie/stationnement`
- Code source et signalement de bogues : [`https://github.com/imBigo/Stationnement-Blainville`](https://github.com/imBigo/Stationnement-Blainville)
