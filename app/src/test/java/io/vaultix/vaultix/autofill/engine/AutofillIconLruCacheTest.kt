/*
 * Vaultix — app:autofill · engine 单测
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License version 3 of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.autofill.engine

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** 填充面板成品图标内存 LRU 的容量与访问序淘汰回归。 */
class AutofillIconLruCacheTest {

    @Test
    fun `容量满时淘汰最久未访问项_最近命中过的项保留`() {
        val cache = AutofillIconLruCache<String>(maxEntries = 3)
        cache.put("a", "A")
        cache.put("b", "B")
        cache.put("c", "C")

        // 访问 a 使其变为最近使用；此时最久未用的是 b。
        assertThat(cache.get("a")).isEqualTo("A")

        cache.put("d", "D")
        assertThat(cache.size).isEqualTo(3)
        assertThat(cache.get("b")).isNull()
        assertThat(cache.get("a")).isEqualTo("A")
        assertThat(cache.get("c")).isEqualTo("C")
        assertThat(cache.get("d")).isEqualTo("D")
    }

    @Test
    fun `覆盖同 key 更新值且不撑大容量`() {
        val cache = AutofillIconLruCache<String>(maxEntries = 2)
        cache.put("k", "v1")
        cache.put("k", "v2")
        cache.put("other", "x")

        assertThat(cache.size).isEqualTo(2)
        assertThat(cache.get("k")).isEqualTo("v2")
    }
}
