package id.tege.suara;
import java.io.IOException;

final class Engine {
    static { System.loadLibrary("tege"); }
    static native void stop(boolean cancel);
    static native long open(byte[] base, byte[] codec) throws IOException;
    static native void close(long ctx);
    static native short[] speak(long ctx, byte[] text, byte[] language, byte[] style,
                               int steps, int seed, float[] reference, byte[] transcript) throws IOException;
}
