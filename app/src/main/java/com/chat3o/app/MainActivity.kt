package com.chat3o.app

import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.launch
import java.util.Locale

private val Ink = Color(0xFF212121)
private val Panel = Color(0xFF2F2F2F)
private val PanelSoft = Color(0xFF303030)
private val TextMain = Color(0xFFECECEC)
private val TextMuted = Color(0xFFAAAAAA)
private val Accent = Color(0xFFB7C9FF)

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
    val clipboard = LocalClipboardManager.current
    val prefs = remember {
        val masterKey = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(
            context, "chat3o_secure", masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }
    var apiKey by remember { mutableStateOf(prefs.getString("key", "") ?: "") }
    var model by remember { mutableStateOf(prefs.getString("model", "openai/gpt-oss-120b") ?: "") }
    var showSettings by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("ChatGPT-style. Your Chat3O.") }
    var continuousMode by remember { mutableStateOf(false) }
    var drawerOpen by remember { mutableStateOf(false) }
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
        try { speechLauncher.launch(intent) } catch (_: Exception) { status = "Couldn't start microphone. Check Android speech services and microphone permission." }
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
            } catch (e: Exception) {
                messages.add(ChatMessage("assistant", "I couldn't reach Groq: ${e.message ?: "Unknown error"}. Check your connection, API key and model in Settings."))
                status = "Request failed"
            } finally { busy = false }
        }
    }
    recognizedHandler = { spoken ->
        if (continuousMode) { input = spoken; send() }
        else input = listOf(input, spoken).filter { it.isNotBlank() }.joinToString(" ")
    }
    val drawerState = rememberDrawerState(if (drawerOpen) DrawerValue.Open else DrawerValue.Closed)
    LaunchedEffect(drawerOpen) { if (drawerOpen) drawerState.open() else drawerState.close() }

    MaterialTheme(colorScheme = darkColorScheme(
        primary = Accent, secondary = Accent, background = Ink, surface = Panel,
        onBackground = TextMain, onSurface = TextMain
    )) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet(
                    drawerContainerColor = Color(0xFF171717),
                    drawerContentColor = TextMain,
                    modifier = Modifier.width(300.dp)
                ) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Chat3O", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { drawerOpen = false }) { Icon(Icons.Default.MenuOpen, "Close menu", tint = TextMuted) }
                    }
                    NavigationDrawerItem(
                        icon = { Icon(Icons.Default.Add, null) },
                        label = { Text("New chat") },
                        selected = false,
                        onClick = { messages.clear(); input = ""; status = "New chat"; drawerOpen = false },
                        modifier = Modifier.padding(horizontal = 10.dp),
                        colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent, unselectedTextColor = TextMain, unselectedIconColor = TextMain)
                    )
                    Spacer(Modifier.height(24.dp))
                    Text("YOUR SPACE", color = TextMuted, fontSize = 11.sp, letterSpacing = 1.4.sp, modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp))
                    if (messages.isEmpty()) {
                        Text("Your conversations will appear here.", color = TextMuted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp))
                    } else {
                        Text(messages.firstOrNull { it.role == "user" }?.content?.take(38) ?: "Current conversation",
                            color = TextMain, fontSize = 13.sp, modifier = Modifier.fillMaxWidth().clickable { drawerOpen = false }.padding(horizontal = 22.dp, vertical = 12.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    HorizontalDivider(color = Color(0xFF343434))
                    NavigationDrawerItem(
                        icon = { Icon(Icons.Default.Settings, null) },
                        label = { Text("Settings") },
                        selected = false,
                        onClick = { showSettings = true; drawerOpen = false },
                        modifier = Modifier.padding(10.dp),
                        colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent, unselectedTextColor = TextMain, unselectedIconColor = TextMain)
                    )
                    Text("Chat3O · Personal AI", color = TextMuted, fontSize = 11.sp, modifier = Modifier.padding(start = 22.dp, bottom = 18.dp))
                }
            }
        ) {
            Scaffold(
                containerColor = Ink,
                topBar = {
                    TopAppBar(
                        navigationIcon = { IconButton(onClick = { drawerOpen = true }) { Icon(Icons.Default.Menu, "Open menu", tint = TextMain) } },
                        title = { Text("Chat3O", color = TextMain, fontWeight = FontWeight.SemiBold, fontSize = 19.sp) },
                        actions = {
                            IconButton(onClick = { messages.clear(); input = ""; status = "New chat" }) { Icon(Icons.Default.Create, "New chat", tint = TextMain) }
                            IconButton(onClick = { showSettings = true }) { Icon(Icons.Default.Tune, "Settings", tint = TextMain) }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = Ink)
                    )
                },
                bottomBar = {
                    Column(Modifier.fillMaxWidth().background(Ink).navigationBarsPadding().imePadding().padding(horizontal = 10.dp, vertical = 8.dp)) {
                        Row(
                            Modifier.fillMaxWidth().background(PanelSoft, RoundedCornerShape(28.dp)).padding(start = 16.dp, end = 7.dp, top = 7.dp, bottom = 7.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            BasicTextField(
                                value = input, onValueChange = { input = it },
                                modifier = Modifier.weight(1f).heightIn(min = 42.dp, max = 130.dp).padding(vertical = 11.dp),
                                textStyle = androidx.compose.ui.text.TextStyle(color = TextMain, fontSize = 15.sp, lineHeight = 21.sp),
                                cursorBrush = Brush.linearGradient(listOf(Accent, Color.White)),
                                decorationBox = { inner -> if (input.isEmpty()) Text("Message Chat3O", color = TextMuted, fontSize = 15.sp); inner() }
                            )
                            IconButton(onClick = { startVoice() }) { Icon(Icons.Default.Mic, "Tap to talk", tint = TextMain) }
                            IconButton(onClick = {
                                continuousMode = !continuousMode
                                if (continuousMode) { status = "Voice conversation on"; startVoice() }
                                else status = "Voice conversation stopped"
                            }) { Icon(if (continuousMode) Icons.Default.StopCircle else Icons.Default.GraphicEq, "Continuous voice", tint = if (continuousMode) Accent else TextMain) }
                            IconButton(
                                onClick = { send() },
                                enabled = !busy && input.isNotBlank(),
                                modifier = Modifier.size(40.dp).background(if (!busy && input.isNotBlank()) Color.White else Color(0xFF555555), RoundedCornerShape(50))
                            ) { Icon(Icons.Default.ArrowUpward, "Send", tint = Color(0xFF171717)) }
                        }
                        Text(status, color = TextMuted, fontSize = 10.sp, modifier = Modifier.padding(start = 12.dp, top = 5.dp))
                    }
                }
            ) { padding ->
                if (messages.isEmpty()) {
                    Column(
                        Modifier.fillMaxSize().padding(padding).padding(horizontal = 22.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(Modifier.size(42.dp).background(Color(0xFF343434), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.AutoAwesome, null, tint = TextMain, modifier = Modifier.size(24.dp))
                        }
                        Spacer(Modifier.height(22.dp))
                        Text("What can I help with?", color = TextMain, fontSize = 29.sp, lineHeight = 35.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(25.dp))
                        listOf("Help me debug a Python script", "Review my API security", "Explain an Android build error").forEach { suggestion ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 5.dp).background(Panel, RoundedCornerShape(16.dp))
                                    .clickable { input = suggestion }.padding(horizontal = 15.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.ArrowOutward, null, tint = TextMuted, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(12.dp))
                                Text(suggestion, color = TextMain, fontSize = 13.sp)
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        Modifier.fillMaxSize().padding(padding),
                        contentPadding = PaddingValues(start = 17.dp, end = 17.dp, top = 14.dp, bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(22.dp)
                    ) {
                        items(messages) { msg ->
                            if (msg.role == "user") {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    Surface(color = Color(0xFF303030), shape = RoundedCornerShape(22.dp), modifier = Modifier.widthIn(max = 310.dp)) {
                                        Text(msg.content, Modifier.padding(horizontal = 16.dp, vertical = 11.dp), color = TextMain, fontSize = 15.sp, lineHeight = 22.sp)
                                    }
                                }
                            } else {
                                Column(Modifier.fillMaxWidth()) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.size(27.dp).background(Color(0xFF343434), RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
                                            Icon(Icons.Default.AutoAwesome, null, tint = TextMain, modifier = Modifier.size(16.dp))
                                        }
                                        Spacer(Modifier.width(9.dp))
                                        Text("Chat3O", color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                    Spacer(Modifier.height(9.dp))
                                    MarkdownMessage(msg.content)
                                    Row(Modifier.padding(top = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(onClick = { clipboard.setText(AnnotatedString(msg.content)) }, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.ContentCopy, "Copy response", tint = TextMuted, modifier = Modifier.size(17.dp)) }
                                        IconButton(onClick = { onSpeak(msg.content) { } }, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.VolumeUp, "Read aloud", tint = TextMuted, modifier = Modifier.size(18.dp)) }
                                    }
                                }
                            }
                        }
                        if (busy) item {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(Modifier.size(16.dp), color = Accent, strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Text("Thinking", color = TextMuted, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }
    }
    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false }, containerColor = Panel,
            title = { Text("Groq settings", color = TextMain) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("API KEY", color = Accent, fontSize = 11.sp)
                    OutlinedTextField(value = apiKey, onValueChange = { apiKey = it }, label = { Text("Groq API key") }, singleLine = true)
                    Text("CHAT MODEL ID", color = Accent, fontSize = 11.sp)
                    OutlinedTextField(value = model, onValueChange = { model = it }, label = { Text("openai/gpt-oss-120b") }, singleLine = true)
                    Text("Saved only on this device. Never share your key or commit it to GitHub.", color = TextMuted, fontSize = 11.sp)
                }
            },
            confirmButton = { TextButton(onClick = { prefs.edit().putString("key", apiKey.trim()).putString("model", model.trim()).apply(); showSettings = false; status = "Settings saved" }) { Text("Save", color = Accent) } },
            dismissButton = { TextButton(onClick = { showSettings = false }) { Text("Cancel", color = TextMuted) } }
        )
    }
}

@Composable
private fun MarkdownMessage(content: String) {
    val lines = content.split("\n")
    var inCode = false
    val code = StringBuilder()
    val clipboard = LocalClipboardManager.current
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        lines.forEach { line ->
            if (line.trimStart().startsWith("```")) {
                if (!inCode) { inCode = true; code.clear() }
                else {
                    Surface(color = Color(0xFF171717), shape = RoundedCornerShape(12.dp)) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("CODE", color = TextMuted, fontSize = 10.sp, letterSpacing = 1.sp)
                                Spacer(Modifier.weight(1f))
                                TextButton(onClick = { clipboard.setText(AnnotatedString(code.toString().trimEnd())) }) { Text("Copy", color = Accent, fontSize = 11.sp) }
                            }
                            SelectionContainer {
                                Text(code.toString().trimEnd(), color = Color(0xFFE0E0E0), fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 18.sp)
                            }
                        }
                    }
                    inCode = false
                }
            } else if (inCode) {
                code.append(line).append('\n')
            } else if (line.isBlank()) {
                Spacer(Modifier.height(3.dp))
            } else {
                val heading = line.startsWith("#")
                val clean = line.replace(Regex("^#{1,6}\\s*"), "")
                val bullet = clean.startsWith("- ") || clean.startsWith("* ")
                val numbered = clean.matches(Regex("^\\d+\\.\\s+.*"))
                val display = when {
                    bullet -> "•  " + clean.drop(2)
                    numbered -> clean
                    else -> clean
                }
                SelectionContainer {
                    Text(
                        inlineMarkdown(display),
                        color = TextMain,
                        fontSize = if (heading) 18.sp else 14.sp,
                        lineHeight = if (heading) 25.sp else 22.sp,
                        fontWeight = if (heading) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }
        if (inCode && code.isNotEmpty()) {
            Surface(color = Color(0xFF171717), shape = RoundedCornerShape(12.dp)) {
                Text(code.toString().trimEnd(), Modifier.fillMaxWidth().padding(12.dp), color = TextMain, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
            }
        }
    }
}

private fun inlineMarkdown(source: String): AnnotatedString {
    val pattern = Regex("(\\*\\*[^*]+\\*\\*|`[^`]+`)")
    return androidx.compose.ui.text.buildAnnotatedString {
        var cursor = 0
        pattern.findAll(source).forEach { match ->
            append(source.substring(cursor, match.range.first))
            val token = match.value
            if (token.startsWith("**")) {
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                append(token.removePrefix("**").removeSuffix("**"))
                pop()
            } else {
                pushStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = Color(0xFF383838)))
                append(token.removePrefix("`").removeSuffix("`"))
                pop()
            }
            cursor = match.range.last + 1
        }
        append(source.substring(cursor))
    }
}
