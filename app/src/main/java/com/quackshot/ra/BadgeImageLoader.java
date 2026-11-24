package com.quackshot.ra;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class BadgeImageLoader {
    private static final String TAG = "BadgeImageLoader";
    private static final String BADGE_BASE_URL = "https://media.retroachievements.org/Badge/";
    private static BadgeImageLoader instance;

    private final LruCache<String, Bitmap> memoryCache;
    private final File diskCacheDir;
    private final ExecutorService executorService;
    private final Handler mainHandler;

    private BadgeImageLoader(Context context) {
        int maxMemory = (int) (Runtime.getRuntime().maxMemory() / 1024);
        int cacheSize = maxMemory / 8; // 1/8th of memory for badges
        memoryCache = new LruCache<String, Bitmap>(cacheSize) {
            @Override
            protected int sizeOf(String key, Bitmap bitmap) {
                return bitmap.getByteCount() / 1024;
            }
        };

        diskCacheDir = new File(context.getCacheDir(), "ra_badges");
        if (!diskCacheDir.exists()) {
            diskCacheDir.mkdirs();
        }

        executorService = Executors.newFixedThreadPool(4);
        mainHandler = new Handler(Looper.getMainLooper());
    }

    public static synchronized BadgeImageLoader getInstance(Context context) {
        if (instance == null) {
            instance = new BadgeImageLoader(context.getApplicationContext());
        }
        return instance;
    }

    public void loadBadge(final String badgeName, final boolean unlocked, final ImageView imageView, final int placeholderResId) {
        if (badgeName == null || badgeName.isEmpty()) {
            imageView.setImageResource(placeholderResId);
            return;
        }

        // Se bloqueado, RetroAchievements usa sufixo _lock.png
        final String fileName = unlocked ? (badgeName + ".png") : (badgeName + "_lock.png");
        imageView.setTag(fileName);

        // 1. Memória
        Bitmap cached = memoryCache.get(fileName);
        if (cached != null) {
            imageView.setImageBitmap(cached);
            return;
        }

        imageView.setImageResource(placeholderResId);

        // 2. Disco / Rede
        executorService.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap bmp = loadFromDisk(fileName);
                if (bmp == null) {
                    bmp = downloadBadge(fileName);
                    if (bmp == null && !unlocked) {
                        // Fallback se _lock.png não existir: carregar normal
                        bmp = downloadBadge(badgeName + ".png");
                    }
                }

                if (bmp != null) {
                    memoryCache.put(fileName, bmp);
                    final Bitmap finalBmp = bmp;
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (fileName.equals(imageView.getTag())) {
                                imageView.setImageBitmap(finalBmp);
                            }
                        }
                    });
                }
            }
        });
    }

    private Bitmap loadFromDisk(String fileName) {
        File file = new File(diskCacheDir, fileName);
        if (file.exists()) {
            try {
                return BitmapFactory.decodeFile(file.getAbsolutePath());
            } catch (Throwable t) {
                Log.w(TAG, "Falha ao ler cache de disco: " + fileName, t);
            }
        }
        return null;
    }

    private Bitmap downloadBadge(String fileName) {
        try {
            URL url = new URL(BADGE_BASE_URL + fileName);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("User-Agent", "RetroAchievements/1.0");

            if (conn.getResponseCode() == HttpURLConnection.HTTP_OK) {
                try (InputStream is = conn.getInputStream()) {
                    Bitmap bmp = BitmapFactory.decodeStream(is);
                    if (bmp != null) {
                        saveToDisk(fileName, bmp);
                    }
                    return bmp;
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Erro ao baixar badge: " + fileName + " (" + e.getMessage() + ")");
        }
        return null;
    }

    private void saveToDisk(String fileName, Bitmap bmp) {
        File file = new File(diskCacheDir, fileName);
        try (FileOutputStream fos = new FileOutputStream(file)) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
        } catch (Exception e) {
            Log.w(TAG, "Erro ao salvar badge em disco: " + fileName, e);
        }
    }
}
