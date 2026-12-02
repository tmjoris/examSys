package org.example;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Scanner;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Student side, before the exam: the list of assessments, then a Blackboard-style
 * start page (details, LockDown notice, Start attempt) and the "Start the Timer?" pop-up.
 */
public class StudentExamScene extends Application {
    private Stage primaryStage;
    private String name;
    private String email;
    private String role;

    public StudentExamScene(Stage primaryStage, String name, String role, String email){
        this.primaryStage = primaryStage;
        this.name = name;
        this.role = role;
        this.email = email;
    }

    @Override
    public void start(Stage primaryStage) {
        showAvailableExams();
    }

    // ---------------------------------------------------------------- exam list

    private void showAvailableExams() {
        primaryStage.setTitle("Available Exams");

        Hyperlink back = new Hyperlink("← Dashboard");
        back.getStyleClass().add("link");
        back.setOnAction(e -> backToDashboard());
        Label course = new Label(name);
        course.getStyleClass().add("course-label");
        Label title = new Label("Assessments");
        title.getStyleClass().add("page-title");
        VBox header = new VBox(4, back, course, title);
        header.getStyleClass().add("page-header");

        VBox list = new VBox();
        list.setPadding(new Insets(16, 32, 32, 32));
        JsonArray exams = fetchExams();
        if (exams.size() == 0) {
            Label none = new Label("No exams available. Is the ExamSys server running?");
            none.getStyleClass().add("muted");
            list.getChildren().add(none);
        }
        for (int i = 0; i < exams.size(); i++) {
            JsonObject exam = exams.get(i).getAsJsonObject();
            if (shownQuestions(exam) == 0) {
                continue; // nothing to take
            }
            list.getChildren().add(examRow(exam));
        }

        ScrollPane scroll = new ScrollPane(list);
        scroll.setFitToWidth(true);
        BorderPane page = new BorderPane(scroll, header, null, null, null);
        show(page);
    }

    private HBox examRow(JsonObject exam) {
        Label icon = new Label("TEST");
        icon.getStyleClass().add("exam-icon");
        Label title = new Label(exam.get("examName").getAsString());
        title.getStyleClass().add("strong");
        Label meta = new Label(summary(exam));
        meta.getStyleClass().add("muted");
        VBox text = new VBox(3, title, meta);
        HBox row = new HBox(14, icon, text);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("exam-row");
        row.setOnMouseClicked(e -> showStartPage(exam));
        return row;
    }

    // ---------------------------------------------------------------- start page

    private void showStartPage(JsonObject exam) {
        String examName = exam.get("examName").getAsString();
        int minutes = minutes(exam);
        int questions = shownQuestions(exam);
        primaryStage.setTitle(examName);

        Hyperlink back = new Hyperlink("← Assessments");
        back.getStyleClass().add("link");
        back.setOnAction(e -> showAvailableExams());
        Label course = new Label(text(exam, "course", ""));
        course.getStyleClass().add("course-label");
        Label title = new Label(examName);
        title.getStyleClass().add("page-title");
        title.setWrapText(true);
        VBox header = new VBox(4, back, course, title);
        header.getStyleClass().add("page-header");

        // Details (left)
        VBox details = new VBox(
                detail("Time limit", minutes + " minutes  |  Automatic submission"),
                detail("Questions", questions + " multiple choice"
                        + (isDrawn(exam) ? " (drawn at random from " + exam.get("questionCount").getAsInt() + " each attempt)" : "")),
                detail("Marking", "1 point each, " + questions + " points. Unanswered questions score zero."),
                detail("After you submit", "You see your score and every question with your answer, the correct answer and why."));
        details.getStyleClass().add("card-box");
        Label detailsTitle = new Label("Details");
        detailsTitle.getStyleClass().add("section-title");

        // LockDown notice and startup checklist (Respondus-style)
        Label lockTitle = new Label("LockDown mode");
        lockTitle.getStyleClass().add("section-title");
        Label lockText = new Label("Once you start, the test fills the screen and you can't close it or switch "
                + "away until you submit. The timer keeps running, and your answers are submitted automatically "
                + "when time is up. Close other programs and silence your phone before you begin.");
        lockText.setWrapText(true);
        boolean serverOk = fetchExams().size() > 0;
        Label serverCheck = new Label((serverOk ? "✓ " : "✗ ") + "Connected to the ExamSys server");
        serverCheck.getStyleClass().add(serverOk ? "check-ok" : "check-bad");
        CheckBox agree = new CheckBox("I have read the instructions and I'm ready to start");
        VBox lockBox = new VBox(10, lockText, serverCheck, agree);
        lockBox.getStyleClass().add("card-box");

        VBox left = new VBox(10, detailsTitle, details, lockTitle, lockBox);
        HBox.setHgrow(left, Priority.ALWAYS);

        // Marks/Attempts (right)
        Label marksTitle = new Label("Marks/Attempts");
        marksTitle.getStyleClass().add("section-title");
        Label points = new Label("Maximum points   " + questions);
        Label attempts = new Label("Attempts   Unlimited (practice)");
        Button startAttempt = Modal.primary("Start attempt");
        startAttempt.setMaxWidth(Double.MAX_VALUE);
        startAttempt.disableProperty().bind(agree.selectedProperty().not().or(
                javafx.beans.binding.Bindings.createBooleanBinding(() -> !serverOk)));
        VBox marks = new VBox(12, points, attempts, startAttempt);
        marks.getStyleClass().add("card-box");
        VBox right = new VBox(10, marksTitle, marks);
        right.setMinWidth(280);
        right.setMaxWidth(320);

        HBox columns = new HBox(28, left, right);
        columns.setPadding(new Insets(20, 32, 32, 32));
        ScrollPane scroll = new ScrollPane(columns);
        scroll.setFitToWidth(true);
        BorderPane page = new BorderPane(scroll, header, null, null, null);
        StackPane host = show(page);

        startAttempt.setOnAction(e -> {
            Button cancel = Modal.secondary("Cancel");
            Button go = Modal.primary("Start Timer");
            Runnable close = Modal.show(host, "Start the Timer?",
                    "You have " + minutes + " minutes to complete your submission. "
                            + "Your work is submitted automatically when time is up.",
                    cancel, go);
            cancel.setOnAction(ev -> close.run());
            go.setOnAction(ev -> {
                close.run();
                SessionLog.log("start attempt: " + examName);
                ExamScene examScene = new ExamScene(primaryStage, exam, name, role, email);
                primaryStage.setScene(examScene.getScene());
            });
        });
    }

    private static VBox detail(String label, String value) {
        Label l = new Label(label);
        l.getStyleClass().add("strong");
        Label v = new Label(value);
        v.setWrapText(true);
        VBox row = new VBox(2, l, v);
        row.getStyleClass().add("detail-row");
        return row;
    }

    // ---------------------------------------------------------------- helpers

    /** Puts the page in the window (inside a StackPane so pop-ups can be drawn on top). */
    private StackPane show(BorderPane page) {
        StackPane host = new StackPane(page);
        Scene scene = AppScene.create(primaryStage, host);
        primaryStage.setScene(scene);
        primaryStage.setMaximized(true);
        primaryStage.show();
        return host;
    }

    private void backToDashboard() {
        Platform.runLater(() -> {
            try {
                new Dashboard(primaryStage, name, role, email).start(primaryStage);
            } catch (Exception e) {
                SessionLog.error(e);
            }
        });
    }

    static int minutes(JsonObject exam) {
        int set = exam.has("durationMinutes") && !exam.get("durationMinutes").isJsonNull()
                ? exam.get("durationMinutes").getAsInt() : 0;
        return set > 0 ? set : shownQuestions(exam); // default: one minute per question
    }

    static boolean isDrawn(JsonObject exam) {
        int per = exam.has("questionsPerAttempt") && !exam.get("questionsPerAttempt").isJsonNull()
                ? exam.get("questionsPerAttempt").getAsInt() : 0;
        int count = exam.has("questionCount") ? exam.get("questionCount").getAsInt() : 0;
        return per > 0 && per < count;
    }

    /** How many questions one attempt shows. */
    static int shownQuestions(JsonObject exam) {
        int count = exam.has("questionCount") ? exam.get("questionCount").getAsInt() : 0;
        return isDrawn(exam) ? exam.get("questionsPerAttempt").getAsInt() : count;
    }

    private static String summary(JsonObject exam) {
        return shownQuestions(exam) + " questions  ·  " + minutes(exam) + " minutes  ·  Automatic submission"
                + (isDrawn(exam) ? "  ·  new questions each attempt" : "");
    }

    private static String text(JsonObject o, String key, String fallback) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : fallback;
    }

    private JsonArray fetchExams() {
        try {
            URL url = new URL("http://localhost:8080/api/exams/");
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");

            if (conn.getResponseCode() == HttpURLConnection.HTTP_OK) {
                InputStream responseStream = conn.getInputStream();
                Scanner scanner = new Scanner(responseStream).useDelimiter("\\A");
                String response = scanner.hasNext() ? scanner.next() : "";
                scanner.close();
                return JsonParser.parseString(response).getAsJsonArray();
            }
        } catch (Exception e) {
            SessionLog.error(e);
        }
        return new JsonArray();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
