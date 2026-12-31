package com.chaiciji.app;

import com.google.crypto.tink.StreamingAead;
import com.google.crypto.tink.subtle.AesGcmHkdfStreaming;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Arrays;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** A portable envelope around an unchanged archive or sync batch. Version 1 fixes the KDF,
 * so an untrusted header cannot choose a cheaper or excessively costly iteration count.
 * Tink generates an independent stream salt and nonce for every file. */
final class ProtectedFile {
    private ProtectedFile(){}
    private static final byte[] MAGIC={'C','C','J','S','E','A','L',1};
    private static final int SALT=16,KEY=32,ROUNDS=600_000,HEADER=MAGIC.length+SALT;
    static final long MAX_WIRE=Backup.MAX_BYTES+1024*1024;
    static final String BACKUP="backup";
    private static final String BAD_PASSWORD="密码错误或加密文件不完整，请核对后重试。";
    static final class UnlockFailure extends IOException {
        UnlockFailure(Throwable cause){super(BAD_PASSWORD,cause);}
    }

    static final class Credentials implements AutoCloseable {
        private final byte[] salt,key;
        private boolean closed;
        private Credentials(byte[] salt,byte[] key){this.salt=salt;this.key=key;}
        byte[] encoded(){
            if(closed)throw new IllegalStateException();
            return ByteBuffer.allocate(SALT+KEY).put(salt).put(key).array();
        }
        private StreamingAead stream() throws GeneralSecurityException {
            if(closed)throw new GeneralSecurityException();
            return new AesGcmHkdfStreaming(key,"HmacSha256",KEY,65536,0);
        }
        @Override public void close(){Arrays.fill(key,(byte)0);closed=true;}
    }

    static Credentials create(char[] password) throws GeneralSecurityException {
        try{
            if(password.length<8)throw new GeneralSecurityException("备份或同步密码至少需要 8 个字符。");
            byte[] salt=new byte[SALT];
            new SecureRandom().nextBytes(salt);
            return derive(password,salt);
        }finally{Arrays.fill(password,'\0');}
    }
    static Credentials fromDevice(byte[] raw) throws GeneralSecurityException {
        try{
            if(raw.length!=SALT+KEY)throw new GeneralSecurityException();
            return new Credentials(Arrays.copyOf(raw,SALT),Arrays.copyOfRange(raw,SALT,raw.length));
        }finally{Arrays.fill(raw,(byte)0);}
    }
    private static Credentials derive(char[] password,byte[] salt) throws GeneralSecurityException {
        PBEKeySpec spec=new PBEKeySpec(password,salt,ROUNDS,KEY*8);
        try{
            return new Credentials(salt,SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec).getEncoded());
        }finally{spec.clearPassword();Arrays.fill(password,'\0');}
    }
    static boolean encrypted(File file) throws IOException {
        try(DataInputStream in=new DataInputStream(new FileInputStream(file))){
            for(int i=0;i<MAGIC.length-1;i++){
                int b=in.read();
                if(b<0 && i>0)throw new IOException("加密备份文件不完整，请重新选择。");
                if(b!=MAGIC[i])return false;
            }
            int version=in.read();
            if(version<0 || file.length()<=HEADER)throw new IOException("加密备份文件不完整，请重新选择。");
            if(version!=MAGIC[MAGIC.length-1])throw new IOException("暂不支持此加密文件版本，请更新拆词记。");
            if(file.length()>MAX_WIRE)throw new IOException("文件超过大小上限");
            return true;
        }
    }
    static Credentials unlock(File file,char[] password) throws IOException,GeneralSecurityException {
        try(DataInputStream in=new DataInputStream(new FileInputStream(file))){
            if(file.length()>MAX_WIRE)throw new IOException("文件超过大小上限");
            byte[] header=header(in);
            return derive(password,Arrays.copyOfRange(header,MAGIC.length,HEADER));
        }finally{Arrays.fill(password,'\0');}
    }
    private static byte[] header(DataInputStream in) throws IOException {
        byte[] header=new byte[HEADER];in.readFully(header);
        if(!Arrays.equals(MAGIC,Arrays.copyOf(header,MAGIC.length)))throw new IOException("无法识别加密文件版本。");
        return header;
    }
    private static byte[] aad(byte[] header,String purpose){
        byte[] info=purpose.getBytes(StandardCharsets.UTF_8);
        return ByteBuffer.allocate(HEADER+info.length).put(header).put(info).array();
    }
    static void seal(File source,File sealed,Credentials credentials,String purpose) throws IOException,GeneralSecurityException {
        byte[] header=ByteBuffer.allocate(HEADER).put(MAGIC).put(credentials.salt).array();
        try(InputStream in=new BufferedInputStream(new FileInputStream(source));
            OutputStream raw=new BufferedOutputStream(new FileOutputStream(sealed))){
            raw.write(header);
            try(OutputStream out=credentials.stream().newEncryptingStream(raw,aad(header,purpose))){
                copy(in,out,Backup.MAX_BYTES);
            }
        }
    }
    /** Check the authenticated stream against the original before publishing any external document. */
    static void sealBackup(File source,File sealed,Credentials credentials)throws IOException,GeneralSecurityException{
        seal(source,sealed,credentials,BACKUP);
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(sealed)))){
            byte[] header=header(in);
            String actual=BackupRotation.digest(credentials.stream().newDecryptingStream(in,aad(header,BACKUP)));
            if(!actual.equals(BackupRotation.digest(new FileInputStream(source))))
                throw new IOException("加密备份校验失败，请重新导出。");
        }
    }
    /** Expose plaintext only after authentication of the final segment. Caller deletes the file. */
    static File open(File sealed,File cache,Credentials credentials,String purpose) throws IOException {
        if(sealed.length()>MAX_WIRE)throw new IOException("文件超过大小上限");
        File plain=File.createTempFile("ccj-open-",".tmp",cache);
        boolean valid=false;
        try{
            try(DataInputStream raw=new DataInputStream(new BufferedInputStream(new FileInputStream(sealed)))){
                byte[] header=header(raw);
                if(!MessageDigest.isEqual(credentials.salt,Arrays.copyOfRange(header,MAGIC.length,HEADER)))
                    throw new UnlockFailure(null);
                try(InputStream in=credentials.stream().newDecryptingStream(raw,aad(header,purpose));
                    OutputStream out=new BufferedOutputStream(new FileOutputStream(plain))){
                    // Only a failed ciphertext read indicates authentication failure.
                    // A full cache must not repeatedly prompt for the same password.
                    byte[] buffer=new byte[32768];long total=0;
                    try{
                        while(true){
                            int n;
                            try{n=in.read(buffer);}
                            catch(IOException error){throw new UnlockFailure(error);}
                            if(n<0)break;
                            if((total+=n)>Backup.MAX_BYTES)throw new IOException("文件超过大小上限");
                            out.write(buffer,0,n);
                        }
                    }finally{Arrays.fill(buffer,(byte)0);}
                }
            }
            valid=true;return plain;
        }catch(GeneralSecurityException e){throw new UnlockFailure(e);}
        finally{if(!valid)discard(plain);}
    }
    static void transfer(InputStream in,OutputStream out) throws IOException {copy(in,out,MAX_WIRE);}
    private static void copy(InputStream in,OutputStream out,long limit) throws IOException {
        byte[] buffer=new byte[32768];long count=0;int n;
        while((n=in.read(buffer))!=-1){
            if((count+=n)>limit)throw new IOException("文件超过大小上限");
            out.write(buffer,0,n);
        }
    }
    static void discard(File file){if(file!=null && file.exists() && !file.delete())file.deleteOnExit();}
}
