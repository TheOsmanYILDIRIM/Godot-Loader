package app.blazium.editor;
import java.io.*;
import java.nio.file.*;
import java.util.zip.*;
public class ProjectArchiveTest {
    private static byte[] zip(String... names) throws Exception {
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(ZipOutputStream out=new ZipOutputStream(bytes)){
            for(String name:names){out.putNextEntry(new ZipEntry(name));out.write(new byte[]{1,2,3});out.closeEntry();}
        }
        return bytes.toByteArray();
    }
    private static void reject(String... names)throws Exception{
        File root=Files.createTempDirectory("reject").toFile();boolean failed=false;
        try{ProjectArchive.unpack(new ByteArrayInputStream(zip(names)),root);}
        catch(IOException e){failed=true;}finally{ProjectArchive.discard(root);}
        if(!failed)throw new AssertionError("Expected rejection");
    }
    public static void main(String[] args)throws Exception{
        File root=Files.createTempDirectory("accept").toFile();
        try {
            File project=ProjectArchive.unpack(new ByteArrayInputStream(zip("HISAR/project.godot","HISAR/main.gd","HISAR/addons/x/libandroid.so")),root);
            if(!project.getName().equals("HISAR")||!new File(project,"addons/x/libandroid.so").isFile())throw new AssertionError("import");
        } finally {ProjectArchive.discard(root);}
        reject("../escape","project.godot");reject("/absolute","project.godot");reject("other.gd");reject("a/project.godot","b/project.godot");reject("a/../project.godot");reject("a\\project.godot");
        System.out.println("PROJECT_ARCHIVE_TEST_PASS");
    }
}
