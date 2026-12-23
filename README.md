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

### Mettre à jour l'application

- L'application vérifie automatiquement la présence d'une nouvelle version sur GitHub (désactivable dans **Paramètres → À propos**).
- Vous pouvez aussi ouvrir **Paramètres → À propos → Vérifier les mises à jour** pour consulter les nouveautés et télécharger `Stationnement-Blainville.apk` en un geste.
- Vos préférences, votre historique et votre configuration locale sont conservés lors d'une mise à jour tant que l'APK provient de la même signature officielle.
- Les APK publiés avant la correction de signature peuvent ne pas être compatibles avec les prochaines versions. Si Android indique **« Application non installée »**, il faudra désinstaller l'ancienne version avant d'installer la nouvelle; cette désinstallation efface les données locales.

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

# 2. Placer votre clé de signature persistante dans debug.keystore
#    (magasin/mot de passe: android, alias: androiddebugkey, mot de passe: android)

# 3. Exécuter les tests unitaires et Robolectric
./gradlew :app:testDebugUnitTest

# 4. Générer l'APK installable
./gradlew :app:assembleDebug
```

L'APK généré se trouve à :
`app/build/outputs/apk/debug/app-debug.apk`

Pour que les APK des **releases GitHub** puissent se mettre à jour entre eux, configurez le secret du dépôt `DEBUG_KEYSTORE_BASE64` avec la version encodée en Base64 de la clé persistante `debug.keystore`. Dans GitHub : **Settings → Secrets and variables → Actions → New repository secret**. Conservez une sauvegarde sûre de cette clé, ne la remplacez pas et ne la publiez jamais dans le dépôt. Les releases échouent volontairement si ce secret est absent ou invalide; seuls les builds CI ordinaires utilisent une clé temporaire.

Pour installer sur un appareil connecté en USB (débogage USB activé) :

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

---

## Source des données officielles

- Statut quotidien : `https://blainville.ca/services/environnement-et-voirie/stationnement-nuit`
- Règlementation et rues exclues : `https://blainville.ca/services/environnement-et-voirie/stationnement`
- Code source et signalement de bogues : [`https://github.com/imBigo/Stationnement-Blainville`](https://github.com/imBigo/Stationnement-Blainville)
