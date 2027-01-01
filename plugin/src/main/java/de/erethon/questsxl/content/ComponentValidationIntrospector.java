package de.erethon.questsxl.content;

import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.livingworld.incident.RegionalRules;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Builds mechanical validators from the same component metadata used by Hermes documentation. */
public final class ComponentValidationIntrospector {

    private ComponentValidationIntrospector() {
    }

    public static List<ContentValidator<ComponentNode>> validators(Class<?> componentType) {
        return validators(componentType, List.of());
    }

    public static List<ContentValidator<ComponentNode>> validators(Class<?> componentType,
                                                                    Collection<List<String>> requiredParameterGroups) {
        List<ContentValidator<ComponentNode>> validators = new ArrayList<>();
        Set<String> groupedRequiredParameters = new HashSet<>();
        for (List<String> group : requiredParameterGroups) {
            groupedRequiredParameters.addAll(group);
            validators.add(ComponentValidators.requireAny(group));
        }
        for (Class<?> type = componentType; type != null && type != Object.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                QParamDoc parameter = field.getAnnotation(QParamDoc.class);
                if (parameter == null) continue;
                String name = parameter.name().isBlank() ? field.getName() : parameter.name();
                if (parameter.required() && !groupedRequiredParameters.contains(name)) {
                    validators.add(requiredParameter(name));
                    ContentKind referenceKind = referenceKind(name);
                    if (referenceKind != null) {
                        String displayName = referenceKind.name().toLowerCase(java.util.Locale.ROOT);
                        validators.add(ComponentValidators.requiredSymbol(name, referenceKind, displayName,
                                "QXL-UNRESOLVED-COMPONENT-REFERENCE"));
                    }
                }
                if (!parameter.catalog().isBlank()) validators.add(registeredAsset(name, parameter.catalog()));
                if (isNumeric(field.getType())) {
                    validators.add(literalNumber(name, field.getType()));
                    if (name.equalsIgnoreCase("duration")) validators.add(minimum(name, 0, true));
                    if (name.equalsIgnoreCase("range") || name.equalsIgnoreCase("radius")) {
                        validators.add(minimum(name, 0, false));
                    }
                }
                if (field.getType().isEnum()) validators.add(enumValue(name, field.getType()));
                if (field.getType().getName().equals("de.erethon.questsxl.common.script.QLocation")) {
                    validators.add(locationCoordinates(name));
                }
            }
        }
        return List.copyOf(validators);
    }

    private static ContentValidator<ComponentNode> registeredAsset(String parameter, String source) {
        return (node, context, diagnostics) -> {
            var provider = de.erethon.questsxl.common.doc.AuthoringAssets.sources().get(source);
            if (provider == null || !node.hasMeaningfulParameter(parameter)) return;
            Set<String> ids;
            try {
                ids = provider.get().stream().map(option -> option.id().toLowerCase(java.util.Locale.ROOT))
                        .collect(java.util.stream.Collectors.toSet());
            } catch (RuntimeException exception) {
                return;
            }
            for (String value : node.parameterValues(parameter)) {
                if (!value.contains("%") && !ids.contains(value.toLowerCase(java.util.Locale.ROOT))) {
                    diagnostics.accept(ContentDiagnostic.error("QXL-UNKNOWN-ASSET",
                            "Unknown " + source + " asset '" + value + "'.", node.source(), node.path() + "." + parameter));
                }
            }
        };
    }

    private static ContentValidator<ComponentNode> requiredParameter(String parameter) {
        return (node, context, diagnostics) -> {
            // A value that is there but empty, such as quest: "", loads like a missing one.
            if (node.hasMeaningfulParameter(parameter) || parameter.equals("location") && node.hasFlatCoordinates()) return;
            diagnostics.accept(new ContentDiagnostic("QXL-MISSING-PARAMETER", DiagnosticSeverity.ERROR,
                    "Missing required parameter '" + parameter + "' for '" + node.type() + "'.",
                    "Set the required '" + parameter + "' value.", node.source().kind(), node.source().id(),
                    node.source().path(), node.path() + "." + parameter, null, null, node.type(), null));
        };
    }

    private static ContentKind referenceKind(String parameter) {
        return switch (parameter.toLowerCase(java.util.Locale.ROOT)) {
            case "quest" -> ContentKind.QUEST;
            case "event" -> ContentKind.EVENT;
            case "dialogue" -> ContentKind.DIALOGUE;
            case "macro" -> ContentKind.MACRO;
            default -> null;
        };
    }

    private static boolean isNumeric(Class<?> type) {
        return type == byte.class || type == short.class || type == int.class || type == long.class
                || type == float.class || type == double.class || Number.class.isAssignableFrom(type);
    }

    /** Incident recipes get some of their values only when they start in a region. */
    private static boolean filledLater(ComponentNode node, String value) {
        return node.source().kind() == ContentKind.INCIDENTS && value.startsWith("{{") && value.endsWith("}}")
                && RegionalRules.VARIABLES.contains(value.substring(2, value.length() - 2).strip());
    }

    private static ContentValidator<ComponentNode> literalNumber(String parameter, Class<?> type) {
        return (node, context, diagnostics) -> {
            String value = node.parameter(parameter);
            if (value == null || value.isBlank() || value.contains("%") || filledLater(node, value)) return;
            try {
                if (type == byte.class || type == Byte.class) Byte.parseByte(value);
                else if (type == short.class || type == Short.class) Short.parseShort(value);
                else if (type == int.class || type == Integer.class) Integer.parseInt(value);
                else if (type == long.class || type == Long.class) Long.parseLong(value);
                else if (type == float.class || type == Float.class) Float.parseFloat(value);
                else Double.parseDouble(value);
            } catch (NumberFormatException exception) {
                diagnostics.accept(new ContentDiagnostic("QXL-INVALID-NUMBER", DiagnosticSeverity.ERROR,
                        "Parameter '" + parameter + "' for '" + node.type() + "' must be a number, but was '"
                                + value + "'.", "Enter a numeric value or a supported variable expression.",
                        node.source().kind(), node.source().id(), node.source().path(),
                        node.path() + "." + parameter, null, null, node.type(), null));
            }
        };
    }

    private static ContentValidator<ComponentNode> enumValue(String parameter, Class<?> enumType) {
        return (node, context, diagnostics) -> {
            String value = node.parameter(parameter);
            if (value == null || value.isBlank() || value.contains("%") || filledLater(node, value)) return;
            for (Object constant : enumType.getEnumConstants()) {
                if (((Enum<?>) constant).name().equalsIgnoreCase(value.replace('-', '_'))) return;
            }
            diagnostics.accept(new ContentDiagnostic("QXL-INVALID-ENUM", DiagnosticSeverity.ERROR,
                    "Unknown " + parameter + " '" + value + "' for '" + node.type() + "'.",
                    "Select one of the supported " + parameter + " values.", node.source().kind(),
                    node.source().id(), node.source().path(), node.path() + "." + parameter,
                    null, null, node.type(), null));
        };
    }

    private static ContentValidator<ComponentNode> minimum(String parameter, double minimum, boolean inclusive) {
        return (node, context, diagnostics) -> {
            String value = node.parameter(parameter);
            if (value == null || value.isBlank() || value.contains("%") || filledLater(node, value)) return;
            try {
                double number = Double.parseDouble(value);
                if (inclusive ? number >= minimum : number > minimum) return;
            } catch (NumberFormatException ignored) {
                return; // The numeric validator reports this with the more specific code.
            }
            diagnostics.accept(new ContentDiagnostic("QXL-NUMBER-OUT-OF-RANGE", DiagnosticSeverity.ERROR,
                    "Parameter '" + parameter + "' for '" + node.type() + "' must be "
                            + (inclusive ? "at least " : "greater than ") + minimum + ".",
                    "Increase the '" + parameter + "' value.", node.source().kind(), node.source().id(),
                    node.source().path(), node.path() + "." + parameter, null, null, node.type(), null));
        };
    }

    private static ContentValidator<ComponentNode> locationCoordinates(String parameter) {
        return (node, context, diagnostics) -> {
            if (!node.hasParameter(parameter) || node.hasLocationCoordinates(parameter)) return;
            diagnostics.accept(new ContentDiagnostic("QXL-INVALID-LOCATION", DiagnosticSeverity.ERROR,
                    "Location parameter '" + parameter + "' for '" + node.type() + "' requires a named ref or x, y, and z.",
                    "Set 'ref' or all three coordinates in the location section.", node.source().kind(), node.source().id(),
                    node.source().path(), node.path() + "." + parameter, null, null, node.type(), null));
        };
    }
}
