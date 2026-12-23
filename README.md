# Stationnement Blainville

Application Android native, légère et autonome (sans compte, sans serveur tiers, sans publicité) permettant aux résidents de **Blainville (Québec)** de consulter en un coup d'œil les autorisations et interdictions de **stationnement hivernal de nuit** (du **15 novembre au 21 mars**, de **minuit à 7 h**).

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

## Installation sur Android (sans ordinateur)

1. Ouvrez la page des [**dernières versions (Releases)**](https://github.com/imBigo/Stationnement-Blainville/releases/latest) sur votre téléphone Android.
2. Sous **Assets**, touchez **`Stationnement-Blainville.apk`** pour le télécharger.
3. Ouvrez le fichier téléchargé depuis votre navigateur ou l'application **Fichiers**.
4. Si Android le demande, autorisez **Installer des applis inconnues** pour votre navigateur ou gestionnaire de fichiers, puis confirmez l'installation.

### Passer à la signature permanente

Les anciennes versions GitHub jusqu’à la 2.1 ont été signées avec des clés temporaires distinctes. Android peut afficher **Application non installée**. Si vous utilisez une de ces anciennes versions, notez vos réglages et assurez-vous de pouvoir récupérer vos clés Bark sur les iPhone concernés avant de désinstaller l’ancienne version. La désinstallation efface les données locales, y compris les destinataires. Installez ensuite le dernier APK et reconfigurez vos alertes une seule fois.

### Mettre à jour l'application

- L'application vérifie automatiquement la présence d'une nouvelle version sur GitHub (désactivable dans **Paramètres → À propos**).
- Depuis la version **2.1.1**, ouvrez une dernière fois l’APK de la version 2.2 ou d’une version ultérieure. Choisissez **Mettre à jour** sans désinstaller l’application.
- Dès la **2.2**, touchez la notification ou ouvrez **Paramètres → À propos → Vérifier les mises à jour**. Choisissez **Mettre à jour** pour lancer le téléchargement. Les vérifications automatiques ne téléchargent jamais l’APK.
- Sur Android 8 ou plus récent, si Android le demande, autorisez l’installation depuis **Stationnement Blainville** et revenez dans l’application. Confirmez la mise à jour dans la fenêtre Android.
- Le téléchargement est écrit directement dans la session d’installation Android. Il faut de l’espace temporaire, mais aucune copie supplémentaire n’est créée dans **Téléchargements**. La taille et l’empreinte SHA-256 de l’APK sont comparées aux données de GitHub avant de demander l’installation.
- Si l’installation intégrée est indisponible, ouvrez **Voir les nouveautés → Voir sur GitHub** pour effectuer une installation manuelle.
- Vos préférences, votre historique et votre configuration locale sont conservés lors d'une mise à jour tant que l'APK provient de la même signature officielle.

---

## Configuration recommandée après l'installation

1. **Notifications Android :** Acceptez la permission de notifications Android pour recevoir l'alerte quotidienne dès 17 h 05.
2. **Batterie (Pixel / Android) :** Dans **Paramètres → Paramètres Android → Batterie**, choisissez **Non restreinte** pour garantir la ponctualité des vérifications en arrière-plan.
3. **Widget d'écran d'accueil :** Maintenez votre doigt sur l'écran d'accueil → **Widgets → Stationnement Blainville** (**2×2** ou **4×2**).
4. **Notifications iPhone avec Bark (facultatif) :** Ouvrez **Paramètres → Notifications à distance → Configurer un iPhone**, installez l'application gratuite **Bark** sur l'iPhone, puis collez la clé ou l'URL `https://api.day.app/...` dans l'application.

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
