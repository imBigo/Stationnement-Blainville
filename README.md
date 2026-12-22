# Stationnement Blainville

Application Android native et 100 % autonome (sans compte, sans serveur tiers, sans publicité) permettant aux résidents de **Blainville (Québec)** de suivre automatiquement les autorisations et interdictions de **stationnement hivernal de nuit** (du **15 novembre au 21 mars**, entre **minuit et 7 h**).

> **Avis important :** Cette application est un projet citoyen indépendant et **non officiel**, sans affiliation avec la Ville de Blainville. Les renseignements publiés sur le [site officiel de la Ville de Blainville](https://blainville.ca/services/environnement-et-voirie/stationnement-nuit) ainsi que la signalisation sur rue ont toujours préséance.

---

## Fonctionnalités principales

- **Statut en temps réel** extrait directement du *Calendrier récapitulatif* officiel de la Ville de Blainville (autorisé côté pair/impair, autorisé partiellement avec avertissement de rues exclues, interdit, en attente ou hors saison).
- **Notifications quotidiennes automatiques** dès **17 h 05** (heure de Blainville / `America/Toronto`), avec reprises automatiques jusqu'à 19 h et rappel local hors ligne si le statut reste non confirmé.
- **Widget d'écran d'accueil Material 3 (Jetpack Glance)** en formats réactifs **2×2** et **4×2**, avec thèmes clair/sombre et bouton d'actualisation rapide.
- **Historique mensuel** (vue calendrier et vue liste) stocké localement avec statistiques par mois.
- **Thèmes** Système, Clair et Sombre OLED.
- **Outils de diagnostic** intégrés (inspecteur de date sans notification, journal local, test de notification).

---

## Installation facile sur Android (sans ordinateur)

1. Ouvrez la section **Releases** de ce dépôt GitHub sur votre téléphone Android (version **`v1.0`**).
2. Sous **Assets**, touchez **`Stationnement-Blainville.apk`** pour le télécharger directement.
3. Ouvrez le fichier téléchargé dans l'application **Fichiers** de votre téléphone.
4. Si Android vous le demande, autorisez **Installer des applis inconnues** pour votre navigateur ou gestionnaire de fichiers, puis confirmez l'installation.

*(L'APK est généré et publié automatiquement dans **Releases** à chaque mise à jour grâce au workflow GitHub Actions.)*

---

## Configuration recommandée après l'installation

1. **Notifications :** À la première ouverture, acceptez la permission de notifications Android pour recevoir l'alerte quotidienne dès 17 h 05.
2. **Batterie (Google Pixel / Android) :** Dans l'application, ouvrez **Paramètres → Batterie** et sélectionnez **Non restreinte** pour assurer la ponctualité des vérifications en arrière-plan.
3. **Widget d'écran d'accueil :**
   - Maintenez votre doigt sur un espace vide de l'écran d'accueil.
   - Choisissez **Widgets → Stationnement Blainville**.
   - Placez le widget et redimensionnez-le au format compact (**2×2**) ou étendu (**4×2**).

---

## Compiler localement (Android Studio ou ligne de commande)

### Prérequis
- **JDK 21** (ou Android Studio récent)
- **Android SDK** (API 37)

### Étapes

```bash
# 1. Cloner le dépôt
git clone <URL_DE_VOTRE_DEPOT>
cd StationnementBlainville

# 2. Restaurer la clé de signature debug (requise par app/build.gradle.kts)
base64 -d debug.keystore.base64 > debug.keystore

# 3. Exécuter les tests unitaires
./gradlew :app:testDebugUnitTest

# 4. Générer l'APK installable
./gradlew :app:assembleDebug
```

L'APK généré se trouve à :
`app/build/outputs/apk/debug/app-debug.apk`

Pour installer directement sur un téléphone branché en USB (avec débogage USB activé) :

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

---

## Source des données officielles

- Statut quotidien : `https://blainville.ca/services/environnement-et-voirie/stationnement-nuit`
- Règlementation et rues exclues : `https://blainville.ca/services/environnement-et-voirie/stationnement`
