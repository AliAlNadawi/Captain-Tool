package io.captain.tools.model;

public class ProgressInfo {
    public final long current;
    public final long total;
    public final String taskName;

    public ProgressInfo(long current, long total, String taskName) {
        this.current = current;
        this.total = total;
        this.taskName = taskName;
    }
}
