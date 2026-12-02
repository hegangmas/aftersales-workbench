package com.example

import com.example.data.CallBridgeConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class CallBridgeConfigTest {
    @Test
    fun preservesSharedPortPath() {
        val config = CallBridgeConfig(deviceId = "phone 1", serverHost = "http://example.test/callbridge-phone/")
        assertEquals("http://example.test/callbridge-phone/health", config.buildHealthUrl())
        assertEquals("ws://example.test/callbridge-phone/ws?deviceId=phone%201", config.buildWebSocketUrl())
        assertEquals("http://example.test/callbridge-phone/api/upload", config.buildUploadUrl())
    }

    @Test
    fun supportsLegacyPortAndSecureEntry() {
        assertEquals("http://192.168.1.100:8000/health", CallBridgeConfig().buildHealthUrl())
        val secure = CallBridgeConfig(serverHost = "https://example.test/callbridge-phone")
        assertEquals("wss://example.test/callbridge-phone/ws?deviceId=agent_01", secure.buildWebSocketUrl())
        assertEquals("https://example.test/callbridge-phone/api/upload", secure.buildUploadUrl())
    }

    @Test
    fun rejectsAmbiguousBaseAddress() {
        assertEquals("", CallBridgeConfig(serverHost = "http://example.test/path?token=test").buildHealthUrl())
        assertEquals("", CallBridgeConfig(serverHost = "http://").buildWebSocketUrl())
    }

    @Test
    fun apiKeyDefaultsToEmptyAndTrimsForAuthHeader() {
        val defaultConfig = CallBridgeConfig()
        assertEquals("", defaultConfig.apiKey)
        assertNull(defaultConfig.authHeaderValue())
        assertNull(CallBridgeConfig(apiKey = "   \t\n ").authHeaderValue())
        assertEquals("secret-token-123", CallBridgeConfig(apiKey = "  secret-token-123  ").authHeaderValue())
    }

    @Test
    fun buildWebSocketUrlNeverLeaksApiKey() {
        val secret = "super-secret-api-key-987"
        val config = CallBridgeConfig(
            deviceId = "phone_ab12cd",
            serverHost = "https://example.test/callbridge-phone",
            apiKey = secret,
        )
        val wsUrl = config.buildWebSocketUrl()
        assertEquals("wss://example.test/callbridge-phone/ws?deviceId=phone_ab12cd", wsUrl)
        assertFalse(wsUrl.contains(secret))
        assertFalse(wsUrl.contains("apiKey", ignoreCase = true))
        assertFalse(wsUrl.contains("X-API-Key", ignoreCase = true))
    }
}
