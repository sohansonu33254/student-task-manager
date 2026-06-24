package com.example.studenttaskmanager

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.view.animation.AnimationUtils
import android.widget.LinearLayout
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@SuppressLint("CustomSplashScreen")
class SplashActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_splash)

        val logoContainer = findViewById<LinearLayout>(R.id.logoContainer)
        val animation = AnimationUtils.loadAnimation(this, R.anim.splash_animation)
        logoContainer.startAnimation(animation)

        lifecycleScope.launch {
            delay(2000) // Wait for animation
            startActivity(Intent(this@SplashActivity, MainActivity::class.java))
            finish()
        }
    }
}