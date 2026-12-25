package app.blazium.editor;

import java.io.*;
import java.util.*;
import java.util.zip.*;

public final class ProjectArchive {
    public static final long LIMIT = 2L * 1024 * 1024 * 1024;
    private ProjectArchive() {}
    // Caller creates a private, empty, disposable directory. No external writes.
    public static File unpack(InputStream input, File root) throws IOException {
        if (!root.isDirectory() || root.list() == null || root.list().length != 0)
            throw new IOException("Import directory must be empty");
        String prefix = root.getCanonicalPath() + File.separator;
        Set<String> seen = new HashSet<>();
        File project = null;
        long total = 0;
        int count = 0;
        byte[] buf = new byte[65536];
        try (ZipInputStream z = new ZipInputStream(new BufferedInputStream(input))) {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                if (++count > 30000) throw new IOException("Too many archive entries");
                String n = e.getName();
                if (n.isEmpty() || n.startsWith("/") || n.indexOf(92) >= 0 || n.indexOf(0) >= 0 || n.matches("^[A-Za-z]:.*"))
                    throw new IOException("Invalid archive path");
                for (String part : n.split("/")) if (part.equals("..") || part.equals("."))
                    throw new IOException("Invalid archive traversal");
                File dest = new File(root, n);
                String canonical = dest.getCanonicalPath();
                if (!canonical.startsWith(prefix) || !seen.add(canonical)) throw new IOException("Invalid or duplicate path");
                if (e.isDirectory()) {
                    if (!dest.isDirectory() && !dest.mkdirs()) throw new IOException("Cannot create directory");
                } else {
                    File parent = dest.getParentFile();
                    if (!parent.isDirectory() && !parent.mkdirs()) throw new IOException("Cannot create parent");
                    if (dest.exists()) throw new IOException("Duplicate file");
                    try (OutputStream o = new BufferedOutputStream(new FileOutputStream(dest))) {
                        int k;
                        while ((k = z.read(buf)) != -1) {
                            total += k;
                            if (total > LIMIT) throw new IOException("Archive expands beyond 2 GiB");
                            o.write(buf, 0, k);
                        }
                    }
                    if (dest.getName().equals("project.godot")) {
                        if (project != null) throw new IOException("Multiple project.godot files");
                        project = parent;
                    }
                }
                z.closeEntry();
            }
        }
        if (project == null) throw new IOException("project.godot not found");
        return project;
    }
    public static void discard(File f) {
        File[] children = f.listFiles();
        if (children != null) for (File c : children) discard(c);
        f.delete();
    }
}
