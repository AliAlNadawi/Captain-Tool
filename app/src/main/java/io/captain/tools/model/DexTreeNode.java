package io.captain.tools.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Hierarchical model for DEX search results.
 */
public class DexTreeNode {
    public String name;
    public String fullName;
    public int depth = 0;
    public boolean isDirectory;
    public boolean isExpanded = true;
    public int lineNumber = -1;
    public boolean isSnippet = false;
    public DexTreeNode parent;
    public List<DexTreeNode> children = new ArrayList<>();
    public DexSearchResult searchResult;

    public DexTreeNode(String name, String fullName, boolean isDirectory) {
        this.name = name;
        this.fullName = fullName;
        this.isDirectory = isDirectory;
    }

    public void addChild(DexTreeNode child) {
        child.parent = this;
        children.add(child);
    }
}
