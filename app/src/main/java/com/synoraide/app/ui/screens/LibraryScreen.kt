package com.synoraide.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.synoraide.app.data.database.LibraryEntity
import com.synoraide.app.ui.components.*
import com.synoraide.app.ui.viewmodel.IdeViewModel
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: IdeViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current

    val searchQuery by viewModel.librarySearchQuery.collectAsStateWithLifecycle()
    val activeFilter by viewModel.libraryFilter.collectAsStateWithLifecycle()
    val activeCategory by viewModel.libraryCategory.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshingLibraries.collectAsStateWithLifecycle()
    val libraries by viewModel.libraryList.collectAsStateWithLifecycle()
    val suggestions by viewModel.autocompleteSuggestions.collectAsStateWithLifecycle()
    val installingLibraryName by viewModel.installingLibraryName.collectAsStateWithLifecycle()
    val installProgress by viewModel.installingProgress.collectAsStateWithLifecycle()
    val installStatusText by viewModel.installingStatusText.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()

    var selectedLibraryForDetails by remember { mutableStateOf<LibraryEntity?>(null) }
    var libraryToUninstallConfirm by remember { mutableStateOf<LibraryEntity?>(null) }
    var searchVisible by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    // Zip Picker Launcher
    val zipPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { viewModel.importLibraryZip(it) }
    }

    // Main Scaffold with Floating Action Button to Import Libraries
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ManagerColors.Background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            FloatingActionButton(
                onClick = { zipPickerLauncher.launch("application/zip") },
                containerColor = ManagerColors.Primary,
                contentColor = ManagerColors.OnPrimary,
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = "Import ZIP")
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(ManagerColors.Background)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            ManagerHeader(
                title = "LIBRARY MANAGER",
                searchActive = searchVisible,
                onToggleSearch = {
                    searchVisible = !searchVisible
                    if (!searchVisible) viewModel.setLibrarySearchQuery("")
                },
                actions = {
                    IconButton(
                        onClick = {
                            keyboardController?.hide()
                            viewModel.refreshLibrariesIndex()
                        },
                        modifier = Modifier.testTag("scan_library_button")
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = ManagerColors.Primary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Scan and refresh libraries",
                                tint = ManagerColors.Primary
                            )
                        }
                    }
                }
            )

            // Search field with autocomplete suggestions
            AnimatedVisibility(visible = searchVisible) {
                Column {
                    ManagerSearchField(
                        query = searchQuery,
                        onQueryChange = { viewModel.setLibrarySearchQuery(it) },
                        placeholder = "Search libraries (e.g. DHT, Servo, WiFi)",
                        onSearch = { keyboardController?.hide() },
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    AnimatedVisibility(
                        visible = suggestions.isNotEmpty(),
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = ManagerColors.Card,
                            border = androidx.compose.foundation.BorderStroke(1.dp, ManagerColors.CardBorder)
                        ) {
                            Column {
                                suggestions.forEach { suggestion ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                viewModel.setLibrarySearchQuery(suggestion)
                                                keyboardController?.hide()
                                            }
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Search,
                                            contentDescription = null,
                                            tint = ManagerColors.TextSecondary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = suggestion,
                                            fontSize = 13.sp,
                                            color = ManagerColors.TextPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Status filter row
            val filters = listOf(
                "All", "Installed", "Not Installed", "Missing", "Updates Available",
                "Favorites", "Recently Installed", "Board Package Library", "User Library", "Built-in Library"
            )
            ManagerSectionLabel(text = "Status", modifier = Modifier.padding(top = 8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 8.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                filters.forEach { filter ->
                    ManagerChip(
                        label = filter,
                        selected = activeFilter == filter,
                        accent = ManagerColors.TextPrimary,
                        onClick = { viewModel.setLibraryFilter(filter) }
                    )
                }
            }

            // Category row
            val categories = listOf("All", "Sensors", "Displays", "Communication", "IoT", "Networking", "LEDs", "Motors & Robotics", "Storage", "Audio", "Utility", "Others")
            ManagerSectionLabel(text = "Categories")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 8.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                categories.forEach { category ->
                    ManagerChip(
                        label = category,
                        selected = activeCategory == category,
                        accent = if (category == "All") ManagerColors.Primary else libraryAccent(category),
                        onClick = { viewModel.setLibraryCategory(category) }
                    )
                }
            }

            // Library cards list
            if (libraries.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = "Empty list",
                            tint = ManagerColors.TextSecondary.copy(alpha = 0.4f),
                            modifier = Modifier.size(54.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = if (searchQuery.isBlank() && activeFilter == "All" && activeCategory == "All")
                                "Syncing libraries Index offline..."
                            else
                                "No libraries matched your search criteria.",
                            color = ManagerColors.TextSecondary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(bottom = 80.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(libraries, key = { it.name }) { lib ->
                        LibraryCard(
                            library = lib,
                            onFavoriteToggle = { viewModel.toggleLibraryFavorite(lib) },
                            onInstallClick = { viewModel.installLibrary(lib) },
                            onUninstallClick = { libraryToUninstallConfirm = lib },
                            onUpdateClick = { viewModel.updateLibrary(lib) },
                            onDetailsClick = { selectedLibraryForDetails = lib }
                        )
                    }
                }
            }
        }
    }

    // Installing / Importing progress dialog
    if (installingLibraryName != null) {
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        progress = installProgress,
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.5.dp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Working on Library...",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Task: $installingLibraryName",
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = installProgress,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(4.dp))
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = installStatusText,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        )
    }

    // Detail Dialog Sheet
    if (selectedLibraryForDetails != null) {
        val lib = selectedLibraryForDetails!!
        AlertDialog(
            onDismissRequest = { selectedLibraryForDetails = null },
            confirmButton = {
                TextButton(onClick = { selectedLibraryForDetails = null }) {
                    Text("Close")
                }
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = getCategoryIcon(lib.category),
                        contentDescription = lib.category,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(lib.name, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("by ${lib.author}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(androidx.compose.foundation.rememberScrollState())
                ) {
                    // Quick stats
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Latest Version", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("v${lib.version}", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                        Column {
                            Text("License", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(lib.license ?: "MIT", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                        Column {
                            Text("Category", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(lib.category, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text("Description", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Text(lib.description, fontSize = 13.sp, modifier = Modifier.padding(vertical = 4.dp))

                    Spacer(modifier = Modifier.height(10.dp))

                    Text("Compatible Boards", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Text(lib.compatibleBoards, fontSize = 13.sp, modifier = Modifier.padding(vertical = 4.dp))

                    if (lib.dependencies != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Dependencies", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Text(lib.dependencies, fontSize = 13.sp, modifier = Modifier.padding(vertical = 4.dp))
                    }

                    if (lib.changelog != null) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Text("Release History / Changelog", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            Text(
                                text = lib.changelog,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Pre-defined Example sketches block
                    Text("Pre-baked Examples", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
                    Text("Double tap an example to load it in the Editor workspace.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(6.dp))

                    val examples = getExamplesList(lib.name)
                    if (examples.isEmpty()) {
                        Text("No examples bundled with this package.", fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
                    } else {
                        examples.forEach { (exName, exCode) ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = CardDefaults.outlinedCardBorder(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .clickable {
                                        viewModel.createSketchFromExample(lib.name, exName, exCode)
                                        selectedLibraryForDetails = null
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Build, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(exName, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = "Load in Editor",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        )
    }

    // Uninstall Confirmation Dialog
    if (libraryToUninstallConfirm != null) {
        val lib = libraryToUninstallConfirm!!
        AlertDialog(
            onDismissRequest = { libraryToUninstallConfirm = null },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.uninstallLibrary(lib)
                        libraryToUninstallConfirm = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Uninstall")
                }
            },
            dismissButton = {
                TextButton(onClick = { libraryToUninstallConfirm = null }) {
                    Text("Cancel")
                }
            },
            title = { Text("Confirm Uninstall") },
            text = { Text("Are you sure you want to completely uninstall library '${lib.name}'? This will delete all local headers and components.") }
        )
    }
}

fun getLibrarySourceType(library: LibraryEntity): String {
    if (library.isImported) return "User"
    val boardPackageLibs = setOf(
        "ESP8266WiFi", "ESP8266WebServer", "ESP8266mDNS", "Preferences", "WiFiClientSecure", "HTTPClient", "WebServer"
    )
    val builtInLibs = setOf(
        "Wire", "SPI", "LiquidCrystal", "Servo", "SD", "EEPROM"
    )
    return when {
        boardPackageLibs.contains(library.name) -> "Board Package"
        builtInLibs.contains(library.name) -> "Built-in"
        else -> "User"
    }
}

@Composable
fun LibraryCard(
    library: LibraryEntity,
    onFavoriteToggle: () -> Unit,
    onInstallClick: () -> Unit,
    onUninstallClick: () -> Unit,
    onUpdateClick: () -> Unit,
    onDetailsClick: () -> Unit
) {
    val accent = if (library.isInstalled) ManagerColors.Green else libraryAccent(library.category)
    val sourceType = getLibrarySourceType(library)
    val sourceColor = when (sourceType) {
        "Built-in" -> Color(0xFF5B8DEF)
        "Board Package" -> ManagerColors.Orange
        else -> ManagerColors.TextSecondary
    }
    val hasUpdate = library.isInstalled && library.installedVersion != library.version

    ManagerCard(
        accent = accent,
        highlighted = library.isInstalled
    ) {
        // Header: icon, name/author, favourite
        Row(verticalAlignment = Alignment.CenterVertically) {
            ManagerIconTile(icon = getCategoryIcon(library.category), tint = accent)
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = library.name,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = ManagerColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "by ${library.author}",
                    fontSize = 12.sp,
                    color = ManagerColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onFavoriteToggle,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = if (library.isFavorite) Icons.Default.Star else Icons.Default.FavoriteBorder,
                    contentDescription = "Favorite",
                    tint = if (library.isFavorite) Color(0xFFFFB300) else ManagerColors.TextSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Tags row: category, source, downloads, install/version state
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ManagerStatusPill(text = library.category, fg = accent)
            ManagerStatusPill(text = sourceType.uppercase(), fg = sourceColor)
            Spacer(modifier = Modifier.weight(1f))
            if (library.isInstalled) {
                ManagerStatusPill(text = "INSTALLED v${library.installedVersion}", fg = ManagerColors.Green)
            } else {
                Text(
                    text = "v${library.version}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = ManagerColors.TextSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = library.description,
            color = ManagerColors.TextSecondary,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        if (library.downloadCount > 0) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = null,
                    tint = ManagerColors.TextSecondary,
                    modifier = Modifier.size(11.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "${formatDownloads(library.downloadCount)} downloads",
                    fontSize = 11.sp,
                    color = ManagerColors.TextSecondary,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // Footer actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End
        ) {
            ManagerActionButton(
                text = "DETAILS",
                icon = Icons.Default.Info,
                style = ManagerButtonStyle.Ghost,
                onClick = onDetailsClick
            )
            Spacer(modifier = Modifier.width(6.dp))
            if (library.isInstalled) {
                if (hasUpdate) {
                    ManagerActionButton(
                        text = "UPDATE",
                        icon = Icons.Default.Refresh,
                        style = ManagerButtonStyle.Warning,
                        onClick = onUpdateClick
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                ManagerActionButton(
                    text = "UNINSTALL",
                    icon = Icons.Default.Delete,
                    style = ManagerButtonStyle.Danger,
                    onClick = onUninstallClick
                )
            } else {
                ManagerActionButton(
                    text = "INSTALL",
                    icon = Icons.Default.Add,
                    style = ManagerButtonStyle.Filled,
                    onClick = onInstallClick
                )
            }
        }
    }
}

// Accent colour per library category, used for chips and card strips
private fun libraryAccent(category: String): Color {
    return when (category) {
        "Sensors" -> ManagerColors.Cyan
        "Displays" -> ManagerColors.Primary
        "Communication" -> ManagerColors.Green
        "IoT" -> ManagerColors.Orange
        "Networking" -> Color(0xFF2EC4B6)
        "LEDs" -> Color(0xFFFFD60A)
        "Motors & Robotics" -> ManagerColors.Danger
        "Storage" -> Color(0xFF5B8DEF)
        "Audio" -> Color(0xFFF472B6)
        "Utility" -> ManagerColors.TextSecondary
        else -> Color(0xFF7C8A99)
    }
}

// Utility mapper to get representative Material Symbol/Icon per Category
private fun getCategoryIcon(category: String): ImageVector {
    return when (category) {
        "Sensors" -> Icons.Default.Info
        "Displays" -> Icons.Default.PlayArrow
        "Communication" -> Icons.Default.Share
        "IoT" -> Icons.Default.Refresh
        "Networking" -> Icons.Default.Send
        "LEDs" -> Icons.Default.Star
        "Motors & Robotics" -> Icons.Default.Build
        "Storage" -> Icons.Default.Check
        "Audio" -> Icons.Default.PlayArrow
        "Utility" -> Icons.Default.Build
        else -> Icons.Default.Info
    }
}

// Format downloads numbers cleanly (e.g. 1.2M, 520K)
private fun formatDownloads(count: Int): String {
    return when {
        count >= 1_000_000 -> "${"%.1f".format(count / 1_000_000f)}M"
        count >= 1_000 -> "${count / 1_000}K"
        else -> count.toString()
    }
}

// Bundle pre-cooked examples for standard libraries to facilitate direct editor loading
private fun getExamplesList(libraryName: String): List<Pair<String, String>> {
    return when (libraryName) {
        "DHT sensor library" -> listOf(
            "DHTtester" to """
                // DHT Temperature & Humidity Sensor Tester
                #include "DHT.h"
                
                #define DHTPIN 2     // Digital pin connected to the DHT sensor
                #define DHTTYPE DHT22   // DHT 22 (AM2302), AM2321
                
                DHT dht(DHTPIN, DHTTYPE);
                
                void setup() {
                  Serial.begin(9600);
                  Serial.println(F("DHTxx test!"));
                  dht.begin();
                }
                
                void loop() {
                  delay(2000);
                  float h = dht.readHumidity();
                  float t = dht.readTemperature();
                  
                  if (isnan(h) || isnan(t)) {
                    Serial.println(F("Failed to read from DHT sensor!"));
                    return;
                  }
                  
                  Serial.print(F("Humidity: "));
                  Serial.print(h);
                  Serial.print(F("%  Temperature: "));
                  Serial.print(t);
                  Serial.println(F("°C "));
                }
            """.trimIndent()
        )
        "Servo" -> listOf(
            "Sweep" to """
                // Servo Sweep Example sketch
                #include <Servo.h>
                
                Servo myservo;  // create servo object to control a servo
                int pos = 0;    // variable to store the servo position
                
                void setup() {
                  myservo.attach(9);  // attaches the servo on pin 9 to the servo object
                }
                
                void loop() {
                  for (pos = 0; pos <= 180; pos += 1) { // goes from 0 degrees to 180 degrees
                    myservo.write(pos);              // tell servo to go to position in variable 'pos'
                    delay(15);                       // waits 15ms for the servo to reach the position
                  }
                  for (pos = 180; pos >= 0; pos -= 1) { // goes from 180 degrees to 0 degrees
                    myservo.write(pos);              // tell servo to go to position in variable 'pos'
                    delay(15);                       // waits 15ms for the servo to reach the position
                  }
                }
            """.trimIndent(),
            "Knob" to """
                // Servo Knob Control
                #include <Servo.h>
                
                Servo myservo;
                int potpin = 0;  // analog pin used to connect the potentiometer
                int val;         // variable to read the value from the analog pin
                
                void setup() {
                  myservo.attach(9);
                }
                
                void loop() {
                  val = analogRead(potpin);            // reads the value of the potentiometer (value between 0 and 1023)
                  val = map(val, 0, 1023, 0, 180);     // scale it to use it with the servo (value between 0 and 180)
                  myservo.write(val);                  // sets the servo position according to the scaled value
                  delay(15);                           // waits for the servo to get there
                }
            """.trimIndent()
        )
        "ArduinoJson" -> listOf(
            "ParserExample" to """
                // ArduinoJson Parsing Example
                #include <ArduinoJson.h>
                
                void setup() {
                  Serial.begin(9600);
                  while (!Serial) continue;
                  
                  StaticJsonDocument<200> doc;
                  char json[] = "{\"sensor\":\"gps\",\"time\":1351824120,\"data\":[48.75608,2.302038]}";
                  
                  DeserializationError error = deserializeJson(doc, json);
                  
                  if (error) {
                    Serial.print(F("deserializeJson() failed: "));
                    Serial.println(error.f_str());
                    return;
                  }
                  
                  const char* sensor = doc["sensor"];
                  long time = doc["time"];
                  double latitude = doc["data"][0];
                  double longitude = doc["data"][1];
                  
                  Serial.println(sensor);
                  Serial.println(time);
                  Serial.println(latitude, 6);
                  Serial.println(longitude, 6);
                }
                
                void loop() {
                  // Not used
                }
            """.trimIndent()
        )
        "Adafruit NeoPixel" -> listOf(
            "Simple" to """
                // Adafruit NeoPixel Simple Example
                #include <Adafruit_NeoPixel.h>
                
                #define PIN        6
                #define NUMPIXELS 16
                
                Adafruit_NeoPixel pixels(NUMPIXELS, PIN, NEO_GRB + NEO_KHZ800);
                
                void setup() {
                  pixels.begin();
                }
                
                void loop() {
                  pixels.clear();
                  for(int i=0; i<NUMPIXELS; i++) {
                    pixels.setPixelColor(i, pixels.Color(0, 150, 0));
                    pixels.show();
                    delay(500);
                  }
                }
            """.trimIndent()
        )
        "FastLED" -> listOf(
            "Blinky" to """
                // FastLED Simple Blinky example
                #include <FastLED.h>
                
                #define NUM_LEDS 60
                #define DATA_PIN 6
                
                CRGB leds[NUM_LEDS];
                
                void setup() { 
                    FastLED.addLeds<NEOPIXEL, DATA_PIN>(leds, NUM_LEDS);
                }
                
                void loop() { 
                  leds[0] = CRGB::Red; 
                  FastLED.show(); 
                  delay(500); 
                  leds[0] = CRGB::Black; 
                  FastLED.show(); 
                  delay(500); 
                }
            """.trimIndent()
        )
        "LiquidCrystal_I2C" -> listOf(
            "HelloWorld" to """
                // LiquidCrystal_I2C Hello World example
                #include <Wire.h> 
                #include <LiquidCrystal_I2C.h>
                
                LiquidCrystal_I2C lcd(0x27,16,2);  // set the LCD address to 0x27 for a 16 chars and 2 line display
                
                void setup() {
                  lcd.init();                      // initialize the lcd 
                  lcd.backlight();
                  lcd.setCursor(0,0);
                  lcd.print("Hello, world!");
                  lcd.setCursor(0,1);
                  lcd.print("Synora IDE Manager");
                }
                
                void loop() {
                }
            """.trimIndent()
        )
        "WiFi" -> listOf(
            "ConnectWiFi" to """
                // WiFi Connection Example
                #include <WiFi.h>
                
                const char* ssid = "yourNetwork";
                const char* password = "yourPassword";
                
                void setup() {
                  Serial.begin(115200);
                  delay(10);
                  
                  Serial.print("Connecting to ");
                  Serial.println(ssid);
                  WiFi.begin(ssid, password);
                  
                  while (WiFi.status() != WL_CONNECTED) {
                    delay(500);
                    Serial.print(".");
                  }
                  
                  Serial.println("");
                  Serial.println("WiFi connected!");
                  Serial.print("IP address: ");
                  Serial.println(WiFi.localIP());
                }
                
                void loop() {
                }
            """.trimIndent()
        )
        else -> emptyList()
    }
}
