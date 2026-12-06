package waka.core.options;

/**
 * UI-independent value kinds supported by the options editor.
 *
 * <p>Every Weka option parsed from {@code listOptions()}, {@code @OptionMetadata}, or JavaBeans
 * properties maps to one of these kinds so {@code waka.app} never touches {@code weka.*} types.
 */
public enum OptionKind {
    /** Two-state CLI flag such as {@code -U} ({@code "true"} or {@code "false"}). */
    BOOLEAN,
    /** Whole-number argument such as {@code -M 2} or {@code -I 100}. */
    INT,
    /** Floating-point argument such as {@code -C 0.25} or {@code -M 99.0}. */
    DOUBLE,
    /** Free-form string or range expression such as {@code -R 1-3} or {@code -batch-size 100}. */
    STRING,
    /** Fixed set of allowed values derived from {@code SelectedTag} or synopsis alternatives. */
    CHOICE,
    /** Nested Weka component expressed as {@code "FQCN [options...]"} (e.g. {@code SMO -K}). */
    NESTED_SCHEME
}
