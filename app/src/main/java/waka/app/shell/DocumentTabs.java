package waka.app.shell;

import java.util.ArrayList;
import java.util.List;

import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;

import waka.app.Geometry;

/**
 * S01-T15: the strip of open datasets across the top of the document area.
 *
 * <p>Several datasets open at once is the one thing PLAN says the Explorer cannot do at all, so
 * this strip is not decoration - it is the feature. D-012 makes one tab one dataset, and the six
 * Weka tasks live in a segmented bar INSIDE the active tab (S01-T16) rather than on the rail.
 *
 * <p>Opening and closing work in S01; what a tab contains does not. The scope fence for this stage
 * says the tabs open and close around a placeholder, and loading an actual ARFF is S03's job.
 */
public final class DocumentTabs {

    private final HBox strip = new HBox();
    private final List<DocumentTab> tabs = new ArrayList<>();

    private final ObjectProperty<DocumentTab> activeTab =
            new SimpleObjectProperty<>(this, "activeTab", null);

    DocumentTabs() {
        strip.getStyleClass().add("waka-document-tabs");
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
        DocumentTab tab = new DocumentTab(title);
        tab.region().setOnMouseClicked(click -> activeTab.set(tab));
        tabs.add(tab);
        strip.getChildren().add(tab.region());
        activeTab.set(tab);
        return tab;
    }

    /**
     * Close one tab.
     *
     * <p>When the tab being closed is the active one, the tab to its left takes over, or the one
     * to its right when it was the first. Leaving nothing active would blank the document area
     * while tabs are still open, which reads as a crash rather than as a closed file.
     */
    public void close(DocumentTab tab) {
        int position = tabs.indexOf(tab);
        if (position < 0) {
            return;
        }

        tabs.remove(position);
        strip.getChildren().remove(tab.region());
        tab.activeProperty().set(false);

        if (activeTab.get() != tab) {
            return;
        }
        if (tabs.isEmpty()) {
            activeTab.set(null);
            return;
        }
        // The neighbour to the left, or the new first tab when the one closed was itself first.
        // Written out rather than folded into one expression: the three cases are easy to get
        // subtly wrong, and closing the LAST of three tabs is the one that catches a clever line.
        activeTab.set(tabs.get(position > 0 ? position - 1 : 0));
    }
}
