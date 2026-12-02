package com.ratelimiter.ui;

import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;

import java.util.Optional;

/** Small helpers for the dashboard's dialog boxes. */
final class Alerts {

    private Alerts() {
    }

    static void error(String title, String message) {
        show(Alert.AlertType.ERROR, title, message);
    }

    static void warning(String title, String message) {
        show(Alert.AlertType.WARNING, title, message);
    }

    static void info(String title, String message) {
        show(Alert.AlertType.INFORMATION, title, message);
    }

    /** Asks a yes/no question and returns true if the user pressed OK. */
    static boolean confirm(String title, String message) {
        Alert alert = build(Alert.AlertType.CONFIRMATION, title, message);
        Optional<ButtonType> answer = alert.showAndWait();
        return answer.isPresent() && answer.get() == ButtonType.OK;
    }

    private static void show(Alert.AlertType type, String title, String message) {
        build(type, title, message).show(); // non-blocking: the live chart keeps updating
    }

    private static Alert build(Alert.AlertType type, String title, String message) {
        Alert alert = new Alert(type);
        alert.setTitle(title);
        alert.setHeaderText(title);
        Label content = new Label(message);
        content.setWrapText(true); // long messages wrap instead of being cut off
        alert.getDialogPane().setContent(content);
        return alert;
    }
}
