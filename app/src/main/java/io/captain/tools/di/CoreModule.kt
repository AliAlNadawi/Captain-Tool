package io.captain.tools.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.captain.tools.core.security.VaultManager
import io.captain.tools.util.SettingsManager
import io.captain.tools.util.FileOperationManager
import io.captain.tools.data.repository.FileRepository
import io.captain.tools.data.repository.ApkRepository
import io.captain.tools.data.local.db.AppDatabase
import io.captain.tools.data.local.db.FolderCacheDao
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object CoreModule {

    @Provides
    @Singleton
    fun provideSettingsManager(@ApplicationContext context: Context): SettingsManager {
        return SettingsManager(context)
    }

    @Provides
    @Singleton
    fun provideVaultManager(@ApplicationContext context: Context): VaultManager {
        return VaultManager(context)
    }

    @Provides
    @Singleton
    fun provideFileRepository(@ApplicationContext context: Context): FileRepository {
        return FileRepository(context)
    }

    @Provides
    @Singleton
    fun provideApkRepository(@ApplicationContext context: Context): ApkRepository {
        return ApkRepository(context)
    }

    @Provides
    fun provideFileOperationManager(@ApplicationContext context: Context, repository: FileRepository): FileOperationManager {
        return FileOperationManager(context, repository)
    }

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase {
        return AppDatabase.getInstance(context)
    }

    @Provides
    fun provideFolderCacheDao(db: AppDatabase): FolderCacheDao {
        return db.folderCacheDao()
    }
}
