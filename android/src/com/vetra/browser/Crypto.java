package com.vetra.browser;

import android.content.Context;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.Charset;
import java.security.KeyStore;
import java.security.SecureRandom;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * 本地数据加密层。
 * 1) 关键字符串常量（搜索地址、UA 等）以混淆数组存放，运行时还原，避免明文直接出现在包里。
 * 2) 书签/历史/下载等本地数据整块 AES-GCM 加密后落盘，密钥优先放在系统密钥库，取不到则用设备派生密钥兜底。
 */
public final class Crypto {

    private static final String KS = "AndroidKeyStore";
    private static final String ALIAS = "vetra.k";
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final byte[] SALT = new byte[]{0x31, 0x7a, 0x5c, 0x09, (byte) 0xc4, 0x2b, (byte) 0x9e, 0x53};

    private static SecretKey cached = null;

    private Crypto() {
    }

    /** 常量还原：与编译期存放的字节数组做异或 + 位移，避免字符串明文。 */
    public static String s(byte[] data, int key) {
        if (data == null) return "";
        byte[] out = new byte[data.length];
        for (int i = 0; i < data.length; i++) {
            out[i] = (byte) ((data[i] ^ (key + i * 37)) & 0xff);
        }
        try {
            return new String(out, UTF8);
        } catch (Throwable t) {
            return "";
        }
    }

    private static SecretKey key(Context c) {
        if (cached != null) return cached;
        synchronized (Crypto.class) {
            if (cached != null) return cached;
            if (Build.VERSION.SDK_INT >= 23) {
                try {
                    KeyStore ks = KeyStore.getInstance(KS);
                    ks.load(null);
                    if (ks.containsAlias(ALIAS)) {
                        java.security.Key k = ks.getKey(ALIAS, null);
                        if (k instanceof SecretKey) {
                            cached = (SecretKey) k;
                            return cached;
                        }
                    }
                    KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KS);
                    kg.init(new KeyGenParameterSpec.Builder(ALIAS,
                            KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                            .setKeySize(256)
                            .build());
                    cached = kg.generateKey();
                    return cached;
                } catch (Throwable ignored) {
                }
            }
            // 兜底：设备信息 + 固定盐 派生（老系统没有密钥库时的可接受替代）
            try {
                String seed = "vetra|" + Build.FINGERPRINT + "|" + Build.MODEL + "|" + c.getPackageName();
                javax.crypto.SecretKeyFactory f = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1");
                byte[] dk = f.generateSecret(new javax.crypto.spec.PBEKeySpec(
                        seed.toCharArray(), SALT, 4096, 256)).getEncoded();
                cached = new SecretKeySpec(dk, "AES");
            } catch (Throwable t) {
                cached = new SecretKeySpec("v3tr4-local-key-0000000000000000".getBytes(UTF8), "AES");
            }
            return cached;
        }
    }

    public static String encrypt(Context c, String plain) {
        if (plain == null || plain.length() == 0) return "";
        try {
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.ENCRYPT_MODE, key(c));
            byte[] iv = ci.getIV();
            byte[] body = ci.doFinal(plain.getBytes(UTF8));
            byte[] all = new byte[iv.length + body.length];
            System.arraycopy(iv, 0, all, 0, iv.length);
            System.arraycopy(body, 0, all, iv.length, body.length);
            return Base64.encodeToString(all, Base64.NO_WRAP);
        } catch (Throwable t) {
            return "";
        }
    }

    public static String decrypt(Context c, String stored) {
        if (stored == null || stored.length() == 0) return "";
        try {
            byte[] all = Base64.decode(stored, Base64.NO_WRAP);
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            int ivLen = 12;
            ci.init(Cipher.DECRYPT_MODE, key(c), new GCMParameterSpec(128, all, 0, ivLen));
            byte[] body = ci.doFinal(all, ivLen, all.length - ivLen);
            return new String(body, UTF8);
        } catch (Throwable t) {
            return "";
        }
    }

    public static String randomId() {
        try {
            byte[] b = new byte[8];
            new SecureRandom().nextBytes(b);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < b.length; i++) sb.append(String.format("%02x", b[i]));
            return sb.toString();
        } catch (Throwable t) {
            return "" + System.nanoTime();
        }
    }
}
