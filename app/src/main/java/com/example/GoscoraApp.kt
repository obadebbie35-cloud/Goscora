package com.example

import android.app.Application
import com.example.data.local.GoscoraDatabase
import com.example.data.network.NetworkMonitor
import com.example.data.repository.GoscoraRepository
import com.example.data.security.SecureKeyStore

class GoscoraApp : Application() {
    lateinit var repository: GoscoraRepository
        private set
    lateinit var networkMonitor: NetworkMonitor
        private set

    override fun onCreate() {
        super.onCreate()
        networkMonitor = NetworkMonitor(this)
        val database = GoscoraDatabase.getInstance(this)
        val keyStore = SecureKeyStore(this)
        repository = GoscoraRepository(
            dao = database.dao(),
            keyStore = keyStore
        )
    }
}
