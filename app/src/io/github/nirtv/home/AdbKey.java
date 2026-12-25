package io.github.nirtv.home;

import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.interfaces.RSAPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;

/** RSA-2048 key in the format adbd expects. */
final class AdbKey {
    private static final int BYTES = 256;
    /** DER DigestInfo header for SHA-1; adbd's token stands in for the digest. */
    private static final byte[] SHA1_PREFIX = {
        0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14};

    private final PrivateKey key;

    private AdbKey(PrivateKey key) {
        this.key = key;
    }

    static AdbKey generate() throws GeneralSecurityException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(BYTES * 8);
        return new AdbKey(generator.generateKeyPair().getPrivate());
    }

    static AdbKey load(String encoded) throws GeneralSecurityException {
        byte[] der = Base64.getDecoder().decode(encoded);
        return new AdbKey(KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der)));
    }

    String save() {
        return Base64.getEncoder().encodeToString(key.getEncoded());
    }

    byte[] sign(byte[] token) throws GeneralSecurityException {
        Signature signature = Signature.getInstance("NONEwithRSA");
        signature.initSign(key);
        signature.update(SHA1_PREFIX);
        signature.update(token);
        return signature.sign();
    }

    /** Base64 of Android's RSAPublicKey struct (little endian, Montgomery form). */
    String publicKey() {
        // Not every device tells the exponent, but every generator uses this one.
        RSAPrivateKey rsa = (RSAPrivateKey) key;
        BigInteger n = rsa.getModulus();
        BigInteger word = BigInteger.ONE.shiftLeft(32);
        BigInteger n0inv = word.subtract(n.modInverse(word));
        BigInteger rr = BigInteger.ONE.shiftLeft(BYTES * 8 * 2).mod(n);
        ByteBuffer out = ByteBuffer.allocate(4 + 4 + BYTES + BYTES + 4).order(ByteOrder.LITTLE_ENDIAN);
        out.putInt(BYTES / 4);
        out.putInt(n0inv.intValue());
        out.put(littleEndian(n));
        out.put(littleEndian(rr));
        out.putInt(65537);
        return Base64.getEncoder().encodeToString(out.array());
    }

    private static byte[] littleEndian(BigInteger value) {
        byte[] big = value.toByteArray();
        byte[] little = new byte[BYTES];
        for (int i = 0; i < BYTES && i < big.length; i++) {
            little[i] = big[big.length - 1 - i];
        }
        return little;
    }
}
