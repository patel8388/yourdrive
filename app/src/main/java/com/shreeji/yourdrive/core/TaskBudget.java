package com.shreeji.yourdrive.core;

/** Monotonic, bounded per-session call and action budget. */
public final class TaskBudget {
    private final int maxCalls;
    private final int maxActions;
    private int calls, actions;
    private boolean stopped;
    public TaskBudget(int maxCalls, int maxActions) {
        if (maxCalls < 1 || maxCalls > 10 || maxActions < 0 || maxActions > 10) throw new IllegalArgumentException();
        this.maxCalls = maxCalls; this.maxActions = maxActions;
    }
    public synchronized boolean reserveCall() { if (stopped || calls >= maxCalls) return false; calls++; return true; }
    public synchronized boolean reserveAction() { if (stopped || actions >= maxActions) return false; actions++; return true; }
    public synchronized void stop() { stopped = true; }
    public synchronized boolean isStopped() { return stopped; }
    public synchronized int calls() { return calls; }
    public synchronized int actions() { return actions; }
}
