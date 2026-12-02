package org.example;

import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Labeled;
import javafx.scene.input.MouseEvent;
import javafx.stage.Stage;

import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Records what happens in one run of the app: every click (and what it hit),
 * every screen change, and every error, in ~/.examsys/logs/session-<start time>.log.
 * Lines are also printed to the terminal.
 */
public final class SessionLog {

    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final DateTimeFormatter LINE_TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
    private static final String ATTACHED = "sessionLogAttached";
    private static Path file;

    private SessionLog() {}

    /** Start logging for this stage. Safe to call more than once (e.g. after sign out). */
    public static synchronized void attach(Stage stage) {
        if (file == null) {
            try {
                Path dir = Path.of(System.getProperty("user.home"), ".examsys", "logs");
                Files.createDirectories(dir);
                file = dir.resolve("session-" + LocalDateTime.now().format(FILE_TIME) + ".log");
            } catch (IOException e) {
                System.err.println("SessionLog: cannot create log file: " + e);
            }
            Thread.setDefaultUncaughtExceptionHandler((t, e) -> error("uncaught on " + t.getName(), e));
            log("session started (log: " + file + ")");
        }
        if (stage.getProperties().containsKey(ATTACHED)) {
            return;
        }
        stage.getProperties().put(ATTACHED, true);
        stage.titleProperty().addListener((obs, old, title) -> log("screen: " + title));
        stage.sceneProperty().addListener((obs, old, scene) -> watch(scene));
        watch(stage.getScene());
    }

    private static void watch(Scene scene) {
        if (scene == null || scene.getProperties().containsKey(ATTACHED)) {
            return;
        }
        scene.getProperties().put(ATTACHED, true);
        // Filters run before any handler, so a click is logged even if its handler fails.
        scene.addEventFilter(MouseEvent.MOUSE_PRESSED, e ->
                log(String.format("click at %.0f,%.0f on %s", e.getSceneX(), e.getSceneY(), describe(e.getPickResult().getIntersectedNode()))));
    }

    private static String describe(Node node) {
        for (Node n = node; n != null; n = n.getParent()) {
            if (n instanceof Labeled labeled && labeled.getText() != null && !labeled.getText().isBlank()) {
                return n.getClass().getSimpleName() + " \"" + labeled.getText() + "\"";
            }
        }
        return node == null ? "nothing" : node.getClass().getSimpleName() + " (no text)";
    }

    public static synchronized void log(String message) {
        String line = LocalDateTime.now().format(LINE_TIME) + "  " + message;
        System.out.println(line);
        if (file == null) {
            return;
        }
        try (FileWriter w = new FileWriter(file.toFile(), true)) {
            w.write(line + System.lineSeparator());
        } catch (IOException e) {
            System.err.println("SessionLog: write failed: " + e);
        }
    }

    public static void error(Throwable t) {
        error("error", t);
    }

    public static void error(String where, Throwable t) {
        StringWriter trace = new StringWriter();
        t.printStackTrace(new PrintWriter(trace));
        log("ERROR (" + where + "): " + trace);
    }
}
