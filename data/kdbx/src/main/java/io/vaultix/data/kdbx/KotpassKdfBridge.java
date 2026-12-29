/*
 * Vaultix — data:kdbx
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free
 * Software Foundation, either version 3 of the License, or (at your option)
 * any later version.
 *
 * ---------------------------------------------------------------------------
 * kotpass 的 `BaseKdfProvider` / `KeyTransform` 是 Kotlin `internal`：
 * JVM 层面 public，但 Kotlin 编译器按 metadata 拦截（INVISIBLE_REFERENCE）。
 * Java 编译器只读 JVM 可见性 ⇒ 用**编译期绑定**而不是反射，R8 混淆时自动跟随重写。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.data.kdbx;

import app.keemobile.kotpass.cryptography.KeyTransform;
import app.keemobile.kotpass.cryptography.format.BaseKdfProvider;
import app.keemobile.kotpass.cryptography.format.KdfProvider;
import app.keemobile.kotpass.database.Credentials;
import app.keemobile.kotpass.database.header.DatabaseHeader;
import app.keemobile.kotpass.database.header.KdfParameters;
import app.keemobile.kotpass.io.RealBufferedStream;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import okio.Okio;

/** kotpass KDF 编译期桥 + 全 App 统一派生调度（共享在途计算 + 单并发限流 + 低线程优先级）。 */
public final class KotpassKdfBridge {

    /** 全局 Argon2 并发闸：同一时刻最多 1 个 Argon2（4 线程）在跑，杜绝多路 8 线程打满 CPU。 */
    private static final Semaphore KDF_GATE = new Semaphore(1, true);

    private static final ExecutorService KDF_EXECUTOR = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "kdbx-kdf-shared");
        t.setDaemon(true);
        return t;
    });

    /** 在途派生任务表：相同 KDF 参数 + 相同 compositeKey 的所有调用方共享同一个 Future。 */
    private static final ConcurrentHashMap<String, CompletableFuture<byte[]>> INFLIGHT = new ConcurrentHashMap<>();

    private KotpassKdfBridge() {
    }

    public static KdfProvider defaultProvider() {
        return BaseKdfProvider.INSTANCE;
    }

    /** 与 kotpass `KeyTransform.compositeKey` 逐字节一致的合成密钥（同 Java 桥接原因）。 */
    public static byte[] compositeKey(Credentials credentials) {
        return KeyTransform.INSTANCE.compositeKey(credentials);
    }

    /** 只解析 KDBX 文件头的 KDF 参数（不跑 KDF、不解密 XML），供后台闲时预派生加速器使用。 */
    public static KdfParameters kdfParametersOf(byte[] fileBytes) {
        RealBufferedStream stream = new RealBufferedStream(Okio.source(new ByteArrayInputStream(fileBytes)));
        try {
            DatabaseHeader header = DatabaseHeader.Companion.readFrom$kotpass(stream);
            if (header instanceof DatabaseHeader.Ver4x) {
                return ((DatabaseHeader.Ver4x) header).getKdfParameters();
            }
            return null;
        } finally {
            stream.close();
        }
    }

    private static byte[] runKdfGated(KdfParameters parameters, byte[] compositeKey) {
        // 派生前先卡 Argon2 内存上限（防止恶意 KDF 参数撑爆 Java 堆 / toInt 溢出），再排队等锁。
        KdbxSafetyLimits.INSTANCE.ensureArgon2MemoryAllowed(parameters);
        KDF_GATE.acquireUninterruptibly();
        try {
            // 把 CPU 密集的 Argon2 放到低优先级（nice）上跑：Android 调度器优先保 UI/触控线程，绝不掉帧。
            try {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            } catch (Throwable ignored) {
                // JVM 单测无 android.os.Process 原生实现，忽略即可。
            }
            return BaseKdfProvider.INSTANCE.transformKey(parameters, compositeKey);
        } finally {
            KDF_GATE.release();
        }
    }

    /**
     * 共享派生入口（同步非挂起，可被 `KdfProvider.transformKey` 与后台预热同时调用）：
     * - 同一盐参数 + 同一 compositeKey 在途任务全局唯一：预热在算时前台也来开库，前台直接搭同一班车；
     * - 调用方协程取消不影响后台这次计算完成（算完结果回到会话/信封，后续打开直接受益）；
     * - 同一时刻最多一个 KDF 实际执行（`KDF_GATE`），不同库同时缺加速器也只排队不挤爆 CPU。
     */
    public static byte[] deriveShared(KdfParameters parameters, byte[] compositeKey) {
        // 入队前早退：超参数直接抛给调用方，不占 INFLIGHT、不排队进 KDF_GATE。
        KdbxSafetyLimits.INSTANCE.ensureArgon2MemoryAllowed(parameters);
        String key = deriveKey(parameters, compositeKey);
        CompletableFuture<byte[]> future;
        boolean owner = false;
        synchronized (INFLIGHT) {
            CompletableFuture<byte[]> existing = INFLIGHT.get(key);
            if (existing != null && !existing.isDone()) {
                future = existing;
            } else {
                future = new CompletableFuture<>();
                INFLIGHT.put(key, future);
                final CompletableFuture<byte[]> self = future;
                future.whenComplete((r, ex) -> INFLIGHT.remove(key, self));
                owner = true;
            }
        }
        if (owner) {
            final CompletableFuture<byte[]> target = future;
            final byte[] ckCopy = compositeKey.clone();
            KDF_EXECUTOR.execute(() -> {
                try {
                    target.complete(runKdfGated(parameters, ckCopy));
                } catch (Throwable error) {
                    target.completeExceptionally(error);
                }
            });
        }
        try {
            return future.get().clone();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("KDF interrupted", e);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException) throw (RuntimeException) cause;
            if (cause instanceof Error) throw (Error) cause;
            throw new IllegalStateException("KDF failed", cause);
        }
    }

    private static String deriveKey(KdfParameters parameters, byte[] compositeKey) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(parameters.toString().getBytes(StandardCharsets.UTF_8));
            md.update((byte) 0);
            return bytesToHex(md.digest(compositeKey));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static String bytesToHex(byte[] b) {
        StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte value : b) {
            sb.append(String.format("%02x", value & 0xff));
        }
        return sb.toString();
    }
}
