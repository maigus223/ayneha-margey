# Margey - historique des versions

Numérotation : majeur.mineur.correctif. Le correctif monte à chaque livraison de corrections,
le mineur à chaque nouvelle fonction, le majeur pour un changement qui casse la compatibilité
entre téléphones. versionCode = majeur*10000 + mineur*100 + correctif.

## 1.3.0 - 24 décembre 2026
- Relais (features/Relais.kt) : messages privés, messages de groupe et alertes sont gardés par tous les
  téléphones et redonnés à ceux qui ne les ont pas, même par un téléphone hors du groupe (qui ne peut
  pas les lire). Photos et vocaux voyagent en morceaux de 8 Ko ; seuls les morceaux perdus sont
  redemandés, en quelques secondes. Ordre d'envoi : alertes, messages écrits, vocaux d'alerte, le reste.
- Le relais, les alertes et les groupes fonctionnent écran éteint et application verrouillée
  (features/Veille.kt), et plus seulement quand Margey est à l'écran.
- Groupes : messages, photos, vocaux, effacements et liste des membres passent par le relais (7 jours) ;
  notification à chaque message de groupe.
- Alertes : une alerte prise en charge, ou fermée avec la croix, ne sonne et ne revient plus ; la prise
  en charge voyage avec l'alerte ; elle est connue même si elle arrive avant l'alerte elle-même.
- Alerte vocale directe : maintenir le gros micro, parler, relâcher ; envoi automatique après
  5 secondes, avec annulation possible. Le message écrit est facultatif.
- Discussions : alertes ouvertes d'abord ; la zone des alertes défile et ne cache plus la liste.
- Photos : réduites à 90 Ko au plus avant l'envoi (60 Ko dans les salons), orientation respectée.
  Vocaux de 60 secondes sous la limite d'un envoi Bluetooth.
- Bluetooth : écran éteint, recherche 5 secondes toutes les 15 secondes (au lieu d'1 seconde par minute).
- « Réseau » (E04) : retour à « fawra ».
- Apprendre AYNEHA : petites fautes corrigées dans les sens en français et en anglais (aucun mot songhay modifié).
- Compatible avec les versions précédentes, mais tous les téléphones doivent passer à la 1.3.0 : une
  ancienne version peut encore renvoyer une alerte finie et ne transporte pas les messages de groupe.

## 1.2.1 - 24 décembre 2026
- Police Ayneha Pro 4.0 (plan 16 uniquement, U+10FF7C-U+10FFDD).
- Mentions en songhay mises à jour d'après le lexique 04 : B01, C17, C21, C25, E10, E15, N22, S17 ;
  sens français et anglais de C22 (« Au revoir »).
- Apprendre AYNEHA : 1 275 mots du lexique 04 rangés en 29 thèmes (AYNEHA, songhay en lettres latines,
  sens en français ou en anglais), chaque mot épelé lettre par lettre au toucher ; mots d'exemple pour
  chaque lettre ; les quatre formes d'une lettre expliquées ; mot du jour tiré du lexique ; deux
  nouveaux quiz, « Lire » et « Trouver », à côté du quiz des lettres.
- Le lexique est dans app/src/main/assets/lexique.tsv, construit par tools/lexique/gen_lexique.js.
- Messagerie, Bluetooth, groupes et salons : aucun changement.

## 1.2.0 - 2 novembre 2026
- Mise à jour : tirer la liste des discussions vers le bas cherche une nouvelle version sur
  ayneha.org (comme les autres applications AYNEHA) ; téléchargement avec empreinte SHA-256
  vérifiée, installation toujours confirmée par l'utilisateur.
- Autorisations : Internet (seulement pour cette vérification, et pour la liaison Wi-Fi directe
  entre téléphones) et installation d'applications. Les messages ne passent jamais par Internet :
  tout appel HTTP du code d'origine (Nostr, Tor, aperçus de liens...) reste bloqué.
- Confidentialité (application et PRIVACY_POLICY.md) et README mis à jour.

## 1.1.1 - 2 novembre 2026
- Logo de Margey : icône de l'application (adaptative, monochrome), notifications, écran de langue, À propos.
- Salons : code unique de 4 chiffres par salon, fiche signée par le créateur, durée de conservation
  propre à chaque salon (3 à 90 jours), liste des salons à portée, entrée avec le nom et le code.
- Réseau maillé : 20 sauts maximum (au lieu de 7).
- Vocal comme WhatsApp : une seule touche micro / envoi, maintenir pour parler, glisser vers le
  haut pour les mains libres, durée en direct avec barre qui s'arrête à la durée maximale.
- Photo reçue : ouverture en plein écran (pincer pour agrandir).
- Aperçus et notifications : « Photo » ou « Message vocal » au lieu du chemin du fichier.
- Traductions songhay : N01-N09, N22-N24, S15-S18.
- Version affichée dans Confidentialité / À propos.

## 1.0.0
- Première version de travail (onboarding AYNEHA, claviers AYNEHA et latin, groupes, salons,
  Tata-Set, alertes, facteurs, apprentissage).
