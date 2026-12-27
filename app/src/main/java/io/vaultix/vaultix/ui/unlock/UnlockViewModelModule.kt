package io.vaultix.vaultix.ui.unlock

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.vaultix.domain.HouseDoorLockRepository

/** 为 `UnlockViewModelSeams` 装配生产依赖（测试直接 new 空 seams，再按字段覆写调度器/仓库接缝）。 */
@Module
@InstallIn(SingletonComponent::class)
object UnlockViewModelModule {

    @Provides
    fun provideUnlockViewModelSeams(doorLocks: HouseDoorLockRepository): UnlockViewModelSeams =
        UnlockViewModelSeams().apply { this.doorLocks = doorLocks }
}
