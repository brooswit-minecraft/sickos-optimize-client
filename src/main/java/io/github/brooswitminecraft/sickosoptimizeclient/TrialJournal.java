package io.github.brooswitminecraft.sickosoptimizeclient;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.Properties;

/** One pending persisted vanilla trial. Never rewrite a user's independently changed value. */
final class TrialJournal {
    record Pending(String key, String before, String after) {}
    private final Path path;
    TrialJournal(Path path) { this.path = path; }
    Pending read() throws IOException {
        if (Files.notExists(path)) return null;
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) > 4096) throw new IOException("Invalid optimizer journal");
        Properties p = new Properties();
        try (var in = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) { p.load(in); }
        String key = p.getProperty("key"), before = p.getProperty("before"), after = p.getProperty("after");
        if (key == null || before == null || after == null || key.length() > 64 || before.length() > 64 || after.length() > 64 || before.equals(after)) throw new IOException("Invalid optimizer journal");
        return new Pending(key, before, after);
    }
    void write(Pending p) throws IOException {
        Files.createDirectories(path.getParent());
        Path tmp = Files.createTempFile(path.getParent(), "optimizer-pending-", ".tmp");
        try {
            Properties props = new Properties(); props.setProperty("key", p.key); props.setProperty("before", p.before); props.setProperty("after", p.after);
            try (var out = Files.newOutputStream(tmp, StandardOpenOption.TRUNCATE_EXISTING)) { props.store(out, "Sickos pending reversible graphics trial"); }
            try (var ch = FileChannel.open(tmp, StandardOpenOption.WRITE)) { ch.force(true); }
            Files.move(tmp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(tmp); }
    }
    void clear() throws IOException { Files.deleteIfExists(path); }
}
