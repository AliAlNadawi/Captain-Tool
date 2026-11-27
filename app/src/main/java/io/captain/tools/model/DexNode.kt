package io.captain.tools.model

import io.captain.tools.core.dex.DexParser

/**
 * يمثل عقدة في شجرة كلاسات الـ DEX (مجلد أو كلاس أو سطر بحث).
 */
class DexNode(
    @JvmField val name: String,
    @JvmField val path: String,
    @JvmField val isDirectory: Boolean
) {
    @JvmField var dexPath: String? = null
    @JvmField var isExpanded: Boolean = false
    @JvmField var level: Int = 0
    @JvmField var classInfo: DexParser.ClassInfo? = null
    @JvmField var lineNumber: Int = -1
    @JvmField var searchQuery: String? = null
    @JvmField val children: MutableMap<String, DexNode> = java.util.concurrent.ConcurrentHashMap()
}
