package de.erethon.questsxl.content;

import de.erethon.questsxl.QuestsXL;
import net.minecraft.resources.Identifier;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;

import java.util.List;

/** Reusable mechanical validators that components opt into from their own descriptor. */
public final class ComponentValidators {

    private ComponentValidators() {
    }

    public static ContentValidator<ComponentNode> requireAny(List<String> parameters) {
        List<String> alternatives = List.copyOf(parameters);
        if (alternatives.size() < 2) {
            throw new IllegalArgumentException("A required parameter group needs at least two alternatives");
        }
        return (node, context, diagnostics) -> {
            if (alternatives.stream().anyMatch(node::hasMeaningfulParameter)) return;
            String choices = String.join(" or ", alternatives.stream().map(value -> "'" + value + "'").toList());
            diagnostics.accept(new ContentDiagnostic("QXL-MISSING-PARAMETER-ALTERNATIVE",
                    DiagnosticSeverity.ERROR,
                    "Missing required parameter for '" + node.type() + "': set " + choices + ".",
                    "Set one of the supported alternative parameters.", node.source().kind(), node.source().id(),
                    node.source().path(), node.path(), null, null, node.type(), null));
        };
    }

    public static ContentValidator<ComponentNode> requiredSymbol(String parameter, ContentKind kind,
                                                                  String displayName, String diagnosticCode) {
        return (node, context, diagnostics) -> {
            List<String> targets = node.parameterValues(parameter);
            for (int index = 0; index < targets.size(); index++) {
                String target = targets.get(index);
                if (!context.symbols().contains(kind, target)) {
                    String targetPath = node.path() + "." + parameter
                            + (targets.size() > 1 ? "[" + index + "]" : "");
                    diagnostics.accept(new ContentDiagnostic(diagnosticCode, DiagnosticSeverity.ERROR,
                            displayName + " " + target + " does not exist.",
                            "Create the referenced " + displayName.toLowerCase(java.util.Locale.ROOT)
                                    + " or select an existing one.",
                            node.source().kind(), node.source().id(), node.source().path(),
                            targetPath, null, null, node.type(), target));
                }
            }
        };
    }

    /** Silent while the region file is not part of what is compiled: then no region is known. */
    public static ContentValidator<ComponentNode> regionReference(String parameter) {
        return (node, context, diagnostics) -> {
            if (!context.symbols().symbols().containsKey(ContentKind.REGION)) return;
            for (String target : node.parameterValues(parameter)) {
                if (target.contains("%") || context.symbols().contains(ContentKind.REGION, target)) continue;
                diagnostics.accept(referenceDiagnostic(node, parameter, "QXL-UNKNOWN-REGION",
                        "Region " + target + " does not exist.", target));
            }
        };
    }

    public static ContentValidator<ComponentNode> enumList(String parameter, Class<? extends Enum<?>> enumType,
                                                            String displayName) {
        return (node, context, diagnostics) -> {
            String raw = node.parameter(parameter);
            if (raw == null || raw.isBlank() || raw.contains("%")) return;
            for (String entry : node.parameterValues(parameter)) {
                String candidate = entry.trim().replace('-', '_');
                if (candidate.isEmpty()) continue;
                boolean known = false;
                for (Enum<?> constant : enumType.getEnumConstants()) {
                    if (constant.name().equalsIgnoreCase(candidate)) {
                        known = true;
                        break;
                    }
                }
                if (!known) {
                    diagnostics.accept(new ContentDiagnostic("QXL-INVALID-ENUM", DiagnosticSeverity.ERROR,
                            "Invalid " + displayName.toLowerCase(java.util.Locale.ROOT) + ": " + candidate,
                            "Select a supported " + displayName.toLowerCase(java.util.Locale.ROOT) + ".",
                            node.source().kind(), node.source().id(), node.source().path(),
                            node.path() + "." + parameter, null, null, node.type(), candidate));
                }
            }
        };
    }

    public static ContentValidator<ComponentNode> itemReferences(String parameter, boolean commaSeparated) {
        return (node, context, diagnostics) -> {
            String raw = node.parameter(parameter);
            if (raw == null || raw.isBlank() || raw.contains("%")) return;
            var plugin = QuestsXL.get();
            if (plugin == null || !plugin.isHephaestusEnabled()) return;
            for (String entry : commaSeparated ? node.parameterValues(parameter) : List.of(raw)) {
                String candidate = entry.trim();
                try {
                    Identifier id = Identifier.parse(candidate);
                    if (plugin.getItemLibrary().get(id) != null) continue;
                    diagnostics.accept(referenceDiagnostic(node, parameter, "QXL-UNKNOWN-ITEM",
                            "Item " + candidate + " does not exist in the item library.", candidate));
                } catch (Exception exception) {
                    diagnostics.accept(referenceDiagnostic(node, parameter, "QXL-INVALID-ITEM-ID",
                            "Item " + candidate + " has invalid format.", candidate));
                }
            }
        };
    }

    public static ContentValidator<ComponentNode> minecraftAttribute(String parameter) {
        return (node, context, diagnostics) -> {
            String raw = node.parameter(parameter);
            if (raw == null || raw.isBlank() || raw.contains("%")) return;
            try {
                NamespacedKey key = raw.contains(":") ? NamespacedKey.fromString(raw)
                        : NamespacedKey.minecraft(raw.toLowerCase(java.util.Locale.ROOT));
                if (key != null && Registry.ATTRIBUTE.get(key) != null) return;
            } catch (RuntimeException unavailableRegistry) {
                return;
            }
            diagnostics.accept(referenceDiagnostic(node, parameter, "QXL-UNKNOWN-ATTRIBUTE",
                    "Invalid attribute: " + raw, raw));
        };
    }

    private static ContentDiagnostic referenceDiagnostic(ComponentNode node, String parameter, String code,
                                                         String message, String target) {
        return new ContentDiagnostic(code, DiagnosticSeverity.ERROR, message,
                "Correct the value or select an existing entry from Hermes.", node.source().kind(),
                node.source().id(), node.source().path(), node.path() + "." + parameter,
                null, null, node.type(), target);
    }
}
