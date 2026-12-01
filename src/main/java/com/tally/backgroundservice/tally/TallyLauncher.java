package com.tally.backgroundservice.tally;

import com.tally.backgroundservice.logging.DailyLogger;
import com.tally.backgroundservice.model.AppSettings;
import com.tally.backgroundservice.model.Company;

import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Starts ONE Tally instance for ONE company and waits until it finishes.
 *
 * The command it runs (TallyPrime):
 *
 * tally.exe /NOGUI /NOINILOAD /LOAD:<company number> [/TDL:<tdl file>]
 * /ACTION:CALL:<function>
 *
 * /NOGUI no window; Tally runs the action and exits by itself
 * /NOINILOAD do not load the companies listed in Tally.ini (only ours)
 * /LOAD opens the company with this Tally company number
 * /TDL loads your TDL file (skipped when the path is empty)
 * /ACTION CALL:<function> runs your TDL function
 *
 * The call blocks until Tally exits or the timeout is reached. BatchRunner
 * calls
 * this method from two threads at the same time (one per company in the batch).
 */
public class TallyLauncher {

    /** How a Tally run ended. */
    public enum Outcome {
        /** Tally exited by itself within the timeout. */
        FINISHED,
        /** Tally was still running after the timeout and was killed. */
        TIMED_OUT,
        /** Tally could not be started (wrong path, etc.). */
        START_FAILED,
        /** The app was shutting down; Tally was killed. */
        INTERRUPTED
    }

    private final DailyLogger log;

    /**
     * Every Tally process that is running right now (needed for killAll on exit).
     */
    private final Set<Process> running = ConcurrentHashMap.newKeySet();

    public TallyLauncher(DailyLogger log) {
        this.log = log;
    }

    /**
     * Builds the command line. Kept separate so it is easy to see and to change.
     */
    // List<String> buildCommand(Company company, AppSettings s) {
    // List<String> cmd = new ArrayList<>();
    // cmd.add(s.tallyExePath.trim());
    // cmd.add("/NOGUI");
    // // cmd.add("/NOINILOAD");
    // cmd.add("/LOAD:" + company.number().trim());
    // // if (s.tdlPath != null && !s.tdlPath.isBlank()) {
    // // cmd.add("/TDL:" + s.tdlPath.trim());
    // // }
    // cmd.add("/ACTION:CALL:" + s.functionName.trim());
    // return cmd;
    // }
    List<String> buildCommand(Company company, AppSettings s) {
        List<String> cmd = new ArrayList<>();
        cmd.add(s.tallyExePath.trim());
        cmd.add("/NOGUI");
        if (s.dataPath != null && !s.dataPath.isBlank()) {
            cmd.add(s.dataPath.trim()); // added only when the box is filled
        }
        cmd.add("/LOAD:" + company.number().trim());
        cmd.add("/ACTION:CALL:" + s.functionName.trim());
        return cmd;
    }

    /**
     * Runs Tally for one company and waits for it.
     * Never throws: every problem is logged and returned as an Outcome.
     */
    public Outcome run(Company company, AppSettings settings) {
        String code = company.code();

        File exe = new File(settings.tallyExePath.trim());
        if (!exe.isFile()) {
            log.error(code, "Tally.exe not found at: " + exe.getAbsolutePath());
            return Outcome.START_FAILED;
        }

        List<String> cmd = buildCommand(company, settings);
        log.info(code, "Starting Tally for " + company.name() + " (number " + company.number() + ")");
        log.info(code, "Command: " + String.join(" ", cmd));

        Process process;
        try {
            ProcessBuilder builder = new ProcessBuilder(cmd);
            // Tally looks for tally.ini in its own folder, so start it from there.
            if (exe.getParentFile() != null) {
                builder.directory(exe.getParentFile());
            }
            builder.redirectErrorStream(true);
            builder.redirectOutput(ProcessBuilder.Redirect.DISCARD); // Tally prints nothing useful
            process = builder.start();
        } catch (IOException e) {
            log.error(code, "Could not start Tally: " + e.getMessage());
            return Outcome.START_FAILED;
        }

        running.add(process);
        Instant started = Instant.now();
        try {
            boolean finished = process.waitFor(settings.timeoutMinutes, TimeUnit.MINUTES);
            if (!finished) {
                kill(process);
                log.error(code, "TIMED OUT after " + settings.timeoutMinutes
                        + " minute(s). Tally was killed. The company will be retried"
                        + " in a later check if it is still on the API list.");
                return Outcome.TIMED_OUT;
            }
            log.info(code, "Tally finished (exit code " + process.exitValue() + ") in "
                    + format(Duration.between(started, Instant.now())));
            return Outcome.FINISHED;

        } catch (InterruptedException e) {
            kill(process);
            Thread.currentThread().interrupt(); // keep the "stop" signal for the caller
            log.warn(code, "Interrupted while waiting. Tally was killed.");
            return Outcome.INTERRUPTED;

        } finally {
            running.remove(process);
        }
    }

    /** Kills every Tally process this app started. Called when the app exits. */
    public void killAll() {
        for (Process p : running) {
            kill(p);
        }
    }

    /** Kills a process and anything it started. */
    private static void kill(Process p) {
        p.descendants().forEach(ProcessHandle::destroyForcibly);
        p.destroyForcibly();
    }

    private static String format(Duration d) {
        long minutes = d.toMinutes();
        long seconds = d.minusMinutes(minutes).toSeconds();
        return minutes + "m " + seconds + "s";
    }
}
