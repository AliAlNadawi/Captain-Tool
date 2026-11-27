package io.captain.tools.core.dex.dde

import android.content.Context
import io.captain.tools.core.dex.bridge.DefaultJadxBridge
import io.captain.tools.core.dex.bridge.DefaultSmaliEngineBridge
import io.captain.tools.core.dex.bridge.IJadxBridge
import io.captain.tools.core.dex.bridge.ISmaliEngineBridge
import io.captain.tools.core.system.session.ApplicationLifecycleContext
import io.captain.tools.util.ZLog

/**
 * EngineFactory: Factory singleton for obtaining ISmaliEngineBridge and IJadxBridge instances.
 * On-demand lazy loader that attempts dynamic sub-DEX classloading first, then safely falls back
 * to compiled default bridges if dynamic sub-DEX modules are absent.
 */
object EngineFactory {

    @Volatile
    private var smaliBridgeInstance: ISmaliEngineBridge? = null

    @Volatile
    private var jadxBridgeInstance: IJadxBridge? = null

    /**
     * Gets the active ISmaliEngineBridge instance.
     */
    @JvmStatic
    fun getSmaliEngine(context: Context? = null): ISmaliEngineBridge {
        // Security Shield Enforcement
        if (!ApplicationLifecycleContext.isAppValid()) {
            ZLog.w("🛡️ [EngineFactory] App integrity state UNTRUSTED. Returning restricted DefaultSmaliBridge.")
            return DefaultSmaliEngineBridge()
        }

        smaliBridgeInstance?.let { return it }

        synchronized(this) {
            smaliBridgeInstance?.let { return it }

            var bridge: ISmaliEngineBridge? = null

            if (context != null) {
                try {
                    val moduleFile = ModuleResolver.resolveModule(context, ModuleResolver.MODULE_SMALI)
                    if (moduleFile != null) {
                        val classLoader = DexLoader.loadDexModule(context, moduleFile, context.classLoader)
                        if (classLoader != null) {
                            val clazz = classLoader.loadClass("io.captain.tools.core.dex.bridge.DynamicSmaliEngineBridge")
                            bridge = clazz.getDeclaredConstructor().newInstance() as? ISmaliEngineBridge
                            ZLog.i("✅ [EngineFactory] Loaded Dynamic Smali Engine Bridge successfully.")
                        }
                    }
                } catch (e: Exception) {
                    ZLog.w("⚠️ [EngineFactory] Dynamic Smali module loading failed, falling back to compiled default: ${e.message}")
                }
            }

            val finalInstance = bridge ?: DefaultSmaliEngineBridge()
            smaliBridgeInstance = finalInstance
            return finalInstance
        }
    }

    /**
     * Gets the active IJadxBridge instance.
     */
    @JvmStatic
    fun getJadxEngine(context: Context? = null): IJadxBridge {
        if (!ApplicationLifecycleContext.isAppValid()) {
            ZLog.w("🛡️ [EngineFactory] App integrity state UNTRUSTED. Returning DefaultJadxBridge.")
            return DefaultJadxBridge()
        }

        jadxBridgeInstance?.let { return it }

        synchronized(this) {
            jadxBridgeInstance?.let { return it }

            var bridge: IJadxBridge? = null

            if (context != null) {
                try {
                    val moduleFile = ModuleResolver.resolveModule(context, ModuleResolver.MODULE_JADX)
                    if (moduleFile != null) {
                        val classLoader = DexLoader.loadDexModule(context, moduleFile, context.classLoader)
                        if (classLoader != null) {
                            val clazz = classLoader.loadClass("io.captain.tools.core.dex.bridge.DynamicJadxBridge")
                            bridge = clazz.getDeclaredConstructor().newInstance() as? IJadxBridge
                            ZLog.i("✅ [EngineFactory] Loaded Dynamic JADX Engine Bridge successfully.")
                        }
                    }
                } catch (e: Exception) {
                    ZLog.w("⚠️ [EngineFactory] Dynamic JADX module loading failed, falling back to compiled default: ${e.message}")
                }
            }

            val finalInstance = bridge ?: DefaultJadxBridge()
            jadxBridgeInstance = finalInstance
            return finalInstance
        }
    }
}
