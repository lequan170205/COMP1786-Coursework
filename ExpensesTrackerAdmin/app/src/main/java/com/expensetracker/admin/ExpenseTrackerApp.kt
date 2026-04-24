package com.expensetracker.admin

import android.app.Application
import com.expensetracker.admin.data.auth.AuthManager
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class ExpenseTrackerApp : Application() {

    @Inject
    lateinit var supabaseClient: io.github.jan.supabase.SupabaseClient

    override fun onCreate() {
        super.onCreate()
        // Initialize AuthManager with the Supabase client.
        // Must be done here (not in a Hilt module) because AuthManager is a plain
        // object singleton — it is not managed by Hilt's dependency graph.
        AuthManager.init(supabaseClient)
    }
}
