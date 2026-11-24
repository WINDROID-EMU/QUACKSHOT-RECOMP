package com.quackshot;

import android.content.Context;
import android.util.AttributeSet;
import android.util.Log;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

public class NativeGameView extends SurfaceView implements SurfaceHolder.Callback {
    private static final String TAG = "NativeGameView";

    static {
        System.loadLibrary("quackshot_native");
    }

    public NativeGameView(Context context) {
        super(context);
        init();
    }

    public NativeGameView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public NativeGameView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        getHolder().addCallback(this);
    }

    public void startGame(String romPath) {
        Log.i(TAG, "Iniciando loop do jogo nativo com ROM: " + romPath);
        nativeStartGame(romPath);
    }

    public void setSavePath(String savePath) {
        nativeSetSavePath(savePath);
    }

    public void setRequestContinue(boolean doContinue) {
        nativeSetRequestContinue(doContinue);
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        Log.i(TAG, "SurfaceView criada, repassando para ANativeWindow C++...");
        nativeOnSurfaceCreated(holder.getSurface());
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        Log.i(TAG, "SurfaceView alterada: " + width + "x" + height);
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        Log.i(TAG, "SurfaceView destruída, liberando recursos nativos...");
        nativeOnSurfaceDestroyed();
    }

    public void setPadState(int mask) {
        nativeSetPadState(mask);
    }

    // Métodos nativos NDK
    private native void nativeOnSurfaceCreated(Surface surface);
    private native void nativeOnSurfaceDestroyed();
    private native void nativeStartGame(String romPath);
    private native void nativeSetSavePath(String savePath);
    private native void nativeSetRequestContinue(boolean doContinue);
    private native void nativeSetPadState(int mask);
    public native void nativeUpdateFrame(int[] pixels);
}
