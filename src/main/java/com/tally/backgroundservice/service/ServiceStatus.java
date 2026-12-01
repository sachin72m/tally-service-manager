package com.tally.backgroundservice.service;

import java.time.LocalDateTime;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Live state of the service. The scheduler and batch runner WRITE to it,
 * the tray icon and the Status tab READ from it.
 *
 * Whenever something changes, all registered listeners are called. Listeners run on
 * the thread that made the change, so UI classes must switch to the Swing thread
 * themselves (SwingUtilities.invokeLater).
 */
public class ServiceStatus {

    /** What the tray icon colour is based on. */
    public enum State {
        /** Waiting for the next check (green). */
        IDLE,
        /** Tally is running for at least one company (yellow). */
        PROCESSING,
        /** Checking is paused by the user (grey). */
        PAUSED,
        /** The last check or setup has a problem (red). */
        ERROR
    }

    private volatile boolean paused;
    private volatile LocalDateTime lastCheck;
    private volatile LocalDateTime nextCheck;
    private volatile int lastReadyCount;
    private volatile String lastMessage = "Starting...";
    private volatile String lastError;
    private volatile String currentBatch = "-";

    /** Company codes whose Tally is running right now. */
    private final Set<String> processing = ConcurrentHashMap.newKeySet();

    private final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();

    // ------------------------------------------------------------------
    // Listeners
    // ------------------------------------------------------------------

    public void addListener(Runnable listener) {
        listeners.add(listener);
    }

    private void changed() {
        for (Runnable r : listeners) {
            try {
                r.run();
            } catch (Exception ignored) {
                // one broken listener must never stop the service
            }
        }
    }

    // ------------------------------------------------------------------
    // Reading
    // ------------------------------------------------------------------

    /** Works out the state from the individual values. */
    public State getState() {
        if (paused) {
            return State.PAUSED;
        }
        if (!processing.isEmpty()) {
            return State.PROCESSING;
        }
        if (lastError != null) {
            return State.ERROR;
        }
        return State.IDLE;
    }

    public boolean isPaused()            { return paused; }
    public LocalDateTime getLastCheck()  { return lastCheck; }
    public LocalDateTime getNextCheck()  { return nextCheck; }
    public int getLastReadyCount()       { return lastReadyCount; }
    public String getLastMessage()       { return lastMessage; }
    public String getLastError()         { return lastError; }
    public String getCurrentBatch()      { return currentBatch; }

    /** Sorted copy of the codes that are processing now. */
    public Set<String> getProcessing()   { return new TreeSet<>(processing); }

    // ------------------------------------------------------------------
    // Writing
    // ------------------------------------------------------------------

    public void setPaused(boolean paused)          { this.paused = paused; changed(); }
    public void setLastCheck(LocalDateTime t)      { this.lastCheck = t; changed(); }
    public void setNextCheck(LocalDateTime t)      { this.nextCheck = t; changed(); }
    public void setLastReadyCount(int count)       { this.lastReadyCount = count; changed(); }
    public void setLastMessage(String message)     { this.lastMessage = message; changed(); }
    public void setCurrentBatch(String batch)      { this.currentBatch = batch; changed(); }

    /** Records a problem (shown in red). Stays until clearError() is called. */
    public void setError(String error)             { this.lastError = error; changed(); }
    public void clearError()                       { this.lastError = null; changed(); }

    public void markProcessingStart(String code)   { processing.add(code); changed(); }
    public void markProcessingDone(String code)    { processing.remove(code); changed(); }
}
