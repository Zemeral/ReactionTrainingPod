package com.example.pro.logic

// הגדרה של כל המצבים האפשריים של האימון, כולל נתוני מדידה
sealed class TrainingState {

    // *** חדש: מצב הגדרות (מחליף את Ready) ***
    data object Settings : TrainingState()

    data class Countdown(val timeRemaining: Int) : TrainingState()

    // מצב Delay: יחזיק את זמן התגובה האחרון שנמדד (או Null אם הייתה החמצה)
    data class Delay(val lastReactionTime: Long? = null) : TrainingState()

    data object Decoy : TrainingState() // מצב הטעיה (אור אדום)
    data object FlashOn : TrainingState()

    // מצב End: יחזיק את כל הסטטיסטיקה הסופית של האימון
    data class End(
        val averageTime: Long,
        val hitCount: Int,
        val missCount: Int
    ) : TrainingState()
}