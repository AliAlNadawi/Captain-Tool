package io.captain.tools.core.video

import android.content.Context
import io.captain.tools.data.local.db.AppDatabase
import io.captain.tools.data.local.db.VideoInteractionEntity
import kotlinx.coroutines.*
import java.io.File
import kotlin.math.max

class ReelsRecommendationManager(private val context: Context) {

    private val db = AppDatabase.getInstance(context)
    private val dao = db.videoInteractionDao()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    // Session-based state
    private var sessionSkipCount = 0
    private var lastSkippedFolder: String? = null
    private val sessionFolderPenalties = mutableMapOf<String, Int>()
    
    // Cleanup persistence
    private val dismissedVideos = mutableMapOf<String, Long>()
    private val CLEANUP_COOLDOWN_MS = 30L * 24 * 60 * 60 * 1000 // 30 Days

    /**
     * Java-friendly version of getRankedVideos.
     */
    fun getRankedVideosSync(allVideoPaths: List<String>): List<String> = runBlocking {
        getRankedVideos(allVideoPaths)
    }

    suspend fun getRankedVideos(allVideoPaths: List<String>): List<String> = withContext(Dispatchers.IO) {
        val interactions = dao.getAllInteractions().associateBy { it.videoPath }
        val folderAffinity = calculateFolderAffinity(interactions.values)

        val scoredVideos = allVideoPaths.map { path ->
            val interaction = interactions[path] ?: VideoInteractionEntity(path)
            val folder = File(path).parent ?: ""
            
            var score = calculateBaseScore(interaction)
            score = applyTimeDecay(score, interaction.lastInteractionTime)
            
            val affinity = folderAffinity[folder] ?: 0
            score += (affinity * 5)

            val penalty = sessionFolderPenalties[folder] ?: 0
            score -= penalty

            path to score
        }

        val sorted = scoredVideos.sortedByDescending { it.second }.map { it.first }
        if (sorted.isEmpty()) return@withContext emptyList()

        // 80/20 Rule
        val explorationCount = (sorted.size * 0.2).toInt().coerceAtLeast(1)
        val exploitationCount = sorted.size - explorationCount

        val topVideos = sorted.take(exploitationCount).toMutableList()
        val explorationPool = sorted.drop(exploitationCount).shuffled()

        val finalFeed = mutableListOf<String>()
        val step = if (explorationCount > 0) exploitationCount / explorationCount else 5
        
        var expIdx = 0
        for (i in topVideos.indices) {
            finalFeed.add(topVideos[i])
            if (i > 0 && i % step == 0 && expIdx < explorationPool.size) {
                finalFeed.add(explorationPool[expIdx++])
            }
        }
        while (expIdx < explorationPool.size) finalFeed.add(explorationPool[expIdx++])

        finalFeed
    }

    private fun calculateBaseScore(interaction: VideoInteractionEntity): Int {
        return (interaction.watchCount * 15) +
               (interaction.loopCount * 25) +
               (interaction.likeCount * 20) -
               (interaction.skipCount * 30)
    }

    private fun applyTimeDecay(score: Int, lastInteractionTime: Long): Int {
        val diffMs = System.currentTimeMillis() - lastInteractionTime
        val days = diffMs / (24 * 60 * 60 * 1000)
        val decayFactor = 1.0 / (1.0 + (days * 0.13)) 
        return (score * decayFactor).toInt()
    }

    private fun calculateFolderAffinity(interactions: Collection<VideoInteractionEntity>): Map<String, Int> {
        val folderScores = mutableMapOf<String, Int>()
        interactions.forEach { interaction ->
            val folder = File(interaction.videoPath).parent ?: ""
            val score = calculateBaseScore(interaction)
            folderScores[folder] = (folderScores[folder] ?: 0) + score
        }
        return folderScores
    }

    fun recordInteraction(path: String, type: InteractionType) {
        scope.launch(Dispatchers.IO) {
            val folder = File(path).parent ?: ""
            when (type) {
                InteractionType.WATCH_50 -> { dao.incrementWatch(path); resetSessionMomentum() }
                InteractionType.WATCH_100 -> { dao.incrementWatch(path); dao.incrementWatch(path); resetSessionMomentum() }
                InteractionType.LOOP -> { dao.incrementLoop(path); resetSessionMomentum() }
                InteractionType.LIKE -> { dao.incrementLike(path); resetSessionMomentum() }
                InteractionType.SKIP -> { dao.incrementSkip(path); handleSkipMomentum(folder) }
            }
        }
    }

    /**
     * Java-friendly version of shouldShowCleanupBar.
     */
    fun shouldShowCleanupBarSync(path: String): Boolean = runBlocking {
        shouldShowCleanupBar(path)
    }

    suspend fun shouldShowCleanupBar(path: String): Boolean = withContext(Dispatchers.IO) {
        val interaction = dao.getInteraction(path) ?: return@withContext false
        
        // 1. Immunity Rule: Never show for liked or frequently looped videos
        if (interaction.likeCount > 0 || interaction.loopCount > 2) return@withContext false

        // 2. Ratio Logic: Skips must significantly outweigh watches
        // effectiveWatches = watchCount + loopCount
        val effectiveWatches = interaction.watchCount + interaction.loopCount
        
        // Only show if skipped at least 10 times AND skips are 5x more than watches
        if (interaction.skipCount >= 10 && interaction.skipCount > (effectiveWatches * 5)) {
            val dismissedTime = dismissedVideos[path] ?: 0
            if (System.currentTimeMillis() > dismissedTime + CLEANUP_COOLDOWN_MS) return@withContext true
        }
        false
    }

    fun dismissCleanup(path: String) {
        dismissedVideos[path] = System.currentTimeMillis()
    }

    private fun handleSkipMomentum(folder: String) {
        if (lastSkippedFolder == folder) sessionSkipCount++
        else { sessionSkipCount = 1; lastSkippedFolder = folder }

        if (sessionSkipCount >= 3) {
            sessionFolderPenalties[folder] = (sessionFolderPenalties[folder] ?: 0) + 100
            sessionSkipCount = 0
        }
    }

    private fun resetSessionMomentum() {
        sessionSkipCount = 0
        lastSkippedFolder = null
    }

    enum class InteractionType {
        WATCH_50, WATCH_100, LOOP, LIKE, SKIP
    }
}
