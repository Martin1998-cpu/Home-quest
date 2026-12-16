package cz.homequest.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val ShoppingPanel = Color(0xFF1B2342)
private val ShoppingPink = Color(0xFFFF6B9A)
private val ShoppingSoft = Color(0xFFE9EAF3)
private val ShoppingMuted = Color(0xFFAAB0C8)
private val ShoppingNavy = Color(0xFF10152D)

data class ShoppingItem(val id: String, val item: String, val checked: Boolean)

@Composable
fun ShoppingListScreen(
    modifier: Modifier = Modifier,
    householdAvailable: Boolean,
    entries: List<ShoppingItem>,
    inputValue: String,
    loading: Boolean,
    busy: Boolean,
    onInputChange: (String) -> Unit,
    onAdd: () -> Unit,
    onToggle: (ShoppingItem) -> Unit,
    onDelete: (ShoppingItem) -> Unit,
    onClearAll: () -> Unit
) {
    Column(modifier.fillMaxSize()) {
        if (!householdAvailable) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = ShoppingPanel)
            ) {
                Column(Modifier.padding(18.dp)) {
                    Text("Nejdřív nastav domácnost", color = ShoppingSoft, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text("Vytvoř nebo připoj domácnost v Nastavení. Potom bude nákupní seznam společný pro oba telefony.", color = ShoppingMuted, fontSize = 13.sp)
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Společný seznam pro vaši domácnost.", color = ShoppingMuted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                IconButton(onClick = onClearAll, enabled = entries.isNotEmpty() && !busy) {
                    Icon(Icons.Default.Delete, contentDescription = "Vymazat celý nákupní seznam", tint = if (entries.isNotEmpty()) ShoppingPink else ShoppingMuted)
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = inputValue,
                    onValueChange = onInputChange,
                    modifier = Modifier.weight(1f),
                    label = { Text("Co koupit?") },
                    singleLine = true,
                    enabled = !busy,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
                )
                FilledIconButton(
                    onClick = onAdd,
                    enabled = inputValue.isNotBlank() && !busy,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = ShoppingPink, contentColor = ShoppingNavy)
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Přidat položku")
                }
            }
            Spacer(Modifier.height(12.dp))
            if (loading && entries.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = ShoppingPink)
                }
            } else if (entries.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Seznam je zatím prázdný", color = ShoppingSoft, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        Text("Přidej první položku a zobrazí se i na druhém telefonu.", color = ShoppingMuted, fontSize = 13.sp)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    items(entries, key = { it.id }) { entry ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = ShoppingPanel)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = entry.checked,
                                    onCheckedChange = { onToggle(entry) },
                                    colors = CheckboxDefaults.colors(checkedColor = ShoppingPink, uncheckedColor = ShoppingMuted)
                                )
                                Text(
                                    entry.item,
                                    modifier = Modifier.weight(1f),
                                    color = if (entry.checked) ShoppingMuted else ShoppingSoft,
                                    fontSize = 15.sp,
                                    textDecoration = if (entry.checked) TextDecoration.LineThrough else TextDecoration.None
                                )
                                IconButton(onClick = { onDelete(entry) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Smazat položku", tint = ShoppingMuted)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
