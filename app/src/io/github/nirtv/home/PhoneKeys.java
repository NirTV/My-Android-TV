package io.github.nirtv.home;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Principal;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.X509ExtendedKeyManager;

/** The key and the certificate, signed by itself, by which Google's remote service knows this app again. */
final class PhoneKeys extends X509ExtendedKeyManager {
    private static final String ALIAS = "nirtv";
    private static final byte[] SHA256_WITH_RSA = sequence(
            new byte[] {0x06, 0x09, 0x2a, (byte) 0x86, 0x48, (byte) 0x86, (byte) 0xf7, 0x0d, 0x01, 0x01, 0x0b},
            new byte[] {0x05, 0x00});

    final PrivateKey key;
    final X509Certificate certificate;

    private PhoneKeys(PrivateKey key, byte[] certificate) throws GeneralSecurityException {
        this.key = key;
        this.certificate = (X509Certificate) CertificateFactory.getInstance("X.509")
                .generateCertificate(new ByteArrayInputStream(certificate));
    }

    static PhoneKeys generate() throws GeneralSecurityException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();
        byte[] commonName = sequence(new byte[] {0x06, 0x03, 0x55, 0x04, 0x03},
                der(0x0c, ALIAS.getBytes(StandardCharsets.UTF_8)));
        byte[] name = sequence(der(0x31, commonName));
        byte[] body = sequence(
                der(0xa0, new byte[] {0x02, 0x01, 0x02}),
                der(0x02, new BigInteger(63, new SecureRandom()).add(BigInteger.ONE).toByteArray()),
                SHA256_WITH_RSA,
                name,
                // Fixed, because the clock of a TV may be wrong.
                sequence(time("20200101000000Z"), time("20600101000000Z")),
                name,
                pair.getPublic().getEncoded());
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(pair.getPrivate());
        signature.update(body);
        byte[] signed = signature.sign();
        byte[] bits = new byte[signed.length + 1];
        System.arraycopy(signed, 0, bits, 1, signed.length);
        return new PhoneKeys(pair.getPrivate(), sequence(body, SHA256_WITH_RSA, der(0x03, bits)));
    }

    static PhoneKeys load(String saved) throws GeneralSecurityException {
        String[] parts = saved.split(" ");
        return new PhoneKeys(KeyFactory.getInstance("RSA").generatePrivate(
                new PKCS8EncodedKeySpec(Base64.getDecoder().decode(parts[0]))), Base64.getDecoder().decode(parts[1]));
    }

    String save() throws GeneralSecurityException {
        Base64.Encoder encoder = Base64.getEncoder();
        return encoder.encodeToString(key.getEncoded()) + " " + encoder.encodeToString(certificate.getEncoded());
    }

    private static byte[] time(String value) {
        return der(0x18, value.getBytes(StandardCharsets.US_ASCII));
    }

    private static byte[] sequence(byte[]... parts) {
        return der(0x30, parts);
    }

    private static byte[] der(int tag, byte[]... parts) {
        int length = 0;
        for (byte[] part : parts) {
            length += part.length;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(tag);
        if (length < 0x80) {
            out.write(length);
        } else if (length < 0x100) {
            out.write(0x81);
            out.write(length);
        } else {
            out.write(0x82);
            out.write(length >> 8);
            out.write(length);
        }
        for (byte[] part : parts) {
            out.write(part, 0, part.length);
        }
        return out.toByteArray();
    }

    // The service may name issuers that it likes. Ours is not among them, and is what it wants all the same.
    @Override
    public String chooseClientAlias(String[] types, Principal[] issuers, Socket socket) {
        return ALIAS;
    }

    @Override
    public String chooseEngineClientAlias(String[] types, Principal[] issuers, SSLEngine engine) {
        return ALIAS;
    }

    @Override
    public String[] getClientAliases(String type, Principal[] issuers) {
        return new String[] {ALIAS};
    }

    @Override
    public X509Certificate[] getCertificateChain(String alias) {
        return new X509Certificate[] {certificate};
    }

    @Override
    public PrivateKey getPrivateKey(String alias) {
        return key;
    }

    @Override
    public String chooseServerAlias(String type, Principal[] issuers, Socket socket) {
        return null;
    }

    @Override
    public String[] getServerAliases(String type, Principal[] issuers) {
        return null;
    }
}
