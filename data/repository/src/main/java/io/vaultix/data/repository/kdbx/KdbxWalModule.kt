/*
 * Vaultix — data:repository
 * Copyright (C) 2026 Vaultix contributors
 *
 * Licensed under the GNU General Public License v3 (or later).
 */
package io.vaultix.data.repository.kdbx

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object KdbxWalModule {

    @Provides
    @Singleton
    fun provideKdbxWalStore(@ApplicationContext context: Context): KdbxWalStore =
        FileKdbxWalStore(
            rootDir = File(context.applicationContext.noBackupFilesDir, "kdbx_wal"),
            crypto = KeystoreWalCrypto(),
        )

    @Provides
    @Singleton
    fun provideKdbxBaseSnapshotStore(@ApplicationContext context: Context): KdbxBaseSnapshotStore =
        FileKdbxBaseSnapshotStore(
            dir = File(context.applicationContext.noBackupFilesDir, "kdbx_base"),
        )
}
