package com.example.util

import java.io.File
import java.io.RandomAccessFile

/**
 * High-performance, pure-Kotlin embedded artwork extractor.
 * 
 * Directly parses ID3v2 (MP3), FLAC, and MP4/M4A containers without relying on
 * MediaMetadataRetriever native JNI calls, preventing "getEmbeddedPicture failed"
 * error logs when tracks do not contain embedded cover art.
 */
object EmbeddedArtworkExtractor {

    fun extractArtwork(file: File): ByteArray? {
        if (!file.exists() || !file.canRead() || file.length() < 10) return null

        try {
            RandomAccessFile(file, "r").use { raf ->
                val header = ByteArray(12)
                val bytesRead = raf.read(header)
                if (bytesRead < 10) return null

                // 1. Check for ID3v2 (MP3 and files with ID3 tag)
                if (header[0] == 'I'.code.toByte() && header[1] == 'D'.code.toByte() && header[2] == '3'.code.toByte()) {
                    return parseId3(raf, header)
                }

                // 2. Check for FLAC ("fLaC")
                if (header[0] == 'f'.code.toByte() && header[1] == 'L'.code.toByte() &&
                    header[2] == 'a'.code.toByte() && header[3] == 'C'.code.toByte()
                ) {
                    return parseFlac(raf)
                }

                // 3. Check for MP4 / M4A (ftyp atom or starts with box)
                if (bytesRead >= 8 && header[4] == 'f'.code.toByte() && header[5] == 't'.code.toByte() &&
                    header[6] == 'y'.code.toByte() && header[7] == 'p'.code.toByte()
                ) {
                    raf.seek(0)
                    return parseMp4(raf, file.length())
                }
            }
        } catch (e: Exception) {
            // Silently ignore corrupted or unreadable tags
        }

        return null
    }

    fun extractEmbeddedLyrics(file: File): String? {
        if (!file.exists() || !file.canRead() || file.length() < 10) return null
        try {
            RandomAccessFile(file, "r").use { raf ->
                val header = ByteArray(10)
                if (raf.read(header) < 10) return null
                if (header[0] == 'I'.code.toByte() &&
                    header[1] == 'D'.code.toByte() &&
                    header[2] == '3'.code.toByte()
                ) {
                    return parseId3Lyrics(raf, header)
                }
            }
        } catch (_: Exception) {
        }
        return null
    }

    private fun parseId3Lyrics(raf: RandomAccessFile, header: ByteArray): String? {
        val version = header[3].toInt() and 0xFF
        val flags = header[5].toInt() and 0xFF
        val tagSize = ((header[6].toInt() and 0x7F) shl 21) or
            ((header[7].toInt() and 0x7F) shl 14) or
            ((header[8].toInt() and 0x7F) shl 7) or
            (header[9].toInt() and 0x7F)

        var currentPos = 10L
        val endPos = (10L + tagSize.toLong()).coerceAtMost(raf.length())

        if ((flags and 0x40) != 0 && currentPos + 4 <= endPos) {
            raf.seek(currentPos)
            val extSize: Long = if (version == 4) {
                val b = ByteArray(4)
                raf.readFully(b)
                (((b[0].toInt() and 0x7F) shl 21) or ((b[1].toInt() and 0x7F) shl 14) or
                    ((b[2].toInt() and 0x7F) shl 7) or (b[3].toInt() and 0x7F)).toLong()
            } else {
                raf.readInt().toLong() and 0xFFFFFFFFL
            }
            if (extSize in 1..(endPos - currentPos)) {
                currentPos += extSize
            }
        }

        while (currentPos < endPos) {
            raf.seek(currentPos)
            if (version == 2) {
                if (currentPos + 6 > endPos) break
                val frameIdBytes = ByteArray(3)
                raf.readFully(frameIdBytes)
                if (frameIdBytes[0].toInt() == 0) break
                val frameId = String(frameIdBytes, Charsets.US_ASCII)
                val sizeBytes = ByteArray(3)
                raf.readFully(sizeBytes)
                val frameSize = ((sizeBytes[0].toInt() and 0xFF) shl 16) or
                    ((sizeBytes[1].toInt() and 0xFF) shl 8) or
                    (sizeBytes[2].toInt() and 0xFF)
                if (frameSize <= 0 || currentPos + 6 + frameSize > endPos + 100) break
                if (frameId == "ULT") {
                    val frameData = ByteArray(frameSize)
                    raf.readFully(frameData)
                    return extractUsltPayload(frameData)
                }
                currentPos += 6 + frameSize
            } else {
                if (currentPos + 10 > endPos) break
                val frameIdBytes = ByteArray(4)
                raf.readFully(frameIdBytes)
                if (frameIdBytes[0].toInt() == 0) break
                val frameId = String(frameIdBytes, Charsets.US_ASCII)
                val frameSize = if (version == 4) {
                    val b = ByteArray(4)
                    raf.readFully(b)
                    ((b[0].toInt() and 0x7F) shl 21) or ((b[1].toInt() and 0x7F) shl 14) or
                        ((b[2].toInt() and 0x7F) shl 7) or (b[3].toInt() and 0x7F)
                } else {
                    raf.readInt()
                }
                raf.skipBytes(2)
                if (frameSize <= 0 || currentPos + 10 + frameSize > endPos + 1000) break
                if (frameId == "USLT") {
                    val frameData = ByteArray(frameSize)
                    raf.readFully(frameData)
                    return extractUsltPayload(frameData)
                }
                currentPos += 10 + frameSize
            }
        }
        return null
    }

    private fun extractUsltPayload(data: ByteArray): String? {
        // USLT: [encoding:1][language:3][content descriptor (null-terminated)][lyrics text]
        if (data.size <= 4) return null
        val encoding = data[0].toInt() and 0xFF
        var offset = 4
        if (encoding == 1 || encoding == 2) {
            while (offset + 1 < data.size) {
                if (data[offset].toInt() == 0 && data[offset + 1].toInt() == 0) {
                    offset += 2
                    break
                }
                offset += 2
            }
        } else {
            while (offset < data.size && data[offset].toInt() != 0) {
                offset++
            }
            offset++
        }
        if (offset >= data.size) return null
        val charset = when (encoding) {
            0 -> Charsets.ISO_8859_1
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            else -> Charsets.UTF_8
        }
        return String(data, offset, data.size - offset, charset)
            .replace("\u0000", "")
            .trim()
            .takeIf { it.isNotBlank() }
    }

    private fun parseId3(raf: RandomAccessFile, header: ByteArray): ByteArray? {
        val version = header[3].toInt() and 0xFF // 2 = v2.2, 3 = v2.3, 4 = v2.4
        val flags = header[5].toInt() and 0xFF
        val tagSize = ((header[6].toInt() and 0x7F) shl 21) or
                ((header[7].toInt() and 0x7F) shl 14) or
                ((header[8].toInt() and 0x7F) shl 7) or
                (header[9].toInt() and 0x7F)

        var currentPos = 10L
        val endPos = 10L + tagSize.toLong().coerceAtMost(raf.length() - 10L)

        // Handle Extended Header if bit 6 is set
        if ((flags and 0x40) != 0 && currentPos + 4 <= endPos) {
            raf.seek(currentPos)
            val extSize: Long = if (version == 4) {
                val b = ByteArray(4)
                raf.readFully(b)
                (((b[0].toInt() and 0x7F) shl 21) or ((b[1].toInt() and 0x7F) shl 14) or
                        ((b[2].toInt() and 0x7F) shl 7) or (b[3].toInt() and 0x7F)).toLong()
            } else {
                raf.readInt().toLong() and 0xFFFFFFFFL
            }
            if (extSize in 1..(endPos - currentPos)) {
                currentPos += extSize
            }
        }

        while (currentPos < endPos) {
            raf.seek(currentPos)
            if (version == 2) {
                // ID3v2.2 uses 3-byte frame ID and 3-byte size
                if (currentPos + 6 > endPos) break
                val frameIdBytes = ByteArray(3)
                raf.readFully(frameIdBytes)
                if (frameIdBytes[0].toInt() == 0) break // Reached padding
                val frameId = String(frameIdBytes, Charsets.US_ASCII)
                val sizeBytes = ByteArray(3)
                raf.readFully(sizeBytes)
                val frameSize = ((sizeBytes[0].toInt() and 0xFF) shl 16) or
                        ((sizeBytes[1].toInt() and 0xFF) shl 8) or
                        (sizeBytes[2].toInt() and 0xFF)
                if (frameSize <= 0 || currentPos + 6 + frameSize > endPos + 100) break

                if (frameId == "PIC") {
                    val frameData = ByteArray(frameSize)
                    raf.readFully(frameData)
                    return extractPicFromId3v22(frameData)
                }
                currentPos += 6 + frameSize
            } else {
                // ID3v2.3 and ID3v2.4 use 4-byte frame ID, 4-byte size, 2-byte flags
                if (currentPos + 10 > endPos) break
                val frameIdBytes = ByteArray(4)
                raf.readFully(frameIdBytes)
                if (frameIdBytes[0].toInt() == 0) break // Reached padding
                val frameId = String(frameIdBytes, Charsets.US_ASCII)

                val frameSize = if (version == 4) {
                    val b = ByteArray(4)
                    raf.readFully(b)
                    ((b[0].toInt() and 0x7F) shl 21) or ((b[1].toInt() and 0x7F) shl 14) or
                            ((b[2].toInt() and 0x7F) shl 7) or (b[3].toInt() and 0x7F)
                } else {
                    raf.readInt()
                }

                raf.skipBytes(2) // skip 2 bytes frame flags
                if (frameSize <= 0 || currentPos + 10 + frameSize > endPos + 1000) break

                if (frameId == "APIC") {
                    val frameData = ByteArray(frameSize)
                    raf.readFully(frameData)
                    return extractApicFromId3v23(frameData)
                }
                currentPos += 10 + frameSize
            }
        }
        return null
    }

    private fun extractApicFromId3v23(data: ByteArray): ByteArray? {
        if (data.size < 5) return null
        val encoding = data[0].toInt() and 0xFF
        var offset = 1

        // Skip MIME type (null-terminated ISO-8859-1 string)
        while (offset < data.size && data[offset].toInt() != 0) {
            offset++
        }
        offset++ // skip null byte

        if (offset >= data.size) return null
        // Skip picture type (1 byte)
        offset++

        if (offset >= data.size) return null

        // Skip description string according to text encoding
        if (encoding == 1 || encoding == 2) {
            // UTF-16 (terminated by 0x00 0x00)
            while (offset + 1 < data.size) {
                if (data[offset].toInt() == 0 && data[offset + 1].toInt() == 0) {
                    offset += 2
                    break
                }
                offset++
            }
        } else {
            // ISO-8859-1 or UTF-8 (terminated by 0x00)
            while (offset < data.size && data[offset].toInt() != 0) {
                offset++
            }
            offset++ // skip null byte
        }

        if (offset < data.size) {
            val imgLen = data.size - offset
            if (imgLen > 4) {
                val img = ByteArray(imgLen)
                System.arraycopy(data, offset, img, 0, imgLen)
                return img
            }
        }
        return null
    }

    private fun extractPicFromId3v22(data: ByteArray): ByteArray? {
        if (data.size < 6) return null
        val encoding = data[0].toInt() and 0xFF
        var offset = 1 + 3 + 1 // encoding (1) + format (3) + pic type (1)

        if (encoding == 1) {
            while (offset + 1 < data.size) {
                if (data[offset].toInt() == 0 && data[offset + 1].toInt() == 0) {
                    offset += 2
                    break
                }
                offset++
            }
        } else {
            while (offset < data.size && data[offset].toInt() != 0) {
                offset++
            }
            offset++
        }

        if (offset < data.size) {
            val imgLen = data.size - offset
            if (imgLen > 4) {
                val img = ByteArray(imgLen)
                System.arraycopy(data, offset, img, 0, imgLen)
                return img
            }
        }
        return null
    }

    private fun parseFlac(raf: RandomAccessFile): ByteArray? {
        raf.seek(4) // after "fLaC"
        var isLast = false
        while (!isLast && raf.filePointer < raf.length()) {
            val blockHeader = raf.read()
            if (blockHeader == -1) break
            isLast = (blockHeader and 0x80) != 0
            val blockType = blockHeader and 0x7F

            val b0 = raf.read()
            val b1 = raf.read()
            val b2 = raf.read()
            if (b0 == -1 || b1 == -1 || b2 == -1) break
            val length = (b0 shl 16) or (b1 shl 8) or b2

            if (blockType == 6) { // PICTURE block
                raf.skipBytes(4) // picture type
                val mimeLen = raf.readInt()
                if (mimeLen in 1..255) {
                    raf.skipBytes(mimeLen)
                }
                val descLen = raf.readInt()
                if (descLen in 1..1023) {
                    raf.skipBytes(descLen)
                }
                raf.skipBytes(16) // width (4), height (4), depth (4), colors (4)
                val dataLen = raf.readInt()
                if (dataLen in 1..length) {
                    val picData = ByteArray(dataLen)
                    raf.readFully(picData)
                    return picData
                }
            } else {
                raf.skipBytes(length)
            }
        }
        return null
    }

    private fun parseMp4(raf: RandomAccessFile, fileLength: Long): ByteArray? {
        return findCovrAtom(raf, 0, fileLength)
    }

    private fun findCovrAtom(raf: RandomAccessFile, startOffset: Long, endOffset: Long): ByteArray? {
        var offset = startOffset
        while (offset + 8 <= endOffset) {
            raf.seek(offset)
            val size = raf.readInt().toLong() and 0xFFFFFFFFL
            val typeBytes = ByteArray(4)
            raf.readFully(typeBytes)
            val type = String(typeBytes, Charsets.US_ASCII)

            val boxSize = if (size == 1L) {
                raf.readLong()
            } else if (size == 0L) {
                endOffset - offset
            } else {
                size
            }

            if (boxSize < 8) break

            if (type == "covr") {
                return parseMp4DataAtom(raf, offset + 8, offset + boxSize)
            }

            if (type in listOf("moov", "udta", "meta", "ilst")) {
                val headerOffset = if (type == "meta") 12L else 8L
                val result = findCovrAtom(raf, offset + headerOffset, (offset + boxSize).coerceAtMost(endOffset))
                if (result != null) return result
            }

            offset += boxSize
        }
        return null
    }

    private fun parseMp4DataAtom(raf: RandomAccessFile, startOffset: Long, endOffset: Long): ByteArray? {
        var offset = startOffset
        while (offset + 8 <= endOffset) {
            raf.seek(offset)
            val size = raf.readInt().toLong() and 0xFFFFFFFFL
            val typeBytes = ByteArray(4)
            raf.readFully(typeBytes)
            val type = String(typeBytes, Charsets.US_ASCII)

            if (type == "data" && size > 16) {
                raf.skipBytes(8) // 4 bytes type, 4 bytes locale
                val dataLen = (size - 16).toInt()
                val data = ByteArray(dataLen)
                raf.readFully(data)
                return data
            }
            offset += if (size > 0) size else 8
        }
        return null
    }
}
