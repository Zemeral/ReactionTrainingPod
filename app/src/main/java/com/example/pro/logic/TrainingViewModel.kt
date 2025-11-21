package com.example.pro.logic

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.database.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.random.Random

// הגדרת תפקידים
enum class UserRole {
    NONE, HOST, GUEST
}

// קבועים
private const val COUNTDOWN_TIME = 5
private const val MIN_DELAY_MS = 2000L
private const val MAX_DELAY_MS = 6000L
private const val REACTION_TIME_LIMIT_MS = 2000L
private const val DECOY_CHANCE = 3
private const val DECOY_DURATION_MS = 1500L

class TrainingViewModel : ViewModel() {

    // --- Firebase Setup ---
    private val database = FirebaseDatabase.getInstance()
    private val databaseRef = database.reference

    // מזהה המכשיר הנוכחי
    val deviceId: String = UUID.randomUUID().toString()

    // --- State Management (Lobby & Room) ---
    private val _currentRoomId = MutableStateFlow<String?>(null)
    val currentRoomId: StateFlow<String?> = _currentRoomId

    private val _userRole = MutableStateFlow(UserRole.NONE)
    val userRole: StateFlow<UserRole> = _userRole

    private val _currentRoom = MutableStateFlow<Room?>(null)
    val currentRoom: StateFlow<Room?> = _currentRoom

    val participantNames: StateFlow<List<String>> = _currentRoom
        .map { room -> room?.participants?.values?.toList() ?: emptyList() }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    // --- Training State (Game Loop) ---
    private val _state = MutableStateFlow<TrainingState>(TrainingState.Settings)
    val state: StateFlow<TrainingState> = _state

    // משתנים מקומיים לניהול האימון
    private var totalReps = 3
    private var flashJob: Job? = null
    private var hitTimes = mutableListOf<Long>()
    private var missCount = 0

    // *** הוספה לטיפול בבאג התקיעה ***
    private var isLocalCountdownActive = false

    // Listeners
    private var roomListener: ValueEventListener? = null
    private var trainingListener: ValueEventListener? = null

    // ============================================================================================
    // LOBBY LOGIC (יצירה והצטרפות לחדר)
    // ============================================================================================

    fun createRoom(userName: String) {
        val uniqueId = (1000..9999).random().toString()

        val roomData = Room(
            roomId = uniqueId,
            hostId = deviceId,
            hostName = userName,
            participants = mapOf(deviceId to userName)
        )

        databaseRef.child("rooms").child(uniqueId).setValue(roomData)
            .addOnSuccessListener {
                _currentRoomId.value = uniqueId
                _userRole.value = UserRole.HOST
                startLobbyListener(uniqueId)
                startTrainingListener(uniqueId)
            }
            .addOnFailureListener { e ->
                Log.e("TrainingViewModel", "Failed to create room", e)
            }
    }

    fun joinRoom(roomId: String, userName: String) {
        val updates = mapOf<String, Any>(
            "participants/$deviceId" to userName
        )

        databaseRef.child("rooms").child(roomId).updateChildren(updates)
            .addOnSuccessListener {
                _currentRoomId.value = roomId
                _userRole.value = UserRole.GUEST
                startLobbyListener(roomId)
                startTrainingListener(roomId)
            }
            .addOnFailureListener { e ->
                Log.e("TrainingViewModel", "Failed to join room", e)
            }
    }

    fun setTotalReps(reps: Int) {
        if (reps in 3..10) totalReps = reps else totalReps = 3
    }
    fun getTotalReps(): Int = totalReps

    private fun startLobbyListener(roomId: String) {
        val roomRef = databaseRef.child("rooms").child(roomId)

        roomListener?.let { roomRef.removeEventListener(it) }

        roomListener = roomRef.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val room = snapshot.getValue(Room::class.java)
                _currentRoom.value = room
            }

            override fun onCancelled(error: DatabaseError) {
                Log.e("TrainingViewModel", "Room listener failed: ${error.message}")
            }
        })
    }


    // ============================================================================================
    // TRAINING LOGIC (ניהול מהלך האימון)
    // ============================================================================================

    fun startTraining() {
        val roomId = _currentRoomId.value ?: return

        hitTimes.clear()
        missCount = 0
        flashJob?.cancel()

        if (_userRole.value == UserRole.HOST) {
            val initialState = SessionState(
                currentRep = 0,
                targetDeviceId = null,
                isFlashOn = false
            )

            databaseRef.child("sessions").child(roomId).setValue(initialState)
                .addOnSuccessListener {
                    viewModelScope.launch {
                        startHostCountdown(roomId)
                    }
                }
        }
    }

    private suspend fun startHostCountdown(roomId: String) {
        // המארח מעדכן את המצב המקומי שלו תוך כדי הפעלת הלופ של המשחק.
        for (i in COUNTDOWN_TIME downTo 1) {
            _state.value = TrainingState.Countdown(i)
            delay(1000L)
        }

        // סיום ספירה -> המארח ממשיך לחזרה הראשונה
        startNextRep(roomId)
    }

    private fun startTrainingListener(roomId: String) {
        val sessionRef = databaseRef.child("sessions").child(roomId)

        trainingListener?.let { sessionRef.removeEventListener(it) }

        trainingListener = sessionRef.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {

                if (!snapshot.exists()) {
                    if (_state.value != TrainingState.Settings) {
                        _state.value = TrainingState.Settings
                    }
                    return
                }

                val sessionState = snapshot.getValue(SessionState::class.java)

                if (sessionState == null) {
                    return
                }

                updateUiFromFirebase(sessionState)

                if (sessionState.tapDeviceId != null && _userRole.value == UserRole.HOST) {
                    handleTapLogicAsHost(sessionState, roomId)
                }
            }

            override fun onCancelled(error: DatabaseError) {
                Log.e("TrainingViewModel", "Training listener failed: ${error.message}")
            }
        })
    }

    // *** פונקציה מתוקנת: updateUiFromFirebase ***
    private fun updateUiFromFirebase(sessionState: SessionState) {

        // 1. טיפול במצב סנכרון התחלתי (currentRep = 0)
        if (sessionState.currentRep == 0 && sessionState.targetDeviceId == null) {

            // אם ה-UI כרגע במצב Settings, ולא התחלנו ספירה לאחור מקומית:
            if (_state.value is TrainingState.Settings && !isLocalCountdownActive) {
                isLocalCountdownActive = true // מונע כפילות של הלנצ' הזה

                // הפעלת ספירה לאחור מקומית (רצה אצל כל מי שמקבל את העדכון, כולל האורחים)
                viewModelScope.launch {
                    for (i in COUNTDOWN_TIME downTo 1) {
                        _state.value = TrainingState.Countdown(i)
                        delay(1000L)
                    }

                    // בסיום ה-Countdown, אנחנו חוזרים למצב המתנה (Delay)
                    _state.value = TrainingState.Delay(hitTimes.lastOrNull())
                    isLocalCountdownActive = false
                }
            }

            // אם אנחנו עדיין לא במצב Countdown, נשארים ב-Settings או במצב הנוכחי (למשל, Countdown)
            if (_state.value !is TrainingState.Countdown && _state.value !is TrainingState.Delay) {
                _state.value = TrainingState.Settings
            }
            return
        }

        // 2. טיפול במצבי משחק פעיל (currentRep > 0)

        // אם עדיין לא סיימנו את הספירה לאחור המקומית, אל תדרוס את ה-UI
        if (isLocalCountdownActive) {
            return
        }

        // האימון רץ (currentRep > 0)
        val newState = when {
            // מצב סיום
            sessionState.currentRep > totalReps -> TrainingState.End(getAverageTime(), hitTimes.size, missCount)
            // מצב Delay (אין יעד כרגע)
            sessionState.targetDeviceId == null -> TrainingState.Delay(hitTimes.lastOrNull())
            // זהו היעד הנוכחי
            sessionState.targetDeviceId == deviceId -> {
                if (sessionState.isFlashOn) TrainingState.FlashOn else TrainingState.Decoy
            }
            // מישהו אחר היעד, אני במצב Delay
            else -> TrainingState.Delay(hitTimes.lastOrNull())
        }

        _state.value = newState
    }
    // *** סוף פונקציה מתוקנת ***


    private fun startNextRep(roomId: String) {
        val currentRep = hitTimes.size + missCount
        if (currentRep >= totalReps) {
            endSession(roomId)
            return
        }

        flashJob?.cancel()
        flashJob = viewModelScope.launch {
            // 1. שלב ה-DELAY
            val delayState = SessionState(currentRep = currentRep + 1, targetDeviceId = null)
            databaseRef.child("sessions").child(roomId).setValue(delayState)

            val randomDelay = Random.nextLong(MIN_DELAY_MS, MAX_DELAY_MS + 1)
            delay(randomDelay)

            // 2. בחירת יעד
            val participants = _currentRoom.value?.participants?.keys?.toList() ?: listOf(deviceId)
            val targetDevice = participants.random()
            val isDecoy = Random.nextInt(DECOY_CHANCE) == 0

            if (isDecoy) {
                val decoyState = SessionState(
                    targetDeviceId = targetDevice,
                    isFlashOn = false,
                    flashStartTime = System.currentTimeMillis(),
                    currentRep = currentRep + 1
                )
                databaseRef.child("sessions").child(roomId).setValue(decoyState)
                delay(DECOY_DURATION_MS)
                startNextRep(roomId)
                return@launch
            }

            // 3. שלב ה-FLASH (ירוק)
            val flashState = SessionState(
                targetDeviceId = targetDevice,
                isFlashOn = true,
                flashStartTime = System.currentTimeMillis(),
                currentRep = currentRep + 1
            )
            databaseRef.child("sessions").child(roomId).setValue(flashState)

            delay(REACTION_TIME_LIMIT_MS)

            // אם הגענו לפה ולא הייתה לחיצה - זו החמצה (Time out)
            handleMissAsHost(roomId)
        }
    }

    // --- טיפול בלחיצות (Tap) ---

    fun onScreenTap() {
        val currentState = _state.value
        val roomId = _currentRoomId.value ?: return

        if (currentState is TrainingState.FlashOn || currentState is TrainingState.Decoy) {
            databaseRef.child("sessions").child(roomId).child("tapDeviceId").setValue(deviceId)
        }
    }

    private fun handleTapLogicAsHost(sessionState: SessionState, roomId: String) {
        flashJob?.cancel()

        val reactionTime =
            if (sessionState.isFlashOn) {
                System.currentTimeMillis() - (sessionState.flashStartTime ?: System.currentTimeMillis())
            } else 0L

        databaseRef.child("sessions").child(roomId).child("tapDeviceId").removeValue()

        if (sessionState.isFlashOn && sessionState.targetDeviceId == sessionState.tapDeviceId) {
            hitTimes.add(reactionTime)
        } else {
            missCount++
        }

        viewModelScope.launch {
            delay(500)
            startNextRep(roomId)
        }
    }

    private fun handleMissAsHost(roomId: String) {
        missCount++
        databaseRef.child("sessions").child(roomId).child("tapDeviceId").removeValue()

        startNextRep(roomId)
    }

    private fun endSession(roomId: String) {
        _state.value = TrainingState.End(
            averageTime = getAverageTime(),
            hitCount = hitTimes.size,
            missCount = missCount
        )
        databaseRef.child("sessions").child(roomId).setValue(null)
    }

    // --- סטטיסטיקה ---
    fun getHitTimes(): List<Long> = hitTimes
    fun getMissCount(): Int = missCount
    fun getAverageTime(): Long {
        if (hitTimes.isEmpty()) return 0L
        return hitTimes.average().toLong()
    }
}