package com.synoraide.app.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.synoraide.app.ui.components.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.synoraide.app.ui.viewmodel.ArduinoBoard
import com.synoraide.app.ui.viewmodel.IdeViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoardScreen(
    viewModel: IdeViewModel,
    modifier: Modifier = Modifier
) {
    val allBoards by viewModel.allBoards.collectAsStateWithLifecycle()
    val activeFqbn by viewModel.boardFqbn.collectAsStateWithLifecycle()
    val isProcessing by viewModel.isProcessing.collectAsStateWithLifecycle()
    
    // Interactive progress states
    val installingBoardFqbn by viewModel.installingBoardFqbn.collectAsStateWithLifecycle()
    val updatingBoardFqbn by viewModel.updatingBoardFqbn.collectAsStateWithLifecycle()
    val installingProgress by viewModel.installingProgress.collectAsStateWithLifecycle()
    val installingStatusText by viewModel.installingStatusText.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var selectedStatus by remember { mutableStateOf("All") }
    var searchVisible by remember { mutableStateOf(false) }
    
    // Confirmation Dialog State
    var boardToUninstall by remember { mutableStateOf<ArduinoBoard?>(null) }
    var showUrlDialog by remember { mutableStateOf(false) }
    val boardManagerUrls by viewModel.boardManagerUrls.collectAsStateWithLifecycle()

    val listState = rememberLazyListState()
    val categories = listOf(
        "All",
        "Arduino",
        "ESP8266",
        "ESP32 / Espressif",
        "STM32",
        "Raspberry Pi",
        "Teensy",
        "BBC micro:bit",
        "Seeed Studio",
        "Other Boards"
    )

    val statuses = listOf("All", "Installed", "Not Installed")

    val filteredBoards = remember(allBoards, searchQuery, selectedCategory, selectedStatus) {
        allBoards.filter { board ->
            val matchesSearch = searchQuery.isBlank() || 
                    board.name.contains(searchQuery, ignoreCase = true) || 
                    board.fqbn.contains(searchQuery, ignoreCase = true) ||
                    board.description.contains(searchQuery, ignoreCase = true)
            
            val matchesCategory = selectedCategory == "All" || board.category == selectedCategory
            
            val matchesStatus = when (selectedStatus) {
                "All" -> true
                "Installed" -> board.isInstalled
                "Not Installed" -> !board.isInstalled
                else -> true
            }
            
            matchesSearch && matchesCategory && matchesStatus
        }.sortedWith(
            compareByDescending<ArduinoBoard> { it.isInstalled }
                .thenBy { it.name }
        )
    }

    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()

    val boardsByCategory = remember(filteredBoards) {
        filteredBoards.groupBy { it.category }
    }

    // Category Brand Colors
    fun getCategoryColor(category: String): Color {
        return when (category) {
            "Arduino" -> Color(0xFF00979D) // Official Arduino Teal
            "ESP8266" -> Color(0xFFE77C24) // ESP Orange
            "ESP32 / Espressif" -> Color(0xFFE7353F) // Espressif Red
            "STM32" -> Color(0xFF03234B) // STMicroelectronics Dark Blue
            "Raspberry Pi" -> Color(0xFFC51A4A) // Raspberry Red
            "Teensy" -> Color(0xFF5A189A) // Teensy Purple
            "BBC micro:bit" -> Color(0xFF2EC4B6) // Microbit Mint
            "Seeed Studio" -> Color(0xFF40916C) // Seeed Green
            else -> Color(0xFF6C757D) // Other Slate
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ManagerColors.Background)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        ManagerHeader(
            title = "BOARD MANAGER",
            searchActive = searchVisible,
            onToggleSearch = {
                searchVisible = !searchVisible
                if (!searchVisible) searchQuery = ""
            },
            actions = {
                IconButton(
                    onClick = { viewModel.autoDetectBoard() },
                    modifier = Modifier.testTag("scan_board_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Auto-detect board via USB OTG",
                        tint = ManagerColors.Primary
                    )
                }
                IconButton(
                    onClick = { showUrlDialog = true },
                    modifier = Modifier.testTag("add_board_url_chip")
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Add Board URL",
                        tint = ManagerColors.Primary
                    )
                }
            }
        )

        AnimatedVisibility(visible = searchVisible) {
            ManagerSearchField(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = "Search boards (Uno, Pico, ESP32...)",
                modifier = Modifier.padding(bottom = 12.dp)
            )
        }

        ManagerSectionLabel(text = "Categories")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(top = 8.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            categories.forEach { category ->
                ManagerChip(
                    label = category,
                    selected = selectedCategory == category,
                    accent = if (category == "All") ManagerColors.Primary else getCategoryColor(category),
                    onClick = { selectedCategory = category }
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ManagerSectionLabel(text = "Status:", modifier = Modifier.padding(end = 4.dp))
            statuses.forEach { status ->
                ManagerChip(
                    label = status,
                    selected = selectedStatus == status,
                    accent = ManagerColors.TextPrimary,
                    onClick = { selectedStatus = status },
                    modifier = Modifier.testTag("filter_${status.lowercase().replace(" ", "_")}")
                )
            }
        }

        if (isProcessing) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
                    .background(ManagerColors.Card, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 1.5.dp, color = ManagerColors.Primary)
                Spacer(modifier = Modifier.width(12.dp))
                Text("Auto-detecting board signature...", color = ManagerColors.TextSecondary, fontSize = 12.sp)
            }
        }

        // Category sections with count badges and board cards
        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
            modifier = Modifier.weight(1f)
        ) {
            if (filteredBoards.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.Build,
                            contentDescription = null,
                            tint = ManagerColors.TextSecondary.copy(alpha = 0.4f),
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("No matching boards found.", color = ManagerColors.TextSecondary, fontSize = 13.sp)
                    }
                }
            } else {
                categories.filter { it != "All" }.forEach { categoryName ->
                    val boardsInGroup = boardsByCategory[categoryName]
                    if (!boardsInGroup.isNullOrEmpty()) {
                        item(key = "header_$categoryName") {
                            ManagerSectionHeader(
                                label = categoryName,
                                count = boardsInGroup.size,
                                accent = getCategoryColor(categoryName)
                            )
                        }

                        items(boardsInGroup, key = { it.fqbn }) { board ->
                            BoardCardItem(
                                board = board,
                                activeFqbn = activeFqbn,
                                installingBoardFqbn = installingBoardFqbn,
                                updatingBoardFqbn = updatingBoardFqbn,
                                installingProgress = installingProgress,
                                installingStatusText = installingStatusText,
                                categoryColor = getCategoryColor(board.category),
                                onOpen = { viewModel.selectBoard(board) },
                                onInstall = { viewModel.installBoardSimulated(board) },
                                onUninstall = { boardToUninstall = board },
                                onUpdate = { viewModel.updateBoardSimulated(board) }
                            )
                        }
                    }
                }
            }
        }
    }

    // Confirmation Dialog for Uninstall
    if (boardToUninstall != null) {
        val board = boardToUninstall!!
        AlertDialog(
            onDismissRequest = { boardToUninstall = null },
            title = { Text("Uninstall Board Package?") },
            text = { Text("Are you sure you want to uninstall the board package for '${board.name}'? This will remove all simulated core toolchains and definitions.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.uninstallBoardSimulated(board)
                        boardToUninstall = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("UNINSTALL", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { boardToUninstall = null }) {
                    Text("CANCEL")
                }
            }
        )
    }

    if (showUrlDialog) {
        AlertDialog(
            onDismissRequest = { showUrlDialog = false },
            title = {
                Text(
                    text = "Additional Board Manager URLs",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Add third-party board manager URLs (e.g. for ESP32, ESP8266, Adafruit) to install custom board cores dynamically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    
                    var newUrl by remember { mutableStateOf("") }
                    
                    OutlinedTextField(
                        value = newUrl,
                        onValueChange = { newUrl = it },
                        label = { Text("Enter Index URL (.json)") },
                        placeholder = { Text("https://example.com/package_index.json") },
                        singleLine = true,
                        trailingIcon = {
                            if (newUrl.isNotBlank()) {
                                IconButton(onClick = { newUrl = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Clear")
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("board_url_input_field")
                    )

                    Text(
                        text = "SUGGESTED CORES:",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        letterSpacing = 0.5.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val suggestions = listOf(
                            "ESP32 Core" to "https://raw.githubusercontent.com/espressif/arduino-esp32/gh-pages/package_esp32_index.json",
                            "ESP8266 Core" to "https://arduino.esp8266.com/stable/package_esp8266com_index.json",
                            "Adafruit Boards" to "https://adafruit.github.io/arduino-board-index/package_adafruit_index.json"
                        )
                        suggestions.forEach { (name, url) ->
                            val alreadyAdded = boardManagerUrls.contains(url)
                            ElevatedFilterChip(
                                selected = alreadyAdded,
                                onClick = {
                                    if (!alreadyAdded) {
                                        newUrl = url
                                    }
                                },
                                label = { Text(name, fontSize = 10.sp) },
                                leadingIcon = {
                                    if (alreadyAdded) {
                                        Icon(Icons.Default.Check, contentDescription = "Added", modifier = Modifier.size(12.dp))
                                    }
                                },
                                modifier = Modifier.height(26.dp)
                            )
                        }
                    }

                    Button(
                        onClick = {
                            if (newUrl.isNotBlank()) {
                                viewModel.addBoardManagerUrl(newUrl.trim())
                                newUrl = ""
                            }
                        },
                        enabled = newUrl.isNotBlank(),
                        modifier = Modifier.align(Alignment.End).testTag("add_board_url_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add URL", fontSize = 12.sp)
                    }

                    if (boardManagerUrls.isNotEmpty()) {
                        Divider(modifier = Modifier.padding(vertical = 4.dp))
                        Text(
                            text = "CONFIGURED URLS (${boardManagerUrls.size}):",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 140.dp).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(boardManagerUrls.toList()) { url: String ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = url,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                                        )
                                        IconButton(
                                            onClick = { viewModel.removeBoardManagerUrl(url) },
                                            modifier = Modifier.size(24.dp).testTag("remove_url_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = "Delete",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showUrlDialog = false }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
fun BoardCardItem(
    board: ArduinoBoard,
    activeFqbn: String,
    installingBoardFqbn: String?,
    updatingBoardFqbn: String?,
    installingProgress: Float,
    installingStatusText: String,
    categoryColor: Color,
    onOpen: () -> Unit,
    onInstall: () -> Unit,
    onUninstall: () -> Unit,
    onUpdate: () -> Unit
) {
    val isActive = board.fqbn == activeFqbn
    val isInstalling = installingBoardFqbn == board.fqbn
    val isUpdating = updatingBoardFqbn == board.fqbn
    val isAnyActionBusy = installingBoardFqbn != null || updatingBoardFqbn != null
    val hasUpdate = board.isInstalled && board.version < board.latestVersion
    val tagSuffix = board.fqbn.replace(":", "_")

    ManagerCard(
        accent = categoryColor,
        highlighted = isActive,
        modifier = Modifier.testTag("board_card_$tagSuffix")
    ) {
        // Header: icon, name, status pill
        Row(verticalAlignment = Alignment.CenterVertically) {
            ManagerIconTile(icon = Icons.Default.Build, tint = categoryColor)
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = board.name,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = ManagerColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            if (isActive) {
                ManagerStatusPill(
                    text = "ACTIVE",
                    fg = ManagerColors.OnPrimary,
                    bg = ManagerColors.Primary,
                    icon = Icons.Default.Check,
                    modifier = Modifier.testTag("active_badge_$tagSuffix")
                )
            } else if (board.isInstalled) {
                ManagerStatusPill(text = "INSTALLED", fg = ManagerColors.Green)
            } else {
                ManagerStatusPill(text = "NOT INSTALLED", fg = ManagerColors.TextSecondary)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "FQBN: ${board.fqbn}",
            color = ManagerColors.TextSecondary,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = board.description,
            color = ManagerColors.TextSecondary,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        if (isInstalling || isUpdating) {
            val label = if (isInstalling) "Installing..." else "Updating..."
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .animateContentSize()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 1.5.dp,
                            color = ManagerColors.Primary
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (installingStatusText.isNotBlank()) installingStatusText else label,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = ManagerColors.Primary
                        )
                    }
                    Text(
                        text = "${(installingProgress * 100).toInt()}%",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = ManagerColors.Primary
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { installingProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = ManagerColors.Primary,
                    trackColor = ManagerColors.CardBorder
                )
            }
        } else {
            // Update notice (only when a newer package version exists)
            if (hasUpdate) {
                Spacer(modifier = Modifier.height(8.dp))
                ManagerStatusPill(
                    text = "Update available (v${board.latestVersion})",
                    fg = ManagerColors.Orange
                )
            }

            // Footer: version on the left, capsule actions on the right
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (board.isInstalled) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = ManagerColors.TextSecondary,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "v${board.version}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = ManagerColors.TextSecondary
                        )
                    }
                } else {
                    Text(
                        text = "Latest: v${board.latestVersion}",
                        fontSize = 12.sp,
                        color = ManagerColors.TextSecondary
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!board.isInstalled) {
                        ManagerActionButton(
                            text = "INSTALL",
                            icon = Icons.Default.Add,
                            style = ManagerButtonStyle.Filled,
                            enabled = !isAnyActionBusy,
                            onClick = onInstall,
                            modifier = Modifier.testTag("install_$tagSuffix")
                        )
                    } else {
                        if (hasUpdate) {
                            ManagerActionButton(
                                text = "UPDATE",
                                icon = Icons.Default.Refresh,
                                style = ManagerButtonStyle.Warning,
                                enabled = !isAnyActionBusy,
                                onClick = onUpdate,
                                modifier = Modifier.testTag("update_$tagSuffix")
                            )
                        }
                        ManagerActionButton(
                            text = "UNINSTALL",
                            icon = Icons.Default.Delete,
                            style = ManagerButtonStyle.Danger,
                            enabled = !isAnyActionBusy,
                            onClick = onUninstall,
                            modifier = Modifier.testTag("uninstall_$tagSuffix")
                        )
                        ManagerActionButton(
                            text = if (isActive) "ACTIVE" else "OPEN",
                            icon = if (isActive) Icons.Default.Check else Icons.Default.PlayArrow,
                            style = ManagerButtonStyle.Filled,
                            enabled = !isActive && !isAnyActionBusy,
                            onClick = onOpen,
                            modifier = Modifier.testTag("open_$tagSuffix")
                        )
                    }
                }
            }
        }
    }
}
