package com.example.pro.logic

import com.google.firebase.database.Exclude

// מחלקה זו מייצגת את הנתונים המשותפים שנשלחים ל-Firebase
data class SessionState(
    // המזהה של המכשיר שצריך להדליק את האור.
    // אם Null, כל המכשירים מחכים במצב Delay.
    val targetDeviceId: String? = null,

    // true = ירוק (FlashOn). false = אדום (Decoy).
    val isFlashOn: Boolean = false,

    // מזהה המכשיר שלחץ על המסך (לצורך מדידת זמן תגובה או פסילה)
    val tapDeviceId: String? = null,

    // זמן התחלת ה-Flash/Decoy במילישניות (System.currentTimeMillis())
    val flashStartTime: Long = 0L,

    // מספר החזרה הנוכחי
    val currentRep: Int = 0
)