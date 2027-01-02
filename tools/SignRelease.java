import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.*;
import java.security.spec.*;
import java.util.Base64;

/** Build machine only. Neither the private key nor this tool goes into either mod. */
class SignRelease {
    public static void main(String[] args) throws Exception {
        Path secret=Path.of(args[1]), published=Path.of(args[2]);
        if (args[0].equals("init")) {
            if (Files.exists(secret) || Files.exists(published)) throw new FileAlreadyExistsException("Signing identity already exists");
            Files.createDirectories(secret.getParent());
            var pair=KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
            if (secret.getFileSystem().supportedFileAttributeViews().contains("posix")) {
                Files.createFile(secret,PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            } else Files.createFile(secret);
            Files.write(secret,pair.getPrivate().getEncoded(),StandardOpenOption.WRITE);
            Files.writeString(published,Base64.getEncoder().encodeToString(pair.getPublic().getEncoded())+"\n",StandardOpenOption.CREATE_NEW);
            return;
        }
        if (!args[0].equals("sign")) throw new IllegalArgumentException();
        var data=System.in.readAllBytes();
        var factory=KeyFactory.getInstance("Ed25519");
        var signer=Signature.getInstance("Ed25519");
        signer.initSign(factory.generatePrivate(new PKCS8EncodedKeySpec(Files.readAllBytes(secret))));
        signer.update(data);
        byte[] signature=signer.sign();
        var key=Base64.getDecoder().decode(Files.readString(published).strip());
        signer.initVerify(factory.generatePublic(new X509EncodedKeySpec(key)));
        signer.update(data);
        if (!signer.verify(signature)) throw new SignatureException("Key does not match release.pub");
        System.out.print(Base64.getEncoder().encodeToString(signature));
    }
}
