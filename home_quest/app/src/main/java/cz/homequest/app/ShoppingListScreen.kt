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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class ShoppingItem(val id: String, val item: String, val checked: Boolean)

@Composable
fun ShoppingListScreen(
    householdAvailable: Boolean,
    items: List<ShoppingItem>,
    inputValue: String,
    loading: Boolean,
    busy: Boolean,
    onInputChange: (String) -> Unit,
    onAdd: () -> Unit,
    onToggle: (ShoppingItem) -> Unit,
    onDelete: (ShoppingItem) -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        if (!householdAvailable) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = Panel)
            ) {
                Column(Modifier.padding(18.dp)) {
                    Text("Nejdřív nastav domácnost", color = Soft, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text("Vytvoř nebo připoj domácnost v Nastavení. Potom bude nákupní seznam společný pro oba telefony.", color = Muted, fontSize = 13.sp)
                }
            }
        } else {
            Text("Společný seznam pro vaši domácnost.", color = Muted, fontSize = 13.sp)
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
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Pink, contentColor = Navy)
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Přidat položku")
                }
            }
            Spacer(Modifier.height(12.dp))
            if (loading && items.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Pink)
                }
            } else if (items.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Seznam je zatím prázdný", color = Soft, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        Text("Přidej první položku a zobrazí se i na druhém telefonu.", color = Muted, fontSize = 13.sp)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    items(items, key = { it.id }) { entry ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = Panel)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = entry.checked,
                                    onCheckedChange = { onToggle(entry) },
                                    colors = CheckboxDefaults.colors(checkedColor = Pink, uncheckedColor = Muted)
                                )
                                Text(
                                    entry.item,
                                    modifier = Modifier.weight(1f),
                                    color = if (entry.checked) Muted else Soft,
                                    fontSize = 15.sp,
                                    textDecoration = if (entry.checked) TextDecoration.LineThrough else TextDecoration.None
                                )
                                IconButton(onClick = { onDelete(entry) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Smazat položku", tint = Muted)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
