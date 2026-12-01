package com.example

import com.example.data.CallBridgeConfig
import org.junit.Assert.assertEquals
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
}
