import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;

public class DevJwtTool {

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            throw new IllegalArgumentException("Uso: java DevJwtTool.java <generate|token> <keysDir> [sub] [role]");
        }
        String mode = args[0];
        Path keysDir = Path.of(args[1]);
        Path privPath = keysDir.resolve("jwt-private.pem");
        Path pubPath = keysDir.resolve("jwt-public.pem");

        if ("generate".equals(mode) || !Files.exists(privPath) || !Files.exists(pubPath)) {
            Files.createDirectories(keysDir);
            KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
            gen.initialize(2048);
            KeyPair kp = gen.generateKeyPair();
            writePem(privPath, "PRIVATE KEY", kp.getPrivate().getEncoded());
            writePem(pubPath, "PUBLIC KEY", kp.getPublic().getEncoded());
            if ("generate".equals(mode)) {
                System.out.println("GENERATED=" + pubPath.toAbsolutePath());
                return;
            }
        }

        if ("token".equals(mode)) {
            String sub = args.length >= 3 ? args[2] : "dev-admin-1";
            String role = args.length >= 4 ? args[3] : "ADMIN";
            PrivateKey privateKey = loadPrivateKey(privPath);
            String headerJson = "{\"alg\":\"RS256\",\"typ\":\"JWT\"}";
            long now = Instant.now().getEpochSecond();
            long exp = now + 3600;
            String payloadJson = String.format(
                    "{\"sub\":\"%s\",\"role\":\"%s\",\"iat\":%d,\"exp\":%d}",
                    sub, role, now, exp);
            Base64.Encoder urlEnc = Base64.getUrlEncoder().withoutPadding();
            String signingInput = urlEnc.encodeToString(headerJson.getBytes(StandardCharsets.UTF_8))
                    + "."
                    + urlEnc.encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
            Signature sig = Signature.getInstance("SHA256withRSA");
            sig.initSign(privateKey);
            sig.update(signingInput.getBytes(StandardCharsets.UTF_8));
            String jwt = signingInput + "." + urlEnc.encodeToString(sig.sign());
            System.out.println(jwt);
        }
    }

    private static void writePem(Path path, String type, byte[] der) throws Exception {
        String b64 = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.UTF_8)).encodeToString(der);
        String pem = "-----BEGIN " + type + "-----\n" + b64 + "\n-----END " + type + "-----\n";
        Files.writeString(path, pem, StandardCharsets.UTF_8);
    }

    private static PrivateKey loadPrivateKey(Path path) throws Exception {
        String pem = Files.readString(path, StandardCharsets.UTF_8)
                .replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replaceAll("\\s", "");
        byte[] der = Base64.getDecoder().decode(pem);
        return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
    }
}
