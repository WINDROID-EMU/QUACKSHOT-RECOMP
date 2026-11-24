package com.quackshot;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.pm.PackageManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.util.Log;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.quackshot.ra.Achievement;
import com.quackshot.ra.RetroAchievementsManager;

import java.io.File;
import java.util.List;

public class MainActivity extends Activity implements RetroAchievementsManager.AchievementListener {
    private static final String TAG = "MainActivity";
    private static final String NATIVE_SAVE_FILENAME = "quackshot.sav";
    private static final int REQ_STORAGE_PERMISSION = 101;
    private RetroAchievementsManager raManager;
    private ImageView titleImageView;
    private Button btnStartGame;
    private Button btnContinueGame;
    private LinearLayout bottomButtonsContainer;
    private LinearLayout raButtonContainer;
    private TextView raStatusText;
    private NativeGameView nativeGameView;
    private boolean gameStarted = false;

    private String extractedRomPath = null;
    private String nativeSavePath = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Garantir modo sem barra de título e tela cheia
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(
            WindowManager.LayoutParams.FLAG_FULLSCREEN,
            WindowManager.LayoutParams.FLAG_FULLSCREEN
        );

        // Manter a tela ligada durante o jogo/tela de título
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        setContentView(R.layout.activity_main);
        hideSystemUI();

        titleImageView = (ImageView) findViewById(R.id.title_image_view);
        btnStartGame = (Button) findViewById(R.id.btn_start_game);
        btnContinueGame = (Button) findViewById(R.id.btn_continue_game);
        bottomButtonsContainer = (LinearLayout) findViewById(R.id.bottom_buttons_container);
        raButtonContainer = (LinearLayout) findViewById(R.id.ra_button_container);
        raStatusText = (TextView) findViewById(R.id.ra_status_text);
        nativeGameView = (NativeGameView) findViewById(R.id.native_game_view);

        // Caminho do save nativo
        // Android 10+: getExternalFilesDir não precisa de permissão em tempo de execução
        // Android 9 e abaixo: usa getFilesDir() como fallback seguro
        File saveDir = resolvesSaveDirectory();
        java.io.File saveFile = new java.io.File(saveDir, NATIVE_SAVE_FILENAME);
        nativeSavePath = saveFile.getAbsolutePath();
        nativeGameView.setSavePath(nativeSavePath);

        // Android 9 e abaixo: solicita permissão de armazenamento externo antes de prosseguir
        if (Build.VERSION.SDK_INT < 29) {
            requestStoragePermissionIfNeeded();
        }

        // Verifica existência de save nativo para exibir botão CONTINUE
        if (saveFile.exists() && saveFile.length() > 0) {
            btnContinueGame.setVisibility(View.VISIBLE);
            btnStartGame.setText("NOVO JOGO");
            Log.i(TAG, "Save nativo detectado em: " + nativeSavePath);
        } else {
            btnContinueGame.setVisibility(View.GONE);
            btnStartGame.setText("▶ INICIAR JOGO");
        }

        // Inicializar RetroAchievements
        raManager = RetroAchievementsManager.getInstance(this);
        raManager.setListener(this);

        updateRaButtonLabel();

        // Botão dedicado com ícone do troféu para login no RetroAchievements (não obrigatório)
        raButtonContainer.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!raManager.isLoggedIn()) {
                    showRetroAchievementsLoginDialog();
                } else {
                    showAccountDetailsDialog();
                }
            }
        });

        // Botão CONTINUE: continua campanha salva diretamente
        btnContinueGame.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startGameplay(true);
            }
        });

        // Botão para entrar direto no jogo (Novo Jogo / Iniciar)
        btnStartGame.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startGameplay(false);
            }
        });

        // Inicializar / Extrair ROM embutida no storage local
        new Thread(new Runnable() {
            @Override
            public void run() {
                extractedRomPath = RomLoader.getOrExtractRomPath(MainActivity.this);
                Log.i(TAG, "ROM carregada e pronta em: " + extractedRomPath);
            }
        }).start();
    }

    private void updateRaButtonLabel() {
        if (raManager.isLoggedIn()) {
            raStatusText.setText(raManager.getUsername());
        } else {
            raStatusText.setText("Login RA");
        }
    }

    private void startGameplay(boolean isContinue) {
        if (gameStarted) return;
        gameStarted = true;

        Log.i(TAG, "Iniciando Gameplay (Continue=" + isContinue + ")...");

        // Ocultar elementos da interface inicial
        titleImageView.setVisibility(View.GONE);
        if (bottomButtonsContainer != null) {
            bottomButtonsContainer.setVisibility(View.GONE);
        }
        btnStartGame.setVisibility(View.GONE);
        btnContinueGame.setVisibility(View.GONE);
        raButtonContainer.setVisibility(View.GONE);

        if (extractedRomPath == null) {
            extractedRomPath = RomLoader.getOrExtractRomPath(this);
        }

        // Configura se deve continuar save na camada nativa
        nativeGameView.setRequestContinue(isContinue);

        // Iniciar loop na camada nativa
        nativeGameView.startGame(extractedRomPath);
        hideSystemUI();
    }

    private void showAccountDetailsDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("RetroAchievements");
        builder.setMessage("Conectado como: " + raManager.getUsername() + "\nConquistas carregadas: " + raManager.getAchievements().size());

        builder.setPositiveButton("OK", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                dialog.dismiss();
                hideSystemUI();
            }
        });

        builder.setNegativeButton("Desconectar (Logout)", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                raManager.logout();
                updateRaButtonLabel();
                Toast.makeText(MainActivity.this, "Desconectado do RetroAchievements", Toast.LENGTH_SHORT).show();
                hideSystemUI();
            }
        });

        AlertDialog dialog = builder.create();
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface d) {
                hideSystemUI();
            }
        });
        dialog.show();
    }

    private void showRetroAchievementsLoginDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Login RetroAchievements");

        View dialogView = getLayoutInflater().inflate(R.layout.dialog_ra_login, null);
        final EditText editUser = (EditText) dialogView.findViewById(R.id.ra_username);
        final EditText editPass = (EditText) dialogView.findViewById(R.id.ra_password);
        builder.setView(dialogView);

        builder.setPositiveButton("Entrar", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                String user = editUser.getText().toString().trim();
                String pass = editPass.getText().toString().trim();
                if (!user.isEmpty() && !pass.isEmpty()) {
                    Toast.makeText(MainActivity.this, "Conectando...", Toast.LENGTH_SHORT).show();
                    raManager.login(user, pass);
                }
            }
        });

        builder.setNegativeButton("Cancelar", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                dialog.dismiss();
                hideSystemUI();
            }
        });

        AlertDialog dialog = builder.create();
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface d) {
                hideSystemUI();
            }
        });
        dialog.show();
    }

    @Override
    public void onLoginSuccess(final String username) {
        updateRaButtonLabel();
        Toast.makeText(this, "Conectado ao RetroAchievements: " + username, Toast.LENGTH_LONG).show();
    }

    @Override
    public void onLoginFailed(final String errorMessage) {
        Toast.makeText(this, "Erro RetroAchievements: " + errorMessage, Toast.LENGTH_LONG).show();
    }

    @Override
    public void onAchievementsLoaded(List<Achievement> achievements) {
        Log.i(TAG, "Conquistas carregadas para Quackshot: " + achievements.size());
        if (achievementsAdapter != null) {
            achievementsAdapter.notifyDataSetChanged();
        }
        updateAchievementsDialogSummary();
    }

    private AlertDialog achievementsDialog = null;
    private com.quackshot.ra.AchievementAdapter achievementsAdapter = null;
    private TextView achievementsSummaryTextView = null;
    private ProgressBar achievementsProgressBar = null;
    private TextView achievementsEmptyTextView = null;
    private boolean isL2TriggerPressed = false;

    private void showAchievementsPopup() {
        if (isFinishing()) return;

        if (achievementsDialog != null && achievementsDialog.isShowing()) {
            return; // Já aberto
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_achievements_list, null);
        builder.setView(dialogView);

        achievementsSummaryTextView = (TextView) dialogView.findViewById(R.id.achievements_summary_text);
        achievementsProgressBar = (ProgressBar) dialogView.findViewById(R.id.achievements_progress);
        achievementsEmptyTextView = (TextView) dialogView.findViewById(R.id.achievements_empty_text);
        ListView listView = (ListView) dialogView.findViewById(R.id.achievements_list_view);
        Button btnClose = (Button) dialogView.findViewById(R.id.btn_close_achievements);

        final List<Achievement> achList = raManager.getAchievements();
        achievementsAdapter = new com.quackshot.ra.AchievementAdapter(this, achList);
        listView.setAdapter(achievementsAdapter);

        updateAchievementsDialogSummary();

        // Se estiver logado mas a lista estiver vazia, tentar carregar
        if (raManager.isLoggedIn()) {
            if (achList.isEmpty()) {
                achievementsProgressBar.setVisibility(View.VISIBLE);
                raManager.loadGameAchievements(RetroAchievementsManager.GAME_ID_QUACKSHOT);
            } else {
                raManager.syncUserUnlocks(RetroAchievementsManager.GAME_ID_QUACKSHOT);
            }
        }

        achievementsDialog = builder.create();
        if (btnClose != null) {
            btnClose.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    achievementsDialog.dismiss();
                }
            });
        }

        achievementsDialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface dialog) {
                hideSystemUI();
            }
        });

        achievementsDialog.show();
    }

    private void updateAchievementsDialogSummary() {
        if (achievementsSummaryTextView == null) return;

        if (!raManager.isLoggedIn()) {
            achievementsSummaryTextView.setText("Não conectado ao RetroAchievements");
            if (achievementsEmptyTextView != null) achievementsEmptyTextView.setVisibility(View.VISIBLE);
            if (achievementsProgressBar != null) achievementsProgressBar.setVisibility(View.GONE);
            return;
        }

        List<Achievement> list = raManager.getAchievements();
        if (list.isEmpty()) {
            achievementsSummaryTextView.setText("Carregando lista de conquistas...");
            if (achievementsEmptyTextView != null) achievementsEmptyTextView.setVisibility(View.GONE);
        } else {
            if (achievementsEmptyTextView != null) achievementsEmptyTextView.setVisibility(View.GONE);
            if (achievementsProgressBar != null) achievementsProgressBar.setVisibility(View.GONE);

            int total = list.size();
            int unlockedCount = 0;
            int totalPoints = 0;
            int userPoints = 0;

            for (Achievement a : list) {
                totalPoints += a.getPoints();
                if (a.isUnlocked()) {
                    unlockedCount++;
                    userPoints += a.getPoints();
                }
            }

            String summary = String.format("Usuário: %s | %d/%d Desbloqueadas (%d/%d pts)",
                    raManager.getUsername(), unlockedCount, total, userPoints, totalPoints);
            achievementsSummaryTextView.setText(summary);
        }
    }

    @Override
    public void onAchievementUnlocked(Achievement achievement) {
        // Tocar o som oficial de conquista
        playAchievementSound();

        Toast toast = Toast.makeText(
                this,
                "🏆 Conquista Desbloqueada!\n" + achievement.getTitle() + " (" + achievement.getPoints() + " pts)\n" + achievement.getDescription(),
                Toast.LENGTH_LONG
        );
        toast.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, 40);
        toast.show();
    }

    private void playAchievementSound() {
        try {
            MediaPlayer mediaPlayer = MediaPlayer.create(this, R.raw.achievement_sound);
            if (mediaPlayer != null) {
                mediaPlayer.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                    @Override
                    public void onCompletion(MediaPlayer mp) {
                        mp.release();
                    }
                });
                mediaPlayer.start();
            }
        } catch (Throwable t) {
            Log.w(TAG, "Falha ao tocar som da conquista", t);
        }
    }

    // Genesis Pad Button Bits (genesis_bus.h)
    private static final int GPAD_UP    = 0x01;
    private static final int GPAD_DOWN  = 0x02;
    private static final int GPAD_LEFT  = 0x04;
    private static final int GPAD_RIGHT = 0x08;
    private static final int GPAD_B     = 0x10;
    private static final int GPAD_C     = 0x20;
    private static final int GPAD_A     = 0x40;
    private static final int GPAD_START = 0x80;
    private static final int GPAD_X     = 0x100;
    private static final int GPAD_Y     = 0x200;
    private static final int GPAD_Z     = 0x400;
    private static final int GPAD_MODE  = 0x800;

    private int currentKeyMask = 0;
    private int currentDpadMask = 0;
    private int currentJoystickMask = 0;

    private void updatePadState() {
        if (nativeGameView != null) {
            int totalMask = currentKeyMask | currentDpadMask | currentJoystickMask;
            nativeGameView.setPadState(totalMask);
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BUTTON_L2) {
            showAchievementsPopup();
            return true;
        }

        if (gameStarted) {
            int bit = getGpadBitForKey(keyCode);
            if (bit != 0) {
                currentKeyMask |= bit;
                updatePadState();
                return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BUTTON_L2) {
            return true;
        }

        if (gameStarted) {
            int bit = getGpadBitForKey(keyCode);
            if (bit != 0) {
                currentKeyMask &= ~bit;
                updatePadState();
                return true;
            }
        }
        return super.onKeyUp(keyCode, event);
    }

    @Override
    public boolean onGenericMotionEvent(MotionEvent event) {
        if ((event.getSource() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                || (event.getSource() & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD) {
            if (event.getAction() == MotionEvent.ACTION_MOVE) {
                // Checar gatilho L2 analógico (AXIS_LTRIGGER ou AXIS_BRAKE)
                float l2Value = Math.max(
                        event.getAxisValue(MotionEvent.AXIS_LTRIGGER),
                        event.getAxisValue(MotionEvent.AXIS_BRAKE)
                );

                if (l2Value > 0.5f) {
                    if (!isL2TriggerPressed) {
                        isL2TriggerPressed = true;
                        showAchievementsPopup();
                    }
                } else if (l2Value < 0.2f) {
                    isL2TriggerPressed = false;
                }

                if (gameStarted) {
                    // Analógico Esquerdo / D-pad Axis
                    float axisX = event.getAxisValue(MotionEvent.AXIS_X);
                    float axisY = event.getAxisValue(MotionEvent.AXIS_Y);
                    float hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X);
                    float hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y);

                    int joyMask = 0;
                    float DEADZONE = 0.35f;

                    if (axisX < -DEADZONE || hatX < -DEADZONE) {
                        joyMask |= GPAD_LEFT;
                    } else if (axisX > DEADZONE || hatX > DEADZONE) {
                        joyMask |= GPAD_RIGHT;
                    }

                    if (axisY < -DEADZONE || hatY < -DEADZONE) {
                        joyMask |= GPAD_UP;
                    } else if (axisY > DEADZONE || hatY > DEADZONE) {
                        joyMask |= GPAD_DOWN;
                    }

                    currentJoystickMask = joyMask;
                    updatePadState();
                    return true;
                }
            }
        }
        return super.onGenericMotionEvent(event);
    }

    private int getGpadBitForKey(int keyCode) {
        switch (keyCode) {
            // Direcionais
            case KeyEvent.KEYCODE_DPAD_UP:
                return GPAD_UP;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                return GPAD_DOWN;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                return GPAD_LEFT;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                return GPAD_RIGHT;

            // Botões de Ação do Gamepad Android
            // Mega Drive 3 botões: A, B, C. No QuackShot: A=Plunger/arma, B=Pular, C=Chamar/Menu
            // Gamepad padrão (Xbox / PS / Genérico):
            // BUTTON_X -> Genesis A
            // BUTTON_A -> Genesis B (Pulo)
            // BUTTON_B -> Genesis C
            // BUTTON_Y -> Genesis X
            case KeyEvent.KEYCODE_BUTTON_X:
                return GPAD_A;
            case KeyEvent.KEYCODE_BUTTON_A:
                return GPAD_B;
            case KeyEvent.KEYCODE_BUTTON_B:
                return GPAD_C;
            case KeyEvent.KEYCODE_BUTTON_Y:
                return GPAD_X;

            case KeyEvent.KEYCODE_BUTTON_START:
            case KeyEvent.KEYCODE_BUTTON_SELECT:
            case KeyEvent.KEYCODE_ENTER:
                return GPAD_START;

            case KeyEvent.KEYCODE_BUTTON_L1:
                return GPAD_MODE;
            case KeyEvent.KEYCODE_BUTTON_R1:
                return GPAD_Z;

            default:
                return 0;
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            hideSystemUI();
        }
    }

    private void hideSystemUI() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            View decorView = getWindow().getDecorView();
            decorView.setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN
            );
        }
    }

    // ─── Utilitários de Save e Permissão ─────────────────────────────────────

    /**
     * Retorna o diretório onde o save nativo será armazenado.
     * - Android 10+ (Q): getExternalFilesDir() acessível sem permissão em tempo de execução.
     * - Android 9-: tenta getExternalFilesDir(); se null (sem cartão), cai para getFilesDir().
     */
    private File resolvesSaveDirectory() {
        File extDir = getExternalFilesDir(null);
        if (extDir != null) {
            extDir.mkdirs();
            Log.i(TAG, "Diretório de save externo: " + extDir.getAbsolutePath());
            return extDir;
        }
        Log.i(TAG, "Armazenamento externo indisponível – usando armazenamento interno.");
        return getFilesDir();
    }

    /**
     * Para Android 9 e abaixo, solicita WRITE_EXTERNAL_STORAGE em tempo de execução.
     */
    private void requestStoragePermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return;
        if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                new String[]{
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                },
                REQ_STORAGE_PERMISSION
            );
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_STORAGE_PERMISSION) {
            // Re-resolve o diretório após concessão da permissão e atualiza o caminho do save
            File saveDir = resolvesSaveDirectory();
            File saveFile = new File(saveDir, NATIVE_SAVE_FILENAME);
            nativeSavePath = saveFile.getAbsolutePath();
            nativeGameView.setSavePath(nativeSavePath);
            Log.i(TAG, "Permissão de armazenamento concedida. Novo caminho de save: " + nativeSavePath);

            // Atualiza botão CONTINUE com base no save no novo caminho
            if (saveFile.exists() && saveFile.length() > 0) {
                btnContinueGame.setVisibility(View.VISIBLE);
                btnStartGame.setText("NOVO JOGO");
            } else {
                btnContinueGame.setVisibility(View.GONE);
                btnStartGame.setText("▶ INICIAR JOGO");
            }
        }
    }
}
