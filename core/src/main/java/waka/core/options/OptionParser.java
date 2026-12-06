package waka.core.options;

import java.beans.BeanInfo;
import java.beans.IntrospectionException;
import java.beans.Introspector;
import java.beans.PropertyDescriptor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import weka.core.Option;
import weka.core.OptionHandler;
import weka.core.OptionMetadata;
import weka.core.SelectedTag;
import weka.core.Tag;
import weka.core.Utils;
import weka.core.WekaPackageClassLoaderManager;

/**
 * Inspects a Weka {@link OptionHandler} and builds a pure Java {@link SchemeDescriptor}.
 *
 * <p>Combines four information sources in priority order: {@link SchemeOverrides} for key built-in
 * schemes, {@link OptionMetadata} annotations, JavaBeans {@link Introspector} properties (for types,
 * {@link SelectedTag} choices, and non-emitted default values), and flag/synopsis heuristics for
 * older handlers that expose only {@code listOptions()}.
 */
public final class OptionParser {

    private static final Pattern ANGLE_PLACEHOLDER = Pattern.compile("<([^>]+)>");
    private static final Pattern CHOICE_PAIR = Pattern.compile("([A-Za-z0-9_.-]+)\\s*=\\s*([^,;()\\n]+)");
    private static final Pattern INT_LITERAL = Pattern.compile("[-+]?\\d+");
    private static final Pattern DECIMAL_LITERAL =
            Pattern.compile("[-+]?(?:\\d+\\.\\d*(?:[eE][-+]?\\d+)?|\\d+[eE][-+]?\\d+)");

    private static final List<String> WEKA_COMPONENT_BASES = List.of(
            "weka.core.OptionHandler",
            "weka.classifiers.Classifier",
            "weka.classifiers.functions.supportVector.Kernel",
            "weka.filters.Filter",
            "weka.clusterers.Clusterer",
            "weka.associations.Associator",
            "weka.attributeSelection.ASEvaluation",
            "weka.attributeSelection.ASSearch",
            "weka.core.DistanceFunction",
            "weka.estimators.Estimator");

    private record BeanPropertyMeta(
            PropertyDescriptor descriptor,
            OptionMetadata metadata,
            String paramFlag) {
    }

    private record ParsedEntry(int sourceIndex, OptionSpec spec) {
    }

    private OptionParser() {
    }

    /**
     * Loads {@code className}, instantiates it via its public no-arg constructor, and parses its
     * options into a {@link SchemeDescriptor}.
     *
     * @throws NullPointerException if {@code className} is null
     * @throws IllegalArgumentException if the class cannot be loaded or instantiated
     */
    public static SchemeDescriptor parse(String className) {
        Objects.requireNonNull(className, "className");
        String trimmed = className.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("Scheme class name must not be blank");
        }
        Object instance = instantiateObject(trimmed);
        if (instance instanceof OptionHandler handler) {
            return parse(handler);
        }
        return buildNonOptionHandlerDescriptor(instance);
    }

    /**
     * Parses an already-instantiated Weka {@link OptionHandler} into a {@link SchemeDescriptor}.
     *
     * @throws NullPointerException if {@code handler} is null
     */
    public static SchemeDescriptor parse(OptionHandler handler) {
        Objects.requireNonNull(handler, "handler");
        Class<?> handlerClass = handler.getClass();
        String className = handlerClass.getName();

        List<Option> rawOptions = collectRawOptions(handler);
        Map<String, Integer> arityByFlag = new LinkedHashMap<>();
        for (Option option : rawOptions) {
            arityByFlag.put(OptionSpec.normalizeFlag(option.name()), option.numArguments() == 0 ? 0 : 1);
        }
        Map<String, String> cliDefaults = extractCliMap(handler.getOptions(), arityByFlag);

        List<BeanPropertyMeta> beanProps = inspectBeanProperties(handlerClass);
        Map<String, OptionMetadata> methodMetaByFlag = collectMetadataByFlag(handlerClass);

        List<ParsedEntry> entries = new ArrayList<>(rawOptions.size());
        for (int i = 0; i < rawOptions.size(); i++) {
            Option option = rawOptions.get(i);
            OptionSpec spec = buildOptionSpec(
                    className,
                    option,
                    i,
                    handler,
                    cliDefaults,
                    beanProps,
                    methodMetaByFlag);
            entries.add(new ParsedEntry(i, spec));
        }

        entries.sort(Comparator
                .comparingInt((ParsedEntry e) -> e.spec().order())
                .thenComparingInt(ParsedEntry::sourceIndex));

        List<OptionSpec> specs = entries.stream().map(ParsedEntry::spec).toList();
        SchemeOverrides.SchemeOverride schemeOverride = SchemeOverrides.findScheme(className).orElse(null);

        String displayName = schemeOverride != null && schemeOverride.displayName() != null
                ? schemeOverride.displayName()
                : simpleNameOf(className);
        String category = schemeOverride != null && schemeOverride.category() != null
                ? schemeOverride.category()
                : inferCategory(handlerClass);
        String summary = schemeOverride != null && schemeOverride.summary() != null
                ? schemeOverride.summary()
                : extractGlobalInfoSummary(handler);

        return new SchemeDescriptor(className, displayName, category, summary, specs);
    }

    static OptionHandler instantiateHandler(String className) {
        Object instance = instantiateObject(className);
        if (!(instance instanceof OptionHandler handler)) {
            throw new IllegalArgumentException(className + " does not implement weka.core.OptionHandler");
        }
        return handler;
    }

    static Class<?> loadClass(String className) throws ClassNotFoundException {
        try {
            return WekaPackageClassLoaderManager.forName(className);
        } catch (ClassNotFoundException | LinkageError ex) {
            return Class.forName(className);
        }
    }

    static Map<String, String> extractCliMap(String[] args, Map<String, Integer> arityByFlag) {
        Map<String, String> values = new LinkedHashMap<>();
        if (args == null) {
            return values;
        }
        int i = 0;
        while (i < args.length) {
            String token = args[i];
            if (token == null || token.isEmpty()) {
                i++;
                continue;
            }
            if ("--".equals(token)) {
                break;
            }
            if (!token.startsWith("-") || token.equals("-")) {
                i++;
                continue;
            }
            String flag = OptionSpec.normalizeFlag(token);
            Integer arity = arityByFlag.get(flag);
            if (arity == null) {
                i++;
                continue;
            }
            if (arity == 0) {
                values.put(flag, "true");
                i++;
            } else if (i + 1 < args.length) {
                values.put(flag, args[i + 1] == null ? "" : args[i + 1]);
                i += 2;
            } else {
                i++;
            }
        }
        return values;
    }

    static Optional<String> readBeanPropertyAsCliString(
            Class<?> handlerClass, Object instance, String flag, OptionSpec spec) {
        List<BeanPropertyMeta> beanProps = inspectBeanProperties(handlerClass);
        SchemeOverrides.OptionOverride override =
                SchemeOverrides.findOption(handlerClass.getName(), flag).orElse(null);
        BeanPropertyMeta matched = matchBeanProperty(flag, override, beanProps);
        if (matched == null) {
            return Optional.empty();
        }
        Object rawValue = readPropertyValue(matched.descriptor(), instance);
        if (rawValue == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(formatPropertyValue(rawValue, spec.kind(), spec.defaultValue()));
    }

    private static Object instantiateObject(String className) {
        try {
            Class<?> clazz = loadClass(className);
            return clazz.getDeclaredConstructor().newInstance();
        } catch (ClassNotFoundException ex) {
            throw new IllegalArgumentException("Unknown Weka scheme class: " + className, ex);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            throw new IllegalArgumentException(
                    "Failed to instantiate Weka scheme '" + className + "': " + ex.getMessage(), ex);
        }
    }

    private static SchemeDescriptor buildNonOptionHandlerDescriptor(Object instance) {
        Class<?> clazz = instance.getClass();
        String className = clazz.getName();
        SchemeOverrides.SchemeOverride schemeOverride = SchemeOverrides.findScheme(className).orElse(null);
        String displayName = schemeOverride != null && schemeOverride.displayName() != null
                ? schemeOverride.displayName()
                : simpleNameOf(className);
        String category = schemeOverride != null && schemeOverride.category() != null
                ? schemeOverride.category()
                : inferCategory(clazz);
        String summary = schemeOverride != null && schemeOverride.summary() != null
                ? schemeOverride.summary()
                : extractGlobalInfoSummary(instance);
        return new SchemeDescriptor(className, displayName, category, summary, List.of());
    }

    private static List<Option> collectRawOptions(OptionHandler handler) {
        List<Option> result = new ArrayList<>();
        Map<String, Boolean> seenFlags = new LinkedHashMap<>();
        Enumeration<?> enumeration = handler.listOptions();
        while (enumeration != null && enumeration.hasMoreElements()) {
            Object next = enumeration.nextElement();
            if (next instanceof Option option && option.name() != null && !option.name().isBlank()) {
                String normalized = OptionSpec.normalizeFlag(option.name());
                if (!seenFlags.containsKey(normalized)) {
                    seenFlags.put(normalized, Boolean.TRUE);
                    result.add(option);
                }
            }
        }
        return result;
    }

    private static OptionSpec buildOptionSpec(
            String className,
            Option option,
            int index,
            OptionHandler prototype,
            Map<String, String> cliDefaults,
            List<BeanPropertyMeta> beanProps,
            Map<String, OptionMetadata> methodMetaByFlag) {
        String flag = OptionSpec.normalizeFlag(option.name());
        SchemeOverrides.OptionOverride override = SchemeOverrides.findOption(className, flag).orElse(null);
        BeanPropertyMeta beanMeta = matchBeanProperty(flag, override, beanProps);
        OptionMetadata meta = beanMeta != null && beanMeta.metadata() != null
                ? beanMeta.metadata()
                : methodMetaByFlag.get(flag);

        String cliDefault = cliDefaults.get(flag);
        OptionKind kind = determineKind(option, meta, beanMeta, override, cliDefault, prototype);
        List<OptionChoice> choices = determineChoices(kind, option, beanMeta, override, prototype, cliDefault);
        String nestedBase = determineNestedBase(kind, beanMeta, override);
        String defaultValue = determineDefaultValue(kind, option, beanMeta, cliDefault, choices, prototype);

        String displayName = determineDisplayName(flag, option, meta, beanMeta, override);
        String description = determineDescription(option, meta, override);
        boolean advanced = override != null && override.advanced() != null
                ? override.advanced()
                : false;
        int order = determineOrder(index, meta, override);

        return new OptionSpec(
                flag,
                displayName,
                description,
                kind,
                defaultValue,
                choices,
                advanced,
                order,
                nestedBase);
    }

    private static OptionKind determineKind(
            Option option,
            OptionMetadata meta,
            BeanPropertyMeta beanMeta,
            SchemeOverrides.OptionOverride override,
            String cliDefault,
            OptionHandler prototype) {
        if (override != null && override.kind() != null) {
            return override.kind();
        }
        if (option.numArguments() == 0 || (meta != null && meta.commandLineParamIsFlag())) {
            return OptionKind.BOOLEAN;
        }
        if (beanMeta != null) {
            Class<?> propType = beanMeta.descriptor().getPropertyType();
            if (propType != null) {
                if (propType == int.class || propType == Integer.class
                        || propType == long.class || propType == Long.class) {
                    return OptionKind.INT;
                }
                if (propType == double.class || propType == Double.class
                        || propType == float.class || propType == Float.class) {
                    return OptionKind.DOUBLE;
                }
                if (SelectedTag.class.isAssignableFrom(propType)) {
                    return OptionKind.CHOICE;
                }
                if (isNestedComponentType(propType)) {
                    return OptionKind.NESTED_SCHEME;
                }
                if (propType == String.class) {
                    return OptionKind.STRING;
                }
                Object val = readPropertyValue(beanMeta.descriptor(), prototype);
                if (val instanceof OptionHandler) {
                    return OptionKind.NESTED_SCHEME;
                }
            }
        }
        return inferKindFromOptionText(option, cliDefault);
    }

    private static OptionKind inferKindFromOptionText(Option option, String cliDefault) {
        String synopsis = option.synopsis() == null ? "" : option.synopsis();
        String description = option.description() == null ? "" : option.description();
        String placeholder = extractPlaceholder(synopsis).toLowerCase(Locale.ROOT);
        String combined = (placeholder + " " + description).toLowerCase(Locale.ROOT);

        if (extractSynopsisChoices(synopsis, description).size() >= 2) {
            return OptionKind.CHOICE;
        }
        if (looksLikeNestedSchemeCli(cliDefault)) {
            return OptionKind.NESTED_SCHEME;
        }
        if (cliDefault != null && !cliDefault.isBlank()) {
            if (DECIMAL_LITERAL.matcher(cliDefault.trim()).matches()) {
                return OptionKind.DOUBLE;
            }
        }
        if (containsAny(combined,
                "double", "float", "real", "confidence", "percentage", "fraction",
                "ratio", "tolerance", "epsilon", "threshold", "weight", "gamma", "ridge", "variance")) {
            return OptionKind.DOUBLE;
        }
        if (containsAny(placeholder,
                "int", "integer", "num", "seed", "folds", "iterations", "depth", "bins", "slots")) {
            return OptionKind.INT;
        }
        if (cliDefault != null && INT_LITERAL.matcher(cliDefault.trim()).matches()
                && containsAny(description.toLowerCase(Locale.ROOT),
                        "number of", "random seed", "seed", "folds", "iterations", "depth", "slots", "bins")
                && !containsAny(combined, "index", "indices", "range", "batch", "string", "name")) {
            return OptionKind.INT;
        }
        if (containsAny(description.toLowerCase(Locale.ROOT),
                "number of", "integer", "random seed", "seed for", "folds")
                && !containsAny(combined, "index", "indices", "range", "string", "list", "name")) {
            return OptionKind.INT;
        }
        return OptionKind.STRING;
    }

    private static List<OptionChoice> determineChoices(
            OptionKind kind,
            Option option,
            BeanPropertyMeta beanMeta,
            SchemeOverrides.OptionOverride override,
            OptionHandler prototype,
            String cliDefault) {
        if (kind != OptionKind.CHOICE) {
            return List.of();
        }
        if (beanMeta != null
                && beanMeta.descriptor().getPropertyType() != null
                && SelectedTag.class.isAssignableFrom(beanMeta.descriptor().getPropertyType())) {
            Object raw = readPropertyValue(beanMeta.descriptor(), prototype);
            if (raw instanceof SelectedTag selectedTag) {
                Tag[] tags = selectedTag.getTags();
                if (tags != null && tags.length > 0) {
                    boolean numericDefault = cliDefault != null && INT_LITERAL.matcher(cliDefault).matches();
                    List<OptionChoice> tagChoices = new ArrayList<>(tags.length);
                    for (Tag tag : tags) {
                        String idStr = tag.getIDStr();
                        String value = (numericDefault || idStr == null || idStr.isBlank())
                                ? Integer.toString(tag.getID())
                                : idStr.trim();
                        String label = tag.getReadable() != null && !tag.getReadable().isBlank()
                                ? tag.getReadable().trim()
                                : value;
                        tagChoices.add(new OptionChoice(value, label));
                    }
                    return List.copyOf(tagChoices);
                }
            }
        }
        if (override != null && override.choices() != null && !override.choices().isEmpty()) {
            return override.choices();
        }
        String synopsis = option.synopsis() == null ? "" : option.synopsis();
        String description = option.description() == null ? "" : option.description();
        return extractSynopsisChoices(synopsis, description);
    }

    private static List<OptionChoice> extractSynopsisChoices(String synopsis, String description) {
        String placeholder = extractPlaceholder(synopsis);
        if (!placeholder.contains("|")) {
            return List.of();
        }
        String[] parts = placeholder.split("\\|");
        if (parts.length < 2 || parts.length > 12) {
            return List.of();
        }
        Map<String, String> labelsByValue = new HashMap<>();
        Matcher pairMatcher = CHOICE_PAIR.matcher(description);
        while (pairMatcher.find()) {
            labelsByValue.putIfAbsent(pairMatcher.group(1).trim(), pairMatcher.group(2).trim());
        }
        List<OptionChoice> choices = new ArrayList<>(parts.length);
        for (String part : parts) {
            String value = part.trim();
            if (value.isEmpty() || value.contains(" ")) {
                return List.of();
            }
            // Some synopses spell each choice as "value=label", e.g. Apriori "-T <0=confidence | 1=lift>".
            int equals = value.indexOf('=');
            if (equals > 0 && equals < value.length() - 1) {
                String inlineLabel = value.substring(equals + 1);
                value = value.substring(0, equals);
                labelsByValue.putIfAbsent(value, inlineLabel);
            }
            String label = labelsByValue.getOrDefault(value, value);
            choices.add(new OptionChoice(value, label));
        }
        return List.copyOf(choices);
    }

    private static String determineNestedBase(
            OptionKind kind, BeanPropertyMeta beanMeta, SchemeOverrides.OptionOverride override) {
        if (kind != OptionKind.NESTED_SCHEME) {
            return "";
        }
        if (override != null && override.nestedBaseClassName() != null
                && !override.nestedBaseClassName().isBlank()) {
            return override.nestedBaseClassName();
        }
        if (beanMeta != null && beanMeta.descriptor().getPropertyType() != null) {
            Class<?> propType = beanMeta.descriptor().getPropertyType();
            if (propType != Object.class) {
                return propType.getName();
            }
        }
        return OptionHandler.class.getName();
    }

    private static String determineDefaultValue(
            OptionKind kind,
            Option option,
            BeanPropertyMeta beanMeta,
            String cliDefault,
            List<OptionChoice> choices,
            OptionHandler prototype) {
        if (kind == OptionKind.BOOLEAN) {
            return cliDefault != null ? "true" : "false";
        }
        if (cliDefault != null) {
            return cliDefault;
        }
        if (beanMeta != null) {
            Object raw = readPropertyValue(beanMeta.descriptor(), prototype);
            if (raw != null) {
                String formatted = formatPropertyValue(raw, kind, "");
                if (formatted != null) {
                    return formatted;
                }
            }
        }
        if (kind == OptionKind.CHOICE && !choices.isEmpty()) {
            return choices.getFirst().value();
        }
        return "";
    }

    private static String formatPropertyValue(Object raw, OptionKind kind, String fallback) {
        if (raw == null) {
            return fallback;
        }
        if (raw instanceof SelectedTag selected) {
            Tag tag = selected.getSelectedTag();
            if (tag == null) {
                return fallback;
            }
            String idStr = tag.getIDStr();
            return (idStr == null || idStr.isBlank()) ? Integer.toString(tag.getID()) : idStr.trim();
        }
        if (kind == OptionKind.NESTED_SCHEME) {
            if (raw instanceof OptionHandler nested) {
                String[] nestedOpts = nested.getOptions();
                if (nestedOpts != null && nestedOpts.length > 0) {
                    String joined = Utils.joinOptions(nestedOpts);
                    return joined.isBlank()
                            ? nested.getClass().getName()
                            : nested.getClass().getName() + " " + joined;
                }
                return nested.getClass().getName();
            }
            return raw.getClass().getName();
        }
        return String.valueOf(raw);
    }

    private static String determineDisplayName(
            String flag,
            Option option,
            OptionMetadata meta,
            BeanPropertyMeta beanMeta,
            SchemeOverrides.OptionOverride override) {
        if (override != null && override.displayName() != null && !override.displayName().isBlank()) {
            return override.displayName();
        }
        if (meta != null && meta.displayName() != null && !meta.displayName().isBlank()) {
            return meta.displayName().trim();
        }
        if (beanMeta != null) {
            return humanizeIdentifier(beanMeta.descriptor().getName());
        }
        String placeholder = extractPlaceholder(option.synopsis() == null ? "" : option.synopsis());
        if (!placeholder.isBlank() && !placeholder.contains("|") && placeholder.length() <= 32) {
            String lower = placeholder.toLowerCase(Locale.ROOT);
            if (!lower.equals("int") && !lower.equals("double") && !lower.equals("string")
                    && !lower.equals("num")) {
                return capitalizeFirst(placeholder);
            }
        }
        if (flag.length() > 1) {
            return humanizeIdentifier(flag);
        }
        String firstSentence = firstClause(cleanOptionDescription(option.description()));
        if (!firstSentence.isBlank() && firstSentence.length() <= 40) {
            return firstSentence;
        }
        return "Option -" + flag;
    }

    private static String determineDescription(
            Option option, OptionMetadata meta, SchemeOverrides.OptionOverride override) {
        if (override != null && override.description() != null && !override.description().isBlank()) {
            return override.description();
        }
        if (meta != null && meta.description() != null && !meta.description().isBlank()) {
            return cleanWhitespace(meta.description());
        }
        return cleanOptionDescription(option.description());
    }

    private static int determineOrder(
            int index, OptionMetadata meta, SchemeOverrides.OptionOverride override) {
        if (override != null && override.order() != null) {
            return override.order();
        }
        if (meta != null && meta.displayOrder() >= 0 && meta.displayOrder() < 1000) {
            return meta.displayOrder();
        }
        return 100 + index;
    }

    private static List<BeanPropertyMeta> inspectBeanProperties(Class<?> handlerClass) {
        BeanInfo beanInfo;
        try {
            beanInfo = Introspector.getBeanInfo(handlerClass, Object.class);
        } catch (IntrospectionException ex) {
            try {
                beanInfo = Introspector.getBeanInfo(handlerClass, Introspector.IGNORE_ALL_BEANINFO);
            } catch (IntrospectionException fallbackEx) {
                return List.of();
            }
        }
        PropertyDescriptor[] descriptors = beanInfo.getPropertyDescriptors();
        if (descriptors == null) {
            return List.of();
        }
        List<BeanPropertyMeta> result = new ArrayList<>(descriptors.length);
        for (PropertyDescriptor pd : descriptors) {
            String name = pd.getName();
            if ("options".equals(name) || "capabilities".equals(name) || "revision".equals(name)
                    || "technicalInformation".equals(name) || "globalInfo".equals(name)) {
                continue;
            }
            OptionMetadata meta = findOptionMetadata(pd);
            String paramFlag = meta != null && !meta.commandLineParamName().isBlank()
                    ? OptionSpec.normalizeFlag(meta.commandLineParamName())
                    : "";
            result.add(new BeanPropertyMeta(pd, meta, paramFlag));
        }
        return result;
    }

    private static OptionMetadata findOptionMetadata(PropertyDescriptor pd) {
        Method read = pd.getReadMethod();
        if (read != null) {
            OptionMetadata meta = read.getAnnotation(OptionMetadata.class);
            if (meta != null) {
                return meta;
            }
        }
        Method write = pd.getWriteMethod();
        if (write != null) {
            return write.getAnnotation(OptionMetadata.class);
        }
        return null;
    }

    private static Map<String, OptionMetadata> collectMetadataByFlag(Class<?> handlerClass) {
        Map<String, OptionMetadata> byFlag = new HashMap<>();
        for (Method method : handlerClass.getMethods()) {
            OptionMetadata meta = method.getAnnotation(OptionMetadata.class);
            if (meta != null && !meta.commandLineParamName().isBlank()) {
                byFlag.putIfAbsent(OptionSpec.normalizeFlag(meta.commandLineParamName()), meta);
            }
        }
        return byFlag;
    }

    private static BeanPropertyMeta matchBeanProperty(
            String flag, SchemeOverrides.OptionOverride override, List<BeanPropertyMeta> beanProps) {
        if (override != null && override.beanPropertyName() != null) {
            for (BeanPropertyMeta meta : beanProps) {
                if (meta.descriptor().getName().equalsIgnoreCase(override.beanPropertyName())) {
                    return meta;
                }
            }
        }
        for (BeanPropertyMeta meta : beanProps) {
            if (!meta.paramFlag().isEmpty() && meta.paramFlag().equals(flag)) {
                return meta;
            }
        }
        String camel = kebabToCamel(flag);
        for (BeanPropertyMeta meta : beanProps) {
            if (meta.descriptor().getName().equalsIgnoreCase(camel)) {
                return meta;
            }
        }
        String compactFlag = flag.replace("-", "");
        for (BeanPropertyMeta meta : beanProps) {
            if (meta.descriptor().getName().equalsIgnoreCase(compactFlag)) {
                return meta;
            }
        }
        return null;
    }

    private static Object readPropertyValue(PropertyDescriptor pd, Object instance) {
        Method read = pd.getReadMethod();
        if (read == null || read.getParameterCount() != 0) {
            return null;
        }
        try {
            return read.invoke(instance);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return null;
        }
    }

    private static boolean isNestedComponentType(Class<?> propType) {
        if (propType.isPrimitive() || propType == String.class || Number.class.isAssignableFrom(propType)
                || Boolean.class == propType) {
            return false;
        }
        for (String baseName : WEKA_COMPONENT_BASES) {
            try {
                Class<?> base = loadClass(baseName);
                if (base.isAssignableFrom(propType)) {
                    return true;
                }
            } catch (ClassNotFoundException ignored) {
                // Keep checking remaining component interfaces.
            }
        }
        return false;
    }

    private static boolean looksLikeNestedSchemeCli(String cliDefault) {
        if (cliDefault == null || cliDefault.isBlank()) {
            return false;
        }
        try {
            String[] tokens = Utils.splitOptions(cliDefault);
            if (tokens.length == 0 || !tokens[0].contains(".")) {
                return false;
            }
            Class<?> clazz = loadClass(tokens[0]);
            return OptionHandler.class.isAssignableFrom(clazz);
        } catch (Exception ex) {
            return false;
        }
    }

    private static String inferCategory(Class<?> clazz) {
        for (String baseName : List.of(
                "weka.classifiers.Classifier",
                "weka.filters.Filter",
                "weka.clusterers.Clusterer",
                "weka.associations.Associator",
                "weka.attributeSelection.ASEvaluation",
                "weka.attributeSelection.ASSearch")) {
            try {
                Class<?> base = loadClass(baseName);
                if (base.isAssignableFrom(clazz)) {
                    return switch (baseName) {
                        case "weka.classifiers.Classifier" -> "Classifier";
                        case "weka.filters.Filter" -> "Filter";
                        case "weka.clusterers.Clusterer" -> "Clusterer";
                        case "weka.associations.Associator" -> "Associator";
                        case "weka.attributeSelection.ASEvaluation" -> "Attribute Evaluator";
                        case "weka.attributeSelection.ASSearch" -> "Attribute Search";
                        default -> "Scheme";
                    };
                }
            } catch (ClassNotFoundException ignored) {
                // Keep checking.
            }
        }
        return "Scheme";
    }

    private static String extractGlobalInfoSummary(Object instance) {
        try {
            Method globalInfo = instance.getClass().getMethod("globalInfo");
            if (globalInfo.getReturnType() == String.class) {
                String text = cleanWhitespace((String) globalInfo.invoke(instance));
                int period = text.indexOf(". ");
                return period > 0 ? text.substring(0, period + 1) : text;
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Optional Weka convention; custom OptionHandlers often omit globalInfo().
        }
        return "";
    }

    private static String extractPlaceholder(String synopsis) {
        Matcher matcher = ANGLE_PLACEHOLDER.matcher(synopsis);
        return matcher.find() ? matcher.group(1).trim() : "";
    }

    private static String cleanOptionDescription(String raw) {
        if (raw == null) {
            return "";
        }
        return cleanWhitespace(raw);
    }

    private static String cleanWhitespace(String raw) {
        return raw == null ? "" : raw.replaceAll("\\s+", " ").trim();
    }

    private static String firstClause(String text) {
        if (text.isEmpty()) {
            return "";
        }
        int dot = text.indexOf('.');
        return dot > 0 ? text.substring(0, dot).trim() : text;
    }

    private static String kebabToCamel(String flag) {
        StringBuilder out = new StringBuilder(flag.length());
        boolean upperNext = false;
        for (int i = 0; i < flag.length(); i++) {
            char c = flag.charAt(i);
            if (c == '-' || c == '_') {
                upperNext = true;
            } else if (upperNext) {
                out.append(Character.toUpperCase(c));
                upperNext = false;
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    private static String humanizeIdentifier(String name) {
        if (name == null || name.isBlank()) {
            return "";
        }
        StringBuilder out = new StringBuilder(name.length() + 4);
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c == '-' || c == '_') {
                out.append(' ');
            } else if (i > 0 && Character.isUpperCase(c) && Character.isLowerCase(name.charAt(i - 1))) {
                out.append(' ').append(Character.toLowerCase(c));
            } else {
                out.append(i == 0 ? Character.toUpperCase(c) : c);
            }
        }
        return out.toString().trim();
    }

    private static String capitalizeFirst(String text) {
        if (text.isEmpty()) {
            return text;
        }
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static boolean containsAny(String haystack, String... needles) {
        for (String needle : needles) {
            if (haystack.contains(needle)) {
                return true;
            }
        }
        return false;
    }

    private static String simpleNameOf(String fqcn) {
        int lastDot = fqcn.lastIndexOf('.');
        return lastDot >= 0 && lastDot + 1 < fqcn.length()
                ? fqcn.substring(lastDot + 1)
                : fqcn;
    }
}
