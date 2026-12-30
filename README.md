# Blainville Loisirs

Version Android d’essai indépendante de [Stationnement Blainville](https://github.com/imBigo/Stationnement-Blainville/tree/main). L’icône est un flocon et l’identifiant se termine par `.loisirs`. Tu peux conserver ton application habituelle et ses réglages.

## Essayer

Dans [Actions](https://github.com/imBigo/Stationnement-Blainville/actions?query=branch%3Apreview%2Floisirs), ouvre la dernière exécution réussie sur `preview/loisirs`, télécharge l’archive **Blainville-Loisirs** et extrais l’APK. La compilation utilise une signature de test propre à la machine de compilation. Une nouvelle version d’essai pourra donc nécessiter de désinstaller uniquement **Blainville Loisirs**. Cette opération efface les favoris de l’essai.

## Consulter les installations

- **Patinoires** regroupe les glaces avec et sans bandes et les anneaux par parc. **Baseball** affiche chaque terrain séparément.
- Touche une étoile pour placer un parc en tête. La loupe recherche un parc, une adresse ou un type de surface. Les filtres d’ouverture et de favoris se combinent.
- Touche le nom du parc, une surface ou un repère pour voir toutes les installations du parc et leurs états. Si les horaires diffèrent, choisis une surface dans la fiche. Le jour courant à Blainville est mis en évidence. Les horaires des Fêtes et de la relâche passent en premier aux dates publiées.
- Pour fermer la fiche, tire vers le bas depuis son en-tête ou, si tu es déjà en haut, depuis le contenu. La poignée change de couleur et une vibration indique quand relâcher. Remonte avant de lâcher pour annuler. L’étoile à gauche gère le favori et le X à droite ferme la fiche.
- **Ouvert** tient compte de l’état municipal et des heures publiées. **Hors horaire** apparaît seulement si la Ville indique une ouverture et que l’horaire la limite. **Fermé** reprend une fermeture municipale sans en déduire la cause. **À vérifier** signale une ambiguïté. En l’absence d’horaire, l’état municipal fait foi.
- Bascule entre **Liste** et **Carte** en haut de l’écran. Les deux vues partagent les filtres et la recherche. Si le résultat est vide, les repères restent visibles en gris. **Tout afficher** réinitialise les filtres.
- Touche un groupe de parcs pour le développer. Un symbole vert indique au moins une surface ouverte et un symbole rouge indique une fermeture. Une fraction affiche le nombre de parcs avec une ouverture sur le nombre de parcs du groupe. Une étoile indique un favori, y compris dans les groupes. Le bouton **Légende** à côté des filtres explique les symboles. Touche **© OpenStreetMap** sous la carte pour consulter les crédits et les licences.
- Les coordonnées des 13 parcs proviennent des [points d’intérêt de la Ville](https://blainville.ca/api/v1/pois) du 29 décembre 2026. Chaque repère désigne le parc. Les nouveaux parcs sans coordonnées restent accessibles dans la liste.
- Le contour bleu est indicatif. Adapté de Statistique Canada, [Fichier des limites des subdivisions de recensement](https://geo.statcan.gc.ca/geo_wa/rest/services/2025/lcsd000a25s_e/MapServer/0), 2025. Cela ne constitue pas une approbation de ce produit par Statistique Canada. Pour régénérer la limite simplifiée, exécuter `python3 scripts/blainville_boundary.py > app/src/main/res/raw/blainville.csv`.
- Fond de carte © [contributeurs OpenStreetMap](https://www.openstreetmap.org/copyright). Lorsque tu ouvres la carte, le téléphone demande à tile.openstreetmap.org les images visibles, mises en cache selon les directives du serveur.
- **Ma position** demande uniquement à l’appui une position approximative ou précise, selon le choix Android. Le point bleu et son rayon de précision disparaissent après deux minutes ou en quittant la carte. Aucun suivi en arrière-plan, aucun historique des positions. Le fournisseur de carte reçoit les requêtes des tuiles de la zone affichée. La carte fonctionne aussi sans autoriser la localisation.
- Tire vers le bas en haut de la liste ou touche la flèche d’actualisation. La date **Ville** est celle du dernier bulletin municipal. **Consulté** indique quand le téléphone a récupéré ce bulletin. En cas d’échec, l’application signale les données en mémoire.
- Les données viennent des pages officielles des [patinoires](https://blainville.ca/activites/installations-recreatives/etat-des-patinoires) et du [baseball](https://blainville.ca/activites/installations-recreatives/etat-des-terrains-de-baseball). Chaque page est consultée à l’ouverture de son onglet, au retour après deux minutes ou sur demande. Le dernier résultat valide reste accessible tant que le cache Android est disponible.
- Loisirs ne planifie aucune tâche et n’envoie aucune notification. Le stationnement reste accessible sous Accueil et Historique. Ses alertes sont désactivées par défaut ici. La version d’essai ne reçoit aucune mise à jour du canal principal.

## Développement

La branche part de la v2.2.4. La compilation ne publie aucune version et ne lit aucun secret de production. Le second artefact **Depot-Blainville-Loisirs** contient un dépôt Git autonome. Après extraction, lancer `git clone -b preview/loisirs Blainville-Loisirs.bundle Blainville-Loisirs`. Utiliser JDK 21 et le SDK Android 37 puis `./gradlew :app:testDebugUnitTest :app:assembleRelease`.

Les tests de lecture et d’interface fonctionnent hors ligne avec des exemples fictifs. Dans Actions, le test supplémentaire lit les deux pages téléchargées dans le répertoire désigné par `BL_VILLE`. Le journal précise le nombre de fiches et les états reconnus pour chaque source disponible.

Projet citoyen sans affiliation à la Ville de Blainville.
