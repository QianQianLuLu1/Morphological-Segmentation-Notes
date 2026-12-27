package com.chaiciji.app;

import android.content.res.AssetFileDescriptor;
import android.content.res.AssetManager;
import android.util.Log;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.nio.channels.FileChannel;
import java.util.Map;
import java.util.function.BooleanSupplier;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import static com.chaiciji.app.Rules.Reading;

/** CPU-only Kokoro v1.0. All methods except cancel run on the same speech worker. */
final class Kokoro implements AutoCloseable {
    private static final int STYLE=256;
    private final OrtEnvironment env;
    private final OrtSession.SessionOptions options;
    private final OrtSession session;
    private final FloatBuffer emma,heart;
    private OrtSession.RunOptions running;

    private static ByteBuffer asset(AssetManager assets,String name) throws IOException {
        try(AssetFileDescriptor fd=assets.openFd("speech/"+name);
            FileInputStream stream=new FileInputStream(fd.getFileDescriptor())){
            return stream.getChannel().map(FileChannel.MapMode.READ_ONLY,fd.getStartOffset(),fd.getLength())
                    .order(ByteOrder.LITTLE_ENDIAN);
        }
    }

    Kokoro(AssetManager assets) throws IOException,OrtException {
        emma=asset(assets,"bf_emma.bin").asFloatBuffer();
        heart=asset(assets,"af_heart.bin").asFloatBuffer();
        if(emma.remaining()!=510*STYLE || heart.remaining()!=510*STYLE)throw new IOException("Invalid voice data");
        ByteBuffer model=asset(assets,"model_quantized.onnx");
        env=OrtEnvironment.getEnvironment();
        env.setTelemetry(false);
        options=new OrtSession.SessionOptions();
        try {
            options.setIntraOpNumThreads(2);
            options.setInterOpNumThreads(1);
            // Different word lengths have different intermediate shapes.
            options.setCPUArenaAllocator(false);
            options.setMemoryPatternOptimization(false);
            options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.EXTENDED_OPT);
            session=env.createSession(model,options);
        }catch(OrtException | RuntimeException | Error e){
            options.close();
            throw e;
        }
    }

    short[] synthesize(Reading reading,boolean us,float speed,BooleanSupplier cancelled) throws OrtException {
        if(cancelled.getAsBoolean())return null;
        long[] tokens=SpeechAudio.input(us?reading.usTokens:reading.ukTokens);
        // Upstream KPipeline uses row n-1 for n phonemes, excluding boundary IDs.
        int row=tokens.length-3;
        FloatBuffer style=(us?heart:emma).duplicate();
        style.position(row*STYLE);
        style.limit((row+1)*STYLE);
        try(OnnxTensor ids=OnnxTensor.createTensor(env,LongBuffer.wrap(tokens),new long[]{1,tokens.length});
            OnnxTensor voice=OnnxTensor.createTensor(env,style.slice(),new long[]{1,STYLE});
            OnnxTensor rate=OnnxTensor.createTensor(env,FloatBuffer.wrap(new float[]{speed}),new long[]{1});
            OrtSession.RunOptions run=new OrtSession.RunOptions()){
            synchronized(this){
                if(cancelled.getAsBoolean())return null;
                running=run;
            }
            try(OrtSession.Result result=session.run(Map.of("input_ids",ids,"style",voice,"speed",rate),run)){
                if(cancelled.getAsBoolean())return null;
                FloatBuffer samples=((OnnxTensor)result.get(0)).getFloatBuffer();
                float[] waveform=new float[samples.remaining()];
                samples.get(waveform);
                return SpeechAudio.pcm(waveform,reading.index==0);
            }finally{
                synchronized(this){running=null;}
            }
        }
    }

    synchronized void cancel(){
        if(running!=null)try{running.setTerminate(true);}
        catch(OrtException e){Log.w("Chaiciji","Cannot interrupt inference",e);}
    }

    @Override public void close() throws OrtException {
        try{session.close();}finally{options.close();}
    }
}
