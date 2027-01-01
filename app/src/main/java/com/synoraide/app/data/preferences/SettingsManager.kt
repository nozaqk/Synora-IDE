package com.synoraide.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "synora_ide_settings")

class SettingsManager(private val context: Context) {
    companion object {
        val BOARD_FQBN = stringPreferencesKey("board_fqbn")
        val BOARD_NAME = stringPreferencesKey("board_name")
        val SERIAL_PORT = stringPreferencesKey("serial_port")
        val BAUD_RATE = intPreferencesKey("baud_rate")
        val EDITOR_FONT_SIZE = intPreferencesKey("editor_font_size")
        val LAST_OPENED_SKETCH_ID = intPreferencesKey("last_opened_sketch_id")
        val INSTALLED_BOARDS = stringSetPreferencesKey("installed_boards")
        val UPDATED_BOARDS = stringSetPreferencesKey("updated_boards")
        val PROGRAMMER = stringPreferencesKey("programmer")
        val BOARD_MANAGER_URLS = stringSetPreferencesKey("board_manager_urls")

        // Session Restoration keys
        val RESTORE_SESSION_ON_STARTUP = androidx.datastore.preferences.core.booleanPreferencesKey("restore_session_on_startup")
        val SESSION_ACTIVE_SKETCH_ID = intPreferencesKey("session_active_sketch_id")
        val SESSION_CURSOR_LINE = intPreferencesKey("session_cursor_line")
        val SESSION_CURSOR_COLUMN = intPreferencesKey("session_cursor_column")
        val SESSION_SCROLL_POSITION = intPreferencesKey("session_scroll_position")
        val SESSION_ACTIVE_TAB = stringPreferencesKey("session_active_tab")
        val SESSION_UNSAVED_CODE = stringPreferencesKey("session_unsaved_code")
        val SESSION_CLOSED_CLEANLY = androidx.datastore.preferences.core.booleanPreferencesKey("session_closed_cleanly")
    }

    val installedBoardsFlow: Flow<Set<String>> = context.dataStore.data.map { preferences ->
        preferences[INSTALLED_BOARDS] ?: setOf("arduino:avr:uno", "arduino:avr:nano", "arduino:avr:mega")
    }

    val updatedBoardsFlow: Flow<Set<String>> = context.dataStore.data.map { preferences ->
        preferences[UPDATED_BOARDS] ?: emptySet()
    }

    val boardFqbnFlow: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[BOARD_FQBN] ?: "arduino:avr:uno"
    }

    val boardNameFlow: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[BOARD_NAME] ?: "Arduino Uno"
    }

    val serialPortFlow: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[SERIAL_PORT] ?: "USB OTG Device"
    }

    val baudRateFlow: Flow<Int> = context.dataStore.data.map { preferences ->
        preferences[BAUD_RATE] ?: 9600
    }

    val editorFontSizeFlow: Flow<Int> = context.dataStore.data.map { preferences ->
        preferences[EDITOR_FONT_SIZE] ?: 14
    }

    val lastOpenedSketchIdFlow: Flow<Int?> = context.dataStore.data.map { preferences ->
        preferences[LAST_OPENED_SKETCH_ID]
    }

    val programmerFlow: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[PROGRAMMER] ?: "AVRISP mkII"
    }

    val boardManagerUrlsFlow: Flow<Set<String>> = context.dataStore.data.map { preferences ->
        preferences[BOARD_MANAGER_URLS] ?: emptySet()
    }

    val isOnlineFlow: Flow<Boolean> = callbackFlow {
        trySend(isOnline())

        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (connectivityManager == null) {
            trySend(false)
            close()
            return@callbackFlow
        }

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(true)
            }

            override fun onLost(network: Network) {
                trySend(false)
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                val hasInternet = networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                        networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                trySend(hasInternet)
            }
        }

        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        connectivityManager.registerNetworkCallback(request, callback)

        awaitClose {
            connectivityManager.unregisterNetworkCallback(callback)
        }
    }

    suspend fun setBoard(name: String, fqbn: String) {
        context.dataStore.edit { preferences ->
            preferences[BOARD_NAME] = name
            preferences[BOARD_FQBN] = fqbn
        }
    }

    suspend fun setSerialPort(port: String) {
        context.dataStore.edit { preferences ->
            preferences[SERIAL_PORT] = port
        }
    }

    suspend fun setBaudRate(baudRate: Int) {
        context.dataStore.edit { preferences ->
            preferences[BAUD_RATE] = baudRate
        }
    }

    suspend fun setEditorFontSize(fontSize: Int) {
        context.dataStore.edit { preferences ->
            preferences[EDITOR_FONT_SIZE] = fontSize
        }
    }

    suspend fun setLastOpenedSketchId(id: Int?) {
        context.dataStore.edit { preferences ->
            if (id == null) {
                preferences.remove(LAST_OPENED_SKETCH_ID)
            } else {
                preferences[LAST_OPENED_SKETCH_ID] = id
            }
        }
    }

    suspend fun setProgrammer(programmer: String) {
        context.dataStore.edit { preferences ->
            preferences[PROGRAMMER] = programmer
        }
    }

    suspend fun installBoard(fqbn: String) {
        context.dataStore.edit { preferences ->
            val current = preferences[INSTALLED_BOARDS] ?: setOf("arduino:avr:uno", "arduino:avr:nano", "arduino:avr:mega")
            preferences[INSTALLED_BOARDS] = current + fqbn
        }
    }

    suspend fun uninstallBoard(fqbn: String) {
        context.dataStore.edit { preferences ->
            val current = preferences[INSTALLED_BOARDS] ?: setOf("arduino:avr:uno", "arduino:avr:nano", "arduino:avr:mega")
            preferences[INSTALLED_BOARDS] = current - fqbn
            
            // Also clean up update state if it was uninstalled
            val currentUpdates = preferences[UPDATED_BOARDS] ?: emptySet()
            preferences[UPDATED_BOARDS] = currentUpdates - fqbn
        }
    }

    suspend fun updateBoardVersion(fqbn: String) {
        context.dataStore.edit { preferences ->
            val current = preferences[UPDATED_BOARDS] ?: emptySet()
            preferences[UPDATED_BOARDS] = current + fqbn
        }
    }

    // Session Flows
    val restoreSessionOnStartupFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[RESTORE_SESSION_ON_STARTUP] ?: true
    }

    val sessionActiveSketchIdFlow: Flow<Int?> = context.dataStore.data.map { preferences ->
        preferences[SESSION_ACTIVE_SKETCH_ID]
    }

    val sessionCursorLineFlow: Flow<Int> = context.dataStore.data.map { preferences ->
        preferences[SESSION_CURSOR_LINE] ?: 1
    }

    val sessionCursorColumnFlow: Flow<Int> = context.dataStore.data.map { preferences ->
        preferences[SESSION_CURSOR_COLUMN] ?: 1
    }

    val sessionScrollPositionFlow: Flow<Int> = context.dataStore.data.map { preferences ->
        preferences[SESSION_SCROLL_POSITION] ?: 0
    }

    val sessionActiveTabFlow: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[SESSION_ACTIVE_TAB] ?: "EDITOR"
    }

    val sessionUnsavedCodeFlow: Flow<String?> = context.dataStore.data.map { preferences ->
        preferences[SESSION_UNSAVED_CODE]
    }

    val sessionClosedCleanlyFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[SESSION_CLOSED_CLEANLY] ?: true
    }

    suspend fun setRestoreSessionOnStartup(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[RESTORE_SESSION_ON_STARTUP] = enabled
        }
    }

    suspend fun saveSession(
        activeSketchId: Int?,
        cursorLine: Int,
        cursorColumn: Int,
        scrollPosition: Int,
        activeTab: String,
        unsavedCode: String?,
        closedCleanly: Boolean
    ) {
        context.dataStore.edit { preferences ->
            if (activeSketchId != null) {
                preferences[SESSION_ACTIVE_SKETCH_ID] = activeSketchId
            } else {
                preferences.remove(SESSION_ACTIVE_SKETCH_ID)
            }
            preferences[SESSION_CURSOR_LINE] = cursorLine
            preferences[SESSION_CURSOR_COLUMN] = cursorColumn
            preferences[SESSION_SCROLL_POSITION] = scrollPosition
            preferences[SESSION_ACTIVE_TAB] = activeTab
            if (unsavedCode != null) {
                preferences[SESSION_UNSAVED_CODE] = unsavedCode
            } else {
                preferences.remove(SESSION_UNSAVED_CODE)
            }
            preferences[SESSION_CLOSED_CLEANLY] = closedCleanly
        }
    }

    suspend fun setSessionClosedCleanly(closedCleanly: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[SESSION_CLOSED_CLEANLY] = closedCleanly
        }
    }

    fun isOnline(): Boolean {
        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
        if (connectivityManager != null) {
            val capabilities = connectivityManager.getNetworkCapabilities(connectivityManager.activeNetwork)
            if (capabilities != null) {
                return capabilities.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) ||
                        capabilities.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) ||
                        capabilities.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)
            }
        }
        return false
    }

    suspend fun addBoardManagerUrl(url: String) {
        context.dataStore.edit { preferences ->
            val current = preferences[BOARD_MANAGER_URLS] ?: emptySet()
            preferences[BOARD_MANAGER_URLS] = current + url
        }
    }

    suspend fun removeBoardManagerUrl(url: String) {
        context.dataStore.edit { preferences ->
            val current = preferences[BOARD_MANAGER_URLS] ?: emptySet()
            preferences[BOARD_MANAGER_URLS] = current - url
        }
    }
}
