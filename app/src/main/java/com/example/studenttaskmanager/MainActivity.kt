package com.example.studenttaskmanager

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var rvTasks: RecyclerView
    private lateinit var fabAdd: FloatingActionButton
    private lateinit var emptyState: LinearLayout
    private lateinit var ivProfile: ShapeableImageView
    private lateinit var database: TaskDatabase
    private var currentUserId: Int = -1

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { saveProfileImage(it) }
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (!isGranted) {
            Toast.makeText(this, "Notification permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    private val taskList = ArrayList<Task>()
    private val filteredList = ArrayList<Task>()
    private lateinit var adapter: TaskAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val sharedPref = getSharedPreferences("user_prefs", MODE_PRIVATE)
        currentUserId = sharedPref.getInt("user_id", -1)

        if (currentUserId == -1) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }

        setContentView(R.layout.activity_main)

        checkNotificationPermission()

        database = TaskDatabase.getDatabase(this)

        lifecycleScope.launch {
            val username = database.userDao().getUsernameById(currentUserId)
            val greeting = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
                in 5..11 -> "☀️ Good Morning"
                in 12..16 -> "🌤️ Good Afternoon"
                in 17..21 -> "🌆 Good Evening"
                else -> "🌙 Good Night"
            }
            findViewById<TextView>(R.id.tvGreeting).apply {
                text = getString(R.string.greeting_format, greeting, username)
                alpha = 0f
                animate().alpha(1f).setDuration(500).start()
            }
        }

        rvTasks = findViewById(R.id.rvTasks)
        fabAdd = findViewById(R.id.fabAdd)
        emptyState = findViewById(R.id.emptyState)

        val etSearch = findViewById<TextInputEditText>(R.id.etSearch)
        etSearch.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                filterTasks(s.toString())
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        adapter = TaskAdapter(
            filteredList,
            onDelete = { position -> showDeleteConfirmDialog(position) },
            onEdit = { position -> showTaskDialog(position) },
            onCompleteToggle = { position, isChecked ->
                val task = filteredList[position]
                task.isCompleted = isChecked
                lifecycleScope.launch {
                    database.taskDao().updateTask(task)
                    loadTasks()
                }
            }
        )

        rvTasks.layoutManager = LinearLayoutManager(this)
        rvTasks.adapter = adapter
        
        loadTasks()

        rvTasks.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                // If you want FAB to disappear/appear on scroll, use fabAdd.hide()/show()
            }
        })

        findViewById<ImageView>(R.id.btnNotification)?.setOnClickListener {
            Toast.makeText(this, "No new notifications", Toast.LENGTH_SHORT).show()
        }

        ivProfile = findViewById(R.id.ivProfile)
        loadProfileImage()
        ivProfile.setOnClickListener {
            showPopupMenu(it)
        }

        findViewById<BottomNavigationView>(R.id.bottomNavigation).setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_dashboard -> {
                    startActivity(Intent(this, DashboardActivity::class.java))
                    true
                }
                R.id.nav_tasks -> {
                    // Already here or refresh
                    loadTasks()
                    true
                }
                R.id.nav_completed -> {
                    // Filter tasks for completed only as a quick feature
                    filterCompletedTasks()
                    true
                }
                else -> false
            }
        }

        fabAdd.setOnClickListener {
            showTaskDialog()
        }

        findViewById<ImageView>(R.id.btnMenu)?.setOnClickListener {
            showPopupMenu(it)
        }

        findViewById<TextView>(R.id.tvViewAll)?.setOnClickListener {
            // Reset filters to show all tasks
            findViewById<TextInputEditText>(R.id.etSearch)?.setText("")
            loadTasks()
        }
    }

    private fun filterCompletedTasks() {
        filteredList.clear()
        filteredList.addAll(taskList.filter { it.isCompleted })
        adapter.notifyDataSetChanged()
        updateEmptyState()
        updateStatistics() // Keep stats in sync
    }

    private fun saveProfileImage(uri: Uri) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val inputStream = contentResolver.openInputStream(uri)
                val file = File(filesDir, "profile_user_$currentUserId.jpg")
                val outputStream = FileOutputStream(file)
                inputStream?.copyTo(outputStream)
                inputStream?.close()
                outputStream.close()
                
                withContext(Dispatchers.Main) {
                    loadProfileImage()
                    Toast.makeText(this@MainActivity, "Profile photo updated", Toast.LENGTH_SHORT).show()
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, "Failed to save image", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun loadProfileImage() {
        val file = File(filesDir, "profile_user_$currentUserId.jpg")
        if (file.exists()) {
            val bitmap = BitmapFactory.decodeFile(file.absolutePath)
            ivProfile.setImageBitmap(bitmap)
        } else {
            ivProfile.setImageResource(R.mipmap.ic_launcher)
        }
    }

    private fun showPopupMenu(view: View) {
        val popup = androidx.appcompat.widget.PopupMenu(this, view)
        popup.menuInflater.inflate(R.menu.main_menu, popup.menu)
        popup.setOnMenuItemClickListener {
            when (it.itemId) {
                R.id.action_dashboard -> {
                    startActivity(Intent(this, DashboardActivity::class.java))
                    true
                }
                R.id.action_change_photo -> {
                    pickImageLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    true
                }
                R.id.action_theme -> {
                    showThemeDialog()
                    true
                }
                R.id.action_clear_all -> {
                    if (taskList.isNotEmpty()) showClearAllConfirmDialog()
                    true
                }
                R.id.action_logout -> {
                    showLogoutConfirmDialog()
                    true
                }
                R.id.action_delete_account -> {
                    showDeleteAccountConfirmDialog()
                    true
                }
                else -> false
            }
        }
        popup.show()
    }

    private fun showThemeDialog() {
        val themes = arrayOf("Light", "Dark", "System Default")
        val sharedPref = getSharedPreferences("user_prefs", MODE_PRIVATE)
        val currentTheme = sharedPref.getInt("theme_mode", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        
        val checkedItem = when (currentTheme) {
            AppCompatDelegate.MODE_NIGHT_NO -> 0
            AppCompatDelegate.MODE_NIGHT_YES -> 1
            else -> 2
        }

        MaterialAlertDialogBuilder(this)
            .setTitle("Choose Theme")
            .setSingleChoiceItems(themes, checkedItem) { dialog, which ->
                val mode = when (which) {
                    0 -> AppCompatDelegate.MODE_NIGHT_NO
                    1 -> AppCompatDelegate.MODE_NIGHT_YES
                    else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                }
                sharedPref.edit().putInt("theme_mode", mode).apply()
                AppCompatDelegate.setDefaultNightMode(mode)
                dialog.dismiss()
            }
            .show()
    }

    private fun showDeleteAccountConfirmDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Delete Account")
            .setMessage("Are you sure you want to delete your account? This will permanently remove all your tasks.")
            .setPositiveButton("Delete") { _, _ ->
                lifecycleScope.launch {
                    // Delete all tasks for this user
                    database.taskDao().deleteAllTasks(currentUserId)
                    // Delete the user itself
                    database.userDao().deleteUser(currentUserId)
                    

                    val sharedPref = getSharedPreferences("user_prefs", MODE_PRIVATE)
                    sharedPref.edit().remove("user_id").apply()
                    startActivity(Intent(this@MainActivity, LoginActivity::class.java))
                    finish()
                }
            }
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
    }

    private fun showLogoutConfirmDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Logout")
            .setMessage("Are you sure you want to logout?")
            .setPositiveButton("Logout") { _, _ ->
                val sharedPref = getSharedPreferences("user_prefs", MODE_PRIVATE)
                sharedPref.edit().remove("user_id").apply()
                startActivity(Intent(this, LoginActivity::class.java))
                finish()
            }
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
    }

    private fun showClearAllConfirmDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.title_confirm)
            .setMessage(R.string.msg_clear_confirm)
            .setPositiveButton(R.string.btn_clear_all) { _, _ ->
                lifecycleScope.launch {
                    database.taskDao().deleteAllTasks(currentUserId)
                    loadTasks()
                }
            }
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
    }

    private fun updateEmptyState() {
        if (filteredList.isEmpty()) {
            emptyState.visibility = View.VISIBLE
            rvTasks.visibility = View.GONE
        } else {
            emptyState.visibility = View.GONE
            rvTasks.visibility = View.VISIBLE
        }
    }

    private fun checkNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun showTaskDialog(position: Int? = null) {
        val isEditing = position != null
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_task_input, null)
        val etTaskName = dialogView.findViewById<TextInputEditText>(R.id.etTaskName)
        val btnPickDate = dialogView.findViewById<View>(R.id.btnPickDate)
        val btnPickTime = dialogView.findViewById<View>(R.id.btnPickTime)
        val tvSelectedDate = dialogView.findViewById<TextView>(R.id.tvSelectedDate)
        val actvCategory = dialogView.findViewById<AutoCompleteTextView>(R.id.actvCategory)
        val actvPriority = dialogView.findViewById<AutoCompleteTextView>(R.id.actvPriority)

        val categories = arrayOf(
            getString(R.string.category_study),
            getString(R.string.category_exam),
            getString(R.string.category_project),
            getString(R.string.category_other)
        )
        val categoryAdapter = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, categories)
        actvCategory.setAdapter(categoryAdapter)

        val priorities = arrayOf(
            getString(R.string.priority_high),
            getString(R.string.priority_medium),
            getString(R.string.priority_low)
        )
        val priorityAdapter = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, priorities)
        actvPriority.setAdapter(priorityAdapter)

        var selectedTimestamp: Long? = null
        var selectedHour = 9
        var selectedMinute = 0
        var selectedCategory = getString(R.string.category_other)
        var selectedPriority = getString(R.string.priority_medium)

        if (isEditing) {
            val task = filteredList[position]
            etTaskName.setText(task.name)
            selectedTimestamp = task.dueDate
            selectedCategory = task.category
            selectedPriority = task.priority
            actvCategory.setText(selectedCategory, false)
            actvPriority.setText(selectedPriority, false)
            val timestamp = selectedTimestamp
            if (timestamp != null) {
                val cal = Calendar.getInstance().apply { timeInMillis = timestamp }
                selectedHour = cal.get(Calendar.HOUR_OF_DAY)
                selectedMinute = cal.get(Calendar.MINUTE)
                tvSelectedDate.text = formatDateWithTime(timestamp)
            }
        } else {
            actvCategory.setText(selectedCategory, false)
            actvPriority.setText(selectedPriority, false)
        }

        fun updateAutoPriority(timestamp: Long) {
            val diff = timestamp - System.currentTimeMillis()
            val oneDay = 24 * 60 * 60 * 1000L
            val threeDays = 3 * oneDay
            
            val newPriority = when {
                diff < oneDay -> getString(R.string.priority_high)
                diff < threeDays -> getString(R.string.priority_medium)
                else -> getString(R.string.priority_low)
            }
            actvPriority.setText(newPriority, false)
        }

        btnPickDate.setOnClickListener {
            val datePicker = MaterialDatePicker.Builder.datePicker()
                .setTitleText(R.string.select_date)
                .setSelection(selectedTimestamp ?: MaterialDatePicker.todayInUtcMilliseconds())
                .build()

            datePicker.addOnPositiveButtonClickListener { selection ->
                val cal = Calendar.getInstance().apply {
                    timeInMillis = selection
                    set(Calendar.HOUR_OF_DAY, selectedHour)
                    set(Calendar.MINUTE, selectedMinute)
                }
                val newTimestamp = cal.timeInMillis
                selectedTimestamp = newTimestamp
                tvSelectedDate.text = formatDateWithTime(newTimestamp)
                updateAutoPriority(newTimestamp)
            }
            datePicker.show(supportFragmentManager, "DATE_PICKER")
        }

        btnPickTime.setOnClickListener {
            val timePicker = MaterialTimePicker.Builder()
                .setTimeFormat(TimeFormat.CLOCK_12H)
                .setHour(selectedHour)
                .setMinute(selectedMinute)
                .setTitleText("Select Reminder Time")
                .build()

            timePicker.addOnPositiveButtonClickListener {
                selectedHour = timePicker.hour
                selectedMinute = timePicker.minute
                
                val cal = Calendar.getInstance().apply {
                    timeInMillis = selectedTimestamp ?: System.currentTimeMillis()
                    set(Calendar.HOUR_OF_DAY, selectedHour)
                    set(Calendar.MINUTE, selectedMinute)
                }
                val newTimestamp = cal.timeInMillis
                selectedTimestamp = newTimestamp
                tvSelectedDate.text = formatDateWithTime(newTimestamp)
                updateAutoPriority(newTimestamp)
            }
            timePicker.show(supportFragmentManager, "TIME_PICKER")
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(if (isEditing) R.string.dialog_edit_task else R.string.btn_add_task)
            .setView(dialogView)
            .setPositiveButton(if (isEditing) R.string.btn_update else R.string.btn_add_task) { _, _ ->
                val name = etTaskName.text.toString().trim()
                val category = actvCategory.text.toString()
                val priority = actvPriority.text.toString()
                if (name.isNotEmpty()) {
                    lifecycleScope.launch {
                        val taskToSave: Task
                        if (isEditing) {
                            taskToSave = taskList[taskList.indexOfFirst { it.id == filteredList[position].id }].apply {
                                this.name = name
                                this.dueDate = selectedTimestamp
                                this.category = category
                                this.priority = priority
                                this.userId = currentUserId
                            }
                            database.taskDao().updateTask(taskToSave)
                        } else {
                            val newTask = Task(name = name, dueDate = selectedTimestamp, category = category, priority = priority, userId = currentUserId)
                            val id = database.taskDao().insertTask(newTask)
                            taskToSave = newTask.copy(id = id.toInt())
                        }
                        
                        val currentTimestamp = selectedTimestamp
                        if (currentTimestamp != null && currentTimestamp > System.currentTimeMillis()) {
                            scheduleNotification(taskToSave)
                        }
                        
                        loadTasks()
                    }
                } else {
                    Toast.makeText(this, R.string.error_empty_task, Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
    }

    private fun scheduleNotification(task: Task) {
        val alarmManager = getSystemService(ALARM_SERVICE) as AlarmManager
        val intent = Intent(this, ReminderReceiver::class.java).apply {
            putExtra("TASK_NAME", task.name)
            putExtra("CATEGORY", task.category)
        }
        
        val pendingIntent = PendingIntent.getBroadcast(
            this,
            task.id,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (alarmManager.canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    task.dueDate!!,
                    pendingIntent
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    task.dueDate!!,
                    pendingIntent
                )
            }
        } else {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                task.dueDate!!,
                pendingIntent
            )
        }
    }

    private fun showDeleteConfirmDialog(position: Int) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.delete_task)
            .setMessage(R.string.delete_confirm)
            .setPositiveButton(R.string.delete_task) { _, _ ->
                val task = filteredList[position]
                cancelNotification(task)
                lifecycleScope.launch {
                    database.taskDao().deleteTask(task)
                    loadTasks()
                }
            }
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
    }

    private fun cancelNotification(task: Task) {
        val alarmManager = getSystemService(ALARM_SERVICE) as AlarmManager
        val intent = Intent(this, ReminderReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            this,
            task.id,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
        }
    }

    private fun loadTasks() {
        lifecycleScope.launch {
            val tasks = database.taskDao().getAllTasks(currentUserId)
            taskList.clear()
            taskList.addAll(tasks)
            updateStatistics()
            val searchEditText = findViewById<TextInputEditText>(R.id.etSearch)
            filterTasks(searchEditText?.text?.toString() ?: "")
        }
    }

    private fun updateStatistics() {
        val total = taskList.size
        val completed = taskList.count { it.isCompleted }
        val pending = total - completed
        val highPriority = taskList.count { it.priority == getString(R.string.priority_high) }
        
        findViewById<TextView>(R.id.tvTotalTasks).text = total.toString()
        findViewById<TextView>(R.id.tvCompletedTasks).text = completed.toString()
        findViewById<TextView>(R.id.tvPendingTasks).text = pending.toString()
        findViewById<TextView>(R.id.tvHighPriorityTasks).text = highPriority.toString()
    }

    private fun filterTasks(query: String) {
        filteredList.clear()
        if (query.isEmpty()) {
            filteredList.addAll(taskList)
        } else {
            val lowerCaseQuery = query.lowercase()
            taskList.forEach {
                if (it.name.lowercase().contains(lowerCaseQuery) || it.category.lowercase().contains(lowerCaseQuery)) {
                    filteredList.add(it)
                }
            }
        }
        adapter.notifyDataSetChanged()
        updateEmptyState()
    }

    private fun formatDate(timestamp: Long): String {
        val sdf = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())
        return sdf.format(Date(timestamp))
    }

    private fun formatDateWithTime(timestamp: Long): String {
        val sdf = SimpleDateFormat("MMM dd, yyyy - hh:mm a", Locale.getDefault())
        return sdf.format(Date(timestamp))
    }

    class TaskAdapter(
        private val tasks: List<Task>,
        private val onDelete: (Int) -> Unit,
        private val onEdit: (Int) -> Unit,
        private val onCompleteToggle: (Int, Boolean) -> Unit
    ) : RecyclerView.Adapter<TaskAdapter.TaskViewHolder>() {

        class TaskViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val tvTaskName: TextView = view.findViewById(R.id.tvTaskName)
            val tvDescription: TextView = view.findViewById(R.id.tvDescription)
            val tvTaskEmoji: TextView = view.findViewById(R.id.tvTaskEmoji)
            val tvDate: TextView = view.findViewById(R.id.tvDate)
            val tvPriority: TextView = view.findViewById(R.id.tvPriority)
            val ivPriority: android.widget.ImageView = view.findViewById(R.id.ivPriority)
            val cbCompleted: android.widget.CheckBox = view.findViewById(R.id.cbCompleted)
            val indicatorCard: com.google.android.material.card.MaterialCardView = view.findViewById(R.id.indicatorCard)
            val vIndicator: View = view.findViewById(R.id.vIndicator)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TaskViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_task, parent, false)
            return TaskViewHolder(view)
        }

        override fun onBindViewHolder(holder: TaskViewHolder, position: Int) {
            val task = tasks[position]
            val context = holder.itemView.context
            
            holder.tvTaskName.text = task.name
            holder.tvDescription.text = task.category // Use category as description for now
            
            val (emoji, color) = when (task.category) {
                context.getString(R.string.category_study) -> "📚" to 0xFFE1BEE7.toInt()
                context.getString(R.string.category_exam) -> "📝" to 0xFFFFCDD2.toInt()
                context.getString(R.string.category_project) -> "💻" to 0xFFC8E6C9.toInt()
                else -> "📌" to 0xFFF3E5F5.toInt()
            }
            holder.tvTaskEmoji.text = emoji
            holder.indicatorCard.setCardBackgroundColor(android.content.res.ColorStateList.valueOf(color))
            holder.vIndicator.setBackgroundColor(color)

            val dateStr = if (task.dueDate != null) {
                val cal = Calendar.getInstance()
                val taskCal = Calendar.getInstance().apply { timeInMillis = task.dueDate!! }
                val timeSdf = SimpleDateFormat("h:mm a", Locale.getDefault())
                val timeStr = timeSdf.format(Date(task.dueDate!!))
                
                when {
                    isSameDay(cal, taskCal) -> "Today, $timeStr"
                    isTomorrow(cal, taskCal) -> "Tomorrow, $timeStr"
                    else -> SimpleDateFormat("MMM dd, h:mm a", Locale.getDefault()).format(Date(task.dueDate!!))
                }
            } else "No date"

            holder.tvDate.text = dateStr
            holder.tvPriority.text = task.priority
            
            val priorityColor = when (task.priority) {
                context.getString(R.string.priority_high) -> context.getColor(R.color.priority_high_text)
                context.getString(R.string.priority_medium) -> context.getColor(R.color.priority_medium_text)
                else -> context.getColor(R.color.priority_low_text)
            }
            holder.tvPriority.setTextColor(priorityColor)
            holder.ivPriority.imageTintList = android.content.res.ColorStateList.valueOf(priorityColor)
            
            holder.cbCompleted.setOnCheckedChangeListener(null)
            holder.cbCompleted.isChecked = task.isCompleted

            if (task.isCompleted) {
                holder.tvTaskName.paintFlags = holder.tvTaskName.paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
                holder.itemView.alpha = 0.6f
            } else {
                holder.tvTaskName.paintFlags = holder.tvTaskName.paintFlags and android.graphics.Paint.STRIKE_THRU_TEXT_FLAG.inv()
                holder.itemView.alpha = 1.0f
            }

            holder.cbCompleted.setOnCheckedChangeListener { _, isChecked ->
                onCompleteToggle(holder.bindingAdapterPosition, isChecked)
            }

            holder.itemView.setOnClickListener { onEdit(holder.bindingAdapterPosition) }
            holder.itemView.setOnLongClickListener {
                onDelete(holder.bindingAdapterPosition)
                true
            }
        }

        private fun isSameDay(cal1: Calendar, cal2: Calendar): Boolean {
            return cal1.get(Calendar.YEAR) == cal2.get(Calendar.YEAR) &&
                    cal1.get(Calendar.DAY_OF_YEAR) == cal2.get(Calendar.DAY_OF_YEAR)
        }

        private fun isTomorrow(cal1: Calendar, cal2: Calendar): Boolean {
            val tomorrow = (cal1.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }
            return tomorrow.get(Calendar.YEAR) == cal2.get(Calendar.YEAR) &&
                    tomorrow.get(Calendar.DAY_OF_YEAR) == cal2.get(Calendar.DAY_OF_YEAR)
        }

        override fun getItemCount() = tasks.size
    }
}
