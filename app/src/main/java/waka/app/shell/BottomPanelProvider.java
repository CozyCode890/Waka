package waka.app.shell;

import waka.core.i18n.Strings;

/**
 * The four content tabs hosted inside {@link BottomPanel}.
 */
public enum BottomPanelProvider {

    WEKA_OUTPUT("bottomPanel.provider.wekaOutput"),
    TERMINAL("bottomPanel.provider.terminal"),
    PACKAGE_LOG("bottomPanel.provider.packageLog"),
    PROBLEMS("bottomPanel.provider.problems");

    private final String titleKey;

    BottomPanelProvider(String titleKey) {
        this.titleKey = titleKey;
    }

    /** Returns the localized tab title from {@link Strings}. */
    public String title() {
        return Strings.get(titleKey);
    }
}
