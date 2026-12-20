package com.smyddevstudio.neoglidelauncher.ui.settings.categories

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.smyddevstudio.neoglidelauncher.domain.model.AppCategory
import com.smyddevstudio.neoglidelauncher.ui.settings.SettingsViewModel
import com.smyddevstudio.neoglidelauncher.ui.utils.icons.toIcon
import kotlinx.coroutines.launch

@Composable
fun AddCategoryDialogRefined(
    onDismiss: () -> Unit,
    settingsViewModel: SettingsViewModel,
    onAddCustom: (String, String?, List<String>) -> Unit,
    onAddBuiltIn: (String, List<String>) -> Unit
) {
    val manageableCategories by settingsViewModel.manageableCategories.collectAsState()
    val scope = rememberCoroutineScope()

    val enabledCategories = manageableCategories.map { it.name }.toSet()
    val unusedBuiltIn = AppCategory.builtInValues.filter { it.name !in enabledCategories && it != AppCategory.OTHER }

    var showCustomFlow by remember { mutableStateOf(false) }

    var pendingCategoryForPicker by remember { mutableStateOf<AppCategory?>(null) }
    var recommendedApps by remember { mutableStateOf<List<String>>(emptyList()) }

    if (pendingCategoryForPicker != null) {
        val allApps by settingsViewModel.allApps.collectAsState()
        val recentlyUsed by settingsViewModel.recentlyUsedApps.collectAsState()
        
        AppPickerForCategoryDialog(
            category = pendingCategoryForPicker!!,
            allApps = allApps,
            recommendedPackageNames = recommendedApps,
            recentlyUsedApps = recentlyUsed,
            onConfirm = { selected ->
                if (pendingCategoryForPicker!!.isCustom) {
                    onAddCustom(pendingCategoryForPicker!!.name, pendingCategoryForPicker!!.iconName, selected)
                } else {
                    onAddBuiltIn(pendingCategoryForPicker!!.name, selected)
                }
                onDismiss()
            },
            onDismissRequest = { 
                pendingCategoryForPicker = null 
                onDismiss()
            }
        )
        return
    }

    if (showCustomFlow) {
        AddCategoryDialog(
            onDismiss = { showCustomFlow = false },
            onConfirm = { name, icon ->
                pendingCategoryForPicker = AppCategory(name, isCustom = true, iconName = icon)
                recommendedApps = emptyList()
            }
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Category") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Select a built-in category to enable it, or create a custom one. You can rename these categories later.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(16.dp))

                Box(modifier = Modifier.heightIn(max = 400.dp)) {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        item {
                            Surface(
                                onClick = { showCustomFlow = true },
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Add, null)
                                    Spacer(modifier = Modifier.width(16.dp))
                                    Text("Create Custom Category", fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        item {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Built-in Categories", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        }

                        items(unusedBuiltIn.chunked(2)) { pair ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pair.forEach { category ->
                                    BuiltInSelectionItem(
                                        category = category,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            scope.launch {
                                                recommendedApps = settingsViewModel.getRecommendedApps(category)
                                                pendingCategoryForPicker = category
                                            }
                                        }
                                    )
                                }
                                if (pair.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun BuiltInSelectionItem(
    category: AppCategory,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                category.toIcon(),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                category.displayName,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1
            )
        }
    }
}
