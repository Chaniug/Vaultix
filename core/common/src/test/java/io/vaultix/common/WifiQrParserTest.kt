/*
 * Vaultix — core:common (test)
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 钉住 `WIFI:` 分享二维码的解析契约（ZXing 读侧约定）。 */
class WifiQrParserTest {

    @Test
    fun `标准WPA格式解析全字段`() {
        val result = WifiQrParser.parse("WIFI:T:WPA;S:MyHome;P:s3cr3t;H:false;;")
        assertEquals("MyHome", result?.ssid)
        assertEquals("s3cr3t", result?.password)
        assertEquals(WifiAuthType.WPA, result?.authType)
        assertFalse(result?.hidden ?: true)
    }

    @Test
    fun `隐藏网络H为true`() {
        val result = WifiQrParser.parse("WIFI:T:WPA;S:HiddenNet;P:pwd;H:true;;")
        assertTrue(result?.hidden ?: false)
    }

    @Test
    fun `开放网络无密码`() {
        val result = WifiQrParser.parse("WIFI:T:nopass;S:Guest;H:false;;")
        assertEquals("Guest", result?.ssid)
        assertEquals("", result?.password)
        assertEquals(WifiAuthType.NONE, result?.authType)
    }

    @Test
    fun `缺省T按开放网络处理`() {
        val result = WifiQrParser.parse("WIFI:S:OpenNet;;")
        assertEquals(WifiAuthType.NONE, result?.authType)
    }

    @Test
    fun `企业级EAP类型`() {
        val result = WifiQrParser.parse("WIFI:T:WPA2-EAP;S:Corp;P:pwd;;")
        assertEquals(WifiAuthType.ENTERPRISE, result?.authType)
    }

    @Test
    fun `未知认证类型保留原文`() {
        val result = WifiQrParser.parse("WIFI:T:VENDOR-X;S:Weird;P:pwd;;")
        assertEquals(WifiAuthType.UNKNOWN, result?.authType)
        assertEquals("VENDOR-X", result?.authTypeRaw)
    }

    @Test
    fun `转义分号冒号逗号反斜杠正确还原`() {
        // SSID 含分号与冒号，密码含逗号与反斜杠
        val result = WifiQrParser.parse("WIFI:T:WPA;S:My\\;Net\\:5G;P:a\\,b\\\\c;;")
        assertEquals("My;Net:5G", result?.ssid)
        assertEquals("a,b\\c", result?.password)
    }

    @Test
    fun `大小写前缀与字段名不敏感`() {
        val result = WifiQrParser.parse("wifi:t:wpa;s:CiNet;p:PASS;h:TRUE;;")
        assertEquals("CiNet", result?.ssid)
        assertEquals("PASS", result?.password)
        assertEquals(WifiAuthType.WPA, result?.authType)
        assertTrue(result?.hidden ?: false)
    }

    @Test
    fun `前后空白被裁剪`() {
        val result = WifiQrParser.parse("  WIFI:S:TrimMe;;  ")
        assertEquals("TrimMe", result?.ssid)
    }

    @Test
    fun `SSID为空返回null`() {
        assertNull(WifiQrParser.parse("WIFI:T:WPA;S:;P:pwd;;"))
        assertNull(WifiQrParser.parse("WIFI:T:WPA;P:pwd;;"))
    }

    @Test
    fun `无WIFI前缀返回null`() {
        assertNull(WifiQrParser.parse("WIFI:T:WPA;S:x;;".removePrefix("WIFI:")))
        assertNull(WifiQrParser.parse("otpauth://totp/x"))
        assertNull(WifiQrParser.parse("https://example.com"))
        assertNull(WifiQrParser.parse(null))
        assertNull(WifiQrParser.parse(""))
    }

    @Test
    fun `损坏输入不抛异常`() {
        // 无分号、无冒号、孤立反斜杠都不应崩溃
        assertNull(WifiQrParser.parse("WIFI:"))
        assertNull(WifiQrParser.parse("WIFI:garbage"))
        val partial = WifiQrParser.parse("WIFI:S:Broken\\")
        assertEquals("Broken\\", partial?.ssid)
    }

    // ---- encode（亮码分享）----

    @Test
    fun `encode生成标准串并可往返`() {
        val credentials = WifiQrCredentials(
            ssid = "MyHome", password = "s3cr3t",
            authType = WifiAuthType.WPA,
        )
        val encoded = WifiQrParser.encode(credentials)
        assertEquals("WIFI:T:WPA;S:MyHome;P:s3cr3t;H:false;;", encoded)
        val roundTrip = WifiQrParser.parse(encoded)
        assertEquals(credentials.ssid, roundTrip?.ssid)
        assertEquals(credentials.password, roundTrip?.password)
        assertEquals(credentials.authType, roundTrip?.authType)
    }

    @Test
    fun `encode转义分号冒号反斜杠并往返`() {
        val credentials = WifiQrCredentials(
            ssid = "My;Home:2", password = "p\\a,ss;",
            authType = WifiAuthType.WPA, hidden = true,
        )
        val encoded = WifiQrParser.encode(credentials)
        val roundTrip = WifiQrParser.parse(encoded)
        assertEquals(credentials.ssid, roundTrip?.ssid)
        assertEquals(credentials.password, roundTrip?.password)
        assertTrue(roundTrip?.hidden ?: false)
    }

    @Test
    fun `encode开放网络与空SSID`() {
        val open = WifiQrCredentials(ssid = "Guest", authType = WifiAuthType.NONE)
        assertEquals("WIFI:T:nopass;S:Guest;P:;H:false;;", WifiQrParser.encode(open))
        assertNull(WifiQrParser.encode(WifiQrCredentials(ssid = "")))
        assertNull(WifiQrParser.encode(WifiQrCredentials(ssid = "   ")))
    }
}
