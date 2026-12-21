package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.registry.AliasEntry
import com.example.registry.InstalledAppInfo
import com.example.ui.DashboardUiState
import com.example.ui.components.OperatorCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.OnCyan
import com.example.ui.theme.RoseWarn
import com.example.ui.theme.SlateSurfaceHigh
import com.example.ui.theme.TextSecondary

@Composable
fun AliasesScreen(
    state: DashboardUiState,
    aliases: List<AliasEntry>,
    installedApps: List<InstalledAppInfo>,
    onQueryChange: (String) -> Unit,
    onNewAliasNameChange: (String) -> Unit,
    onNewAliasPackageChange: (String) -> Unit,
    onSelectInstalledApp: (InstalledAppInfo) -> Unit,
    onSaveAlias: () -> Unit,
    onRemoveAlias: (String) -> Unit
) {
    val filteredAliases = remember(aliases, state.aliasQuery) {
        val q = state.aliasQuery.trim().lowercase()
        if (q.isEmpty()) aliases
        else aliases.filter {
            it.alias.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            OperatorCard(modifier = Modifier.widthIn(max = 680.dp)) {
                SectionHeader(
                    icon = Icons.Rounded.Translate,
                    title = "Add Bengali / English Alias",
                    badgeText = "CUSTOM",
                    badgeColor = GoldAccent
                )

                Text(
                    text = "Map spoken Bangla words (like 'গ্যালারি' or 'বিকাশ') to any installed app package name.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                OutlinedTextField(
                    value = state.newAliasName,
                    onValueChange = onNewAliasNameChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("alias_name_input"),
                    label = { Text("Spoken alias (বাংলা বা English)") },
                    placeholder = { Text("যেমন: গ্যালারি") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyanAccent,
                        unfocusedBorderColor = HairlineBorder
                    )
                )

                OutlinedTextField(
                    value = state.newAliasPackage,
                    onValueChange = onNewAliasPackageChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("alias_package_input"),
                    label = { Text("Package name") },
                    placeholder = { Text("com.example.targetapp") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.labelMedium,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyanAccent,
                        unfocusedBorderColor = HairlineBorder
                    )
                )

                if (installedApps.isNotEmpty()) {
                    Text(
                        text = "Quick pick from installed apps (${installedApps.size}):",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        installedApps.take(18).forEach { app ->
                            AssistChip(
                                onClick = { onSelectInstalledApp(app) },
                                label = { Text(app.label, style = MaterialTheme.typography.bodySmall) },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = SlateSurfaceHigh
                                ),
                                border = BorderStroke(1.dp, HairlineBorder)
                            )
                        }
                    }
                }

                Button(
                    onClick = onSaveAlias,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_alias_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanAccent,
                        contentColor = OnCyan
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(stringResource(R.string.btn_save_alias), fontWeight = FontWeight.Bold)
                }
            }
        }

        item {
            OutlinedTextField(
                value = state.aliasQuery,
                onValueChange = onQueryChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
                    .testTag("alias_search_input"),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = TextSecondary
                    )
                },
                placeholder = { Text("Search aliases or package names…") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CyanAccent,
                    unfocusedBorderColor = HairlineBorder,
                    focusedContainerColor = SlateSurfaceHigh,
                    unfocusedContainerColor = SlateSurfaceHigh
                )
            )
        }

        items(filteredAliases, key = { "${it.isCustom}_${it.alias}_${it.packageName}" }) { entry ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
                shape = RoundedCornerShape(16.dp),
                color = SlateSurfaceHigh,
                border = BorderStroke(
                    1.dp,
                    if (entry.isCustom) GoldAccent.copy(alpha = 0.4f) else HairlineBorder
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Apps,
                        contentDescription = null,
                        tint = if (entry.isCustom) GoldAccent else CyanAccent,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = entry.alias,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            StatusPill(
                                text = if (entry.isCustom) "CUSTOM" else "SEED",
                                accentColor = if (entry.isCustom) GoldAccent else CyanAccent
                            )
                        }
                        Text(
                            text = entry.packageName,
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    }

                    if (entry.isCustom) {
                        IconButton(
                            onClick = { onRemoveAlias(entry.alias) },
                            modifier = Modifier.testTag("delete_alias_${entry.alias}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Remove alias ${entry.alias}",
                                tint = RoseWarn,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.size(12.dp))
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }
}
