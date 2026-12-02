package org.example;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;
import javafx.event.EventHandler;
import javafx.util.Duration;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The test itself, laid out like a Blackboard Ultra test and locked like
 * Respondus LockDown Browser: full screen, can't be closed until submitted,
 * a countdown that submits automatically when time is up.
 */
public class ExamScene {

    private static final Pattern LABEL = Pattern.compile("^[AB]\\d+\\.\\s*"); // past-paper numbers like "A31. "
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final Stage primaryStage;
    private final JsonObject exam;
    private final long examId;
    private final String examName;
    private final String name;
    private final String role;
    private final String email;
    private Scene scene;
    private StackPane host;

    private final List<JsonObject> questions = new ArrayList<>();   // this attempt, in display order
    private final Map<Long, String> studentChoices = new HashMap<>(); // question id -> chosen option text
    private final List<VBox> questionCards = new ArrayList<>();
    private final List<List<HBox>> optionRows = new ArrayList<>();

    private Region progressFill;
    private Label remainingLabel;
    private Label timerLabel;
    private Button eye;
    private Label lastAnswered;
    private VBox warningSlot;
    private boolean timerHidden = false;
    private boolean onlyUnanswered = false;

    private Timeline countdown;
    private int secondsLeft;
    private long startMillis;
    private boolean submitted = false;
    private final EventHandler<WindowEvent> blockClose = e -> {
        e.consume(); // LockDown: the window can't be closed until the test is submitted
        SessionLog.log("blocked an attempt to close the window during the test");
    };

    public ExamScene(Stage primaryStage, JsonObject exam, String name, String role, String email) {
        this.primaryStage = primaryStage;
        this.exam = exam;
        this.examId = exam.get("id").getAsLong();
        this.examName = exam.get("examName").getAsString();
        this.name = name;
        this.role = role;
        this.email = email;
        initializeScene();
    }

    private void initializeScene() {
        loadQuestions();
        int minutes = StudentExamScene.minutes(exam);

        // ---- header: course, title, info banner
        Label course = new Label(exam.has("course") && !exam.get("course").isJsonNull() ? exam.get("course").getAsString() : "");
        course.getStyleClass().add("course-label");
        Label title = new Label(examName);
        title.getStyleClass().add("page-title");
        VBox titleBox = new VBox(2, course, title);
        titleBox.getStyleClass().add("page-header");
        Label info = new Label("This test is in LockDown mode: you can't leave it until you submit. "
                + "Your work is submitted automatically when time is up.");
        HBox banner = new HBox(info);
        banner.getStyleClass().add("info-banner");
        warningSlot = new VBox();
        VBox header = new VBox(titleBox, banner, warningSlot);

        // ---- progress + timer (stays at the top of the question column)
        Region track = new Region();
        track.getStyleClass().add("progress-track");
        progressFill = new Region();
        progressFill.getStyleClass().add("progress-fill");
        progressFill.setMaxWidth(0);
        StackPane bar = new StackPane(track, progressFill);
        StackPane.setAlignment(progressFill, Pos.CENTER_LEFT);
        bar.widthProperty().addListener((obs, old, w) -> updateProgress());

        timerLabel = new Label();
        timerLabel.getStyleClass().add("timer");
        eye = new Button("Hide");
        eye.getStyleClass().add("eye");
        eye.setOnAction(e -> setTimerHidden(!timerHidden));
        remainingLabel = new Label();
        remainingLabel.getStyleClass().add("strong");
        HBox status = new HBox(8, new Label("⏱"), timerLabel, eye, Modal.spacer(), remainingLabel);
        status.setAlignment(Pos.CENTER_LEFT);
        VBox progress = new VBox(8, bar, status);
        progress.setPadding(new Insets(16, 0, 8, 0));

        // ---- questions
        VBox list = new VBox();
        if (questions.isEmpty()) {
            list.getChildren().add(new Label("No questions found for this exam."));
        }
        for (int i = 0; i < questions.size(); i++) {
            VBox card = questionCard(i, questions.get(i));
            questionCards.add(card);
            list.getChildren().add(card);
        }
        ScrollPane scroll = new ScrollPane(list);
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background-color: transparent; -fx-background: #ffffff;");
        VBox main = new VBox(progress, scroll);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        main.setPadding(new Insets(0, 24, 0, 32));
        HBox.setHgrow(main, Priority.ALWAYS);

        // ---- Details & Information (right)
        Label detailsTitle = new Label("Details & Information");
        detailsTitle.getStyleClass().add("section-title");
        VBox side = new VBox(detailsTitle,
                detail("Time limit", minutes + " minutes  |  Automatic submission"),
                detail("Questions", questions.size() + " multiple choice"),
                detail("Marking", "Maximum points " + questions.size() + ". Unanswered questions score zero."),
                detail("Attempt", "Started " + LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))));
        side.getStyleClass().add("side-panel");
        side.setMinWidth(300);
        side.setMaxWidth(320);
        HBox centre = new HBox(main, side);

        // ---- bottom bar: last answered, filter, submit
        lastAnswered = new Label("No answers yet");
        lastAnswered.getStyleClass().add("muted");
        MenuButton filter = new MenuButton();
        ToggleGroup filterGroup = new ToggleGroup();
        RadioMenuItem all = new RadioMenuItem("All questions");
        RadioMenuItem unanswered = new RadioMenuItem("Unanswered questions");
        all.setToggleGroup(filterGroup);
        unanswered.setToggleGroup(filterGroup);
        all.setSelected(true);
        all.setOnAction(e -> { onlyUnanswered = false; applyFilter(filter); });
        unanswered.setOnAction(e -> { onlyUnanswered = true; applyFilter(filter); });
        filter.getItems().addAll(all, unanswered);
        VBox leftBottom = new VBox(6, lastAnswered, filter);
        Button submit = Modal.primary("Submit");
        submit.setOnAction(e -> confirmSubmit());
        HBox bottom = new HBox(leftBottom, Modal.spacer(), submit);
        bottom.setAlignment(Pos.CENTER_LEFT);
        bottom.getStyleClass().add("bottom-bar");

        BorderPane page = new BorderPane(centre, header, null, bottom, null);
        host = new StackPane(page);

        Rectangle2D screen = Screen.getPrimary().getBounds();
        scene = new Scene(host, screen.getWidth(), screen.getHeight());
        AppScene.style(scene);
        applyFilter(filter);
        updateProgress();

        // ---- LockDown: full screen, no exit key, window can't be closed
        primaryStage.setScene(scene);
        primaryStage.setFullScreen(true);
        primaryStage.setFullScreenExitHint("");
        primaryStage.setFullScreenExitKeyCombination(KeyCombination.NO_MATCH);
        primaryStage.addEventFilter(WindowEvent.WINDOW_CLOSE_REQUEST, blockClose);

        startCountdown(minutes * 60);
    }

    // ------------------------------------------------------------------ questions

    private void loadQuestions() {
        try {
            List<JsonObject> all = fetchQuestionsForExam(examId);
            int per = exam.has("questionsPerAttempt") && !exam.get("questionsPerAttempt").isJsonNull()
                    ? exam.get("questionsPerAttempt").getAsInt() : 0;
            if (per > 0 && per < all.size()) {
                Collections.shuffle(all);
                all = new ArrayList<>(all.subList(0, per));
            }
            questions.addAll(all);
            SessionLog.log("loaded " + questions.size() + " questions for " + examName);
        } catch (Exception e) {
            SessionLog.error(e);
        }
    }

    private VBox questionCard(int index, JsonObject q) {
        long id = q.get("id").getAsLong();
        Label heading = new Label("Question " + (index + 1));
        heading.getStyleClass().add("question-title");
        Label points = new Label("1 Point");
        points.getStyleClass().add("points-pill");
        HBox top = new HBox(heading, Modal.spacer(), points);
        top.setAlignment(Pos.CENTER_LEFT);

        Label text = new Label(displayText(q.get("questionText").getAsString()));
        text.setWrapText(true);

        VBox card = new VBox(10, top, text);
        List<HBox> rows = new ArrayList<>();
        JsonArray options = q.getAsJsonArray("options");
        for (int i = 0; i < options.size(); i++) {
            String option = options.get(i).getAsString();
            Label letter = new Label(String.valueOf((char) ('A' + i)));
            letter.getStyleClass().add("letter");
            Label optionText = new Label(option);
            optionText.setWrapText(true);
            optionText.getStyleClass().add("option-text");
            HBox row = new HBox(letter, optionText);
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("option");
            row.setOnMouseClicked(e -> choose(index, id, option));
            rows.add(row);
            card.getChildren().add(row);
        }
        optionRows.add(rows);
        card.getStyleClass().add("question");
        return card;
    }

    private void choose(int index, long questionId, String option) {
        if (submitted) {
            return;
        }
        studentChoices.put(questionId, option);
        JsonArray options = questions.get(index).getAsJsonArray("options");
        for (int i = 0; i < options.size(); i++) {
            HBox row = optionRows.get(index).get(i);
            row.getStyleClass().remove("option-selected");
            if (options.get(i).getAsString().equals(option)) {
                row.getStyleClass().add("option-selected");
            }
        }
        lastAnswered.setText("Last answered " + LocalTime.now().format(CLOCK));
        updateProgress();
    }

    static String displayText(String questionText) {
        return LABEL.matcher(questionText).replaceFirst("");
    }

    private void updateProgress() {
        int total = Math.max(questions.size(), 1);
        int answered = studentChoices.size();
        remainingLabel.setText((questions.size() - answered) + " OF " + questions.size() + " QUESTIONS REMAINING");
        Region track = (Region) ((StackPane) progressFill.getParent()).getChildren().get(0);
        double width = track.getWidth() * answered / total;
        progressFill.setMinWidth(width);
        progressFill.setMaxWidth(width);
    }

    private void applyFilter(MenuButton filter) {
        int unanswered = 0;
        for (int i = 0; i < questionCards.size(); i++) {
            boolean answered = studentChoices.containsKey(questions.get(i).get("id").getAsLong());
            boolean show = !onlyUnanswered || !answered;
            questionCards.get(i).setVisible(show);
            questionCards.get(i).setManaged(show);
            if (!answered) {
                unanswered++;
            }
        }
        filter.setText("Questions Filter (" + (onlyUnanswered ? unanswered : questions.size()) + ")");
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

    // ------------------------------------------------------------------ timer

    private void startCountdown(int totalSeconds) {
        if (totalSeconds <= 0) {
            return; // nothing to time (no questions loaded)
        }
        secondsLeft = totalSeconds;
        startMillis = System.currentTimeMillis();
        showTime();
        countdown = new Timeline(new KeyFrame(Duration.seconds(1), e -> tick()));
        countdown.setCycleCount(totalSeconds);
        countdown.play();
    }

    private void tick() {
        secondsLeft--;
        if (secondsLeft == 300 || secondsLeft == 60) {
            warn((secondsLeft / 60) + (secondsLeft == 60 ? " minute" : " minutes")
                    + " remaining. Your work is submitted automatically when time is up.");
        }
        if (secondsLeft <= 300) {
            timerLabel.getStyleClass().add("timer-low");
            setTimerHidden(false); // like Blackboard/Bluebook, the timer comes back near the end
        }
        showTime();
        if (secondsLeft <= 0) {
            timerLabel.setText("Time is up!");
            submit(true);
        }
    }

    private void showTime() {
        if (timerHidden) {
            timerLabel.setText("Timer hidden");
            return;
        }
        int m = secondsLeft / 60, s = secondsLeft % 60;
        timerLabel.setText(m > 0 ? String.format("%d:%02d remaining", m, s) : s + " seconds remaining");
    }

    private void setTimerHidden(boolean hidden) {
        if (hidden && secondsLeft <= 300) {
            return; // can't hide in the last five minutes
        }
        timerHidden = hidden;
        eye.setText(hidden ? "Show" : "Hide");
        showTime();
    }

    private void warn(String message) {
        Label text = new Label(message);
        HBox banner = new HBox(text);
        banner.getStyleClass().add("warning-banner");
        warningSlot.getChildren().setAll(banner);
        SessionLog.log("time warning: " + message);
    }

    // ------------------------------------------------------------------ submit

    private void confirmSubmit() {
        int unanswered = questions.size() - studentChoices.size();
        Button cancel = Modal.secondary("Cancel");
        Button go = Modal.primary("Submit");
        Runnable close = Modal.show(host, "Submit your test?",
                "You answered " + studentChoices.size() + " of " + questions.size() + " questions."
                        + (unanswered > 0 ? " " + unanswered + (unanswered == 1 ? " question is" : " questions are")
                        + " unanswered and will score zero." : "")
                        + " You can't change your answers after you submit.",
                cancel, go);
        cancel.setOnAction(e -> close.run());
        go.setOnAction(e -> {
            close.run();
            submit(false);
        });
    }

    private void submit(boolean timeRanOut) {
        if (submitted) {
            return;
        }
        submitted = true;
        if (countdown != null) {
            countdown.stop();
        }
        int secondsUsed = startMillis == 0 ? 0 : (int) ((System.currentTimeMillis() - startMillis) / 1000);
        ExamReview review = new ExamReview(examName, questions, studentChoices, secondsUsed, timeRanOut);
        int score = review.score();
        SessionLog.log("submitted " + examName + ": " + score + "/" + questions.size()
                + (timeRanOut ? " (time ran out)" : ""));
        sendScoreToServer(score);

        Runnable showReview = () -> scene.setRoot(review.build(this::leaveTest));
        if (timeRanOut) {
            Button ok = Modal.primary("OK");
            Runnable close = Modal.show(host, "Time Is Up!", "Your work was automatically saved and submitted.", ok);
            ok.setOnAction(e -> {
                close.run();
                showReview.run();
            });
        } else {
            showReview.run();
        }
    }

    /** Ends LockDown and goes back to the dashboard. */
    private void leaveTest() {
        primaryStage.removeEventFilter(WindowEvent.WINDOW_CLOSE_REQUEST, blockClose);
        primaryStage.setFullScreen(false);
        Platform.runLater(() -> {
            try {
                new Dashboard(primaryStage, name, role, email, examName).start(primaryStage);
            } catch (Exception e) {
                SessionLog.error(e);
            }
        });
    }

    private void sendScoreToServer(int score) {
        try {
            URL url = new URL("http://localhost:8080/api/exams/" + examId + "/scores");
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setDoOutput(true);

            JsonObject jsonObject = new JsonObject();
            jsonObject.addProperty("score", score);
            jsonObject.addProperty("studentEmail", email);
            jsonObject.addProperty("studentName", name);

            try (OutputStream os = conn.getOutputStream()) {
                byte[] input = jsonObject.toString().getBytes(StandardCharsets.UTF_8);
                os.write(input, 0, input.length);
            }
            int responseCode = conn.getResponseCode();
            SessionLog.log(responseCode == HttpURLConnection.HTTP_CREATED
                    ? "score saved" : "failed to save score: HTTP " + responseCode);
        } catch (Exception e) {
            SessionLog.error(e);
        }
    }

    public Scene getScene() {
        return scene;
    }

    private static List<JsonObject> fetchQuestionsForExam(long examId) throws Exception {
        HttpClient client = HttpClient.newHttpClient();
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:8080/api/exams/" + examId + "/questions"))
                .GET()
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new Exception("Failed to fetch questions: " + response.statusCode());
        }
        JsonArray jsonArray = new Gson().fromJson(response.body(), JsonArray.class);
        List<JsonObject> out = new ArrayList<>();
        for (JsonElement element : jsonArray) {
            out.add(element.getAsJsonObject());
        }
        return out;
    }
}
