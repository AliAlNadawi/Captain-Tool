/*
 * Captain Tools - Professional DEX Visualizer
 * Copyright 2026, Captain Tools Team
 */

package io.captain.tools.core.dex.GraphDot;

import java.util.*;


/*
Author @developer-krushna
Special thanks to @Timscriptov for enhancing and fixing some parts of the codes

*/
public class Method {
    public String methodName;
    public List<Instruction> instructions = new ArrayList<>();
    public Map<String, Instruction> labelDict = new HashMap<>();
    public Map<String, List<Instruction>> jumpToLabelDict = new HashMap<>();

    public Method(String methodName) {
        this.methodName = methodName;
    }
	
	public String getMethodName() {
        return methodName;
    }

    public List<Instruction> getInstructions() {
        return instructions;
    }

    public void addIns(String ins, int lineNum) {
        Instruction instruction = new Instruction(ins, lineNum);
        switch (instruction.type) {
            case InstructionType.GOTO_LABEL:
            case InstructionType.CON_LABEL:
                if (labelDict.containsKey(ins)) {
                    throw new RuntimeException("There are the same label: " + ins + " in method: " + methodName);
                }
                if (jumpToLabelDict.containsKey(ins)) {
                    for (Instruction eachNode : jumpToLabelDict.get(ins)) {
                        eachNode.addChild(instruction);
                        instruction.addParent(eachNode);
                    }
                    jumpToLabelDict.remove(ins);
                }
                labelDict.put(ins, instruction);
                instructions.add(instruction);
                break;

            case InstructionType.GOTO:
            case InstructionType.CON_JUMP:
                String label = ins.substring(ins.indexOf(":"));
                if (labelDict.containsKey(label)) {
                    instruction.addChild(labelDict.get(label));
                    labelDict.get(label).addParent(instruction);
                } else {
                    if (jumpToLabelDict.containsKey(label)) {
                        jumpToLabelDict.get(label).add(instruction);
                    } else {
                        jumpToLabelDict.put(label, new ArrayList<>(Arrays.asList(instruction)));
                    }
                }
                instructions.add(instruction);
                break;

            case InstructionType.RETURN:
                instructions.add(instruction);
                break;
        }
    }
}