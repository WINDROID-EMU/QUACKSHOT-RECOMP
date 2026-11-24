package com.quackshot.ra;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class RetroAchievementsManager {
    private static final String TAG = "RetroAchievements";
    private static final String PREFS_NAME = "ra_prefs";
    private static final String KEY_USERNAME = "ra_username";
    private static final String KEY_TOKEN = "ra_token";
    private static final String BASE_URL = "https://retroachievements.org/dorequest.php";
    public static final int GAME_ID_QUACKSHOT = 218;

    public interface AchievementListener {
        void onLoginSuccess(String username);
        void onLoginFailed(String errorMessage);
        void onAchievementsLoaded(List<Achievement> achievements);
        void onAchievementUnlocked(Achievement achievement);
    }

    private static RetroAchievementsManager instance;
    private final Context context;
    private final SharedPreferences prefs;
    private final Handler mainHandler;
    private String username;
    private String token;
    private boolean hardcoreMode = true;
    private final List<Achievement> achievements = new ArrayList<>();
    private AchievementListener listener;

    private RetroAchievementsManager(Context context) {
        this.context = context.getApplicationContext();
        this.prefs = this.context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.username = prefs.getString(KEY_USERNAME, null);
        this.token = prefs.getString(KEY_TOKEN, null);
        this.mainHandler = new Handler(Looper.getMainLooper());

        if (isLoggedIn()) {
            loadGameAchievements(GAME_ID_QUACKSHOT);
        }
    }

    public static synchronized RetroAchievementsManager getInstance(Context context) {
        if (instance == null) {
            instance = new RetroAchievementsManager(context);
        }
        return instance;
    }

    public void setListener(AchievementListener listener) {
        this.listener = listener;
    }

    public boolean isLoggedIn() {
        return username != null && token != null;
    }

    public String getUsername() {
        return username;
    }

    public boolean isHardcoreMode() {
        return hardcoreMode;
    }

    public void setHardcoreMode(boolean hardcoreMode) {
        this.hardcoreMode = hardcoreMode;
    }

    public List<Achievement> getAchievements() {
        return Collections.unmodifiableList(achievements);
    }

    public void login(final String user, final String password) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String query = String.format("r=login&u=%s&p=%s",
                            URLEncoder.encode(user, "UTF-8"),
                            URLEncoder.encode(password, "UTF-8"));

                    String response = executePost(query);
                    JSONObject json = new JSONObject(response);

                    if (json.optBoolean("Success", false)) {
                        username = json.optString("User", user);
                        token = json.optString("Token");

                        prefs.edit()
                                .putString(KEY_USERNAME, username)
                                .putString(KEY_TOKEN, token)
                                .apply();

                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                if (listener != null) listener.onLoginSuccess(username);
                            }
                        });

                        loadGameAchievements(GAME_ID_QUACKSHOT);
                    } else {
                        final String error = json.optString("Error", "Falha de autenticação");
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                if (listener != null) listener.onLoginFailed(error);
                            }
                        });
                    }
                } catch (final Exception e) {
                    Log.e(TAG, "Erro no login RA", e);
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (listener != null) listener.onLoginFailed(e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    public void logout() {
        this.username = null;
        this.token = null;
        this.achievements.clear();
        prefs.edit().remove(KEY_USERNAME).remove(KEY_TOKEN).apply();
    }

    public void loadGameAchievements(final int gameId) {
        if (!isLoggedIn()) return;

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String query = String.format("r=patch&u=%s&t=%s&g=%d",
                            URLEncoder.encode(username, "UTF-8"),
                            URLEncoder.encode(token, "UTF-8"),
                            gameId);

                    String response = executePost(query);
                    JSONObject json = new JSONObject(response);
                    JSONObject patchData = json.optJSONObject("PatchData");

                    if (patchData != null) {
                        JSONArray achArray = patchData.optJSONArray("Achievements");
                        achievements.clear();
                        if (achArray != null) {
                            for (int i = 0; i < achArray.length(); i++) {
                                JSONObject item = achArray.getJSONObject(i);
                                Achievement a = new Achievement(
                                        item.getInt("ID"),
                                        item.optString("Title"),
                                        item.optString("Description"),
                                        item.optInt("Points"),
                                        item.optString("BadgeName")
                                );
                                achievements.add(a);
                            }
                        }

                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                if (listener != null) listener.onAchievementsLoaded(achievements);
                            }
                        });

                        // Sincronizar quais conquistas o usuário já desbloqueou nesta conta
                        syncUserUnlocks(gameId);
                    }
                } catch (Exception e) {
                    Log.e(TAG, "Erro ao carregar conquistas", e);
                }
            }
        }).start();
    }

    public void syncUserUnlocks(final int gameId) {
        if (!isLoggedIn()) return;

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String query = String.format("r=startsession&u=%s&t=%s&g=%d",
                            URLEncoder.encode(username, "UTF-8"),
                            URLEncoder.encode(token, "UTF-8"),
                            gameId);

                    String response = executePost(query);
                    JSONObject json = new JSONObject(response);

                    if (json.optBoolean("Success", false)) {
                        java.util.Set<Integer> unlockedIds = new java.util.HashSet<>();
                        JSONArray hardUnlocks = json.optJSONArray("HardcoreUnlocks");
                        if (hardUnlocks != null) {
                            for (int i = 0; i < hardUnlocks.length(); i++) {
                                JSONObject u = hardUnlocks.optJSONObject(i);
                                if (u != null) {
                                    unlockedIds.add(u.optInt("ID", 0));
                                }
                            }
                        }
                        JSONArray softUnlocks = json.optJSONArray("Unlocks");
                        if (softUnlocks != null) {
                            for (int i = 0; i < softUnlocks.length(); i++) {
                                JSONObject u = softUnlocks.optJSONObject(i);
                                if (u != null) {
                                    unlockedIds.add(u.optInt("ID", 0));
                                }
                            }
                        }

                        for (Achievement a : achievements) {
                            if (unlockedIds.contains(a.getId())) {
                                a.setUnlocked(true);
                            }
                        }

                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                if (listener != null) listener.onAchievementsLoaded(achievements);
                            }
                        });
                    }
                } catch (Exception e) {
                    Log.w(TAG, "Falha ao sincronizar conquistas desbloqueadas do usuário", e);
                }
            }
        }).start();
    }

    public void awardAchievement(int achievementId) {
        if (!isLoggedIn()) return;

        Achievement ach = null;
        for (Achievement a : achievements) {
            if (a.getId() == achievementId) {
                ach = a;
                break;
            }
        }

        if (ach != null && ach.isUnlocked()) {
            return;
        }

        final Achievement targetAch = ach;

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String query = String.format("r=awardachievement&u=%s&t=%s&a=%d&h=%d",
                            URLEncoder.encode(username, "UTF-8"),
                            URLEncoder.encode(token, "UTF-8"),
                            targetAch != null ? targetAch.getId() : 0,
                            hardcoreMode ? 1 : 0);

                    String response = executePost(query);
                    JSONObject json = new JSONObject(response);

                    if (json.optBoolean("Success", false)) {
                        if (targetAch != null) {
                            targetAch.setUnlocked(true);
                        }
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                if (listener != null && targetAch != null) {
                                    listener.onAchievementUnlocked(targetAch);
                                }
                            }
                        });
                    }
                } catch (Exception e) {
                    Log.e(TAG, "Erro ao desbloquear conquista", e);
                }
            }
        }).start();
    }

    private String executePost(String postParams) throws Exception {
        URL url = new URL(BASE_URL);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(10000);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");

        byte[] postData = postParams.getBytes(StandardCharsets.UTF_8);
        conn.getOutputStream().write(postData);

        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
            }
        }
        return sb.toString();
    }
}
