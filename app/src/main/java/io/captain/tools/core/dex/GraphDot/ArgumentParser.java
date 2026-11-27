/*
 * Captain Tools - Professional DEX Visualizer
 * Copyright 2026, Captain Tools Team
 */


package io.captain.tools.core.dex.GraphDot;

import java.util.*;
import io.captain.tools.util.ZLog;

/*
Author @developer-krushna
Special thanks to @Timscriptov for enhancing and fixing some parts of the codes
*/

public class ArgumentParser {
    private String[] args;
    private Map<String, String> argumentMap = new HashMap<>();
    private Map<String, String> argumentHelp = new HashMap<>();

    public ArgumentParser(String[] args) {
        this.args = args;
    }

    public void addArgument(String argName, String help) {
        argumentHelp.put(argName, help);
    }

    public void parseArgs() {
        String currentArg = null;
        int index = 0;
        while (index < args.length) {
            String arg = args[index];
            if (arg.startsWith("-")) {
                currentArg = arg;
                argumentMap.put(currentArg, "");
                index++;
            } else {
                if (currentArg != null) {
                    if (argumentMap.get(currentArg).isEmpty()) {
                        argumentMap.put(currentArg, arg);
                    } else {
                        argumentMap.put(currentArg, argumentMap.get(currentArg) + " " + arg);
                    }
                }
                index++;
            }
        }
    }

    public String getString(String argName) {
        return argumentMap.get(argName);
    }

    public Integer getInt(String argName) {
        String argValue = argumentMap.get(argName);
        if (argValue != null) {
            try {
                return Integer.parseInt(argValue);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    public boolean getBoolean(String argName) {
        String argValue = argumentMap.get(argName);
        return argValue != null && Boolean.parseBoolean(argValue);
    }

    public List<String> getList(String argName) {
        String argValue = argumentMap.get(argName);
        if (argValue != null) {
            return Arrays.asList(argValue.split(" "));
        }
        return null;
    }

    public void printHelp() {
        ZLog.i("Usage:");
        for (Map.Entry<String, String> entry : argumentHelp.entrySet()) {
            ZLog.i("\t" + entry.getKey() + ": " + entry.getValue());
        }
    }
}