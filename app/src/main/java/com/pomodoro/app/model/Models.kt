package com.pomodoro.app.model

import java.util.UUID

/**
 * Une session planifiée dans l'emploi du temps.
 *
 * @param days jours de la semaine où la session se répète (1 = lundi … 7 = dimanche, cf. java.time.DayOfWeek).
 * @param startMinutes heure de début en minutes depuis minuit (ex. 9h30 = 570).
 * @param cycles nombre de pomodoros (25 min de travail + 5 min de pause).
 * @param tasks ce qu'il faut faire à chaque pomodoro (index 0 = premier pomodoro).
 */
data class PlannedSession(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val days: Set<Int> = setOf(1, 2, 3, 4, 5),
    val startMinutes: Int = 9 * 60,
    val cycles: Int = 4,
    val tasks: List<String> = emptyList(),
    val enabled: Boolean = true,
) {
    fun taskFor(cycleIndex: Int): String = tasks.getOrNull(cycleIndex)?.takeIf { it.isNotBlank() } ?: ""
}

data class Settings(
    val workMinutes: Int = 25,
    val breakMinutes: Int = 5,
    /** Pendant la phase de travail, empêche d'arrêter la session depuis l'appli. */
    val strictMode: Boolean = false,
)

/**
 * Une session en cours. Tout l'état est dérivé de l'heure de début : l'appli peut être tuée,
 * le téléphone redémarré, la phase courante reste calculable à partir de ces seules valeurs.
 */
data class ActiveRun(
    val startAt: Long,
    val cycles: Int,
    val workMs: Long,
    val breakMs: Long,
    val title: String,
    val tasks: List<String>,
    val plannedId: String? = null,
) {
    val cycleMs: Long get() = workMs + breakMs
    /** La dernière pause est incluse : la session se termine après la 5e minute du dernier cycle. */
    val endAt: Long get() = startAt + cycles * cycleMs

    fun taskFor(cycleIndex: Int): String = tasks.getOrNull(cycleIndex)?.takeIf { it.isNotBlank() } ?: ""
}

enum class Phase { IDLE, WORK, BREAK }
