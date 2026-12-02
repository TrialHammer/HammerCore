package ink.ziip.hammer.hammercore.manager;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFileAttributeView;
import java.util.Arrays;

/** Shared configuration file I/O. Use the workspace sync tool when changing this class. */
final class ConfigDisk {
    private ConfigDisk() {
    }

    static Snapshot read(Path file) throws IOException {
        // Migrate a configured symlink's target without replacing the link itself.
        Path path = (Files.isSymbolicLink(file) ? file.toRealPath() : file).toAbsolutePath();
        if (Files.notExists(path)) return new Snapshot(path, null);
        return new Snapshot(path, readRegularFile(path));
    }

    private static byte[] readRegularFile(Path path) throws IOException {
        if (!Files.isRegularFile(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException(path.getFileName() + " is not a regular configuration file");
        }
        return Files.readAllBytes(path);
    }

    static String utf8(byte[] contents) throws IOException {
        return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(contents)).toString();
    }

    private static void writeAndSync(Path path, byte[] bytes) throws IOException {
        Files.write(path, bytes);
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.WRITE)) {
            channel.force(true);
        }
    }

    record Snapshot(Path path, byte[] original) {
        boolean exists() {
            return original != null;
        }

        /** Installs a validated candidate. Returns the backup path if an existing file was upgraded. */
        Path save(byte[] replacement, String backupSuffix) throws IOException {
            if (replacement == null || Arrays.equals(original, replacement)) return null;
            Path directory = path.getParent();
            Files.createDirectories(directory);
            Path staged = Files.createTempFile(directory, "." + path.getFileName() + "-", ".tmp");
            try {
                writeAndSync(staged, replacement);
                if (!exists()) {
                    // Do not overwrite a file the operator created after the read.
                    Files.move(staged, path);
                    return null;
                }
                if (!Arrays.equals(original, readRegularFile(path))) {
                    throw new IOException(path.getFileName() + " changed while reloading");
                }
                if (Files.getFileAttributeView(path, PosixFileAttributeView.class) != null) {
                    Files.setPosixFilePermissions(staged, Files.getPosixFilePermissions(path));
                }
                Path backup = null;
                if (backupSuffix != null) {
                    backup = Files.createTempFile(directory, path.getFileName() + backupSuffix + "-", ".bak");
                    try {
                        writeAndSync(backup, original);
                    } catch (IOException e) {
                        Files.deleteIfExists(backup);
                        throw e;
                    }
                }
                try {
                    if (!Arrays.equals(original, readRegularFile(path))) {
                        throw new IOException(path.getFileName() + " changed while reloading");
                    }
                    Files.move(staged, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException ignored) {
                    Files.move(staged, path, StandardCopyOption.REPLACE_EXISTING);
                }
                return backup;
            } finally {
                Files.deleteIfExists(staged);
            }
        }
    }
}
