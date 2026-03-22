package com.example.studymate

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.CircularProgressIndicator
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import java.net.URLEncoder

// ── COLORS ────────────────────────────────────────────────────────────────────
val DarkBlue   = Color(0xFF0D47A1)
val LightBlue  = Color(0xFFE3F2FD)
val AccentBlue = Color(0xFF1565C0)
val White      = Color(0xFFFFFFFF)
val LightGray  = Color(0xFFF5F5F5)

// ══════════════════════════════════════════════════════════════════════════════
// PHASE 3 — ZENQUOTES API
// ══════════════════════════════════════════════════════════════════════════════
data class Quote(val q: String, val a: String)

interface QuoteApiService {
    @GET("api/random")
    suspend fun getRandomQuote(): List<Quote>
}

object QuoteRetrofit {
    val api: QuoteApiService by lazy {
        Retrofit.Builder()
            .baseUrl("https://zenquotes.io/")
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(QuoteApiService::class.java)
    }
}

// ══════════════════════════════════════════════════════════════════════════════
// PHASE 4 — FREE DICTIONARY API
// ══════════════════════════════════════════════════════════════════════════════
data class DictionaryResponse(val word: String, val meanings: List<Meaning>)
data class Meaning(val partOfSpeech: String, val definitions: List<Definition>)
data class Definition(val definition: String)

interface DictionaryApiService {
    @GET("api/v2/entries/en/{word}")
    suspend fun getWordMeaning(@Path("word") word: String): List<DictionaryResponse>
}

object DictionaryRetrofit {
    val api: DictionaryApiService by lazy {
        Retrofit.Builder()
            .baseUrl("https://api.dictionaryapi.dev/")
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(DictionaryApiService::class.java)
    }
}

val dailyWords = listOf(
    "perseverance", "diligence", "ambition", "resilience",
    "curiosity", "integrity", "discipline", "motivation",
    "innovation", "dedication", "excellence", "wisdom"
)

fun getTodaysWord(): String {
    val dayOfYear = java.util.Calendar.getInstance()
        .get(java.util.Calendar.DAY_OF_YEAR)
    return dailyWords[dayOfYear % dailyWords.size]
}

// ══════════════════════════════════════════════════════════════════════════════
// PHASE 5 — SHARED PREFERENCES STORAGE
// ══════════════════════════════════════════════════════════════════════════════
object TaskStorage {
    private const val PREF_NAME = "studymate_prefs"
    private const val KEY_TASKS = "tasks"

    fun saveTasks(context: Context, tasks: List<String>) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_TASKS, Gson().toJson(tasks)).apply()
    }

    fun loadTasks(context: Context): MutableList<String> {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val json  = prefs.getString(KEY_TASKS, null) ?: return mutableListOf()
        val type  = object : TypeToken<MutableList<String>>() {}.type
        return Gson().fromJson(json, type)
    }
}

// ══════════════════════════════════════════════════════════════════════════════
// PHASE 6 — WIKIPEDIA SEARCH (OkHttp Direct — 100% Fixed ✅)
// ══════════════════════════════════════════════════════════════════════════════
suspend fun searchWikipedia(query: String): Pair<String, String> {
    return withContext(Dispatchers.IO) {
        try {
            val client = OkHttpClient()

            suspend fun fetchExtract(titleEncoded: String): Pair<String, String>? {
                val extractUrl = "https://en.wikipedia.org/w/api.php" +
                        "?action=query&prop=extracts&exintro=true" +
                        "&explaintext=true&format=json&redirects=1" +
                        "&titles=$titleEncoded"

                val extractBody = client.newCall(
                    Request.Builder()
                        .url(extractUrl)
                        .header("User-Agent", "StudyMate-Android-App/1.0")
                        .build()
                ).execute().body?.string() ?: return null

                val pageObj = JsonParser.parseString(extractBody)
                    .asJsonObject
                    .getAsJsonObject("query")
                    ?.getAsJsonObject("pages")
                    ?.entrySet()
                    ?.firstOrNull()
                    ?.value?.asJsonObject

                val title   = pageObj?.get("title")?.asString ?: return null
                val extract = pageObj?.get("extract")?.asString?.trim() ?: return null
                return Pair(title, extract)
            }

            fun searchTitles(searchQuery: String, limit: Int = 3): List<String> {
                val encoded = URLEncoder.encode(searchQuery.trim(), "UTF-8")
                val searchUrl = "https://en.wikipedia.org/w/api.php" +
                        "?action=query&list=search&srsearch=$encoded" +
                        "&format=json&srlimit=$limit"

                val body = client.newCall(
                    Request.Builder()
                        .url(searchUrl)
                        .header("User-Agent", "StudyMate-Android-App/1.0")
                        .build()
                ).execute().body?.string() ?: return emptyList()

                val items = JsonParser.parseString(body)
                    .asJsonObject
                    .getAsJsonObject("query")
                    ?.getAsJsonArray("search")
                    ?: return emptyList()

                return (0 until items.size()).map {
                    items[it].asJsonObject.get("title").asString
                }
            }

            // Step 1 — Search and get top 3 titles
            val titles = searchTitles(query, 3)

            if (titles.isEmpty()) {
                return@withContext Pair(
                    "Not Found",
                    "No article found for \"$query\".\nTry: Python programming, Android, Space"
                )
            }

            // Step 2 — Try each title, skip disambiguation pages
            for (title in titles) {
                val encoded = URLEncoder.encode(title, "UTF-8")
                val result  = fetchExtract(encoded) ?: continue
                val extract = result.second

                // Skip disambiguation pages
                if (extract.contains("may refer to", ignoreCase = true) ||
                    extract.contains("refer to:", ignoreCase = true) ||
                    extract.length < 100) {
                    continue
                }

                // Found a good article!
                return@withContext Pair(result.first, extract.take(900))
            }

            // Step 3 — If all results were disambiguation, try adding context
            val betterTitles = searchTitles("$query overview", 2)
            for (title in betterTitles) {
                val encoded = URLEncoder.encode(title, "UTF-8")
                val result  = fetchExtract(encoded) ?: continue
                val extract = result.second
                if (!extract.contains("may refer to", ignoreCase = true) &&
                    extract.length > 100) {
                    return@withContext Pair(result.first, extract.take(900))
                }
            }

            Pair(
                "Not Found",
                "Could not find a specific article for \"$query\".\nTry being more specific, e.g. \"Python programming language\""
            )

        } catch (e: Exception) {
            Pair("Error", "Something went wrong: ${e.message}")
        }
    }
}

// ══════════════════════════════════════════════════════════════════════════════
// PHASE 7 — OPEN TRIVIA DB API
// ══════════════════════════════════════════════════════════════════════════════
data class TriviaResponse(val response_code: Int, val results: List<TriviaQuestion>)
data class TriviaQuestion(
    val question: String,
    val correct_answer: String,
    val incorrect_answers: List<String>,
    val difficulty: String,
    val category: String
)

interface TriviaApiService {
    @GET("api.php?amount=5&type=multiple")
    suspend fun getQuestions(): TriviaResponse
}

object TriviaRetrofit {
    val api: TriviaApiService by lazy {
        Retrofit.Builder()
            .baseUrl("https://opentdb.com/")
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(TriviaApiService::class.java)
    }
}

fun String.decodeHtml(): String {
    return this
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#039;", "'")
        .replace("&ldquo;", "\"")
        .replace("&rdquo;", "\"")
}

// ══════════════════════════════════════════════════════════════════════════════
// MAIN ACTIVITY
// ══════════════════════════════════════════════════════════════════════════════
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { StudyMateApp() }
    }
}
// ── MAIN APP ──────────────────────────────────────────────────────────────────
@Composable
fun StudyMateApp() {
    var selectedTab by remember { mutableStateOf(0) }
    Scaffold(
        topBar    = { StudyMateTopBar() },
        bottomBar = { StudyMateBottomBar(selectedTab) { selectedTab = it } },
        containerColor = LightGray
    ) { paddingValues ->
        Box(modifier = Modifier.padding(paddingValues)) {
            when (selectedTab) {
                0 -> HomeScreen(onTabSelected = { selectedTab = it })
                1 -> TimerScreen()
                2 -> TodoScreen()
                3 -> SearchScreen()
                4 -> QuizScreen()
            }
        }
    }
}

// ── TOP BAR ───────────────────────────────────────────────────────────────────
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudyMateTopBar() {
    TopAppBar(
        title = {
            Text(
                text       = "📚 StudyMate",
                fontWeight = FontWeight.Bold,
                fontSize   = 20.sp,
                color      = White
            )
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBlue)
    )
}

// ── BOTTOM NAV ────────────────────────────────────────────────────────────────
@Composable
fun StudyMateBottomBar(selectedTab: Int, onTabSelected: (Int) -> Unit) {
    NavigationBar(containerColor = DarkBlue) {
        NavigationBarItem(
            selected = selectedTab == 0,
            onClick  = { onTabSelected(0) },
            icon     = { Text("🏠", fontSize = 16.sp) },
            label    = { Text("Home",   color = White, fontSize = 9.sp) },
            colors   = NavigationBarItemDefaults.colors(indicatorColor = AccentBlue)
        )
        NavigationBarItem(
            selected = selectedTab == 1,
            onClick  = { onTabSelected(1) },
            icon     = { Text("⏱️", fontSize = 16.sp) },
            label    = { Text("Timer",  color = White, fontSize = 9.sp) },
            colors   = NavigationBarItemDefaults.colors(indicatorColor = AccentBlue)
        )
        NavigationBarItem(
            selected = selectedTab == 2,
            onClick  = { onTabSelected(2) },
            icon     = { Text("✅", fontSize = 16.sp) },
            label    = { Text("To-Do",  color = White, fontSize = 9.sp) },
            colors   = NavigationBarItemDefaults.colors(indicatorColor = AccentBlue)
        )
        NavigationBarItem(
            selected = selectedTab == 3,
            onClick  = { onTabSelected(3) },
            icon     = { Text("🔍", fontSize = 16.sp) },
            label    = { Text("Search", color = White, fontSize = 9.sp) },
            colors   = NavigationBarItemDefaults.colors(indicatorColor = AccentBlue)
        )
        NavigationBarItem(
            selected = selectedTab == 4,
            onClick  = { onTabSelected(4) },
            icon     = { Text("🧠", fontSize = 16.sp) },
            label    = { Text("Quiz",   color = White, fontSize = 9.sp) },
            colors   = NavigationBarItemDefaults.colors(indicatorColor = AccentBlue)
        )
    }
}

// ══════════════════════════════════════════════════════════════════════════════
// HOME SCREEN
// ══════════════════════════════════════════════════════════════════════════════
@Composable
fun HomeScreen(onTabSelected: (Int) -> Unit = {}) {
    var quoteText        by remember { mutableStateOf("Loading quote...") }
    var quoteAuthor      by remember { mutableStateOf("") }
    var wordOfDay        by remember { mutableStateOf(getTodaysWord()) }
    var wordMeaning      by remember { mutableStateOf("Loading meaning...") }
    var wordPartOfSpeech by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        try {
            val result = QuoteRetrofit.api.getRandomQuote()
            if (result.isNotEmpty()) {
                quoteText   = result[0].q
                quoteAuthor = result[0].a
            }
        } catch (e: Exception) {
            quoteText   = "The best way to learn is to build."
            quoteAuthor = "StudyMate"
        }
    }

    LaunchedEffect(wordOfDay) {
        try {
            val result = DictionaryRetrofit.api.getWordMeaning(wordOfDay)
            if (result.isNotEmpty()) {
                val meaning      = result[0].meanings.firstOrNull()
                wordPartOfSpeech = meaning?.partOfSpeech ?: ""
                wordMeaning      = meaning?.definitions?.firstOrNull()?.definition
                    ?: "No definition found."
            }
        } catch (e: Exception) {
            wordMeaning = "Continued effort despite difficulty or delay."
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape    = RoundedCornerShape(16.dp),
            colors   = CardDefaults.cardColors(containerColor = DarkBlue)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text       = "Welcome back, Rahul! 👋",
                    fontSize   = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color      = White
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text     = "Ready to study today?",
                    fontSize = 13.sp,
                    color    = Color(0xFFBBDEFB)
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape    = RoundedCornerShape(16.dp),
            colors   = CardDefaults.cardColors(containerColor = White)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text       = "💬 Quote of the Day",
                    fontSize   = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color      = DarkBlue
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text       = "\"$quoteText\"",
                    fontSize   = 13.sp,
                    color      = Color(0xFF333333),
                    lineHeight = 20.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                if (quoteAuthor.isNotEmpty()) {
                    Text(
                        text     = "— $quoteAuthor",
                        fontSize = 11.sp,
                        color    = Color(0xFF888888)
                    )
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape    = RoundedCornerShape(16.dp),
            colors   = CardDefaults.cardColors(containerColor = LightBlue)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    modifier              = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment     = Alignment.CenterVertically
                ) {
                    Text(
                        text       = "📖 Word of the Day",
                        fontSize   = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color      = DarkBlue
                    )
                    if (wordPartOfSpeech.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = DarkBlue
                        ) {
                            Text(
                                text     = wordPartOfSpeech,
                                fontSize = 10.sp,
                                color    = White,
                                modifier = Modifier.padding(
                                    horizontal = 8.dp, vertical = 3.dp
                                )
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text       = wordOfDay.replaceFirstChar { it.uppercase() },
                    fontSize   = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color      = DarkBlue
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text       = wordMeaning,
                    fontSize   = 12.sp,
                    color      = Color(0xFF444444),
                    lineHeight = 18.sp
                )
            }
        }

        Text(
            text       = "Quick Actions",
            fontSize   = 14.sp,
            fontWeight = FontWeight.Bold,
            color      = DarkBlue
        )
        Row(
            modifier              = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            QuickActionCard("⏱️", "Timer", Modifier.weight(1f)) { onTabSelected(1) }
            QuickActionCard("✅", "To-Do", Modifier.weight(1f)) { onTabSelected(2) }
            QuickActionCard("🧠", "Quiz",  Modifier.weight(1f)) { onTabSelected(4) }
        }
    }
}

// ── QUICK ACTION CARD ─────────────────────────────────────────────────────────
@Composable
fun QuickActionCard(
    icon: String,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {}
) {
    Card(
        modifier = modifier,
        shape    = RoundedCornerShape(12.dp),
        colors   = CardDefaults.cardColors(containerColor = White),
        onClick  = onClick
    ) {
        Column(
            modifier            = Modifier.padding(16.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = icon, fontSize = 24.sp)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text       = label,
                fontSize   = 12.sp,
                fontWeight = FontWeight.Medium,
                color      = DarkBlue
            )
        }
    }
}

// ══════════════════════════════════════════════════════════════════════════════
// TIMER SCREEN
// ══════════════════════════════════════════════════════════════════════════════
@Composable
fun TimerScreen() {
    var timeLeft  by remember { mutableStateOf(25 * 60) }
    var isRunning by remember { mutableStateOf(false) }
    val minutes   = timeLeft / 60
    val seconds   = timeLeft % 60

    LaunchedEffect(isRunning) {
        while (isRunning && timeLeft > 0) {
            kotlinx.coroutines.delay(1000L)
            timeLeft--
        }
        if (timeLeft == 0) isRunning = false
    }

    Column(
        modifier            = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text       = "⏱️ Study Timer",
            fontSize   = 22.sp,
            fontWeight = FontWeight.Bold,
            color      = DarkBlue
        )
        Spacer(modifier = Modifier.height(32.dp))
        Box(
            modifier         = Modifier
                .size(200.dp)
                .background(DarkBlue, RoundedCornerShape(100.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text       = String.format("%02d:%02d", minutes, seconds),
                fontSize   = 40.sp,
                fontWeight = FontWeight.Bold,
                color      = White
            )
        }
        Spacer(modifier = Modifier.height(32.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button(
                onClick = { isRunning = !isRunning },
                colors  = ButtonDefaults.buttonColors(containerColor = DarkBlue),
                shape   = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text       = if (isRunning) "Pause" else "Start",
                    color      = White,
                    fontWeight = FontWeight.Bold
                )
            }
            OutlinedButton(
                onClick = { isRunning = false; timeLeft = 25 * 60 },
                shape   = RoundedCornerShape(12.dp)
            ) {
                Text("Reset", color = DarkBlue, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text     = "Pomodoro — 25 min focused session",
            fontSize = 12.sp,
            color    = Color(0xFF888888)
        )
    }
}

// ══════════════════════════════════════════════════════════════════════════════
// TODO SCREEN
// ══════════════════════════════════════════════════════════════════════════════
@Composable
fun TodoScreen() {
    val context  = LocalContext.current
    val tasks    = remember {
        mutableStateListOf<String>().also {
            it.addAll(TaskStorage.loadTasks(context))
        }
    }
    var taskText by remember { mutableStateOf("") }

    Column(
        modifier            = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text       = "✅ My Study Tasks",
            fontSize   = 20.sp,
            fontWeight = FontWeight.Bold,
            color      = DarkBlue
        )
        Surface(shape = RoundedCornerShape(8.dp), color = LightBlue) {
            Text(
                text       = "${tasks.size} task${if (tasks.size != 1) "s" else ""} remaining",
                fontSize   = 11.sp,
                color      = DarkBlue,
                fontWeight = FontWeight.Medium,
                modifier   = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
        Row(
            modifier              = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment     = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value         = taskText,
                onValueChange = { taskText = it },
                placeholder   = { Text("Add a new task...") },
                modifier      = Modifier.weight(1f),
                shape         = RoundedCornerShape(12.dp),
                singleLine    = true
            )
            Button(
                onClick = {
                    if (taskText.isNotBlank()) {
                        tasks.add(taskText)
                        TaskStorage.saveTasks(context, tasks.toList())
                        taskText = ""
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = DarkBlue),
                shape  = RoundedCornerShape(12.dp)
            ) {
                Text("Add", color = White)
            }
        }
        if (tasks.isEmpty()) {
            Box(
                modifier         = Modifier.fillMaxWidth().padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = "🎉", fontSize = 40.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text     = "No tasks! Add something to study.",
                        fontSize = 13.sp,
                        color    = Color(0xFF888888)
                    )
                }
            }
        } else {
            tasks.forEachIndexed { index, task ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape    = RoundedCornerShape(12.dp),
                    colors   = CardDefaults.cardColors(containerColor = White)
                ) {
                    Row(
                        modifier              = Modifier.padding(16.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment     = Alignment.CenterVertically
                    ) {
                        Text(
                            text     = "• $task",
                            fontSize = 14.sp,
                            color    = Color(0xFF333333),
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            tasks.removeAt(index)
                            TaskStorage.saveTasks(context, tasks.toList())
                        }) {
                            Text("✕", color = Color(0xFFE53935))
                        }
                    }
                }
            }
        }
    }
}

// ══════════════════════════════════════════════════════════════════════════════
// SEARCH SCREEN — 100% FIXED WITH OkHttp ✅
// ══════════════════════════════════════════════════════════════════════════════
@Composable
fun SearchScreen() {
    var searchText  by remember { mutableStateOf("") }
    var resultTitle by remember { mutableStateOf("") }
    var resultBody  by remember { mutableStateOf("") }
    var isLoading   by remember { mutableStateOf(false) }
    var hasSearched by remember { mutableStateOf(false) }
    val scope       = rememberCoroutineScope()

    Column(
        modifier            = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text       = "🔍 Topic Search",
            fontSize   = 22.sp,
            fontWeight = FontWeight.Bold,
            color      = DarkBlue
        )
        Text(
            text     = "Search any topic using Wikipedia",
            fontSize = 13.sp,
            color    = Color(0xFF888888)
        )
        Row(
            modifier              = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment     = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value         = searchText,
                onValueChange = { searchText = it },
                placeholder   = { Text("e.g. Python, Space, Android") },
                modifier      = Modifier.weight(1f),
                shape         = RoundedCornerShape(12.dp),
                singleLine    = true
            )
            Button(
                onClick = {
                    if (searchText.isNotBlank()) {
                        isLoading   = true
                        hasSearched = true
                        resultTitle = ""
                        resultBody  = ""
                        scope.launch {
                            // ✅ Direct OkHttp — bypasses all Retrofit parsing issues
                            val (title, body) = searchWikipedia(searchText)
                            resultTitle = title
                            resultBody  = body
                            isLoading   = false
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = DarkBlue),
                shape  = RoundedCornerShape(12.dp)
            ) {
                Text("Search", color = White, fontWeight = FontWeight.Bold)
            }
        }

        if (isLoading) {
            Box(
                modifier         = Modifier.fillMaxWidth().padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = DarkBlue)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text     = "Searching Wikipedia...",
                        fontSize = 13.sp,
                        color    = Color(0xFF888888)
                    )
                }
            }
        }

        if (!isLoading && hasSearched && resultTitle.isNotEmpty()) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                shape    = RoundedCornerShape(16.dp),
                colors   = CardDefaults.cardColors(containerColor = White)
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Surface(shape = RoundedCornerShape(8.dp), color = DarkBlue) {
                        Text(
                            text     = "Wikipedia",
                            fontSize = 10.sp,
                            color    = White,
                            modifier = Modifier.padding(
                                horizontal = 8.dp, vertical = 3.dp
                            )
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text       = resultTitle,
                        fontSize   = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color      = DarkBlue
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text       = resultBody,
                        fontSize   = 13.sp,
                        color      = Color(0xFF333333),
                        lineHeight = 20.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text     = "Source: Wikipedia",
                        fontSize = 10.sp,
                        color    = Color(0xFF888888)
                    )
                }
            }
        }

        if (!isLoading && !hasSearched) {
            Box(
                modifier         = Modifier.fillMaxWidth().padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = "🔍", fontSize = 48.sp)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text     = "Search any topic to learn about it!",
                        fontSize = 13.sp,
                        color    = Color(0xFF888888)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Python", "Android", "Space").forEach { suggestion ->
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = LightBlue
                            ) {
                                Text(
                                    text     = suggestion,
                                    fontSize = 11.sp,
                                    color    = DarkBlue,
                                    modifier = Modifier.padding(
                                        horizontal = 12.dp, vertical = 6.dp
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ══════════════════════════════════════════════════════════════════════════════
// QUIZ SCREEN
// ══════════════════════════════════════════════════════════════════════════════
@Composable
fun QuizScreen() {
    var questions      by remember { mutableStateOf<List<TriviaQuestion>>(emptyList()) }
    var currentIndex   by remember { mutableStateOf(0) }
    var selectedAnswer by remember { mutableStateOf("") }
    var isAnswered     by remember { mutableStateOf(false) }
    var score          by remember { mutableStateOf(0) }
    var isLoading      by remember { mutableStateOf(true) }
    var isFinished     by remember { mutableStateOf(false) }
    val scope          = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        try {
            val result = TriviaRetrofit.api.getQuestions()
            questions  = result.results
        } catch (e: Exception) {}
        isLoading = false
    }

    Column(
        modifier            = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text       = "🧠 Daily Quiz",
            fontSize   = 22.sp,
            fontWeight = FontWeight.Bold,
            color      = DarkBlue
        )

        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = DarkBlue)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text     = "Loading quiz questions...",
                        fontSize = 13.sp,
                        color    = Color(0xFF888888)
                    )
                }
            }
            return@Column
        }

        if (isFinished || questions.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text     = if (score >= 4) "🏆" else if (score >= 2) "👍" else "📚",
                        fontSize = 64.sp
                    )
                    Text(
                        text       = "Quiz Complete!",
                        fontSize   = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color      = DarkBlue
                    )
                    Card(
                        shape  = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = LightBlue)
                    ) {
                        Column(
                            modifier            = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(text = "Your Score", fontSize = 14.sp, color = DarkBlue)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text       = "$score / ${questions.size}",
                                fontSize   = 40.sp,
                                fontWeight = FontWeight.Bold,
                                color      = DarkBlue
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = when {
                                    score == questions.size -> "Perfect Score! 🎉"
                                    score >= 4             -> "Excellent work! 🌟"
                                    score >= 3             -> "Good job! 👏"
                                    score >= 2             -> "Keep studying! 📖"
                                    else                   -> "Better luck next time! 💪"
                                },
                                fontSize = 14.sp,
                                color    = DarkBlue
                            )
                        }
                    }
                    Button(
                        onClick = {
                            isLoading      = true
                            isFinished     = false
                            currentIndex   = 0
                            score          = 0
                            selectedAnswer = ""
                            isAnswered     = false
                            questions      = emptyList()
                            scope.launch {
                                try {
                                    val result = TriviaRetrofit.api.getQuestions()
                                    questions  = result.results
                                } catch (e: Exception) {}
                                isLoading = false
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = DarkBlue),
                        shape  = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text       = "🔄  Play Again",
                            color      = White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            return@Column
        }

        val question   = questions[currentIndex]
        val allAnswers = remember(currentIndex) {
            (question.incorrect_answers + question.correct_answer).shuffled()
        }

        Row(
            modifier              = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment     = Alignment.CenterVertically
        ) {
            Text(
                text     = "Question ${currentIndex + 1} of ${questions.size}",
                fontSize = 13.sp,
                color    = Color(0xFF888888)
            )
            Surface(shape = RoundedCornerShape(8.dp), color = LightBlue) {
                Text(
                    text       = "Score: $score",
                    fontSize   = 12.sp,
                    color      = DarkBlue,
                    fontWeight = FontWeight.Bold,
                    modifier   = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        LinearProgressIndicator(
            progress   = { (currentIndex + 1).toFloat() / questions.size.toFloat() },
            modifier   = Modifier.fillMaxWidth().height(6.dp),
            color      = DarkBlue,
            trackColor = LightBlue
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(shape = RoundedCornerShape(8.dp), color = DarkBlue) {
                Text(
                    text     = question.category.decodeHtml(),
                    fontSize = 9.sp,
                    color    = White,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = when (question.difficulty) {
                    "easy"   -> Color(0xFF4CAF50)
                    "medium" -> Color(0xFFFF9800)
                    else     -> Color(0xFFF44336)
                }
            ) {
                Text(
                    text     = question.difficulty.replaceFirstChar { it.uppercase() },
                    fontSize = 9.sp,
                    color    = White,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape    = RoundedCornerShape(16.dp),
            colors   = CardDefaults.cardColors(containerColor = White)
        ) {
            Text(
                text       = question.question.decodeHtml(),
                fontSize   = 15.sp,
                fontWeight = FontWeight.Bold,
                color      = Color(0xFF1A1A1A),
                lineHeight = 22.sp,
                modifier   = Modifier.padding(20.dp)
            )
        }

        allAnswers.forEach { answer ->
            val isCorrect  = answer == question.correct_answer
            val isSelected = answer == selectedAnswer
            val cardColor  = when {
                !isAnswered              -> White
                isCorrect                -> Color(0xFF4CAF50)
                isSelected && !isCorrect -> Color(0xFFF44336)
                else                     -> White
            }
            val textColor = when {
                !isAnswered              -> Color(0xFF1A1A1A)
                isCorrect                -> White
                isSelected && !isCorrect -> White
                else                     -> Color(0xFF1A1A1A)
            }
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape    = RoundedCornerShape(12.dp),
                colors   = CardDefaults.cardColors(containerColor = cardColor),
                onClick  = {
                    if (!isAnswered) {
                        selectedAnswer = answer
                        isAnswered     = true
                        if (isCorrect) score++
                    }
                }
            ) {
                Row(
                    modifier          = Modifier.padding(16.dp).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text     = if (isAnswered && isCorrect) "✅ "
                        else if (isAnswered && isSelected && !isCorrect) "❌ "
                        else "○ ",
                        fontSize = 16.sp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text       = answer.decodeHtml(),
                        fontSize   = 14.sp,
                        color      = textColor,
                        fontWeight = if (isAnswered && isCorrect) FontWeight.Bold
                        else FontWeight.Normal
                    )
                }
            }
        }

        if (isAnswered) {
            Button(
                onClick = {
                    if (currentIndex < questions.size - 1) {
                        currentIndex++
                        selectedAnswer = ""
                        isAnswered     = false
                    } else {
                        isFinished = true
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors   = ButtonDefaults.buttonColors(containerColor = DarkBlue),
                shape    = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text       = if (currentIndex < questions.size - 1)
                        "Next Question →" else "See Results 🏆",
                    color      = White,
                    fontWeight = FontWeight.Bold,
                    fontSize   = 15.sp
                )
            }
        }
    }
}

// ── PREVIEW ───────────────────────────────────────────────────────────────────
@Preview(showBackground = true)
@Composable
fun PreviewStudyMate() {
    StudyMateApp()
}