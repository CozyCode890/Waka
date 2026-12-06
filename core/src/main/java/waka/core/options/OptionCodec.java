package waka.core.options;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import weka.core.OptionHandler;
import weka.core.Utils;

/**
 * Two-way serializer and validator between {@link OptionsModel} and Weka CLI option strings.
 *
 * <p>Uses {@link Utils#splitOptions(String)}, {@link Utils#joinOptions(String[])}, and Weka's own
 * {@link OptionHandler#setOptions(String[])} / {@link OptionHandler#getOptions()} so generated
 * option strings match Explorer formatting, quoting, flag order, and conditional flags.
 */
public final class OptionCodec {

    private OptionCodec() {
    }

    /**
     * Encodes {@code model} into a Weka CLI option string.
     *
     * <p>When the model's current options form a valid Weka configuration, this method applies them
     * to a fresh {@link OptionHandler} and formats {@link OptionHandler#getOptions()} with
     * {@link Utils#joinOptions(String[])} so the output matches Explorer byte-for-byte. If the
     * model is temporarily invalid mid-edit, it falls back to joining the raw non-default tokens.
     *
     * @throws NullPointerException if {@code model} is null
     */
    public static String toOptionString(OptionsModel model) {
        Objects.requireNonNull(model, "model");
        List<String> rawArgs = buildRawArguments(model);
        try {
            OptionHandler handler = OptionParser.instantiateHandler(model.scheme().className());
            handler.setOptions(rawArgs.toArray(String[]::new));
            return Utils.joinOptions(handler.getOptions());
        } catch (Exception ex) {
            return Utils.joinOptions(rawArgs.toArray(String[]::new));
        }
    }

    /**
     * Encodes {@code model} strictly, throwing an {@link IllegalArgumentException} if any option or
     * nested scheme string fails validation.
     *
     * @throws NullPointerException if {@code model} is null
     * @throws IllegalArgumentException if validation or Weka {@code setOptions} fails
     */
    public static String toCanonicalOptionString(OptionsModel model) {
        Objects.requireNonNull(model, "model");
        Optional<String> error = validate(model);
        if (error.isPresent()) {
            throw new IllegalArgumentException(error.get());
        }
        List<String> rawArgs = buildRawArguments(model);
        try {
            OptionHandler handler = OptionParser.instantiateHandler(model.scheme().className());
            handler.setOptions(rawArgs.toArray(String[]::new));
            return Utils.joinOptions(handler.getOptions());
        } catch (Exception ex) {
            throw new IllegalArgumentException(cleanErrorMessage(ex), ex);
        }
    }

    /**
     * Parses {@code cli}, validates every flag and nested scheme against {@code model}'s scheme,
     * and atomically updates {@code model} on success.
     *
     * @return {@link Optional#empty()} when valid and applied, or a clear error message leaving
     *     {@code model} unchanged
     */
    public static Optional<String> applyOptionString(OptionsModel model, String cli) {
        Objects.requireNonNull(model, "model");
        Objects.requireNonNull(cli, "cli");

        String trimmed = cli.trim();
        String[] tokens;
        if (trimmed.isEmpty()) {
            tokens = new String[0];
        } else {
            try {
                tokens = Utils.splitOptions(trimmed);
            } catch (Exception ex) {
                return Optional.of("Invalid option syntax: " + cleanErrorMessage(ex));
            }
        }

        SchemeDescriptor scheme = model.scheme();
        Map<String, OptionSpec> specsByFlag = indexSpecsByFlag(scheme);
        Optional<String> tokenError = prevalidateTokens(tokens, specsByFlag);
        if (tokenError.isPresent()) {
            return tokenError;
        }

        OptionHandler handler = OptionParser.instantiateHandler(scheme.className());
        try {
            handler.setOptions(Arrays.copyOf(tokens, tokens.length));
        } catch (Exception ex) {
            return Optional.of(cleanErrorMessage(ex));
        }

        Map<String, String> updatedValues = extractUpdatedValues(scheme, handler);
        model.replaceValues(updatedValues);
        return Optional.empty();
    }

    /**
     * Validates every current option value in {@code model}, including nested scheme instantiation
     * and Weka's own {@code setOptions} cross-option checks.
     */
    public static Optional<String> validate(OptionsModel model) {
        Objects.requireNonNull(model, "model");
        for (OptionSpec spec : model.scheme().options()) {
            Optional<String> fieldError = validateOption(spec, model.valueOf(spec.flag()));
            if (fieldError.isPresent()) {
                return fieldError;
            }
        }
        List<String> rawArgs = buildRawArguments(model);
        try {
            OptionHandler handler = OptionParser.instantiateHandler(model.scheme().className());
            handler.setOptions(rawArgs.toArray(String[]::new));
            return Optional.empty();
        } catch (Exception ex) {
            return Optional.of(cleanErrorMessage(ex));
        }
    }

    /**
     * Validates a single option value against {@code spec}.
     *
     * <p>For {@link OptionKind#NESTED_SCHEME}, this splits the string with
     * {@link Utils#splitOptions(String)} and attempts to instantiate and configure the target Weka
     * object via {@link Utils#forName(Class, String, String[])}.
     */
    public static Optional<String> validateOption(OptionSpec spec, String value) {
        Objects.requireNonNull(spec, "spec");
        Objects.requireNonNull(value, "value");
        String trimmed = value.trim();

        return switch (spec.kind()) {
            case BOOLEAN -> {
                if ("true".equalsIgnoreCase(trimmed) || "false".equalsIgnoreCase(trimmed)) {
                    yield Optional.empty();
                }
                yield Optional.of(
                        "Option " + spec.cliFlag() + " expects true or false, got '" + value + "'");
            }
            case INT -> {
                if (trimmed.isEmpty()) {
                    yield spec.defaultValue().isEmpty()
                            ? Optional.empty()
                            : Optional.of("Option " + spec.cliFlag() + " requires an integer value");
                }
                try {
                    Integer.parseInt(trimmed);
                    yield Optional.empty();
                } catch (NumberFormatException ex) {
                    yield Optional.of(
                            "Option " + spec.cliFlag() + " expects an integer, got '" + value + "'");
                }
            }
            case DOUBLE -> {
                if (trimmed.isEmpty()) {
                    yield spec.defaultValue().isEmpty()
                            ? Optional.empty()
                            : Optional.of("Option " + spec.cliFlag() + " requires a decimal value");
                }
                try {
                    double parsed = Double.parseDouble(trimmed);
                    if (!Double.isFinite(parsed)) {
                        yield Optional.of(
                                "Option " + spec.cliFlag() + " must be a finite number");
                    }
                    yield Optional.empty();
                } catch (NumberFormatException ex) {
                    yield Optional.of(
                            "Option " + spec.cliFlag() + " expects a decimal number, got '" + value + "'");
                }
            }
            case CHOICE -> {
                if (spec.choices().isEmpty()) {
                    yield Optional.empty();
                }
                boolean matches = spec.choices().stream().anyMatch(c -> c.value().equals(trimmed));
                if (matches) {
                    yield Optional.empty();
                }
                String allowed = String.join(", ",
                        spec.choices().stream().map(OptionChoice::value).toList());
                yield Optional.of("Invalid choice '" + value + "' for option "
                        + spec.cliFlag() + " (expected one of: " + allowed + ")");
            }
            case NESTED_SCHEME -> validateNestedScheme(spec, trimmed);
            case STRING -> Optional.empty();
        };
    }

    /** Splits a quoted Weka option string using {@link Utils#splitOptions(String)}. */
    public static String[] splitOptions(String cli) {
        Objects.requireNonNull(cli, "cli");
        String trimmed = cli.trim();
        if (trimmed.isEmpty()) {
            return new String[0];
        }
        try {
            return Utils.splitOptions(trimmed);
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid option syntax: " + cleanErrorMessage(ex), ex);
        }
    }

    /** Joins CLI option tokens using {@link Utils#joinOptions(String[])}. */
    public static String joinOptions(List<String> args) {
        Objects.requireNonNull(args, "args");
        return Utils.joinOptions(args.toArray(String[]::new));
    }

    private static Optional<String> validateNestedScheme(OptionSpec spec, String trimmed) {
        if (trimmed.isEmpty()) {
            return Optional.of(
                    "Option " + spec.cliFlag() + " requires a Weka class name and options");
        }
        String[] tokens;
        try {
            tokens = Utils.splitOptions(trimmed);
        } catch (Exception ex) {
            return Optional.of(
                    "Invalid syntax in nested option " + spec.cliFlag() + ": " + cleanErrorMessage(ex));
        }
        if (tokens.length == 0 || tokens[0].isBlank()) {
            return Optional.of(
                    "Option " + spec.cliFlag() + " requires a Weka class name");
        }

        String fqcn = tokens[0].trim();
        String[] subArgs = Arrays.copyOfRange(tokens, 1, tokens.length);
        Class<?> expectedBase = resolveExpectedBase(spec);
        try {
            Utils.forName(expectedBase, fqcn, subArgs);
            return Optional.empty();
        } catch (Exception ex) {
            return Optional.of(formatNestedError(spec, expectedBase, fqcn, ex));
        }
    }

    private static Class<?> resolveExpectedBase(OptionSpec spec) {
        String baseName = spec.nestedBaseClassName();
        if (baseName != null && !baseName.isBlank()) {
            try {
                return OptionParser.loadClass(baseName);
            } catch (ClassNotFoundException ignored) {
                // Fall back to OptionHandler if a custom class name could not be resolved.
            }
        }
        return OptionHandler.class;
    }

    private static String formatNestedError(
            OptionSpec spec, Class<?> expectedBase, String fqcn, Exception ex) {
        String detail = cleanErrorMessage(ex);
        String lower = detail.toLowerCase(java.util.Locale.ROOT);
        if (ex instanceof ClassNotFoundException
                || lower.contains("can't find class")
                || lower.contains("class not found")) {
            return "Unknown class '" + fqcn + "' for nested option " + spec.cliFlag();
        }
        if (ex instanceof ClassCastException
                || lower.contains("not assignable")
                || lower.contains("not a ")) {
            return "Class '" + fqcn + "' is not compatible with "
                    + expectedBase.getSimpleName() + " for option " + spec.cliFlag();
        }
        return "Invalid nested option " + spec.cliFlag() + " (" + fqcn + "): " + detail;
    }

    private static Optional<String> prevalidateTokens(
            String[] tokens, Map<String, OptionSpec> specsByFlag) {
        int i = 0;
        while (i < tokens.length) {
            String token = tokens[i];
            if (token == null || token.isEmpty()) {
                i++;
                continue;
            }
            if ("--".equals(token)) {
                break;
            }
            if (!token.startsWith("-") || "-".equals(token)) {
                return Optional.of(
                        "Unexpected argument '" + token + "' (expected a flag starting with '-')");
            }
            String flag = OptionSpec.normalizeFlag(token);
            OptionSpec spec = specsByFlag.get(flag);
            if (spec == null) {
                // Unknown flag: skip an optional following value token so Weka's setOptions
                // produces the authoritative illegal-option error (or accepts hidden flags).
                i++;
                if (i < tokens.length && tokens[i] != null && !tokens[i].startsWith("-")) {
                    i++;
                }
                continue;
            }
            if (spec.kind() == OptionKind.BOOLEAN) {
                i++;
                continue;
            }
            if (i + 1 >= tokens.length) {
                return Optional.of("Option " + spec.cliFlag() + " requires a value");
            }
            String val = tokens[i + 1] == null ? "" : tokens[i + 1];
            Optional<String> err = validateOption(spec, val);
            if (err.isPresent()) {
                return err;
            }
            i += 2;
        }
        return Optional.empty();
    }

    private static List<String> buildRawArguments(OptionsModel model) {
        List<String> rawArgs = new ArrayList<>();
        for (OptionSpec spec : model.scheme().options()) {
            String current = model.valueOf(spec.flag());
            if (spec.kind() == OptionKind.BOOLEAN) {
                if ("true".equalsIgnoreCase(current)) {
                    rawArgs.add(spec.cliFlag());
                }
            } else if (!Objects.equals(current, spec.defaultValue())) {
                rawArgs.add(spec.cliFlag());
                rawArgs.add(current);
            }
        }
        return rawArgs;
    }

    private static Map<String, String> extractUpdatedValues(
            SchemeDescriptor scheme, OptionHandler handler) {
        Map<String, Integer> arityByFlag = new LinkedHashMap<>();
        for (OptionSpec spec : scheme.options()) {
            arityByFlag.put(spec.flag(), spec.kind() == OptionKind.BOOLEAN ? 0 : 1);
        }
        Map<String, String> effectiveCli =
                OptionParser.extractCliMap(handler.getOptions(), arityByFlag);

        Map<String, String> updated = new LinkedHashMap<>();
        for (OptionSpec spec : scheme.options()) {
            String flag = spec.flag();
            if (spec.kind() == OptionKind.BOOLEAN) {
                updated.put(flag, effectiveCli.containsKey(flag) ? "true" : "false");
            } else if (effectiveCli.containsKey(flag)) {
                updated.put(flag, effectiveCli.get(flag));
            } else {
                String fromBean = OptionParser
                        .readBeanPropertyAsCliString(handler.getClass(), handler, flag, spec)
                        .orElse(spec.defaultValue());
                updated.put(flag, fromBean);
            }
        }
        return updated;
    }

    private static Map<String, OptionSpec> indexSpecsByFlag(SchemeDescriptor scheme) {
        Map<String, OptionSpec> map = new LinkedHashMap<>();
        for (OptionSpec spec : scheme.options()) {
            map.put(spec.flag(), spec);
        }
        return map;
    }

    private static String cleanErrorMessage(Throwable ex) {
        String msg = ex.getMessage();
        if (msg == null || msg.isBlank()) {
            return ex.getClass().getSimpleName();
        }
        return msg.trim();
    }
}
