package org.example;

import javafx.geometry.Rectangle2D;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Screen;
import javafx.stage.Stage;

/**
 * Creates scenes that fit inside the window.
 *
 * Asking for a scene as big as the whole monitor makes the window (scene plus
 * title bar) taller than the screen. GNOME then pushes it up, hiding the top of
 * the scene while JavaFX still maps clicks from the old position, so every
 * click lands lower than where the user aimed.
 */
public final class AppScene {

    private AppScene() {}

    public static Scene create(Stage stage, Parent root) {
        Scene scene = sized(stage, root);
        style(scene);
        return scene;
    }

    /** Adds the shared ExamSys stylesheet (examsys.css). */
    public static void style(Scene scene) {
        java.net.URL css = AppScene.class.getResource("/examsys.css");
        if (css != null && !scene.getStylesheets().contains(css.toExternalForm())) {
            scene.getStylesheets().add(css.toExternalForm());
        }
    }

    private static Scene sized(Stage stage, Parent root) {
        Rectangle2D usable = Screen.getPrimary().getVisualBounds();
        Scene current = stage.getScene();
        if (current != null && current.getWidth() > 0 && current.getHeight() > 0) {
            if (stage.isFullScreen()) {
                return new Scene(root, current.getWidth(), current.getHeight());
            }
            // Never larger than the usable desktop area (e.g. coming back from a full-screen exam).
            return new Scene(root, Math.min(current.getWidth(), usable.getWidth()),
                    Math.min(current.getHeight(), usable.getHeight() * 0.95));
        }
        // First window: stay inside the usable desktop area; setMaximized then fills it.
        return new Scene(root, usable.getWidth() * 0.9, usable.getHeight() * 0.9);
    }
}
