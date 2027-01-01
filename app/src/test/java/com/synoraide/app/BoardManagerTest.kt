package com.synoraide.app

import com.synoraide.app.ui.viewmodel.BoardDefinitions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardManagerTest {

    @Test
    fun `test BoardDefinitions contains at least 100 boards`() {
        val totalBoards = BoardDefinitions.ALL_BOARDS.size
        assertTrue("BoardDefinitions should contain at least 100 boards, but contains $totalBoards", totalBoards >= 100)
    }

    @Test
    fun `test BoardDefinitions has all 9 categories`() {
        val expectedCategories = setOf(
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
        val actualCategories = BoardDefinitions.ALL_BOARDS.map { it.category }.toSet()
        
        for (category in expectedCategories) {
            assertTrue("Category '$category' should be present in BoardDefinitions", actualCategories.contains(category))
        }
    }

    @Test
    fun `test default active boards are valid`() {
        val allBoards = BoardDefinitions.ALL_BOARDS
        
        val uno = allBoards.find { it.fqbn == "arduino:avr:uno" }
        val nano = allBoards.find { it.fqbn == "arduino:avr:nano" }
        val mega = allBoards.find { it.fqbn == "arduino:avr:mega" }
        
        assertTrue("Arduino Uno R3 should be present", uno != null)
        assertTrue("Arduino Nano should be present", nano != null)
        assertTrue("Arduino Mega 2560 should be present", mega != null)
        
        assertEquals("Arduino Uno R3", uno?.name)
        assertEquals("Arduino Nano", nano?.name)
        assertEquals("Arduino Mega 2560", mega?.name)
    }

    @Test
    fun `test updates are available when current version is less than latest version`() {
        val allBoards = BoardDefinitions.ALL_BOARDS
        
        val uno = allBoards.find { it.fqbn == "arduino:avr:uno" }!!
        assertTrue("Uno R3 should have an update available", uno.version < uno.latestVersion)
        
        val leonardo = allBoards.find { it.fqbn == "arduino:avr:leonardo" }!!
        assertTrue("Leonardo should be up to date", leonardo.version == leonardo.latestVersion)
    }
}
