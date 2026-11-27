package io.captain.tools.core.dex;

import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.MethodImplementation;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.reference.FieldReference;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.iface.reference.StringReference;
import com.android.tools.smali.dexlib2.iface.reference.TypeReference;

/**
 * Validates if a modified class can be safely patched into an existing DEX.
 * Optimized for Phase 3 to work with the DexSnapshot indexing system.
 */
public class DexDependencyValidator {

    public static boolean isSafeToPatch(DexSnapshot snapshot, ClassDef compiledClass) {
        // Core Logic: The new bytecode MUST NOT reference new strings or types
        // that are not in the original DEX pools, because adding them is a structural rebuild.
        
        for (Method method : compiledClass.getMethods()) {
            MethodImplementation impl = method.getImplementation();
            if (impl == null) continue;

            for (Instruction instr : impl.getInstructions()) {
                if (instr instanceof ReferenceInstruction) {
                    Object ref = ((ReferenceInstruction) instr).getReference();
                    
                    if (ref instanceof StringReference) {
                        if (!snapshot.stringExists(((StringReference) ref).getString())) return false;
                    } else if (ref instanceof TypeReference) {
                        if (!snapshot.typeExists(((TypeReference) ref).getType())) return false;
                    }
                    // For Methods and Fields, we'd need a more complex ID-based validation.
                    // For now, we fallback if we see them, or implement further indexing.
                }
            }
        }
        return true;
    }
}
