import java.nio.file.*;
import java.security.*;
import java.util.Base64;
import java.util.regex.Pattern;

/** Signs the file in the first argument, after checking that the app, with its key in the second, will accept that. */
class SignSums {
    public static void main(String[] args) throws Exception {
        var password = System.getenv("KEYSTORE_PASSWORD").toCharArray();
        var bytes = Base64.getMimeDecoder().decode(System.getenv("KEYSTORE_BASE64"));
        var file = Files.createTempFile("signing", null);
        KeyStore store;
        try {
            // Finds out by itself which kind of keystore it is.
            Files.write(file, bytes);
            store = KeyStore.getInstance(file.toFile(), password);
        } finally {
            Files.delete(file);
        }
        var alias = System.getenv("KEY_ALIAS");
        var publicKey = store.getCertificate(alias).getPublicKey();

        var source = Files.readString(Path.of(args[1]));
        var known = new StringBuilder();
        var parts = Pattern.compile("\"([A-Za-z0-9+/=]+)\"").matcher(source.substring(source.indexOf("RELEASE_KEY =\n")));
        while (parts.find()) known.append(parts.group(1));
        if (!known.toString().equals(Base64.getEncoder().encodeToString(publicKey.getEncoded()))) {
            throw new IllegalStateException("The app knows another key, so it would refuse this release");
        }

        var sums = Path.of(args[0]);
        var signer = Signature.getInstance("SHA256withRSA");
        signer.initSign((PrivateKey) store.getKey(alias, password));
        signer.update(Files.readAllBytes(sums));
        var signature = signer.sign();
        signer.initVerify(publicKey);
        signer.update(Files.readAllBytes(sums));
        if (!signer.verify(signature)) throw new IllegalStateException("The signature is wrong");
        Files.writeString(Path.of(args[0] + ".sig"), Base64.getEncoder().encodeToString(signature) + "\n");
        System.out.println("Signed " + sums.getFileName());
    }
}
