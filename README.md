# Diag Auto

Appli Android de diagnostic OBD-II multi-véhicules : Kia XCeed 2024 (1.5 T-GDi), Toyota Yaris Cross hybride, ou tout véhicule OBD-II, via un adaptateur ELM327
(Bluetooth classique ou BLE : Vgate iCar Pro, OBDLink MX+/CX…).

## Fonctions (v0.3)
- **Choix du véhicule** (Kia XCeed, Toyota Yaris Cross, autre) : adapte le tableau de bord (turbo, hybride) et le simulateur.
- Mode **Simulation** : teste toute l'appli sans voiture ni adaptateur.
- Connexion Bluetooth classique (appairé) ou BLE (recherche automatique).
- **Tableau de bord** temps réel : régime, vitesse, pression turbo, charge, papillon, températures
  (liquide, huile, admission, extérieure), avance, débit d'air, conso estimée, corrections de richesse,
  carburant, tension. L'écran reste allumé.
- **Codes défaut** du calculateur moteur : mémorisés, en attente, permanents, état du voyant,
  descriptions en français, effacement avec confirmation.
- **Calculateurs** : scan des autres calculateurs (boîte, ABS/ESP, airbags, direction, combiné, carrosserie, système hybride…) en UDS (service 19) ou KWP2000 (service 18), avec codes, statut, type de défaut et effacement par calculateur.
- **Journal** des échanges avec l'adaptateur (copiable) pour le débogage.

## Compiler
- **Android Studio** : File > Open > dossier `KiaDiag`, laisser Gradle synchroniser, puis Run sur le Pixel.
- **GitHub** : pousser le dossier dans un dépôt ; l'action « Build APK » produit l'APK dans l'onglet Actions.

## Structure
- `obd/` : protocole ELM327, décodage, PIDs, codes défaut, simulateur (pur Kotlin, sans Android).
- `bt/` : transports Bluetooth classique (SPP) et BLE.
- `ui/` : ViewModel et écrans Jetpack Compose.
