package waka.app.shell;

import java.util.Objects;

import javafx.scene.layout.Region;

/**
 * Descriptor for a workspace panel that can be reparented live between docked, pop-out window,
 * and document-tab hosts without recreating its content node.
 */
public final class HostedPanel {

    private final String id;
    private final String title;
    private final Region content;

    public HostedPanel(String id, String title, Region content) {
        this.id = requireNonBlank(id, "id");
        this.title = requireNonBlank(title, "title");
        this.content = Objects.requireNonNull(content, "content");
    }

    /** Stable identifier for this hosted panel (for example {@code "settings"}). */
    public String id() {
        return id;
    }

    /** Localized title shown in the hosted header, pop-out window, and document tab. */
    public String title() {
        return title;
    }

    /** The single JavaFX content node reparented across hosts. */
    public Region content() {
        return content;
    }

    private static String requireNonBlank(String value, String name) {
        Objects.requireNonNull(value, name);
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return trimmed;
    }
}
