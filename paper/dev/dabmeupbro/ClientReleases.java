package dev.dabmeupbro;

import com.google.gson.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.logging.Logger;
import java.util.zip.ZipInputStream;

/** Used only by the updater worker. No Bukkit/player access or credential-bearing URLs. */
final class ClientReleases {
    private static final String API="https://api.github.com/repos/gimmeyoursmile/dab-me-up-bro/releases/";
    private static final int MAX_ZIP=8*1024*1024;
    record Bundle(UpdateWire info,byte[] offer,byte[] jar) {}
    record Asset(long id,String version,int size,String digest) {}
    private final Logger log;
    private final boolean github;
    private Bundle best;
    private boolean initialized;

    ClientReleases(Logger log,boolean github) { this.log=log; this.github=github; }

    Bundle load() {
        if (!initialized) {
            initialized=true;
            try (var in=ClientReleases.class.getResourceAsStream("client.zip")) {
                if (in!=null) best=unpack(in,null);
            } catch (Exception ex) { log.warning("Встроенное обновление Fabric не прошло проверку"); }
        }
        if (!github) return best;
        try {
            byte[] json=download(URI.create(API+"latest"),"application/vnd.github+json",512*1024);
            Asset asset=select(json,best==null ? "0.0.0" : best.info.version());
            if (asset==null) return best;
            byte[] zip=download(URI.create(API+"assets/"+asset.id),"application/octet-stream",asset.size);
            if (zip.length!=asset.size || (asset.digest!=null && !asset.digest.equals("sha256:"+UpdateWire.digest(zip))))
                throw new IOException("Release ZIP digest mismatch");
            best=unpack(new ByteArrayInputStream(zip),asset.version);
            log.info("Для игроков доступен подписанный Fabric "+best.info.version());
        } catch (Exception ex) {
            // Redirect URLs contain temporary credentials. Never include request details or exception text.
            String reason=ex instanceof HttpStatus status ? "HTTP "+status.code : ex.getClass().getSimpleName();
            log.warning("Не удалось проверить GitHub Releases ("+reason+"). Сохранена последняя проверенная версия.");
        }
        return best;
    }

    // Both the embedded bundle and the standard release ZIP start with these two entries.
    // Never extract paths or read Paper/source files from the release into the client stream.
    static Bundle unpack(InputStream input,String expected) throws IOException,GeneralSecurityException {
        try (var zip=new ZipInputStream(input)) {
            var first=zip.getNextEntry();
            if (first==null || !first.getName().equals("client.update")) throw new IOException("Missing signed manifest");
            byte[] offer=zip.readNBytes(UpdateWire.MAX_OFFER+1);
            var info=UpdateWire.authenticate(offer);
            if (expected!=null && !expected.equals(info.version())) throw new IOException("Release tag mismatch");
            var client=zip.getNextEntry();
            if (client==null || !client.getName().equals(info.name())) throw new IOException("Missing client");
            byte[] jar=zip.readNBytes(info.size()+1);
            info.verify(jar);
            return new Bundle(info,offer,jar);
        }
    }

    static Asset select(byte[] json,String current) {
        var r=JsonParser.parseString(new String(json,StandardCharsets.UTF_8)).getAsJsonObject();
        if (r.get("draft").getAsBoolean() || r.get("prerelease").getAsBoolean()) return null;
        String tag=r.get("tag_name").getAsString();
        if (!tag.startsWith("v") || !UpdateWire.newer(tag.substring(1),current)) return null;
        String version=tag.substring(1), name="DabMeUpBro-26.3-"+version+".zip";
        for (var entry:r.getAsJsonArray("assets")) {
            var a=entry.getAsJsonObject();
            if (!name.equals(a.get("name").getAsString()) || !"uploaded".equals(a.get("state").getAsString())) continue;
            long id=a.get("id").getAsLong(), size=a.get("size").getAsLong();
            if (id<=0 || size<=0 || size>MAX_ZIP) return null;
            String digest=a.has("digest") && !a.get("digest").isJsonNull() ? a.get("digest").getAsString() : null;
            return new Asset(id,version,(int)size,digest);
        }
        return null;
    }

    static boolean assetHost(URI uri) {
        return "https".equals(uri.getScheme()) && uri.getUserInfo()==null && (uri.getPort()==-1 || uri.getPort()==443)
                && uri.getHost()!=null && (uri.getHost().equals("github.com") || uri.getHost().endsWith(".githubusercontent.com"));
    }
    private static final class HttpStatus extends IOException {
        final int code;
        HttpStatus(int code) { this.code=code; }
    }
    private static byte[] download(URI uri,String type,int limit) throws IOException {
        for (int hop=0;hop<4;hop++) {
            var c=(HttpURLConnection)uri.toURL().openConnection();
            c.setConnectTimeout(5000);
            c.setReadTimeout(10000);
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            c.setRequestProperty("User-Agent","DabMeUpBro-Paper");
            c.setRequestProperty("Accept",type);
            if (hop==0) c.setRequestProperty("X-GitHub-Api-Version","2026-03-10");
            try {
                int code=c.getResponseCode();
                if (code==302 || code==301 || code==307 || code==308) {
                    uri=uri.resolve(c.getHeaderField("Location"));
                    if (!assetHost(uri)) throw new IOException("Invalid asset redirect");
                    continue;
                }
                if (code!=200) throw new HttpStatus(code);
                if (c.getContentLengthLong()>limit) throw new IOException("Response too large");
                try (var in=c.getInputStream()) {
                    byte[] bytes=in.readNBytes(limit+1);
                    if (bytes.length>limit) throw new IOException("Response too large");
                    return bytes;
                }
            } finally { c.disconnect(); }
        }
        throw new IOException("Too many redirects");
    }
}
