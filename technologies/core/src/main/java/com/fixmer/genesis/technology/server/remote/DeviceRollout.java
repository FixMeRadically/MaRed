package com.fixmer.genesis.technology.server.remote;

import com.fixmer.genesis.technology.server.firstlaunch.FirstLaunchFiles;
import com.fixmer.genesis.technology.server.remote.RemoteConsent72.Choice;

import javax.crypto.Cipher;
import javax.crypto.KEM;
import javax.crypto.spec.GCMParameterSpec;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.X509EncodedKeySpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Authenticated consent and confidential receipt capability for Minecraft's offline transport. */
public final class DeviceRollout {
    public static final String MODE = "DEVICE_OFFLINE";
    private static final String ENVELOPE = "MaRed-device-rollout-config";
    private static final String SESSION = "MaRed-device-rollout-session";
    private static final Set<String> LOOPBACK = Set.of("localhost", "127.0.0.1", "[::1]");
    private static final SecureRandom RANDOM = new SecureRandom();

    private DeviceRollout() {}

    public static boolean validMode(String mode) {
        return "ONLINE".equals(mode) || "LOCAL_OFFLINE".equals(mode) || MODE.equals(mode);
    }

    public static boolean local(String game, String endpoint) {
        String gameHost = URI.create("minecraft://" + game).getHost();
        String distributionHost = URI.create(endpoint).getHost();
        return gameHost != null && distributionHost != null && LOOPBACK.contains(gameHost) && LOOPBACK.contains(distributionHost);
    }

    public static KeyPair transferKey() throws java.security.GeneralSecurityException {
        return KeyPairGenerator.getInstance("X25519").generateKeyPair();
    }

    public static String encodeKey(PublicKey key) {
        return encode(key.getEncoded());
    }

    public static PublicKey decodeKey(String key) throws Exception {
        return KeyFactory.getInstance("X25519").generatePublic(new X509EncodedKeySpec(decode(key, 44)));
    }

    public static byte[] choice(Choice choice, UUID actor) throws IOException {
        return ControlWire73.encode(Map.of("domain", "MaRed-device-rollout-choice", "account", actor.toString(),
                "round", choice.round().toString(), "release", choice.release().toString(), "archive", choice.sha(),
                "ticket", choice.ticket().toString(), "request", choice.request().toString(),
                "accept", Boolean.toString(choice.accept())));
    }

    public static final class SessionSigner {
        private final PrivateKey secret;
        private final String publisher;

        public SessionSigner(Path identity) throws Exception {
            var key = KeyFactory.getInstance("Ed25519");
            secret = key.generatePrivate(new PKCS8EncodedKeySpec(FirstLaunchFiles.read(identity.resolve("private.der"), 256)));
            publisher = encode(FirstLaunchFiles.read(identity.resolve("public.der"), 256));
        }

        public Map<String, String> confirm(Map<String, String> context) throws Exception {
            return Map.of("rolloutProof", encode(ControlWire73.sign(secret, context)), "rolloutPublisher", publisher);
        }
    }

    public static Map<String, String> session(UUID actor, String ticket, String device, PublicKey transfer) {
        return Map.of("domain", SESSION, "actor", actor.toString(), "ticket", ticket, "device", device,
                "recipient", encodeKey(transfer));
    }

    public static String verifySession(String signed, String publisher, UUID actor, String ticket,
                                       String device, PublicKey transfer) throws Exception {
        byte[] publicBytes = decode(publisher, 44);
        var fields = ControlWire73.verify(RemoteOffer69.publicKey(publicBytes), Base64.getDecoder().decode(signed));
        if (!session(actor, ticket, device, transfer).equals(fields)) throw new IOException("CONTROL73_DEVICE_SESSION");
        return FirstLaunchFiles.sha(publicBytes);
    }

    static byte[] seal(Map<String, String> config, PublicKey recipient, PrivateKey publisher, PublicKey publicKey) throws Exception {
        var publicFields = new HashMap<>(config);
        byte[] secret = publicFields.remove("secret").getBytes(StandardCharsets.US_ASCII);
        publicFields.put("domain", ENVELOPE);
        publicFields.put("recipient", encodeKey(recipient));
        var encrypted = KEM.getInstance("DHKEM").newEncapsulator(recipient).encapsulate(0, 32, "AES");
        byte[] nonce = new byte[12];
        RANDOM.nextBytes(nonce);
        var cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, encrypted.key(), new GCMParameterSpec(128, nonce));
        cipher.updateAAD(ControlWire73.encode(publicFields));
        publicFields.put("sealed", encode(cipher.doFinal(secret)));
        publicFields.put("encapsulation", encode(encrypted.encapsulation()));
        publicFields.put("nonce", encode(nonce));
        return ControlWire73.encode(Map.of("signed", encode(ControlWire73.sign(publisher, publicFields)),
                "publisher", encodeKey(publicKey)));
    }

    public static Map<String, String> open(Map<String, String> envelope, KeyPair recipient, String fingerprint) throws Exception {
        if (!envelope.keySet().equals(Set.of("signed", "publisher"))) throw new IOException("CONTROL73_DEVICE_ENVELOPE");
        byte[] publicBytes = decode(envelope.get("publisher"), 44);
        var fields = new HashMap<>(ControlWire73.verify(RemoteOffer69.publicKey(publicBytes),
                Base64.getDecoder().decode(envelope.get("signed"))));
        if (!ENVELOPE.equals(fields.get("domain")) || !MODE.equals(fields.get("authMode"))
                || !FirstLaunchFiles.sha(publicBytes).equals(fields.get("signer"))
                || !fingerprint.equals(fields.get("device")) || !encodeKey(recipient.getPublic()).equals(fields.get("recipient"))
                || fields.containsKey("secret")) throw new IOException("CONTROL73_DEVICE_BINDING");
        byte[] sealed = decode(fields.remove("sealed"), 80);
        byte[] encapsulation = decode(fields.remove("encapsulation"), 32);
        byte[] nonce = decode(fields.remove("nonce"), 12);
        var secret = KEM.getInstance("DHKEM").newDecapsulator(recipient.getPrivate())
                .decapsulate(encapsulation, 0, 32, "AES");
        var cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, secret, new GCMParameterSpec(128, nonce));
        cipher.updateAAD(ControlWire73.encode(fields));
        fields.put("secret", new String(cipher.doFinal(sealed), StandardCharsets.US_ASCII));
        fields.remove("domain");
        fields.remove("recipient");
        return Map.copyOf(fields);
    }

    private static String encode(byte[] data) {
        return Base64.getEncoder().encodeToString(data);
    }

    private static byte[] decode(String text, int length) throws IOException {
        byte[] bytes = Base64.getDecoder().decode(text);
        if (bytes.length != length || !encode(bytes).equals(text)) throw new IOException("CONTROL73_DEVICE_ENCODING");
        return bytes;
    }
}
