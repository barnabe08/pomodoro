# 🍅 Pomodoro

## 📱 iPhone : appli web

Hébergée sur **Vercel** (projet importé depuis ce dépôt, *Root Directory* = `web`). Ouvre l’adresse Vercel dans Safari → bouton Partager → **Sur l'écran d'accueil**.

- Minuteur 25/5, emploi du temps avec une tâche par pomodoro. Les sessions démarrent toutes seules à l'heure prévue.
- Blocage des applis grâce à l'appli **Raccourcis** d'iOS : une automatisation « quand j'ouvre Instagram » vérifie
  si on est dans un créneau de travail et affiche l'écran de blocage. Les étapes sont dans l'onglet **Blocage** de l'appli.
- Rappels sonores, même appli fermée : export de l'emploi du temps vers le Calendrier (.ics).
- Code : `web/` (HTML/CSS/JS sans dépendance), logique dans `web/core.js`, tests : `node web-tests/core.test.js`.

## 🤖 Android : appli native

Appli Android basée sur la technique Pomodoro : **25 min de travail, applis bloquées · 5 min de pause, tout est débloqué**.
Un emploi du temps lance les sessions automatiquement et affiche ce que tu as prévu de faire à chaque pomodoro.

## Fonctionnalités

- **Minuteur** : cadran avec compte à rebours, pomodoro en cours (ex. 2/4), tâche actuelle et suivante. Démarrage manuel possible.
- **Blocage des applis** : tu choisis les applis (Instagram, TikTok, YouTube…). Pendant le travail, les ouvrir affiche un écran
  rouge « bloquée » avec le temps restant avant la pause et ta tâche du moment. Pendant la pause, tout redevient accessible.
- **Emploi du temps** : sessions récurrentes (jours, heure de début, nombre de pomodoros) et une tâche par pomodoro,
  avec les créneaux horaires calculés (🍅1 09:00–09:25, 🍅2 09:30–09:55…). Elles démarrent toutes seules à l'heure prévue.
- **Notifications** : compte à rebours dans la barre de notifs, alerte à chaque début de travail / de pause.
- **Robuste** : l'état est calculé à partir de l'heure de début. Appli tuée ou téléphone redémarré : la session reprend où elle en était,
  et une session planifiée ratée est rattrapée.
- **Réglages** : durées modifiables (25/5 par défaut), **mode strict** (impossible d'arrêter la session ou de retirer une appli bloquée pendant le travail).

## Installation

1. Télécharge `app-release.apk` dans les *Releases* du dépôt (ou dans l'artefact du dernier build GitHub Actions).
2. Ouvre-le sur le téléphone et autorise l'installation depuis cette source.
3. Dans l'appli, onglet **Réglages**, active les 3 autorisations :
   - **Accessibilité → Pomodoro** (c'est ce qui permet le blocage).
     Sur Android 13+, si l'option est grisée : *Paramètres → Applis → Pomodoro → ⋮ → Autoriser les paramètres restreints*.
   - **Notifications**.
   - **Alarmes exactes** (démarrage pile à l'heure).
4. Onglet **Applis** : coche les applis à bloquer. Onglet **Planning** : remplis ton emploi du temps.

## Comment ça marche (technique)

| Élément | Fichier |
|---|---|
| Calcul de la phase (travail/pause) à partir de l'heure | `engine/Timeline.kt` |
| Prochaine session / rattrapage de l'emploi du temps | `engine/Planner.kt` |
| Alarmes (`setAlarmClock`), notifications, démarrage/arrêt | `engine/Pomodoro.kt`, `engine/AlarmReceiver.kt` |
| Détection de l'appli au premier plan + blocage | `block/BlockerService.kt` (service d'accessibilité), `block/BlockActivity.kt` |
| Stockage local (SharedPreferences + JSON) | `data/Store.kt` |
| Interface (Jetpack Compose, Material 3) | `ui/` |

Aucune donnée ne quitte le téléphone : pas de compte, pas d'Internet.

Build local : `./gradlew assembleRelease` (JDK 17 + Android SDK 35). Tests : `./gradlew testDebugUnitTest`.

## Et l'iPhone ?

iOS ne permet de bloquer des applis que via l'API Screen Time d'Apple (FamilyControls), qui demande une appli Swift compilée sur Mac
avec Xcode et une autorisation spéciale d'Apple. C'est une appli séparée, envisageable dans un second temps.
