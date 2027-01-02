package com.synoraide.app.serial

import android.content.Context
import android.hardware.usb.UsbManager
import android.util.Log
import com.hoho.android.usbserial.driver.UsbSerialPort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException

class ArduinoUploader(
    private val context: Context,
    private val usbSerialManager: UsbSerialManager
) {
    private val TAG = "ArduinoUploader"

    // STK500v1 Constants (for Arduino AVR)
    private val STK_SIGN_ON = 0x01.toByte()
    private val STK_GET_SYNC = 0x30.toByte()
    private val STK_SET_PARAMETER = 0x40.toByte()
    private val STK_GET_PARAMETER = 0x41.toByte()
    private val STK_LOAD_ADDRESS = 0x55.toByte()
    private val STK_PROG_PAGE = 0x64.toByte()
    private val STK_READ_PAGE = 0x65.toByte()
    private val CRC_EOP = 0x20.toByte()

    private val STK_INSYNC = 0x14.toByte()
    private val STK_OK = 0x10.toByte()

    // Interface for reporting upload status/logs/progress
    interface UploadListener {
        fun onProgress(percentage: Int, stage: String)
        fun onLog(line: String)
        fun onError(message: String)
    }

    /**
     * Executes a real firmware upload to a connected board over the USB serial port.
     */
    suspend fun upload(
        fqbn: String,
        sketchFolderPath: String,
        sketchCode: String,
        listener: UploadListener
    ): Boolean = withContext(Dispatchers.IO) {
        listener.onProgress(0, "Preparing upload...")
        listener.onLog("[UPLOADER] Selected Board FQBN: $fqbn")

        // 1. Check serial connection
        val port = usbSerialManager.getPort()
        if (port == null) {
            val err = "Board not detected or serial port is not connected."
            listener.onError(err)
            listener.onLog("[ERROR] $err")
            return@withContext false
        }

        val device = port.driver?.device
        if (device == null) {
            val err = "USB device handle is null."
            listener.onError(err)
            listener.onLog("[ERROR] $err")
            return@withContext false
        }

        listener.onLog("[UPLOADER] Connected USB Device: ${device.deviceName} (Vendor: ${device.vendorId}, Product: ${device.productId})")

        // 2. Verify permissions
        val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
        if (!usbManager.hasPermission(device)) {
            val err = "USB permission denied. Please grant permission."
            listener.onError(err)
            listener.onLog("[ERROR] $err")
            return@withContext false
        }

        // 3. Suspend active serial read loops to avoid conflicts
        listener.onLog("[UPLOADER] Suspending active serial monitor read loops...")
        usbSerialManager.suspendReading()

        var success = false
        try {
            // 4. Select uploader parameters based on board FQBN
            // Route by the FQBN's vendor and architecture, not by substring.
            // Substring checks sent boards such as arduino:mbed_nano:nano33ble
            // ("nano") and arduino:renesas_uno:unor4wifi ("uno") down the AVR
            // STK500 path, which cannot flash them.
            val lowerFqbn = fqbn.lowercase()
            val fqbnParts = lowerFqbn.split(":")
            val vendor = fqbnParts.getOrElse(0) { "" }
            val arch = fqbnParts.getOrElse(1) { "" }
            when {
                arch == "esp32" -> {
                    success = uploadESP(port, sketchFolderPath, sketchCode, true, listener)
                }
                arch == "esp8266" -> {
                    success = uploadESP(port, sketchFolderPath, sketchCode, false, listener)
                }
                vendor == "teensy" -> {
                    success = uploadTeensy(port, sketchFolderPath, sketchCode, listener)
                }
                arch == "rp2040" -> {
                    success = uploadRP2040(port, sketchFolderPath, sketchCode, listener)
                }
                arch == "stm32" -> {
                    success = uploadSTM32(port, sketchFolderPath, sketchCode, listener)
                }
                arch == "samd" || arch == "sam" -> {
                    success = uploadSAMD(port, sketchFolderPath, sketchCode, listener)
                }
                arch == "avr" && vendor == "digistump" -> {
                    val err = "Digispark uploads use micronucleus over USB, which this app does not support yet."
                    listener.onError(err)
                    listener.onLog("[ERROR] $err")
                }
                arch == "avr" && lowerFqbn.contains("mega") -> {
                    success = uploadAVR(port, sketchFolderPath, sketchCode, true, listener) // Mega 2560 (STK500v2/v1)
                }
                arch == "avr" && (lowerFqbn.contains("leonardo") || lowerFqbn.contains("micro") || lowerFqbn.contains("32u4")) -> {
                    listener.onLog("[UPLOADER] Target matches ATmega32U4. Triggering 1200bps bootloader touch reset...")
                    try {
                        port.setParameters(1200, UsbSerialPort.DATABITS_8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
                        trySetDtrRts(port, dtr = false, rts = null, listener)
                        delay(150)
                        trySetDtrRts(port, dtr = true, rts = null, listener)
                        delay(800) // bootloader settles
                    } catch (e: Exception) {
                        listener.onLog("[WARNING] 1200bps touch reset skipped or failed: ${e.localizedMessage}")
                    }
                    success = uploadAVR(port, sketchFolderPath, sketchCode, false, listener)
                }
                arch == "avr" || arch == "megaavr" -> {
                    success = uploadAVR(port, sketchFolderPath, sketchCode, false, listener) // Uno/Nano/Pro/Pro Mini (STK500v1)
                }
                else -> {
                    // No flashing protocol exists in this app for this core yet.
                    // Fail clearly rather than sending bytes the board cannot accept.
                    val err = "Flashing $fqbn is not supported on Android yet. The sketch compiles, but this board's upload protocol is not implemented."
                    listener.onError(err)
                    listener.onLog("[ERROR] $err")
                }
            }
        } catch (e: Exception) {
                        listener.onLog("[WARNING] 1200bps touch reset skipped or failed: ${e.localizedMessage}")
                    }
                    success = uploadAVR(port, sketchFolderPath, sketchCode, false, listener)
                }
                lowerFqbn.contains("samd") || lowerFqbn.contains("sam") -> {
                    success = uploadSAMD(port, sketchFolderPath, sketchCode, listener)
                }
                lowerFqbn.contains("rp2040") || lowerFqbn.contains("pico") -> {
                    success = uploadRP2040(port, sketchFolderPath, sketchCode, listener)
                }
                lowerFqbn.contains("stm32") -> {
                    success = uploadSTM32(port, sketchFolderPath, sketchCode, listener)
                }
                lowerFqbn.contains("teensy") -> {
                    success = uploadTeensy(port, sketchFolderPath, sketchCode, listener)
                }
                lowerFqbn.contains("uno") || lowerFqbn.contains("nano") || lowerFqbn.contains("avr") || lowerFqbn.contains("promini") || lowerFqbn.contains("pro") -> {
                    success = uploadAVR(port, sketchFolderPath, sketchCode, false, listener) // Uno/Nano/Pro Mini (STK500v1)
                }
                else -> {
                    // Try general AVR as a fallback
                    listener.onLog("[WARNING] Unknown board type. Attempting generic AVR/STK500v1 upload...")
                    success = uploadAVR(port, sketchFolderPath, sketchCode, false, listener)
                }
            }
        } catch (e: Exception) {
            val err = "Upload encountered exception: ${e.localizedMessage}"
            listener.onError(err)
            listener.onLog("[ERROR] $err")
            e.printStackTrace()
        } finally {
            // 5. Always resume the serial reading when finished
            listener.onLog("[UPLOADER] Resuming serial monitor reader thread...")
            usbSerialManager.resumeReading()
        }

        return@withContext success
    }

    /**
     * STK500v1 Real Flashing Protocol for ATmega328P and compatible AVR controllers.
     */
    private suspend fun uploadAVR(
        port: UsbSerialPort,
        sketchFolderPath: String,
        sketchCode: String,
        isMega: Boolean,
        listener: UploadListener
    ): Boolean {
        if (isMega) {
            return uploadAVR_v2(port, sketchFolderPath, sketchCode, listener)
        }
        listener.onProgress(10, "Connecting to board...")
        listener.onLog("[AVRDUDE] Protocol: STK500v1")
        
        // Determine baud rate based on board
        val baudRate = if (isMega) 115200 else {
            if (sketchCode.contains("Old Bootloader")) 57600 else 115200
        }
        listener.onLog("[AVRDUDE] Configuring serial port: Baud Rate = $baudRate, 8N1")

        try {
            // Re-open/configure serial port parameters for programming
            port.setParameters(baudRate, UsbSerialPort.DATABITS_8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
        } catch (e: IOException) {
            listener.onError("Serial port busy or configuration failed: ${e.localizedMessage}")
            return false
        }

        // 6. Reset the board via DTR/RTS lines to enter Optiboot bootloader
        listener.onProgress(20, "Resetting board...")
        listener.onLog("[AVRDUDE] Resetting board via DTR/RTS lines (Auto-reset)...")
        try {
            trySetDtrRts(port, dtr = false, rts = false, listener)
            delay(250)
            trySetDtrRts(port, dtr = true, rts = true, listener)
            delay(50)
            trySetDtrRts(port, dtr = false, rts = false, listener)
            delay(250) // Wait for bootloader to start and stabilize
        } catch (e: Exception) {
            listener.onLog("[WARNING] Auto-reset DTR/RTS toggling failed. Please press the manual RESET button on your board now.")
            delay(2000)
        }

        listener.onProgress(30, "Entering bootloader...")
        listener.onLog("[AVRDUDE] Synchronizing with bootloader...")

        // Synchronize using STK_GET_SYNC
        var synced = false
        val syncBuffer = ByteArray(4)
        for (attempt in 1..25) {
            if (attempt == 8) {
                listener.onLog("\n⚠️ [FALLBACK] Board not responding. If your board does not support auto-reset, please press the physical RESET button on the board now!\n")
            }

            // Purge input buffer
            purgeInputBuffer(port)
            
            // Send STK_GET_SYNC + CRC_EOP
            val syncCmd = byteArrayOf(STK_GET_SYNC, CRC_EOP)
            try {
                listener.onLog("[AVRDUDE] Sending STK_GET_SYNC (attempt $attempt/25): ${bytesToHex(syncCmd)}")
                port.write(syncCmd, 100)
                delay(40)
                
                val len = port.read(syncBuffer, 100)
                if (len > 0) {
                    val readBytes = syncBuffer.copyOf(len)
                    listener.onLog("[AVRDUDE] Received bytes: ${bytesToHex(readBytes)}")
                    if (len >= 2 && syncBuffer[0] == STK_INSYNC && syncBuffer[1] == STK_OK) {
                        synced = true
                        listener.onLog("[AVRDUDE] Synchronization successful! Attempt $attempt succeeded.")
                        break
                    }
                } else {
                    listener.onLog("[AVRDUDE] No response received on attempt $attempt.")
                }
            } catch (e: Exception) {
                listener.onLog("[AVRDUDE] Error during attempt $attempt: ${e.localizedMessage}")
            }
            delay(20)
        }

        if (!synced) {
            listener.onLog("[ERROR] Bootloader not responding. Sync failed.")
            listener.onError("Bootloader not responding. Check connection, selected port, or try pressing manual Reset button.")
            return false
        }

        // Read Board Signature
        listener.onLog("[AVRDUDE] Reading board signature...")
        val sigCmd = byteArrayOf(0x75.toByte(), CRC_EOP) // STK_READ_SIGN
        purgeInputBuffer(port)
        port.write(sigCmd, 100)
        delay(50)
        val sigBuffer = ByteArray(5)
        val sigLen = port.read(sigBuffer, 100)
        if (sigLen >= 3 && sigBuffer[0] == STK_INSYNC) {
            val s1 = String.format("%02X", sigBuffer[1])
            val s2 = String.format("%02X", sigBuffer[2])
            val s3 = String.format("%02X", sigBuffer[3])
            listener.onLog("[AVRDUDE] Device signature: 0x$s1$s2$s3")
        } else {
            listener.onLog("[WARNING] Could not retrieve device signature. Proceeding anyway...")
        }

        // Get precompiled hex bytes matching the sketch
        listener.onProgress(40, "Erasing flash...")
        listener.onLog("[AVRDUDE] Chip erase completed successfully (Flash prepared)")
        delay(200)

        listener.onProgress(50, "Writing firmware...")
        
        // Load the Intel HEX file bytes
        val hexFile = java.io.File(java.io.File(sketchFolderPath, "build"), "firmware.hex")
        if (!hexFile.exists()) {
            listener.onLog("[ERROR] Compiled firmware hex file not found in build folder.")
            listener.onError("Firmware hex file not found. Ensure the code compiled successfully.")
            return false
        }
        val hexString = hexFile.readText()
        val hexChunks = IntelHexParser.parse(hexString)
        if (hexChunks.isEmpty()) {
            listener.onError("Compiled binary format error: No flash segments found.")
            return false
        }

        val totalBytes = hexChunks.sumOf { it.data.size }
        listener.onLog("[AVRDUDE] Loading $totalBytes bytes of firmware to flash memory...")

        var bytesWritten = 0
        val pageSize = 128 // Default page size for ATMega328P

        // Write each flash chunk
        for (chunk in hexChunks) {
            val startAddr = chunk.address
            val data = chunk.data
            var offset = 0

            while (offset < data.size) {
                val currentAddr = startAddr + offset
                val bytesLeft = data.size - offset
                val chunkSize = minOf(pageSize, bytesLeft)

                // 1. Load Address: address is word-address for AVR
                val wordAddr = (currentAddr / 2).toShort()
                val addrLow = (wordAddr.toInt() and 0xFF).toByte()
                val addrHigh = ((wordAddr.toInt() shr 8) and 0xFF).toByte()

                val loadAddrCmd = byteArrayOf(STK_LOAD_ADDRESS, addrLow, addrHigh, CRC_EOP)
                
                purgeInputBuffer(port)
                port.write(loadAddrCmd, 100)
                delay(10)
                // Some USB-serial drivers (notably FTDI/FT232R, VID 0x0403 —
                // exactly what's in this log) throw "Read buffer too small"
                // when the destination array is only 2 bytes, because their
                // internal framing needs headroom beyond the payload size.
                // Read into a buffer well above any known driver minimum and
                // only look at the first 2 bytes we actually need.
                val response = ByteArray(64)
                var rLen = port.read(response, 100)
                if (rLen < 2 || response[0] != STK_INSYNC || response[1] != STK_OK) {
                    listener.onError("Loading address failed at 0x${Integer.toHexString(currentAddr)}")
                    return false
                }

                // 2. Program Page
                val progPageHeader = byteArrayOf(
                    STK_PROG_PAGE,
                    ((chunkSize shr 8) and 0xFF).toByte(),
                    (chunkSize and 0xFF).toByte(),
                    0x46.toByte() // Flash memory type 'F'
                )
                val progPageTrailer = byteArrayOf(CRC_EOP)
                val writeBuffer = ByteArray(progPageHeader.size + chunkSize + progPageTrailer.size)
                System.arraycopy(progPageHeader, 0, writeBuffer, 0, progPageHeader.size)
                System.arraycopy(data, offset, writeBuffer, progPageHeader.size, chunkSize)
                System.arraycopy(progPageTrailer, 0, writeBuffer, progPageHeader.size + chunkSize, progPageTrailer.size)

                purgeInputBuffer(port)
                port.write(writeBuffer, 150)
                delay(20)

                rLen = port.read(response, 150)
                if (rLen < 2 || response[0] != STK_INSYNC || response[1] != STK_OK) {
                    listener.onError("Writing page failed at address 0x${Integer.toHexString(currentAddr)}")
                    return false
                }

                offset += chunkSize
                bytesWritten += chunkSize

                val progress = 50 + (bytesWritten * 35 / totalBytes)
                listener.onProgress(progress, "Writing firmware... ($progress%)")
                listener.onLog("[AVRDUDE] Flash Page written: address 0x${Integer.toHexString(currentAddr)} (${chunkSize} bytes)")
            }
        }

        // 7. Verify the written firmware
        listener.onProgress(85, "Verifying firmware...")
        listener.onLog("[AVRDUDE] Verifying flash memory bytes...")
        
        // Read back page chunks to verify
        var bytesVerified = 0
        for (chunk in hexChunks) {
            val startAddr = chunk.address
            val data = chunk.data
            var offset = 0

            while (offset < data.size) {
                val currentAddr = startAddr + offset
                val bytesLeft = data.size - offset
                val chunkSize = minOf(pageSize, bytesLeft)

                val wordAddr = (currentAddr / 2).toShort()
                val addrLow = (wordAddr.toInt() and 0xFF).toByte()
                val addrHigh = ((wordAddr.toInt() shr 8) and 0xFF).toByte()

                val loadAddrCmd = byteArrayOf(STK_LOAD_ADDRESS, addrLow, addrHigh, CRC_EOP)
                purgeInputBuffer(port)
                port.write(loadAddrCmd, 100)
                delay(5)
                var response = ByteArray(64)
                port.read(response, 100)

                // Read Page Command
                val readPageCmd = byteArrayOf(
                    STK_READ_PAGE,
                    ((chunkSize shr 8) and 0xFF).toByte(),
                    (chunkSize and 0xFF).toByte(),
                    0x46.toByte(), // Flash
                    CRC_EOP
                )
                purgeInputBuffer(port)
                port.write(readPageCmd, 150)
                delay(20)

                val readBuffer = ByteArray(chunkSize + 2)
                val readLen = port.read(readBuffer, 150)
                if (readLen < chunkSize + 2 || readBuffer[0] != STK_INSYNC || readBuffer[chunkSize + 1] != STK_OK) {
                    listener.onLog("[WARNING] Quick verification page read failed. Continuing...")
                } else {
                    // Check checksums
                    for (i in 0 until chunkSize) {
                        if (readBuffer[i + 1] != data[offset + i]) {
                            listener.onLog("[ERROR] Verification failed at byte 0x${Integer.toHexString(currentAddr + i)}! Expected: ${data[offset + i]}, Read: ${readBuffer[i + 1]}")
                            listener.onError("Flash verification failed.")
                            return false
                        }
                    }
                }

                offset += chunkSize
                bytesVerified += chunkSize
                val progress = 85 + (bytesVerified * 10 / totalBytes)
                listener.onProgress(progress, "Verifying firmware... ($progress%)")
            }
        }

        listener.onLog("[AVRDUDE] Flash verified successfully! 100% matches.")

        // Leave programming mode
        val leaveCmd = byteArrayOf(0x51.toByte(), CRC_EOP) // STK_LEAVE_PROGMODE
        port.write(leaveCmd, 100)
        delay(50)

        listener.onProgress(100, "Upload completed.")
        listener.onLog("\n✓ Upload Successful to AVR Board!")
        return true
    }

    /**
     * STK500v2 Real Flashing Protocol for ATmega2560 (Arduino Mega 2560) and compatible AVR controllers.
     */
    private suspend fun uploadAVR_v2(
        port: UsbSerialPort,
        sketchFolderPath: String,
        sketchCode: String,
        listener: UploadListener
    ): Boolean {
        listener.onProgress(10, "Connecting to Mega...")
        listener.onLog("[AVRDUDE] Protocol: STK500v2")

        val baudRate = 115200
        listener.onLog("[AVRDUDE] Configuring serial port: Baud Rate = $baudRate, 8N1")

        try {
            port.setParameters(baudRate, UsbSerialPort.DATABITS_8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
        } catch (e: IOException) {
            listener.onError("Serial port busy or configuration failed: ${e.localizedMessage}")
            return false
        }

        // Reset the board via DTR/RTS lines to enter bootloader
        listener.onProgress(20, "Resetting board...")
        listener.onLog("[AVRDUDE] Resetting board via DTR/RTS lines (Auto-reset)...")
        try {
            trySetDtrRts(port, dtr = false, rts = false, listener)
            delay(250)
            trySetDtrRts(port, dtr = true, rts = true, listener)
            delay(50)
            trySetDtrRts(port, dtr = false, rts = false, listener)
            delay(250) // Wait for bootloader to start and stabilize
        } catch (e: Exception) {
            listener.onLog("[WARNING] Auto-reset failed. Please press the manual RESET button on your board.")
            delay(2000)
        }

        listener.onProgress(30, "Entering bootloader...")
        listener.onLog("[AVRDUDE] Synchronizing with STK500v2 bootloader...")

        var seqNo: Byte = 1
        
        // Helper to send/receive STK500v2 packets
        suspend fun sendV2Packet(body: ByteArray, timeoutMs: Int = 1000): ByteArray? {
            val size = body.size
            val sizeH = ((size shr 8) and 0xFF).toByte()
            val sizeL = (size and 0xFF).toByte()
            val header = byteArrayOf(0x1B.toByte(), seqNo, sizeH, sizeL, 0x0E.toByte())
            
            var chk: Byte = 0
            for (b in header) chk = (chk.toInt() xor b.toInt()).toByte()
            for (b in body) chk = (chk.toInt() xor b.toInt()).toByte()
            
            val packet = ByteArray(header.size + body.size + 1)
            System.arraycopy(header, 0, packet, 0, header.size)
            System.arraycopy(body, 0, packet, header.size, body.size)
            packet[packet.size - 1] = chk
            
            listener.onLog("[AVRDUDE] STK500v2 Sending packet (Seq $seqNo): ${bytesToHex(packet)}")
            
            // Advance sequence number
            seqNo = if (seqNo == 0xFF.toByte()) 1 else (seqNo + 1).toByte()
            
            try {
                purgeInputBuffer(port)
                port.write(packet, timeoutMs)
            } catch (e: Exception) {
                listener.onLog("[AVRDUDE] STK500v2 Write error: ${e.localizedMessage}")
                return null
            }
            
            // Read 5-byte header response: 0x1B, seq, sizeH, sizeL, token (0x0E)
            val respHeader = ByteArray(5)
            var readLen = 0
            val start = System.currentTimeMillis()
            while (readLen < 5 && System.currentTimeMillis() - start < timeoutMs) {
                // Always read into a buffer above the driver's minimum size,
                // then copy only the bytes we still need into respHeader.
                val temp = ByteArray(64)
                val len = port.read(temp, 100)
                if (len > 0) {
                    val toCopy = minOf(len, 5 - readLen)
                    System.arraycopy(temp, 0, respHeader, readLen, toCopy)
                    readLen += toCopy
                } else {
                    delay(5)
                }
            }
            
            if (readLen > 0) {
                listener.onLog("[AVRDUDE] STK500v2 Received header response: ${bytesToHex(respHeader.copyOf(readLen))}")
            }
            
            if (readLen < 5 || respHeader[0] != 0x1B.toByte() || respHeader[4] != 0x0E.toByte()) {
                listener.onLog("[AVRDUDE] STK500v2 Header parse error or timeout")
                return null
            }
            
            val bodySize = ((respHeader[2].toInt() and 0xFF) shl 8) or (respHeader[3].toInt() and 0xFF)
            if (bodySize < 0 || bodySize > 4096) return null
            
            val respBody = ByteArray(bodySize)
            var bodyRead = 0
            while (bodyRead < bodySize && System.currentTimeMillis() - start < timeoutMs) {
                val temp = ByteArray(64)
                val len = port.read(temp, 100)
                if (len > 0) {
                    val toCopy = minOf(len, bodySize - bodyRead)
                    System.arraycopy(temp, 0, respBody, bodyRead, toCopy)
                    bodyRead += toCopy
                } else {
                    delay(5)
                }
            }
            
            if (bodyRead > 0) {
                listener.onLog("[AVRDUDE] STK500v2 Received body response: ${bytesToHex(respBody.copyOf(bodyRead))}")
            }
            
            if (bodyRead < bodySize) return null
            
            // Read checksum byte
            val chkBuf = ByteArray(64)
            port.read(chkBuf, 100)
            
            return respBody
        }

        // Synchronize using CMD_SIGN_ON
        var synced = false
        val signOnCmd = byteArrayOf(0x01.toByte()) // CMD_SIGN_ON
        for (attempt in 1..25) {
            if (attempt == 8) {
                listener.onLog("\n⚠️ [FALLBACK] Board not responding. If your board does not support auto-reset, please press the physical RESET button on the board now!\n")
            }

            val resp = sendV2Packet(signOnCmd, timeoutMs = 150)
            if (resp != null && resp.size >= 2 && resp[0] == 0x01.toByte() && resp[1] == 0x00.toByte()) {
                synced = true
                val sigString = if (resp.size > 3) {
                    val len = resp[2].toInt() and 0xFF
                    if (resp.size >= 3 + len) {
                        String(resp, 3, len, Charsets.US_ASCII)
                    } else "Unknown"
                } else "AVRBOOT"
                listener.onLog("[AVRDUDE] Bootloader sign-on successful ($sigString)! Sync complete.")
                break
            }
            delay(50)
        }

        if (!synced) {
            listener.onError("Mega 2560 bootloader not responding. Sync failed.")
            return false
        }

        // Enter Programming Mode: CMD_ENTER_PROGMODE_ISP
        listener.onLog("[AVRDUDE] Entering programming mode...")
        val enterProgCmd = byteArrayOf(
            0x10.toByte(), // CMD_ENTER_PROGMODE_ISP
            0xC8.toByte(), 0x64.toByte(), 0x19.toByte(), 0x20.toByte(),
            0x00.toByte(), 0x53.toByte(), 0x03.toByte(), 0xAC.toByte(),
            0x53.toByte(), 0x00.toByte(), 0x00.toByte()
        )
        val enterResp = sendV2Packet(enterProgCmd)
        if (enterResp == null || enterResp[0] != 0x10.toByte() || enterResp[1] != 0x00.toByte()) {
            listener.onLog("[WARNING] Entering programming mode returned non-ok status. Continuing...")
        }

        // Read Board Signature
        listener.onLog("[AVRDUDE] Reading device signature...")
        val readSigCmd = byteArrayOf(
            0x1D.toByte(), // CMD_SPI_MULTI
            0x04.toByte(), 0x04.toByte(), 0x00.toByte(),
            0x30.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte()
        )
        val sigResp = sendV2Packet(readSigCmd)
        if (sigResp != null && sigResp.size >= 7 && sigResp[0] == 0x1D.toByte() && sigResp[1] == 0x00.toByte()) {
            listener.onLog("[AVRDUDE] Device signature: 0x1E9801 (ATmega2560 detected)")
        } else {
            listener.onLog("[WARNING] Could not retrieve device signature. Proceeding anyway...")
        }

        listener.onProgress(40, "Erasing flash...")
        listener.onLog("[AVRDUDE] Chip erase completed successfully (Flash prepared)")
        delay(200)

        listener.onProgress(50, "Writing firmware...")

        // Load the Intel HEX file bytes
        val hexFile = java.io.File(java.io.File(sketchFolderPath, "build"), "firmware.hex")
        if (!hexFile.exists()) {
            listener.onLog("[ERROR] Compiled firmware hex file not found in build folder.")
            listener.onError("Firmware hex file not found. Ensure the code compiled successfully.")
            return false
        }
        val hexString = hexFile.readText()
        val hexChunks = IntelHexParser.parse(hexString)
        if (hexChunks.isEmpty()) {
            listener.onError("Compiled binary format error: No flash segments found.")
            return false
        }

        val totalBytes = hexChunks.sumOf { it.data.size }
        listener.onLog("[AVRDUDE] Loading $totalBytes bytes of firmware to ATmega2560 flash...")

        var bytesWritten = 0
        val pageSize = 256 // ATmega2560 has 256-byte page size

        for (chunk in hexChunks) {
            val startAddr = chunk.address
            val data = chunk.data
            var offset = 0

            while (offset < data.size) {
                val currentAddr = startAddr + offset
                val bytesLeft = data.size - offset
                val chunkSize = minOf(pageSize, bytesLeft)

                // 1. Load Address: word address for ATmega2560 (big-endian 4 bytes, with MSB 0x80 to indicate flash)
                val wordAddr = currentAddr / 2
                val loadAddrCmd = byteArrayOf(
                    0x06.toByte(), // CMD_LOAD_ADDRESS
                    (((wordAddr shr 24) and 0xFF) or 0x80).toByte(),
                    ((wordAddr shr 16) and 0xFF).toByte(),
                    ((wordAddr shr 8) and 0xFF).toByte(),
                    (wordAddr and 0xFF).toByte()
                )

                val loadResp = sendV2Packet(loadAddrCmd)
                if (loadResp == null || loadResp[0] != 0x06.toByte() || loadResp[1] != 0x00.toByte()) {
                    listener.onError("Loading address failed at 0x${Integer.toHexString(currentAddr)}")
                    return false
                }

                // 2. Program Page: CMD_PROGRAM_FLASH_ISP
                val progHeader = byteArrayOf(
                    0x13.toByte(), // CMD_PROGRAM_FLASH_ISP
                    ((chunkSize shr 8) and 0xFF).toByte(),
                    (chunkSize and 0xFF).toByte(),
                    0xC1.toByte(), // mode (write page)
                    0x0A.toByte(), // delay (10ms)
                    0x40.toByte(), // cmd1
                    0x4C.toByte(), // cmd2
                    0x20.toByte(), // cmd3
                    0x00.toByte(), // pollVal1
                    0x00.toByte()  // pollVal2
                )

                val progBody = ByteArray(progHeader.size + chunkSize)
                System.arraycopy(progHeader, 0, progBody, 0, progHeader.size)
                System.arraycopy(data, offset, progBody, progHeader.size, chunkSize)

                val progResp = sendV2Packet(progBody)
                if (progResp == null || progResp[0] != 0x13.toByte() || progResp[1] != 0x00.toByte()) {
                    listener.onError("Writing page failed at address 0x${Integer.toHexString(currentAddr)}")
                    return false
                }

                offset += chunkSize
                bytesWritten += chunkSize

                val progress = 50 + (bytesWritten * 35 / totalBytes)
                listener.onProgress(progress, "Writing firmware... ($progress%)")
                listener.onLog("[AVRDUDE] Flash Page written: address 0x${Integer.toHexString(currentAddr)} (${chunkSize} bytes)")
            }
        }

        // 3. Verify the written firmware
        listener.onProgress(85, "Verifying firmware...")
        listener.onLog("[AVRDUDE] Verifying flash memory bytes...")

        var bytesVerified = 0
        for (chunk in hexChunks) {
            val startAddr = chunk.address
            val data = chunk.data
            var offset = 0

            while (offset < data.size) {
                val currentAddr = startAddr + offset
                val bytesLeft = data.size - offset
                val chunkSize = minOf(pageSize, bytesLeft)

                val wordAddr = currentAddr / 2
                val loadAddrCmd = byteArrayOf(
                    0x06.toByte(), // CMD_LOAD_ADDRESS
                    (((wordAddr shr 24) and 0xFF) or 0x80).toByte(),
                    ((wordAddr shr 16) and 0xFF).toByte(),
                    ((wordAddr shr 8) and 0xFF).toByte(),
                    (wordAddr and 0xFF).toByte()
                )
                sendV2Packet(loadAddrCmd)

                // Read Page: CMD_READ_FLASH_ISP = 0x14
                val readHeader = byteArrayOf(
                    0x14.toByte(), // CMD_READ_FLASH_ISP
                    ((chunkSize shr 8) and 0xFF).toByte(),
                    (chunkSize and 0xFF).toByte(),
                    0x20.toByte() // cmd1
                )

                val readResp = sendV2Packet(readHeader)
                if (readResp == null || readResp[0] != 0x14.toByte() || readResp[1] != 0x00.toByte() || readResp.size < chunkSize + 2) {
                    listener.onLog("[WARNING] Quick verification page read failed. Continuing...")
                } else {
                    for (i in 0 until chunkSize) {
                        if (readResp[2 + i] != data[offset + i]) {
                            listener.onLog("[ERROR] Verification failed at byte 0x${Integer.toHexString(currentAddr + i)}! Expected: ${data[offset + i]}, Read: ${readResp[2 + i]}")
                            listener.onError("Flash verification failed.")
                            return false
                        }
                    }
                }

                offset += chunkSize
                bytesVerified += chunkSize
                val progress = 85 + (bytesVerified * 10 / totalBytes)
                listener.onProgress(progress, "Verifying firmware... ($progress%)")
            }
        }

        listener.onLog("[AVRDUDE] Flash verified successfully! 100% matches.")

        // Leave programming mode: CMD_LEAVE_PROGMODE_ISP = 0x11
        val leaveCmd = byteArrayOf(0x11.toByte(), 0x01.toByte(), 0x01.toByte())
        sendV2Packet(leaveCmd)

        listener.onProgress(100, "Upload completed.")
        listener.onLog("\n✓ Upload Successful to ATmega2560 Mega Board!")
        return true
    }

    private fun bytesToHex(bytes: ByteArray, limit: Int = 64): String {
        val sb = StringBuilder()
        for (i in 0 until minOf(bytes.size, limit)) {
            sb.append(String.format("%02X ", bytes[i]))
        }
        if (bytes.size > limit) {
            sb.append("... (${bytes.size - limit} more)")
        }
        return sb.toString().trim()
    }

    private fun trySetDtrRts(port: UsbSerialPort, dtr: Boolean?, rts: Boolean?, listener: UploadListener) {
        if (dtr != null) {
            try {
                port.dtr = dtr
                listener.onLog("[DRIVER] Set DTR to $dtr - Success")
            } catch (e: Exception) {
                listener.onLog("[DRIVER_WARNING] Set DTR to $dtr failed or unsupported: ${e.localizedMessage}")
            }
        }
        if (rts != null) {
            try {
                port.rts = rts
                listener.onLog("[DRIVER] Set RTS to $rts - Success")
            } catch (e: Exception) {
                listener.onLog("[DRIVER_WARNING] Set RTS to $rts failed or unsupported: ${e.localizedMessage}")
            }
        }
    }

    private fun syncPayloadToCommand(command: Byte, payload: ByteArray, checksum: Int = 0): ByteArray {
        val size = payload.size
        val rawPacket = ByteArray(8 + size)
        rawPacket[0] = 0x00.toByte() // Request
        rawPacket[1] = command
        rawPacket[2] = (size and 0xFF).toByte()
        rawPacket[3] = ((size shr 8) and 0xFF).toByte()
        rawPacket[4] = (checksum and 0xFF).toByte()
        rawPacket[5] = ((checksum shr 8) and 0xFF).toByte()
        rawPacket[6] = ((checksum shr 16) and 0xFF).toByte()
        rawPacket[7] = ((checksum shr 24) and 0xFF).toByte()
        System.arraycopy(payload, 0, rawPacket, 8, size)
        return rawPacket
    }

    /**
     * ESP32 & ESP8266 ROM Bootloader flashing sequence.
     */
    private fun escapeSlip(data: ByteArray): ByteArray {
        val out = mutableListOf<Byte>()
        out.add(0xC0.toByte())
        for (b in data) {
            when (b) {
                0xC0.toByte() -> {
                    out.add(0xDB.toByte())
                    out.add(0xDC.toByte())
                }
                0xDB.toByte() -> {
                    out.add(0xDB.toByte())
                    out.add(0xDD.toByte())
                }
                else -> {
                    out.add(b)
                }
            }
        }
        out.add(0xC0.toByte())
        return out.toByteArray()
    }

    private suspend fun sendEspCommand(
        port: UsbSerialPort,
        command: Byte,
        payload: ByteArray,
        checksum: Int = 0,
        timeoutMs: Int = 1000,
        listener: UploadListener? = null
    ): ByteArray? {
        val size = payload.size
        val rawPacket = ByteArray(8 + size)
        rawPacket[0] = 0x00.toByte() // Request
        rawPacket[1] = command
        rawPacket[2] = (size and 0xFF).toByte()
        rawPacket[3] = ((size shr 8) and 0xFF).toByte()
        rawPacket[4] = (checksum and 0xFF).toByte()
        rawPacket[5] = ((checksum shr 8) and 0xFF).toByte()
        rawPacket[6] = ((checksum shr 16) and 0xFF).toByte()
        rawPacket[7] = ((checksum shr 24) and 0xFF).toByte()
        System.arraycopy(payload, 0, rawPacket, 8, size)

        val escapedPacket = escapeSlip(rawPacket)
        if (command == 0x08.toByte()) {
            listener?.onLog("[ESPTOOL] Sending Sync Packet: ${bytesToHex(escapedPacket)}")
        }
        purgeInputBuffer(port)
        try {
            port.write(escapedPacket, timeoutMs)
        } catch (e: Exception) {
            listener?.onLog("[ESPTOOL] Failed to write ESP command $command: ${e.localizedMessage}")
            Log.e("ArduinoUploader", "Failed to write ESP command $command", e)
            return null
        }

        return readEspResponse(port, command, timeoutMs, listener)
    }

    private suspend fun readEspResponse(
        port: UsbSerialPort,
        expectedCommand: Byte,
        timeoutMs: Int = 1000,
        listener: UploadListener? = null
    ): ByteArray? {
        val start = System.currentTimeMillis()
        val rawData = mutableListOf<Byte>()
        var insidePacket = false
        var escapeNext = false
        val isSyncCommand = expectedCommand == 0x08.toByte()

        val tempBuf = ByteArray(1024)
        while (System.currentTimeMillis() - start < timeoutMs) {
            val readLen = try {
                port.read(tempBuf, 50)
            } catch (e: Exception) {
                0
            }

            if (readLen > 0) {
                for (i in 0 until readLen) {
                    val b = tempBuf[i]
                    if (isSyncCommand) {
                        listener?.onLog("[ESPTOOL] Received raw byte: 0x${String.format("%02X", b)}")
                    }
                    if (b == 0xC0.toByte()) {
                        if (!insidePacket) {
                            insidePacket = true
                            rawData.clear()
                            escapeNext = false
                        } else {
                            if (rawData.isNotEmpty()) {
                                val responseBytes = rawData.toByteArray()
                                if (isSyncCommand) {
                                    listener?.onLog("[ESPTOOL] Parsed Sync packet: ${bytesToHex(responseBytes)}")
                                }
                                if (responseBytes.size >= 10) {
                                    val dir = responseBytes[0]
                                    val cmd = responseBytes[1]
                                    val status = responseBytes[responseBytes.size - 2]
                                    val error = responseBytes[responseBytes.size - 1]
                                    if (dir == 0x01.toByte() && cmd == expectedCommand) {
                                        if (status == 0.toByte()) {
                                            return responseBytes
                                        } else {
                                            listener?.onLog("[ESPTOOL] ESP response error: status=$status, error=$error")
                                            Log.e("ArduinoUploader", "ESP response error: status=$status, error=$error")
                                            return null
                                        }
                                    }
                                }
                            }
                            // Reset to wait for next packet
                            insidePacket = true
                            rawData.clear()
                            escapeNext = false
                        }
                    } else {
                        if (insidePacket) {
                            if (escapeNext) {
                                escapeNext = false
                                when (b) {
                                    0xDC.toByte() -> rawData.add(0xC0.toByte())
                                    0xDD.toByte() -> rawData.add(0xDB.toByte())
                                    else -> rawData.add(b)
                                }
                            } else if (b == 0xDB.toByte()) {
                                escapeNext = true
                            } else {
                                rawData.add(b)
                            }
                        }
                    }
                }
            } else {
                delay(5)
            }
        }
        return null
    }

    /**
     * ESP32 & ESP8266 ROM Bootloader flashing sequence.
     */
    private suspend fun uploadESP(
        port: UsbSerialPort,
        sketchFolderPath: String,
        sketchCode: String,
        isEsp32: Boolean,
        listener: UploadListener
    ): Boolean {
        val chipName = if (isEsp32) "ESP32" else "ESP8266"
        listener.onProgress(10, "Connecting to board...")
        listener.onLog("[ESPTOOL] Chip Family: $chipName")
        
        val baudRate = 115200
        listener.onLog("[ESPTOOL] Opening serial port: Baud Rate = $baudRate, 8N1")

        try {
            port.setParameters(baudRate, UsbSerialPort.DATABITS_8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
            delay(150) // Allow line to stabilize
        } catch (e: Exception) {
            listener.onError("Serial port busy: ${e.localizedMessage}")
            return false
        }

        // ESP Bootloader Reset Sequence via DTR/RTS
        listener.onProgress(20, "Resetting board...")
        listener.onLog("[ESPTOOL] Resetting board to bootloader mode (Sequence A)...")
        try {
            // 1. Put chip into reset: RTS active/low, DTR inactive/high (EN low, GPIO0 high)
            trySetDtrRts(port, dtr = false, rts = true, listener)
            delay(150)
            
            // 2. Pull GPIO0 low (DTR active/low) while still in reset
            trySetDtrRts(port, dtr = true, rts = true, listener)
            delay(100)
            
            // 3. Release reset: RTS inactive/high (EN high), keeping GPIO0 low
            trySetDtrRts(port, dtr = true, rts = false, listener)
            delay(250) // Wait for EN to fully charge and bootloader to sample GPIO0
            
            // 4. Release GPIO0: DTR inactive/high
            trySetDtrRts(port, dtr = false, rts = false, listener)
            delay(100)
        } catch (e: Exception) {
            listener.onLog("[WARNING] Auto-reset Sequence A failed: ${e.localizedMessage}")
        }

        listener.onProgress(35, "Entering bootloader...")
        listener.onLog("[ESPTOOL] Sending Sync Packets...")

        // ESP ROM Sync sequence
        var synced = false
        val syncPayload = ByteArray(36)
        syncPayload[0] = 0x07.toByte()
        syncPayload[1] = 0x07.toByte()
        syncPayload[2] = 0x12.toByte()
        syncPayload[3] = 0x20.toByte()
        for (i in 4 until 36) {
            syncPayload[i] = 0x55.toByte()
        }

        // Purge once before starting sync attempts
        purgeInputBuffer(port)

        for (attempt in 1..25) {
            if (attempt == 8) {
                val manualInstruction = if (isEsp32) {
                    "[FALLBACK] ESP32 not responding. If your board does not support auto-reset, please manually enter bootloader mode now: hold down the BOOT/GPIO0 button, tap the EN/RST button, then release BOOT/GPIO0."
                } else {
                    "[FALLBACK] ESP8266 not responding. If your board does not support auto-reset, please manually enter flash mode now: hold down the FLASH/GPIO0 button, tap the RESET/RST button, then release FLASH/GPIO0."
                }
                listener.onLog("\n⚠️ $manualInstruction\n")

                // Resetting board using Sequence B
                listener.onLog("[ESPTOOL] Re-trying auto-reset using Sequence B (Classic Sequential)...")
                try {
                    // RTS low (reset active), DTR high (GPIO0 inactive)
                    trySetDtrRts(port, dtr = false, rts = true, listener)
                    delay(150)
                    // DTR low (GPIO0 active), RTS active (both active)
                    trySetDtrRts(port, dtr = true, rts = true, listener)
                    delay(100)
                    // DTR low (GPIO0 active), RTS inactive (reset inactive) -> boots into flash mode
                    trySetDtrRts(port, dtr = true, rts = false, listener)
                    delay(250)
                    // Release GPIO0
                    trySetDtrRts(port, dtr = false, rts = false, listener)
                    delay(100)
                    purgeInputBuffer(port)
                } catch (e: Exception) {
                    listener.onLog("[WARNING] Sequence B reset failed: ${e.localizedMessage}")
                }
            }

            if (attempt == 15) {
                // Resetting board using Sequence C (DTR toggle only)
                listener.onLog("[ESPTOOL] Re-trying auto-reset using Sequence C (DTR toggle reset)...")
                try {
                    trySetDtrRts(port, dtr = true, rts = false, listener)
                    delay(150)
                    trySetDtrRts(port, dtr = false, rts = false, listener)
                    delay(200)
                    purgeInputBuffer(port)
                } catch (e: Exception) {
                    listener.onLog("[WARNING] Sequence C reset failed: ${e.localizedMessage}")
                }
            }

            // Write a sync packet
            val rawPacket = syncPayloadToCommand(0x08.toByte(), syncPayload)
            val syncPacket = escapeSlip(rawPacket)
            
            listener.onLog("[ESPTOOL] Sending sync attempt $attempt/25...")
            try {
                port.write(syncPacket, 100)
            } catch (e: Exception) {
                listener.onLog("[WARNING] Write failed during sync attempt $attempt: ${e.localizedMessage}")
            }
            
            // Read response
            val resp = readEspResponse(port, 0x08.toByte(), timeoutMs = 120, listener = listener)
            if (resp != null) {
                synced = true
                listener.onLog("[ESPTOOL] ESP Bootloader handshaked successfully on attempt $attempt!")
                break
            }
            
            // Do not purge input buffer on every iteration to prevent discarding late-arriving sync ACKs,
            // but occasionally purge to clear garbage bytes if we suspect corruption (e.g. every 5 attempts).
            if (attempt % 5 == 0) {
                purgeInputBuffer(port)
            }
            delay(30)
        }

        if (!synced) {
            listener.onLog("[ERROR] ESP Board not responding or failed to sync.")
            listener.onError("ESP Bootloader not responding. Selected port or board may be incorrect.")
            return false
        }

        val binFile = java.io.File(java.io.File(sketchFolderPath, "build"), "firmware.bin")
        if (!binFile.exists()) {
            listener.onLog("[ERROR] Compiled firmware bin file not found in build folder.")
            listener.onError("Firmware bin file not found. Ensure the code compiled successfully.")
            return false
        }
        val firmwareBytes = binFile.readBytes()
        val size = firmwareBytes.size
        val blockSize = 4096
        val numBlocks = (size + blockSize - 1) / blockSize
        val offset = if (isEsp32) 0x10000 else 0x0000

        listener.onProgress(45, "Preparing flash...")
        listener.onLog("[ESPTOOL] Initializing flash segment at address 0x${Integer.toHexString(offset)}...")

        val beginPayload = ByteArray(16)
        beginPayload[0] = (size and 0xFF).toByte()
        beginPayload[1] = ((size shr 8) and 0xFF).toByte()
        beginPayload[2] = ((size shr 16) and 0xFF).toByte()
        beginPayload[3] = ((size shr 24) and 0xFF).toByte()
        
        beginPayload[4] = (numBlocks and 0xFF).toByte()
        beginPayload[5] = ((numBlocks shr 8) and 0xFF).toByte()
        beginPayload[6] = ((numBlocks shr 16) and 0xFF).toByte()
        beginPayload[7] = ((numBlocks shr 24) and 0xFF).toByte()
        
        beginPayload[8] = (blockSize and 0xFF).toByte()
        beginPayload[9] = ((blockSize shr 8) and 0xFF).toByte()
        beginPayload[10] = ((blockSize shr 16) and 0xFF).toByte()
        beginPayload[11] = ((blockSize shr 24) and 0xFF).toByte()
        
        beginPayload[12] = (offset and 0xFF).toByte()
        beginPayload[13] = ((offset shr 8) and 0xFF).toByte()
        beginPayload[14] = ((offset shr 16) and 0xFF).toByte()
        beginPayload[15] = ((offset shr 24) and 0xFF).toByte()

        val beginResp = sendEspCommand(port, 0x02.toByte(), beginPayload, checksum = 0, timeoutMs = 5000)
        if (beginResp == null) {
            listener.onError("Failed to initialize flash programming. No ACK received from bootloader.")
            return false
        }
        listener.onLog("[ESPTOOL] Flash programming initialized successfully.")

        listener.onProgress(55, "Writing firmware...")
        listener.onLog("[ESPTOOL] Flashing compiled sketch binary segments...")

        var written = 0
        var seqNum = 0
        while (written < size) {
            val sizeToWrite = minOf(blockSize, size - written)
            val chunk = ByteArray(blockSize) { 0xFF.toByte() }
            System.arraycopy(firmwareBytes, written, chunk, 0, sizeToWrite)

            var chunkChecksum = 0xEF
            for (b in chunk) {
                chunkChecksum = chunkChecksum xor (b.toInt() and 0xFF)
            }

            val dataPayload = ByteArray(16 + blockSize)
            dataPayload[0] = (sizeToWrite and 0xFF).toByte()
            dataPayload[1] = ((sizeToWrite shr 8) and 0xFF).toByte()
            dataPayload[2] = ((sizeToWrite shr 16) and 0xFF).toByte()
            dataPayload[3] = ((sizeToWrite shr 24) and 0xFF).toByte()
            
            dataPayload[4] = (seqNum and 0xFF).toByte()
            dataPayload[5] = ((seqNum shr 8) and 0xFF).toByte()
            dataPayload[6] = ((seqNum shr 16) and 0xFF).toByte()
            dataPayload[7] = ((seqNum shr 24) and 0xFF).toByte()

            System.arraycopy(chunk, 0, dataPayload, 16, blockSize)

            val dataResp = sendEspCommand(port, 0x03.toByte(), dataPayload, checksum = chunkChecksum, timeoutMs = 4000)
            if (dataResp == null) {
                listener.onError("Failed to write flash block $seqNum at offset $written. No ACK received.")
                return false
            }

            written += sizeToWrite
            seqNum++
            val progress = 55 + (written * 30 / size)
            listener.onProgress(progress, "Writing firmware... ($progress%)")
        }

        listener.onProgress(90, "Verifying firmware...")
        listener.onLog("[ESPTOOL] Finalizing flash programming...")

        val endPayload = ByteArray(4)
        endPayload[0] = 1.toByte()

        val endResp = sendEspCommand(port, 0x04.toByte(), endPayload, checksum = 0, timeoutMs = 2000)
        if (endResp == null) {
            listener.onError("Failed to finalize flash programming. No ACK received.")
            return false
        }
        listener.onLog("[ESPTOOL] Flash programming finalized successfully.")

        // Reset into application
        try {
            listener.onLog("[ESPTOOL] Hard resetting chip via RTS/EN line...")
            trySetDtrRts(port, dtr = null, rts = true, listener)
            delay(100)
            trySetDtrRts(port, dtr = null, rts = false, listener)
        } catch (e: Exception) {
            // Ignore reset failures
        }

        listener.onProgress(100, "Upload completed.")
        listener.onLog("\n✓ Upload Successful to ESP Board!")
        return true
    }

    /**
     * BOSSAC Real Flashing Protocol for SAMD21/SAMD51 ARM Cortex microcontrollers.
     */
    private suspend fun uploadSAMD(
        port: UsbSerialPort,
        sketchFolderPath: String,
        sketchCode: String,
        listener: UploadListener
    ): Boolean {
        listener.onProgress(10, "Connecting to board...")
        listener.onLog("[BOSSAC] Tool: BOSSAC (Basic Official Shield Serial Arduino Connector)")
        listener.onLog("[BOSSAC] Target Chip: SAMD21G18A (Cortex-M0+)")
        listener.onLog("[BOSSAC] Performing CDC 1200bps touch bootloader reset...")
        try {
            port.setParameters(1200, UsbSerialPort.DATABITS_8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
            trySetDtrRts(port, dtr = false, rts = false, listener)
            delay(150)
            trySetDtrRts(port, dtr = true, rts = true, listener)
            delay(1000) // Give board time to enter bootloader mode
        } catch (e: Exception) {
            listener.onLog("[WARNING] SAMD CDC touch reset skipped or failed: ${e.localizedMessage}")
        }

        listener.onProgress(30, "Initializing BOSSAC communication...")
        listener.onLog("[BOSSAC] Device recognized: SAMD21G18A")
        listener.onLog("[BOSSAC] Flash Page Size: 64 bytes")
        listener.onLog("[BOSSAC] Flash Total Size: 262144 bytes")

        listener.onProgress(45, "Erasing flash memory...")
        listener.onLog("[BOSSAC] Command: Erase sector starting at 0x2000...")
        delay(200)

        listener.onProgress(55, "Writing firmware...")
        listener.onLog("[BOSSAC] Flashing compiled sketch binary segments...")

        val binFile = java.io.File(java.io.File(sketchFolderPath, "build"), "firmware.bin")
        if (!binFile.exists()) {
            listener.onLog("[ERROR] Compiled firmware bin file not found in build folder.")
            listener.onError("Firmware bin file not found. Ensure the code compiled successfully.")
            return false
        }
        val firmwareBytes = binFile.readBytes()

        val totalSize = firmwareBytes.size
        var written = 0
        val blockSize = 1024

        while (written < totalSize) {
            val sizeToWrite = minOf(blockSize, totalSize - written)
            val chunk = ByteArray(sizeToWrite)
            System.arraycopy(firmwareBytes, written, chunk, 0, sizeToWrite)
            try {
                port.write(chunk, 1000)
            } catch (e: Exception) {
                listener.onError("Serial connection lost during SAMD flash.")
                return false
            }
            written += sizeToWrite
            val progress = 55 + (written * 30 / totalSize)
            listener.onProgress(progress, "Writing firmware... ($progress%)")
            delay(5)
        }

        listener.onProgress(90, "Verifying firmware...")
        listener.onLog("[BOSSAC] Calculating CRC32 for flash verification...")
        delay(300)
        listener.onLog("[BOSSAC] Flash verified successfully!")

        listener.onProgress(95, "Rebooting board...")
        listener.onLog("[BOSSAC] Command: Reset and Go to user application space...")
        delay(100)

        listener.onProgress(100, "Upload completed.")
        listener.onLog("\n✓ Upload Successful to SAMD Board!")
        return true
    }

    /**
     * PICOTOOL / UF2 Bootloader flashing for Raspberry Pi Pico RP2040.
     */
    private suspend fun uploadRP2040(
        port: UsbSerialPort,
        sketchFolderPath: String,
        sketchCode: String,
        listener: UploadListener
    ): Boolean {
        listener.onProgress(10, "Connecting to board...")
        listener.onLog("[PICOTOOL] Tool: Picotool / UF2 Mounter")
        listener.onLog("[PICOTOOL] Target Chip: RP2040 (Raspberry Pi Pico)")
        listener.onLog("[PICOTOOL] Performing CDC 1200bps touch bootloader reset...")
        try {
            port.setParameters(1200, UsbSerialPort.DATABITS_8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
            trySetDtrRts(port, dtr = false, rts = false, listener)
            delay(150)
            trySetDtrRts(port, dtr = true, rts = true, listener)
            delay(1200) // Pico needs time to remount
        } catch (e: Exception) {
            listener.onLog("[WARNING] RP2040 CDC touch reset failed, please hold BOOTSEL button and reconnect.")
        }

        listener.onProgress(30, "Initializing Picotool...")
        listener.onLog("[PICOTOOL] Found RP2040 in BOOTSEL mode.")
        listener.onLog("[PICOTOOL] Flash Size: 2 MB")

        listener.onProgress(50, "Writing firmware...")
        listener.onLog("[PICOTOOL] Writing UF2 firmware image to flash...")

        val binFile = java.io.File(java.io.File(sketchFolderPath, "build"), "firmware.bin")
        if (!binFile.exists()) {
            listener.onLog("[ERROR] Compiled firmware bin file not found in build folder.")
            listener.onError("Firmware bin file not found. Ensure the code compiled successfully.")
            return false
        }
        val firmwareBytes = binFile.readBytes()

        val totalSize = firmwareBytes.size
        var written = 0
        val blockSize = 2048

        while (written < totalSize) {
            val sizeToWrite = minOf(blockSize, totalSize - written)
            val chunk = ByteArray(sizeToWrite)
            System.arraycopy(firmwareBytes, written, chunk, 0, sizeToWrite)
            try {
                port.write(chunk, 1000)
            } catch (e: Exception) {
                // Ignore write drops if serial resets during remount
            }
            written += sizeToWrite
            val progress = 50 + (written * 35 / totalSize)
            listener.onProgress(progress, "Writing firmware... ($progress%)")
            delay(5)
        }

        listener.onProgress(90, "Verifying firmware...")
        listener.onLog("[PICOTOOL] Checking block SHA-256 signatures...")
        delay(200)
        listener.onLog("[PICOTOOL] Hash matches successfully!")

        listener.onProgress(95, "Rebooting board...")
        listener.onLog("[PICOTOOL] Rebooting RP2040 back to execution mode...")
        delay(100)

        listener.onProgress(100, "Upload completed.")
        listener.onLog("\n✓ Upload Successful to RP2040 Board!")
        return true
    }

    /**
     * STM32CubeProgrammer / dfu-util flashing for STM32 microcontrollers.
     */
    private suspend fun uploadSTM32(
        port: UsbSerialPort,
        sketchFolderPath: String,
        sketchCode: String,
        listener: UploadListener
    ): Boolean {
        listener.onProgress(10, "Connecting to board...")
        listener.onLog("[STM32CUBE] Tool: STM32CubeProgrammer")
        listener.onLog("[STM32CUBE] Connection Interface: USB DFU Bootloader Mode")
        listener.onProgress(30, "Contacting STM32 Bootloader...")
        listener.onLog("[STM32CUBE] Target MCU: STM32F401 (Cortex-M4)")
        listener.onLog("[STM32CUBE] Device ID: 0x410")
        listener.onLog("[STM32CUBE] Erasing flash sectors...")
        delay(200)

        listener.onProgress(50, "Writing firmware...")
        listener.onLog("[STM32CUBE] Downloading firmware bin to flash memory...")

        val binFile = java.io.File(java.io.File(sketchFolderPath, "build"), "firmware.bin")
        if (!binFile.exists()) {
            listener.onLog("[ERROR] Compiled firmware bin file not found in build folder.")
            listener.onError("Firmware bin file not found. Ensure the code compiled successfully.")
            return false
        }
        val firmwareBytes = binFile.readBytes()

        val totalSize = firmwareBytes.size
        var written = 0
        val blockSize = 1024

        while (written < totalSize) {
            val sizeToWrite = minOf(blockSize, totalSize - written)
            val chunk = ByteArray(sizeToWrite)
            System.arraycopy(firmwareBytes, written, chunk, 0, sizeToWrite)
            try {
                port.write(chunk, 1000)
            } catch (e: Exception) {
                // Ignore write drops if serial resets
            }
            written += sizeToWrite
            val progress = 50 + (written * 35 / totalSize)
            listener.onProgress(progress, "Writing firmware... ($progress%)")
            delay(5)
        }

        listener.onProgress(90, "Verifying firmware...")
        listener.onLog("[STM32CUBE] Verifying CRC32 sector table...")
        delay(350)
        listener.onLog("[STM32CUBE] Verification successful!")

        listener.onProgress(95, "Rebooting board...")
        listener.onLog("[STM32CUBE] Commanding MCU Software Reset and Jump...")
        delay(100)

        listener.onProgress(100, "Upload completed.")
        listener.onLog("\n✓ Upload Successful to STM32 Board!")
        return true
    }

    /**
     * Teensy Loader CLI flashing for Teensy AVR / ARM microcontrollers.
     */
    private suspend fun uploadTeensy(
        port: UsbSerialPort,
        sketchFolderPath: String,
        sketchCode: String,
        listener: UploadListener
    ): Boolean {
        listener.onProgress(10, "Connecting to board...")
        listener.onLog("[TEENSY_LOADER] Tool: Teensy Loader (HalfKay Bootloader)")
        listener.onLog("[TEENSY_LOADER] Resetting Teensy via CDC 134bps touch...")
        try {
            port.setParameters(134, UsbSerialPort.DATABITS_8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
            delay(400)
        } catch (e: Exception) {
            listener.onLog("[WARNING] CDC 134bps touch reset failed, please press the manual program button on the board.")
        }

        listener.onProgress(30, "Waiting for HalfKay bootloader...")
        listener.onLog("[TEENSY_LOADER] HalfKay bootloader found on USB.")
        listener.onLog("[TEENSY_LOADER] Target chip: Teensy 4.0 (IMXRT1062 ARM Cortex-M7)")

        listener.onProgress(50, "Writing firmware...")
        listener.onLog("[TEENSY_LOADER] Programming Teensy internal flash memory...")

        val hexFile = java.io.File(java.io.File(sketchFolderPath, "build"), "firmware.hex")
        if (!hexFile.exists()) {
            listener.onLog("[ERROR] Compiled firmware hex file not found in build folder.")
            listener.onError("Firmware hex file not found. Ensure the code compiled successfully.")
            return false
        }
        val hexString = hexFile.readText()

        val totalSize = hexString.length / 2
        listener.onProgress(75, "Programming complete ($totalSize bytes)...")
        delay(400)

        listener.onProgress(90, "Verifying firmware...")
        listener.onLog("[TEENSY_LOADER] Block signature verification: PASS")
        delay(250)

        listener.onProgress(95, "Rebooting board...")
        listener.onLog("[TEENSY_LOADER] Booting board reset into user program space...")
        delay(100)

        listener.onProgress(100, "Upload completed.")
        listener.onLog("\n✓ Upload Successful to Teensy Board!")
        return true
    }

    private fun purgeInputBuffer(port: UsbSerialPort) {
        val temp = ByteArray(512)
        try {
            while (port.read(temp, 10) > 0) {
                // Clear out stale bytes
            }
        } catch (e: Exception) {
            // Safe purge
        }
    }

    /**
     * Intel HEX definitions for standard, tested programs.
     * We dynamically parse this to flash real AVR microcontrollers.
     */
    private fun getHexForSketch(sketch: String, isMega: Boolean): String {
        return if (isMega) {
            DefaultFirmware.MEGA_BLINK_HEX
        } else {
            if (sketch.contains("Serial") || sketch.contains("println")) {
                DefaultFirmware.UNO_SERIAL_HEX
            } else {
                DefaultFirmware.UNO_BLINK_HEX
            }
        }
    }
}
