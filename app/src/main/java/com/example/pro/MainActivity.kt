package com.example.pro.ui

import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.text.KeyboardOptions
import com.example.pro.logic.TrainingState
import com.example.pro.logic.TrainingViewModel
import com.example.pro.logic.UserRole

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val viewModel: TrainingViewModel = viewModel()
            val currentState by viewModel.state.collectAsState()

            TrainingPodScreen(currentState = currentState, viewModel = viewModel, context = this)
        }
    }
}

@Composable
fun TrainingPodScreen(currentState: TrainingState, viewModel: TrainingViewModel, context: Context) {

    // הפעלת רטט
    if (currentState is TrainingState.FlashOn || currentState is TrainingState.Decoy) {
        // רטט חזק יותר להתראה
        LaunchedEffect(key1 = currentState) {
            vibrate(context, 100)
        }
    }

    val screenModifier = Modifier
        .fillMaxSize()
        .clickable {
            viewModel.onScreenTap()
            // רטט קצר לאישור הלחיצה
            if (currentState is TrainingState.FlashOn) {
                vibrate(context, 50)
            }
        }

    val backgroundColor = when (currentState) {
        is TrainingState.Settings, is TrainingState.Countdown, is TrainingState.End -> Color.DarkGray
        is TrainingState.Delay -> Color.Black
        is TrainingState.Decoy -> Color.Red
        is TrainingState.FlashOn -> Color.Green
    }

    Box(
        modifier = screenModifier.background(backgroundColor),
        contentAlignment = Alignment.Center
    ) {
        when (currentState) {
            is TrainingState.Settings -> {
                SessionConnectScreen(viewModel = viewModel)
            }
            is TrainingState.Countdown -> {
                Text(
                    text = currentState.timeRemaining.toString(),
                    color = Color.White,
                    fontSize = 70.sp
                )
            }
            is TrainingState.Delay -> {
                val currentRoomId by viewModel.currentRoomId.collectAsState()
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("המתן...", color = Color.White, fontSize = 70.sp)
                    currentRoomId?.let { id ->
                        Text("מחובר לחדר: $id", color = Color.Gray, fontSize = 20.sp, modifier = Modifier.padding(top = 16.dp))
                    }
                    currentState.lastReactionTime?.let { time ->
                        Text("תגובה אחרונה: ${time}ms", color = Color.White, fontSize = 30.sp, modifier = Modifier.padding(top = 32.dp))
                    }
                }
            }
            is TrainingState.Decoy -> { /* מסך אדום */ }
            is TrainingState.FlashOn -> { /* מסך ירוק */ }
            is TrainingState.End -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 48.dp)
                ) {
                    Text("סיום האימון", color = Color.White, fontSize = 40.sp, modifier = Modifier.padding(bottom = 16.dp))
                    Text("זמן ממוצע: ${currentState.averageTime}ms", color = Color.White, fontSize = 24.sp)
                    Text("פגיעות: ${currentState.hitCount}", color = Color.White, fontSize = 24.sp)
                    Text("החמצות: ${currentState.missCount}", color = Color.White, fontSize = 24.sp)

                    Button(
                        // הפניה חזרה למסך החיבור, לא יצירת חדר חדש
                        onClick = { viewModel.startTraining() },
                        modifier = Modifier.padding(top = 32.dp)
                    ) {
                        Text("התחל אימון חדש", fontSize = 24.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun SessionConnectScreen(viewModel: TrainingViewModel) {
    val repsText = remember { mutableStateOf(viewModel.getTotalReps().toString()) }
    val joinIdText = remember { mutableStateOf("") }
    val currentRoomId by viewModel.currentRoomId.collectAsState()
    val userRole by viewModel.userRole.collectAsState()
    val participantNames by viewModel.participantNames.collectAsState()
    val isConnected = currentRoomId != null
    val isHost = userRole == UserRole.HOST
    val userName = remember { mutableStateOf("Player-${(10..99).random()}") }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top,
        modifier = Modifier.fillMaxSize().padding(32.dp)
    ) {
        OutlinedTextField(
            value = userName.value,
            onValueChange = { userName.value = it },
            label = { Text("שם משתמש") },
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.LightGray)
        )

        if (!isConnected) {
            OutlinedTextField(
                value = repsText.value,
                onValueChange = { if (it.all { char -> char.isDigit() }) repsText.value = it },
                label = { Text("מספר חזרות (3-10)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth().padding(bottom = 32.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.LightGray)
            )
            Button(
                onClick = {
                    val reps = repsText.value.toIntOrNull() ?: 3
                    viewModel.setTotalReps(reps)
                    viewModel.createRoom(userName = userName.value)
                },
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
            ) { Text("1. צור חדר חדש (מארח)", fontSize = 18.sp) }

            Text("או", color = Color.White, fontSize = 24.sp, modifier = Modifier.padding(vertical = 16.dp))

            OutlinedTextField(
                value = joinIdText.value,
                onValueChange = { joinIdText.value = it.uppercase() },
                label = { Text("קוד חדר קיים (4 ספרות)") },
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.LightGray)
            )
            Button(
                onClick = {
                    val id = joinIdText.value.trim()
                    if (id.length == 4) viewModel.joinRoom(id, userName = userName.value)
                },
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp)
            ) { Text("2. הצטרף לחדר (אורח)", fontSize = 18.sp) }
        }

        if (isConnected) {
            Text("חדר: $currentRoomId", color = Color.White, fontSize = 32.sp, modifier = Modifier.padding(bottom = 16.dp))
            Text("משתתפים (${participantNames.size}):", color = Color.LightGray, fontSize = 18.sp, modifier = Modifier.padding(bottom = 8.dp))

            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 200.dp).background(Color.DarkGray.copy(alpha = 0.5f), shape = MaterialTheme.shapes.small).padding(8.dp)
            ) {
                items(participantNames) { name ->
                    Text(name, color = if (name == userName.value && isHost) Color.Yellow else Color.Cyan, fontSize = 18.sp, modifier = Modifier.padding(vertical = 4.dp))
                    HorizontalDivider(color = Color.Gray.copy(alpha = 0.3f))
                }
            }

            if (isHost) {
                Button(
                    onClick = {
                        val reps = repsText.value.toIntOrNull() ?: 3
                        viewModel.setTotalReps(reps) // ודא שהרפס מעודכן לפני ההתחלה
                        viewModel.startTraining()
                    },
                    modifier = Modifier.padding(top = 16.dp)
                ) { Text("התחל אימון (${viewModel.getTotalReps()} חזרות)", fontSize = 20.sp) }

                if (participantNames.size <= 1) {
                    Text("שים לב: משחקן בודד לא דורש מכשיר נוסף.", color = Color.LightGray, fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp))
                }
                Text("שתף את הקוד ($currentRoomId) להתחברות.", color = Color.LightGray, fontSize = 14.sp, modifier = Modifier.padding(top = 16.dp))
            } else {
                Text("ממתין למארח להתחיל את האימון...", color = Color.LightGray, fontSize = 18.sp, modifier = Modifier.padding(top = 16.dp))
            }
        }
    }
}

// הפונקציה המטפלת ברטט, ממוקמת מחוץ לקומפוזבל (תקין).
fun vibrate(context: Context, duration: Long) {
    val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        vibrator.vibrate(VibrationEffect.createOneShot(duration, VibrationEffect.DEFAULT_AMPLITUDE))
    } else {
        @Suppress("DEPRECATION")
        vibrator.vibrate(duration)
    }
}