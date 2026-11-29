# Diag Auto

Appli Android de diagnostic OBD-II multi-véhicules : Kia XCeed 2024 (1.5 T-GDi), Toyota Yaris Cross hybride,
ou tout véhicule OBD-II, via un adaptateur ELM327 (Bluetooth classique ou BLE : Vgate iCar Pro 2S, OBDLink…).

## Fonctions (v1.0)
- **Véhicule** : Kia XCeed, Toyota Yaris Cross ou autre ; adapte tableau de bord, calculateurs et simulateur.
- **Simulation** : toute l'appli sans voiture ni adaptateur.
- **Connexion** Bluetooth classique ou BLE, reconnexion automatique au dernier adaptateur, reprise après coupure.
- **Direct** : valeurs en temps réel avec courbes, alertes visuelles, enregistrement du trajet en CSV.
- **Alertes** (notification) : surchauffe, huile très chaude, batterie faible, nouveau code défaut.
- **Codes** moteur : mémorisés / en attente / permanents, voyant, freeze frame, tests antipollution
  (prêt pour le contrôle technique ?), effacement, rapport PDF, « déjà relevé le… ».
- **Calculateurs** : scan UDS / KWP2000 (boîte, ABS, airbags, direction, combiné, hybride…), codes avec statut et
  type de défaut, effacement, identification (références, versions) et **explorateur de données** (services 22 / 21)
  pour découvrir les valeurs constructeur.
- **Plus** : historique des diagnostics, trajets enregistrés (partage), journal des échanges.
- **Arrière-plan** : notification permanente, la lecture continue écran éteint ou dans une autre appli.
- **VIN** : le véhicule (Kia / Toyota) est reconnu automatiquement à la connexion.
- **Batterie** : mesure à chaque démarrage (clé ou Stop & Start) : tension au repos, creux au démarreur, charge ;
  historique et alerte si la batterie faiblit.
- **Trajets** : bilan (distance, conso estimée, score d'éco-conduite) et courbes dans l'appli.
- **Chrono** : 0–100 km/h et 80–120 km/h, avec record.
- **Android Auto** : valeurs principales et alertes sur l'écran de la voiture (appli hors Play Store : activer
  « Sources inconnues » dans les paramètres développeur d'Android Auto).

## Compiler
Chaque push sur `main` lance les tests (`app/src/test`) puis compile l'APK (GitHub Actions) et le publie dans les Releases.

## Structure
- `obd/` : protocole ELM327, OBD-II, UDS/KWP, PIDs, codes défaut, simulateur (pur Kotlin, testable sur JVM).
- `bt/` : transports Bluetooth classique (SPP) et BLE.
- `data/` : alertes, enregistrement CSV, historique, rapport PDF, pont Android Auto.
- `car/` : écran Android Auto (Car App Library).
- `ui/` : ViewModel et écrans Jetpack Compose.
