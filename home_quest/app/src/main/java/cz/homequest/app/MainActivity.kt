package cz.homequest.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

private val Navy = Color(0xFF10152D)
private val Panel = Color(0xFF1B2342)
private val Pink = Color(0xFFFF6B9A)
private val Soft = Color(0xFFE9EAF3)
private val Muted = Color(0xFFAAB0C8)

data class Quest(val id: Long, val title: String, val note: String, val place: String, val done: Boolean = false)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(16, 21, 45)
        window.navigationBarColor = android.graphics.Color.rgb(16, 21, 45)
        setContent { HomeQuestApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeQuestApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("home_quest_local", 0) }
    val quests = remember {
        mutableStateListOf<Quest>().apply {
            try {
                val array = JSONArray(prefs.getString("quests", "[]") ?: "[]")
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    add(Quest(item.optLong("id"), item.optString("title"), item.optString("note"), item.optString("place"), item.optBoolean("done")))
                }
            } catch (_: Exception) { }
        }
    }
    fun save() {
        val array = JSONArray()
        quests.forEach { q ->
            array.put(JSONObject().apply {
                put("id", q.id); put("title", q.title); put("note", q.note)
                put("place", q.place); put("done", q.done)
            })
        }
        prefs.edit().putString("quests", array.toString()).apply()
    }
    var showDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Quest?>(null) }
    var showDone by remember { mutableStateOf(false) }

    MaterialTheme(colorScheme = darkColorScheme(primary = Pink, background = Navy, surface = Panel, onBackground = Soft, onSurface = Soft)) {
        Scaffold(
            containerColor = Navy,
            floatingActionButton = {
                FloatingActionButton(onClick = { editing = null; showDialog = true }, containerColor = Pink, contentColor = Navy) {
                    Icon(Icons.Default.Add, contentDescription = "Přidat úkol")
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp)) {
                Spacer(Modifier.height(24.dp))
                Text("HOME QUEST", color = Pink, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
                Text("Domácí mise", color = Soft, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                Text("Každý splněný úkol se počítá.", color = Muted, fontSize = 14.sp)
                Spacer(Modifier.height(22.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(selected = !showDone, onClick = { showDone = false }, label = { Text("Aktivní (${quests.count { !it.done }})") },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Pink, selectedLabelColor = Navy))
                    FilterChip(selected = showDone, onClick = { showDone = true }, label = { Text("Hotové (${quests.count { it.done }})") },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Pink, selectedLabelColor = Navy))
                }
                Spacer(Modifier.height(12.dp))
                val visible = quests.filter { it.done == showDone }.sortedByDescending { it.id }
                if (visible.isEmpty()) {
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (showDone) "Zatím žádné splněné mise" else "Zatím tu nic není", color = Soft, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(6.dp))
                            Text(if (showDone) "Splněné úkoly se objeví tady." else "Přidej první domácí quest tlačítkem +", color = Muted, fontSize = 13.sp)
                        }
                    }
                } else {
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 90.dp)) {
                        items(visible, key = { it.id }) { quest ->
                            QuestCard(quest,
                                onDone = {
                                    val index = quests.indexOfFirst { it.id == quest.id }
                                    if (index >= 0) quests[index] = quest.copy(done = !quest.done)
                                    save()
                                },
                                onEdit = { editing = quest; showDialog = true },
                                onDelete = { quests.removeAll { it.id == quest.id }; save() }
                            )
                        }
                    }
                }
            }
        }
        if (showDialog) {
            QuestDialog(editing, onDismiss = { showDialog = false }) { title, note, place ->
                val old = editing
                if (old == null) quests.add(Quest(System.currentTimeMillis(), title, note, place))
                else {
                    val index = quests.indexOfFirst { it.id == old.id }
                    if (index >= 0) quests[index] = old.copy(title = title, note = note, place = place)
                }
                save()
                showDialog = false
            }
        }
    }
}

@Composable
private fun QuestCard(quest: Quest, onDone: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(quest.title, color = if (quest.done) Muted else Soft, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    if (quest.place.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text("⌖  ${quest.place}", color = Pink, fontSize = 12.sp)
                    }
                }
                IconButton(onClick = onDone) { Icon(Icons.Default.Check, contentDescription = "Splnit úkol", tint = if (quest.done) Color(0xFF76D7A5) else Pink) }
            }
            if (quest.note.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(quest.note, color = Muted, fontSize = 14.sp)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, contentDescription = "Upravit", tint = Muted) }
                IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, contentDescription = "Smazat", tint = Muted) }
            }
        }
    }
}

@Composable
private fun QuestDialog(initial: Quest?, onDismiss: () -> Unit, onSave: (String, String, String) -> Unit) {
    var title by remember(initial) { mutableStateOf(initial?.title ?: "") }
    var note by remember(initial) { mutableStateOf(initial?.note ?: "") }
    var place by remember(initial) { mutableStateOf(initial?.place ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Panel,
        title = { Text(if (initial == null) "Nový quest" else "Upravit quest", color = Soft) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Název úkolu") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Poznámka (nepovinná)") })
                OutlinedTextField(value = place, onValueChange = { place = it }, label = { Text("Místo (nepovinné)") }, singleLine = true)
            }
        },
        confirmButton = { TextButton(onClick = { if (title.isNotBlank()) onSave(title.trim(), note.trim(), place.trim()) }, enabled = title.isNotBlank()) { Text("Uložit", color = Pink) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Zrušit", color = Muted) } }
    )
}
