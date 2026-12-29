# Blainville Loisirs

Version Android d’essai indépendante de [Stationnement Blainville](https://github.com/imBigo/Stationnement-Blainville/tree/main). L’icône est un flocon et l’identifiant se termine par `.loisirs`. Tu peux conserver ton application habituelle et ses réglages.

## Essayer

Dans [Actions](https://github.com/imBigo/Stationnement-Blainville/actions?query=branch%3Apreview%2Floisirs), ouvre la dernière exécution réussie sur `preview/loisirs`, télécharge l’archive **Blainville-Loisirs** et extrais l’APK. La compilation utilise une signature de test propre à la machine de compilation. Une nouvelle version d’essai pourra donc nécessiter de désinstaller uniquement **Blainville Loisirs**. Cette opération efface les favoris de l’essai.

## Consulter les installations

- **Patinoires** regroupe les glaces avec et sans bandes et les anneaux par parc. **Baseball** affiche chaque terrain séparément.
- Touche une étoile pour placer un parc en tête. La loupe recherche un parc, une adresse ou un type de surface. Les filtres d’ouverture et de favoris se combinent.
- Touche une ligne pour consulter les horaires publiés, la carte et la fiche de la Ville. La flèche d’actualisation relance la vérification.
- La date **Ville** est celle du dernier bulletin municipal. **Consulté** indique quand le téléphone a récupéré ce bulletin. Un état ouvert indique la disponibilité déclarée par la Ville. Les horaires et la signalisation sur place restent à vérifier.
- Les données viennent des pages officielles des [patinoires](https://blainville.ca/activites/installations-recreatives/etat-des-patinoires) et du [baseball](https://blainville.ca/activites/installations-recreatives/etat-des-terrains-de-baseball). Chaque page est consultée à l’ouverture de son onglet, au retour après deux minutes ou sur demande. Le dernier résultat valide reste accessible tant que le cache Android est disponible. Les horaires ne servent jamais à déduire l’état. Une fiche ambiguë affiche « À vérifier ».
- Loisirs ne planifie aucune tâche et n’envoie aucune notification. Le stationnement reste accessible sous Accueil et Historique. Ses alertes sont désactivées par défaut ici. La version d’essai ne reçoit aucune mise à jour du canal principal.

## Développement

La branche part de la v2.2.4. La compilation ne publie aucune version et ne lit aucun secret de production. Le second artefact **Depot-Blainville-Loisirs** contient un dépôt Git autonome. Après extraction, lancer `git clone -b preview/loisirs Blainville-Loisirs.bundle Blainville-Loisirs`. Utiliser JDK 21 et le SDK Android 37 puis `./gradlew :app:testDebugUnitTest :app:assembleRelease`.

Les tests de lecture et d’interface fonctionnent hors ligne avec des exemples fictifs. Dans Actions, le test supplémentaire lit les deux pages téléchargées dans le répertoire désigné par `BL_VILLE`. Le journal précise le nombre de fiches et les états reconnus pour chaque source disponible.

Projet citoyen sans affiliation à la Ville de Blainville.
