package dev.dabmeupbro;

import java.io.IOException;
import java.nio.file.*;
import java.util.concurrent.TimeUnit;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.*;

/** Only the physical Fabric JAR selected by the local loader can be replaced. */
public final class UpdateInstaller {
    private static final String CACHE=".dabmeupbro", NEXT="next.jar.pending", BACKUP="previous.jar.bak";
    record Pending(Path target,String version,String before,String after) {}

    static Pending stage(Path mods,Path origin,String installed,UpdateWire info,byte[] jar) throws IOException {
        if (!UpdateWire.newer(info.version(),installed)) throw new IOException("Not an upgrade");
        Path root=mods.toRealPath();
        Path target=origin.toAbsolutePath().normalize();
        if (!root.equals(target.getParent().toRealPath()) || !target.getFileName().toString().endsWith(".jar"))
            throw new IOException("Not a local mods JAR");
        target=root.resolve(target.getFileName());
        byte[] old=read(target);
        UpdateWire.metadata(old,installed);
        info.verify(jar);
        Path cache=root.resolve(CACHE);
        if (!Files.exists(cache,NOFOLLOW_LINKS)) Files.createDirectory(cache);
        if (!Files.isDirectory(cache,NOFOLLOW_LINKS)) throw new IOException("Invalid update directory");
        write(cache.resolve(NEXT),jar);
        return new Pending(target,info.version(),UpdateWire.digest(old),info.hash());
    }
    private static byte[] read(Path file) throws IOException {
        if (!Files.isRegularFile(file,NOFOLLOW_LINKS) || Files.size(file)>UpdateWire.MAX_JAR)
            throw new IOException("Not an ordinary mod file");
        try (var stream=Files.newInputStream(file,NOFOLLOW_LINKS)) {
            byte[] data=stream.readNBytes(UpdateWire.MAX_JAR+1);
            if (data.length>UpdateWire.MAX_JAR) throw new IOException("Mod too large");
            return data;
        }
    }
    private static void write(Path target,byte[] bytes) throws IOException {
        Path part=Files.createTempFile(target.getParent(),"client-",".part");
        try {
            Files.write(part,bytes);
            Files.move(part,target,ATOMIC_MOVE,REPLACE_EXISTING);
        } finally { Files.deleteIfExists(part); }
    }
    private static byte[] checked(Pending p) throws IOException {
        Path cache=p.target.getParent().resolve(CACHE);
        if (!Files.isDirectory(cache,NOFOLLOW_LINKS)) throw new IOException("Invalid update directory");
        byte[] old=read(p.target);
        if (!UpdateWire.digest(old).equals(p.before) || !UpdateWire.digest(read(cache.resolve(NEXT))).equals(p.after))
            throw new IOException("Local files changed since download");
        return old;
    }
    static void finish(Pending p) throws IOException {
        Path root=p.target.getParent();
        write(root.resolve(CACHE).resolve(BACKUP),checked(p));
        if (System.getProperty("os.name","").startsWith("Windows")) {
            // Windows keeps the loaded JAR locked. Only run our *installed* copy, never the download.
            Path java=Path.of(System.getProperty("java.home"),"bin","java.exe");
            new ProcessBuilder(java.toString(),"-cp",Path.of(CACHE,BACKUP).toString(),UpdateInstaller.class.getName(),
                    Long.toString(ProcessHandle.current().pid()),p.target.getFileName().toString(),p.before,p.after)
                    .directory(root.toFile()).inheritIO().start();
        } else replace(p);
    }
    private static void replace(Pending p) throws IOException {
        checked(p);
        Path cache=p.target.getParent().resolve(CACHE);
        if (!UpdateWire.digest(read(cache.resolve(BACKUP))).equals(p.before)) throw new IOException("Missing backup");
        // Same filesystem, one atomic name change. Never delete the working JAR on failure.
        Files.move(cache.resolve(NEXT),p.target,ATOMIC_MOVE,REPLACE_EXISTING);
    }
    public static void main(String[] args) throws Exception {
        if (args.length!=4 || !args[1].endsWith(".jar") || !Path.of(args[1]).getFileName().toString().equals(args[1]))
            throw new IllegalArgumentException("Invalid update target");
        var parent=ProcessHandle.of(Long.parseLong(args[0]));
        if (parent.isPresent()) parent.get().onExit().get(30,TimeUnit.SECONDS);
        replace(new Pending(Path.of(args[1]).toAbsolutePath(),"",args[2],args[3]));
    }
}
