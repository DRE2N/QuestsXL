package de.erethon.questsxl.content;

import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;

import java.io.StringReader;
import java.util.HashMap;
import java.util.Map;

final class SourceMarks {
    private final Map<String, Node> nodes = new HashMap<>();

    SourceMarks(String yaml) {
        visit(new Yaml().compose(new StringReader(yaml)), "");
    }

    private void visit(Node node, String path) {
        if (node == null || path.length() > 4096 || nodes.size() > 10000 || nodes.putIfAbsent(path, node) != null) return;
        if (node instanceof MappingNode mapping) {
            for (var pair : mapping.getValue()) {
                if (pair.getKeyNode() instanceof ScalarNode key) visit(pair.getValueNode(), child(path, key.getValue()));
            }
        } else if (node instanceof SequenceNode sequence) {
            for (int index = 0; index < sequence.getValue().size(); index++) {
                Node item = sequence.getValue().get(index);
                String identity = null;
                if (item instanceof MappingNode mapping) {
                    String field = path.endsWith("stages") ? "id" : "key";
                    for (var pair : mapping.getValue()) {
                        if (pair.getKeyNode() instanceof ScalarNode key && field.equals(key.getValue())
                                && pair.getValueNode() instanceof ScalarNode value) identity = value.getValue();
                    }
                }
                visit(item, identity == null ? path + "@" + index : child(path, identity));
            }
        }
    }

    private static String child(String path, String key) {
        return path.isEmpty() ? key : path + "." + key;
    }

    ContentDiagnostic locate(ContentDiagnostic diagnostic) {
        if (diagnostic.line() != null || diagnostic.path() == null) return diagnostic;
        String path = diagnostic.path().replaceAll("\\[(\\d+)]", "@$1");
        Node node = nodes.get(path);
        while (node == null && path.contains(".")) {
            int lastDot = path.lastIndexOf('.');
            int expansion = path.indexOf("--", lastDot + 1);
            path = path.substring(0, expansion < 0 ? lastDot : expansion);
            node = nodes.get(path);
        }
        if (node == null || node.getStartMark() == null) return diagnostic;
        var mark = node.getStartMark();
        return new ContentDiagnostic(diagnostic.code(), diagnostic.severity(), diagnostic.message(), diagnostic.hint(),
                diagnostic.contentType(), diagnostic.contentId(), diagnostic.source(), diagnostic.path(),
                mark.getLine() + 1, mark.getColumn() + 1, diagnostic.componentType(), diagnostic.referenceTarget());
    }
}
