package io.captain.tools.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.captain.tools.core.dex.AdvancedDexEngine
import io.captain.tools.core.dex.DEXSearchEngine
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object EngineModule {

    @Provides
    @Singleton
    fun provideAdvancedDexEngine(): AdvancedDexEngine = AdvancedDexEngine.getInstance()

    @Provides
    @Singleton
    fun provideDexSearchEngine(): DEXSearchEngine = DEXSearchEngine()
}
