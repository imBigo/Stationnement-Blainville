# Repères Blainville

Repères Blainville vous indique où stationner la nuit et vous aide à trouver un parc, une activité ou un service à Blainville. Cette application Android gratuite fonctionne sans compte et sans publicité.

**Vous avez déjà Stationnement Blainville ?** Depuis la version 3.0.0, l’application s’appelle Repères Blainville et son icône est une boussole. Installez la [mise à jour](https://github.com/imBigo/Stationnement-Blainville/releases/latest) sans désinstaller l’application pour conserver vos réglages, votre historique et vos favoris. Le fichier garde le nom `Stationnement-Blainville.apk` pour les mises à jour intégrées.

> **Avis important :** Cette application est un projet indépendant et **non officiel**, sans affiliation avec la Ville de Blainville. Les renseignements publiés sur le [site officiel de la Ville de Blainville](https://blainville.ca/services/environnement-et-voirie/stationnement-nuit) ainsi que la signalisation sur rue ont toujours préséance.

---

## Stationnement

L’application s’ouvre sur la nuit concernée. À Blainville, les règles hivernales de stationnement de nuit s’appliquent du **15 novembre au 21 mars**, de **minuit à 7 h**. Quand le stationnement est permis, les alertes Android et iPhone affichent le côté **PAIR** ou **IMPAIR** dans le titre. La ligne suivante indique si certaines rues sont exclues.

Touchez **Historique** pour ouvrir le calendrier ou la liste. L’aperçu des sept dernières nuits apparaît dès qu’une nuit est confirmée. Un tiret indique une nuit sans donnée confirmée.


- **Statut instantané** extrait directement du *Calendrier récapitulatif* officiel de la Ville de Blainville (autorisé côté pair/impair, autorisé partiellement avec lien vers les rues exclues, interdit, en attente de publication ou hors saison).
- **Notifications Android quotidiennes** dès **17 h 05** (heure de Blainville / `America/Toronto`), avec reprises automatiques jusqu'à 19 h, rappel local si le statut reste non confirmé, et préférences d'alertes configurables.
- **Notifications iPhone optionnelles via Bark (locales à votre appareil)** : désactivées par défaut sur chaque installation, sans destinataire prédéfini et sans synchronisation infonuagique. Les clés Bark sont chiffrées localement via Android Keystore, exclues des sauvegardes système et protégées contre les doublons persistants (Room + WorkManager).
- **Calendrier et historique mensuel** : vue calendrier et vue liste des statuts confirmés, sélection intelligente de la nuit applicable et statistiques mensuelles en français canadien.
- **Mises à jour depuis GitHub** : vérification automatique (au plus une fois par 24 h) ou manuelle à partir du dépôt officiel [`imBigo/Stationnement-Blainville`](https://github.com/imBigo/Stationnement-Blainville/releases/latest), avec affichage des nouveautés avant le téléchargement de `Stationnement-Blainville.apk`.
- **Widget d'écran d'accueil Material 3 (Jetpack Glance)** en formats **2×2** et **4×2**, avec thèmes clair/sombre et actualisation rapide.
- **Thèmes** Système, Clair et Sombre OLED.
- **Outils de diagnostic** intégrés (inspecteur de date sans notification, journal local, test de notification).

---

## Explorer

Passez de **Lieux** à **Patinoires** ou **Baseball** sans perdre la vue choisie, liste ou carte. Chaque section conserve sa recherche et ses filtres.

### Actualisation des données

À la première ouverture de la journée, Repères Blainville vérifie les lieux, les districts, les pistes cyclables et les bulletins sportifs. Cette vérification automatique a lieu au maximum une fois par jour, selon la date à Blainville. Si elle échoue, la dernière copie valide reste disponible. Les alertes de stationnement fonctionnent indépendamment de cette vérification.

Dans **Réglages → Explorer**, consultez séparément les dates de vérification des lieux et des tracés. Touchez **Actualiser maintenant** pour vérifier les deux à tout moment. Si la connexion a échoué, touchez **Réessayer**. Dans **Lieux**, la flèche et le geste de rafraîchissement actualisent le catalogue et vérifient les tracés si les liens de la Ville ont changé.

Les onglets **Patinoires** et **Baseball** consultent aussi leur bulletin à l’ouverture. Les nouvelles installations publiées au format reconnu apparaissent dans la liste. Leur affichage sur la carte nécessite un lien vers un parc dont les coordonnées sont disponibles.

### Lieux

- Parcourez les catégories ou cherchez une activité, même sans accents. Sélectionnez plusieurs critères pour trouver, par exemple, un parc avec des jeux d’eau et un stationnement. Le bouton de confirmation indique le nombre de résultats.
- Touchez une étiquette sous **Sur place** dans une fiche pour ajouter ou retirer ce filtre. L’étoile place le lieu dans **Mes favoris**.
- L’extrait hors ligne de la [carte interactive de la Ville](https://blainville.ca/carte-interactive) du 31 décembre 2026 regroupe 119 points en 103 fiches. La liste reste disponible sans connexion. Les coordonnées et horaires publiés sont chargés à la demande. La présence d’un équipement ne garantit pas son ouverture.

### Patinoires et baseball

- Passez de la liste à la carte pour consulter l’état des [patinoires](https://blainville.ca/activites/installations-recreatives/etat-des-patinoires) et des [terrains de baseball](https://blainville.ca/activites/installations-recreatives/etat-des-terrains-de-baseball). Touchez un parc pour comparer ses surfaces. La fiche met en évidence le jour en cours et les horaires spéciaux publiés par la Ville.
- L’étoile ajoute un parc à vos favoris. Vous pouvez combiner **Ouvert** et **Favoris**, puis chercher un parc, une rue ou une activité. La **Légende** explique les symboles et les groupes. Les marqueurs sont grisés si aucun parc ne correspond aux filtres.
- **Fermé** reprend une fermeture municipale. **Hors horaire** indique qu’une installation annoncée ouverte se trouve en dehors des heures publiées. **À vérifier** indique un état incertain. Confirmez les conditions dans la fiche officielle avant de vous déplacer.
- La date **Ville** vient du bulletin municipal. **Consulté** indique la dernière récupération sur ce téléphone. Tirez la liste vers le bas pour l’actualiser. Si le réseau est indisponible, la dernière copie valide peut rester en mémoire. Explorer ne déclenche aucune alerte.

### Couches de la carte

Dans **Explorer → Carte → Couches**, choisissez les éléments à afficher. Vos choix s’appliquent aux trois sections d’Explorer.

- **Districts** — Cochez un ou plusieurs districts, puis touchez **Voir la carte** pour les cadrer ensemble. Sur la carte, touchez un district pour l’ajouter à la sélection. Pour le retirer, décochez-le dans **Couches**. **Tous les districts** réaffiche les 12 zones.
- **Pistes cyclables** — Combinez les six catégories ou choisissez **Tout cocher**. Touchez un tracé pour connaître son type. Les pointillés rouges indiquent les tronçons classés « Non conviviale » par la Ville.
- **Repères** — Masquez ou réaffichez les lieux et les installations sans changer la sélection des districts ou des pistes.

La copie intégrée contient les 12 districts et 178 tronçons cyclables de la [carte interactive de Blainville](https://blainville.ca/carte-interactive). L’application utilise les identifiants de version des fichiers KML pour éviter de télécharger à nouveau les coordonnées inchangées. Les tracés ne renseignent pas sur les fermetures, les travaux ou le déneigement. Pour renouveler la copie intégrée avant une compilation, lancez `python3 scripts/map_layers.py` à la racine du dépôt et vérifiez les changements.

### Carte et confidentialité

Touchez deux fois pour agrandir la carte ou une fois avec deux doigts pour réduire le zoom. Pour zoomer à une main, gardez le doigt posé au deuxième toucher et glissez vers le bas pour agrandir ou vers le haut pour réduire. Les repères proches se regroupent quand vous dézoomez.

**Ma position** est facultative. L’application demande une position approximative ou précise uniquement après un appui sur ce bouton. Le point disparaît après deux minutes ou en quittant la carte. L’application ne conserve aucun historique de position et ne suit pas vos déplacements en arrière-plan.

La carte charge les images de la zone visible auprès de [© contributeurs OpenStreetMap](https://www.openstreetmap.org/copyright). Ces requêtes indiquent la zone consultée au fournisseur. Les favoris sont propres à l’application installée. Les essais **Blainville Loisirs** et **Lieux** sont des applications distinctes. Leurs données ne sont pas transférées.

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
- Sur Android 8 ou plus récent, si Android le demande, autorisez l’installation depuis **Repères Blainville** (ou **Stationnement Blainville** avant la mise à jour) et revenez dans l’application. Confirmez la mise à jour dans la fenêtre Android.
- Le téléchargement est écrit directement dans la session d’installation Android. Il faut de l’espace temporaire, mais aucune copie supplémentaire n’est créée dans **Téléchargements**. La taille et l’empreinte SHA-256 de l’APK sont comparées aux données de GitHub avant de demander l’installation.
- Si l’installation intégrée est indisponible, ouvrez **Voir les nouveautés → Voir sur GitHub** pour effectuer une installation manuelle.
- Vos préférences, votre historique et votre configuration locale sont conservés lors d'une mise à jour tant que l'APK provient de la même signature officielle.

---

## Configuration recommandée après l'installation

1. **Notifications Android :** Acceptez la permission de notifications Android pour recevoir l'alerte quotidienne dès 17 h 05.
2. **Batterie (Pixel / Android) :** Dans **Réglages → Paramètres Android → Batterie**, choisissez **Non restreinte** pour limiter les retards de vérification en arrière-plan.
3. **Widget d'écran d'accueil :** Maintenez votre doigt sur l'écran d'accueil → **Widgets → Repères Blainville → Stationnement de nuit** (**2×2** ou **4×2**).
4. **Notifications iPhone avec Bark (facultatif) :** Ouvrez **Réglages → Notifications iPhone → Configurer un iPhone**, installez l'application gratuite **Bark** sur l'iPhone, puis collez la clé ou l'URL `https://api.day.app/...` dans l'application.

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

## Sources des données

- Lieux et services municipaux sur la [carte interactive](https://blainville.ca/carte-interactive)

- Statut quotidien : `https://blainville.ca/services/environnement-et-voirie/stationnement-nuit`
- Règlementation et rues exclues : `https://blainville.ca/services/environnement-et-voirie/stationnement`
- Code source et signalement de bogues : [`https://github.com/imBigo/Stationnement-Blainville`](https://github.com/imBigo/Stationnement-Blainville)
