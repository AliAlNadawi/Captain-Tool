package io.captain.tools.model

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class AnalysisResult(
    @JvmField val category: Category,
    @JvmField val score: Int,
    @JvmField val dexPath: String,
    @JvmField val classDescriptor: String,
    @JvmField val methodName: String?,
    @JvmField val snippet: String,
    @JvmField val lineNumber: Int,
    @JvmField val aiInstruction: String? = null
) : Parcelable {

    enum class Category {
        BILLING,    // Official Google Billing / IAP
        PREMIUM,    // Boolean checks, IsPremium, etc.
        PROTECTION, // Root detect, SSL Pinning, Integrity
        LIMITS,     // Daily limits, quotas
        NETWORK,    // API endpoints, secret keys
        MISC
    }
}

@Parcelize
data class AnalysisSummary(
    @JvmField val totalFound: Int,
    @JvmField val riskScore: Int,
    @JvmField val counts: Map<AnalysisResult.Category, Int>
) : Parcelable
