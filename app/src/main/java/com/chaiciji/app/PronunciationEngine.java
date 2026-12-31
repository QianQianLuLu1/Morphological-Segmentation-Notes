package com.chaiciji.app;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.content.res.AssetManager;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import ai.onnxruntime.OrtEnvironment;

/** One offline CPU scorer. Construct, score and close on the pronunciation worker. */
final class PronunciationEngine implements AutoCloseable {
    private static final int MAGIC = 0x434a5431; // CJT1, see tools/pronunciada_assets.py
    private final ByteBuffer targets;
    private final int count;
    private long handle;

    PronunciationEngine(Context context) throws Exception {
        AssetManager assets = context.getAssets();
        targets = asset(assets, "targets.bin");
        if (targets.limit() < 16 || targets.getInt(0) != MAGIC) {
            throw new IOException("Unknown pronunciation index");
        }
        count = targets.getInt(4);
        if (count < 1 || count > (targets.limit() - 12) / 4
                || offset(0) != 12 + 4 * count || offset(count) != targets.limit()) {
            throw new IOException("Invalid pronunciation index");
        }
        try {
            OrtEnvironment.getEnvironment().setTelemetry(false);
            System.loadLibrary("pronunciada_jni");
            // ORT loads the ONNX graph and the scorer copies the bundle at creation.
            handle = nativeCreate(asset(assets, "pronunciada.onnx"),
                    asset(assets, "pronunciada-en.bin"));
        } catch (LinkageError unavailable) {
            throw new IOException("Pronunciation runtime unavailable", unavailable);
        }
        if (handle == 0) throw new IOException("Cannot initialize pronunciation scoring");
    }

    private static ByteBuffer asset(AssetManager assets, String name) throws IOException {
        try (AssetFileDescriptor fd = assets.openFd("pronunciation/" + name);
             FileInputStream stream = new FileInputStream(fd.getFileDescriptor())) {
            return stream.getChannel().map(FileChannel.MapMode.READ_ONLY,
                    fd.getStartOffset(), fd.getLength()).order(ByteOrder.BIG_ENDIAN);
        }
    }

    private int offset(int index) {
        return targets.getInt(8 + 4 * index);
    }

    // Binary-search the memory-mapped sorted UTF-8 keys. Only materialize the
    // selected reading, so homographs never silently score against another IPA.
    private byte[] target(String word, String ipa) throws IOException {
        byte[] key = (word.trim().toLowerCase(Locale.ROOT) + "\t" + ipa.trim() + "\0")
                .getBytes(StandardCharsets.UTF_8);
        int low = 0, high = count - 1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            int start = offset(mid), end = offset(mid + 1);
            if (start < offset(0) || end > targets.limit() || end <= start || end - start > 65536) {
                throw new IOException("Corrupt pronunciation entry");
            }
            int order = 0;
            for (int i = 0; i < key.length && order == 0; ++i) {
                if (i >= end - start) throw new IOException("Truncated pronunciation key");
                order = (targets.get(start + i) & 255) - (key[i] & 255);
            }
            if (order < 0) low = mid + 1;
            else if (order > 0) high = mid - 1;
            else {
                byte[] json = new byte[end - start - key.length];
                ByteBuffer entry = targets.duplicate();
                entry.position(start + key.length);
                entry.get(json);
                return json;
            }
        }
        throw new IOException("No scoring target for this reading");
    }

    /** 16 kHz mono PCM16. The caller owns the recording, including erasure. */
    synchronized String score(String word, String usIpa, short[] pcm) throws Exception {
        if (handle == 0) throw new IOException("Pronunciation engine closed");
        if (word == null || usIpa == null || pcm == null || pcm.length == 0 || pcm.length > 8 * 16000) {
            throw new IOException("Invalid pronunciation request");
        }
        byte[] result = nativeScore(handle, target(word, usIpa), pcm);
        if (result == null || result.length == 0) throw new IOException("Empty pronunciation result");
        return new String(result, StandardCharsets.UTF_8);
    }

    @Override public synchronized void close() {
        if (handle != 0) {
            nativeClose(handle);
            handle = 0;
        }
    }

    private static native long nativeCreate(ByteBuffer model, ByteBuffer bundle) throws IOException;
    private static native byte[] nativeScore(long handle, byte[] target, short[] pcm) throws IOException;
    private static native void nativeClose(long handle);
}
