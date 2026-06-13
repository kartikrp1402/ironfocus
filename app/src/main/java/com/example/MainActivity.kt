package com.example

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.input.pointer.pointerInput
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // Check notification permission on Android 13+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val permission = android.Manifest.permission.POST_NOTIFICATIONS
            if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(permission), 101)
            }
        }

        // Enable edge to edge
        enableEdgeToEdge()

        // Turn screen on and show over lockscreen (crucial for Boot-triggering)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }

        // Configure Back Pressed Dispatcher to completely block back button during session
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (FocusSessionManager.isSessionActive.value) {
                    // Ignored! No exit permitted
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                }
            }
        })

        setContent {
            MyApplicationTheme {
                val isSessionActive by FocusSessionManager.isSessionActive.collectAsStateWithLifecycle()
                val remainingSeconds by FocusSessionManager.remainingSeconds.collectAsStateWithLifecycle()
                val totalFocusSeconds by FocusSessionManager.totalFocusSeconds.collectAsStateWithLifecycle()
                val sessionCompletedPending by FocusSessionManager.sessionCompletedPending.collectAsStateWithLifecycle()

                val context = LocalContext.current

                // React to focus active transitions
                LaunchedEffect(isSessionActive) {
                    if (isSessionActive) {
                        enableLockTaskMode()
                    } else {
                        disableLockTaskMode()
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF0A0A0A)
                ) {
                    when {
                        sessionCompletedPending -> {
                            ScreenComplete(
                                totalFocusSeconds = totalFocusSeconds,
                                onDone = {
                                    FocusSessionManager.clearCompletedPending()
                                }
                            )
                        }
                        isSessionActive -> {
                            ScreenFocusLock(
                                remainingSeconds = remainingSeconds
                            )
                        }
                        else -> {
                            ScreenSetup(
                                onStartSession = { seconds ->
                                    FocusSessionManager.startSession(context, seconds)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (FocusSessionManager.isSessionActive.value) {
            enableLockTaskMode()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (FocusSessionManager.isSessionActive.value) {
            enableLockTaskMode()
            if (!hasFocus) {
                // Instantly re-launch to pull the app back to the front and cover any overlays
                val resumeIntent = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                }
                startActivity(resumeIntent)
                
                // Collapse system status bar/shade & system menu
                try {
                    @Suppress("DEPRECATION")
                    sendBroadcast(Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS))
                } catch (e: Exception) {
                    // Ignored on newer API levels
                }
            }
        }
    }

    override fun onUserLeaveHint() {
        if (FocusSessionManager.isSessionActive.value) {
            // Instantly pull app back to the front to prevent home button minimize
            val resumeIntent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            startActivity(resumeIntent)
        }
        super.onUserLeaveHint()
    }

    override fun onPause() {
        super.onPause()
        if (FocusSessionManager.isSessionActive.value) {
            val resumeIntent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            }
            startActivity(resumeIntent)
        }
    }

    override fun onStop() {
        super.onStop()
        if (FocusSessionManager.isSessionActive.value) {
            val resumeIntent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            }
            startActivity(resumeIntent)
        }
    }

    fun enableLockTaskMode() {
        try {
            // Keep screen on
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            // Freeze screen interaction and touches
            window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
            
            // Start pinning/lock-task
            startLockTask()

            // Go fullscreen
            hideSystemUI()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun disableLockTaskMode() {
        try {
            // Clear screen on
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            // Restore screen interaction and touches
            window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)

            // Stop pinning/lock-task
            stopLockTask()

            // Show System UI
            showSystemUI()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun hideSystemUI() {
        val windowInsetsController = WindowCompat.getInsetsController(window, window.decorView)
        windowInsetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        windowInsetsController.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun showSystemUI() {
        val windowInsetsController = WindowCompat.getInsetsController(window, window.decorView)
        windowInsetsController.show(WindowInsetsCompat.Type.systemBars())
    }
}

// -----------------------------------------------------------------------------------------------------------
// SCREEN 1 - TIMER SETUP SCREEN
// -----------------------------------------------------------------------------------------------------------
@Composable
fun ScreenSetup(
    onStartSession: (Long) -> Unit
) {
    var days by remember { mutableStateOf(0) }
    var hours by remember { mutableStateOf(0) }
    var minutes by remember { mutableStateOf(0) }
    var seconds by remember { mutableStateOf(0) }

    var isKeyboardMode by remember { mutableStateOf(false) }

    // Keyboard states
    var daysInput by remember { mutableStateOf("") }
    var hoursInput by remember { mutableStateOf("") }
    var minutesInput by remember { mutableStateOf("") }
    var secondsInput by remember { mutableStateOf("") }

    // Synchronization from slider preset / general adjustments to input fields
    LaunchedEffect(days, hours, minutes, seconds) {
        if (!isKeyboardMode) {
            daysInput = if (days == 0) "" else days.toString()
            hoursInput = if (hours == 0) "" else hours.toString()
            minutesInput = if (minutes == 0) "" else minutes.toString()
            secondsInput = if (seconds == 0) "" else seconds.toString()
        }
    }

    val totalSeconds = days * 86400L + hours * 3600L + minutes * 60L + seconds

    val presets = listOf(
        PresetItem("10m", 600),
        PresetItem("1h", 3600),
        PresetItem("24h", 86400),
        PresetItem("7d", 604800),
        PresetItem("30d", 2592000),
        PresetItem("180d", 15552000)
    )

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
        containerColor = Color(0xFF0A0A0A)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 24.dp)
        ) {
            // Main Header
            Spacer(modifier = Modifier.height(24.dp))
            HeaderSection()

            Spacer(modifier = Modifier.height(24.dp))

            // Quick Presets Layout
            Text(
                text = "Quick Deploy Presets".uppercase(),
                color = Color(0xFF52525B),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.6.sp,
                fontFamily = FontFamily.SansSerif,
                modifier = Modifier.padding(bottom = 12.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Scrollable presets chip row
                presets.forEach { preset ->
                    val isActive = totalSeconds == preset.durationSeconds
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isActive) Color(0xFFC0392B) else Color(0xFF18181B))
                            .border(1.dp, if (isActive) Color(0xFFC0392B) else Color(0xFF27272A), RoundedCornerShape(8.dp))
                            .clickable {
                                val total = preset.durationSeconds
                                val d = (total / 86400L).toInt()
                                val h = ((total % 86400L) / 3600L).toInt()
                                val m = ((total % 3600L) / 60L).toInt()
                                val s = (total % 60L).toInt()
                                days = d
                                hours = h
                                minutes = m
                                seconds = s
                                
                                daysInput = if (d == 0) "" else d.toString()
                                hoursInput = if (h == 0) "" else h.toString()
                                minutesInput = if (m == 0) "" else m.toString()
                                secondsInput = if (s == 0) "" else s.toString()
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = preset.label,
                            color = if (isActive) Color.White else Color(0xFFE4E4E7),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            // Mode Selector Tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 20.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF18181B)),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (!isKeyboardMode) Color(0xFFC0392B) else Color.Transparent)
                        .clickable { isKeyboardMode = false }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "SCROLL WHEELS",
                        color = if (!isKeyboardMode) Color.White else Color(0xFF52525B),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isKeyboardMode) Color(0xFFC0392B) else Color.Transparent)
                        .clickable { isKeyboardMode = true }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "KEYBOARD INPUT",
                        color = if (isKeyboardMode) Color.White else Color(0xFF52525B),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp
                    )
                }
            }

            // Entry Picker Section
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                if (isKeyboardMode) {
                    // Keyboard input layout
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ParameterInputField(
                            value = daysInput,
                            label = "Days",
                            placeholder = "000",
                            onValueChange = {
                                daysInput = it
                                val parsed = it.toIntOrNull() ?: 0
                                days = minOf(180, parsed)
                            }
                        )
                        ParameterInputField(
                            value = hoursInput,
                            label = "Hours",
                            onValueChange = {
                                hoursInput = it
                                val parsed = it.toIntOrNull() ?: 0
                                hours = minOf(23, parsed)
                            }
                        )
                        ParameterInputField(
                            value = minutesInput,
                            label = "Mins",
                            onValueChange = {
                                minutesInput = it
                                val parsed = it.toIntOrNull() ?: 0
                                minutes = minOf(59, parsed)
                            }
                        )
                        ParameterInputField(
                            value = secondsInput,
                            label = "Secs",
                            onValueChange = {
                                secondsInput = it
                                val parsed = it.toIntOrNull() ?: 0
                                seconds = minOf(59, parsed)
                            }
                        )
                    }
                } else {
                    // Drum picker layout with 4 wheels (Days, Hours, Mins, Secs)
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        // Central Highlighting Ribbon matching the wheels layout
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .background(Color(0xFF18181B).copy(alpha = 0.2f))
                                .border(1.dp, Color(0xFF27272A), RoundedCornerShape(0.dp))
                        ) {}

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Days Wheel
                            DrumWheel(
                                value = days,
                                range = 0..180,
                                label = "Days",
                                onValueChange = { days = it }
                            )

                            Text(
                                text = ":",
                                color = Color(0xFF3F3F46),
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Thin,
                                modifier = Modifier.padding(bottom = 16.dp)
                            )

                            // Hours Wheel
                            DrumWheel(
                                value = hours,
                                range = 0..23,
                                label = "Hours",
                                onValueChange = { hours = it }
                            )

                            Text(
                                text = ":",
                                color = Color(0xFF3F3F46),
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Thin,
                                modifier = Modifier.padding(bottom = 16.dp)
                            )

                            // Minutes Wheel
                            DrumWheel(
                                value = minutes,
                                range = 0..59,
                                label = "Mins",
                                onValueChange = { minutes = it }
                            )

                            Text(
                                text = ":",
                                color = Color(0xFF3F3F46),
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Thin,
                                modifier = Modifier.padding(bottom = 16.dp)
                            )

                            // Seconds Wheel
                            DrumWheel(
                                value = seconds,
                                range = 0..59,
                                label = "Secs",
                                onValueChange = { seconds = it }
                            )
                        }
                    }
                }
            }

            // Footer Section
            Spacer(modifier = Modifier.height(24.dp))
            BottomInteractiveControl(
                totalSeconds = totalSeconds,
                onInitiate = {
                    if (totalSeconds > 0) {
                        onStartSession(totalSeconds)
                    }
                }
            )
        }
    }
}

class PresetItem(val label: String, val durationSeconds: Long)

@Composable
fun HeaderSection() {
    val infiniteTransition = rememberInfiniteTransition()
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        )
    )

    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(bottom = 6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFC0392B).copy(alpha = pulse))
                    .border(1.dp, Color(0xFFE74C3C).copy(alpha = pulse), CircleShape)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "System Status: Ready".uppercase(),
                color = Color(0xFFC0392B),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp
            )
        }
        Text(
            text = "IronFocus",
            color = Color.White,
            fontSize = 32.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = (-0.5).sp,
            lineHeight = 32.sp
        )
        Text(
            text = "Deep Focus Lock Protocol".uppercase(),
            color = Color(0xFF71717A),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.5.sp,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

@Composable
fun ParameterInputField(
    value: String,
    label: String,
    placeholder: String = "00",
    modifier: Modifier = Modifier,
    onValueChange: (String) -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = { input ->
                val digits = input.filter { it.isDigit() }
                val maxLength = if (label.lowercase() == "days") 3 else 2
                if (digits.length <= maxLength) {
                    onValueChange(digits)
                }
            },
            modifier = Modifier.width(68.dp),
            textStyle = LocalTextStyle.current.copy(
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                textAlign = TextAlign.Center
            ),
            placeholder = {
                Text(
                    text = placeholder,
                    color = Color(0xFF3F3F46),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center
                )
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color(0xFFC0392B),
                unfocusedBorderColor = Color(0xFF27272A),
                focusedContainerColor = Color(0xFF18181B),
                unfocusedContainerColor = Color(0xFF0F0F11),
                cursorColor = Color(0xFFC0392B)
            ),
            shape = RoundedCornerShape(10.dp),
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number
            )
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label.uppercase(),
            color = Color(0xFF71717A),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp
        )
    }
}

@Composable
fun DrumWheel(
    value: Int,
    range: Iterable<Int>,
    label: String,
    onValueChange: (Int) -> Unit
) {
    val itemHeight = 40.dp
    val list = range.toList()
    val lazyListState = rememberLazyListState()
    val itemHeightPx = with(LocalDensity.current) { itemHeight.toPx() }

    // Derive central index from list state
    val centerIndex = remember {
        derivedStateOf {
            val firstVisible = lazyListState.firstVisibleItemIndex
            val offset = lazyListState.firstVisibleItemScrollOffset
            if (offset > itemHeightPx / 2) {
                minOf(list.lastIndex, firstVisible + 1)
            } else {
                firstVisible
            }
        }
    }

    // Sync from drag-scrolls to local state variables
    LaunchedEffect(centerIndex.value) {
        if (centerIndex.value in list.indices) {
            val scrolledToVal = list[centerIndex.value]
            if (scrolledToVal != value) {
                onValueChange(scrolledToVal)
            }
        }
    }

    // Sync from outside presets clicks
    LaunchedEffect(value) {
        val targetIdx = list.indexOf(value)
        if (targetIdx != -1 && targetIdx != centerIndex.value) {
            lazyListState.animateScrollToItem(targetIdx)
        }
    }

    // Animate snap correction when scrolling stops
    LaunchedEffect(lazyListState.isScrollInProgress) {
        if (!lazyListState.isScrollInProgress) {
            val currentTargetIdx = list.indexOf(value)
            if (currentTargetIdx != -1) {
                lazyListState.animateScrollToItem(currentTargetIdx)
            }
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(56.dp)
    ) {
        Box(
            modifier = Modifier
                .height(120.dp) // Exactly 3 visible items * 40dp
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            LazyColumn(
                state = lazyListState,
                contentPadding = PaddingValues(vertical = 40.dp), // Pushes edge items to the center
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                items(list.size) { index ->
                    val num = list[index]
                    val isSelected = num == value
                    Box(
                        modifier = Modifier
                            .height(itemHeight)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = String.format("%02d", num),
                            color = if (isSelected) Color.White else Color(0xFF3F3F46),
                            fontSize = if (isSelected) 22.sp else 14.sp,
                            fontWeight = if (isSelected) FontWeight.Black else FontWeight.Bold,
                            letterSpacing = (-0.5).sp
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = label.uppercase(),
            color = Color(0xFFC0392B),
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp
        )
    }
}

@Composable
fun BottomInteractiveControl(
    totalSeconds: Long,
    onInitiate: () -> Unit
) {
    val exhibitsTime = remember(totalSeconds) {
        val days = totalSeconds / 86400
        val hours = (totalSeconds % 86400) / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        String.format("%02dd : %02dh : %02dm : %02ds", days, hours, minutes, seconds)
    }

    val isEnabled = totalSeconds > 0

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Column {
                Text(
                    text = "Total Session Duration".uppercase(),
                    color = Color(0xFF52525B),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
                Text(
                    text = exhibitsTime,
                    color = if (isEnabled) Color.White else Color(0xFF27272A),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "Security Level".uppercase(),
                    color = Color(0xFF52525B),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
                Text(
                    text = "Restricted Lock".uppercase(),
                    color = Color(0xFFC0392B),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.5.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Button(
            onClick = onInitiate,
            enabled = isEnabled,
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFFC0392B),
                contentColor = Color.White,
                disabledContainerColor = Color(0xFF18181B),
                disabledContentColor = Color(0xFF3F3F46)
            )
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Initiate Focus Lock".uppercase(),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 2.sp
                )
                Spacer(modifier = Modifier.width(10.dp))
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Initiate Focus Lock",
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "Caution: Device will be fully locked until completion.\nEmergency exit is disabled by system policy.".uppercase(),
            color = Color(0xFF3F3F46),
            fontSize = 9.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 1.4.sp,
            lineHeight = 15.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

// -----------------------------------------------------------------------------------------------------------
// SCREEN 2 - FOCUS LOCK SCREEN (THE CORE FEATURE)
// -----------------------------------------------------------------------------------------------------------
@Composable
fun ScreenFocusLock(
    remainingSeconds: Long
) {
    // Override back button during active lock inside compose as well
    BackHandler(enabled = true) {
        // Do nothing!
    }

    val infiniteTransition = rememberInfiniteTransition()
    
    // Smooth breathing pulsing circle animation
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 0.82f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        )
    )
    val pulseSize by infiniteTransition.animateFloat(
        initialValue = 180f,
        targetValue = 230f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        )
    )

    val timeString = remember(remainingSeconds) {
        val days = remainingSeconds / 86400
        val hours = (remainingSeconds % 86400) / 3600
        val minutes = (remainingSeconds % 3600) / 60
        val seconds = remainingSeconds % 60
        String.format("%02dd : %02dh : %02dm : %02ds", days, hours, minutes, seconds)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.forEach { change ->
                            change.consume()
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // Breathing Ambient Red Glow Behind the Locked Timer
        Box(
            modifier = Modifier
                .size(pulseSize.dp)
                .clip(CircleShape)
                .background(Color(0xFFC0392B).copy(alpha = pulseAlpha * 0.12f))
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Little breathing dot on top
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFC0392B).copy(alpha = pulseAlpha))
                    .border(2.dp, Color(0xFFE74C3C).copy(alpha = pulseAlpha), CircleShape)
            )

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "Focus Session Active".uppercase(),
                color = Color(0xFFC0392B),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.5.sp
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = timeString,
                color = Color.White,
                fontSize = 32.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 2.sp,
                fontFamily = FontFamily.Monospace,
                lineHeight = 42.sp
            )

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "Phone locked until completion".uppercase(),
                color = Color(0xFF52525B),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.8.sp
            )
        }
    }
}

// -----------------------------------------------------------------------------------------------------------
// SCREEN 3 - SESSION COMPLETE SCREEN
// -----------------------------------------------------------------------------------------------------------
@Composable
fun ScreenComplete(
    totalFocusSeconds: Long,
    onDone: () -> Unit
) {
    val durationText = remember(totalFocusSeconds) {
        val days = totalFocusSeconds / 86400
        val hours = (totalFocusSeconds % 86400) / 3600
        val minutes = (totalFocusSeconds % 3600) / 60
        val seconds = totalFocusSeconds % 60

        val sb = StringBuilder()
        if (days > 0) sb.append("${days}d ")
        if (hours > 0 || days > 0) sb.append("${hours}h ")
        if (minutes > 0 || hours > 0 || days > 0) sb.append("${minutes}m ")
        sb.append("${seconds}s")
        sb.toString()
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
        containerColor = Color(0xFF0A0A0A)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(modifier = Modifier.height(12.dp))

            // Central Core Branding and Congratulations
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Large Glowing Shield/Lock Complete Graphic
                Box(
                    modifier = Modifier
                        .size(110.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFC0392B).copy(alpha = 0.15f))
                        .border(2.dp, Color(0xFFC0392B), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Success Lock",
                        tint = Color(0xFFE74C3C),
                        modifier = Modifier.size(54.dp)
                    )
                }

                Spacer(modifier = Modifier.height(40.dp))

                Text(
                    text = "Focus Complete".uppercase(),
                    color = Color.White,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "You focused for $durationText".uppercase(),
                    color = Color(0xFF71717A),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp,
                    textAlign = TextAlign.Center
                )
            }

            // Click Done button to return
            Button(
                onClick = onDone,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFC0392B),
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = "Done".uppercase(),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 2.sp
                )
            }
        }
    }
}
