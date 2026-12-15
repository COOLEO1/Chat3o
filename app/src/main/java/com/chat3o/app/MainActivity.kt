package com.chat3o.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.RecognitionListener
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.launch
import java.util.Locale

private val Ink = Color(0xFF080B14)
private val Panel = Color(0xFF121827)
private val Cyan = Color(0xFF39D8F2)
private val Violet = Color(0xFF9874FF)

data class ChatMessage(val role: String, val content: String)

class MainActivity : ComponentActivity() {
    private var tts: TextToSpeech? = null
    private var speechFinished: (() -> Unit)? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this) { status -> if (status == TextToSpeech.SUCCESS) tts?.language = Locale.US }
        tts?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onError(utteranceId: String?) { runOnUiThread { speechFinished?.invoke(); speechFinished = null } }
            override fun onDone(utteranceId: String?) { runOnUiThread { speechFinished?.invoke(); speechFinished = null } }
        })
        setContent { Chat3OApp(onSpeak = { text, done ->
            speechFinished = done
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "chat3o")
                ?: run { speechFinished?.invoke(); speechFinished = null }
        }) }
    }
    override fun onDestroy() { speechFinished = null; tts?.stop(); tts?.shutdown(); super.onDestroy() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Chat3OApp(onSpeak: (String, () -> Unit) -> Unit) {
    val context = LocalContext.current
    val prefs = remember {
        val masterKey = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(
            context, "chat3o_secure", masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }
    var apiKey by remember { mutableStateOf(prefs.getString("key", "") ?: "") }
    var model by remember { mutableStateOf(prefs.getString("model", "llama-3.3-70b-versatile") ?: "") }
    var showSettings by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Ready when you are") }
    var continuousMode by remember { mutableStateOf(false) }
    val messages = remember { mutableStateListOf<ChatMessage>() }
    val scope = rememberCoroutineScope()
    var recognizedHandler by remember { mutableStateOf<(String) -> Unit>({ input = it }) }
    val speechLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) recognizedHandler(spoken)
    }
    fun startVoice() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) { status = "Speech recognition is unavailable on this device"; return }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to Chat3O")
        }
        speechLauncher.launch(intent)
    }
    fun send() {
        val prompt = input.trim()
        if (prompt.isEmpty() || busy) return
        if (apiKey.isBlank() || model.isBlank()) { showSettings = true; status = "Add your Groq API key and model in Settings"; return }
        input = ""
        messages.add(ChatMessage("user", prompt))
        busy = true
        status = "Chat3O is thinking…"
        scope.launch {
            try {
                val answer = GroqClient(apiKey, model).reply(messages.toList())
                messages.add(ChatMessage("assistant", answer))
                status = if (continuousMode) "Speaking… then listening again" else "Response complete"
                if (continuousMode) onSpeak(answer) { if (continuousMode) startVoice() }
            } catch (e: Exception) { messages.add(ChatMessage("assistant", "I couldn't reach Groq: ${e.message ?: "Unknown error"}. Check your connection, API key and model in Settings.")); status = "Request failed" }
            finally { busy = false }
        }
    }
    recognizedHandler = { spoken ->
        if (continuousMode) { input = spoken; send() }
        else input = listOf(input, spoken).filter { it.isNotBlank() }.joinToString(" ")
    }
    MaterialTheme(colorScheme = darkColorScheme(primary = Cyan, secondary = Violet, background = Ink, surface = Panel)) {
        Scaffold(containerColor = Ink, topBar = {
            TopAppBar(
                title = { Column { Text("Chat3O", fontWeight = FontWeight.Bold, fontSize = 21.sp); Text("YOUR PERSONAL AI", color = Color(0xFF8D9AAF), fontSize = 9.sp, letterSpacing = 2.sp) } },
                actions = { IconButton(onClick = { showSettings = true }) { Icon(Icons.Default.Settings, "Settings", tint = Color.White) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Ink, titleContentColor = Color.White)
            )
        }, bottomBar = {
            Column(Modifier.background(Ink).navigationBarsPadding().imePadding().padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(24.dp)).padding(horizontal = 14.dp, vertical = 10.dp)) {
                    BasicTextField(value = input, onValueChange = { input = it }, modifier = Modifier.weight(1f).heightIn(min = 28.dp, max = 110.dp), textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 15.sp), cursorBrush = Brush.linearGradient(listOf(Cyan, Violet)), decorationBox = { inner -> if (input.isEmpty()) Text("Message Chat3O…", color = Color(0xFF78849A)); inner() })
                    IconButton(onClick = { startVoice() }) { Icon(Icons.Default.Mic, "Tap to talk", tint = Cyan) }
                    IconButton(onClick = {
                        continuousMode = !continuousMode
                        if (continuousMode) { status = "Continuous voice started"; startVoice() }
                        else status = "Continuous voice stopped"
                    }) { Icon(if (continuousMode) Icons.Default.StopCircle else Icons.Default.GraphicEq, "Continuous voice", tint = if (continuousMode) Violet else Cyan) }
                    IconButton(onClick = { send() }, enabled = !busy && input.isNotBlank()) { Icon(Icons.Default.Send, "Send", tint = if (input.isNotBlank()) Violet else Color.Gray) }
                }
                Text(status, color = Color(0xFF68758B), fontSize = 10.sp, modifier = Modifier.padding(start = 12.dp, top = 6.dp))
            }
        }) { padding ->
            if (messages.isEmpty()) {
                Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 22.dp), verticalArrangement = Arrangement.Center) {
                    Box(Modifier.size(62.dp).background(Brush.linearGradient(listOf(Cyan, Violet)), RoundedCornerShape(22.dp)), contentAlignment = Alignment.Center) { Icon(Icons.Default.AutoAwesome, null, tint = Ink, modifier = Modifier.size(32.dp)) }
                    Spacer(Modifier.height(24.dp))
                    Text("Think. Build.\nBreak limits.", color = Color.White, fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    Text("Your coding partner, security research companion and technical assistant.", color = Color(0xFF9AA8BC), fontSize = 15.sp, lineHeight = 23.sp)
                    Spacer(Modifier.height(28.dp))
                    listOf("Help me debug a Python script", "Review this API for security issues", "Explain an Android build error").forEach { suggestion ->
                        TextButton(onClick = { input = suggestion }) { Text("↗  $suggestion", color = Cyan) }
                    }
                }
            } else {
                LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 14.dp), contentPadding = PaddingValues(vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(messages) { msg ->
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = if (msg.role == "user") Alignment.End else Alignment.Start) {
                            Text(if (msg.role == "user") "YOU" else "CHAT3O", color = if (msg.role == "user") Violet else Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                            Spacer(Modifier.height(5.dp))
                            Row(Modifier.fillMaxWidth(if (msg.role == "user") .88f else 1f), verticalAlignment = Alignment.Top) {
                                Surface(color = if (msg.role == "user") Color(0xFF25203B) else Panel, shape = RoundedCornerShape(16.dp)) {
                                    Text(msg.content, Modifier.padding(14.dp), color = Color(0xFFE7ECF5), fontSize = 14.sp, lineHeight = 21.sp)
                                }
                                if (msg.role == "assistant") IconButton(onClick = { onSpeak(msg.content) { } }) { Icon(Icons.Default.VolumeUp, "Read aloud", tint = Cyan) }
                            }
                        }
                    }
                    if (busy) item { Text("Chat3O is thinking…", color = Cyan, fontSize = 12.sp) }
                }
            }
        }
    }
    if (showSettings) {
        AlertDialog(onDismissRequest = { showSettings = false }, containerColor = Panel, title = { Text("Groq settings", color = Color.White) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("API KEY", color = Cyan, fontSize = 11.sp)
                OutlinedTextField(value = apiKey, onValueChange = { apiKey = it }, label = { Text("Groq API key") }, singleLine = true)
                Text("CHAT MODEL ID", color = Cyan, fontSize = 11.sp)
                OutlinedTextField(value = model, onValueChange = { model = it }, label = { Text("e.g. llama-3.3-70b-versatile") }, singleLine = true)
                Text("Saved only on this device. Never share your key or commit it to GitHub.", color = Color(0xFF9AA8BC), fontSize = 11.sp)
            }
        }, confirmButton = { TextButton(onClick = { prefs.edit().putString("key", apiKey.trim()).putString("model", model.trim()).apply(); showSettings = false; status = "Settings saved on this device" }) { Text("Save", color = Cyan) } }, dismissButton = { TextButton(onClick = { showSettings = false }) { Text("Cancel", color = Color.LightGray) } })
    }
}
