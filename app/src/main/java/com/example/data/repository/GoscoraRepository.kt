package com.example.data.repository

import com.example.data.engine.FixtureNormalizer
import com.example.data.engine.PoissonPredictionEngine
import com.example.data.local.ApiCacheMetaEntity
import com.example.data.local.CompetitionEntity
import com.example.data.local.FixtureEntity
import com.example.data.local.GoscoraDao
import com.example.data.local.HistoryEntity
import com.example.data.local.PredictionEntity
import com.example.data.local.ProviderUsageEntity
import com.example.data.model.AccuracySummary
import com.example.data.model.ApiProvider
import com.example.data.model.ConfidenceLevel
import com.example.data.model.ConnectionState
import com.example.data.model.ConnectionTestResult
import com.example.data.model.EvaluationStatus
import com.example.data.model.FixtureItem
import com.example.data.model.FixtureWithPrediction
import com.example.data.model.LeagueSummary
import com.example.data.model.MatchPrediction
import com.example.data.model.MatchStatus
import com.example.data.model.PredictionHistoryEntry
import com.example.data.model.ProviderStatusInfo
import com.example.data.model.ProviderUsageStats
import com.example.data.remote.GoscoraBackendClient
import com.example.data.remote.GroqAiClient
import com.example.data.remote.HttpClientProvider
import com.example.data.remote.SportStatsApiClient
import com.example.data.remote.SportmonksApiClient
import com.example.data.security.SecureKeyStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Single source of truth coordinating:
 * - Encrypted API key management (AndroidKeyStore)
 * - Real SportStatsAPI & Sportmonks fetching with multi-signal deduplication & conflict logging
 * - Quota-safe TTL caching, usage monitoring & exponential backoff on HTTP 429
 * - Mathematical Poisson prediction engine
 * - Throttled background Groq AI prediction queue (never modifies math probabilities)
 * - Prediction history persistence & automatic evaluation when matches finish
 */
class GoscoraRepository(
    private val dao: GoscoraDao,
    val keyStore: SecureKeyStore,
    private val sportStatsClient: SportStatsApiClient = SportStatsApiClient(),
    private val sportmonksClient: SportmonksApiClient = SportmonksApiClient(),
    private val groqClient: GroqAiClient = GroqAiClient(),
    private val backendClient: GoscoraBackendClient = GoscoraBackendClient(sportStatsClient)
) {

    companion object {
        private const val TTL_LIVE_MS = 30_000L          // 30s for live latest updates
        private const val TTL_TODAY_MS = 120_000L        // 2 min for today's slate
        private const val TTL_UPCOMING_MS = 600_000L     // 10 min for future days
        private const val TTL_HISTORICAL_MS = 1_800_000L // 30 min for completed/past days
        private const val BACKOFF_BASE_MS = 60_000L
        private const val BACKOFF_MAX_MS = 900_000L
        private const val MAX_AUTO_AI_BATCH = 3          // Quota-safe Groq batch limit per sync
        private const val KEY_FACTOR_SEP = "\u001F"
    }

    private val _providerStatuses = MutableStateFlow(
        ApiProvider.entries.associateWith { ProviderStatusInfo(provider = it) }
    )
    val providerStatuses: StateFlow<Map<ApiProvider, ProviderStatusInfo>> = _providerStatuses.asStateFlow()

    private val _isQueueRunning = MutableStateFlow(false)
    val isQueueRunning: StateFlow<Boolean> = _isQueueRunning.asStateFlow()

    private val _backendUrl = MutableStateFlow<String?>(null)
    val backendUrl: StateFlow<String?> = _backendUrl.asStateFlow()

    private val _backendState = MutableStateFlow(ConnectionState.NOT_CONFIGURED)
    val backendState: StateFlow<ConnectionState> = _backendState.asStateFlow()

    private val _backendMessage = MutableStateFlow("")
    val backendMessage: StateFlow<String> = _backendMessage.asStateFlow()

    private val backoffAttempts = mutableMapOf<ApiProvider, Int>()

    val fixturesWithPredictions: Flow<List<FixtureWithPrediction>> =
        combine(dao.observeAllFixtures(), dao.observeAllPredictions()) { fixtures, preds ->
            val predMap = preds.associateBy { it.fixtureId }
            fixtures.map { entity ->
                FixtureWithPrediction(
                    fixture = entity.toDomain(isFromCache = true),
                    prediction = predMap[entity.stableId]?.toDomain()
                )
            }
        }

    fun observeFixtureDetail(stableId: String): Flow<FixtureWithPrediction?> =
        combine(dao.observeFixture(stableId), dao.observePrediction(stableId)) { f, p ->
            f?.let { FixtureWithPrediction(it.toDomain(isFromCache = true), p?.toDomain()) }
        }

    val historyEntries: Flow<List<PredictionHistoryEntry>> =
        dao.observeHistory().map { list -> list.map { it.toDomain() } }

    val providerUsageStats: Flow<List<ProviderUsageStats>> =
        dao.observeProviderUsage().map { rows ->
            val byKey = rows.associateBy { it.providerKey }
            ApiProvider.entries.map { provider ->
                val row = byKey[provider.name]
                if (row != null) {
                    ProviderUsageStats(
                        provider = provider,
                        totalRequests = row.totalRequests,
                        failedRequests = row.failedRequests,
                        rateLimitHits = row.rateLimitHits,
                        cachedResponses = row.cachedResponses,
                        lastSuccessAtMs = row.lastSuccessAtMs,
                        remainingQuota = row.remainingQuota,
                        quotaWindowLabel = row.quotaWindowLabel
                    )
                } else {
                    ProviderUsageStats(provider = provider)
                }
            }
        }

    val competitionsFlow: Flow<List<LeagueSummary>> =
        dao.observeCompetitions().map { rows ->
            rows.map {
                LeagueSummary(
                    id = it.externalId,
                    name = it.name,
                    country = it.country,
                    provider = it.provider,
                    seasonId = it.seasonId
                )
            }
        }

    val accuracySummary: Flow<AccuracySummary> = historyEntries.map { list ->
        val evaluated = list.filter { it.status1X2 == EvaluationStatus.CORRECT || it.status1X2 == EvaluationStatus.INCORRECT }
        val pending = list.filter { it.status1X2 == EvaluationStatus.PENDING }
        AccuracySummary(
            totalEntries = list.size,
            evaluatedCount = evaluated.size,
            pendingCount = pending.size,
            correct1X2 = evaluated.count { it.status1X2 == EvaluationStatus.CORRECT },
            incorrect1X2 = evaluated.count { it.status1X2 == EvaluationStatus.INCORRECT },
            correctOver25 = list.count { it.statusOver25 == EvaluationStatus.CORRECT },
            correctBtts = list.count { it.statusBtts == EvaluationStatus.CORRECT },
            correctDc = list.count { it.statusDc == EvaluationStatus.CORRECT }
        )
    }

    val cacheMetaFlow: Flow<List<ApiCacheMetaEntity>> = dao.observeAllCacheMeta()

    suspend fun refreshProviderKeyStatuses() {
        _backendUrl.value = keyStore.getBackendUrl()
        val updated = ApiProvider.entries.associateWith { provider ->
            val key = keyStore.getApiKey(provider)
            val source = keyStore.getKeySource(provider)
            val current = _providerStatuses.value[provider] ?: ProviderStatusInfo(provider)
            val hasKey = !key.isNullOrBlank()
            current.copy(
                isConfigured = hasKey,
                maskedHint = keyStore.maskKeyForStatus(hasKey, source),
                source = source,
                state = if (!hasKey) ConnectionState.NOT_CONFIGURED else current.state
            )
        }
        _providerStatuses.value = updated
    }

    suspend fun saveBackendUrl(rawUrl: String): Pair<Boolean, String> {
        val (clean, err) = GoscoraBackendClient.validateHttpsBackendUrl(rawUrl)
        if (clean == null) {
            _backendState.value = ConnectionState.ERROR
            _backendMessage.value = err ?: "Invalid HTTPS backend URL."
            return false to _backendMessage.value
        }
        keyStore.saveBackendUrl(clean)
        _backendUrl.value = clean
        _backendState.value = ConnectionState.NOT_CONFIGURED
        _backendMessage.value = "Backend URL saved securely. Tap Test Backend to verify."
        HttpClientProvider.debugLog("Repository", "Saved HTTPS backend URL")
        return true to _backendMessage.value
    }

    suspend fun testBackendConnection(rawUrl: String = ""): ConnectionTestResult {
        val candidate = rawUrl.trim().ifBlank { keyStore.getBackendUrl().orEmpty() }
        val (clean, err) = GoscoraBackendClient.validateHttpsBackendUrl(candidate)
        if (clean == null) {
            val msg = err ?: "Please enter a valid HTTPS backend URL."
            _backendState.value = ConnectionState.ERROR
            _backendMessage.value = msg
            return ConnectionTestResult(ConnectionState.ERROR, msg)
        }
        _backendState.value = ConnectionState.TESTING
        _backendMessage.value = "Checking backend health..."
        val result = backendClient.testHealth(clean)
        if (result.state == ConnectionState.CONNECTED) {
            keyStore.saveBackendUrl(clean)
            _backendUrl.value = clean
        }
        _backendState.value = result.state
        _backendMessage.value = result.message
        return result
    }

    suspend fun clearBackendUrl() {
        keyStore.clearBackendUrl()
        _backendUrl.value = null
        _backendState.value = ConnectionState.NOT_CONFIGURED
        _backendMessage.value = "Default backend disabled. Direct admin keys or a custom HTTPS URL can be used."
    }

    suspend fun resetBackendToDefault() {
        keyStore.resetBackendToDefault()
        val url = keyStore.getBackendUrl()
        _backendUrl.value = url
        _backendState.value = ConnectionState.NOT_CONFIGURED
        _backendMessage.value = "Reset to default production backend ($url)."
    }

    /** Saves an API key encrypted in AndroidKeyStore WITHOUT falsely marking the provider as connected. */
    suspend fun saveProviderKeyOnly(provider: ApiProvider, rawKey: String): Boolean {
        val saved = keyStore.saveApiKey(provider, rawKey)
        if (!saved) return false
        val source = keyStore.getKeySource(provider)
        _providerStatuses.update { map ->
            val cur = map[provider] ?: ProviderStatusInfo(provider)
            map + (provider to cur.copy(
                isConfigured = true,
                maskedHint = keyStore.maskKeyForStatus(true, source),
                source = source,
                state = ConnectionState.NOT_CONFIGURED,
                message = "Key saved securely. Tap Test Connection to verify with the real provider."
            ))
        }
        return true
    }

    /** Tests the real provider endpoint (saving the key when non-blank and valid). */
    suspend fun testProviderConnection(provider: ApiProvider, rawKey: String = ""): ConnectionTestResult {
        val keyToTest = rawKey.trim().ifBlank { keyStore.getApiKey(provider).orEmpty() }
        if (keyToTest.isBlank()) {
            return ConnectionTestResult(ConnectionState.INVALID_KEY, "Please enter a valid API key.")
        }

        _providerStatuses.update { map ->
            val cur = map[provider] ?: ProviderStatusInfo(provider)
            map + (provider to cur.copy(state = ConnectionState.TESTING, message = "Testing connection..."))
        }

        val result = when (provider) {
            ApiProvider.SPORTSTATSAPI -> sportStatsClient.testConnection(keyToTest)
            ApiProvider.SPORTMONKS -> sportmonksClient.testConnection(keyToTest)
            ApiProvider.GROQ -> groqClient.testConnection(keyToTest)
        }

        recordUsage(
            provider = provider,
            succeeded = result.state == ConnectionState.CONNECTED,
            rateLimited = result.state == ConnectionState.RATE_LIMITED,
            fromCache = false,
            remainingQuota = null,
            quotaLabel = null
        )

        if (rawKey.isNotBlank() && result.state !in listOf(ConnectionState.INVALID_KEY, ConnectionState.AUTH_FAILED)) {
            keyStore.saveApiKey(provider, rawKey.trim())
            if (result.state == ConnectionState.CONNECTED) backoffAttempts[provider] = 0
        }

        // Persist discovered leagues on successful connection test
        if (result.state == ConnectionState.CONNECTED) {
            when (provider) {
                ApiProvider.SPORTSTATSAPI -> {
                    val lRes = sportStatsClient.fetchLeagues(keyToTest)
                    if (lRes.state == ConnectionState.CONNECTED && lRes.data.isNotEmpty()) {
                        persistCompetitions(lRes.data)
                    }
                }
                ApiProvider.SPORTMONKS -> {
                    val lRes = sportmonksClient.fetchLeagues(keyToTest)
                    if (lRes.state == ConnectionState.CONNECTED && lRes.data.isNotEmpty()) {
                        persistCompetitions(lRes.data)
                    }
                }
                ApiProvider.GROQ -> Unit
            }
        }

        val source = keyStore.getKeySource(provider)
        val hasSavedKey = !keyStore.getApiKey(provider).isNullOrBlank()
        _providerStatuses.update { map ->
            val cur = map[provider] ?: ProviderStatusInfo(provider)
            map + (provider to cur.copy(
                isConfigured = hasSavedKey,
                maskedHint = keyStore.maskKeyForStatus(hasSavedKey, source),
                source = source,
                state = result.state,
                message = listOfNotNull(result.message, result.rateLimitNote).joinToString(" • "),
                lastCheckedAtMs = System.currentTimeMillis(),
                verifiedModel = if (provider == ApiProvider.GROQ && result.state == ConnectionState.CONNECTED) GroqAiClient.MODEL else cur.verifiedModel
            ))
        }
        return result
    }

    suspend fun disconnectProvider(provider: ApiProvider) {
        keyStore.clearApiKey(provider)
        backoffAttempts.remove(provider)
        val remainingKey = keyStore.getApiKey(provider)
        val remainingSource = keyStore.getKeySource(provider)
        _providerStatuses.update { map ->
            map + (provider to ProviderStatusInfo(
                provider = provider,
                isConfigured = !remainingKey.isNullOrBlank(),
                maskedHint = keyStore.maskKeyForStatus(!remainingKey.isNullOrBlank(), remainingSource),
                source = remainingSource,
                state = ConnectionState.NOT_CONFIGURED,
                message = "Disconnected."
            ))
        }
    }

    suspend fun syncFixturesForDate(dateIso: String, force: Boolean = false): String? {
        val now = System.currentTimeMillis()
        val configuredBackend = keyStore.getBackendUrl()
        if (!configuredBackend.isNullOrBlank()) {
            _backendUrl.value = configuredBackend
            val cacheKey = "backend_date_$dateIso"
            val meta = dao.getCacheMeta(cacheKey)
            val ttl = cacheTtlForDate(dateIso)
            if (force || meta == null || now >= meta.expiresAtMs) {
                val res = backendClient.fetchFixturesByDate(configuredBackend, dateIso)
                _backendState.value = res.state
                _backendMessage.value = res.errorMessage ?: "Synced ${res.data.size} fixtures from backend."
                val effectiveTtl = if (res.state == ConnectionState.CONNECTED) ttl else 5_000L
                dao.upsertCacheMeta(
                    ApiCacheMetaEntity(
                        cacheKey = cacheKey,
                        provider = "Goscora Backend",
                        fetchedAtMs = now,
                        expiresAtMs = now + effectiveTtl,
                        itemCount = res.data.size,
                        lastError = res.errorMessage
                    )
                )
                if (res.state == ConnectionState.CONNECTED) {
                    if (res.data.isNotEmpty()) {
                        val merged = mergeAndPersistFixtures(res.data)
                        merged.forEach { ensurePredictionAndHistory(it) }
                    }
                    keyStore.setLastExternalSync(System.currentTimeMillis())
                    return null
                }
                return res.errorMessage
            }
            return null
        }

        val ssKey = keyStore.getApiKey(ApiProvider.SPORTSTATSAPI)
        val smKey = keyStore.getApiKey(ApiProvider.SPORTMONKS)

        if (ssKey.isNullOrBlank() && smKey.isNullOrBlank()) {
            HttpClientProvider.debugLog("Repository", "No backend URL or provider API keys configured on this device.")
            return "Match data connection is not configured on this device yet."
        }

        val ttl = cacheTtlForDate(dateIso)
        val notes = mutableListOf<String>()
        val discovered = mutableListOf<FixtureItem>()

        if (!ssKey.isNullOrBlank() && canQueryProvider(ApiProvider.SPORTSTATSAPI, now)) {
            val cacheKey = "ss_date_$dateIso"
            val meta = dao.getCacheMeta(cacheKey)
            if (force || meta == null || now >= meta.expiresAtMs) {
                val res = sportStatsClient.fetchMatches(ssKey, dateIso = dateIso)
                handleProviderOutcome(
                    ApiProvider.SPORTSTATSAPI, res.state, res.errorMessage,
                    res.retryAfterSeconds, res.remainingQuota, res.quotaLabel,
                    cacheKey, res.data.size, ttl
                )
                if (res.state == ConnectionState.CONNECTED) discovered.addAll(res.data)
                else if (!res.errorMessage.isNullOrBlank()) notes.add(res.errorMessage)
            } else {
                recordUsage(ApiProvider.SPORTSTATSAPI, succeeded = true, rateLimited = false, fromCache = true, remainingQuota = null, quotaLabel = null)
            }
        }

        if (!smKey.isNullOrBlank() && canQueryProvider(ApiProvider.SPORTMONKS, now)) {
            val cacheKey = "sm_date_$dateIso"
            val meta = dao.getCacheMeta(cacheKey)
            if (force || meta == null || now >= meta.expiresAtMs) {
                val res = sportmonksClient.fetchFixturesByDate(smKey, dateIso)
                handleProviderOutcome(
                    ApiProvider.SPORTMONKS, res.state, res.errorMessage,
                    res.retryAfterSeconds, res.remainingQuota, res.quotaLabel,
                    cacheKey, res.data.size, ttl
                )
                if (res.state == ConnectionState.CONNECTED) discovered.addAll(res.data)
                else if (!res.errorMessage.isNullOrBlank()) notes.add(res.errorMessage)
            } else {
                recordUsage(ApiProvider.SPORTMONKS, succeeded = true, rateLimited = false, fromCache = true, remainingQuota = null, quotaLabel = null)
            }
        }

        if (discovered.isNotEmpty()) {
            val merged = mergeAndPersistFixtures(discovered)
            merged.forEach { ensurePredictionAndHistory(it) }
            keyStore.setLastExternalSync(System.currentTimeMillis())
        }

        return notes.takeIf { it.isNotEmpty() && discovered.isEmpty() }?.joinToString(" | ")
    }

    /** Uses backend proxy when configured, otherwise Sportmonks /livescores/latest and SportStatsAPI live endpoints. */
    suspend fun syncLiveFixtures(force: Boolean = false, useLatestEndpoint: Boolean = true): String? {
        val now = System.currentTimeMillis()
        val configuredBackend = keyStore.getBackendUrl()
        if (!configuredBackend.isNullOrBlank()) {
            _backendUrl.value = configuredBackend
            val cacheKey = "backend_live"
            val meta = dao.getCacheMeta(cacheKey)
            if (force || meta == null || now >= meta.expiresAtMs) {
                val res = backendClient.fetchLiveMatches(configuredBackend, todayUtc())
                _backendState.value = res.state
                _backendMessage.value = res.errorMessage ?: "Synced ${res.data.size} live fixtures from backend."
                val effectiveTtl = if (res.state == ConnectionState.CONNECTED) TTL_LIVE_MS else 5_000L
                dao.upsertCacheMeta(
                    ApiCacheMetaEntity(
                        cacheKey = cacheKey,
                        provider = "Goscora Backend",
                        fetchedAtMs = now,
                        expiresAtMs = now + effectiveTtl,
                        itemCount = res.data.size,
                        lastError = res.errorMessage
                    )
                )
                if (res.state == ConnectionState.CONNECTED) {
                    if (res.data.isNotEmpty()) {
                        val merged = mergeAndPersistFixtures(res.data)
                        merged.forEach { ensurePredictionAndHistory(it) }
                    }
                    keyStore.setLastExternalSync(System.currentTimeMillis())
                    return null
                }
                return res.errorMessage
            }
            return null
        }

        val ssKey = keyStore.getApiKey(ApiProvider.SPORTSTATSAPI)
        val smKey = keyStore.getApiKey(ApiProvider.SPORTMONKS)
        if (ssKey.isNullOrBlank() && smKey.isNullOrBlank()) return null

        val discovered = mutableListOf<FixtureItem>()
        val notes = mutableListOf<String>()

        if (!ssKey.isNullOrBlank() && canQueryProvider(ApiProvider.SPORTSTATSAPI, now)) {
            val cacheKey = "ss_live"
            val meta = dao.getCacheMeta(cacheKey)
            if (force || meta == null || now >= meta.expiresAtMs) {
                val res = sportStatsClient.fetchLiveMatches(ssKey)
                handleProviderOutcome(
                    ApiProvider.SPORTSTATSAPI, res.state, res.errorMessage,
                    res.retryAfterSeconds, res.remainingQuota, res.quotaLabel,
                    cacheKey, res.data.size, TTL_LIVE_MS
                )
                if (res.state == ConnectionState.CONNECTED) discovered.addAll(res.data)
                else if (!res.errorMessage.isNullOrBlank()) notes.add(res.errorMessage)
            } else {
                recordUsage(ApiProvider.SPORTSTATSAPI, succeeded = true, rateLimited = false, fromCache = true, remainingQuota = null, quotaLabel = null)
            }
        }

        if (!smKey.isNullOrBlank() && canQueryProvider(ApiProvider.SPORTMONKS, now)) {
            val cacheKey = if (useLatestEndpoint) "sm_live_latest" else "sm_live_inplay"
            val meta = dao.getCacheMeta(cacheKey)
            if (force || meta == null || now >= meta.expiresAtMs) {
                val res = if (useLatestEndpoint) {
                    sportmonksClient.fetchLiveLatest(smKey).let { latest ->
                        if (latest.state == ConnectionState.CONNECTED && latest.data.isEmpty() && force) {
                            sportmonksClient.fetchLiveInplay(smKey)
                        } else latest
                    }
                } else {
                    sportmonksClient.fetchLiveInplay(smKey)
                }
                handleProviderOutcome(
                    ApiProvider.SPORTMONKS, res.state, res.errorMessage,
                    res.retryAfterSeconds, res.remainingQuota, res.quotaLabel,
                    cacheKey, res.data.size, TTL_LIVE_MS
                )
                if (res.state == ConnectionState.CONNECTED) discovered.addAll(res.data)
                else if (!res.errorMessage.isNullOrBlank()) notes.add(res.errorMessage)
            } else {
                recordUsage(ApiProvider.SPORTMONKS, succeeded = true, rateLimited = false, fromCache = true, remainingQuota = null, quotaLabel = null)
            }
        }

        if (discovered.isNotEmpty()) {
            val merged = mergeAndPersistFixtures(discovered)
            merged.forEach { ensurePredictionAndHistory(it) }
            keyStore.setLastExternalSync(System.currentTimeMillis())
        }
        return notes.takeIf { it.isNotEmpty() && discovered.isEmpty() }?.joinToString(" | ")
    }

    suspend fun syncLeagues(force: Boolean = false): String? {
        val now = System.currentTimeMillis()
        val configuredBackend = keyStore.getBackendUrl() ?: return null
        val cacheKey = "backend_leagues"
        val meta = dao.getCacheMeta(cacheKey)
        if (!force && meta != null && now < meta.expiresAtMs) return null
        val res = backendClient.fetchLeagues(configuredBackend)
        val effectiveTtl = if (res.state == ConnectionState.CONNECTED) 3_600_000L else 60_000L
        dao.upsertCacheMeta(
            ApiCacheMetaEntity(
                cacheKey = cacheKey,
                provider = "Goscora Backend",
                fetchedAtMs = now,
                expiresAtMs = now + effectiveTtl,
                itemCount = res.data.size,
                lastError = res.errorMessage
            )
        )
        if (res.state == ConnectionState.CONNECTED && res.data.isNotEmpty()) {
            persistCompetitions(res.data)
            return null
        }
        return res.errorMessage
    }

    suspend fun enrichFixtureStats(fixtureId: String) {
        val current = dao.getFixtureById(fixtureId)?.toDomain(true) ?: return
        val smKey = keyStore.getApiKey(ApiProvider.SPORTMONKS) ?: return
        if (!canQueryProvider(ApiProvider.SPORTMONKS, System.currentTimeMillis())) return

        var updated = current
        var changed = false

        val seasonId = current.sportmonksSeasonId
        val hId = current.sportmonksHomeTeamId
        val aId = current.sportmonksAwayTeamId

        if (!seasonId.isNullOrBlank() && (current.homeStandingPos == null || current.homeForm == null)) {
            val res = sportmonksClient.fetchStandingsForSeason(smKey, seasonId)
            recordUsage(ApiProvider.SPORTMONKS, res.state == ConnectionState.CONNECTED, res.state == ConnectionState.RATE_LIMITED, false, res.remainingQuota, res.quotaLabel)
            val hInfo = hId?.let { res.data[it] }
            val aInfo = aId?.let { res.data[it] }
            if (hInfo != null || aInfo != null) {
                updated = updated.copy(
                    homeStandingPos = hInfo?.first ?: updated.homeStandingPos,
                    homeForm = hInfo?.second ?: updated.homeForm,
                    awayStandingPos = aInfo?.first ?: updated.awayStandingPos,
                    awayForm = aInfo?.second ?: updated.awayForm
                )
                changed = true
            }
        }

        if (!hId.isNullOrBlank() && !aId.isNullOrBlank() && current.h2hSummary.isNullOrBlank()) {
            val res = sportmonksClient.fetchHeadToHeadSummary(smKey, hId, aId)
            recordUsage(ApiProvider.SPORTMONKS, res.state == ConnectionState.CONNECTED, res.state == ConnectionState.RATE_LIMITED, false, res.remainingQuota, res.quotaLabel)
            if (!res.data.isNullOrBlank()) {
                updated = updated.copy(h2hSummary = res.data)
                changed = true
            }
        }

        if (changed) {
            dao.upsertFixture(updated.toEntity())
            val recalculated = PoissonPredictionEngine.calculate(updated)
            val existingPred = dao.getPredictionById(fixtureId)?.toDomain()
            val mergedPred = if (existingPred != null) {
                recalculated.copy(
                    aiSummary = existingPred.aiSummary,
                    aiMatchWinnerReason = existingPred.aiMatchWinnerReason,
                    aiGoalsReason = existingPred.aiGoalsReason,
                    aiBttsReason = existingPred.aiBttsReason,
                    aiDoubleChanceReason = existingPred.aiDoubleChanceReason,
                    aiKeyFactors = existingPred.aiKeyFactors,
                    aiUpsetRisk = existingPred.aiUpsetRisk,
                    aiModel = existingPred.aiModel,
                    aiGeneratedAtMs = existingPred.aiGeneratedAtMs
                )
            } else recalculated
            dao.upsertPrediction(mergedPred.toEntity())
            recordOrEvaluateHistory(updated, mergedPred)
        }
    }

    /**
     * Background prediction queue: automatically enriches up to MAX_AUTO_AI_BATCH eligible
     * upcoming fixtures per pass so users don't have to open each match manually.
     */
    suspend fun processUpcomingPredictionQueue() {
        if (_isQueueRunning.value) return
        val hasBackend = !keyStore.getBackendUrl().isNullOrBlank()
        val groqKey = keyStore.getApiKey(ApiProvider.GROQ)
        if (!hasBackend && (groqKey.isNullOrBlank() || !canQueryProvider(ApiProvider.GROQ, System.currentTimeMillis()))) return

        _isQueueRunning.value = true
        try {
            val today = todayUtc()
            val candidates = dao.getAllFixturesSnapshot()
                .map { it.toDomain(true) }
                .filter { it.dateIso >= today && !it.status.isFinished && it.status != MatchStatus.CANCELLED }
                .sortedBy { it.kickoffEpochMs }

            var processed = 0
            for (fixture in candidates) {
                if (processed >= MAX_AUTO_AI_BATCH) break
                val existing = dao.getPredictionById(fixture.stableId)
                if (existing != null && !existing.aiSummary.isNullOrBlank()) continue
                if (existing != null && !existing.aiError.isNullOrBlank()) continue
                val res = generateAiExplanation(fixture.stableId)
                processed++
                if (res.isFailure) break // stop batch on error/rate-limit
                delay(1_200L) // gentle spacing for Groq rate limits
            }
        } finally {
            _isQueueRunning.value = false
        }
    }

    suspend fun generateAiExplanation(fixtureId: String): Result<MatchPrediction> {
        val fixture = dao.getFixtureById(fixtureId)?.toDomain(true)
            ?: return Result.failure(IllegalStateException("Fixture not found."))
        val prediction = dao.getPredictionById(fixtureId)?.toDomain()
            ?: PoissonPredictionEngine.calculate(fixture).also {
                dao.upsertPrediction(it.toEntity())
                recordOrEvaluateHistory(fixture, it)
            }

        val configuredBackend = keyStore.getBackendUrl()
        if (!configuredBackend.isNullOrBlank()) {
            return backendClient.analyzeMatch(configuredBackend, fixture, prediction).mapCatching { ai ->
                val enriched = prediction.copy(
                    aiSummary = ai.summary,
                    aiMatchWinnerReason = ai.matchWinnerReason.ifBlank { prediction.statsReasons },
                    aiGoalsReason = ai.goalsReason,
                    aiBttsReason = ai.bttsReason,
                    aiDoubleChanceReason = ai.doubleChanceReason,
                    aiKeyFactors = ai.keyFactors,
                    aiUpsetRisk = ai.upsetRisk,
                    aiModel = ai.model,
                    aiGeneratedAtMs = System.currentTimeMillis(),
                    aiError = null
                )
                dao.upsertPrediction(enriched.toEntity())
                enriched
            }.onFailure { err ->
                val msg = err.message ?: "Unable to generate AI explanation."
                HttpClientProvider.debugLog("Repository", "Backend AI prediction failed: $msg")
                dao.upsertPrediction(prediction.copy(aiError = msg).toEntity())
            }
        }

        val groqKey = keyStore.getApiKey(ApiProvider.GROQ)
        if (groqKey.isNullOrBlank()) {
            HttpClientProvider.debugLog("Repository", "AI analysis skipped: neither backend URL nor Groq key configured.")
            val withError = prediction.copy(aiError = "Fresh AI insights are temporarily unavailable. Statistical probabilities remain active.")
            dao.upsertPrediction(withError.toEntity())
            return Result.failure(IllegalStateException(withError.aiError))
        }

        val now = System.currentTimeMillis()
        if (!canQueryProvider(ApiProvider.GROQ, now)) {
            val msg = "Groq AI is temporarily rate-limited. Backing off automatically."
            val withError = prediction.copy(aiError = msg)
            dao.upsertPrediction(withError.toEntity())
            return Result.failure(IllegalStateException(msg))
        }

        return groqClient.analyzeMatch(groqKey, fixture, prediction).mapCatching { ai ->
            recordUsage(ApiProvider.GROQ, succeeded = true, rateLimited = false, fromCache = false, remainingQuota = null, quotaLabel = null)
            val enriched = prediction.copy(
                aiSummary = ai.summary,
                aiMatchWinnerReason = ai.matchWinnerReason,
                aiGoalsReason = ai.goalsReason,
                aiBttsReason = ai.bttsReason,
                aiDoubleChanceReason = ai.doubleChanceReason,
                aiKeyFactors = ai.keyFactors,
                aiUpsetRisk = ai.upsetRisk,
                aiModel = ai.model,
                aiGeneratedAtMs = System.currentTimeMillis(),
                aiError = null
            )
            dao.upsertPrediction(enriched.toEntity())
            backoffAttempts[ApiProvider.GROQ] = 0
            _providerStatuses.update { map ->
                val cur = map[ApiProvider.GROQ] ?: ProviderStatusInfo(ApiProvider.GROQ)
                map + (ApiProvider.GROQ to cur.copy(state = ConnectionState.CONNECTED, message = "Connected (${GroqAiClient.MODEL})", verifiedModel = GroqAiClient.MODEL))
            }
            enriched
        }.onFailure { err ->
            val msg = err.message ?: "Unable to generate AI explanation."
            val isRateLimited = msg.contains("limit", ignoreCase = true)
            recordUsage(ApiProvider.GROQ, succeeded = false, rateLimited = isRateLimited, fromCache = false, remainingQuota = null, quotaLabel = null)
            val withError = prediction.copy(aiError = msg)
            dao.upsertPrediction(withError.toEntity())
            if (isRateLimited) applyBackoff(ApiProvider.GROQ, null)
        }
    }

    suspend fun clearAllCache() {
        dao.clearCacheMeta()
        dao.clearFixtures()
        dao.clearPredictions()
        dao.clearCompetitions()
    }

    private suspend fun persistCompetitions(leagues: List<LeagueSummary>) {
        val now = System.currentTimeMillis()
        dao.upsertCompetitions(
            leagues.map {
                CompetitionEntity(
                    compositeId = "${it.provider}_${it.id}",
                    externalId = it.id,
                    name = it.name,
                    country = it.country,
                    provider = it.provider,
                    seasonId = it.seasonId,
                    updatedAtMs = now
                )
            }
        )
    }

    private suspend fun recordUsage(
        provider: ApiProvider,
        succeeded: Boolean,
        rateLimited: Boolean,
        fromCache: Boolean,
        remainingQuota: Int?,
        quotaLabel: String?
    ) {
        val prev = dao.getProviderUsage(provider.name) ?: ProviderUsageEntity(
            providerKey = provider.name,
            totalRequests = 0,
            failedRequests = 0,
            rateLimitHits = 0,
            cachedResponses = 0,
            lastSuccessAtMs = 0L,
            remainingQuota = null,
            quotaWindowLabel = null
        )
        val updated = if (fromCache) {
            prev.copy(cachedResponses = prev.cachedResponses + 1)
        } else {
            prev.copy(
                totalRequests = prev.totalRequests + 1,
                failedRequests = if (!succeeded) prev.failedRequests + 1 else prev.failedRequests,
                rateLimitHits = if (rateLimited) prev.rateLimitHits + 1 else prev.rateLimitHits,
                lastSuccessAtMs = if (succeeded) System.currentTimeMillis() else prev.lastSuccessAtMs,
                remainingQuota = remainingQuota ?: prev.remainingQuota,
                quotaWindowLabel = quotaLabel ?: prev.quotaWindowLabel
            )
        }
        dao.upsertProviderUsage(updated)
    }

    private fun canQueryProvider(provider: ApiProvider, now: Long): Boolean {
        val status = _providerStatuses.value[provider] ?: return true
        return now >= status.backoffUntilMs
    }

    private suspend fun handleProviderOutcome(
        provider: ApiProvider,
        state: ConnectionState,
        errorMsg: String?,
        retryAfterSec: Long?,
        remainingQuota: Int?,
        quotaLabel: String?,
        cacheKey: String,
        itemCount: Int,
        ttlMs: Long
    ) {
        val now = System.currentTimeMillis()
        recordUsage(
            provider = provider,
            succeeded = state == ConnectionState.CONNECTED,
            rateLimited = state == ConnectionState.RATE_LIMITED,
            fromCache = false,
            remainingQuota = remainingQuota,
            quotaLabel = quotaLabel
        )
        if (state == ConnectionState.RATE_LIMITED) applyBackoff(provider, retryAfterSec)
        else if (state == ConnectionState.CONNECTED) backoffAttempts[provider] = 0

        _providerStatuses.update { map ->
            val cur = map[provider] ?: ProviderStatusInfo(provider)
            map + (provider to cur.copy(
                state = state,
                message = errorMsg ?: "Synced $itemCount records.",
                lastCheckedAtMs = now
            ))
        }

        val effectiveTtl = if (state == ConnectionState.CONNECTED) ttlMs else 20_000L
        dao.upsertCacheMeta(
            ApiCacheMetaEntity(
                cacheKey = cacheKey,
                provider = provider.displayName,
                fetchedAtMs = now,
                expiresAtMs = now + effectiveTtl,
                itemCount = itemCount,
                lastError = errorMsg
            )
        )
    }

    private fun applyBackoff(provider: ApiProvider, retryAfterSec: Long?) {
        val attempt = (backoffAttempts[provider] ?: 0) + 1
        backoffAttempts[provider] = attempt
        val backoffMs = if (retryAfterSec != null && retryAfterSec > 0) {
            (retryAfterSec * 1000L).coerceAtMost(BACKOFF_MAX_MS)
        } else {
            (BACKOFF_BASE_MS * (1L shl (attempt - 1).coerceAtMost(4))).coerceAtMost(BACKOFF_MAX_MS)
        }
        val until = System.currentTimeMillis() + backoffMs
        _providerStatuses.update { map ->
            val cur = map[provider] ?: ProviderStatusInfo(provider)
            map + (provider to cur.copy(
                state = ConnectionState.RATE_LIMITED,
                backoffUntilMs = until,
                message = "Rate limit reached. Retrying automatically in ${backoffMs / 1000}s."
            ))
        }
    }

    private suspend fun mergeAndPersistFixtures(incoming: List<FixtureItem>): List<FixtureItem> {
        val existingList = dao.getAllFixturesSnapshot().map { it.toDomain(false) }.toMutableList()
        val touched = mutableMapOf<String, FixtureItem>()

        for (item in incoming) {
            val matchIndex = existingList.indexOfFirst { FixtureNormalizer.isSameMatch(it, item) }
            val merged = if (matchIndex < 0) {
                existingList.add(item)
                item
            } else {
                val combined = FixtureNormalizer.merge(existingList[matchIndex], item)
                existingList[matchIndex] = combined
                combined
            }
            touched[merged.stableId] = merged
        }

        val finalList = touched.values.toList()
        dao.upsertFixtures(finalList.map { it.toEntity() })
        return finalList
    }

    private suspend fun ensurePredictionAndHistory(fixture: FixtureItem) {
        val existing = dao.getPredictionById(fixture.stableId)?.toDomain()
        val pred = existing ?: PoissonPredictionEngine.calculate(fixture).also {
            dao.upsertPrediction(it.toEntity())
        }
        recordOrEvaluateHistory(fixture, pred)
    }

    private suspend fun recordOrEvaluateHistory(fixture: FixtureItem, prediction: MatchPrediction) {
        val finished = fixture.status.isFinished && fixture.homeScore != null && fixture.awayScore != null
        val existing = dao.getHistoryById(fixture.stableId)

        val pick1X2 = prediction.strongest1X2Label
        val pickOver25 = if (prediction.over25Prob >= prediction.under25Prob) "Over 2.5" else "Under 2.5"
        val pickBtts = prediction.strongestBttsLabel
        val pickDc = when {
            prediction.dc1XProb >= prediction.dcX2Prob && prediction.dc1XProb >= prediction.dc12Prob -> "1X"
            prediction.dcX2Prob >= prediction.dc1XProb && prediction.dcX2Prob >= prediction.dc12Prob -> "X2"
            else -> "12"
        }

        val (eval1X2, evalO25, evalBtts, evalDc) = if (finished) {
            val h = fixture.homeScore!!
            val a = fixture.awayScore!!
            val total = h + a
            val s1 = when {
                pick1X2.startsWith("Home") -> if (h > a) EvaluationStatus.CORRECT else EvaluationStatus.INCORRECT
                pick1X2.startsWith("Away") -> if (a > h) EvaluationStatus.CORRECT else EvaluationStatus.INCORRECT
                else -> if (h == a) EvaluationStatus.CORRECT else EvaluationStatus.INCORRECT
            }
            val s2 = if (pickOver25.startsWith("Over")) {
                if (total > 2) EvaluationStatus.CORRECT else EvaluationStatus.INCORRECT
            } else {
                if (total <= 2) EvaluationStatus.CORRECT else EvaluationStatus.INCORRECT
            }
            val s3 = if (pickBtts.endsWith("Yes")) {
                if (h > 0 && a > 0) EvaluationStatus.CORRECT else EvaluationStatus.INCORRECT
            } else {
                if (h == 0 || a == 0) EvaluationStatus.CORRECT else EvaluationStatus.INCORRECT
            }
            val s4 = when (pickDc) {
                "1X" -> if (h >= a) EvaluationStatus.CORRECT else EvaluationStatus.INCORRECT
                "X2" -> if (a >= h) EvaluationStatus.CORRECT else EvaluationStatus.INCORRECT
                else -> if (h != a) EvaluationStatus.CORRECT else EvaluationStatus.INCORRECT
            }
            arrayOf(s1, s2, s3, s4)
        } else if (fixture.status == MatchStatus.CANCELLED) {
            arrayOf(EvaluationStatus.VOID, EvaluationStatus.VOID, EvaluationStatus.VOID, EvaluationStatus.VOID)
        } else {
            arrayOf(EvaluationStatus.PENDING, EvaluationStatus.PENDING, EvaluationStatus.PENDING, EvaluationStatus.PENDING)
        }

        dao.upsertHistory(
            HistoryEntity(
                fixtureId = fixture.stableId,
                homeTeam = fixture.homeTeam,
                awayTeam = fixture.awayTeam,
                competition = fixture.competition,
                country = fixture.country,
                dateIso = fixture.dateIso,
                kickoffEpochMs = fixture.kickoffEpochMs,
                predictedAtMs = existing?.predictedAtMs ?: prediction.calculatedAtMs,
                homeWinProb = existing?.homeWinProb ?: prediction.homeWinProb,
                drawProb = existing?.drawProb ?: prediction.drawProb,
                awayWinProb = existing?.awayWinProb ?: prediction.awayWinProb,
                over25Prob = existing?.over25Prob ?: prediction.over25Prob,
                under25Prob = existing?.under25Prob ?: prediction.under25Prob,
                bttsYesProb = existing?.bttsYesProb ?: prediction.bttsYesProb,
                bttsNoProb = existing?.bttsNoProb ?: prediction.bttsNoProb,
                dc1XProb = existing?.dc1XProb ?: prediction.dc1XProb,
                dcX2Prob = existing?.dcX2Prob ?: prediction.dcX2Prob,
                dc12Prob = existing?.dc12Prob ?: prediction.dc12Prob,
                strongest1X2Pick = existing?.strongest1X2Pick ?: pick1X2,
                strongestOver25Pick = existing?.strongestOver25Pick ?: pickOver25,
                strongestBttsPick = existing?.strongestBttsPick ?: pickBtts,
                strongestDcPick = existing?.strongestDcPick ?: pickDc,
                dataSources = fixture.dataSources.joinToString(", "),
                actualHomeScore = fixture.homeScore,
                actualAwayScore = fixture.awayScore,
                matchStatus = fixture.status.name,
                status1X2 = eval1X2.name,
                statusOver25 = evalO25.name,
                statusBtts = evalBtts.name,
                statusDc = evalDc.name
            )
        )
    }

    private fun cacheTtlForDate(dateIso: String): Long {
        val today = todayUtc()
        return when {
            dateIso == today -> TTL_TODAY_MS
            dateIso < today -> TTL_HISTORICAL_MS
            else -> TTL_UPCOMING_MS
        }
    }

    fun todayUtc(): String = dateOffsetUtc(0)

    fun dateOffsetUtc(offsetDays: Int): String {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        cal.add(Calendar.DAY_OF_YEAR, offsetDays)
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return sdf.format(cal.time)
    }

    private fun FixtureEntity.toDomain(isFromCache: Boolean): FixtureItem = FixtureItem(
        stableId = stableId,
        sportStatsId = sportStatsId,
        sportmonksId = sportmonksId,
        sportmonksSeasonId = sportmonksSeasonId,
        sportmonksHomeTeamId = sportmonksHomeTeamId,
        sportmonksAwayTeamId = sportmonksAwayTeamId,
        homeTeam = homeTeam,
        awayTeam = awayTeam,
        homeLogoUrl = homeLogoUrl,
        awayLogoUrl = awayLogoUrl,
        homeScore = homeScore,
        awayScore = awayScore,
        halfTimeScore = halfTimeScore,
        competition = competition,
        competitionCode = competitionCode,
        country = country,
        dateIso = dateIso,
        kickoffEpochMs = kickoffEpochMs,
        status = runCatching { MatchStatus.valueOf(status) }.getOrDefault(MatchStatus.UNKNOWN),
        minuteLabel = minuteLabel,
        venue = venue,
        homeForm = homeForm,
        awayForm = awayForm,
        homeStandingPos = homeStandingPos,
        awayStandingPos = awayStandingPos,
        homeGoalsForAvg = homeGoalsForAvg,
        homeGoalsAgainstAvg = homeGoalsAgainstAvg,
        awayGoalsForAvg = awayGoalsForAvg,
        awayGoalsAgainstAvg = awayGoalsAgainstAvg,
        homeCleanSheetsRate = homeCleanSheetsRate,
        awayCleanSheetsRate = awayCleanSheetsRate,
        homeFailedToScoreRate = homeFailedToScoreRate,
        awayFailedToScoreRate = awayFailedToScoreRate,
        h2hSummary = h2hSummary,
        statisticsSummary = statisticsSummary,
        lineupsSummary = lineupsSummary,
        conflictNote = conflictNote,
        dataSources = dataSourcesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() },
        lastSyncedAtMs = lastSyncedAtMs,
        isFromCache = isFromCache
    )

    private fun FixtureItem.toEntity(): FixtureEntity = FixtureEntity(
        stableId = stableId,
        sportStatsId = sportStatsId,
        sportmonksId = sportmonksId,
        sportmonksSeasonId = sportmonksSeasonId,
        sportmonksHomeTeamId = sportmonksHomeTeamId,
        sportmonksAwayTeamId = sportmonksAwayTeamId,
        homeTeam = homeTeam,
        awayTeam = awayTeam,
        homeLogoUrl = homeLogoUrl,
        awayLogoUrl = awayLogoUrl,
        homeScore = homeScore,
        awayScore = awayScore,
        halfTimeScore = halfTimeScore,
        competition = competition,
        competitionCode = competitionCode,
        country = country,
        dateIso = dateIso,
        kickoffEpochMs = kickoffEpochMs,
        status = status.name,
        minuteLabel = minuteLabel,
        venue = venue,
        homeForm = homeForm,
        awayForm = awayForm,
        homeStandingPos = homeStandingPos,
        awayStandingPos = awayStandingPos,
        homeGoalsForAvg = homeGoalsForAvg,
        homeGoalsAgainstAvg = homeGoalsAgainstAvg,
        awayGoalsForAvg = awayGoalsForAvg,
        awayGoalsAgainstAvg = awayGoalsAgainstAvg,
        homeCleanSheetsRate = homeCleanSheetsRate,
        awayCleanSheetsRate = awayCleanSheetsRate,
        homeFailedToScoreRate = homeFailedToScoreRate,
        awayFailedToScoreRate = awayFailedToScoreRate,
        h2hSummary = h2hSummary,
        statisticsSummary = statisticsSummary,
        lineupsSummary = lineupsSummary,
        conflictNote = conflictNote,
        dataSourcesCsv = dataSources.joinToString(", "),
        lastSyncedAtMs = lastSyncedAtMs
    )

    private fun PredictionEntity.toDomain(): MatchPrediction = MatchPrediction(
        fixtureId = fixtureId,
        calculatedAtMs = calculatedAtMs,
        homeXg = homeXg,
        awayXg = awayXg,
        homeWinProb = homeWinProb,
        drawProb = drawProb,
        awayWinProb = awayWinProb,
        over05Prob = over05Prob,
        over15Prob = over15Prob,
        under15Prob = under15Prob,
        over25Prob = over25Prob,
        under25Prob = under25Prob,
        over35Prob = over35Prob,
        under35Prob = under35Prob,
        bttsYesProb = bttsYesProb,
        bttsNoProb = bttsNoProb,
        dc1XProb = dc1XProb,
        dcX2Prob = dcX2Prob,
        dc12Prob = dc12Prob,
        confidence = runCatching { ConfidenceLevel.valueOf(confidence) }.getOrDefault(ConfidenceLevel.LOW),
        dataCompletenessPct = dataCompletenessPct,
        modelLimitations = modelLimitations,
        statsReasons = statsReasons,
        aiSummary = aiSummary,
        aiMatchWinnerReason = aiMatchWinnerReason,
        aiGoalsReason = aiGoalsReason,
        aiBttsReason = aiBttsReason,
        aiDoubleChanceReason = aiDoubleChanceReason,
        aiKeyFactors = aiKeyFactorsDelimited?.split(KEY_FACTOR_SEP)?.filter { it.isNotBlank() }.orEmpty(),
        aiUpsetRisk = aiUpsetRisk,
        aiModel = aiModel,
        aiGeneratedAtMs = aiGeneratedAtMs,
        aiError = aiError
    )

    private fun MatchPrediction.toEntity(): PredictionEntity = PredictionEntity(
        fixtureId = fixtureId,
        calculatedAtMs = calculatedAtMs,
        homeXg = homeXg,
        awayXg = awayXg,
        homeWinProb = homeWinProb,
        drawProb = drawProb,
        awayWinProb = awayWinProb,
        over05Prob = over05Prob,
        over15Prob = over15Prob,
        under15Prob = under15Prob,
        over25Prob = over25Prob,
        under25Prob = under25Prob,
        over35Prob = over35Prob,
        under35Prob = under35Prob,
        bttsYesProb = bttsYesProb,
        bttsNoProb = bttsNoProb,
        dc1XProb = dc1XProb,
        dcX2Prob = dcX2Prob,
        dc12Prob = dc12Prob,
        confidence = confidence.name,
        dataCompletenessPct = dataCompletenessPct,
        modelLimitations = modelLimitations,
        statsReasons = statsReasons,
        aiSummary = aiSummary,
        aiMatchWinnerReason = aiMatchWinnerReason,
        aiGoalsReason = aiGoalsReason,
        aiBttsReason = aiBttsReason,
        aiDoubleChanceReason = aiDoubleChanceReason,
        aiKeyFactorsDelimited = aiKeyFactors.takeIf { it.isNotEmpty() }?.joinToString(KEY_FACTOR_SEP),
        aiUpsetRisk = aiUpsetRisk,
        aiModel = aiModel,
        aiGeneratedAtMs = aiGeneratedAtMs,
        aiError = aiError
    )

    private fun HistoryEntity.toDomain(): PredictionHistoryEntry = PredictionHistoryEntry(
        fixtureId = fixtureId,
        homeTeam = homeTeam,
        awayTeam = awayTeam,
        competition = competition,
        country = country,
        dateIso = dateIso,
        kickoffEpochMs = kickoffEpochMs,
        predictedAtMs = predictedAtMs,
        homeWinProb = homeWinProb,
        drawProb = drawProb,
        awayWinProb = awayWinProb,
        over25Prob = over25Prob,
        under25Prob = under25Prob,
        bttsYesProb = bttsYesProb,
        bttsNoProb = bttsNoProb,
        dc1XProb = dc1XProb,
        dcX2Prob = dcX2Prob,
        dc12Prob = dc12Prob,
        strongest1X2Pick = strongest1X2Pick,
        strongestOver25Pick = strongestOver25Pick,
        strongestBttsPick = strongestBttsPick,
        strongestDcPick = strongestDcPick,
        dataSources = dataSources,
        actualHomeScore = actualHomeScore,
        actualAwayScore = actualAwayScore,
        matchStatus = runCatching { MatchStatus.valueOf(matchStatus) }.getOrDefault(MatchStatus.UNKNOWN),
        status1X2 = runCatching { EvaluationStatus.valueOf(status1X2) }.getOrDefault(EvaluationStatus.PENDING),
        statusOver25 = runCatching { EvaluationStatus.valueOf(statusOver25) }.getOrDefault(EvaluationStatus.PENDING),
        statusBtts = runCatching { EvaluationStatus.valueOf(statusBtts) }.getOrDefault(EvaluationStatus.PENDING),
        statusDc = runCatching { EvaluationStatus.valueOf(statusDc) }.getOrDefault(EvaluationStatus.PENDING)
    )
}
