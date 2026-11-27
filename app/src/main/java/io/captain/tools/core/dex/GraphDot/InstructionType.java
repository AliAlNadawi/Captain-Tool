/*
 * Captain Tools - Professional DEX Visualizer
 * Copyright 2026, Captain Tools Team
 */
 
package io.captain.tools.core.dex.GraphDot;

/*
Captain Tools Core Engine
*/
public class InstructionType {
    public static final String GOTO = "goto";
    public static final String GOTO_LABEL = ":goto";
    public static final String CON_JUMP = "if-";
    public static final String CON_LABEL = ":cond";
    public static final String RETURN = "return";
    public static final String UNKNOWN = "null";
  // try_catch instruction type not implemented yet ..
    public static String getInsType(String ins) {
        if (ins.startsWith(GOTO)) {
            return GOTO;
        }
        if (ins.startsWith(GOTO_LABEL)) {
            return GOTO_LABEL;
        }
        if (ins.startsWith(CON_JUMP)) {
            return CON_JUMP;
        }
        if (ins.startsWith(CON_LABEL)) {
            return CON_LABEL;
        }
        return ins.startsWith(RETURN) ? RETURN : UNKNOWN;
    }
}