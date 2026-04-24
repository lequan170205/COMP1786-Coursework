package com.expensetracker.admin.di

import com.expensetracker.admin.BuildConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.storage.Storage
import io.github.jan.supabase.storage.storage
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds

@Module
@InstallIn(SingletonComponent::class)
object SupabaseModule {

    /**
     * Creates the SupabaseClient for the Admin App.
     *
     * Auth strategy:
     *   - Uses the publishable anon key for every Supabase product.
     *   - After sign-in, the Auth plugin attaches the admin user's JWT to requests.
     *   - Database and Storage access are granted through RLS policies, not a service key.
     */
    @Provides
    @Singleton
    fun provideSupabaseClient(): SupabaseClient {
        return createSupabaseClient(
            supabaseUrl = BuildConfig.SUPABASE_URL,
            supabaseKey = BuildConfig.SUPABASE_ANON_KEY,
        ) {
            requestTimeout = 45.seconds
            install(io.github.jan.supabase.gotrue.Auth)
            install(Storage)
            install(Postgrest)
            install(Realtime)
        }
    }

    @Provides
    @Singleton
    fun provideStorage(supabaseClient: SupabaseClient): Storage =
        supabaseClient.storage
}
