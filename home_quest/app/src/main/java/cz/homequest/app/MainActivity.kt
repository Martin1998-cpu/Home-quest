package cz.homequest.app

import android.os.Bundle
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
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
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Settings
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import com.google.firebase.messaging.FirebaseMessaging

private val Navy = Color(0xFF10152D)
private val Panel = Color(0xFF1B2342)
private val Pink = Color(0xFFFF6B9A)
private val Soft = Color(0xFFE9EAF3)
private val Muted = Color(0xFFAAB0C8)
private val Green = Color(0xFF76D7A5)

data class Quest(val id: String, val title: String, val note: String, val place: String, val done: Boolean = false)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
        }
        window.statusBarColor = android.graphics.Color.rgb(16, 21, 45)
        window.navigationBarColor = android.graphics.Color.rgb(16, 21, 45)
        setContent { HomeQuestApp() }
    }
}

private fun readLocal(context: android.content.Context): List<Quest> {
    return try {
        val raw = context.getSharedPreferences("home_quest_local", 0).getString("quests", "[]") ?: "[]"
        val array = JSONArray(raw)
        (0 until array.length()).map { i ->
            val item = array.getJSONObject(i)
            Quest(item.optString("id", System.currentTimeMillis().toString() + i),
                item.optString("title"), item.optString("note"), item.optString("place"), item.optBoolean("done"))
        }
    } catch (_: Exception) { emptyList() }
}

private fun saveLocal(context: android.content.Context, quests: List<Quest>) {
    val array = JSONArray()
    quests.forEach { q ->
        array.put(JSONObject().put("id", q.id).put("title", q.title).put("note", q.note)
            .put("place", q.place).put("done", q.done))
    }
    context.getSharedPreferences("home_quest_local", 0).edit().putString("quests", array.toString()).apply()
}

private fun cloudQuests(array: JSONArray): List<Quest> {
    return (0 until array.length()).map { i ->
        val item = array.getJSONObject(i)
        Quest(item.optString("id"), item.optString("title"), item.optString("description"),
            item.optString("location"), item.optBoolean("completed"))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeQuestApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var quests by remember { mutableStateOf(readLocal(context)) }
    var householdId by remember { mutableStateOf<String?>(null) }
    var inviteCode by remember { mutableStateOf("") }
    var joinCode by remember { mutableStateOf("") }
    var showJoin by remember { mutableStateOf(false) }
    var showDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Quest?>(null) }
    var showDone by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var localCount by remember { mutableIntStateOf(readLocal(context).size) }
    var showImport by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = úkoly, 1 = nákupní seznam, 2 = nastavení
    var shoppingItems by remember { mutableStateOf<List<ShoppingItem>>(emptyList()) }
    var shoppingInput by remember { mutableStateOf("") }
    var shoppingLoading by remember { mutableStateOf(false) }
    var shoppingBusy by remember { mutableStateOf(false) }
    var showClearShoppingConfirm by remember { mutableStateOf(false) }

    fun refreshCloud() {
        val id = householdId ?: return
        scope.launch {
            try {
                quests = cloudQuests(CloudApi.loadQuests(context, id))
                error = ""
            } catch (e: Exception) { error = e.message ?: "Synchronizace se nezdařila." }
        }
    }

    LaunchedEffect(Unit) {
        try {
            val home = CloudApi.household(context)
            if (home != null) {
                householdId = home.first
                inviteCode = home.second
                quests = cloudQuests(CloudApi.loadQuests(context, home.first))
                localCount = CloudApi.localQuests(context).length()
                showImport = localCount > 0
            } else {
                localCount = CloudApi.localQuests(context).length()
            }
        } catch (e: Exception) {
            error = "Připojení ke cloudu se nezdařilo: " + (e.message ?: "zkus to znovu")
        }
        loading = false
    }

    LaunchedEffect(householdId) {
        val id = householdId ?: return@LaunchedEffect
        FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
            scope.launch {
                runCatching { CloudApi.registerPushToken(context, id, token) }
            }
        }
        while (true) {
            try {
                quests = cloudQuests(CloudApi.loadQuests(context, id))
                error = ""
            } catch (e: Exception) {
                error = e.message ?: "Synchronizace se nezdařila."
            }
            delay(5000)
        }
    }

    fun saveQuest(title: String, note: String, place: String) {
        val old = editing
        val home = householdId
        if (home == null) {
            quests = if (old == null) quests + Quest(System.currentTimeMillis().toString(), title, note, place)
                else quests.map { if (it.id == old.id) old.copy(title = title, note = note, place = place) else it }
            saveLocal(context, quests)
            showDialog = false
            return
        }
        scope.launch {
            busy = true
            try {
                if (old == null) {
                    CloudApi.addQuest(context, home, title, note, place)
                    runCatching { CloudApi.notifyHousehold(context, home, "Nový úkol v Home Quest", title) }
                } else {
                    CloudApi.updateQuest(context, old.id, title, note, place, old.done)
                }
                quests = cloudQuests(CloudApi.loadQuests(context, home))
                showDialog = false
                error = ""
            } catch (e: Exception) { error = e.message ?: "Úkol se nepodařilo uložit." }
            busy = false
        }
    }


    LaunchedEffect(householdId, selectedTab) {
        val id = householdId ?: return@LaunchedEffect
        if (selectedTab != 1) return@LaunchedEffect
        shoppingLoading = true
        while (true) {
            try {
                val rows = CloudApi.loadShoppingItems(context, id)
                shoppingItems = (0 until rows.length()).map { index ->
                    val row = rows.getJSONObject(index)
                    ShoppingItem(row.optString("id"), row.optString("item"), row.optBoolean("checked"))
                }
                error = ""
            } catch (e: Exception) {
                error = e.message ?: "Nákupní seznam se nepodařilo načíst."
            }
            shoppingLoading = false
            delay(5000)
        }
    }

    fun addShoppingItem() {
        val id = householdId ?: return
        val value = shoppingInput.trim()
        if (value.isBlank()) return
        scope.launch {
            shoppingBusy = true
            try {
                CloudApi.addShoppingItem(context, id, value)
                shoppingInput = ""
                val rows = CloudApi.loadShoppingItems(context, id)
                shoppingItems = (0 until rows.length()).map { index ->
                    val row = rows.getJSONObject(index)
                    ShoppingItem(row.optString("id"), row.optString("item"), row.optBoolean("checked"))
                }
                error = ""
            } catch (e: Exception) { error = e.message ?: "Položku se nepodařilo přidat." }
            shoppingBusy = false
        }
    }

    fun toggleShoppingItem(item: ShoppingItem) {
        scope.launch {
            shoppingBusy = true
            try {
                CloudApi.updateShoppingItem(context, item.id, !item.checked)
                val id = householdId ?: return@launch
                val rows = CloudApi.loadShoppingItems(context, id)
                shoppingItems = (0 until rows.length()).map { index ->
                    val row = rows.getJSONObject(index)
                    ShoppingItem(row.optString("id"), row.optString("item"), row.optBoolean("checked"))
                }
                error = ""
            } catch (e: Exception) { error = e.message ?: "Stav položky se nepodařilo změnit." }
            shoppingBusy = false
        }
    }

    fun deleteShoppingItem(item: ShoppingItem) {
        scope.launch {
            shoppingBusy = true
            try {
                CloudApi.deleteShoppingItem(context, item.id)
                val id = householdId ?: return@launch
                val rows = CloudApi.loadShoppingItems(context, id)
                shoppingItems = (0 until rows.length()).map { index ->
                    val row = rows.getJSONObject(index)
                    ShoppingItem(row.optString("id"), row.optString("item"), row.optBoolean("checked"))
                }
                error = ""
            } catch (e: Exception) { error = e.message ?: "Položku se nepodařilo smazat." }
            shoppingBusy = false
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = Pink, background = Navy, surface = Panel, onBackground = Soft, onSurface = Soft)) {
        Scaffold(
            containerColor = Navy,
            bottomBar = {
                NavigationBar(containerColor = Panel) {
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Default.Settings, contentDescription = "Nastavení") },
                        label = { Text("Nastavení") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Default.Home, contentDescription = "Úkoly") },
                        label = { Text("Úkoly") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Default.ShoppingCart, contentDescription = "Nákupní seznam") },
                        label = { Text("Nákupní seznam") }
                    )
                }
            },
            floatingActionButton = {
                if (selectedTab == 0) {
                    FloatingActionButton(onClick = { editing = null; showDialog = true }, containerColor = Pink, contentColor = Navy) {
                        Icon(Icons.Default.Add, contentDescription = "Přidat úkol")
                    }
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp)) {
                Spacer(Modifier.height(20.dp))
                Text("HOME QUEST", color = Pink, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
                Text(
                    when (selectedTab) { 1 -> "Nákupní seznam"; 2 -> "Nastavení"; else -> "Domácí mise" },
                    color = Soft, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold
                )
                Spacer(Modifier.height(16.dp))

                if (selectedTab == 2) {
                if (householdId == null) {
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            Text("Sdílená domácnost", color = Soft, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text("Vytvoř domácnost a pošli manželce pozvánkový kód. Nebo se připoj k domácnosti, kterou už někdo vytvořil.", color = Muted, fontSize = 13.sp)
                            Button(onClick = {
                                scope.launch {
                                    busy = true
                                    try {
                                        val home = CloudApi.createHousehold(context)
                                        householdId = home.first
                                        inviteCode = home.second
                                        localCount = CloudApi.localQuests(context).length()
                                        showImport = localCount > 0
                                        error = ""
                                    } catch (e: Exception) { error = e.message ?: "Domácnost se nepodařilo vytvořit." }
                                    busy = false
                                }
                            }, enabled = !busy, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Pink, contentColor = Navy)) {
                                Text("Vytvořit naši domácnost")
                            }
                            OutlinedButton(onClick = { showJoin = !showJoin }, modifier = Modifier.fillMaxWidth()) {
                                Text(if (showJoin) "Zavřít připojení kódem" else "Mám pozvánkový kód")
                            }
                            if (showJoin) {
                                OutlinedTextField(value = joinCode, onValueChange = { joinCode = it.uppercase().take(8) },
                                    label = { Text("Pozvánkový kód") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                Button(onClick = {
                                    scope.launch {
                                        busy = true
                                        try {
                                            val home = CloudApi.joinHousehold(context, joinCode)
                                            householdId = home.first
                                            inviteCode = home.second
                                            localCount = CloudApi.localQuests(context).length()
                                            showImport = localCount > 0
                                            error = ""
                                        } catch (e: Exception) { error = e.message ?: "Kód se nepodařilo použít." }
                                        busy = false
                                    }
                                }, enabled = !busy && joinCode.length >= 6, modifier = Modifier.fillMaxWidth()) {
                                    Text("Připojit se")
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                } else {
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("VAŠE SPOLEČNÁ DOMÁCNOST", color = Green, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                Text("● synchronizace", color = Green, fontSize = 11.sp)
                            }
                            Spacer(Modifier.height(5.dp))
                            Text("Kód pro manželku: " + inviteCode, color = Soft, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
                            Text("Na jejím telefonu zvolí „Mám pozvánkový kód“.", color = Muted, fontSize = 12.sp)
                            if (showImport) {
                                Spacer(Modifier.height(9.dp))
                                Text("Na tomto telefonu je ještě " + localCount + " původních úkolů.", color = Soft, fontSize = 13.sp)
                                TextButton(onClick = {
                                    scope.launch {
                                        busy = true
                                        try {
                                            CloudApi.importLocal(context, householdId!!, CloudApi.localQuests(context))
                                            CloudApi.clearLocal(context)
                                            localCount = 0
                                            showImport = false
                                            quests = cloudQuests(CloudApi.loadQuests(context, householdId!!))
                                            error = ""
                                        } catch (e: Exception) { error = e.message ?: "Přenos úkolů se nezdařil." }
                                        busy = false
                                    }
                                }, enabled = !busy) { Text("Přenést původní úkoly do domácnosti", color = Pink) }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
                if (error.isNotBlank()) {
                    Text(error, color = Color(0xFFFFA6B8), fontSize = 12.sp)
                    Spacer(Modifier.height(8.dp))
                }
                }
                if (selectedTab == 0) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(selected = !showDone, onClick = { showDone = false }, label = { Text("Aktivní (" + quests.count { !it.done } + ")") },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Pink, selectedLabelColor = Navy))
                    FilterChip(selected = showDone, onClick = { showDone = true }, label = { Text("Hotové (" + quests.count { it.done } + ")") },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Pink, selectedLabelColor = Navy))
                }
                Spacer(Modifier.height(10.dp))
                val visible = quests.filter { it.done == showDone }.sortedByDescending { it.id }
                if (loading) {
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Pink)
                    }
                } else if (visible.isEmpty()) {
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
                                    val home = householdId
                                    if (home == null) {
                                        quests = quests.map { if (it.id == quest.id) it.copy(done = !it.done) else it }
                                        saveLocal(context, quests)
                                    } else scope.launch {
                                        try {
                                            CloudApi.updateQuest(context, quest.id, quest.title, quest.note, quest.place, !quest.done)
                                            if (!quest.done) {
                                                runCatching { CloudApi.notifyHousehold(context, home, "Úkol splněn", quest.title) }
                                            }
                                            quests = cloudQuests(CloudApi.loadQuests(context, home))
                                        } catch (e: Exception) { error = e.message ?: "Změnu se nepodařilo uložit." }
                                    }
                                },
                                onEdit = { editing = quest; showDialog = true },
                                onDelete = {
                                    val home = householdId
                                    if (home == null) {
                                        quests = quests.filterNot { it.id == quest.id }
                                        saveLocal(context, quests)
                                    } else scope.launch {
                                        try {
                                            CloudApi.deleteQuest(context, quest.id)
                                            quests = cloudQuests(CloudApi.loadQuests(context, home))
                                        } catch (e: Exception) { error = e.message ?: "Úkol se nepodařilo smazat." }
                                    }
                                }
                            )
                        }
                    }
                }
                } else if (selectedTab == 1) {
                    ShoppingListScreen(
                        modifier = Modifier.weight(1f),
                        householdAvailable = householdId != null,
                        entries = shoppingItems,
                        inputValue = shoppingInput,
                        loading = shoppingLoading,
                        busy = shoppingBusy,
                        onInputChange = { shoppingInput = it },
                        onAdd = { addShoppingItem() },
                        onToggle = { toggleShoppingItem(it) },
                        onDelete = { deleteShoppingItem(it) },
                        onClearAll = { showClearShoppingConfirm = true }
                    )
                }
            }
        }
        if (showClearShoppingConfirm) {
            AlertDialog(
                onDismissRequest = { if (!shoppingBusy) showClearShoppingConfirm = false },
                containerColor = Panel,
                title = { Text("Vymazat celý nákupní seznam?", color = Soft) },
                text = { Text("Opravdu chceš odstranit celý nákupní seznam včetně již odškrtnutých položek?", color = Muted) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val id = householdId
                            if (id != null) scope.launch {
                                shoppingBusy = true
                                try {
                                    CloudApi.clearShoppingList(context, id)
                                    shoppingItems = emptyList()
                                    error = ""
                                    showClearShoppingConfirm = false
                                } catch (e: Exception) {
                                    error = e.message ?: "Nákupní seznam se nepodařilo vymazat."
                                }
                                shoppingBusy = false
                            }
                        },
                        enabled = !shoppingBusy
                    ) { Text("Ano, vymazat", color = Pink) }
                },
                dismissButton = {
                    TextButton(onClick = { showClearShoppingConfirm = false }, enabled = !shoppingBusy) {
                        Text("Zrušit", color = Muted)
                    }
                }
            )
        }
        if (showDialog) {
            QuestDialog(editing, busy, onDismiss = { showDialog = false }) { title, note, place ->
                saveQuest(title, note, place)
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
                        Text("⌖  " + quest.place, color = Pink, fontSize = 12.sp)
                    }
                }
                IconButton(onClick = onDone) { Icon(Icons.Default.Check, contentDescription = "Splnit úkol", tint = if (quest.done) Green else Pink) }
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
private fun QuestDialog(initial: Quest?, busy: Boolean, onDismiss: () -> Unit, onSave: (String, String, String) -> Unit) {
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
        confirmButton = { TextButton(onClick = { if (title.isNotBlank()) onSave(title.trim(), note.trim(), place.trim()) }, enabled = title.isNotBlank() && !busy) { Text("Uložit", color = Pink) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Zrušit", color = Muted) } }
    )
}
