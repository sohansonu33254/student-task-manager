package com.example.studenttaskmanager

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.card.MaterialCardView
import com.google.android.material.progressindicator.LinearProgressIndicator
import kotlinx.coroutines.launch

class DashboardActivity : AppCompatActivity() {

    private lateinit var database: TaskDatabase
    private var currentUserId: Int = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_dashboard)

        val sharedPref = getSharedPreferences("user_prefs", MODE_PRIVATE)
        currentUserId = sharedPref.getInt("user_id", -1)

        if (currentUserId == -1) {
            finish()
            return
        }

        database = TaskDatabase.getDatabase(this)

        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar)
        toolbar.setNavigationOnClickListener { finish() }

        lifecycleScope.launch {
            val username = database.userDao().getUsernameById(currentUserId)
            toolbar.title = "$username's Dashboard"
        }

        loadStatistics()
    }

    private fun loadStatistics() {
        lifecycleScope.launch {
            val tasks = database.taskDao().getAllTasks(currentUserId)
            val totalTasks = tasks.size
            val completedTasks = tasks.count { it.isCompleted }
            val progress = if (totalTasks > 0) (completedTasks * 100) / totalTasks else 0

            // Update UI
            findViewById<TextView>(R.id.tvTotalTasks).text = totalTasks.toString()
            findViewById<TextView>(R.id.tvCompletedTasks).text = completedTasks.toString()
            findViewById<TextView>(R.id.tvProgressPercent).text = "$progress%"
            findViewById<LinearProgressIndicator>(R.id.progressIndicator).progress = progress

            // Category Breakdown
            val categoryStatsContainer = findViewById<LinearLayout>(R.id.categoryStatsContainer)
            categoryStatsContainer.removeAllViews()

            val categoryGroups = tasks.groupBy { it.category }
            
            categoryGroups.forEach { (category, categoryTasks) ->
                val itemView = LayoutInflater.from(this@DashboardActivity)
                    .inflate(R.layout.item_category_stat, categoryStatsContainer, false)

                val nameTv = itemView.findViewById<TextView>(R.id.tvCategoryName)
                val countTv = itemView.findViewById<TextView>(R.id.tvCategoryCount)
                val indicator = itemView.findViewById<MaterialCardView>(R.id.categoryIndicator)

                nameTv.text = category
                countTv.text = "${categoryTasks.size} tasks"

                val color = getCategoryColor(category)
                indicator.setCardBackgroundColor(ColorStateList.valueOf(color))

                categoryStatsContainer.addView(itemView)
            }
        }
    }

    private fun getCategoryColor(category: String): Int {
        return when (category) {
            getString(R.string.category_study) -> 0xFF2196F3.toInt()
            getString(R.string.category_exam) -> 0xFFF44336.toInt()
            getString(R.string.category_project) -> 0xFF4CAF50.toInt()
            else -> 0xFF9E9E9E.toInt()
        }
    }
}
