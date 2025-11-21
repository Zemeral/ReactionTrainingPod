package com.example.pro.logic // וודא שה-package name נכון!

/**
 * מודל המייצג את החדר עצמו (הלובי), כולל המשתתפים.
 * זה המודל שנשמור תחת הנתיב /rooms/{roomId} ב-Firebase.
 */
data class Room(
    val roomId: String = "",
    val hostId: String = "",
    // שם המארח (אופציונלי, אבל מומלץ)
    val hostName: String = "",

    // רשימה של כל המשתתפים בחדר
    // המפתח (Key) הוא UID של המשתמש, והערך (Value) הוא שם המשתמש.
    val participants: Map<String, String> = emptyMap()
)