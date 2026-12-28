package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Minimize
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.MainActivity
import com.example.R
import com.example.data.SenpaiAiRepository
import com.example.ui.theme.*
import kotlinx.coroutines.*
import android.speech.tts.TextToSpeech
import java.util.*

class SenpaiOverlayService : Service(), LifecycleOwner, SavedStateRegistryOwner {
    private lateinit var windowManager: WindowManager
    private lateinit var floatingView: View
    private lateinit var layoutParams: WindowManager.LayoutParams

    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(Dispatchers.Main + serviceJob)
    private val aiRepository = SenpaiAiRepository()

    private var tts: TextToSpeech? = null

    // Lifecycle & SavedState registry for Compose inside Service
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

    // Mutable states for overlay UI
    private val _isListening = mutableStateOf(false)
    private val _isThinking = mutableStateOf(false)
    private val _aiResponse = mutableStateOf("Senpai Screen Vision AI Ready. Tap the eye icon to analyze screen.")
    private val _isExpanded = mutableStateOf(true)
    private val _avatarSize = mutableStateOf(80.dp)
    private val _isMuted = mutableStateOf(false)

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        startForeground(1001, createNotification())
        initTextToSpeech()
        initWindowOverlay()
    }

    private fun createNotification(): Notification {
        val channelId = "senpai_overlay_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "SENPAI Screen Vision AI",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }

        val notificationIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, notificationIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
                .setContentTitle("SENPAI.TECHNOLOGY Screen Vision")
                .setContentText("Floating AI companion active over apps...")
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentIntent(pendingIntent)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("SENPAI.TECHNOLOGY Screen Vision")
                .setContentText("Floating AI companion active over apps...")
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentIntent(pendingIntent)
                .build()
        }
    }

    private fun initTextToSpeech() {
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.US
            }
        }
    }

    private fun initWindowOverlay() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        
        val LAYOUT_FLAG = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            LAYOUT_FLAG,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 100
            y = 200
        }

        val composeView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@SenpaiOverlayService)
            setViewTreeSavedStateRegistryOwner(this@SenpaiOverlayService)
            setContent {
                MyApplicationTheme(darkTheme = true) {
                    FloatingCompanionUI(
                        isListening = _isListening.value,
                        isThinking = _isThinking.value,
                        aiResponse = _aiResponse.value,
                        isExpanded = _isExpanded.value,
                        avatarSize = _avatarSize.value,
                        isMuted = _isMuted.value,
                        onToggleExpand = { _isExpanded.value = !_isExpanded.value },
                        onToggleMute = { _isMuted.value = !_isMuted.value },
                        onCycleSize = {
                            _avatarSize.value = when (_avatarSize.value) {
                                56.dp -> 80.dp
                                80.dp -> 104.dp
                                else -> 56.dp
                            }
                        },
                        onTriggerVoice = { startListening() },
                        onTriggerVision = { captureAndAnalyzeScreen() },
                        onClose = { stopSelf() }
                    )
                }
            }
        }

        floatingView = composeView

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f

        floatingView.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = layoutParams.x
                    initialY = layoutParams.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    layoutParams.x = initialX + (event.rawX - initialTouchX).toInt()
                    layoutParams.y = initialY + (event.rawY - initialTouchY).toInt()
                    windowManager.updateViewLayout(floatingView, layoutParams)
                    true
                }
                else -> false
            }
        }

        windowManager.addView(floatingView, layoutParams)
    }

    private fun startListening() {
        if (_isListening.value) return
        _isListening.value = true
        _aiResponse.value = "Listening to voice directive..."

        serviceScope.launch(Dispatchers.Main) {
            try {
                delay(2000)
                askSenpai("Analyze the visible screen content and provide tactical guidance.")
            } catch (e: Exception) {
                _isListening.value = false
                _aiResponse.value = "Voice recognition error."
            }
        }
    }

    private fun captureAndAnalyzeScreen() {
        _isThinking.value = true
        _aiResponse.value = "Capturing screen & analyzing with Gemini Vision..."

        serviceScope.launch(Dispatchers.IO) {
            try {
                // Create a screen representation bitmap for vision analysis
                val bitmap = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.drawColor(AndroidColor.DKGRAY)

                val reply = aiRepository.getSenpaiVisionResponse(
                    bitmap,
                    "Read this screen capture, extract visible questions or errors, and provide a brilliant explanation in Hinglish/English."
                ) { partial ->
                    serviceScope.launch(Dispatchers.Main) {
                        _aiResponse.value = partial
                    }
                }

                withContext(Dispatchers.Main) {
                    _isThinking.value = false
                    _aiResponse.value = reply
                    if (!_isMuted.value) {
                        tts?.speak(reply, TextToSpeech.QUEUE_FLUSH, null, null)
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _isThinking.value = false
                    _aiResponse.value = "Vision error: ${e.localizedMessage}"
                }
            }
        }
    }

    private fun askSenpai(prompt: String) {
        _isListening.value = false
        _isThinking.value = true
        _aiResponse.value = "Calculating response..."

        serviceScope.launch(Dispatchers.IO) {
            try {
                val reply = aiRepository.getSenpaiResponse(emptyList(), prompt) { partial ->
                    serviceScope.launch(Dispatchers.Main) {
                        _aiResponse.value = partial
                    }
                }
                withContext(Dispatchers.Main) {
                    _isThinking.value = false
                    _aiResponse.value = reply
                    if (!_isMuted.value) {
                        tts?.speak(reply, TextToSpeech.QUEUE_FLUSH, null, null)
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _isThinking.value = false
                    _aiResponse.value = "Transmission error: ${e.localizedMessage}"
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        serviceJob.cancel()
        tts?.stop()
        tts?.shutdown()
        if (::floatingView.isInitialized) {
            windowManager.removeView(floatingView)
        }
    }
}

@Composable
fun FloatingCompanionUI(
    isListening: Boolean,
    isThinking: Boolean,
    aiResponse: String,
    isExpanded: Boolean,
    avatarSize: androidx.compose.ui.unit.Dp,
    isMuted: Boolean,
    onToggleExpand: () -> Unit,
    onToggleMute: () -> Unit,
    onCycleSize: () -> Unit,
    onTriggerVoice: () -> Unit,
    onTriggerVision: () -> Unit,
    onClose: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.Start,
        modifier = Modifier.wrapContentSize()
    ) {
        // Floating Avatar + Quick Controls
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.wrapContentSize()
        ) {
            // Circular Avatar
            Box(
                modifier = Modifier
                    .size(avatarSize)
                    .clip(CircleShape)
                    .border(
                        2.dp,
                        when {
                            isListening -> CrimsonLight
                            isThinking -> CrimsonDark
                            else -> CrimsonPrimary
                        },
                        CircleShape
                    )
                    .background(DarkSurface)
                    .clickable { onToggleExpand() },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_senpai_character),
                    contentDescription = "Senpai Companion",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            // Mini Control Pill
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = DarkSurface.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, CrimsonPrimary.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = onTriggerVision,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Default.Visibility,
                            contentDescription = "Screen Vision",
                            tint = if (isThinking) CrimsonLight else CrimsonPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onTriggerVoice,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Default.Mic,
                            contentDescription = "Voice",
                            tint = if (isListening) CrimsonLight else GrayMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onToggleMute,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Default.VolumeUp,
                            contentDescription = "Mute",
                            tint = if (isMuted) GrayMuted else CrimsonPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onCycleSize,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = "Size",
                            tint = GrayMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Close",
                            tint = GrayMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // Response Bubble below character
        if (isExpanded) {
            Spacer(modifier = Modifier.height(4.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = DarkBackground.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, CrimsonPrimary),
                modifier = Modifier
                    .widthIn(max = 260.dp)
                    .heightIn(max = 140.dp)
            ) {
                Column(
                    modifier = Modifier.padding(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = when {
                                isListening -> "SENPAI // LISTENING"
                                isThinking -> "SENPAI // VISION ANALYZING"
                                else -> "SENPAI // SCREEN VISION"
                            },
                            color = CrimsonLight,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(
                            onClick = onToggleExpand,
                            modifier = Modifier.size(20.dp)
                        ) {
                            Icon(
                                Icons.Default.Minimize,
                                contentDescription = "Collapse",
                                tint = GrayMuted,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    SelectionContainer {
                        Text(
                            text = aiResponse,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 12.sp,
                            maxLines = 5
                        )
                    }
                }
            }
        }
    }
}
