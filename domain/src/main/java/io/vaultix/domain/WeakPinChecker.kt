/*
 * Vaultix — domain
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 * ---------------------------------------------------------------------------
 * 弱 PIN 识别与密码锁强度校验（2026-12-27 统一门锁定稿 §2 / §8）。
 *
 * 为什么专打「常见字典 / 全同 / 连续升降序 / 短周期重复」：
 * PIN 信封有 5 次重试熔断，防得住盲猜百万空间，防不住 `123456` 在第 1 次就命中。
 * 警告**只提醒不硬拦**；纯 Kotlin 实现、零 Android 依赖，方便纯 JVM 单测。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.domain

object WeakPinChecker {

    /** 密码锁最少位数（含字母与数字）。 */
    const val MIN_PASS_LENGTH: Int = 8

    private val COMMON_PINS: Set<String> = setOf(
        "123456", "000000", "111111", "222222", "333333", "444444", "555555",
        "666666", "777777", "888888", "999999", "654321", "12345678", "87654321",
        "112233", "121212", "123123", "520520", "131452", "102030", "135790",
    )

    /** 是否为易在前几次尝试内被猜中的弱 PIN（只做模式与字典判断，不做位数门槛）。 */
    fun isWeak(pin: String): Boolean {
        if (pin.length < MIN_PATTERN_LENGTH || pin.any { it !in '0'..'9' }) return false
        if (pin in COMMON_PINS) return true
        if (pin.all { it == pin.first() }) return true
        if (isSequential(pin)) return true
        return isShortCycleRepeat(pin)
    }

    /** 密码门锁强度门槛：至少 8 位且同时含字母与数字（符号不限）。 */
    fun isStrongPassphrase(passphrase: String): Boolean =
        passphrase.length >= MIN_PASS_LENGTH &&
            passphrase.any { it.isLetter() } &&
            passphrase.any { it.isDigit() }

    private fun isSequential(pin: String): Boolean {
        if (pin.length < MIN_PATTERN_LENGTH) return false
        // 手机数字键盘 9→0 也算连号（回绕）：差值对 10 取模后步长只能是 +1 或 -1（即 9）。
        val step = (pin[1] - pin[0] + DIGIT_MODULO) % DIGIT_MODULO
        if (step != ASC_STEP && step != DESC_WRAP_STEP) return false
        for (i in 1 until pin.length) {
            if ((pin[i] - pin[i - 1] + DIGIT_MODULO) % DIGIT_MODULO != step) return false
        }
        return true
    }

    private fun isShortCycleRepeat(pin: String): Boolean {
        if (pin.length < MIN_PATTERN_LENGTH) return false
        for (period in 1..MAX_CYCLE_PERIOD) {
            if (pin.length % period != 0 || pin.length / period < 2) continue
            var matches = true
            for (i in period until pin.length) {
                if (pin[i] != pin[i - period]) {
                    matches = false
                    break
                }
            }
            if (matches) return true
        }
        return false
    }

    private const val MAX_CYCLE_PERIOD = 3
    private const val MIN_PATTERN_LENGTH = 4
    private const val ASC_STEP = 1
    private const val DESC_WRAP_STEP = 9
    private const val DIGIT_MODULO = 10
}
