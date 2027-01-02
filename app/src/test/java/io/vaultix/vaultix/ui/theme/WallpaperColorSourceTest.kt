/*
 * Vaultix — app（单测）
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.theme

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** 壁纸主色双屏优先级单测（2027-01-02）：主屏优先、锁屏兜底、全空返回 null。 */
class WallpaperColorSourceTest {

    private val systemBlue = 0xFF1B6EF3.toInt()
    private val lockRed = 0xFFD32F2F.toInt()

    @Test
    fun `主屏有颜色时优先取主屏`() {
        assertThat(pickPrimary(systemBlue, lockRed)).isEqualTo(systemBlue)
    }

    @Test
    fun `主屏为空时回退锁屏`() {
        assertThat(pickPrimary(null, lockRed)).isEqualTo(lockRed)
    }

    @Test
    fun `两路都为空时返回null`() {
        assertThat(pickPrimary(null, null)).isNull()
    }

    @Test
    fun `壁纸像素采样限制最长边且至少一像素`() {
        assertThat(sampleSize(1080, 2400).first).isAtMost(128)
        assertThat(sampleSize(1080, 2400).second).isAtMost(128)
        assertThat(sampleSize(0, -1)).isEqualTo(1 to 1)
        assertThat(sampleSize(48, 96)).isEqualTo(48 to 96)
    }
}
