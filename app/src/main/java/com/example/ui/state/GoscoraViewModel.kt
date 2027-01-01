package com.example.ui.state

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.GoscoraApp
import com.example.data.local.ApiCacheMetaEntity
import com.example.data.model.AccuracySummary
import com.example.data.model.ApiProvider
import com.example.data.model.ConfidenceLevel
import com.example.data.model.ConnectionState
import com.example.data.model.DateScope
import com.example.data.model.EvaluationStatus
import com.example.data.model.FixtureWithPrediction
import com.example.data.model.MarketCategory
import com.example.data.model.PredictionHistoryEntry
import com.example.data.model.ProviderStatusInfo
import com.example.data.model.ProviderUsageStats
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class GoscoraUiState(
    val onboardingCompleted: Boolean = false,
    val autoRefreshEnabled: Boolean = true,
    val isAppInForeground: Boolean = true,
    val isQueueRunning: Boolean = false,
    val isOnline: Boolean = true,
    val hasInternetPermission: Boolean = true,
    val backendUrl: String? = null,
    val backendState: ConnectionState = ConnectionState.NOT_CONFIGURED,
    val backendMessage: String = "",
    val timezoneId: String = "UTC",
    val lastExternalSyncMs: Long = 0L,
    val lastUiTickMs: Long = System.currentTimeMillis(),
    val uiRefreshCount: Int = 0,
    val isRefreshing: Boolean = false,
    val syncNotice: String? = null,
    val searchQuery: String = "",
    val selectedDateScope: DateScope = DateScope.TODAY,
    val customDateIso: String = "",
    val selectedCountry: String = "All",
    val selectedCompetition: String = "All",
    val selectedMarketTab: MarketCategory = MarketCategory.MATCH_WINNER,
    val selectedConfidenceFilter: ConfidenceLevel? = null,
    val historyFilter: EvaluationStatus? = null,
    val generatingAiIds: Set<String> = emptySet(),
    val aiFeedbackMessage: String? = null,
    val providerStatuses: Map<ApiProvider, ProviderStatusInfo> = emptyMap(),
    val providerUsageStats: List<ProviderUsageStats> = emptyList(),
    val allFixtures: List<FixtureWithPrediction> = emptyList(),
    val historyEntries: List<PredictionHistoryEntry> = emptyList(),
    val accuracySummary: AccuracySummary = AccuracySummary(),
    val cacheMeta: List<ApiCacheMetaEntity> = emptyList()
) {
    val hasAnyDataProvider: Boolean
        get() = !backendUrl.isNullOrBlank() ||
            (providerStatuses[ApiProvider.SPORTSTATSAPI]?.isConfigured == true) ||
            (providerStatuses[ApiProvider.SPORTMONKS]?.isConfigured == true)

    val hasGroqConfigured: Boolean
        get() = !backendUrl.isNullOrBlank() ||
            (providerStatuses[ApiProvider.GROQ]?.isConfigured == true)

    val availableCountries: List<String>
        get() = listOf("All") + allFixtures.map { it.fixture.country }.filter { it.isNotBlank() }.distinct().sorted()

    val availableCompetitions: List<String>
        get() = listOf("All") + allFixtures
            .filter { selectedCountry == "All" || it.fixture.country == selectedCountry }
            .map { it.fixture.competition }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()

    val liveCount: Int
        get() = allFixtures.count { it.fixture.status.isLive }

    val predictedCount: Int
        get() = allFixtures.count { it.prediction != null }

    val aiAnalyzedCount: Int
        get() = allFixtures.count { !it.prediction?.aiSummary.isNullOrBlank() }
}

class GoscoraViewModel(application: Application) : AndroidViewModel(application) {
    private val goscoraApp = application as GoscoraApp
    private val repo = goscoraApp.repository
    private val networkMonitor = goscoraApp.networkMonitor

    private data class FilterState(
        val searchQuery: String = "",
        val selectedDateScope: DateScope = DateScope.TODAY,
        val customDateIso: String = "",
        val selectedCountry: String = "All",
        val selectedCompetition: String = "All",
        val selectedMarketTab: MarketCategory = MarketCategory.MATCH_WINNER,
        val selectedConfidenceFilter: ConfidenceLevel? = null,
        val historyFilter: EvaluationStatus? = null
    )

    private val filters = MutableStateFlow(FilterState(customDateIso = repo.todayUtc()))
    private val isRefreshing = MutableStateFlow(false)
    private val isAppInForeground = MutableStateFlow(true)
    private val syncNotice = MutableStateFlow<String?>(null)
    private val lastUiTickMs = MutableStateFlow(System.currentTimeMillis())
    private val uiRefreshCount = MutableStateFlow(0)
    private val generatingAiIds = MutableStateFlow<Set<String>>(emptySet())
    private val aiFeedbackMessage = MutableStateFlow<String?>(null)

    private val metaFlow = combine(
        repo.keyStore.onboardingCompletedFlow,
        repo.keyStore.autoRefreshEnabledFlow,
        repo.keyStore.timezoneIdFlow,
        repo.keyStore.lastExternalSyncFlow,
        repo.providerStatuses
    ) { onboarded, autoRefresh, tz, lastSync, providers ->
        MetaSnapshot(onboarded, autoRefresh, tz, lastSync, providers)
    }

    private data class MetaSnapshot(
        val onboarded: Boolean,
        val autoRefresh: Boolean,
        val tz: String,
        val lastSync: Long,
        val providers: Map<ApiProvider, ProviderStatusInfo>
    )

    private val dataFlow = combine(
        repo.fixturesWithPredictions,
        repo.historyEntries,
        repo.accuracySummary,
        repo.cacheMetaFlow,
        repo.providerUsageStats
    ) { fixtures, history, accuracy, cache, usage ->
        DataSnapshot(fixtures, history, accuracy, cache, usage)
    }

    private data class DataSnapshot(
        val fixtures: List<FixtureWithPrediction>,
        val history: List<PredictionHistoryEntry>,
        val accuracy: AccuracySummary,
        val cache: List<ApiCacheMetaEntity>,
        val usage: List<ProviderUsageStats>
    )

    private val transientFlow = combine(
        isRefreshing,
        syncNotice,
        lastUiTickMs,
        uiRefreshCount,
        generatingAiIds,
        aiFeedbackMessage,
        isAppInForeground,
        repo.isQueueRunning
    ) { arr ->
        TransientSnapshot(
            refreshing = arr[0] as Boolean,
            notice = arr[1] as String?,
            tickMs = arr[2] as Long,
            count = arr[3] as Int,
            aiIds = @Suppress("UNCHECKED_CAST") (arr[4] as Set<String>),
            aiMsg = arr[5] as String?,
            foreground = arr[6] as Boolean,
            queueRunning = arr[7] as Boolean
        )
    }

    private data class TransientSnapshot(
        val refreshing: Boolean,
        val notice: String?,
        val tickMs: Long,
        val count: Int,
        val aiIds: Set<String>,
        val aiMsg: String?,
        val foreground: Boolean,
        val queueRunning: Boolean
    )

    private val backendFlow = combine(
        repo.backendUrl,
        repo.backendState,
        repo.backendMessage,
        networkMonitor.isOnline
    ) { url, state, msg, online ->
        BackendSnapshot(url, state, msg, online)
    }

    private data class BackendSnapshot(
        val url: String?,
        val state: ConnectionState,
        val msg: String,
        val online: Boolean
    )

    val uiState: StateFlow<GoscoraUiState> = combine(
        metaFlow,
        dataFlow,
        filters,
        transientFlow,
        backendFlow
    ) { meta, data, filter, transient, backend ->
        GoscoraUiState(
            onboardingCompleted = meta.onboarded,
            autoRefreshEnabled = meta.autoRefresh,
            isAppInForeground = transient.foreground,
            isQueueRunning = transient.queueRunning,
            isOnline = backend.online,
            hasInternetPermission = networkMonitor.hasInternetPermission(),
            backendUrl = backend.url,
            backendState = backend.state,
            backendMessage = backend.msg,
            timezoneId = meta.tz,
            lastExternalSyncMs = meta.lastSync,
            lastUiTickMs = transient.tickMs,
            uiRefreshCount = transient.count,
            isRefreshing = transient.refreshing,
            syncNotice = transient.notice,
            searchQuery = filter.searchQuery,
            selectedDateScope = filter.selectedDateScope,
            customDateIso = filter.customDateIso,
            selectedCountry = filter.selectedCountry,
            selectedCompetition = filter.selectedCompetition,
            selectedMarketTab = filter.selectedMarketTab,
            selectedConfidenceFilter = filter.selectedConfidenceFilter,
            historyFilter = filter.historyFilter,
            generatingAiIds = transient.aiIds,
            aiFeedbackMessage = transient.aiMsg,
            providerStatuses = meta.providers,
            providerUsageStats = data.usage,
            allFixtures = data.fixtures,
            historyEntries = data.history,
            accuracySummary = data.accuracy,
            cacheMeta = data.cache
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = GoscoraUiState(
            isOnline = networkMonitor.checkCurrentConnectivity(),
            hasInternetPermission = networkMonitor.hasInternetPermission(),
            customDateIso = repo.todayUtc(),
            providerStatuses = ApiProvider.entries.associateWith { ProviderStatusInfo(it) }
        )
    )

    init {
        viewModelScope.launch {
            repo.refreshProviderKeyStatuses()
            syncCurrentScope(force = false)
        }
        observeReconnectRecovery()
        startFiveSecondUiRefreshLoop()
    }

    private fun observeReconnectRecovery() {
        viewModelScope.launch {
            var wasOffline = !networkMonitor.checkCurrentConnectivity()
            networkMonitor.isOnline.collect { online ->
                if (online && wasOffline) {
                    syncNotice.value = null
                    if (isAppInForeground.value) {
                        syncCurrentScope(force = true)
                    }
                }
                wasOffline = !online
            }
        }
    }

    /** Called by MainActivity lifecycle observer to pause polling in background. */
    fun setAppForeground(inForeground: Boolean) {
        val wasBg = !isAppInForeground.value
        isAppInForeground.value = inForeground
        if (inForeground && wasBg && uiState.value.hasAnyDataProvider) {
            lastUiTickMs.value = System.currentTimeMillis()
            viewModelScope.launch { syncCurrentScope(force = false) }
        }
    }

    private fun startFiveSecondUiRefreshLoop() {
        viewModelScope.launch {
            while (isActive) {
                delay(5_000L)
                val state = uiState.value
                // Pause unnecessary polling while backgrounded
                if (!state.autoRefreshEnabled || !state.isAppInForeground) continue

                lastUiTickMs.value = System.currentTimeMillis()
                uiRefreshCount.update { it + 1 }

                if (state.hasAnyDataProvider && !isRefreshing.value) {
                    val cycle = uiRefreshCount.value
                    if (syncNotice.value != null && state.isOnline && cycle % 3 == 0) {
                        // Fast automatic recovery (every 15s) after a transient wake-up / network error
                        syncCurrentScope(force = true)
                    } else if (state.selectedDateScope == DateScope.LIVE && cycle % 6 == 0) {
                        // Uses efficient Sportmonks /livescores/latest endpoint
                        repo.syncLiveFixtures(force = false, useLatestEndpoint = true)
                    } else if (cycle % 24 == 0) {
                        repo.syncFixturesForDate(targetDateForScope(state.selectedDateScope, state.customDateIso), force = false)
                        if (!repo.backendUrl.value.isNullOrBlank() || state.hasGroqConfigured) {
                            repo.processUpcomingPredictionQueue()
                        }
                    }
                }
            }
        }
    }

    fun filteredFixtures(state: GoscoraUiState): List<FixtureWithPrediction> {
        val today = repo.todayUtc()
        val yesterday = repo.dateOffsetUtc(-1)
        val tomorrow = repo.dateOffsetUtc(1)
        val query = state.searchQuery.trim().lowercase()

        return state.allFixtures.filter { item ->
            val f = item.fixture
            val dateMatch = when (state.selectedDateScope) {
                DateScope.YESTERDAY -> f.dateIso == yesterday
                DateScope.TODAY -> f.dateIso == today
                DateScope.TOMORROW -> f.dateIso == tomorrow
                DateScope.LIVE -> f.status.isLive
                DateScope.UPCOMING -> f.dateIso >= today && !f.status.isFinished
                DateScope.COMPLETED -> f.status.isFinished
                DateScope.CUSTOM -> f.dateIso == state.customDateIso
            }
            val countryMatch = state.selectedCountry == "All" || f.country == state.selectedCountry
            val compMatch = state.selectedCompetition == "All" || f.competition == state.selectedCompetition
            val searchMatch = query.isBlank() ||
                f.homeTeam.lowercase().contains(query) ||
                f.awayTeam.lowercase().contains(query) ||
                f.competition.lowercase().contains(query) ||
                f.country.lowercase().contains(query)
            dateMatch && countryMatch && compMatch && searchMatch
        }
    }

    fun observeFixtureDetail(stableId: String) = repo.observeFixtureDetail(stableId)

    fun completeOnboarding() {
        viewModelScope.launch { repo.keyStore.setOnboardingCompleted(true) }
    }

    fun setSearchQuery(query: String) { filters.update { it.copy(searchQuery = query) } }

    fun selectDateScope(scope: DateScope, customDate: String? = null) {
        filters.update { it.copy(selectedDateScope = scope, customDateIso = customDate ?: it.customDateIso) }
        viewModelScope.launch { syncCurrentScope(force = false) }
    }

    fun selectCountry(country: String) { filters.update { it.copy(selectedCountry = country, selectedCompetition = "All") } }
    fun selectCompetition(competition: String) { filters.update { it.copy(selectedCompetition = competition) } }
    fun selectMarketTab(market: MarketCategory) { filters.update { it.copy(selectedMarketTab = market) } }
    fun selectConfidenceFilter(level: ConfidenceLevel?) { filters.update { it.copy(selectedConfidenceFilter = level) } }
    fun selectHistoryFilter(status: EvaluationStatus?) { filters.update { it.copy(historyFilter = status) } }

    fun toggleAutoRefresh(enabled: Boolean) { viewModelScope.launch { repo.keyStore.setAutoRefreshEnabled(enabled) } }
    fun setTimezone(zoneId: String) { viewModelScope.launch { repo.keyStore.setTimezoneId(zoneId) } }

    fun manualRefresh() { viewModelScope.launch { syncCurrentScope(force = true) } }
    fun dismissAiMessage() { aiFeedbackMessage.value = null }

    fun triggerPredictionQueue() {
        viewModelScope.launch { repo.processUpcomingPredictionQueue() }
    }

    private suspend fun syncCurrentScope(force: Boolean) {
        if (isRefreshing.value) return
        isRefreshing.value = true
        try {
            repo.refreshProviderKeyStatuses()
            val cur = filters.value
            val notice = when (cur.selectedDateScope) {
                DateScope.LIVE -> repo.syncLiveFixtures(force = force, useLatestEndpoint = !force)
                DateScope.YESTERDAY -> repo.syncFixturesForDate(repo.dateOffsetUtc(-1), force = force)
                DateScope.TOMORROW -> repo.syncFixturesForDate(repo.dateOffsetUtc(1), force = force)
                DateScope.CUSTOM -> repo.syncFixturesForDate(cur.customDateIso.ifBlank { repo.todayUtc() }, force = force)
                DateScope.TODAY -> coroutineScope {
                    val leaguesJob = async { repo.syncLeagues(force = false) }
                    val liveJob = async { repo.syncLiveFixtures(force = force, useLatestEndpoint = false) }
                    val todayJob = async { repo.syncFixturesForDate(repo.todayUtc(), force = force) }
                    leaguesJob.await()
                    val liveErr = liveJob.await()
                    val todayErr = todayJob.await()
                    todayErr ?: liveErr
                }
                DateScope.UPCOMING -> coroutineScope {
                    val d0 = async { repo.syncFixturesForDate(repo.todayUtc(), force = force) }
                    val d1 = async { repo.syncFixturesForDate(repo.dateOffsetUtc(1), force = force) }
                    d0.await() ?: d1.await()
                }
                DateScope.COMPLETED -> coroutineScope {
                    val d0 = async { repo.syncFixturesForDate(repo.dateOffsetUtc(-1), force = force) }
                    val d1 = async { repo.syncFixturesForDate(repo.todayUtc(), force = force) }
                    d0.await() ?: d1.await()
                }
            }
            syncNotice.value = notice
            lastUiTickMs.value = System.currentTimeMillis()
            if (!repo.backendUrl.value.isNullOrBlank() || uiState.value.hasGroqConfigured) {
                viewModelScope.launch { repo.processUpcomingPredictionQueue() }
            }
        } finally {
            isRefreshing.value = false
        }
    }

    fun enrichFixtureDetails(fixtureId: String) {
        viewModelScope.launch { repo.enrichFixtureStats(fixtureId) }
    }

    fun generateAiAnalysis(fixtureId: String) {
        if (fixtureId in generatingAiIds.value) return
        viewModelScope.launch {
            generatingAiIds.update { it + fixtureId }
            val result = repo.generateAiExplanation(fixtureId)
            generatingAiIds.update { it - fixtureId }
            aiFeedbackMessage.value = result.fold(
                onSuccess = { "AI analysis updated via Groq (openai/gpt-oss-120b)." },
                onFailure = { it.message ?: "Unable to generate AI analysis." }
            )
        }
    }

    fun saveProviderKeyOnly(provider: ApiProvider, rawKey: String) {
        viewModelScope.launch { repo.saveProviderKeyOnly(provider, rawKey) }
    }

    fun testProviderConnection(provider: ApiProvider, rawKey: String = "") {
        viewModelScope.launch {
            val res = repo.testProviderConnection(provider, rawKey)
            if (res.state == ConnectionState.CONNECTED && provider != ApiProvider.GROQ) {
                syncCurrentScope(force = true)
            }
        }
    }

    fun disconnectProvider(provider: ApiProvider) {
        viewModelScope.launch { repo.disconnectProvider(provider) }
    }

    fun saveBackendUrl(rawUrl: String) {
        viewModelScope.launch { repo.saveBackendUrl(rawUrl) }
    }

    fun testBackendConnection(rawUrl: String = "") {
        viewModelScope.launch {
            val res = repo.testBackendConnection(rawUrl)
            if (res.state == ConnectionState.CONNECTED) {
                syncCurrentScope(force = true)
            }
        }
    }

    fun clearBackendUrl() {
        viewModelScope.launch { repo.clearBackendUrl() }
    }

    fun clearCache() {
        viewModelScope.launch {
            repo.clearAllCache()
            syncNotice.value = "Local cache cleared."
        }
    }

    suspend fun hasAdminPasscode(): Boolean = repo.keyStore.hasAdminPasscode()
    suspend fun setAdminPasscode(passcode: String): Boolean = repo.keyStore.setAdminPasscode(passcode)
    suspend fun verifyAdminPasscode(passcode: String): Boolean = repo.keyStore.verifyAdminPasscode(passcode)

    fun targetDateForScope(scope: DateScope, customIso: String): String = when (scope) {
        DateScope.YESTERDAY -> repo.dateOffsetUtc(-1)
        DateScope.TOMORROW -> repo.dateOffsetUtc(1)
        DateScope.CUSTOM -> customIso.ifBlank { repo.todayUtc() }
        else -> repo.todayUtc()
    }
}
