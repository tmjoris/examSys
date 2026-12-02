package org.example;

import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/**
 * A Blackboard-style pop-up drawn inside the window (title, text, buttons on a
 * dimmed background). Drawn in the scene rather than as a separate window so it
 * also works on top of the full-screen exam.
 */
public final class Modal {

    private Modal() {}

    /** Shows the pop-up on host and returns a handle that closes it. */
    public static Runnable show(StackPane host, String title, String text, Button... actions) {
        Label titleLabel = new Label(title);
        titleLabel.getStyleClass().add("modal-title");
        Label textLabel = new Label(text);
        textLabel.setWrapText(true);
        VBox body = new VBox(titleLabel, textLabel);
        body.getStyleClass().add("modal-body");

        HBox buttons = new HBox(actions);
        buttons.getStyleClass().add("modal-actions");

        VBox box = new VBox(body, buttons);
        box.getStyleClass().add("modal");
        box.setMaxHeight(VBox.USE_PREF_SIZE);

        StackPane scrim = new StackPane(box);
        scrim.getStyleClass().add("modal-scrim");
        StackPane.setAlignment(box, Pos.CENTER);
        // Swallow clicks so nothing behind the pop-up can be used while it is open.
        scrim.setOnMouseClicked(e -> e.consume());

        host.getChildren().add(scrim);
        if (actions.length > 0) {
            actions[actions.length - 1].requestFocus();
        }
        return () -> host.getChildren().remove(scrim);
    }

    public static Button primary(String text) {
        Button b = new Button(text);
        b.getStyleClass().add("btn-primary");
        return b;
    }

    public static Button secondary(String text) {
        Button b = new Button(text);
        b.getStyleClass().add("btn-secondary");
        return b;
    }

    public static Node spacer() {
        javafx.scene.layout.Region r = new javafx.scene.layout.Region();
        HBox.setHgrow(r, javafx.scene.layout.Priority.ALWAYS);
        return r;
    }
}
