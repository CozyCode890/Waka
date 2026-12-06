package waka.app.shell;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;

import waka.app.Geometry;
import waka.core.i18n.Strings;

/**
 * The strip of open datasets across the top of the document area.
 *
 * <p>Several datasets open at once is a key capability the Explorer lacks, so
 * this strip is not decoration - it is the feature: one tab is one dataset, and the six
 * Weka tasks live in a segmented bar INSIDE the active tab rather than on the rail.
 *
 * <p>Opening and closing work in S01; what a tab contains does not. The scope fence for this stage
 * says the tabs open and close around a placeholder, and loading an actual ARFF is S03's job.
 */
public final class DocumentTabs {

    /** Metadata captured when a tab closes so an undo action can reopen it in place. */
    public record ClosedTab(String title, int index, boolean unsaved, boolean wasActive) {
    }

    private final HBox strip = new HBox();
    private final List<DocumentTab> tabs = new ArrayList<>();

    private final ObjectProperty<DocumentTab> activeTab =
            new SimpleObjectProperty<>(this, "activeTab", null);

    private Consumer<ClosedTab> onTabClosed;
    private Consumer<DocumentTab> onHostedTabClosed;
    private final List<BiConsumer<DocumentTab, ClosedTab>> tabClosedObservers = new ArrayList<>();
    private final List<Consumer<DocumentTab>> tabRestoredObservers = new ArrayList<>();
    private final Map<ClosedTab, Object> closedUserData = new IdentityHashMap<>();

    DocumentTabs() {
        strip.getStyleClass().add("waka-document-tabs");
        strip.setAccessibleText(Strings.get("shell.documentTabs"));
        strip.setMinHeight(Geometry.DOCUMENT_TAB_HEIGHT);
        strip.setPrefHeight(Geometry.DOCUMENT_TAB_HEIGHT);
        strip.setMaxHeight(Geometry.DOCUMENT_TAB_HEIGHT);

        activeTab.addListener((property, wasActive, isActive) -> {
            if (wasActive != null) {
                wasActive.activeProperty().set(false);
            }
            if (isActive != null) {
                isActive.activeProperty().set(true);
            }
        });
    }

    /** Registers a callback invoked whenever a dataset tab is closed. */
    public void setOnTabClosed(Consumer<ClosedTab> onTabClosed) {
        this.onTabClosed = onTabClosed;
    }

    /** Registers an observer notified with the closed tab and its metadata before the undo callback runs. */
    public void addOnTabClosedObserver(BiConsumer<DocumentTab, ClosedTab> observer) {
        tabClosedObservers.add(Objects.requireNonNull(observer, "observer"));
    }

    /** Registers an observer notified whenever a closed dataset tab is restored. */
    public void addOnTabRestoredObserver(Consumer<DocumentTab> observer) {
        tabRestoredObservers.add(Objects.requireNonNull(observer, "observer"));
    }

    void setOnHostedTabClosed(Consumer<DocumentTab> onHostedTabClosed) {
        this.onHostedTabClosed = onHostedTabClosed;
    }

    /** The node to put at the top of the document area. */
    public Region region() {
        return strip;
    }

    /** The open datasets, left to right. */
    public List<DocumentTab> tabs() {
        return List.copyOf(tabs);
    }

    /** Which tab the document area is showing, or null when nothing is open. */
    public ObjectProperty<DocumentTab> activeTabProperty() {
        return activeTab;
    }

    public DocumentTab activeTab() {
        return activeTab.get();
    }

    /**
     * Open a dataset and make it the active one, the way opening a file in an editor does.
     *
     * @param title the dataset's file name - data, not a translated string. See {@link DocumentTab}
     */
    public DocumentTab open(String title) {
        return insertTab(tabs.size(), title, null, false, true);
    }

    /** Opens a dataset tab with explicit initial activation control. */
    public DocumentTab open(String title, boolean activate) {
        return insertTab(tabs.size(), title, null, false, activate);
    }

    /** Opens a hosted panel as a document tab and makes it active. */
    public DocumentTab open(String title, Region content) {
        Objects.requireNonNull(content, "content");
        return insertTab(tabs.size(), title, content, false, true);
    }

    /** Reopens a previously closed tab at its former position and activates it. */
    public DocumentTab restore(ClosedTab closed) {
        Objects.requireNonNull(closed, "closed");
        int insertAt = Math.max(0, Math.min(closed.index(), tabs.size()));
        DocumentTab restored = insertTab(insertAt, closed.title(), null, closed.unsaved(), false);
        Object savedUserData = closedUserData.remove(closed);
        if (savedUserData != null) {
            restored.setUserData(savedUserData);
        }
        for (Consumer<DocumentTab> observer : List.copyOf(tabRestoredObservers)) {
            observer.accept(restored);
        }
        activeTab.set(restored);
        return restored;
    }

    /**
     * Close one tab.
     *
     * <p>When the tab being closed is the active one, the tab to its left takes over, or the one
     * to its right when it was the first. Leaving nothing active would blank the document area
     * while tabs are still open, which reads as a crash rather than as a closed file.
     */
    public void close(DocumentTab tab) {
        closeInternal(tab, true);
    }

    /** Closes a hosted tab during reparenting without triggering an undo toast. */
    void closeWithoutUndo(DocumentTab tab) {
        closeInternal(tab, false);
    }

    private void closeInternal(DocumentTab tab, boolean notifyUserClose) {
        int position = tabs.indexOf(tab);
        if (position < 0) {
            return;
        }

        boolean wasActive = activeTab.get() == tab;
        ClosedTab closed = new ClosedTab(
                tab.title(), position, tab.unsavedProperty().get(), wasActive);

        tabs.remove(position);
        strip.getChildren().remove(tab.region());
        tab.activeProperty().set(false);

        if (wasActive) {
            if (tabs.isEmpty()) {
                activeTab.set(null);
            } else {
                // The neighbour to the left, or the new first tab when the one closed was itself first.
                // Written out rather than folded into one expression: the three cases are easy to get
                // subtly wrong, and closing the LAST of three tabs is the one that catches a clever line.
                activeTab.set(tabs.get(position > 0 ? position - 1 : 0));
            }
        }

        if (notifyUserClose) {
            if (tab.content() == null) {
                if (tab.userData() != null) {
                    closedUserData.put(closed, tab.userData());
                }
                for (BiConsumer<DocumentTab, ClosedTab> observer : List.copyOf(tabClosedObservers)) {
                    observer.accept(tab, closed);
                }
                if (onTabClosed != null) {
                    onTabClosed.accept(closed);
                }
            } else if (onHostedTabClosed != null) {
                onHostedTabClosed.accept(tab);
            }
        }
    }

    private DocumentTab insertTab(
            int index, String title, Region content, boolean unsaved, boolean activate) {
        DocumentTab tab = new DocumentTab(title, content, this::close);
        tab.unsavedProperty().set(unsaved);
        tab.region().setOnMouseClicked(click -> activeTab.set(tab));
        tabs.add(index, tab);
        strip.getChildren().add(index, tab.region());
        if (activate) {
            activeTab.set(tab);
        }
        return tab;
    }
}
