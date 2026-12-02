package com.example

import com.example.data.CallBridgeConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CallBridgeProtocolContractTest {

    @Test
    fun endpointsAndAuthHeaderMatchContract() {
        val repoRoot = findRepoRoot()
        val contract = parseContract(File(repoRoot, "contracts/callbridge-protocol.json").readText())

        @Suppress("UNCHECKED_CAST")
        val endpoints = contract["endpoints"] as Map<String, Any?>
        val healthEndpoint = endpoints["health"] as String
        val wsEndpoint = endpoints["websocket"] as String
        val uploadEndpoint = endpoints["upload"] as String

        val config = CallBridgeConfig(
            deviceId = "phone_123456",
            serverHost = "https://example.com/callbridge-phone",
            apiKey = "secret-token",
        )

        val healthUrl = config.buildHealthUrl()
        assertTrue("healthUrl=$healthUrl should end with /$healthEndpoint", healthUrl.endsWith("/$healthEndpoint"))

        val wsUrl = config.buildWebSocketUrl()
        assertTrue(
            "wsUrl=$wsUrl should contain /$wsEndpoint?deviceId=phone_123456",
            wsUrl.contains("/$wsEndpoint?deviceId=phone_123456"),
        )
        assertFalse("wsUrl must not contain apiKey query param", wsUrl.contains("apiKey", ignoreCase = true))
        assertFalse("wsUrl must not contain plaintext secret", wsUrl.contains("secret-token"))

        val uploadUrl = config.buildUploadUrl()
        assertTrue("uploadUrl=$uploadUrl should end with /$uploadEndpoint", uploadUrl.endsWith("/$uploadEndpoint"))

        assertEquals("secret-token", config.authHeaderValue())
    }

    @Test
    fun androidSourcesUseContractAuthHeaderAndUploadFormFields() {
        val repoRoot = findRepoRoot()
        val contract = parseContract(File(repoRoot, "contracts/callbridge-protocol.json").readText())

        @Suppress("UNCHECKED_CAST")
        val auth = contract["auth"] as Map<String, Any?>
        val authHeader = auth["header"] as String

        @Suppress("UNCHECKED_CAST")
        val upload = contract["upload"] as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val formFields = (upload["formFields"] as List<Any?>).map { it as String }

        val workerFile = File(repoRoot, "mobile/android/app/src/main/java/com/example/core/RecordingUploadWorker.kt")
        val serviceFile = File(repoRoot, "mobile/android/app/src/main/java/com/example/service/CallBridgeService.kt")
        assertTrue("Missing RecordingUploadWorker.kt at ${workerFile.absolutePath}", workerFile.isFile)
        assertTrue("Missing CallBridgeService.kt at ${serviceFile.absolutePath}", serviceFile.isFile)

        val workerSource = workerFile.readText()
        val serviceSource = serviceFile.readText()

        assertTrue(
            "RecordingUploadWorker.kt must reference auth header \"$authHeader\"",
            workerSource.contains("\"$authHeader\""),
        )
        assertTrue(
            "CallBridgeService.kt must reference auth header \"$authHeader\"",
            serviceSource.contains("\"$authHeader\""),
        )

        assertEquals(7, formFields.size)
        for (field in formFields) {
            assertTrue(
                "RecordingUploadWorker.kt must include multipart field \"$field\"",
                workerSource.contains("\"$field\""),
            )
        }
    }

    private fun findRepoRoot(): File {
        val startPath = System.getProperty("user.dir") ?: "."
        var dir: File? = File(startPath).absoluteFile
        for (level in 0..4) {
            if (dir != null && File(dir, "contracts/callbridge-protocol.json").isFile) {
                return dir
            }
            dir = dir?.parentFile
        }
        error("Cannot locate contracts/callbridge-protocol.json within 4 parent directories of $startPath")
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseContract(jsonText: String): Map<String, Any?> {
        return SimpleJsonParser(jsonText).parseValue() as Map<String, Any?>
    }

    private class SimpleJsonParser(private val text: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWhitespace()
            if (pos >= text.length) error("Unexpected end of JSON")
            return when (val ch = text[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't', 'f' -> parseBoolean()
                'n' -> parseNull()
                '-', in '0'..'9' -> parseNumber()
                else -> error("Unexpected character '$ch' at $pos")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            expect('{')
            val map = linkedMapOf<String, Any?>()
            skipWhitespace()
            if (peek('}')) {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                expect(':')
                map[key] = parseValue()
                skipWhitespace()
                if (peek(',')) {
                    pos++
                } else {
                    expect('}')
                    break
                }
            }
            return map
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            val list = mutableListOf<Any?>()
            skipWhitespace()
            if (peek(']')) {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue())
                skipWhitespace()
                if (peek(',')) {
                    pos++
                } else {
                    expect(']')
                    break
                }
            }
            return list
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < text.length) {
                val ch = text[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= text.length) error("Unterminated escape")
                        when (val esc = text[pos++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                val hex = text.substring(pos, pos + 4)
                                pos += 4
                                sb.append(hex.toInt(16).toChar())
                            }
                            else -> error("Invalid escape \\$esc")
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            error("Unterminated string")
        }

        private fun parseBoolean(): Boolean {
            return if (text.startsWith("true", pos)) {
                pos += 4
                true
            } else if (text.startsWith("false", pos)) {
                pos += 5
                false
            } else {
                error("Invalid boolean at $pos")
            }
        }

        private fun parseNull(): Any? {
            if (text.startsWith("null", pos)) {
                pos += 4
                return null
            }
            error("Invalid null at $pos")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (peek('-')) pos++
            while (pos < text.length && text[pos] in '0'..'9') pos++
            var isDouble = false
            if (pos < text.length && text[pos] == '.') {
                isDouble = true
                pos++
                while (pos < text.length && text[pos] in '0'..'9') pos++
            }
            if (pos < text.length && (text[pos] == 'e' || text[pos] == 'E')) {
                isDouble = true
                pos++
                if (pos < text.length && (text[pos] == '+' || text[pos] == '-')) pos++
                while (pos < text.length && text[pos] in '0'..'9') pos++
            }
            val raw = text.substring(start, pos)
            return if (isDouble) raw.toDouble() else raw.toLong()
        }

        private fun skipWhitespace() {
            while (pos < text.length && text[pos].isWhitespace()) {
                pos++
            }
        }

        private fun peek(expected: Char): Boolean = pos < text.length && text[pos] == expected

        private fun expect(expected: Char) {
            if (pos >= text.length || text[pos] != expected) {
                error("Expected '$expected' at $pos")
            }
            pos++
        }
    }
}
