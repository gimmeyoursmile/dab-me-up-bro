package dev.dabmeupbro;

import java.io.*;
import java.net.URI;
import java.nio.file.*;
import java.security.GeneralSecurityException;
import java.util.*;
import java.util.zip.*;

final class UpdateChecks {
    interface Check { void run() throws Exception; }
    private static void rejected(Check check) throws Exception {
        try { check.run(); throw new AssertionError("Unexpectedly accepted update"); }
        catch (IOException | GeneralSecurityException expected) {}
    }
    public static void main(String[] args) throws Exception {
        assert UpdateWire.newer("3.10.0","3.9.9") && UpdateWire.newer("4.0.0","3.99.1");
        for (String bad:List.of("3.4.9","3.5.0","03.6.0","4.0.0-beta","v4.0.0","4.0.0/other.jar"))
            assert !UpdateWire.newer(bad,"3.5.0");
        String json="""
                {"tag_name":"v3.10.0","draft":false,"prerelease":false,"assets":[
                  {"name":"DabMeUpBro-paper-26.3-3.10.0.jar","id":2},
                  {"name":"DabMeUpBro-26.3-3.10.0.zip","id":3,"state":"uploaded","size":310000,"digest":null}]}
                """;
        assert ClientReleases.select(json.getBytes(),"3.9.0").id()==3;
        assert ClientReleases.select(json.getBytes(),"3.10.1")==null;
        for (String skip:List.of(json.replace("false","true"),json.replace("26.3","26.4"),
                json.replace("310000","99000000"),json.replace("uploaded","starter")))
            assert ClientReleases.select(skip.getBytes(),"3.9.0")==null;
        assert ClientReleases.assetHost(URI.create("https://release-assets.githubusercontent.com/example"));
        assert !ClientReleases.assetHost(URI.create("http://github.com/a"));
        assert !ClientReleases.assetHost(URI.create("https://github.com.example.org/a"));
        var in=ClientReleases.class.getResourceAsStream("client.zip");
        if (in==null) {
            assert args.length==0;
            System.out.println("OK: stable version and release selection (unsigned developer build)");
            return;
        }
        var release=ClientReleases.unpack(in,null);
        var info=UpdateWire.authenticate(release.offer());
        assert Arrays.equals(release.jar(),Files.readAllBytes(Path.of(args[0])));
        rejected(()->ClientReleases.unpack(ClientReleases.class.getResourceAsStream("client.zip"),"0.0.1"));
        var changed=release.offer().clone();
        changed[changed.length-20]=(byte)(changed[changed.length-20]=='A' ? 'B' : 'A');
        rejected(()->UpdateWire.authenticate(changed));
        rejected(()->UpdateWire.authenticate(Arrays.copyOf(changed,UpdateWire.MAX_OFFER+1)));
        var transfer=new UpdateWire.Transfer(info);
        byte[] first=UpdateWire.chunk(release.jar(),0);
        transfer.append(first);
        assert transfer.completed()==null;
        rejected(()->transfer.append(first));
        rejected(()->transfer.append(new byte[0]));
        for (int i=UpdateWire.CHUNK;i<info.size();i+=UpdateWire.CHUNK) {
            byte[] chunk=UpdateWire.chunk(release.jar(),i);
            assert chunk.length<=Wire.MAX_BYTES;
            transfer.append(chunk);
        }
        byte[] received=transfer.completed();
        assert Arrays.equals(received,release.jar());
        info.verify(received);
        var broken=received.clone();
        broken[broken.length/2]^=1;
        rejected(()->info.verify(broken));
        testFiles(info,received);
        System.out.println("OK: GitHub asset selection, publisher signature, chunk integrity and safe staging");
    }

    private static void testFiles(UpdateWire info,byte[] jar) throws Exception {
        Path root=Files.createTempDirectory("dab update ");
        try {
            var mods=Files.createDirectory(root.resolve("mods"));
            var active=mods.resolve("Local pack.jar");
            try (var out=new ZipOutputStream(Files.newOutputStream(active))) {
                out.putNextEntry(new ZipEntry("fabric.mod.json"));
                out.write("""
                        {"version":"0.0.1","id":"dabmeupbro","environment":"client","depends":{"minecraft":"26.3.x"}}
                        """.getBytes());
            }
            var old=Files.readAllBytes(active);
            var outside=Files.copy(active,root.resolve("other.jar"));
            rejected(()->UpdateInstaller.stage(mods,outside,"0.0.1",info,jar));
            rejected(()->UpdateInstaller.stage(mods,active,info.version(),info,jar));
            var update=UpdateInstaller.stage(mods,active,"0.0.1",info,jar);
            assert Arrays.equals(old,Files.readAllBytes(active));
            Files.write(mods.resolve(".dabmeupbro/next.jar.pending"),new byte[7]);
            rejected(()->UpdateInstaller.finish(update));
            assert Arrays.equals(old,Files.readAllBytes(active));
            UpdateInstaller.stage(mods,active,"0.0.1",info,jar);
            Files.writeString(active,"manual replacement");
            rejected(()->UpdateInstaller.finish(update));
            assert Files.readString(active).equals("manual replacement");
        } finally {
            try (var paths=Files.walk(root)) {
                for (Path p:paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
            }
        }
    }
}
