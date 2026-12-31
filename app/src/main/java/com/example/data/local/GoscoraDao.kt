package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface GoscoraDao {

    @Query("SELECT * FROM fixtures ORDER BY kickoffEpochMs ASC")
    fun observeAllFixtures(): Flow<List<FixtureEntity>>

    @Query("SELECT * FROM fixtures WHERE stableId = :id LIMIT 1")
    fun observeFixture(id: String): Flow<FixtureEntity?>

    @Query("SELECT * FROM fixtures WHERE stableId = :id LIMIT 1")
    suspend fun getFixtureById(id: String): FixtureEntity?

    @Query("SELECT * FROM fixtures")
    suspend fun getAllFixturesSnapshot(): List<FixtureEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFixtures(items: List<FixtureEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFixture(item: FixtureEntity)

    @Query("DELETE FROM fixtures")
    suspend fun clearFixtures()

    @Query("SELECT * FROM predictions")
    fun observeAllPredictions(): Flow<List<PredictionEntity>>

    @Query("SELECT * FROM predictions WHERE fixtureId = :fixtureId LIMIT 1")
    fun observePrediction(fixtureId: String): Flow<PredictionEntity?>

    @Query("SELECT * FROM predictions WHERE fixtureId = :fixtureId LIMIT 1")
    suspend fun getPredictionById(fixtureId: String): PredictionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPrediction(prediction: PredictionEntity)

    @Query("DELETE FROM predictions")
    suspend fun clearPredictions()

    @Query("SELECT * FROM prediction_history ORDER BY kickoffEpochMs DESC")
    fun observeHistory(): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM prediction_history WHERE fixtureId = :fixtureId LIMIT 1")
    suspend fun getHistoryById(fixtureId: String): HistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHistory(entry: HistoryEntity)

    @Query("SELECT * FROM api_cache_meta WHERE cacheKey = :cacheKey LIMIT 1")
    suspend fun getCacheMeta(cacheKey: String): ApiCacheMetaEntity?

    @Query("SELECT * FROM api_cache_meta ORDER BY fetchedAtMs DESC")
    fun observeAllCacheMeta(): Flow<List<ApiCacheMetaEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCacheMeta(meta: ApiCacheMetaEntity)

    @Query("DELETE FROM api_cache_meta")
    suspend fun clearCacheMeta()

    @Query("SELECT * FROM provider_usage")
    fun observeProviderUsage(): Flow<List<ProviderUsageEntity>>

    @Query("SELECT * FROM provider_usage WHERE providerKey = :providerKey LIMIT 1")
    suspend fun getProviderUsage(providerKey: String): ProviderUsageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProviderUsage(usage: ProviderUsageEntity)

    @Query("SELECT * FROM competitions ORDER BY country ASC, name ASC")
    fun observeCompetitions(): Flow<List<CompetitionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCompetitions(items: List<CompetitionEntity>)

    @Query("DELETE FROM competitions")
    suspend fun clearCompetitions()
}
