package de.erethon.questsxl.content;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

public final class AtomicContentRepository {
    private final ContentCompiler compiler;
    private final AtomicReference<ContentSnapshot> active = new AtomicReference<>();

    public AtomicContentRepository(ContentCompiler compiler) {
        this.compiler = compiler;
    }

    public ContentCompilation reload(List<ContentSource> sources) {
        ContentCompilation compilation = compiler.compile(sources);
        if (compilation.valid()) compilation.snapshot().ifPresent(active::set);
        return compilation;
    }

    public Optional<ContentSnapshot> active() {
        return Optional.ofNullable(active.get());
    }
}
