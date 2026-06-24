package com.example.studenttaskmanager

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate

class StudentTaskManagerApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        
        Thread.setDefaultUncaughtExceptionHandler { _, throwable ->
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "Crash: ${throwable.message}", Toast.LENGTH_LONG).show()
            }
            // Give time for Toast to show
            Thread.sleep(3000)
            android.os.Process.killProcess(android.os.Process.myPid())
            System.exit(1)
        }

        val sharedPref = getSharedPreferences("user_prefs", MODE_PRIVATE)
        val themeMode = sharedPref.getInt("theme_mode", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        AppCompatDelegate.setDefaultNightMode(themeMode)
    }
}
