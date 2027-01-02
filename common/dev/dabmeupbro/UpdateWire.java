package dev.dabmeupbro;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.ZipInputStream;

/** Signed metadata binds a stable version, game/loader, byte count and exact Fabric JAR. */
public record UpdateWire(String version,int size,String hash) {
    public static final String OFFER="dabmeupbro:release_v1", GET="dabmeupbro:download_v1", DATA="dabmeupbro:chunk_v1";
    public static final int MAX_JAR=2*1024*1024, MAX_OFFER=256, CHUNK=Wire.MAX_BYTES-4;
    private static final String PREFIX="DabMeUpBro-fabric-26.3-";
    private static final Pattern VERSION=Pattern.compile("(0|[1-9][0-9]{0,5})(\\.(0|[1-9][0-9]{0,5})){2}");

    public String name() { return PREFIX+version+".jar"; }
    public static boolean stable(String s) { return s!=null && VERSION.matcher(s).matches(); }
    public static boolean newer(String next,String installed) {
        if (!stable(next) || !stable(installed)) return false;
        String[] a=next.split("\\."), b=installed.split("\\.");
        for (int i=0;i<3;i++) {
            int delta=Integer.parseInt(a[i])-Integer.parseInt(b[i]);
            if (delta!=0) return delta>0;
        }
        return false;
    }
    public static String digest(byte[] data) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data)); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    public byte[] request() { return HexFormat.of().parseHex(hash); }

    public static UpdateWire authenticate(byte[] offer) throws IOException,GeneralSecurityException {
        if (offer.length>MAX_OFFER) throw new IOException("Oversized manifest");
        String[] fields=new String(offer,StandardCharsets.US_ASCII).split("\n",-1);
        if (fields.length!=4 || !fields[0].startsWith(PREFIX) || !fields[0].endsWith(".jar")
                || !fields[1].matches("[1-9][0-9]{0,6}") || !fields[2].matches("[0-9a-f]{64}")
                || !fields[3].matches("[A-Za-z0-9+/]{86}==")) throw new IOException("Invalid update metadata");
        var info=new UpdateWire(fields[0].substring(PREFIX.length(),fields[0].length()-4),Integer.parseInt(fields[1]),fields[2]);
        if (!stable(info.version) || info.size>MAX_JAR) throw new IOException("Invalid version or length");
        try (var in=UpdateWire.class.getResourceAsStream("release.pub")) {
            if (in==null) throw new IOException("Missing publisher key");
            var key=Base64.getDecoder().decode(new String(in.readAllBytes(),StandardCharsets.US_ASCII).strip());
            var check=Signature.getInstance("Ed25519");
            check.initVerify(KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(key)));
            check.update(offer,0,offer.length-fields[3].length());
            if (!check.verify(Base64.getDecoder().decode(fields[3]))) throw new SignatureException("Unknown publisher");
        }
        return info;
    }
    public JsonObject verify(byte[] jar) throws IOException {
        if (jar.length!=size || !hash.equals(digest(jar))) throw new IOException("Client digest mismatch");
        return metadata(jar,version);
    }
    public static JsonObject metadata(byte[] jar,String expected) throws IOException {
        try (var zip=new ZipInputStream(new ByteArrayInputStream(jar))) {
            for (var e=zip.getNextEntry();e!=null;e=zip.getNextEntry()) {
                if (!e.getName().equals("fabric.mod.json")) continue;
                byte[] data=zip.readNBytes(16385);
                if (data.length>16384) break;
                var mod=JsonParser.parseString(new String(data,StandardCharsets.UTF_8)).getAsJsonObject();
                if ("dabmeupbro".equals(mod.get("id").getAsString()) && expected.equals(mod.get("version").getAsString())
                        && "client".equals(mod.get("environment").getAsString())
                        && "26.3.x".equals(mod.getAsJsonObject("depends").get("minecraft").getAsString())) return mod;
                break;
            }
        } catch (RuntimeException e) { throw new IOException("Invalid Fabric metadata",e); }
        throw new IOException("Not the expected Dab Me Up Bro client");
    }

    public static byte[] chunk(byte[] jar,int offset) {
        int n=Math.min(CHUNK,jar.length-offset);
        return ByteBuffer.allocate(4+n).putInt(offset).put(jar,offset,n).array();
    }
    public static final class Transfer {
        public final UpdateWire info;
        private final byte[] bytes;
        private int offset;
        public Transfer(UpdateWire info) { this.info=info; bytes=new byte[info.size]; }
        public void append(byte[] packet) throws IOException {
            int n=Math.min(CHUNK,bytes.length-offset);
            if (n<=0 || packet.length!=n+4 || ByteBuffer.wrap(packet).getInt()!=offset) throw new IOException("Out of order chunk");
            System.arraycopy(packet,4,bytes,offset,n);
            offset+=n;
        }
        public byte[] completed() { return offset==bytes.length ? bytes : null; }
    }
}
