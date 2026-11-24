package com.quackshot;

import android.content.Context;
import android.util.Log;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

public class RomLoader {
    private static final String TAG = "QuackshotRom";
    private static final String ASSET_ROM_NAME = "game.rom";
    private static final String TARGET_ROM_NAME = "game.rom";

    public static String getOrExtractRomPath(Context context) {
        File romFile = new File(context.getFilesDir(), TARGET_ROM_NAME);

        try {
            long assetLength = -1;
            try (InputStream testStream = context.getAssets().open(ASSET_ROM_NAME)) {
                assetLength = testStream.available();
            }

            if (romFile.exists() && (assetLength <= 0 || romFile.length() == assetLength)) {
                Log.i(TAG, "ROM já existente em: " + romFile.getAbsolutePath());
                return romFile.getAbsolutePath();
            }

            Log.i(TAG, "Extraindo ROM dos assets para: " + romFile.getAbsolutePath());
            try (InputStream in = context.getAssets().open(ASSET_ROM_NAME);
                 OutputStream out = new FileOutputStream(romFile)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
                out.flush();
            }

            Log.i(TAG, "ROM extraída com sucesso: " + romFile.length() + " bytes");
            return romFile.getAbsolutePath();
        } catch (Exception e) {
            Log.e(TAG, "Erro ao extrair ROM embutida", e);
            return null;
        }
    }
}
