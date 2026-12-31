package com.chaiciji.app;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/** Only a sealed, purpose-bound credential is kept for background operations. */
final class DeviceKey {
    private DeviceKey(){}
    private static final String STORE="AndroidKeyStore";
    static synchronized void forget(String name){
        try{
            KeyStore ks=KeyStore.getInstance(STORE);ks.load(null);
            ks.deleteEntry("chaiciji."+name+".v1");
        }catch(GeneralSecurityException|IOException ignored){/* Already revoked or temporarily unavailable. */}
    }
    private static synchronized SecretKey key(String name,boolean create) throws GeneralSecurityException,IOException {
        String alias="chaiciji."+name+".v1";
        KeyStore ks=KeyStore.getInstance(STORE);ks.load(null);
        Key current=ks.getKey(alias,null);
        if(current instanceof SecretKey)return (SecretKey)current;
        if(!create)throw new GeneralSecurityException("设备密钥不可用，请重新设置密码。");
        KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,STORE);
        generator.init(new KeyGenParameterSpec.Builder(alias,
                KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setKeySize(256)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }
    static String wrap(String name,ProtectedFile.Credentials credentials) throws GeneralSecurityException,IOException {
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,key(name,true));
        cipher.updateAAD(name.getBytes(StandardCharsets.UTF_8));
        byte[] raw=credentials.encoded();
        try{
            return Base64.getEncoder().encodeToString(cipher.getIV())+"."+
                    Base64.getEncoder().encodeToString(cipher.doFinal(raw));
        }finally{Arrays.fill(raw,(byte)0);}
    }
    static ProtectedFile.Credentials open(String name,String encoded) throws IOException {
        try{
            int dot=encoded.indexOf('.');
            if(dot<=0)throw new GeneralSecurityException();
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,key(name,false),
                    new GCMParameterSpec(128,Base64.getDecoder().decode(encoded.substring(0,dot))));
            cipher.updateAAD(name.getBytes(StandardCharsets.UTF_8));
            return ProtectedFile.fromDevice(cipher.doFinal(Base64.getDecoder().decode(encoded.substring(dot+1))));
        }catch(GeneralSecurityException | IllegalArgumentException e){
            throw new IOException("设备密钥不可用，请重新设置密码。",e);
        }
    }
}
