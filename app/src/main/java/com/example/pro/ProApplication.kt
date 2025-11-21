package com.example.pro

import android.app.Application
import com.google.firebase.FirebaseApp

class ProApplication : Application() {
    override fun onCreate() {
        super.onCreate()

        // יצירת מופע ברירת מחדל של Firebase App.
        // זה מבטיח ש-Firebase יהיה מאותחל לפני שכל ViewModel מנסה לגשת אליו.
        if (FirebaseApp.getApps(this).isEmpty()) {
            FirebaseApp.initializeApp(this)
        }
    }
}