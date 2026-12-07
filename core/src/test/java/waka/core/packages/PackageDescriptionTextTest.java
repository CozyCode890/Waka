package waka.core.packages;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Weka package descriptions are written in a little HTML; the UI must show plain text. */
class PackageDescriptionTextTest {

    @Test
    void lineBreakTagsBecomeNewlinesAndOtherTagsDisappear() {
        String html = "Binary- and multi-class alternating decision trees. For more information see: "
                + "<br/> <br/>Freund, Y., Mason, L.: The alternating decision tree learning algorithm."
                + "<br/><br/>See <a href=\"https://example.org\">the paper</a> &amp; notes.";

        assertEquals("Binary- and multi-class alternating decision trees. For more information see:\n\n"
                        + "Freund, Y., Mason, L.: The alternating decision tree learning algorithm.\n\n"
                        + "See the paper & notes.",
                WekaPackageService.plainText(html));
    }

    @Test
    void plainDescriptionsAreLeftAlone() {
        assertEquals("Text Filters for Analyzing Sentiment", WekaPackageService.plainText(
                "  Text Filters for Analyzing   Sentiment "));
        assertEquals("", WekaPackageService.plainText(null));
    }
}
