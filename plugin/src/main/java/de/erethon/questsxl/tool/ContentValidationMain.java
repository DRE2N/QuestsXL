package de.erethon.questsxl.tool;

import com.google.gson.GsonBuilder;
import de.erethon.questsxl.content.ContentCompiler;
import de.erethon.questsxl.content.DiagnosticSeverity;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ContentValidationMain {
    private ContentValidationMain() {
    }

    public static void main(String[] args) throws Exception {
        Path contentDir = args.length == 0 ? Path.of(".") : Path.of(args[0]);
        Path jsonOutput = args.length > 1 ? Path.of(args[1]) : null;
        var result = new ContentCompiler().compileDirectory(contentDir);
        result.diagnostics().forEach(diagnostic -> System.out.printf("%s %s %s:%s %s%n",
                diagnostic.severity(), diagnostic.code(), diagnostic.source(), diagnostic.path(), diagnostic.message()));
        if (jsonOutput != null) {
            Path parent = jsonOutput.toAbsolutePath().getParent();
            if (parent != null) Files.createDirectories(parent);
            Files.writeString(jsonOutput, new GsonBuilder().setPrettyPrinting().create().toJson(result.diagnostics()),
                    StandardCharsets.UTF_8);
        }
        if (result.diagnostics().stream().anyMatch(d -> d.severity() == DiagnosticSeverity.ERROR)) {
            System.exit(1);
        }
    }
}
