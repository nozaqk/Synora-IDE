package com.synoraide.app.serial

class IntelHexParser {

    data class HexChunk(
        val address: Int,
        val data: ByteArray
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is HexChunk) return false
            if (address != other.address) return false
            return data.contentEquals(other.data)
        }

        override fun hashCode(): Int {
            var result = address
            result = 31 * result + data.contentHashCode()
            return result
        }
    }

    companion object {
        /**
         * Parses a string containing Intel HEX data and returns a list of HexChunk segments.
         */
        fun parse(hexString: String): List<HexChunk> {
            val chunks = mutableListOf<HexChunk>()
            val lines = hexString.lines()

            var baseAddress = 0
            var activeChunkBytes = mutableListOf<Byte>()
            var activeChunkStartAddr = -1

            for (rawLine in lines) {
                val line = rawLine.trim()
                if (line.isEmpty() || !line.startsWith(":")) continue

                try {
                    val byteCount = line.substring(1, 3).toInt(16)
                    val addressOffset = line.substring(3, 7).toInt(16)
                    val recordType = line.substring(7, 9).toInt(16)
                    val dataPart = line.substring(9, 9 + byteCount * 2)
                    
                    val dataBytes = ByteArray(byteCount)
                    for (i in 0 until byteCount) {
                        dataBytes[i] = dataPart.substring(i * 2, i * 2 + 2).toInt(16).toByte()
                    }

                    when (recordType) {
                        0x00 -> { // Data Record
                            val absoluteAddress = baseAddress + addressOffset
                            if (activeChunkStartAddr == -1) {
                                activeChunkStartAddr = absoluteAddress
                                activeChunkBytes.addAll(dataBytes.toList())
                            } else if (absoluteAddress == activeChunkStartAddr + activeChunkBytes.size) {
                                activeChunkBytes.addAll(dataBytes.toList())
                            } else {
                                // Flush active chunk and start a new one
                                chunks.add(HexChunk(activeChunkStartAddr, activeChunkBytes.toByteArray()))
                                activeChunkStartAddr = absoluteAddress
                                activeChunkBytes = mutableListOf()
                                activeChunkBytes.addAll(dataBytes.toList())
                            }
                        }
                        0x01 -> { // End of File Record
                            if (activeChunkStartAddr != -1) {
                                chunks.add(HexChunk(activeChunkStartAddr, activeChunkBytes.toByteArray()))
                                activeChunkStartAddr = -1
                                activeChunkBytes = mutableListOf()
                            }
                            break
                        }
                        0x02 -> { // Extended Segment Address Record
                            val segment = line.substring(9, 13).toInt(16)
                            baseAddress = segment shl 4
                        }
                        0x04 -> { // Extended Linear Address Record
                            val highAddress = line.substring(9, 13).toInt(16)
                            baseAddress = highAddress shl 16
                        }
                    }
                } catch (e: Exception) {
                    // Ignore malformed lines or skip
                }
            }

            if (activeChunkStartAddr != -1) {
                chunks.add(HexChunk(activeChunkStartAddr, activeChunkBytes.toByteArray()))
            }

            return chunks
        }
    }
}
