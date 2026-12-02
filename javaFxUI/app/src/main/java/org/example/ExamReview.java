package org.example;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import javafx.geometry.Insets;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The screen shown after an exam: score, then every question with the option the
 * student picked (or "left blank"), the correct option and why it is correct.
 * A plain-text copy is saved to ~/.examsys/reviews/.
 */
public class ExamReview {

    private enum Status { CORRECT, WRONG, BLANK }

    private static final String GREEN = "#1e8449", RED = "#c0392b", GREY = "#7f8c8d";

    private final String examName;
    private final List<JsonObject> questions;          // in the order they were shown
    private final Map<Long, String> choices;           // question id -> chosen option text
    private final int secondsUsed;
    private final boolean timeRanOut;
    private final List<Status> statuses = new ArrayList<>();
    private final List<VBox> cards = new ArrayList<>();
    private Path savedFile;

    public ExamReview(String examName, List<JsonObject> questions, Map<Long, String> choices,
                      int secondsUsed, boolean timeRanOut) {
        this.examName = examName;
        this.questions = questions;
        this.choices = choices;
        this.secondsUsed = secondsUsed;
        this.timeRanOut = timeRanOut;
        for (JsonObject q : questions) {
            statuses.add(statusOf(q));
        }
    }

    public int score() {
        return (int) statuses.stream().filter(s -> s == Status.CORRECT).count();
    }

    /** Builds the review screen; onBack runs when the student leaves it. */
    public Parent build(Runnable onBack) {
        long wrong = statuses.stream().filter(s -> s == Status.WRONG).count();
        long blank = statuses.stream().filter(s -> s == Status.BLANK).count();
        int total = questions.size();
        int score = score();

        Label title = new Label("Review: " + examName);
        title.getStyleClass().add("page-title");
        Label receipt = new Label("Submitted " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm")));
        receipt.getStyleClass().add("muted");
        Label scoreLabel = new Label(String.format("Score %d / %d (%d%%)", score, total,
                total == 0 ? 0 : Math.round(100.0 * score / total)));
        scoreLabel.setStyle("-fx-font-size: 18px;");
        Label counts = new Label(String.format("Correct %d   ·   Wrong %d   ·   Left blank %d   ·   Time used %d:%02d%s",
                score, wrong, blank, secondsUsed / 60, secondsUsed % 60, timeRanOut ? " (time ran out)" : ""));
        Label wrongList = new Label("Wrong: " + numbersWith(Status.WRONG));
        wrongList.setStyle("-fx-text-fill: " + RED + ";");
        wrongList.setWrapText(true);
        Label blankList = new Label("Left blank: " + numbersWith(Status.BLANK));
        blankList.setStyle("-fx-text-fill: " + GREY + ";");
        blankList.setWrapText(true);

        CheckBox onlyMissed = new CheckBox("Show only wrong and blank questions");
        Button back = Modal.primary("Back to dashboard");
        back.setOnAction(e -> onBack.run());
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox controls = new HBox(10, onlyMissed, spacer, back);

        VBox summary = new VBox(6, title, receipt, scoreLabel, counts, wrongList, blankList, controls);
        summary.setPadding(new Insets(15, 20, 15, 20));
        summary.setStyle("-fx-border-color: transparent transparent #cccccc transparent;");

        VBox list = new VBox(14);
        list.setPadding(new Insets(20));
        for (int i = 0; i < questions.size(); i++) {
            VBox card = card(i, questions.get(i), statuses.get(i));
            cards.add(card);
            list.getChildren().add(card);
        }
        onlyMissed.selectedProperty().addListener((obs, was, only) -> {
            for (int i = 0; i < cards.size(); i++) {
                boolean show = !only || statuses.get(i) != Status.CORRECT;
                cards.get(i).setVisible(show);
                cards.get(i).setManaged(show);
            }
        });

        ScrollPane scroll = new ScrollPane(list);
        scroll.setFitToWidth(true);
        VBox root = new VBox(summary, scroll);
        VBox.setVgrow(scroll, Priority.ALWAYS);

        save();
        if (savedFile != null) {
            Label saved = new Label("Saved a copy to " + savedFile);
            saved.setStyle("-fx-text-fill: " + GREY + ";");
            summary.getChildren().add(saved);
        }
        return root;
    }

    private VBox card(int index, JsonObject q, Status status) {
        String chosen = choices.get(q.get("id").getAsLong());
        List<String> options = options(q);
        String correct = correctOption(q);

        String badgeText = switch (status) {
            case CORRECT -> "✓ Correct";
            case WRONG -> "✗ Wrong";
            case BLANK -> "— Left blank";
        };
        String color = switch (status) {
            case CORRECT -> GREEN;
            case WRONG -> RED;
            case BLANK -> GREY;
        };
        Label badge = new Label(badgeText);
        badge.setStyle("-fx-font-weight: bold; -fx-text-fill: " + color + ";");
        Label heading = new Label("Question " + (index + 1));
        heading.getStyleClass().add("question-title");
        Label text = new Label(ExamScene.displayText(q.get("questionText").getAsString()));
        text.setWrapText(true);
        text.setStyle("-fx-font-weight: bold;");

        VBox card = new VBox(4, heading, badge, text);
        for (int i = 0; i < options.size(); i++) {
            String opt = options.get(i);
            boolean isCorrect = opt.equals(correct);
            boolean isChosen = opt.equals(chosen);
            String marker = isCorrect && isChosen ? "✓ your answer, correct"
                    : isCorrect ? "✓ correct answer"
                    : isChosen ? "✗ your answer"
                    : "";
            Label line = new Label((char) ('A' + i) + ". " + opt + (marker.isEmpty() ? "" : "    ← " + marker));
            line.setWrapText(true);
            if (isCorrect) {
                line.setStyle("-fx-text-fill: " + GREEN + "; -fx-font-weight: bold;");
            } else if (isChosen) {
                line.setStyle("-fx-text-fill: " + RED + "; -fx-font-weight: bold;");
            }
            card.getChildren().add(line);
        }
        if (status == Status.BLANK) {
            Label none = new Label("You did not answer this question.");
            none.setStyle("-fx-text-fill: " + GREY + ";");
            card.getChildren().add(none);
        }
        Label why = new Label("Why: " + explanation(q));
        why.setWrapText(true);
        why.setStyle("-fx-background-color: #f4f6f7; -fx-padding: 6;");
        card.getChildren().add(why);

        card.setPadding(new Insets(10));
        card.setStyle("-fx-border-color: " + color + "; -fx-border-width: 0 0 0 4; -fx-background-color: white;");
        return card;
    }

    private Status statusOf(JsonObject q) {
        String chosen = choices.get(q.get("id").getAsLong());
        if (chosen == null) {
            return Status.BLANK;
        }
        return chosen.equals(correctOption(q)) ? Status.CORRECT : Status.WRONG;
    }

    private static List<String> options(JsonObject q) {
        List<String> out = new ArrayList<>();
        JsonArray arr = q.getAsJsonArray("options");
        for (int i = 0; i < arr.size(); i++) {
            out.add(arr.get(i).getAsString());
        }
        return out;
    }

    /** The option text the stored letter (A, B, ...) points to, or null if it is out of range. */
    private static String correctOption(JsonObject q) {
        List<String> options = options(q);
        String letter = q.get("correctAnswer").getAsString().trim();
        int i = letter.isEmpty() ? -1 : letter.charAt(0) - 'A';
        return i >= 0 && i < options.size() ? options.get(i) : null;
    }

    private static String explanation(JsonObject q) {
        return q.has("explanation") && !q.get("explanation").isJsonNull()
                && !q.get("explanation").getAsString().isBlank()
                ? q.get("explanation").getAsString()
                : "No explanation was added for this question.";
    }

    /** Question numbers such as "A4, A11", taken from the text before the first dot. */
    private String numbersWith(Status wanted) {
        List<String> nums = new ArrayList<>();
        for (int i = 0; i < questions.size(); i++) {
            if (statuses.get(i) == wanted) {
                nums.add(number(questions.get(i), i));
            }
        }
        return nums.isEmpty() ? "none" : String.join(", ", nums);
    }

    private static String number(JsonObject q, int index) {
        return "Q" + (index + 1); // same numbering as the test ("Question 1", "Question 2"...)
    }

    private void save() {
        StringBuilder sb = new StringBuilder();
        sb.append("Review: ").append(examName).append('\n');
        sb.append(String.format("Score %d / %d, time used %d:%02d%s%n", score(), questions.size(),
                secondsUsed / 60, secondsUsed % 60, timeRanOut ? " (time ran out)" : ""));
        sb.append("Wrong: ").append(numbersWith(Status.WRONG)).append('\n');
        sb.append("Left blank: ").append(numbersWith(Status.BLANK)).append("\n\n");
        for (int i = 0; i < questions.size(); i++) {
            JsonObject q = questions.get(i);
            String chosen = choices.get(q.get("id").getAsLong());
            sb.append("Question ").append(i + 1).append(" [").append(statuses.get(i)).append("] ")
                    .append(ExamScene.displayText(q.get("questionText").getAsString())).append('\n');
            sb.append("  Your answer:    ").append(chosen == null ? "(left blank)" : chosen).append('\n');
            sb.append("  Correct answer: ").append(correctOption(q)).append('\n');
            sb.append("  Why: ").append(explanation(q)).append("\n\n");
        }
        try {
            Path dir = Path.of(System.getProperty("user.home"), ".examsys", "reviews");
            Files.createDirectories(dir);
            String safeName = examName.replaceAll("[^A-Za-z0-9]+", "-");
            savedFile = dir.resolve(safeName + "-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".txt");
            Files.writeString(savedFile, sb.toString());
            SessionLog.log("review saved: " + savedFile);
        } catch (IOException e) {
            SessionLog.error("saving review", e);
        }
    }
}
