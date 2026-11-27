/*
 * Captain Tools - Professional DEX Visualizer
 * Copyright 2026, Captain Tools Team
 */

package io.captain.tools.core.dex.GraphDot;
import java.util.ArrayList;
import java.util.List;
/*
Author @developer-krushna
Special thanks to @Timscriptov for enhancing and fixing some parts of the codes

*/
public class Instruction {
    public String ins;
    public int lineNum;
    public String type;
    public List<Instruction> children = new ArrayList<>();
    public List<Instruction> parents = new ArrayList<>();

    public Instruction(String ins, int lineNum) {
        this.ins = ins;
        this.lineNum = lineNum;
        this.type = InstructionType.getInsType(ins.trim());
    }
	
	public String getIns() {
        return ins;
    }
	
	public String getType() {
        return type;
    }

    public int getLineNum() {
        return lineNum;
    }

    public void addChild(Instruction child) {
        children.add(child);
    }

    public void addParent(Instruction parent) {
        parents.add(parent);
    }

    public List<Instruction> getChildrenAbove() {
        List<Instruction> result = new ArrayList<>();
        for (Instruction child : children) {
            if (child.lineNum < lineNum) {
                result.add(child);
            }
        }
        return result;
    }

    public List<Instruction> getParentAbove() {
        List<Instruction> result = new ArrayList<>();
        for (Instruction parent : parents) {
            if (parent.lineNum < lineNum) {
                result.add(parent);
            }
        }
        return result;
    }

    @Override
    public String toString() {
        return "lineNum: " + lineNum + " ins: " + ins;
    }
}