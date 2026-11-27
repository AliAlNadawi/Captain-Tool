package io.captain.tools.ui.dex;

import java.util.ArrayList;
import java.util.List;

public class TreeNode {
    private String name;
    private String fullName;
    private int depth = -1;
    private boolean isDirectory;
    private boolean isExpanded;
    private boolean isChecked;
    private int lineNumber = -1;
    private boolean isSnippet = false;
    private TreeNode parent;
    private List<TreeNode> children = new ArrayList<>();
    private CharSequence cachedSpannedName;

    public TreeNode(String name, String fullName, int depth, boolean isDirectory) {
        this.name = name;
        this.fullName = fullName;
        this.depth = depth;
        this.isDirectory = isDirectory;
        this.isExpanded = false;
    }

    public TreeNode(String name, String fullName, boolean isDirectory) {
        this.name = name;
        this.fullName = fullName;
        this.isDirectory = isDirectory;
        this.isExpanded = false;
        this.depth = -1;
    }

    public int getLineNumber() {
        return lineNumber;
    }

    public void setLineNumber(int lineNumber) {
        this.lineNumber = lineNumber;
    }

    public boolean isSnippet() {
        return isSnippet;
    }

    public void setSnippet(boolean snippet) {
        isSnippet = snippet;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public int getDepth() {
        return depth;
    }

    public void setDepth(int depth) {
        this.depth = depth;
    }

    public boolean isDirectory() {
        return isDirectory;
    }

    public void setDirectory(boolean directory) {
        isDirectory = directory;
    }

    public boolean isExpanded() {
        return isExpanded;
    }

    public void setExpanded(boolean expanded) {
        isExpanded = expanded;
    }

    public boolean isChecked() {
        return isChecked;
    }

    public void setChecked(boolean checked) {
        isChecked = checked;
    }

    public TreeNode getParent() {
        return parent;
    }

    public void setParent(TreeNode parent) {
        this.parent = parent;
    }

    public List<TreeNode> getChildren() {
        return children;
    }

    public void setChildren(List<TreeNode> children) {
        this.children = children;
        for (TreeNode child : children) {
            child.setParent(this);
        }
    }

    public void addChild(TreeNode child) {
        child.setParent(this);
        children.add(child);
    }

    public CharSequence getCachedSpannedName() {
        return cachedSpannedName;
    }

    public void setCachedSpannedName(CharSequence cachedSpannedName) {
        this.cachedSpannedName = cachedSpannedName;
    }
}
