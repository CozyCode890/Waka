package waka.core;

/**
 * Static application, Weka dependency, and external reference metadata.
 *
 * <p>Always exposes the pinned Maven coordinate ({@link #WEKA_MAVEN_COORDINATE}) directly without
 * querying Weka's runtime version helper.
 */
public final class AppMetadata {

    public static final String APP_NAME = "Waka";
    public static final String APP_VERSION = "1.0.0";
    public static final String WEKA_MAVEN_COORDINATE = "weka-stable 3.8.7";
    public static final String WEKA_FULL_COORDINATE = "nz.ac.waikato.cms.weka:weka-stable:3.8.7";
    public static final String WEKA_URL = "https://ml.cms.waikato.ac.nz/weka/";
    public static final String GITHUB_REPO_URL = "https://github.com/CozyCode890/Waka";
    public static final String GITHUB_RELEASES_URL = "https://github.com/CozyCode890/Waka/releases";
    public static final String GITHUB_LATEST_RELEASE_API =
            "https://api.github.com/repos/CozyCode890/Waka/releases/latest";
    public static final String OFFICIAL_VIDEO_URL =
            "https://www.youtube.com/watch?v=pRpeEdMmmQ0";

    private AppMetadata() {
    }
}
